# The device scenarios

How the scenarios of the [Bluetooth fixtures](../README.md) work: the peers they run against, the protocols they steer
them with, what they need from the platform, and what each group of scenarios covers. Paths are relative to the
module, `bluetooth/fixtures`.

## The peers

**The test peripheral** (`TestPeripheral`) is what the client scenarios connect to. It serves:

- a main service with a `data` characteristic (read, write, notify), a `control` characteristic (write), an `error`
  characteristic whose reads and writes can be made to fail with an ATT error, an indicate-only characteristic, a `long`
  characteristic for long reads and writes, and a `sink` characteristic for writes without response;
- a twin service with two characteristics that share one UUID;
- an extra service that it only adds while connected, on command;
- optionally a beacon: a second, non-connectable device that only advertises a service UUID and service data, with its
  name and manufacturer data in the scan response.

The UUIDs and initial values are in `TestPeripheral.kt`, which every player of the peripheral serves. Three players
exist: `python/peripheral.py` on bumble (`TestPeripheral.Player.Script`), `KalugaTestPeripheral`, a kaluga
`BluetoothServer` (`TestPeripheral.Player.Kaluga`), and `SimulatedPeripheral` of the build logic, a peripheral of
Chrome's simulated adapter played over the browser's debugging connection (`TestPeripheral.Player.Simulated`). The
build logic repeats the UUIDs and values, as `peripheral.py` does, and reads the commands by the exported schema.

`peripheral.py` resets everything a command armed when a connection starts, and ends it with the link: held answers
stay unanswered, pending timers are cancelled and the extra service is removed again. It rejects every pairing request,
so an ATT authentication error never leads to a bond. An MTU cap applies to the exchange of the next connection only.

The simulated peripheral serves the main and the twin service, without the extra service or a beacon. Chrome asks the
debugging connection to answer every connection, discovery, read, write and (un)subscription of the page, so a held
answer is simply one not given yet. Chrome does not tell it when the page disconnects, nor ask it again when the page
reconnects to a peripheral it simulates as connected to the system, so it resets its values and forgets held answers on
the `Reset` command every connection of the scenarios starts with, and on a connection it is asked for.

**The test central** (`TestCentral`) is what the server scenarios' server serves. The scenario's server advertises the
central's service, with a `control` characteristic the central subscribes to, a `result` characteristic it writes its
answers to, and the characteristics the scenarios target: `typed` (decodes writes as a `Record`), `raw`, `notify`,
`both` (notifies and indicates) and `indicate` (indicates only). The
central scans for a connectable device advertising that service, connects, discovers, subscribes to `control` and
carries out every instruction notified there, answering each with a result. When the link ends `central.py` scans again,
so each scenario gets a fresh connection by advertising. The two players are `python/central.py` on bumble
(`TestCentral.Player.Script`) and `KalugaTestCentral`, a kaluga `BluetoothClient` (`TestCentral.Player.Kaluga`).

## Control protocols

Each scenario steers its peer through a control characteristic:

- The client scenarios write a `TestPeripheral.Command` to the peripheral's `control` characteristic: reset, hold the
  answer to the next read or CCCD write, drop the link (at once or once a held request arrives), notify or indicate a
  value, answer with an ATT error, notify a burst, set the long value, notify a twin, change the services, start or stop
  the beacon, notify a value of a given length, cap the next connection's MTU. `TestPeripheral.kt` documents each one.
  A command that holds back an answer has to be armed before the request it holds, because the client sends one ATT
  request at a time.
- The server scenarios notify a `TestCentral.Message` on the central's `control` characteristic: an id and an
  `Instruction` (stage bytes, clear them, write them, send one prepared write, execute or cancel the queue, disconnect,
  subscribe, unsubscribe, request an MTU, write a Client Characteristic Configuration value of the scenario's choosing,
  hold back the confirmation of the next indication for a while, then confirm, disconnect or keep holding).
  The central answers with a `TestCentral.Report` written to `result`: `Result` (the message id, a status and data),
  `Forwarded` (a notification or indication it received, and which of the two) or `Confirming` (written, and
  answered, right before it sends a confirmation it held back, so a scenario can tell whether `notifyAll` returned
  before or after that confirmation without comparing clocks). Before any instruction it writes `Ready`, once its own
  stack reports the subscription to `control` done, and the server sends its first instruction only after that: an
  Android central was seen to report a notification sent in the instant it subscribed before the subscription. A status is 0 for success,
  the ATT error code, or one of the codes `TestCentral` defines for an echo mismatch in a prepared write, a missing
  target and any other failure. An instruction can stage at most one notification at the default MTU minus the
  message header (`TestCentral.STAGE_SIZE`), so `CentralSession.stage` splits longer values.

