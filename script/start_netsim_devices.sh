#!/bin/bash
# Starts the simulated devices of the Bluetooth device tests on the virtual radio of the running emulator: the
# peripheral the client tests connect to and the central that connects to the server tests. Returns once both run on
# the emulator's radio. Does nothing unless NETSIM is true.
#
# Usage: start_netsim_devices.sh [--only peripheral|central] [--transport <transport>]
#                                [--peripheral-transport <transport> --beacon-transport <transport> --central-transport <transport>]
#                                [-- <command> [<argument>...]]
#   --only       starts only that device
#   --transport  starts it on that bumble transport, a controller of its own, instead of on the emulator's radio; the
#                peripheral then has no beacon
#   --peripheral-transport, --beacon-transport, --central-transport
#                start each device on a controller of its own on one radio, such as those of the virtual controller of
#                this Mac, instead of on the emulator's radio
#   <command>    runs once the devices are ready; the devices stop when it ends, fails or this script is interrupted, and
#                the script exits with its status. Without a command the devices keep running.
set -euo pipefail

[ "${NETSIM:-false}" = "true" ] || exit 0

ONLY=""
TRANSPORT=""
PERIPHERAL_TRANSPORT=""
BEACON_TRANSPORT=""
CENTRAL_TRANSPORT=""
while [ $# -gt 0 ]; do
  case "$1" in
    --only) ONLY="${2:-}"; shift 2 ;;
    --transport) TRANSPORT="${2:-}"; shift 2 ;;
    --peripheral-transport) PERIPHERAL_TRANSPORT="${2:-}"; shift 2 ;;
    --beacon-transport) BEACON_TRANSPORT="${2:-}"; shift 2 ;;
    --central-transport) CENTRAL_TRANSPORT="${2:-}"; shift 2 ;;
    --) shift; break ;;
    *) echo "start_netsim_devices.sh: unknown argument $1"; exit 2 ;;
  esac
done
case "$ONLY" in
  "" | peripheral | central) ;;
  *) echo "start_netsim_devices.sh: --only takes peripheral or central"; exit 2 ;;
esac
if [ -n "$TRANSPORT" ] && [ -z "$ONLY" ]; then
  echo "start_netsim_devices.sh: a controller carries one device; add --only with --transport"
  exit 2
fi
CONTROLLERS="$PERIPHERAL_TRANSPORT$BEACON_TRANSPORT$CENTRAL_TRANSPORT"
if [ -n "$CONTROLLERS" ] && { [ -n "$TRANSPORT" ] || [ -z "$PERIPHERAL_TRANSPORT" ] || [ -z "$BEACON_TRANSPORT" ] || [ -z "$CENTRAL_TRANSPORT" ]; }; then
  echo "start_netsim_devices.sh: give --peripheral-transport, --beacon-transport and --central-transport together, without --transport"
  exit 2
fi

PYTHON="${NETSIM_PYTHON:-python3}"
PERIPHERAL_LOG="${NETSIM_LOG:-netsim_peripheral.log}"
CENTRAL_LOG="${NETSIM_CENTRAL_LOG:-netsim_central.log}"
ATTEMPTS=3

COMMAND=$#
PIDS=()
STARTING=""
stop() {
  local pid
  [ "$COMMAND" -gt 0 ] || return 0
  for pid in $STARTING "${PIDS[@]+"${PIDS[@]}"}"; do kill "$pid" 2>/dev/null || true; done
  for pid in $STARTING "${PIDS[@]+"${PIDS[@]}"}"; do wait "$pid" 2>/dev/null || true; done
}
trap stop EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM

if [ -n "$TRANSPORT" ]; then
  RADIO="$TRANSPORT"
  PERIPHERAL_ARGUMENTS=(--transport "$TRANSPORT" --beacon-transport "")
  CENTRAL_ARGUMENTS=(--transport "$TRANSPORT")
elif [ -n "$CONTROLLERS" ]; then
  RADIO="the controllers given"
  PERIPHERAL_ARGUMENTS=(--transport "$PERIPHERAL_TRANSPORT" --beacon-transport "$BEACON_TRANSPORT")
  CENTRAL_ARGUMENTS=(--transport "$CENTRAL_TRANSPORT")
else
  RADIO="the emulator's radio"
  adb shell cmd bluetooth_manager enable || true
  adb shell cmd bluetooth_manager wait-for-state:STATE_ON

  # A script reaches netsim through the netsim.ini that bumble finds, which can name another netsimd than the
  # emulator's, and then advertises or scans on a radio of its own. Each script therefore first asks the emulator's
  # controller for its name over the radio, and exits if no answer comes. A restart reads the ini again.
  address=$(adb shell settings get secure bluetooth_address | tr -d '\r')
  case "$address" in
    ??:??:??:??:??:??) ;;
    *)
      echo "the emulator reports no Bluetooth address ($address)"
      exit 1
      ;;
  esac
  PERIPHERAL_ARGUMENTS=(--reach "$address")
  CENTRAL_ARGUMENTS=(--reach "$address")
fi

diagnose() {
  echo "netsim.ini files:"
  for dir in "${XDG_RUNTIME_DIR:-}" "${TMPDIR:-/tmp}" /tmp; do
    for ini in "${dir%/}"/netsim*.ini; do
      if [ -f "$ini" ]; then echo "$ini: $(tr '\n' ' ' < "$ini")"; fi
    done
  done
  echo "netsimd processes:"
  ps -eo pid,args | awk '/[n]etsimd/'
}

start() {
  local script="$1" log="$2" ready="$3" pid offset attempt
  shift 3
  : > "$log"
  for attempt in $(seq "$ATTEMPTS"); do
    offset=$(wc -l < "$log")
    echo "start_netsim_devices.sh: attempt $attempt" >> "$log"
    nohup "$PYTHON" "$script" "$@" >> "$log" 2>&1 &
    pid=$!
    STARTING=$pid
    for _ in $(seq 60); do
      # No pipe: under pipefail, a grep that quits at the first match can fail the writer with SIGPIPE.
      if awk -v from="$((offset + 1))" -v ready="$ready" 'NR >= from && index($0, ready) { found = 1; exit } END { exit !found }' "$log"; then
        echo "$script is ready on $RADIO"
        PIDS+=("$pid")
        STARTING=""
        return 0
      fi
      if ! kill -0 "$pid" 2>/dev/null; then
        break
      fi
      sleep 0.5
    done
    kill "$pid" 2>/dev/null || true
    wait "$pid" 2>/dev/null || true
    STARTING=""
    echo "$script did not get ready (attempt $attempt of $ATTEMPTS)"
    sleep 5
  done
  cat "$log"
  if [ -z "$TRANSPORT$CONTROLLERS" ]; then diagnose; fi
  exit 1
}

if [ "$ONLY" != central ]; then
  start bluetooth/fixtures/python/peripheral.py "$PERIPHERAL_LOG" advertising "${PERIPHERAL_ARGUMENTS[@]}"
fi
if [ "$ONLY" != peripheral ]; then
  start bluetooth/fixtures/python/central.py "$CENTRAL_LOG" scanning "${CENTRAL_ARGUMENTS[@]}"
fi

[ "$COMMAND" -gt 0 ] || exit 0
"$@" &
command=$!
PIDS+=("$command")
wait "$command"
