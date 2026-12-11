# Bluetooth fixtures

Device scenarios for the [Bluetooth client and server](../): the client or the server runs against a real Bluetooth
stack, with a peer on the other end of the link that the scenario steers. The peer is a scripted
[bumble](https://github.com/google/bumble) device on the Android emulator's virtual radio, the same script on a USB
controller next to a Mac, or kaluga itself on a second device. The emulator can also leave its virtual radio for the
air, through a bridge to a USB controller, and run the scenarios or play kaluga's part there. An iOS host app runs the
scenarios as XCTest tests, on this Mac as it runs an iPad app, in place of an iOS device. The client scenarios also
run in Chrome, with Web Bluetooth on the browser's simulated adapter, whose peripheral the build plays over Chrome's
debugging connection.

This module is never published. It is a fixtures project (see the `fixtures` convention of the Kaluga build plugin): it
gets no publishing plugin, no ABI dump check and no documentation, and only test configurations may depend on it.

The scenarios are code in main source sets, so any host can run them: the module's own Android device tests and Apple
tests run them, the browser tests of the [web fixtures](#the-web-fixtures) run the client scenarios, and the unit tests
of the [iOS host app](#the-ios-host-app) run them all from the registry. The control protocols of the peers are `@BytesLayout`s, which the bytes code
generator turns into views and data classes and exports as the schema the Python peers read.
[docs/scenarios.md](docs/scenarios.md) describes the peers, the protocols, the platform interface and every scenario.

| Android | iOS | JVM | JS | WasmJS | macOS | tvOS | watchOS |
|:-:|:-:|:-:|:-:|:-:|:-:|:-:|:-:|
| ✅ | ✅ |  |  |  | ✅ |  |  |

The targets are those the server module has, as the module depends on both the client and the server. The client
scenarios reach the web through the web fixtures.

## Layers

| Layer | Runs on | Peer | On CI |
|---|---|---|---|
| Host tests | JVM (`androidHostTest`), Apple targets, JS/Wasm on Node | none: mocks from `bluetooth/test-utils` | yes |
| Emulator scenarios | Android emulator | `peripheral.py` / `central.py` on the emulator's netsim radio | yes |
| Android hardware scenarios | an Android device, its own Bluetooth radio | `peripheral.py` / `central.py` on an HCI controller in radio range | no |
| macOS scenarios | Apple Silicon Mac, its own Bluetooth radio | `peripheral.py` / `central.py` on an HCI controller in radio range | no |
| iOS on Mac scenarios | the iOS host app on an Apple Silicon Mac, as an iPad app, the Mac's Bluetooth radio | `peripheral.py` / `central.py` on an HCI controller in radio range | no |
| Android emulator on the air scenarios | Android emulator, its stack on an HCI controller through `bridge.py` | `peripheral.py` / `central.py` on a second HCI controller in radio range | no |
| Kaluga-peer scenarios | two of: an Android device, the emulator on the air, a Mac (macOS or the iOS host app), in radio range | kaluga: `KalugaTestPeripheral` or `KalugaTestCentral` on the other one | no |
| Chrome scenarios | Chrome, Web Bluetooth on its simulated adapter (client scenarios only) | the test peripheral, a peripheral of that adapter played over Chrome's debugging connection | no |

The host tests are the ordinary test source sets of `bluetooth/core`, `bluetooth/client` and `bluetooth/server`, plus
this module's own checks of its protocols and registry. The device layers differ only in which stack runs the scenarios
and what carries the link to the peer:

```mermaid
flowchart TB
  subgraph emu["Emulator scenarios (CI and local)"]
    direction LR
    A1["Android device tests"] --- A2["emulator: Android Bluetooth stack"]
    subgraph netsim["netsim: virtual radio"]
      direction LR
      A3(["emulator's virtual controller"]) -. radio .- A4(["peer's virtual controller"])
    end
    A2 -- HCI --- A3
    A4 -- HCI over gRPC --- A5["bumble: peripheral.py / central.py"]
  end
  subgraph hw["Android hardware scenarios (local)"]
    direction LR
    H1["Android device tests"] --- H2["Android Bluetooth stack"]
    subgraph air0["the air"]
      direction LR
      H3(["Android device's radio"]) -. radio .- H4(["controller on a serial port"])
    end
    H2 -- HCI --- H3
    H4 -- HCI over serial --- H5["bumble: peripheral.py / central.py"]
  end
  subgraph mac["macOS scenarios (local)"]
    direction LR
    B1["macOS test binary, or the iOS host app"] --- B2["CoreBluetooth"]
    subgraph air1["the air"]
      direction LR
      B3(["Mac's radio"]) -. radio .- B4(["controller on a serial port"])
    end
    B2 -- HCI --- B3
    B4 -- HCI over serial --- B5["bumble: peripheral.py / central.py"]
  end
  subgraph onair["Android emulator on the air scenarios (local)"]
    direction LR
    E1["Android device tests"] --- E2["emulator: Android Bluetooth stack"]
    subgraph air3["the air"]
      direction LR
      E3(["controller on a serial port"]) -. radio .- E4(["controller on a second serial port"])
    end
    E2 -- HCI through netsim and the bumble bridge --- E3
    E4 -- HCI over serial --- E5["bumble: peripheral.py / central.py"]
  end
  subgraph peer["Kaluga-peer scenarios (local)"]
    direction LR
    C1["Android device tests"] --- C2["Android Bluetooth stack"]
    subgraph air2["the air"]
      direction LR
      C3(["Android device's radio"]) -. radio .- C4(["Mac's radio"])
    end
    C2 -- HCI --- C3
    C4 -- HCI --- C5["CoreBluetooth"]
    C5 --- C6["kaluga peer in the macOS test binary"]
  end
  emu ~~~ hw ~~~ mac ~~~ onair ~~~ peer
```

Each inner box is the radio the link runs over, with the two controllers on it; a host reaches its controller over HCI,
which crosses the edge of the box. Only the emulator scenarios have a virtual radio, where both controllers are
software inside netsim. On the air the emulator's stack still talks to netsim, which passes its HCI to `bridge.py`
instead of a virtual controller, and the bridge to a USB controller. In the kaluga-peer scenarios either device can run
the scenarios, with the other as the peer; the drawing shows Android hardware and a Mac, and the emulator on the air
takes the place of either.

What each layer can and cannot show:

- **Host tests** check the client's and server's state machines, queues, (de)serialization and the mapping of platform
  status codes to `GattResponse`, quickly and deterministically. They cannot show what a platform stack actually does:
  the mocks answer the way the test says they do.
- **Emulator scenarios** run the Android Bluetooth stack of the emulator image against a peer that can do anything a
  scenario asks: drop the link, hold back an answer, refuse to pair, cap the MTU, change its services, advertise a
  second device. They run on every pull request. They do not show CoreBluetooth, a physical phone's Bluetooth stack,
  or anything that depends on real radio conditions.
- **Android hardware scenarios** run the same scenarios on the Bluetooth stack and radio of a physical Android device,
  over the air against the same scripts. A device's stack does not always answer as the emulator's does: one may end
  the link at a timeout where the other keeps it, and the scenarios accept what either does. It needs hardware and
  does not run on CI.
- **macOS scenarios** run the same scenarios on CoreBluetooth on a Mac, over the air against the same scripts. This is
  where the CoreBluetooth answers the scenarios expect are established. It needs hardware and does not run on CI. It
  covers macOS only; nothing runs the scenarios on an iOS device yet.
- **iOS on Mac scenarios** run the iOS binary of the scenarios (`iosArm64`), unchanged, in the iOS host app on an Apple
  Silicon Mac, which runs it as it runs an iPad app ("Designed for iPad"). They prove the host app, the framework, the
  switches and the reports that a real iOS device will take, and kaluga's iOS build against CoreBluetooth. They do not
  show iOS's Bluetooth stack: the app's CoreBluetooth is the Mac's, on the Mac's radio, so the answers equal those of the
  macOS scenarios.
- **Android emulator on the air scenarios** run the emulator's Android stack over a real radio: through a USB controller
  instead of netsim's virtual one, against the scripts on a second controller or against kaluga on the Mac or on
  Android hardware. They show what the radio does to the emulator's stack without a physical device. The controller is
  LE-only, so the bridge answers what Android expects of a dual-mode one (see [the bridge](#the-emulator-on-the-air)),
  and only one emulator runs at a time, so it takes the place of the one on the virtual radio while it runs.
- **Kaluga-peer scenarios** put a kaluga client and a kaluga server on the two ends of a real link between two of an
  Android device, the emulator on the air and a Mac. A kaluga peer has no control over the link, so every scenario that
  needs that is skipped.
- **Chrome scenarios** run kaluga's Web Bluetooth client in a real browser: the device chooser, the page's GATT calls
  and Chrome's answers to them, against a peripheral that answers each request as the scenario steers it. No radio and
  no ATT bearer are involved: Chrome's simulated adapter cannot notify, gives the page one failure for every ATT error
  code, has no MTU and hands over every value whole, so these runs say nothing about a real adapter behind Chrome, and
  most of the client scenarios skip (see [the scenario groups](docs/scenarios.md#scenario-groups)).

## The module

```
bluetooth/fixtures/
  python/                    the Python peers and the schema they read
    peripheral.py            the test peripheral, for the client scenarios
    central.py               the test central, for the server scenarios
    bridge.py                puts the emulator's Bluetooth stack on a controller on the air
    bridge-answers.json      the commands the bridge answers in place of the controller
    requirements.txt         bumble and its gRPC dependencies, for the peers and the bridge
    bytes-layouts.json       the schema of the control protocols, as the layouts export it
    bytes_layout.py          reads that schema and encodes and decodes by it
    bytes-layouts-vectors.json, test_bytes_layout.py, test_bridge.py
  src/
    commonMain/              the peers' protocols (TestPeripheral, TestCentral), the sessions, the platform interfaces,
                             the registry (Scenario.kt, DeviceScenarios.kt), the scenario groups, the kaluga players,
                             the generated devices
    androidMain/             AndroidPeripheralScenarioPlatform, AndroidCentralScenarioPlatform
    appleMain/               ApplePeripheralScenarioPlatform, AppleCentralScenarioPlatform
    commonTest/              one test per scenario, in a class per group, and the registry's own test
    androidDeviceTest/       how a device test runs a scenario, and the test manifest
    appleTest/               how an Apple test runs a scenario
    androidHostTest/         the protocol vectors, and a check that every scenario has its test
  web/                       the web fixtures: the client scenarios in a browser, see below
  ios/                       the iOS host app: every scenario as an XCTest test, see below
```

```mermaid
flowchart TD
  common["commonMain: protocols, peers, sessions, registry, scenarios"]
  gen["layouts and devices generated by the bytes and Bluetooth code generators"]
  androidMain["androidMain: Android platforms"]
  appleMain["appleMain: Apple platforms"]
  tests["commonTest: a test per scenario"]
  device["androidDeviceTest: a skip is a JUnit assumption"]
  apple["appleTest: a skip prints and passes"]
  xctest["ios/: the iOS host app, a skip is an XCTest skip"]
  host["androidHostTest: every scenario skips; vectors and wrapper check"]
  common --> gen
  common --> androidMain
  common --> appleMain
  androidMain --> device
  appleMain --> apple
  appleMain --> xctest
  androidMain --> host
  tests --> device
  tests --> apple
  tests --> host
```

### The registry

Each scenario is a property of its group, an object such as `PeripheralLongValueScenarios`, delegated to an entry that
names it after the property:

```kotlin
object PeripheralDisconnectScenarios : PeripheralScenarios() {
    val readsWritesAndNotifies by scenario { /* suspending body on a PeripheralSession */ }
    val linkDropWithAReadInFlightAnswersEveryPendingAction by scenario(requires = setOf(Capability.EndLink)) { /* … */ }
}
```

`DeviceScenarios.groups` lists every group, `DeviceScenarios.scenarios` every scenario in order, and
`DeviceScenarios["PeripheralDisconnectScenarios.readsWritesAndNotifies"]` finds one by its id. A `Scenario` has a
`group`, a `name`, a `timeout` and a suspending `run()`, which returns when the scenario passed, throws
`ScenarioSkipped` with the reason when it does not run here, and throws anything else when it failed. A client scenario
also tells what it `requires` of the peripheral and the `mtu` it runs at; a server scenario what it requires of the
central and its MTU.

A host runs a scenario by calling `run()` on a thread that may block for as long as the scenario's timeout, or in a
browser by returning the promise of a coroutine that calls it, and reports a `ScenarioSkipped` the way it can. The
kaluga players are not scenarios: `KalugaTestPeripheral.play()` and `KalugaTestCentral.play()` skip the same way when
the run does not ask them to play.

Test discovery on Kotlin/Native and on the web targets only sees a test compilation, never a dependency, so the
module's own tests run the scenarios through one test line each:

```kotlin
class PeripheralDisconnectTest {
    @Test fun readsWritesAndNotifies() = runScenario(PeripheralDisconnectScenarios.readsWritesAndNotifies)
}
```

The test classes are in `commonTest`, which both the Android device tests and the Apple tests build on, so each
scenario keeps a name of its own in the reports of both. `ScenarioWrappersTest` fails when a registered scenario has no
test. The JVM host tests compile them too and report every scenario as skipped, as the Android platform reads its
switches from an instrumentation. The web fixtures compile the client test classes from the same files.

### The web fixtures

The web fixtures (`web/`, the project `:bluetooth:web-fixtures`) run the client scenarios in a browser. This module
cannot: it depends on the server module, which has no web target, and every target compiles `commonMain`. The web
fixtures compile this module's `commonMain` and client test classes again, from the same files, without the server side
(`Central*`, the kaluga players, `DeviceScenarios`), for a JS target. The sources it takes go into `webMain`, as the
platform's `actual` in `jsMain` needs an `expect` in a source set of its own; KSP's JS pass then generates from
`webMain`, so its output is registered there too, as a common source set cannot see what `jsMain` declares.

```
bluetooth/fixtures/web/
  build.gradle.kts            the sources it takes from ../src, the switches it hands to Karma
  karma.config.d/scenarios.js Mocha's timeout, the top-level page, the switch, the debugging port of Chrome
  src/jsMain/                 ChromePeripheralScenarioPlatform: Chrome's simulated adapter as the platform
  src/webTest/                how a browser test runs a scenario: a promise, and a logged skip
```

Without the switch, the browser tests and the Node tests of the web fixtures skip every scenario.

### The iOS host app

The iOS host app (`ios/`) runs every scenario and both kaluga players as an XCTest unit test, on an iOS device or on an
Apple Silicon Mac, which runs the iOS app as it runs an iPad app. Kotlin/Native compiles no XCTest bundle, and its test
binary for `iosArm64` is no app, so the scenarios reach XCTest through a framework: the module links its main source sets
for iOS into the static framework `BluetoothFixtures`, which the unit tests of the app link.

```
bluetooth/fixtures/ios/
  ScenarioHost.xcodeproj   the app ScenarioHost and its unit tests ScenarioTests, with the shared scheme ScenarioHost
  Host.xcconfig            the settings of both; includes Signing.xcconfig, which git ignores, when it is there
  App/                     the app: a window, and the Bluetooth usage description in its generated Info.plist
  Tests/ScenarioTests.m    the tests, created from the registry when XCTest loads the bundle
```

The project is plain Xcode, checked in, and needs no generator: its targets take every file in `App/` and `Tests/`, so a
new source file needs no change to the project. The search path of the framework follows the SDK, to the framework of
`iosArm64` or of `iosSimulatorArm64` in the module's build directory. The simulator build only compiles: the simulator
has no Bluetooth.

The tests are not written out one by one, as the registry is the one list of the scenarios. `XCTestHost.tests` in
`appleMain` lists each scenario as a test named as its test in `commonTest`, the class after the group and the method
after the scenario, and the players as `KalugaTestPeripheralTest.playTheTestPeripheral` and
`KalugaTestCentralTest.playTheTestCentral`, so a run reads the same as the Android and the macOS ones. The principal
class of the test bundle, which XCTest creates before it looks for tests, creates a test class for each of those classes,
with a method for each test. A method runs its test on a thread of its own and waits for it while XCTest keeps the main
run loop going, which CoreBluetooth and kaluga need; a `ScenarioSkipped` becomes an XCTest skip with its reason, a
failure an XCTest failure with the exception and its stack trace. The variable `KALUGA_BLUETOOTH_TEST_FILTER` selects the
tests, in the syntax of the macOS test binary's `--ktest_filter`; xcodebuild's `-only-testing:ScenarioTests/<class>[/<test>]`
works as well.

`script/run_bluetooth_ios_tests.sh [filter]` runs the tests the way the macOS test binary runs: it hands every
`KALUGA_BLUETOOTH_` variable of its environment to the tests (xcodebuild passes `TEST_RUNNER_<name>` to them as `<name>`),
the filter as `KALUGA_BLUETOOTH_TEST_FILTER`, and signs for the team and the bundle id in its environment, the tests
with `<bundle id>.tests`. The [scenario tasks](#the-scenario-tasks) with `IosOnMac` run it.

### Assertions

The scenarios assert with `kotlin.test`, which the module has in its main source sets, as `bluetooth/test-utils` and
`base/test-utils` do. A failed assertion is an `AssertionError` on every platform, so a host that is not a
`kotlin.test` runner, such as XCTest or a browser page, sees it as an exception thrown by `run()`.

## Switches

Every switch is read when a scenario starts. On Android they are instrumentation arguments, passed to Gradle as
`-Pandroid.testInstrumentationRunnerArguments.<name>=<value>`; on Apple they are environment variables of the test
process, which reach the tests of the iOS host app as `TEST_RUNNER_<name>` in the environment of xcodebuild.

| Android argument | Apple variable | Values | Effect |
|---|---|---|---|
| `netsimPeripheral` | `KALUGA_BLUETOOTH_TEST_PERIPHERAL` | `true`, `kaluga`, anything else | Runs the client scenarios against `peripheral.py` (`true`) or a kaluga server (`kaluga`); otherwise they skip |
| `netsimCentral` | `KALUGA_BLUETOOTH_TEST_CENTRAL` | `true`, `kaluga`, anything else | Runs the server scenarios against `central.py` (`true`) or a kaluga client (`kaluga`); otherwise they skip |
| `playTestPeripheral` | `KALUGA_BLUETOOTH_PLAY_TEST_PERIPHERAL` | `true` | `KalugaTestPeripheral` plays the test peripheral until no central has made a request for a minute (it fails if none does within ten minutes) |
| `playTestCentral` | `KALUGA_BLUETOOTH_PLAY_TEST_CENTRAL` | `true` | `KalugaTestCentral` plays the test central, serving each advertising server until none has advertised for a minute (it fails if none does within ten minutes) |
| (always on) | `KALUGA_BLUETOOTH_TEST_BEACON` | `true` | The scan scenarios may use the beacon, which needs a second controller for `peripheral.py` |
| `playerOn` | (none: kaluga plays for this Mac only on Android) | `android`, anything else | With `android`, the kaluga test peripheral is on Android, which may advertise under a new address each time it starts advertising (a phone does, the emulator on the air does not), so the client scenarios scan for it again before each connection |
| `class` | (use `--ktest_filter`) | a test class | Standard `AndroidJUnitRunner` argument: runs one class |
| (none) | `KALUGA_BLUETOOTH_TEST_FILTER` | a `--ktest_filter` | The tests the iOS host app lists; all of them without it |

In the browser tests of the web fixtures the one switch is `kalugaBluetooth.testPeripheral` in Karma's client
configuration, which `web/karma.config.d/scenarios.js` sets from the variable `KALUGA_BLUETOOTH_TEST_PERIPHERAL` of the
test task: `simulated` runs the client scenarios against the test peripheral on Chrome's simulated adapter, anything
else skips them.

The [scenario tasks](#running-locally) set these switches themselves and are configured with Gradle properties, on the
command line (`-P<name>=<value>`) or in `~/.gradle/gradle.properties`. A changed property makes a task run again, and
a task runs whenever it is asked for anyway, as it depends on the devices around it.

| Property | Tasks | Effect |
|---|---|---|
| `bluetooth.controller` | `…WithBumbleOnAir` and those with the emulator on the air, which fail without it | The bumble transport of a controller, such as `serial:/dev/cu.usbmodem0001`: the one the emulator is bridged to when the task has the emulator on the air, else the one the Python peer runs on |
| `bluetooth.peerController` | `androidEmulatorOnAir…WithBumbleOnAir`, which fail without it | The bumble transport of a second controller, for the Python peer while the emulator is bridged to the first |
| `bluetooth.python` | `…WithBumbleVirtual`, `…WithBumbleOnAir` and those with the emulator on the air | The Python with the requirements of the peers and the bridge installed (default `python3`) |
| `bluetooth.scenario` | all | One test class to run instead of all of the side's, such as `PeripheralLongValueTest`; the package may be left out |
| `bluetooth.chrome` | `chrome…` | The Chrome Karma starts, such as a Chrome for Testing binary; without it Karma looks for an installed Chrome |
| `bluetooth.webTarget` | `chrome…` | The web target of the web fixtures to run the browser tests on: `js` (the default and, for now, the only one) |
| `bluetooth.androidSerial` | those with the emulator on its virtual radio or with Android hardware | The adb serial of the device to use when several of the kind the task needs are attached |
| `bluetooth.avd` | those with the emulator on the air | The AVD to bridge when no emulator is running; a running emulator is bridged instead |
| `bluetooth.ios.team` | those with `IosOnMac`, which fail without it | The development team to sign the iOS host app for, which Xcode is signed in to |
| `bluetooth.ios.bundleId` | those with `IosOnMac`, which fail without it | The bundle id of the iOS host app, an App ID of that team or one automatic signing may register; its tests get `<bundle id>.tests` |

Environment variables of the scripts:

| Variable | Read by | Effect |
|---|---|---|
| `NETSIM` | `script/start_netsim_devices.sh` | The script does nothing unless it is `true` |
| `NETSIM_PYTHON` | `script/start_netsim_devices.sh` | The Python to run the peers with (default `python3`) |
| `NETSIM_LOG`, `NETSIM_CENTRAL_LOG` | `script/start_netsim_devices.sh` | Log files of `peripheral.py` and `central.py` (default `netsim_peripheral.log`, `netsim_central.log` in the working directory) |
| `GRADLEW`, `ADB`, `OUT` | `script/run_bluetooth_kaluga_peer_scenarios.sh` | The Gradle wrapper, the `adb` to use, and the log directory (default `build/bluetooth-kaluga-peer`) |
| `KEXE` | `script/run_bluetooth_kaluga_peer_scenarios.sh` | The linked macOS test binary; without it the script links the binary itself |
| `SCENARIOS_SERIAL`, `PLAYER_SERIAL` | `script/run_bluetooth_kaluga_peer_scenarios.sh` | The adb serials of the Android devices that run the scenarios and play the peer (default `ANDROID_SERIAL`) |
| `PYTHON`, `ADB`, `EMULATOR` | `script/run_with_bridged_emulator.sh` | The Python that runs the bridge, the `adb` and the `emulator` to use (defaults `python3`, `adb`, `emulator`) |
| `IOS_DESTINATION`, `IOS_TEAM`, `IOS_BUNDLE_ID` | `script/run_bluetooth_ios_tests.sh`, also through `script/run_bluetooth_kaluga_peer_scenarios.sh` | The UDID of the device to run the iOS host app on (this Mac's is the Provisioning UDID `system_profiler SPHardwareDataType` lists), the team to sign for (empty signs ad hoc) and the app's bundle id |
| `PYTHON` | `script/run_with_virtual_mac_bluetooth.sh` | The Python with bumble and capstone that runs the controller (default `python3`) |
| `IOS_DERIVED_DATA` | `script/run_bluetooth_ios_tests.sh` | xcodebuild's derived data (default `bluetooth/fixtures/build/ios`) |

`script/start_netsim_devices.sh` also takes options: `--only peripheral` or `--only central` starts one peer,
`--transport <transport>` starts it on that controller instead of the emulator's radio (the peripheral without a beacon),
`--peripheral-transport`, `--beacon-transport` and `--central-transport` start each on a controller of its own on one
link, such as the virtual controller's,
and a command after `--` runs once the peers are ready, after which the script stops them, also when the command fails
or the script is interrupted, and exits with the command's status.

Options of the Python peers (`--help` lists the defaults):

| Option | Peer | Effect |
|---|---|---|
| `--transport` | both | The bumble transport of the controller to run on; defaults to a device on the Android emulator's netsim radio |
| `--address`, `--name` | both | The address and name the peer uses |
| `--reach` | both | A public Bluetooth address; before anything else the peer asks that controller for its name over the radio and exits if it gets no answer |
| `--beacon-transport` | `peripheral.py` | The controller for the beacon; defaults to a second netsim device; `""` runs without a beacon, and the beacon commands only log |
| `--beacon-address`, `--beacon-name` | `peripheral.py` | The beacon's address and name |
| `--verbose` | both | bumble's debug log on stderr |

## Running locally

Commands are run from the repository root.

### Host tests

```sh
./gradlew :bluetooth:fixtures:testAndroidHostTest   # protocol vectors, registry, the schema check; the scenarios skip
./gradlew :bluetooth:core:testAndroidHostTest
./gradlew :bluetooth:client:testAndroidHostTest     # also runs androidHostAllocationTest
./gradlew :bluetooth:server:testAndroidHostTest
./gradlew :bluetooth:client:macosArm64Test          # CoreBluetoothFailureTest
./gradlew :bluetooth:fixtures:macosArm64Test        # without a switch every scenario skips, reported as passed
```

`./gradlew -p bluetooth testAndroidHostTest` runs the host tests of every Bluetooth module, as CI does per group.

### The schema

`python/bytes-layouts.json` is the schema the KSP pass exports for the control protocols. `checkSchemaExport` fails
when the checked-in file differs from a fresh export; it runs with `check`, `allTests` and `testAndroidHostTest`.
After changing a protocol, write the export there with:

```sh
./gradlew :bluetooth:fixtures:updateSchemaExport
```

### Python tests

The tests of the schema reader and of the bridge use only the standard library:

```sh
cd bluetooth/fixtures/python
python3 -m unittest
```

### Setting up the Python peers

`peripheral.py`, `central.py` and `bridge.py` need bumble and its gRPC dependencies, pinned in
`python/requirements.txt`. The peers use `X | None` annotations, so they need Python 3.10 or newer. Any virtualenv will
do, for example:

```sh
python3 -m venv ~/.venvs/kaluga-bluetooth
~/.venvs/kaluga-bluetooth/bin/pip install -r bluetooth/fixtures/python/requirements.txt
```

### The scenario tasks

Each device run is one task of the group "Bluetooth scenarios", named after where the scenarios run, which side runs and
what plays the peer. `AndroidEmulator` (on its netsim radio), `AndroidEmulatorOnAir` (bridged to a controller),
`AndroidHardware` (a physical Android device), `Mac`, `IosOnMac` (the iOS host app on this Mac), `MacVirtual`,
`IosOnMacVirtual` and `MacVirtualXCTest` (this Mac on a virtual controller: the test binary, the iOS host app, and a
macOS XCTest host) or `Chrome` (the browser tests of the web fixtures)
run them, and the peer is `BumbleVirtual` (the Python peers on the emulator's netsim radio or this Mac's virtual controller),
`BumbleOnAir` (a Python peer on a controller of its own), kaluga on another device: `Mac`, `AndroidHardware`,
`AndroidEmulator`, which can only play kaluga's part on the air, or `IosOnMac`, or `ChromeSimulated` (the test peripheral
on Chrome's simulated adapter). The build logic generates the tasks from that matrix, and
`./gradlew :bluetooth:fixtures:tasks --group "Bluetooth scenarios"` lists them. None is part of `check`, `allTests` or
`build`.

| Scenarios on \ peer | `BumbleVirtual` | `BumbleOnAir` | `Mac` | `AndroidHardware` | `AndroidEmulator` | `IosOnMac` | `ChromeSimulated` |
|---|---|---|---|---|---|---|---|
| `AndroidEmulator` | `androidEmulatorScenariosWithBumbleVirtual`, `androidEmulatorClientScenariosWithBumbleVirtual`, `androidEmulatorServerScenariosWithBumbleVirtual` | | | | | | |
| `AndroidEmulatorOnAir` | | `androidEmulatorOnAirClientScenariosWithBumbleOnAir`, `androidEmulatorOnAirServerScenariosWithBumbleOnAir` | `androidEmulatorOnAirClientScenariosWithMac`, `androidEmulatorOnAirServerScenariosWithMac` | `androidEmulatorOnAirClientScenariosWithAndroidHardware`, `androidEmulatorOnAirServerScenariosWithAndroidHardware` | | `androidEmulatorOnAirClientScenariosWithIosOnMac`, `androidEmulatorOnAirServerScenariosWithIosOnMac` | |
| `AndroidHardware` | | `androidHardwareClientScenariosWithBumbleOnAir`, `androidHardwareServerScenariosWithBumbleOnAir` | `androidHardwareClientScenariosWithMac`, `androidHardwareServerScenariosWithMac` | | `androidHardwareClientScenariosWithAndroidEmulator`, `androidHardwareServerScenariosWithAndroidEmulator` | `androidHardwareClientScenariosWithIosOnMac`, `androidHardwareServerScenariosWithIosOnMac` | |
| `Mac` | | `macClientScenariosWithBumbleOnAir`, `macServerScenariosWithBumbleOnAir` | | `macClientScenariosWithAndroidHardware`, `macServerScenariosWithAndroidHardware` | `macClientScenariosWithAndroidEmulator`, `macServerScenariosWithAndroidEmulator` | | |
| `IosOnMac` | | `iosOnMacClientScenariosWithBumbleOnAir`, `iosOnMacServerScenariosWithBumbleOnAir` | | `iosOnMacClientScenariosWithAndroidHardware`, `iosOnMacServerScenariosWithAndroidHardware` | `iosOnMacClientScenariosWithAndroidEmulator`, `iosOnMacServerScenariosWithAndroidEmulator` | | |
| `Chrome` | | | | | | | `chromeClientScenariosWithChromeSimulated` |
| `MacVirtual` | `macVirtualScenariosWithBumbleVirtual`, `macVirtualClientScenariosWithBumbleVirtual`, `macVirtualServerScenariosWithBumbleVirtual` | | | | | | |
| `IosOnMacVirtual` | `iosOnMacVirtualScenariosWithBumbleVirtual`, `iosOnMacVirtualClientScenariosWithBumbleVirtual`, `iosOnMacVirtualServerScenariosWithBumbleVirtual` | | | | | | |
| `MacVirtualXCTest` | `macVirtualXctestScenariosWithBumbleVirtual`, `macVirtualXctestClientScenariosWithBumbleVirtual`, `macVirtualXctestServerScenariosWithBumbleVirtual` | | | | | | |

The empty cells cannot be: the Python peers reach a virtual radio or controller and nothing else does, Chrome's simulated peripheral
reaches only that Chrome and nothing else reaches it, one machine cannot be both ends, `Mac` and `IosOnMac` share this
Mac's one Bluetooth controller, and Android hardware against Android hardware would need a second device. Chrome only runs the client scenarios, as Web Bluetooth has no server. A test of the build logic checks that
this table names exactly the tasks the build registers.

A task first checks what it needs, and fails with what is missing: the device of the kind it runs on (an emulator is no
`AndroidHardware`, and the other way round; with several of that kind, pick one with `bluetooth.androidSerial`),
Bluetooth on Android hardware and on the Mac (the emulator's is turned on), the controllers, a Python that has
bumble, and the team and bundle id of the iOS host app. It starts the peers, waits until each is ready, runs the
scenarios and stops the peers when they end, also when they fail or the build is stopped. On Android it runs
`connectedAndroidDeviceTest` in a nested Gradle build with the switches; on the Mac it runs the linked test binary, or the
iOS host app through `script/run_bluetooth_ios_tests.sh`. With the emulator on the air it does all of that inside
`script/run_with_bridged_emulator.sh` (see [the emulator on the air](#the-emulator-on-the-air)), and on a virtual
controller inside `script/run_with_virtual_mac_bluetooth.sh` (see [on a virtual controller](#on-a-virtual-controller)). The peers', the
bridge's and the emulators' logs are in `bluetooth/fixtures/build/bluetooth-scenarios/<task>/`.

The examples below take the properties from the command line; put `bluetooth.python` and `bluetooth.controller` in
`~/.gradle/gradle.properties` to leave them off.

### Emulator scenarios

Start an Android emulator whose system image has the virtual Bluetooth radio (CI uses API 36 `google_apis`), with
`-no-snapshot`: Bluetooth does not come up on an emulator booted from a snapshot. Then run the client and the server
scenarios against both peers in one test run, as CI does, or one side against its peer:

```sh
./gradlew :bluetooth:fixtures:androidEmulatorScenariosWithBumbleVirtual -Pbluetooth.python=$HOME/.venvs/kaluga-bluetooth/bin/python
./gradlew :bluetooth:fixtures:androidEmulatorClientScenariosWithBumbleVirtual -Pbluetooth.python=…
./gradlew :bluetooth:fixtures:androidEmulatorServerScenariosWithBumbleVirtual -Pbluetooth.python=…
```

The task starts the peers with `script/start_netsim_devices.sh`, which enables Bluetooth on the emulator first. A peer
finds netsim through the `netsim.ini` file that netsimd writes to the temporary directory, which could name another
netsimd than the emulator's; the peer would then advertise or scan on a radio of its own. So the script passes each
peer the emulator's Bluetooth address (`settings get secure bluetooth_address`) as `--reach`, and the peer first asks
that controller for its name over the radio and exits if no answer comes within five seconds. A peer is ready when it
advertises or scans after that answer. The script starts a peer that does not get ready up to three times, then fails
with the peer's log, the `netsim.ini` files it can see and the running netsimd processes.

The Kotlin side logs to logcat under the tags `PeripheralTest` and `CentralTest`.

By hand, for debugging the peers: `NETSIM=true NETSIM_PYTHON=… script/start_netsim_devices.sh` starts both and returns
once they are ready, leaving them running, as CI does; stop them yourself when you are done. Then run
`./gradlew :bluetooth:fixtures:connectedAndroidDeviceTest` with `-Pandroid.testInstrumentationRunnerArguments.netsimPeripheral=true`
and `-Pandroid.testInstrumentationRunnerArguments.netsimCentral=true`, and `script/record_logcat.sh <file>` beforehand
for the device's log beside theirs. To run one peer in the foreground instead, start it directly, for example
`~/.venvs/kaluga-bluetooth/bin/python bluetooth/fixtures/python/peripheral.py`. CI runs the whole group:
`./gradlew -p bluetooth connectedAndroidTest` with both switches.

### macOS scenarios

You need:

- an Apple Silicon Mac with Bluetooth on (the Apple test target is `macosArm64`);
- an HCI controller bumble can drive, connected to the Mac and in radio range of the Mac's own radio, for the peer.
  A controller on a serial port takes the transport `serial:<port>`; bumble's documentation lists its other
  transports;
- Bluetooth permission, in the macOS privacy settings, for the app the build is started from, such as the terminal.
  The test binary inherits it and fails with "Bluetooth is not authorized for this process" without it.

```sh
./gradlew :bluetooth:fixtures:macClientScenariosWithBumbleOnAir -Pbluetooth.controller=serial:<port> -Pbluetooth.python=…
./gradlew :bluetooth:fixtures:macServerScenariosWithBumbleOnAir -Pbluetooth.controller=serial:<port> -Pbluetooth.python=…
```

The task links the module's macOS test binary, starts `peripheral.py` or `central.py` on the controller, runs
`bluetooth/fixtures/build/bin/macosArm64/debugTest/test.kexe` with the switch and a `--ktest_filter` on the side's test
classes, and stops the peer. The peripheral has no beacon, so the scan scenarios skip. The filter also leaves out the
two Insufficient Authentication scenarios of `PeripheralErrorResponseTest`, as CoreBluetooth answers that error by
trying to pair with the peripheral.

The scenarios log to stdout with the prefixes `[PeripheralTest]` and `[CentralTest]`. A skipped scenario passes on
Apple: check for `skipped:` lines.

By hand, with a second controller for the beacon: start
`~/.venvs/kaluga-bluetooth/bin/python bluetooth/fixtures/python/peripheral.py --transport serial:<port> --beacon-transport serial:<second port>`,
link the binary with `./gradlew :bluetooth:fixtures:linkDebugTestMacosArm64`, and run it with
`KALUGA_BLUETOOTH_TEST_PERIPHERAL=true KALUGA_BLUETOOTH_TEST_BEACON=true` and a filter such as
`--ktest_filter='com.splendo.kaluga.bluetooth.fixtures.PeripheralScanTest.*'`. Without `--beacon-transport`, the
script tries to open its default beacon device on the netsim radio, which needs the emulator.

### iOS on this Mac

The iOS host app runs on this Mac's own Bluetooth, against the same peers as the macOS scenarios. You need:

- what the [macOS scenarios](#macos-scenarios) need but the permission: an Apple Silicon Mac with Bluetooth on, and a
  controller for the peer;
- Xcode, signed in to a development team (Settings, Accounts), with this Mac registered as a device of that team.
  Xcode registers it on the first run of an app on "My Mac (Designed for iPad)" with automatic signing, or a run of
  xcodebuild with `-allowProvisioningDeviceRegistration`; the tasks do not register devices;
- a bundle id for the app, `-Pbluetooth.ios.bundleId`: an App ID of the team, or a new one, which automatic signing
  registers with the team on the first run. The tests get `<bundle id>.tests`;
- Bluetooth permission for the app. A first run asks, as "<app> would like to use Bluetooth", and the tests wait up to
  two minutes for someone to allow it; the run fails without it. macOS keeps the answer for the bundle id, so keep the
  same one between runs; it is under Privacy & Security, Bluetooth in the system settings.

```sh
./gradlew :bluetooth:fixtures:iosOnMacClientScenariosWithBumbleOnAir -Pbluetooth.controller=serial:<port> -Pbluetooth.python=… -Pbluetooth.ios.team=<team id> -Pbluetooth.ios.bundleId=<bundle id>
./gradlew :bluetooth:fixtures:iosOnMacServerScenariosWithBumbleOnAir -Pbluetooth.controller=serial:<port> -Pbluetooth.python=… -Pbluetooth.ios.team=<team id> -Pbluetooth.ios.bundleId=<bundle id>
```

The task links the framework of `iosArm64`, starts the peer, and runs `script/run_bluetooth_ios_tests.sh` on this Mac,
whose destination is the Provisioning UDID `system_profiler SPHardwareDataType` lists, with the switch and the filter the
macOS task passes the test binary. xcodebuild builds and signs the app and its tests in `build/ios`, installs them and
reports each test: a skip as `Test skipped - <reason>`, a failure with its message, and the counts as
`Executed <n> tests, with <k> tests skipped and <f> failures`. The result bundle is in `build/ios/Logs/Test`.

The app's CoreBluetooth is the Mac's: these runs show that the iOS binary, the host app and its tests work, not what
iOS's Bluetooth stack answers. An iOS device takes the same app, tests and script; only the destination changes, to the
UDID of the device, which needs to be registered with the team, in developer mode, and to have answered the same
Bluetooth prompt.

In Xcode, after `./gradlew :bluetooth:fixtures:linkDebugFrameworkIosArm64`, open `ios/ScenarioHost.xcodeproj` with
`DEVELOPMENT_TEAM` and `KALUGA_SCENARIOS_BUNDLE_ID` set in `ios/Signing.xcconfig`, and give the switches to the test
action of the scheme as environment variables, without committing them.

### On a virtual controller

`MacVirtual` and `IosOnMacVirtual` run the macOS test binary and the iOS host app with no Bluetooth hardware: bluetoothd
is switched to a software controller of bumble's, and the Python peers run on controllers on the same link. That is how
CI runs the macOS scenarios on a hosted macOS runner, which has no radio. The switch is a library inserted into
bluetoothd, which macOS only accepts with SIP off, so these tasks are for such a Mac: a hosted GitHub Actions runner, or a
VM with SIP off. They need sudo without a password and a Python with bumble and capstone (`pip install capstone` next to
the requirements). `IosOnMacVirtual` also needs a Mac that runs the iOS host app: signed for a team that has this Mac
registered, or ad hoc where Gatekeeper allows that. A hosted runner's Gatekeeper refuses an ad-hoc signed iPad app; a VM
booted with `amfi_get_out_of_my_way=1` launches one, but the task has not been run on such a VM yet.

```sh
./gradlew :bluetooth:fixtures:macVirtualScenariosWithBumbleVirtual -Pbluetooth.python=…
./gradlew :bluetooth:fixtures:iosOnMacVirtualScenariosWithBumbleVirtual -Pbluetooth.python=…
./gradlew :bluetooth:fixtures:macVirtualXctestScenariosWithBumbleVirtual -Pbluetooth.python=…
```

`MacVirtualXCTest` runs the scenarios as the unit tests of a macOS XCTest host, which exercises the same XCTest bridge as
the iOS host (`ios/Tests/ScenarioTests.m`) on a host CI can build and launch without a device or a signature:
`script/run_bluetooth_macos_xctest_tests.sh` generates `macos/ScenarioHost.xcodeproj` with `xcodegen` from
`macos/project.yml` (reusing the iOS host's app and test sources, not committed) and runs it against the macosArm64
framework. It needs `xcodegen` (such as `brew install xcodegen`); the CoreBluetooth it drives is still the Mac's.

The task runs everything inside `script/run_with_virtual_mac_bluetooth.sh`, which:

- reads the two addresses the library writes to from this Mac's own bluetoothd (`.github/bt-virtual/derive_offsets.py`)
  and builds the library;
- starts the controller (`.github/bt-virtual/fifo_controller.py`) on two FIFOs for bluetoothd, with a controller on the
  same link for the peripheral, its beacon and the central, each served on a local port;
- allows Bluetooth to the test binary by its path and code signature, or to the iOS host app by its bundle id, in the
  TCC stores (`.github/bt-virtual/tcc-grant.sh`), so no prompt appears;
- restarts bluetoothd with the library, waits until it has set the controller up, and runs the peers and the scenarios;
- afterwards, also on failure, stops the controller and restarts bluetoothd on the Mac's own controller.

The macOS test binary runs through a small launcher that makes it its own responsible process, so that macOS checks its
own grant rather than that of the Gradle daemon. Without `-Pbluetooth.ios.team` the iOS host app is signed ad hoc:
`script/run_bluetooth_ios_tests.sh` builds it unsigned and signs it with an application identifier of a placeholder team,
which the app sandbox of an iPad app on a Mac needs. `-Pbluetooth.ios.team` signs it for that team instead, and
`-Pbluetooth.ios.bundleId` defaults to `com.splendo.kaluga.bluetooth.scenarios`. bluetoothd's traffic with the controller
is in the task's log directory as `controller.log`.

### Android hardware scenarios

The same peers on a controller next to this machine, with the scenarios on an Android device that `adb` talks to, in
radio range, with Bluetooth on:

```sh
./gradlew :bluetooth:fixtures:androidHardwareClientScenariosWithBumbleOnAir -Pbluetooth.controller=serial:<port> -Pbluetooth.python=…
./gradlew :bluetooth:fixtures:androidHardwareServerScenariosWithBumbleOnAir -Pbluetooth.controller=serial:<port> -Pbluetooth.python=…
```

The scan scenarios are left out unless `bluetooth.scenario` names them, as on Android they count on the beacon, which
needs a second controller.

### The emulator on the air

The tasks with `AndroidEmulatorOnAir` or the peer `AndroidEmulator` put the emulator's Bluetooth stack on a USB
controller next to this machine, which `bluetooth.controller` names, so the emulator runs the scenarios or plays the
peer over a real radio:

```sh
./gradlew :bluetooth:fixtures:androidEmulatorOnAirClientScenariosWithMac -Pbluetooth.controller=serial:<port> -Pbluetooth.python=…
./gradlew :bluetooth:fixtures:macServerScenariosWithAndroidEmulator -Pbluetooth.controller=serial:<port> -Pbluetooth.python=…
./gradlew :bluetooth:fixtures:androidEmulatorOnAirClientScenariosWithBumbleOnAir -Pbluetooth.controller=serial:<port> -Pbluetooth.peerController=serial:<second port> -Pbluetooth.python=…
```

An emulator takes its controller when it starts, and only one emulator runs at a time, so these tasks swap the
emulator that runs for a bridged one and back, through `script/run_with_bridged_emulator.sh`:

- It records the running emulator's AVD and command line and whether its Bluetooth is on, and stops it. It refuses to
  start next to more than one emulator, next to one that is bridged already, or on a controller another process holds.
  When no emulator runs it bridges the AVD `bluetooth.avd` names, and starts none afterwards.
- It starts `python/bridge.py` on the controller and the same AVD with `-no-snapshot` (Bluetooth does not come up on an
  emulator booted from a snapshot) and `-packet-streamer-endpoint localhost:<port>`, which hands the emulator's HCI to
  the bridge in place of netsim's virtual controller. It waits for the boot and turns Bluetooth on.
- It runs the task's command with `ANDROID_SERIAL` naming the bridged emulator.
- Afterwards, also when the scenarios fail or the build is stopped, it stops the bridged emulator and the bridge, and
  starts the emulator that ran before with its own command line, waiting until it has booted and its Bluetooth is as it
  was. A watchdog does the same if the script is killed without running its exit trap, so neither the bridge nor the
  bridged emulator outlives the task.

`emulator-command-lines.txt` in the task's log directory has the command lines before, bridged and after;
`bridge.log` and `bridge.btsnoop` what went over HCI.

The controller is LE-only and Android's stack expects a dual-mode one, so `bridge.py` answers some commands itself: the
BR/EDR and local information commands of `python/bridge-answers.json`, a command the controller rejects as unknown (as a
Command Complete instead of the controller's Command Status), and the stack's scan commands while it stops the stack's
scan around a connection attempt, as the controller refuses to initiate while it scans. The tasks also pass it
`--refuse-connection-updates`: now and then a link ended at the supervision timeout right after it moved from the 7.5 ms
interval Android asks for during discovery to a longer one, with the emulator as central against a Mac and as peripheral
against an Android phone. With the bridge refusing the emulator's updates and answering the other side's requests for
new parameters with a negative reply, the link keeps the interval it was created with.

Against `BumbleOnAir` the Python peer needs a second controller, `bluetooth.peerController`, as the emulator has the
first. By hand: `script/run_with_bridged_emulator.sh --controller serial:<port> -- <command>` runs any command with the
emulator on the air, with `PYTHON`, `ADB` and `EMULATOR` set as needed.

### Kaluga as the peer

These run the client or the server scenarios between two devices in radio range, with kaluga playing the peer on the
other one, for example:

```sh
./gradlew :bluetooth:fixtures:androidHardwareClientScenariosWithMac   # client scenarios on Android, the Mac plays the test peripheral
./gradlew :bluetooth:fixtures:macClientScenariosWithAndroidHardware   # client scenarios on the Mac, Android plays the test peripheral
./gradlew :bluetooth:fixtures:androidHardwareServerScenariosWithMac   # server scenarios on Android, the Mac plays the test central
./gradlew :bluetooth:fixtures:macServerScenariosWithAndroidHardware   # server scenarios on the Mac, Android plays the test central
```

and the same with the emulator on the air in place of the Android device or the Mac, such as
`androidHardwareServerScenariosWithAndroidEmulator` (see [the table](#the-scenario-tasks)). They need the devices in
radio range with Bluetooth on: an Android device that `adb` talks to, the emulator on the air (see
[the emulator on the air](#the-emulator-on-the-air)), an Apple Silicon Mac with Bluetooth permission for the app the
build runs in (see [macOS scenarios](#macos-scenarios)) or for the iOS host app (see [iOS on this Mac](#ios-on-this-mac)).
No Python peer is involved.

The tasks link the module's macOS test binary when the Mac takes part, or its iOS framework when the iOS host app does,
and run `script/run_bluetooth_kaluga_peer_scenarios.sh`, which can also be run by hand, as
`script/run_bluetooth_kaluga_peer_scenarios.sh [--player android|macos|ios] client|server android|macos|ios [test class]`,
with the player by default on the end the scenarios do not run on (the macOS test binary for scenarios on Android), and
`SCENARIOS_SERIAL` and `PLAYER_SERIAL` naming the Android devices when both ends are Android. It clears and records the
logcat of each Android device, then starts the player first: on the Mac by running the test binary or the tests of the
iOS host app with the play variable and a filter on the player's test class, on Android by installing the device tests
with `installAndroidDeviceTest` and running that class with the play argument through `am instrument`, so a second
Gradle build can run the scenarios meanwhile. Once the player logs that it plays (`playing the test peripheral` /
`playing the test central`, waiting up to ten minutes), it runs the scenarios with the switch set to `kaluga`: on Android
through `connectedAndroidDeviceTest`, where the scenarios of the other side skip as nobody plays their peer, on the Mac
through the test binary or the iOS host app. A player on the Mac is stopped when the scenarios are done; one on Android
ends after a minute without requests, and the script waits for it and uninstalls the device tests.
Interrupted, the script stops both. It exits non-zero when the scenarios or the Android player failed.

Logs go to `<client|server>-on-<side>-*` in the task's log directory (`build/bluetooth-kaluga-peer` when the script runs
by hand): `scenarios-logcat.txt` and `player-logcat.txt` from the Android devices, `player.log` with the player's
output, and `scenarios.log` with the scenarios' output when they run on the Mac. Expect many skips in these runs; see
[the scenario groups](docs/scenarios.md#scenario-groups).

### Chrome scenarios

The client scenarios run in Chrome against the test peripheral on the browser's simulated adapter. No radio, controller,
device or Python is involved, only a Chrome that Karma can start, such as Chrome for Testing:

```sh
./gradlew :bluetooth:fixtures:chromeClientScenariosWithChromeSimulated -Pbluetooth.chrome=<path to the Chrome binary>
```

```mermaid
sequenceDiagram
  participant T as scenario task
  participant S as page server (build logic)
  participant K as nested build: Karma
  participant C as Chrome
  T->>S: start, with a free debugging port
  T->>K: jsBrowserTest of the web fixtures, with the port and the switch
  K->>C: start, headless, debugging on the port
  S->>C: GET /json/version, /json/list until the test page is there
  S->>C: browser: BluetoothEmulation, the adapter and the test peripheral
  S->>C: page: DeviceAccess.enable, Runtime.enable
  loop every 200 ms
    S->>C: page: set the ready flag, press an unpressed picker button (user gesture)
  end
  C->>S: DeviceAccess.deviceRequestPrompted
  S->>C: DeviceAccess.selectPrompt: the test peripheral, by its address
  C->>S: each connection, discovery, read, write, subscription of the page
  S->>C: the test peripheral's answer, now or when a held answer is released
  K-->>T: the tests are done
  T->>S: stop
```

The task picks a free port for Chrome's debugging connection, starts the page server of the build logic
(`ChromePageServer`) and runs `:bluetooth:web-fixtures:jsBrowserTest --rerun` in a nested Gradle build, passing the
port, the switch and `bluetooth.chrome` as properties, which the test task hands to Karma as environment variables.
Karma starts Chrome headless, with that debugging port, and runs the tests in its top-level page.

The page server talks the DevTools protocol itself, on the JDK's HTTP client and web socket, with no browser
automation library. It polls the debugging port until Chrome answers and the test page is listed, then opens two
connections: to the browser, where the `BluetoothEmulation` domain lives, and to the page, for `DeviceAccess` and
`Runtime`. It sets up the simulated adapter with the test peripheral (`SimulatedPeripheral`) before it tells the page
anything, so the order in which Karma, the page and the server start does not matter: the page cannot get ahead. The
page's platform waits, before each scan, for the flag the server sets on the page's global object
(`kalugaBluetoothDebuggingConnection`), failing after two minutes, as a scan before the adapter is simulated would reach
the machine's own adapter. `requestDevice` needs a user gesture, which the server gives by pressing the "Add Device"
button of kaluga's Web Bluetooth scanner (`.kaluga-bluetooth-button`, the default class prefix) in a `Runtime.evaluate`
with `userGesture`; it does not wait for the press, as the chooser the press opens is answered over the same connection.
The chooser lists the simulated peripheral without its name, so the server picks it by its address, which is its id
there. When a connection is lost, as when Karma starts its browser again, the server attaches again; it stops when the
tests end, and the task reports what went wrong on its side after the tests' own result.

The simulated adapter answers nothing itself: it reports every connection, service discovery, read, write and
(un)subscription of the page to the debugging connection and waits for its answer, which is where the test peripheral is
played. The adapter is not told when the page disconnects, so the peripheral resets its values and forgets held answers
when the next connection starts.

The task lists the skipped scenarios by reason once the tests are done; a browser test that skips passes. `chrome.log`
in the task's log directory has what the page server did, `page.log` the page's console, with the scenarios' own log
lines and Karma's results. With `bluetooth.scenario` the task runs one test class. The web target is `js`;
`bluetooth.webTarget` exists for a `wasmJs` target the web fixtures do not have yet.

## CI

The scenarios run in the `Android Emulator tests` workflow (`.github/workflows/emulator.yaml`), on pull requests and on
manual dispatch. A dispatch takes a feature group directory to limit the run to (blank runs all) and can record video.

```mermaid
flowchart TD
  build["build: prebuild, list the feature groups"]
  avd["avd: create the emulator images"]
  subgraph leg["test: one leg per feature group and API level"]
    direction TB
    venv["bluetooth at API 36 only: install the Python peers"] --> boot["boot the emulator"]
    boot --> start["start_netsim_devices.sh: Bluetooth on, peers started, each proven on the emulator's radio"]
    start --> run["connectedAndroidTest, with the scenario switches"]
    run --> up["on failure: reports, peer logs, logcat, netsimd logs"]
  end
  build --> leg
  avd --> leg
  leg --> clean["cleanup-caches"]
```

- `build` prebuilds the workspace and lists the feature groups for the matrix (`hud` excluded).
- `avd` creates the emulator images once per run and shares them with the test legs through a per-run cache.
- `test` runs one leg per feature group at API 36 with `google_apis` x86_64 images. For the `bluetooth` group the leg
  sets `NETSIM=true`; every other leg sets it to `false`.
  - When `NETSIM` is `true`, it creates a virtualenv and installs `bluetooth/fixtures/python/requirements.txt`, then
    exports `NETSIM_PYTHON`.
  - It boots the emulator with `-no-snapshot` when `NETSIM` is `true` (Bluetooth does not come up on an emulator booted
    from a snapshot) and `-no-snapshot-save` otherwise.
  - Inside the emulator step it runs `script/check_emulator.sh` (waits for boot), `script/record_logcat.sh`,
    `script/start_netsim_devices.sh` and then `./gradlew -p <group> connectedAndroidTest` with `netsimPeripheral` and `netsimCentral` set to `$NETSIM`, which
    runs this module's device tests among the group's others.
  - On failure it uploads the leg's logcat and the connected test reports and results of the group, this module's
    among them, and on a `NETSIM` leg also an artifact with `netsim_peripheral.log`, `netsim_central.log` and
    netsimd's own logs. A manual run with the `logcat` input on uploads the logcat of passing legs too.
- `cleanup-caches` deletes the per-run caches.

The host tests run in other workflows: `android.yaml` runs `testDebugUnitTest testAndroidHostTest` for the whole
repository, which includes this module's protocol vectors and the schema check; `apple.yaml` runs the Apple tests per
feature group where the group supports the target, in which the scenarios skip; `js.yaml` runs `jsNodeTest` and
`wasmJsNodeTest`, which this module has none of, and in which the web fixtures skip every scenario.

The scenarios on CoreBluetooth run in the `macOS Bluetooth on a virtual controller` workflow
(`.github/workflows/macos_bluetooth_virtual.yaml`) on hosted macOS runners: `macVirtualScenariosWithBumbleVirtual`, see
[on a virtual controller](#on-a-virtual-controller). On a failure it uploads the task's logs and the test results.

CI does not cover the iOS host app, which Gatekeeper does not let run ad hoc on a hosted runner, the scenarios on the
Mac's own radio, the kaluga-peer scenarios, the scenarios on a physical Android device,
the emulator on the air or another API level, or the Python tests.
