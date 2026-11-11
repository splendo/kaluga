# Bluetooth code generation plugin

`com.splendo.kaluga.bluetooth.plugin` is a Gradle plugin that generates typed Bluetooth **clients** and **servers**
from a declarative, annotated definition of a device. You describe the GATT layout (services, characteristics,
descriptors, and how each value is accessed) and the plugin generates strongly-typed APIs and their implementations
on top of [`bluetooth-client`](../client/) and [`bluetooth-server`](../server/). 
This removes the need to hand-write attribute (de)serialization or characteristic plumbing.

It is built from three pieces:

| Module | Usage | Artifact |
|---|---|---|
| [`annotations`](../annotations/) | The `@Bluetooth` annotations used to describe a device | `com.splendo.kaluga.bluetooth:annotations` |
| [`ksp`](../ksp/) | The KSP processor that generates the code | `com.splendo.kaluga.bluetooth:ksp` |
| [`plugin`](plugin/) | The Gradle plugin wiring KSP, the processor and the runtime dependencies together | `com.splendo.kaluga.bluetooth.plugin` |

## Applying the plugin

The plugin applies the Kotlin Multiplatform and KSP plugins automatically, and adds the `annotations`, `core`, and (depending
on configuration) `client` / `server` runtime dependencies to `commonMain`. Apply it and configure your targets as usual:

```kotlin
plugins {
    id("com.splendo.kaluga.bluetooth.plugin")
}

kotlin {
    androidTarget()
    iosArm64()
    iosSimulatorArm64()
    // macosArm64(), etc.
}
```

## Defining a device

A device is a class or interface annotated with `@Bluetooth`. It exposes its services as properties. 
These services in turn expose their characteristics. 
A characteristic exposes its values, each marked with how it can be accessed. 
Descriptors are nested in the same way (though note that Descriptors are not supported by Apple servers).

```kotlin
import com.splendo.kaluga.bluetooth.annotations.*

@Bluetooth
@AdvertisingName("Kaluga Demo")
interface DemoDevice {
    @Advertising
    val sensor: SensorService
}

@BluetoothService("d000")
interface SensorService {
    val reading: ReadingCharacteristic
    val config: ConfigCharacteristic
}

@BluetoothCharacteristic("d001")
interface ReadingCharacteristic {
    @Readable
    val value: Int

    @Notifiable
    val live: Short
}

@BluetoothCharacteristic("d002")
interface ConfigCharacteristic {
    @Writable
    val threshold: Int

    @Indicatable
    val status: Short

    @BluetoothDescriptor("d003")
    val info: InfoDescriptor
}

interface InfoDescriptor {
    @Readable
    val name: String
}
```

See the [annotations](../annotations/src/commonMain/kotlin/Bluetooth.kt) for the full set:

