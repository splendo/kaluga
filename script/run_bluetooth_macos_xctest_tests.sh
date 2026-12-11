#!/bin/bash
# Runs the Bluetooth fixtures' scenarios as the unit tests of a macOS XCTest host (bluetooth/fixtures/macos), to exercise
# the same XCTest bridge as the iOS host (ios/Tests/ScenarioTests.m) on a host that CI can build and launch without a
# device or a provisioning profile. The project is generated with xcodegen from macos/project.yml and is not committed.
#
# Needs the fixtures' framework for macosArm64 (./gradlew :bluetooth:fixtures:linkDebugFrameworkMacosArm64), xcodegen, and
# Bluetooth allowed for the app (the virtual-controller wrapper seeds it by bundle id).
#
# Usage: script/run_bluetooth_macos_xctest_tests.sh [filter]
#   filter  the tests to run, in the syntax of the macOS test binary's --ktest_filter; all of them without it
# Environment: KALUGA_SCENARIOS_BUNDLE_ID (the app's bundle id; the tests get <bundle id>.tests), and every
# KALUGA_BLUETOOTH_ variable, which the tests get as their own.
set -euo pipefail

cd "$(dirname "$0")/.." || exit 1
FRAMEWORK=bluetooth/fixtures/build/bin/macosArm64/debugFramework/BluetoothFixtures.framework
if [ ! -d "$FRAMEWORK" ]; then
  echo "$FRAMEWORK is missing: run ./gradlew :bluetooth:fixtures:linkDebugFrameworkMacosArm64"
  exit 1
fi
export KALUGA_SCENARIOS_BUNDLE_ID="${KALUGA_SCENARIOS_BUNDLE_ID:-com.splendo.kaluga.bluetooth.scenarios}"

# xcodebuild hands the tests what it has as TEST_RUNNER_<name>, as <name>.
while IFS='=' read -r name _; do
  export "TEST_RUNNER_$name=${!name}"
done < <(env | grep '^KALUGA_BLUETOOTH_' || true)
export TEST_RUNNER_KALUGA_BLUETOOTH_TEST_FILTER="${1:-${KALUGA_BLUETOOTH_TEST_FILTER:-}}"

( cd bluetooth/fixtures/macos && xcodegen generate )

exec xcodebuild test \
  -project bluetooth/fixtures/macos/ScenarioHost.xcodeproj \
  -scheme ScenarioHost \
  -destination 'platform=macOS' \
  -derivedDataPath bluetooth/fixtures/build/macos \
  "KALUGA_SCENARIOS_BUNDLE_ID=$KALUGA_SCENARIOS_BUNDLE_ID"
