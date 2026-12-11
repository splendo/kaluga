#!/bin/bash
# Runs the unit tests of the iOS host app of the Bluetooth fixtures (bluetooth/fixtures/ios) through xcodebuild, the way
# the macOS test binary runs its tests: the scenario switches come from the environment, the tests from a filter. The
# destination is an iOS device, or this Mac, which runs the iOS app as it would an iPad app.
#
# Needs the fixtures' framework for iosArm64 (./gradlew :bluetooth:fixtures:linkDebugFrameworkIosArm64), Xcode signed in
# to the team, the destination registered with it, and Bluetooth allowed for the app: a first run asks on the device.
# Without a team the app is signed ad hoc instead. A hosted GitHub Actions runner's Gatekeeper refuses to launch that; a
# Mac booted with amfi_get_out_of_my_way=1 launches it from a wrapper bundle, but this script is untested there.
#
# Usage: script/run_bluetooth_ios_tests.sh [filter]
#   filter  the tests to run, in the syntax of the macOS test binary's --ktest_filter; all of them without it
# Environment: IOS_DESTINATION (the UDID of the device), IOS_TEAM (the development team; empty to sign ad hoc),
# IOS_BUNDLE_ID (the app's bundle id; the tests get <bundle id>.tests), IOS_DERIVED_DATA (bluetooth/fixtures/build/ios),
# and every KALUGA_BLUETOOTH_ variable, which the tests get as their own.
set -euo pipefail

cd "$(dirname "$0")/.." || exit 1
: "${IOS_DESTINATION:?the UDID of the device to run on}"
: "${IOS_BUNDLE_ID:?the bundle id of the app}"
FRAMEWORK=bluetooth/fixtures/build/bin/iosArm64/debugFramework/BluetoothFixtures.framework
if [ ! -d "$FRAMEWORK" ]; then
  echo "$FRAMEWORK is missing: run ./gradlew :bluetooth:fixtures:linkDebugFrameworkIosArm64"
  exit 1
fi
DERIVED_DATA="${IOS_DERIVED_DATA:-bluetooth/fixtures/build/ios}"

# xcodebuild hands the tests what it has as TEST_RUNNER_<name>, as <name>.
while IFS='=' read -r name _; do
  export "TEST_RUNNER_$name=${!name}"
done < <(env | grep '^KALUGA_BLUETOOTH_' || true)
export TEST_RUNNER_KALUGA_BLUETOOTH_TEST_FILTER="${1:-${KALUGA_BLUETOOTH_TEST_FILTER:-}}"

PROJECT=(-project bluetooth/fixtures/ios/ScenarioHost.xcodeproj -scheme ScenarioHost -destination "id=$IOS_DESTINATION" -derivedDataPath "$DERIVED_DATA")

if [ -n "${IOS_TEAM:-}" ]; then
  exec xcodebuild test "${PROJECT[@]}" -allowProvisioningUpdates "DEVELOPMENT_TEAM=$IOS_TEAM" "KALUGA_SCENARIOS_BUNDLE_ID=$IOS_BUNDLE_ID"
fi

# Xcode refuses to sign ad hoc for iOS, so the app is built unsigned and signed here. An iPad app on a Mac runs in the
# app sandbox, which needs the application identifier of a team, any team when the signature is ad hoc.
xcodebuild build-for-testing "${PROJECT[@]}" CODE_SIGNING_ALLOWED=NO "KALUGA_SCENARIOS_BUNDLE_ID=$IOS_BUNDLE_ID"
APP="$DERIVED_DATA/Build/Products/Debug-iphoneos/ScenarioHost.app"
ENTITLEMENTS=$(mktemp)
trap 'rm -f "$ENTITLEMENTS"' EXIT
cat > "$ENTITLEMENTS" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>application-identifier</key><string>AAAAAAAAAA.$IOS_BUNDLE_ID</string>
  <key>com.apple.developer.team-identifier</key><string>AAAAAAAAAA</string>
  <key>get-task-allow</key><true/>
</dict>
</plist>
EOF
codesign -f -s - --timestamp=none "$APP/PlugIns/ScenarioTests.xctest"
codesign -f -s - --timestamp=none --entitlements "$ENTITLEMENTS" "$APP"
XCTESTRUN=$(find "$DERIVED_DATA/Build/Products" -maxdepth 1 -name 'ScenarioHost_*.xctestrun' | head -1)
xcodebuild test-without-building -xctestrun "$XCTESTRUN" -destination "id=$IOS_DESTINATION"
