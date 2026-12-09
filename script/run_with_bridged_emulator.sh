#!/bin/bash
# Runs a command with the Android emulator on the air: its Bluetooth stack on a controller next to this machine,
# through bluetooth/fixtures/python/bridge.py, instead of on netsim's virtual radio.
#
# An emulator cannot change its controller while it runs, so the script stops a running emulator, recording its AVD
# and command line, starts the bridge on the controller and the same AVD attached to it, waits for Bluetooth on and runs
# the command with ANDROID_SERIAL naming the bridged emulator. Afterwards, also when the command fails or the script is
# interrupted, it stops the bridged emulator and the bridge and starts the emulator that ran before with its own command
# line, waiting until it has booted and Bluetooth is as it was. A watchdog does the same if the script is killed outright.
# Without a running emulator it bridges the AVD --avd names and starts none afterwards. It refuses to run next to more
# than one emulator, or next to one that is bridged already.
#
# Usage: run_with_bridged_emulator.sh --controller <transport> [--avd <name>] [--port <port>] [--logs <dir>]
#          [--refuse-connection-updates] -- <command> [<argument>...]
#   --controller  the bumble transport of the controller, such as serial:/dev/cu.usbmodem0001
#   --avd         the AVD to bridge when no emulator runs
#   --port        the port the bridge listens on for the emulator (default 8877)
#   --logs        where the bridge, the emulators and this script log (default build/bridged-emulator)
#   --refuse-connection-updates  passed on to the bridge
# Environment: PYTHON (python3, with bumble), ADB (adb), EMULATOR (emulator)
set -uo pipefail

CONTROLLER=""
AVD=""
PORT=8877
LOGS=build/bridged-emulator
BRIDGE_OPTIONS=()
while [ $# -gt 0 ]; do
  case "$1" in
    --controller) CONTROLLER="${2:-}"; shift 2 ;;
    --avd) AVD="${2:-}"; shift 2 ;;
    --port) PORT="${2:-}"; shift 2 ;;
    --logs) LOGS="${2:-}"; shift 2 ;;
    --refuse-connection-updates) BRIDGE_OPTIONS+=(--refuse-connection-updates); shift ;;
    --) shift; break ;;
    *) echo "run_with_bridged_emulator.sh: unknown argument $1"; exit 2 ;;
  esac
done
if [ -z "$CONTROLLER" ] || [ $# -eq 0 ]; then
  echo "usage: run_with_bridged_emulator.sh --controller <transport> [--avd <name>] [--port <port>] [--logs <dir>] -- <command>"
  exit 2
fi

cd "$(dirname "$0")/.." || exit 1
PYTHON="${PYTHON:-python3}"
ADB="${ADB:-adb}"
EMULATOR="${EMULATOR:-emulator}"
mkdir -p "$LOGS"
LOGS="$(cd "$LOGS" && pwd)"
STATE="$LOGS/state"
/bin/rm -rf "$STATE"
mkdir -p "$STATE"
SUMMARY="$LOGS/emulator-command-lines.txt"
: > "$SUMMARY"

log() {
  echo "run_with_bridged_emulator.sh: $*" | tee -a "$SUMMARY"
}

# The emulator processes, one "pid command line" each.
emulators() {
  ps -axo pid=,command= | awk '$2 ~ /qemu-system-/ && / -avd / { sub(/^ +/, ""); print }'
}

emulator_serial() {
  "$ADB" devices | awk '$1 ~ /^emulator-/ && $2 == "device" { print $1 }'
}

await_gone() {
  local pid="$1" _
  for _ in $(seq 60); do
    kill -0 "$pid" 2>/dev/null || return 0
    sleep 1
  done
  return 1
}

# Waits until the one emulator has booted, prints its serial, and turns Bluetooth on when $1 is 1.
await_booted() {
  local bluetooth="$1" serial="" _
  for _ in $(seq 300); do
    serial=$(emulator_serial)
    if [ -n "$serial" ] && [ "$("$ADB" -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; then
      break
    fi
    serial=""
    sleep 1
  done
  [ -n "$serial" ] || return 1
  if [ "$bluetooth" = 1 ]; then
    # Bluetooth's service may not take the enable yet just after the boot, and wait-for-state gives up after a while.
    for _ in $(seq 60); do
      "$ADB" -s "$serial" shell cmd bluetooth_manager enable > /dev/null 2>&1
      if "$ADB" -s "$serial" shell cmd bluetooth_manager wait-for-state:STATE_ON > /dev/null 2>&1; then
        echo "$serial"
        return 0
      fi
      sleep 1
    done
    return 1
  fi
  echo "$serial"
}

# Stops what this script started and starts the emulator that ran before. Runs once, from the exit trap or the watchdog.
cleanup() {
  mkdir "$STATE/cleaning" 2>/dev/null || return 0
  local pid serial original
  if [ -f "$STATE/command.pid" ]; then
    pid=$(cat "$STATE/command.pid")
    kill "$pid" 2>/dev/null && wait "$pid" 2>/dev/null
  fi
  if [ -f "$STATE/emulator.pid" ]; then
    pid=$(cat "$STATE/emulator.pid")
    serial=$(cat "$STATE/serial" 2>/dev/null)
    if [ -n "$serial" ]; then "$ADB" -s "$serial" emu kill >/dev/null 2>&1; fi
    await_gone "$pid" || { kill -9 "$pid" 2>/dev/null; log "killed the bridged emulator ($pid)"; }
  fi
  if [ -f "$STATE/bridge.pid" ]; then
    pid=$(cat "$STATE/bridge.pid")
    kill "$pid" 2>/dev/null
    await_gone "$pid" || { kill -9 "$pid" 2>/dev/null; log "killed the bridge ($pid)"; }
  fi
  if [ -f "$STATE/original" ]; then
    original=$(cat "$STATE/original")
    log "restoring: $EMULATOR $original"
    # shellcheck disable=SC2086
    nohup "$EMULATOR" $original < /dev/null > "$LOGS/emulator-restored.log" 2>&1 &
    if serial=$(await_booted "$(cat "$STATE/original-bluetooth")"); then
      log "after:  $(emulators | cut -d' ' -f2-) ($serial)"
    else
      log "the emulator did not boot again; see $LOGS/emulator-restored.log"
      return 1
    fi
  fi
}

trap 'cleanup || exit 1' EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM

# Restores the emulator when this script is killed without running its exit trap.
(
  trap '' HUP INT TERM
  while kill -0 $$ 2>/dev/null; do sleep 1; done
  cleanup
) > /dev/null 2>&1 < /dev/null &

case "$CONTROLLER" in
  serial:*)
    device=${CONTROLLER#serial:}
    device=${device%%,*}
    if [ ! -e "$device" ]; then
      log "$device does not exist; is the controller attached?"
      exit 1
    fi
    holders=$(lsof -t "$device" 2>/dev/null | tr '\n' ' ')
    if [ -n "$holders" ]; then
      log "$device is in use by $holders"
      exit 1
    fi
    ;;
esac

RUNNING=$(emulators)
case "$(printf '%s' "$RUNNING" | grep -c .)" in
  0)
    if [ -z "$AVD" ]; then
      log "no emulator runs; name the AVD to bridge with --avd"
      exit 1
    fi
    log "before: no emulator"
    ;;
  1)
    original_pid=${RUNNING%% *}
    original=$(printf '%s' "$RUNNING" | cut -d' ' -f3-)
    case " $original " in
      *" -packet-streamer-endpoint "*)
        log "the running emulator is bridged already: $RUNNING"
        exit 1
        ;;
    esac
    running_avd=$(printf '%s' " $original " | sed -n 's/.* -avd \([^ ]*\) .*/\1/p')
    if [ -n "$AVD" ] && [ "$AVD" != "$running_avd" ]; then log "bridging the running $running_avd, not $AVD"; fi
    AVD="$running_avd"
    serial=$(emulator_serial)
    if [ -z "$serial" ]; then
      log "adb does not list the running emulator ($RUNNING)"
      exit 1
    fi
    log "before: $(printf '%s' "$RUNNING" | cut -d' ' -f2-) ($serial)"
    "$ADB" -s "$serial" shell settings get global bluetooth_on | tr -d '\r' > "$STATE/original-bluetooth"
    echo "$original" > "$STATE/original"
    "$ADB" -s "$serial" emu kill > /dev/null
    if ! await_gone "$original_pid"; then
      log "the running emulator ($original_pid) did not stop"
      exit 1
    fi
    ;;
  *)
    log "more than one emulator runs; stop all but one:"
    printf '%s\n' "$RUNNING" | tee -a "$SUMMARY"
    exit 1
    ;;