A client scenario and its peripheral, here a read that is in flight when the link drops:

```mermaid
sequenceDiagram
  participant S as Client scenario
  participant K as kaluga client
  participant P as Test peripheral
  S->>K: write Command.HoldRead to control
  K->>P: ATT write
  P-->>K: write response
  S->>K: write Command.DropWhenHeld to control
  K->>P: ATT write
  P-->>K: write response
  S->>K: read data
  K->>P: ATT read
  Note over P: holds the answer, then drops the link
  P--xK: link ends
  K-->>S: DeviceUnavailable
```

A server scenario and its central, here a write the server's handler answers:

```mermaid
sequenceDiagram
  participant S as Server scenario
  participant K as kaluga server
  participant C as Test central
  C->>K: connect, discover, subscribe to control
  C->>K: write Report.Ready to result
  S->>K: notify Message(id, Stage bytes) on control
  K->>C: notification
  C->>K: write Report.Result(id) to result
  S->>K: notify Message(id, Write target) on control
  K->>C: notification
  C->>K: ATT write to the target
  K-->>C: the handler's answer
  C->>K: write Report.Result(id, status) to result
  K-->>S: the report
```

The protocols are `@BytesLayout` interfaces, which the [bytes code generator](../../../bytes/plugin/) turns into data
classes and views. `Command`, `Instruction` and `Report` are sealed layouts: a one-byte discriminator from
`@SerializedByteValue`, then the option's fields little-endian, with `@Unsized` byte arrays running to the end of the
value. The options without fields (`Reset`, `StartBeacon`, `StopBeacon`, `Clear`, `Disconnect`, `Confirming`, `Ready`) are
hand-written objects; `Report.Result` is the `@Fallback`, whose `@Discriminator` is the message id. Each option has an
`invoke` in its companion, so a scenario writes `Command.HoldRead(releaseAfter = 700.milliseconds)` and gets the
generated data class. Values are written through the generated frames and views (`Command.encode()`, `Message.encode()`,
`Report.encode()`) and read in place through them: the kaluga players read a command or a message through
`TestPeripheralCommandFrame` and `TestCentralMessageView`, the server scenarios a report through `TestCentralReportFrame`.

```mermaid
flowchart LR
  kt["@BytesLayout protocols in Kotlin"]
  gen["generated data classes, frames and views"]
  json["python/bytes-layouts.json: the exported schema"]
  py["bytes_layout.py: builds the codecs at start-up"]
  vec["bytes-layouts-vectors.json: shared byte vectors"]
  kt --> gen
  kt -. exported by KSP as .-> json
  json --> py
  py --> scripts["peripheral.py and central.py"]
  gen --> kaluga["Scenarios and kaluga players"]
  vec --> ktTest["ControlProtocolVectorsTest"]
  vec --> pyTest["test_bytes_layout.py"]
  gen --> ktTest
  py --> pyTest
```

The Python peers do not repeat these layouts. They load `python/bytes-layouts.json`, the schema in the
`kaluga-bytes-layout` format that the KSP pass exports for the module (`exportSchema`), through `bytes_layout.py`. That
reader supports only what the protocols use (structures, sealed types with a one-byte discriminator and a fallback,
whole numbers, byte lists to the end of the value) and raises `UnsupportedLayout` on anything else, so a schema that
outgrows it fails when a script starts rather than misreading a message. `checkSchemaExport` keeps the checked-in file
equal to a fresh export, and `updateSchemaExport` writes it.

`bytes-layouts-vectors.json` pins how both sides read the schema to the same bytes. Each vector names a value (for
example `Command.HoldRead`), its layout, its bytes in hex and its decoded value:

- `ControlProtocolVectorsTest` (`androidHostTest`) holds the Kotlin value of every vector. It checks that the vector
  names and its values match one to one, that each value encodes to the vector's bytes through the views and through
  `BytesFormat`, and that the bytes read back through either as a value of the same option that encodes to them again.
- `test_bytes_layout.py` decodes and encodes every vector through the schema reader, checks that every option of
  `Command`, `Instruction` and `Report` in the schema has a vector, and checks that an unknown construct is rejected.

