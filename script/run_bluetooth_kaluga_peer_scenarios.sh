#!/bin/bash
# Runs the client or the server scenarios of the Bluetooth fixtures over the air between two devices, with kaluga on the
# other end playing the scenarios' peer in place of the bumble script. Each end is this Mac, through the macOS test binary
# (macos) or the iOS host app (ios), or an Android device:
#   client android: the client scenarios on Android, this Mac plays the test peripheral (KalugaTestPeripheral)
#   client macos:   the client scenarios on this Mac, Android plays the test peripheral
#   server android: the server scenarios on Android, this Mac plays the test central (KalugaTestCentral)
#   server macos:   the server scenarios on this Mac, Android plays the test central
# and the same with ios for macos. With --player android and the scenarios on android, a second Android device plays the
# peer; with --player ios and the scenarios on android, the iOS host app on this Mac does.
#
# Needs the devices in radio range of each other with Bluetooth on, and for this Mac Bluetooth permission for the app
# this runs in, which the macOS test binary inherits, or for the iOS host app. The player starts first; the scenarios
# start once it logs that it plays. A player on this Mac is stopped when the scenarios are done, one on Android stops
# after a minute without requests; both stop when this script is interrupted. Logs go to OUT. Exits non-zero when the
# scenarios or the Android player failed.
#
# Usage: script/run_bluetooth_kaluga_peer_scenarios.sh [--player android|macos|ios] client|server android|macos|ios [scenario test class]
#   --player  where the peer is played; by default the end the scenarios do not run on, this Mac's macOS test binary for
#             scenarios on Android
# Environment: GRADLEW (./gradlew), ADB (adb), OUT (build/bluetooth-kaluga-peer), KEXE (the macOS test binary, which
# the script links unless KEXE names it), SCENARIOS_SERIAL and PLAYER_SERIAL (the adb serials of the Android devices that
# run the scenarios and play the peer, by default ANDROID_SERIAL), and for ios those of script/run_bluetooth_ios_tests.sh
set -uo pipefail

PLAYER_ON=""
if [ "${1:-}" = --player ]; then
  PLAYER_ON="${2:?android or macos}"
  shift 2
fi
MODULE="${1:?client or server}"
SCENARIOS_ON="${2:?android or macos}"
CLASS="${3:-}"
if [ -z "$PLAYER_ON" ]; then
  if [ "$SCENARIOS_ON" = android ]; then PLAYER_ON=macos; else PLAYER_ON=android; fi
fi
if [ "$SCENARIOS_ON" != android ] && [ "$PLAYER_ON" != android ]; then
  echo "this Mac cannot play the peer of its own scenarios"
  exit 2
fi
cd "$(dirname "$0")/.." || exit 1
GRADLEW="${GRADLEW:-./gradlew}"
ADB="${ADB:-adb}"
OUT="${OUT:-build/bluetooth-kaluga-peer}"
SCENARIOS_SERIAL="${SCENARIOS_SERIAL:-${ANDROID_SERIAL:-}}"
PLAYER_SERIAL="${PLAYER_SERIAL:-${ANDROID_SERIAL:-}}"
if [ "$SCENARIOS_ON" = android ] && [ "$PLAYER_ON" = android ] && { [ -z "$SCENARIOS_SERIAL" ] || [ "$SCENARIOS_SERIAL" = "$PLAYER_SERIAL" ]; }; then
  echo "with Android at both ends, SCENARIOS_SERIAL and PLAYER_SERIAL name two devices"
  exit 2
fi
mkdir -p "$OUT"
LOG_PREFIX="$OUT/$MODULE-on-$SCENARIOS_ON"

PACKAGE=com.splendo.kaluga.bluetooth.fixtures
if [ "$MODULE" = client ]; then
  PLAYER_CLASS=$PACKAGE.KalugaTestPeripheralTest
  PLAYER_ARGUMENT=playTestPeripheral; PLAYER_VARIABLE=KALUGA_BLUETOOTH_PLAY_TEST_PERIPHERAL; READY="playing the test peripheral"
  SCENARIO_ARGUMENT=netsimPeripheral; SCENARIO_VARIABLE=KALUGA_BLUETOOTH_TEST_PERIPHERAL; SCENARIO_FILTER="$PACKAGE.Peripheral*"
else
  PLAYER_CLASS=$PACKAGE.KalugaTestCentralTest
  PLAYER_ARGUMENT=playTestCentral; PLAYER_VARIABLE=KALUGA_BLUETOOTH_PLAY_TEST_CENTRAL; READY="playing the test central"
  SCENARIO_ARGUMENT=netsimCentral; SCENARIO_VARIABLE=KALUGA_BLUETOOTH_TEST_CENTRAL; SCENARIO_FILTER="$PACKAGE.Central*"
fi
TEST_PACKAGE=$PACKAGE.test

# adb for each end, on the device its serial names or the one adb picks; and the environment that points Gradle there.
# Arrays rather than functions, so a command started in the background is the process this script stops.
SCENARIOS_ADB=("$ADB")
PLAYER_ADB=("$ADB")
SCENARIOS_ENV=(env)
PLAYER_ENV=(env)
[ -n "$SCENARIOS_SERIAL" ] && SCENARIOS_ADB+=(-s "$SCENARIOS_SERIAL") && SCENARIOS_ENV+=("ANDROID_SERIAL=$SCENARIOS_SERIAL")
[ -n "$PLAYER_SERIAL" ] && PLAYER_ADB+=(-s "$PLAYER_SERIAL") && PLAYER_ENV+=("ANDROID_SERIAL=$PLAYER_SERIAL")