esac

nohup "$PYTHON" bluetooth/fixtures/python/bridge.py --controller "$CONTROLLER" --port "$PORT" --log "$LOGS/bridge.log" \
  --btsnoop "$LOGS/bridge.btsnoop" --ini-directory "$STATE/ini" ${BRIDGE_OPTIONS[@]+"${BRIDGE_OPTIONS[@]}"} \
  < /dev/null > "$LOGS/bridge-output.log" 2>&1 &
echo $! > "$STATE/bridge.pid"
for _ in $(seq 40); do
  grep -q "listening on port" "$LOGS/bridge-output.log" && break
  kill -0 "$(cat "$STATE/bridge.pid")" 2>/dev/null || break
  sleep 0.25
done
if ! grep -q "listening on port" "$LOGS/bridge-output.log"; then
  log "the bridge did not start:"
  cat "$LOGS/bridge-output.log"
  exit 1
fi

bridged="-avd $AVD -no-window -noaudio -no-boot-anim -no-metrics"
[ -f "$STATE/original" ] && bridged=$(cat "$STATE/original")
# Bluetooth does not come up on an emulator booted from a snapshot.
case " $bridged " in *" -no-snapshot "*) ;; *) bridged="$bridged -no-snapshot" ;; esac
bridged="$bridged -packet-streamer-endpoint localhost:$PORT"
# shellcheck disable=SC2086
nohup "$EMULATOR" $bridged < /dev/null > "$LOGS/emulator.log" 2>&1 &
for _ in $(seq 30); do
  pid=$(emulators | awk -v endpoint="localhost:$PORT" 'index($0, endpoint) { print $1 }')
  [ -n "$pid" ] && break
  sleep 1
done
if [ -z "$pid" ]; then
  log "the bridged emulator did not start; see $LOGS/emulator.log"
  exit 1
fi
echo "$pid" > "$STATE/emulator.pid"
if ! serial=$(await_booted 1); then
  log "the bridged emulator did not boot with Bluetooth on; see $LOGS/emulator.log and $LOGS/bridge.log"
  exit 1
fi
echo "$serial" > "$STATE/serial"
log "bridged: $(emulators | cut -d' ' -f2-) ($serial)"

ANDROID_SERIAL="$serial" "$@" &
echo $! > "$STATE/command.pid"
wait "$(cat "$STATE/command.pid")"
status=$?
/bin/rm -f "$STATE/command.pid"
exit "$status"