To change a protocol, change its layout, run `updateSchemaExport`, update the vectors and the map in
`ControlProtocolVectorsTest`, then handle the command in `peripheral.py` (which raises on a command it has no handler
for) and in `KalugaTestPeripheral` (whose `when` over commands is exhaustive), or the instruction in `central.py` and
`KalugaTestCentral`.

### Generated client and server

`GeneratedDevices.kt` declares the data and control characteristics of the test peripheral, and the control, result and
notify characteristics a server serves the test central, as `@Bluetooth` devices for the
[Bluetooth code generator](../../plugin/), with the control protocols as their values. The generator writes a client and a
server for each, which read and write the protocols as frames and views. `PeripheralGeneratedClientScenarios` and
`CentralGeneratedServerScenarios` run against the same peers through them; every other server scenario keeps the
server it builds by hand, as it checks how a server takes writes.

## The platform interface

The scenarios never touch the platform directly. They call `peripheralScenarioPlatform` (client) or
`centralScenarioPlatform` (server), which each platform's main source set provides:

| Member | Peripheral platform | Central platform | Android | Apple | Chrome (client only, in the web fixtures) |
|---|---|---|---|---|---|
| `player` | yes | yes | from an instrumentation argument | from an environment variable | from Karma's client configuration |
| plays the other side's peer | `playsTestCentral` | `playsTestPeripheral` | instrumentation argument | environment variable | never |
| `stack` | yes | yes, an enum of its own | `Android` | `CoreBluetooth` | `ChromeSimulated` |
| `hasBeacon` | yes | no | always `true` | `KALUGA_BLUETOOTH_TEST_BEACON` is `true` | never |
| `setUp()` | yes | yes | grants the runtime permissions (`BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT`, or `BLUETOOTH_ADVERTISE`/`BLUETOOTH_CONNECT`) and sets the application context | fails unless `CBManager.authorization` is allowed | fails without Web Bluetooth |
| client/server builder | `clientBuilder()` | `serverBuilder()` | with the target context | default | with the twin and extra services as optional services, which Web Bluetooth hides otherwise |
| `awaitScanStart()` | yes | no | waits for a scan start within Android's budget | returns at once | waits until the debugging connection has simulated the adapter |
| `awaitLinkClosed(device)` | yes | no | waits for the stack's `ACTION_ACL_DISCONNECTED` broadcast: `BluetoothManager.getConnectedDevices(GATT)` lists a device only while an app is connected to it, and the stack keeps the link a second longer | polls CoreBluetooth's connected peripherals | returns at once: the link is gone once `gatt.disconnect()` returns |
| `isConnected(central)` | no | yes | `getConnectedDevices(GATT_SERVER)` | `null`: a peripheral manager is not told about links | |
| `log(message)` | yes | yes | logcat, tag `PeripheralTest` / `CentralTest` | stdout, prefixed `[PeripheralTest]` / `[CentralTest]`, flushed per line | the console, prefixed `[PeripheralTest]` |

Android allows an app five scan starts in 30 seconds and then silently returns no results, so every Android scan start
in the scenarios goes through a budget of four starts per 32 seconds. The Android device test manifest declares
`BLUETOOTH_SCAN` with `neverForLocation`, without which the stack withholds scan results from an app lacking location
permission. On macOS, a test process cannot answer the Bluetooth permission prompt, so it inherits the authorization of
the app that starts it. The iOS host app is an app of its own: its first run asks, and its tests wait for the answer
before the first scenario.

**`stack`.** Where Android and CoreBluetooth answer a situation differently, a client scenario asserts each stack's own
answer by switching on `platform.stack`, for example the result of an Insufficient Authentication error, a read past
512 bytes, a notification longer than an attribute, writes without response and a read the peripheral never answers.
These are the differences listed under "Platform differences" in the client module README. `ChromeSimulated` is Web
Bluetooth on Chrome's simulated adapter, which has no ATT bearer: it hands over a value whole, however long, and
answers a write without response once the browser took it. A branch for it that its player can never reach fails
with the reason. A stack also says whether the client can request an MTU, which Web Bluetooth cannot.

**Players and capabilities.** `TestPeripheral.Capability` and `TestCentral.Capability` list what a scenario may need
from its peer beyond the commands or instructions every player carries out. Each `Player` declares the capabilities it
has: the scripts have all of them, the kaluga test peripheral only `Notify` and `ErrorCodes`, the kaluga test central
none, and the simulated peripheral only `HoldCccdWrite` and `ExceedAttributeLength`.