- **Structure:** `@Bluetooth`, `@BluetoothService(uuid)`, `@BluetoothCharacteristic(uuid)`, `@BluetoothDescriptor(uuid)`
- **Advertising:** `@AdvertisingName(name)` (the server's local name), `@Advertising` (include a service's UUID in the advertisement)
- **Access:** `@Readable`, `@Writable`, `@WritableWithoutResponse`, `@WritableSigned`, `@Notifiable`, `@Indicatable`, `@Encrypted`
- **Naming:** `@BluetoothClientName(name)`, `@BluetoothServerName(name)` (override the generated type names)
- **Values:** `@LayoutAs(generations)` (handle a value typed by a `@BytesLayout` through its view or as its DATA; see [below](#values-typed-by-a-byteslayout))

## Configuring generation

Generation is configured through the `bluetooth { }` extension:

```kotlin
import com.splendo.kaluga.bluetooth.plugin.BluetoothTarget
import com.splendo.kaluga.bluetooth.plugin.ImplementFor

bluetooth {
    target.set(setOf(BluetoothTarget.CLIENT, BluetoothTarget.SERVER))
    implementFor.set(setOf(ImplementFor.BLUETOOTH, ImplementFor.SIMULATOR))
}
```

| Option | Default | Description |
|---|---|---|
| `target` | `[CLIENT]` | Roles to generate: `CLIENT` (central), `SERVER` (peripheral), or both. |
| `implementFor` | `[BLUETOOTH]` | Implementations to generate per role: `BLUETOOTH` (real platform stack), `SIMULATOR` (in-process loopback), and/or `MOCK` (Kaluga `base:test` mock-backed test doubles). |
| `apiOnly()` | — | Generate only the API interfaces (no implementation); the module then depends only on `bluetooth-core`. |
| `useExternalApi()` | — | Generate implementations only, importing the API from another module that used `apiOnly()`. |
| `generatedPackage` | package of the definitions | Package the generated code is placed in. |
| `apiPackage` | `generatedPackage` | Package the generated API interfaces live in (set on an implementation module that `useExternalApi()`). |
| `annotationSource(path)` | — | Add a directory of annotated definitions to generate from; lets multiple modules share one set of definitions. |
| `generateNames` | `false` | Generate a `<Service>Names` object per `@BluetoothService` naming its attributes in logs; see [Naming attributes in logs](#naming-attributes-in-logs). |

## What gets generated

For a `@Bluetooth DemoDevice` the plugin generates, according to `target` / `implementFor`:

- A `DemoDeviceClient` / `DemoDeviceServer` API (interfaces mirroring the device's services, characteristics and descriptors).
- A `BluetoothDemoDeviceClient` / `BluetoothDemoDeviceServer` backed by the platform Bluetooth stack (`ImplementFor.BLUETOOTH`).
- A `SimulatedDemoDeviceClient` / `SimulatedDemoDeviceServer` that talk to each other in-process (`ImplementFor.SIMULATOR`).
- A `MockDemoDeviceClient` / `MockDemoDeviceServer` whose every operation is backed by a Kaluga [`base:test`](../../base/test-utils/) mock — stub with `.on().doReturn(…)` / `.doExecuteSuspended { … }` and assert with `verify()` / `verifyWithin()` (`ImplementFor.MOCK`).
- Factory functions to obtain them, e.g.:

```kotlin
// client over a real connection (bluetooth-client)
val client = DemoDeviceClient.bluetooth(bluetoothClient, deviceIdentifier)
val result = client.sensor.reading.readValue()        // @Readable  -> suspending read, typed result
client.sensor.reading.live.collect { live -> /* … */ } // @Notifiable -> Flow of value changes
client.sensor.config.writeThreshold(42)               // @Writable  -> suspending write

// server over the real stack (bluetooth-server)
val server = DemoDeviceServer.bluetooth(serverBuilder, delegate)

// in-process simulation, no radio involved
val simulatedServer = DemoDeviceServer.simulated(delegate)
val simulatedClient = DemoDeviceClient.simulated(identifier, simulatedServer)

// mock test double — stub and verify, no transport at all
val mockClient = DemoDeviceClient.mock()
val reading = mockClient.sensor.reading
reading.readValueMock.on().doExecuteSuspended { /* return a stubbed read response */ }
reading.readValue()    // returns the stubbed value
reading.readValueMock.verifyWithin()           // assert it was called
```

The generated client and server APIs are implementation-agnostic: the same `DemoDeviceClient` code works against the
real `Bluetooth*` implementation, the `Simulated*` one (useful for previews), or the `Mock*` one (useful for stubbing and
verifying interactions in tests of code that *consumes* the generated API).

## Naming attributes in logs

The client logs the actions it performs by the UUID of the attribute they act on. With `generateNames = true` the plugin
also generates, for every `@BluetoothService`, an object named after it with a `Names` suffix: a `ServiceNames` (from
`bluetooth-core`) that names the service after its interface, and each characteristic and descriptor after the property
declaring it. Hand it to the connection settings, combining services with `+`:

```kotlin
bluetooth {
    generateNames = true
}

// in code that only debug builds compile
val settings = ConnectionSettings(logger = logger, names = ThermometerServiceNames + BatteryServiceNames)
```

so the state and action logs read `DeviceAction.Write.Characteristic(interval A1B2C3D4-…)` rather than just the UUID.
Without names they are unchanged.

Names reveal how a device's protocol is laid out, which a release binary need not carry. That is why they live in
objects of their own that no other generated code references: a binary that never references them (for instance a
release build whose connection settings keep the default `BluetoothNames.None`) has them removed by dead-code
elimination, by R8 when minifying on Android and by the Kotlin/Native and Kotlin/JS and Wasm compilers. Referencing
them from code that ships keeps them in. The option applies to the definitions a module generates the API for,
including those generated through `generateFromXml`.

## Values typed by a `@BytesLayout`

A value can be typed by a [`@BytesLayout`](../../bytes/plugin/) interface instead of a `@Serializable` class. Apply the
bytes plugin next to this one, and a layout that generates a view is read, notified and written as that view: the
zero-copy `XView` (`XFrame` for a sealed layout) over the very array the Bluetooth stack holds, so nothing is decoded,
copied or serialized.

```kotlin
plugins {
    id("com.splendo.kaluga.bytes.plugin")
    id("com.splendo.kaluga.bluetooth.plugin")
}
```

```kotlin
@BytesLayout
interface HeartRate {
    @Size(Length.`8_BIT`)
    @Unsigned
    val bpm: Int
}

@BluetoothCharacteristic("2a37")
interface MeasurementCharacteristic {
    @Readable
    @Writable
    @Notifiable
    val heartRate: HeartRate
}
```

```kotlin
measurement.heartRate.collect { view -> show(view.bpm) } // Flow<HeartRateView>
val view = measurement.readHeartRate().valueOrNull      // HeartRateView?
measurement.writeHeartRate(HeartRateView(bpm = 72))     // writes view.bytes
```

Every collector of a notification is handed the same array, which the characteristic also keeps as the last value for
a later subscriber, so these views are the read-only `XView`. To change a value, edit a copy and write that:

```kotlin
val edited = view.toMutable().apply { bpm = 80 }        // MutableHeartRateView over a copy
measurement.writeHeartRate(edited.asView())             // asView() does not copy
```

A write is queued until the device takes it, and sends the array it was given, so change a `MutableXView` again only
after its write returns.

A view is a value class, so a `Flow` of views boxes each one it emits. To collect notifications without that, the
client also has the undecoded notifications as `heartRateBytes`, and `collectHeartRate` wraps each one inside its
inlined action:

```kotlin
measurement.collectHeartRate { view -> show(view.bpm) } // no allocation per notification
```

`heartRateBytes` is the one notification flow an implementation provides; `heartRate` is derived from it by the API, so
the two cannot drift apart and `collectHeartRate` stays allocation-free over any implementation. The Bluetooth
implementation hands out the characteristic's value flow, the mock is driven through its `heartRateBytes`
`MutableSharedFlow`, and the simulator is still given a `Flow<HeartRateView>`, from which it derives the bytes while
keeping `isNotifying` in step with its collector. A hand-written implementation overrides `heartRateBytes` only. One
that delegates to another with `by` forwards `heartRate` to the delegate as well, so it has to override `heartRate` too
if its `heartRateBytes` differ from the delegate's.

On the server the delegate is given a `HeartRateView` to write and answers reads with one. A write split over several
offsets reaches it once `HeartRateView.wrap` accepts the bytes written so far, and one `wrap` rejects goes to
`onFailedToWriteHeartRate`. A view the client reads or is notified of is not checked; call its `validate()` where a
malformed value has to be caught before it is read.

A layout with a [`@Trailing`](../../bytes/annotations/#optional-tails) tail reads a value that a peripheral sends
without its trailing fields, for example on a protocol version that did not have them yet: the client's view returns
`null` for the trailing properties the bytes do not reach, without reading past them. On the server a written value
that ends inside its tail is not complete yet, and reaches the delegate once a long write has delivered the rest.

Whether a layout is read through its view follows what the bytes plugin generated of it: which of its classes exist,
and what a view records it cannot do with `@Lacks` (see
[what a generated class cannot do](../../bytes/plugin/#what-a-generated-class-cannot-do)). A view is used when it was
generated and reads the attribute's bytes in place; otherwise the layout's DATA is, keeping
the interface type and serializing through its `XData.InterfaceSerializer`. So a layout that generates only DATA, a
layout byte-stuffed as a whole (whose view holds the frame unstuffed), and one whose view `skipUnsupportedViews` skipped
are all serialized, and one with neither a usable view nor DATA is reported, with why each was passed over; for a
skipped view, the bytes processor's warning in the same build and the `<Prefix>BytesLayouts` it generates in the
layout's package say why.

`@LayoutAs` chooses this for one value. A layout that generates both is then serialized for that value, while its other
values keep the view:

```kotlin
@BluetoothCharacteristic("2ad9")
interface ZoneCharacteristic {
    @Readable
    @Notifiable
    @LayoutAs(Generate.DATA)
    val zone: HeartRate       // Flow<HeartRate>, readZone(), notifyAllZoneChanged(zone: HeartRate)

    @Writable
    val target: HeartRate     // writeTarget(target: HeartRateView)
}
```

A value handled as DATA gets what a value of a DATA-only layout gets: its notifications are a `Flow<HeartRate>` of
decoded values, with no `zoneBytes` or `collectZone`. One generation is strict and fails the build, saying why, when it
cannot be used; several, such as `@LayoutAs(Generate.DATA, Generate.VIEW)`, are tried in order and only fail when none
of them can. A value without `@LayoutAs` is handled as `@LayoutAs(Generate.VIEW, Generate.DATA)`.

The generations of a layout of another module are read from its classes on the classpath. Those of a layout of this module
are read from the classes the bytes processor generates in the same KSP run, so this processor waits a round for them;
the bytes processor writes at least its registry in a round in which it has layouts, so that round comes.

A type alias of a layout is read as the layout itself. A layout-typed value cannot be nullable, as the layout is the
attribute's bytes and they hold no null, so `val heartRate: HeartRate?` is reported. A read that fails already yields null
as its `valueOrNull`, and a part of the value that may be absent belongs in the layout.

## Sharing definitions across modules

To split the API and implementation across modules — for example a shared API module consumed by both a client app and
a server app — generate the API once and import it elsewhere:

- API module: `bluetooth { apiOnly() }` (depends only on `bluetooth-core`).
- Implementation module: `bluetooth { useExternalApi(); apiPackage = "<api package>" }`, depending on the API module,
  and `annotationSource("<path to the shared definitions>")` so it generates against the same device.

## Generating mocks (recommended pattern)

`ImplementFor.MOCK` makes the plugin add `com.splendo.kaluga.base:test` to `commonMain`, because the generated `Mock*`
classes are built on its mock library. Since KSP generates common code into a single source set per module (it cannot
split generation between `commonMain` and `commonTest`), you should **not** mix the mock variant into a production
feature module — doing so would leak `base:test` onto its main classpath.

Instead, generate the mocks in a dedicated test-fixtures module that imports the API, mirroring Kaluga's own
[`bluetooth:test-client`](../test-utils/client/) / [`bluetooth:test-server`](../test-utils/server/):

1. **API module** — `bluetooth { apiOnly() }`. Holds the generated interfaces only.
2. **Implementation module(s)** — `bluetooth { useExternalApi(); apiPackage = "<api package>"; implementFor.set(setOf(BLUETOOTH)) }`,
   for the real client/server app code.
3. **Mock module** — `bluetooth { useExternalApi(); apiPackage = "<api package>"; implementFor.set(setOf(MOCK)) }`,
   depending on the API module and `annotationSource("<shared definitions>")`. This module legitimately ships
   `base:test` in its `commonMain` because it *is* a test artifact. Consumers then depend on it as a **test**
   dependency and use `DemoDeviceClient.mock()` to stub and verify against the generated API.

```kotlin
// build.gradle.kts of the mock test-fixtures module
kaluga {
    dependencies { common { main { implementation(project(":<api module>")) } } }
}
bluetooth {
    target.set(setOf(BluetoothTarget.CLIENT, BluetoothTarget.SERVER))
    implementFor.set(setOf(ImplementFor.MOCK))
    useExternalApi()
    apiPackage = "<api package>"
    annotationSource("<path to the shared definitions>")
}
```
