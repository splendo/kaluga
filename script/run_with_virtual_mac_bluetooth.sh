#!/bin/bash
# Runs a command with this Mac's Bluetooth on a virtual controller instead of its radio: bluetoothd is switched to a
# bumble controller on two FIFOs (.github/bt-virtual/fifo_controller.py), and each --peer transport gets a controller of
# its own on the same link, for the Python peers of the fixtures. Afterwards, also when the command fails or the script
# is interrupted, it stops the controller and restarts bluetoothd on the Mac's own controller.
#
# bluetoothd takes the virtual controller from a library inserted into it, which only a Mac that lets an ad-hoc signed
# library into a system daemon accepts: a hosted GitHub Actions runner, or a VM with SIP off and the boot argument
# amfi_get_out_of_my_way=1. It needs an arm64e bluetoothd and sudo without a password.
#
# Usage: run_with_virtual_mac_bluetooth.sh [--logs <dir>] [--peer <transport>]... [--grant <client>]...
#          [--disclaim <path>] -- <command> [<argument>...]
#   --logs      where the controller and this script log (default build/virtual-mac-bluetooth)
#   --peer      a bumble transport to serve a controller of the link on, such as tcp-server:_:7101
#   --grant     allows Bluetooth to a binary path or to bundle:<id>, as .github/bt-virtual/tcc-grant.sh does
#   --disclaim  builds the launcher there that starts a binary as its own responsible process; a binary granted by path
#               must run through it, or macOS asks for the process that started it
# Environment: PYTHON (python3, with bumble and capstone)
set -uo pipefail

cd "$(dirname "$0")/.." || exit 1
BT=.github/bt-virtual
LOGS=build/virtual-mac-bluetooth
PEERS=()
GRANTS=()
DISCLAIM=""
while [ $# -gt 0 ]; do
  case "$1" in
    --logs) LOGS="${2:-}"; shift 2 ;;
    --peer) PEERS+=(--peer "${2:-}"); shift 2 ;;
    --grant) GRANTS+=("${2:-}"); shift 2 ;;
    --disclaim) DISCLAIM="${2:-}"; shift 2 ;;
    --) shift; break ;;
    *) echo "run_with_virtual_mac_bluetooth.sh: unknown argument $1"; exit 2 ;;
  esac
done
if [ $# -eq 0 ]; then
  echo "usage: run_with_virtual_mac_bluetooth.sh [--logs <dir>] [--peer <transport>]... [--grant <client>]... [--disclaim <path>] -- <command>"
  exit 2
fi
PYTHON="${PYTHON:-python3}"
mkdir -p "$LOGS"
LOGS=$(cd "$LOGS" && pwd)
PREFIX="$LOGS/hci"
WORK=$(mktemp -d)
CONTROLLER=""

restore() {
  sudo launchctl unsetenv DYLD_INSERT_LIBRARIES 2>/dev/null
  sudo launchctl unsetenv BT_HCI_TRANSPORT 2>/dev/null
  if [ -n "$CONTROLLER" ]; then
    kill "$CONTROLLER" 2>/dev/null
    wait "$CONTROLLER" 2>/dev/null
    sudo launchctl kickstart -k system/com.apple.bluetoothd 2>/dev/null
  fi
  rm -rf "$WORK"
}
trap restore EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM

fail() {
  echo "run_with_virtual_mac_bluetooth.sh: $1"
  exit 1
}

if ! lipo -archs /usr/sbin/bluetoothd 2>/dev/null | grep -qw arm64e; then
  fail "/usr/sbin/bluetoothd has no arm64e slice, which the library inserted into it needs"
fi
# The two addresses the library writes to differ per build of bluetoothd, so they are read from this one.
"$PYTHON" "$BT/derive_offsets.py" /usr/sbin/bluetoothd --sh > "$WORK/offsets.sh" || fail "could not find bt-transport-override in bluetoothd"
# shellcheck source=/dev/null
. "$WORK/offsets.sh"
cc -arch arm64e -dynamiclib "-DCACHED_FA=$CACHED_FA" "-DPRED_FA=$PRED_FA" -o "$WORK/poke.dylib" "$BT/btvirt_poke_ci.c" || fail "could not build the library"
codesign -s - -f "$WORK/poke.dylib" || fail "could not sign the library"
# bluetoothd runs as root and loads the library after this script's temporary directory is gone at the earliest.
cp "$WORK/poke.dylib" "$LOGS/poke.dylib"
if [ -n "$DISCLAIM" ]; then
  cc -o "$DISCLAIM" "$BT/disclaim.c" || fail "could not build $DISCLAIM"
fi

rm -f "$PREFIX-in" "$PREFIX-out"
"$PYTHON" -u "$BT/fifo_controller.py" "$PREFIX" "${PEERS[@]+"${PEERS[@]}"}" > "$LOGS/controller.log" 2>&1 &
CONTROLLER=$!
for _ in $(seq 40); do
  grep -q ' ready$' "$LOGS/controller.log" && break
  kill -0 "$CONTROLLER" 2>/dev/null || break
  sleep 0.5
done
grep -q ' ready$' "$LOGS/controller.log" || { cat "$LOGS/controller.log"; fail "the controller did not start"; }

if [ ${#GRANTS[@]} -gt 0 ]; then
  "$BT/tcc-grant.sh" "${GRANTS[@]}" || fail "could not grant Bluetooth"
fi

sudo launchctl setenv BT_HCI_TRANSPORT "VIRT:VIRT:$PREFIX"
sudo launchctl setenv DYLD_INSERT_LIBRARIES "$LOGS/poke.dylib"
sudo launchctl kickstart -k system/com.apple.bluetoothd
# bluetoothd is up once it has reset the controller and read its address.
for _ in $(seq 60); do
  grep -q 'CMD 0x1009 ' "$LOGS/controller.log" && break
  sleep 0.5
done
grep -q 'CMD 0x1009 ' "$LOGS/controller.log" || {
  tail -40 "$LOGS/controller.log"
  fail "bluetoothd did not come up on the virtual controller"
}
# It goes on setting the controller up for a while after reading the address.
sleep 3
echo "bluetoothd runs on the virtual controller; its traffic is in $LOGS/controller.log"

"$@" &
command=$!
wait "$command"