| Capability | Needed for | The kaluga player | The simulated peripheral |
|---|---|---|---|
| `TestPeripheral.HoldCccdWrite` | holding the answer to a CCCD write | the stack answers the CCCD write, not the server | has it: it holds the answer to the subscription |
| `TestPeripheral.HoldReadUntilLinkEnds` | a read that stays unanswered until the link ends | cannot tell when a link ended; CoreBluetooth also answers an unanswered read itself after about ten seconds | the adapter has no ATT timeout and is not told when the page disconnects |
| `TestPeripheral.EndLink` | ending the link | a server has no say over the link | the adapter can end an idle link, but one with a request held leaves that request unanswered for good, reports no disconnect and lets no connection through afterwards |
| `TestPeripheral.ChangeServices` | changing services while connected | logs the command and leaves it undone | logs the command and leaves it undone: the adapter has no Service Changed indication |
| `TestPeripheral.RefusePairing` | refusing to pair | pairing is left to the stack | Web Bluetooth has no pairing |
| `TestPeripheral.CapMtu` | capping the MTU of a connection | the stack answers the MTU exchange, not the server | the adapter has no MTU |
| `TestPeripheral.ExceedAttributeLength` | sending more than 512 bytes in one read response or notification | Android sends at most an attribute's length | has it, for reads |
| `TestPeripheral.Beacon` | advertising a beacon next to itself | logs the commands and leaves them undone | logs the commands and leaves them undone: kaluga's Web Bluetooth scanner sees only what the chooser picks |
| `TestPeripheral.Notify` | notifying or indicating a value | has it | the adapter has no command to notify or indicate |
| `TestPeripheral.ErrorCodes` | answering with an ATT error code that reaches the client as that code | has it | the adapter fails every request answered with an error the same way, whatever the code |
| `TestCentral.PreparedWrites` | prepared writes of the central's own choosing | its stack splits a long write itself; it answers `Prepare` and `Execute` with the failure code | |
| `TestCentral.HoldConfirmations` | holding back the confirmation of an indication | its stack confirms an indication itself; it answers `HoldConfirmation` with the failure code | |
| `TestCentral.ConfigureNotifications` | a Client Characteristic Configuration value of the central's choosing, and telling notifications from indications | a kaluga client cannot ask for indications rather than notifications and does not say which arrived; it answers `Configure` with the failure code | |

A scenario lists what it `requires`; if the player lacks any of it, the scenario is skipped with the reason. The
long-value scenarios that read past 512 bytes and notify the full payload at a large MTU do not require
`ExceedAttributeLength`; they adjust their expectations to whether the player has it.

## MTU variants

The scenarios that move large values run twice, at `AttMtu.Default` (23) and at `AttMtu.Large` (517).

- Client, Android: Android exchanges no MTU until the client requests one, so the default MTU takes nothing and the
  large one a `requestMtu`.
- Client, CoreBluetooth: CoreBluetooth negotiates the largest MTU on its own. For the default MTU the scenario sends
  `CapMtu` to the peripheral, disconnects and connects again, so the variant requires `CapMtu` on that stack
  (`PeripheralScenario.requirements`). In both variants it checks that `requestMtu` reports the longest write without
  response plus the ATT header, which CoreBluetooth caps at 515.
- Client, Web Bluetooth: the client cannot request an MTU, so the large variant skips and the default one runs at
  whatever the stack uses, which on Chrome's simulated adapter is no MTU at all.
- Server: the large variant instructs the central to request the MTU and waits until the server sees it. The default
  variant runs only if the link is still at 23; a central that negotiated another MTU on its own, such as a kaluga client
  on CoreBluetooth, makes it skip.

## Skips

A scenario is skipped when:

- nobody plays its peer: the switch naming the player is unset or has another value (this is how the scenarios stay
  out of every run that does not ask for them);
- its player lacks a capability it requires;
- (client, large MTU) the client cannot request an MTU on the stack;
- (scan scenarios) the platform has no beacon;
- (server, default MTU) the central negotiated another MTU on its own.

The kaluga players skip unless the run is asked to play.

