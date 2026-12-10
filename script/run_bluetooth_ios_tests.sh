#!/bin/bash
# Runs the unit tests of the iOS host app of the Bluetooth fixtures (bluetooth/fixtures/ios) through xcodebuild, the way
# the macOS test binary runs its tests: the scenario switches come from the environment, the tests from a filter. The
# destination is an iOS device, or this Mac, which runs the iOS app as it would an iPad app.
#
# Needs the fixtures' framework for iosArm64 (./gradlew :bluetooth:fixtures:linkDebugFrameworkIosArm64), Xcode signed in
# to the team, the destination registered with it, and Bluetooth allowed for the app: a first run asks on the device.
#
# Usage: script/run_bluetooth_ios_tests.sh [filter]
#   filter  the tests to run, in the syntax of the macOS test binary's --ktest_filter; all of them without it
# Environment: IOS_DESTINATION (the UDID of the device), IOS_TEAM (the development team), IOS_BUNDLE_ID (the app's bundle
# id; the tests get <bundle id>.tests), IOS_DERIVED_DATA (bluetooth/fixtures/build/ios), and every KALUGA_BLUETOOTH_
# variable, which the tests get as their own.
set -euo pipefail

cd "$(dirname "$0")/.." || exit 1
: "${IOS_DESTINATION:?the UDID of the device to run on}"
: "${IOS_TEAM:?the development team to sign for}"
: "${IOS_BUNDLE_ID:?the bundle id of the app}"
FRAMEWORK=bluetooth/fixtures/build/bin/iosArm64/debugFramework/BluetoothFixtures.framework
if [ ! -d "$FRAMEWORK" ]; then
  echo "$FRAMEWORK is missing: run ./gradlew :bluetooth:fixtures:linkDebugFrameworkIosArm64"
  exit 1
fi

# xcodebuild hands the tests what it has as TEST_RUNNER_<name>, as <name>.
while IFS='=' read -r name _; do
  export "TEST_RUNNER_$name=${!name}"
done < <(env | grep '^KALUGA_BLUETOOTH_' || true)
export TEST_RUNNER_KALUGA_BLUETOOTH_TEST_FILTER="${1:-${KALUGA_BLUETOOTH_TEST_FILTER:-}}"

exec xcodebuild test \
  -project bluetooth/fixtures/ios/ScenarioHost.xcodeproj \
  -scheme ScenarioHost \
  -destination "id=$IOS_DESTINATION" \
  -derivedDataPath "${IOS_DERIVED_DATA:-bluetooth/fixtures/build/ios}" \
  -allowProvisioningUpdates \
  "DEVELOPMENT_TEAM=$IOS_TEAM" \
  "KALUGA_SCENARIOS_BUNDLE_ID=$IOS_BUNDLE_ID"