PIDS=()
cleanup() {
  for pid in "${PIDS[@]+"${PIDS[@]}"}"; do kill "$pid" 2>/dev/null; done
  # A stopped Gradle build can leave the instrumentation running on the device.
  [ "$SCENARIOS_ON" = android ] && "${SCENARIOS_ADB[@]}" shell am force-stop "$TEST_PACKAGE" 2>/dev/null
  if [ "$PLAYER_ON" = android ]; then
    "${PLAYER_ADB[@]}" shell am force-stop "$TEST_PACKAGE" 2>/dev/null
    "${PLAYER_ADB[@]}" uninstall "$TEST_PACKAGE" > /dev/null 2>&1
  fi
}
trap cleanup EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM

await_ready() {
  local log="$1" pid="$2"
  for _ in $(seq 1200); do
    grep -q "$READY" "$log" 2>/dev/null && return 0
    kill -0 "$pid" 2>/dev/null || { echo "the player ended before it played"; return 1; }
    sleep 0.5
  done
  echo "the player did not get ready"
  return 1
}

SCENARIOS_LOGCAT="$LOG_PREFIX-scenarios-logcat.txt"
PLAYER_LOGCAT="$LOG_PREFIX-player-logcat.txt"

if [ -z "${KEXE:-}" ] && { [ "$SCENARIOS_ON" = macos ] || [ "$PLAYER_ON" = macos ]; }; then
  KEXE=bluetooth/fixtures/build/bin/macosArm64/debugTest/test.kexe
  "$GRADLEW" :bluetooth:fixtures:linkDebugTestMacosArm64 || exit 1
fi

if [ "$SCENARIOS_ON" = android ]; then
  "${SCENARIOS_ADB[@]}" logcat -c
  "${SCENARIOS_ADB[@]}" logcat -v time > "$SCENARIOS_LOGCAT" 2>&1 &
  PIDS+=("$!")
fi

IOS_TESTS=script/run_bluetooth_ios_tests.sh
if [ "$PLAYER_ON" = macos ]; then
  env "$PLAYER_VARIABLE=true" "$KEXE" --ktest_filter="$PLAYER_CLASS.*" > "$LOG_PREFIX-player.log" 2>&1 &
  PLAYER=$!
  PIDS+=("$PLAYER")
  await_ready "$LOG_PREFIX-player.log" "$PLAYER" || exit 1
elif [ "$PLAYER_ON" = ios ]; then
  env "$PLAYER_VARIABLE=true" "$IOS_TESTS" "$PLAYER_CLASS.*" > "$LOG_PREFIX-player.log" 2>&1 &
  PLAYER=$!
  PIDS+=("$PLAYER")
  await_ready "$LOG_PREFIX-player.log" "$PLAYER" || exit 1
else
  # The player runs through am instrument rather than a second Gradle build, which may run the scenarios meanwhile.
  "${PLAYER_ENV[@]}" "$GRADLEW" :bluetooth:fixtures:installAndroidDeviceTest || exit 1
  RUNNER=$("${PLAYER_ADB[@]}" shell pm list instrumentation | tr -d '\r' | sed -n "s|^instrumentation:$TEST_PACKAGE/\([^ ]*\) .*|\1|p" | head -1)
  if [ -z "$RUNNER" ]; then
    echo "$TEST_PACKAGE has no instrumentation on the player's device"
    exit 1
  fi
  "${PLAYER_ADB[@]}" logcat -c
  "${PLAYER_ADB[@]}" logcat -v time > "$PLAYER_LOGCAT" 2>&1 &
  PIDS+=("$!")
  "${PLAYER_ADB[@]}" shell am instrument -w -e "$PLAYER_ARGUMENT" true -e class "$PLAYER_CLASS" "$TEST_PACKAGE/$RUNNER" > "$LOG_PREFIX-player.log" 2>&1 &
  PLAYER=$!
  PIDS+=("$PLAYER")
  await_ready "$PLAYER_LOGCAT" "$PLAYER" || exit 1
fi

if [ "$SCENARIOS_ON" = android ]; then
  FILTER=()
  [ -n "$CLASS" ] && FILTER=("-Pandroid.testInstrumentationRunnerArguments.class=$CLASS")
  "${SCENARIOS_ENV[@]}" "$GRADLEW" :bluetooth:fixtures:connectedAndroidDeviceTest \
    "-Pandroid.testInstrumentationRunnerArguments.$SCENARIO_ARGUMENT=kaluga" \
    "-Pandroid.testInstrumentationRunnerArguments.playerOn=$PLAYER_ON" ${FILTER[@]+"${FILTER[@]}"} &
else
  [ -n "$CLASS" ] && SCENARIO_FILTER="$CLASS.*"
  if [ "$SCENARIOS_ON" = ios ]; then
    env "$SCENARIO_VARIABLE=kaluga" "$IOS_TESTS" "$SCENARIO_FILTER" > >(tee "$LOG_PREFIX-scenarios.log") 2>&1 &
  else
    env "$SCENARIO_VARIABLE=kaluga" "$KEXE" --ktest_filter="$SCENARIO_FILTER" > >(tee "$LOG_PREFIX-scenarios.log") 2>&1 &
  fi
fi
SCENARIOS=$!
PIDS+=("$SCENARIOS")
wait "$SCENARIOS"
STATUS=$?

if [ "$PLAYER_ON" != android ]; then
  kill "$PLAYER" 2>/dev/null
  PLAYER_STATUS=0
else
  wait "$PLAYER"
  grep -q "^OK (" "$LOG_PREFIX-player.log"
  PLAYER_STATUS=$?
fi
echo "scenarios exit $STATUS, player exit $PLAYER_STATUS; logs $LOG_PREFIX-*"
[ "$STATUS" = 0 ] && [ "$PLAYER_STATUS" = 0 ]