A skip is a `ScenarioSkipped` that `run()` throws, which each host reports as it can. In the Android device tests it is
a JUnit assumption failure, which the instrumentation report shows as skipped, and in the iOS host app an XCTest skip
with its reason. The Kotlin/Native test runner of the Apple tests has no skipped state, so a skipped scenario prints
`skipped: <reason>` and passes; read the output of a macOS run to see what actually ran. The browser test runner has
none either: a skipped scenario logs `skipped <id>: <reason>` to the page's console and passes, and the scenario task
lists them. The JVM host tests skip every scenario.

The client scenarios share one session per run: it scans for the test peripheral once and reuses the device in every
scenario, and every `connectAndDiscover` resets the peripheral. Each client scenario disconnects at the end and waits
until the platform has closed the link, because a connection made before that would reuse the old link and any request
still held on it. A scenario that finds the link of an earlier one still up fails at once instead of connecting on it.
Each server scenario opens a server of its own, advertises until the central has connected and
subscribed, and at the end instructs the central to disconnect and closes the server. Scenarios have a timeout of 120
seconds unless they set another.

## Logs

The Kotlin side logs every step with the milliseconds since the session started, under the tags and prefixes above.
The scripts print each event with the seconds since they started; `--verbose` adds bumble's debug log on stderr.

## Scenario groups

Client scenarios, against the test peripheral; each group's tests are the class of the same name ending in `Test`:

| Group | Covers | Skipped against a kaluga peripheral | Skipped against Chrome's simulated peripheral |
|---|---|---|---|
| `PeripheralDisconnectScenarios` | Reads, writes and notifications; a link drop with a read in flight and actions queued; a requested disconnect with a held read and a held read answered before the link closes; reconnecting after a drop gives new objects and stale ones answer `DeviceUnavailable`; a link drop with a notification enable in flight; two MTU requests at once | the link-drop and reconnect scenarios (`EndLink`, `HoldCccdWrite`) | all but the two requested disconnects with a held read and the two MTU requests (`Notify`, `EndLink`) |
| `PeripheralErrorResponseScenarios` | ATT error answers to reads and writes (`ReadNotPermitted`, `WriteNotPermitted`, `InvalidAttributeValueLength`, application errors, including 0x85) and that the queue continues after them; Insufficient Authentication on a read and on a write, per stack | the two Insufficient Authentication scenarios (`RefusePairing`) | all (`ErrorCodes`, `RefusePairing`) |
| `PeripheralLongValueScenarios` | Long reads and writes, values of exactly and more than 512 bytes, notifications of the full payload, 100 writes without response in a row; each at both MTUs | on CoreBluetooth, every default-MTU variant (`CapMtu`) | every large-MTU variant (no MTU on the stack), the notifications (`Notify`) |
| `PeripheralNotificationScenarios` | Indications on an indicate-only characteristic; 200 notifications in order at both MTUs; one and two notifications while a read is in flight; enable followed by disable; a disable between two enables is `Superseded` | on CoreBluetooth, the default-MTU burst (`CapMtu`) | all (`Notify`) |
| `PeripheralScanScenarios` | Advertisement and scan response fields of the beacon; filtering by service UUID; a device that stops advertising stays listed | all (`Beacon`); against the script on Apple unless `KALUGA_BLUETOOTH_TEST_BEACON=true` | all (`Beacon`) |
| `PeripheralServiceChangedScenarios` | A Service Changed indication while connected leaves the old attribute table in use | all (`ChangeServices`) | all (`ChangeServices`) |
| `PeripheralTrailingLayoutScenarios` | Reading a typed value whose layout ends in `@Trailing` fields, sent without, with part of and with its whole tail, and cut inside a trailing field | none | none |
| `PeripheralUnansweredReadScenarios` | A read never answered: the stack's 30 second ATT timeout, the queued read, the dropped link and reconnecting | all (`HoldReadUntilLinkEnds`) | all (`HoldReadUntilLinkEnds`) |
| `PeripheralDuplicateUuidScenarios` | Two characteristics with one UUID: both discovered, reads and writes reach each, notifications of both reach the one enabled last | none | the notifications (`Notify`) |
| `PeripheralGeneratedClientScenarios` | Reads, writes, notifications and a command through the client generated from `TestPeripheralDevice` | none | all (`Notify`) |

Server scenarios, against the test central:

| Group | Covers | Skipped against a kaluga central |
|---|---|---|
| `CentralNotificationScenarios` | Notifying a subscribed central, unsubscribing; a disconnect ends the subscriptions; a repeated enable subscribes once; on a characteristic that notifies and indicates, notifications after 0x0001, indications after 0x0002, a switch between them that keeps one subscription and 0x0000 that ends it; a kind the characteristic lacks is refused (0xFD on Android, CoreBluetooth's own 0xF5 on Apple); with the confirmation held back: when `notifyAll` answers an indication (after the confirmation on Android, once queued on CoreBluetooth), that a notification does not wait, that a second indication waits for the first confirmation, a link dropped instead of confirming, and a confirmation that never comes (the notify fails after the 30 second ATT timeout on Android, CoreBluetooth ends the link then) | the configuration and confirmation scenarios (`ConfigureNotifications`, `HoldConfirmations`) |
| `CentralLongWriteScenarios` | A long write of a typed value, with and without its tail, and a value cut inside its tail that never reaches the delegate; each at both MTUs | the default-MTU variants when the central negotiated a larger MTU itself (a kaluga client on CoreBluetooth) |
| `CentralPreparedWriteScenarios` | Prepared writes with a part at the wrong offset (the execute fails with `InvalidOffset`), a cancelled queue, a queue cut off by a disconnect; each at both MTUs | all (`PreparedWrites`) |
| `CentralGeneratedServerScenarios` | Messages, reports and a notification through the server generated from `TestCentralDevice` | none |

The players are tests too: `KalugaTestPeripheralTest.playTheTestPeripheral` and `KalugaTestCentralTest.playTheTestCentral`.

## Known limits and gaps

No device scenario covers:

- **Pairing and bonding.** The only pairing a scenario triggers is refused by the peripheral. No scenario pairs, bonds,
  reconnects to a bonded device or reads an encrypted characteristic. Android does not subscribe to Service Changed on
  a peripheral it is not bonded with, so `peripheral.py` sends that indication regardless.
- **iOS, tvOS and watchOS devices.** The iOS host app runs the iOS binary of the scenarios on a Mac, as an iPad app, where
  CoreBluetooth and the radio are the Mac's; nothing runs them on an iOS device yet, so the CoreBluetooth expectations
  still come from macOS. The module has no tvOS or watchOS targets, as the server has none.
- **Web Bluetooth on a real adapter.** The client scenarios run in Chrome only against its simulated adapter, which has
  no radio, no ATT bearer and no MTU, cannot notify and gives the page one failure for every ATT error code, so most
  of them skip there. Nothing runs them with a real adapter behind Chrome, and nothing runs them in another
  browser or on the `wasmJs` target.
- **The beacons module** and Eddystone tracking: no scenario.
- **Server reads.** The test central has no read instruction, so no scenario has a server answer reads, long reads or
  reads at an offset. Neither do the server scenarios cover indications to a central or more than one central at a
  time.
- **Descriptors** other than the CCCD written through subscribing, and **RSSI**.
- **Automatic reconnection.** Every scenario connects with `ReconnectionSettings.Never`.
- **Turning Bluetooth off, permission prompts and denied permissions.** The scenarios grant permissions up front or
  expect them to be granted.
- **Android below API 36 and physical Android devices on CI.** On CI only the API 36 emulator runs the scenarios; a
  physical device only takes part in the kaluga-peer runs.
- **A client seeing the services a peripheral adds while connected.** The Service Changed scenario pins down that the
  old table stays in use and the new service stays out of sight until the next connection.

## Unverified

- The lowest emulator API level whose system image has the virtual Bluetooth radio; CI uses API 36 only.
- The Python version bumble itself requires; the scripts' syntax needs 3.10 or newer.
- Whether `peripheral.py` and `central.py` can share one HCI controller at the same time.
- Which app macOS attributes Bluetooth authorization to when the tests run through a Gradle daemon started by another
  app, such as an IDE.
- What iOS's own Bluetooth stack answers where the scenarios expect CoreBluetooth's answers on macOS.
- Where the schema is exported on a host without the Apple targets, where Android is the module's only target: the
  schema check expects it among the resources of the Android KSP pass.
- Whether Chrome's simulated adapter answers a connection refused with an HCI error and an advertisement-only device in
  the chooser as the Web Bluetooth specification describes: tried once, after the adapter had wedged on a link ended
  with a request held, and both went unanswered.
- What Chrome on a real adapter answers where the scenarios expect a `ChromeSimulated` answer: a read past 512 bytes,
  writes without response, an error code.
