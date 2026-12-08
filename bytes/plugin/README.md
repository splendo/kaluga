# Bytes code generation plugin

`com.splendo.kaluga.bytes.plugin` is a Gradle plugin that generates `BytesFormat` data classes and/or zero-copy views
from a declarative, annotated description of a byte-packed wire layout. You describe the layout as a plain interface
and annotate it with `@BytesLayout`; the plugin generates the requested implementations on top of
[serialization](../serialization/) and/or [view](../view/).

It is built from three pieces:

| Module | Usage | Artifact |
|---|---|---|
| [annotations](../annotations/) | The `@BytesLayout` annotation used to describe a layout | `com.splendo.kaluga.bytes:annotations` |
| [ksp](../ksp/) | The KSP processor that generates the code | `com.splendo.kaluga.bytes:ksp` |
| [plugin](plugin/) | The Gradle plugin wiring KSP, the processor and the runtime dependencies together | `com.splendo.kaluga.bytes.plugin` |

## What gets generated

The processor generates DATA classes (`@Serializable` data classes) and, unless the layout uses a feature VIEW generation doesn't support yet, zero-copy views (`@JvmInline value class` over `ByteArray`) — views handle variable-position fields too, computing their position from the flag header or preceding fields at read time. See [ksp](../ksp/) for details of what each implementation type contains and which features VIEW generation doesn't support.

For a layout interface `X`:

- **DATA:** `XData` (a `@Serializable` data class), `XData.LAYOUT_DUMP`, `XData.from()`, and `XData.InterfaceSerializer`
- **VIEW:** the read-only `XView` and the writing `MutableXView` (`@JvmInline value class`es), `toMutable()` and `asView()` between them, `x.toXView()` and `x.toMutableXView()`, `XLayout`, `XSlice`, and for sealed roots `XFrame`

The generated code produces exactly the same bytes as `BytesFormat` for the same values on every platform. See [`example/validation/format`](example/validation/format) for the `BytesFormat` test suite running on the generated DATA classes and views, [`example/validation/parts`](example/validation/parts) for layouts that layouts of another module hold, and [`example/validation/core`](example/validation/core) for a minimal setup. The format and core suites run on the Android host, iOS, JS (Node and browser) and wasmJs; wasmJs browser tests need a headless Chrome.

## Applying the plugin

```kotlin
plugins {
    id("com.splendo.kaluga.bytes.plugin")
}

kotlin {
    androidTarget()
    iosArm64()
    iosSimulatorArm64()
    // macosArm64(), etc.
}
```

The plugin applies the Kotlin Multiplatform, KSP and Kotlin serialization (`org.jetbrains.kotlin.plugin.serialization`,
unless it is already applied) plugins, and adds `bytes:annotations`, `bytes:serialization` and `bytes:view` to
`commonMain` as `api` dependencies, since the generated classes expose their types to the module's consumers. Any interface can override the module-wide `generate`, so what a module generates is only known once KSP
has read them all; that is why both runtimes and the serialization plugin are always there. Each KSP pass gets a
`registryPrefix` from the project path and its source set, so the generated registry objects of different modules and
source sets never clash.

## Configuring generation

```kotlin
import com.splendo.kaluga.bytes.plugin.Generate

bytes {
    generate.set(setOf(Generate.DATA)) // module-wide default; an interface's own @BytesLayout(generate = [...]) overrides it
    skipUnsupportedViews.set(true)
    exportSchema.set(true)
}
```

| Option | Default | Description |
|---|---|---|
| `generate` | `[DATA, VIEW]` | Module-wide default for which implementations to generate from a `@BytesLayout` interface without its own `generate` override. Must not be empty. |
| `skipUnsupportedViews` | `false` | When `true`, a layout using a feature VIEW generation does not support yet gets no view and a build warning; otherwise it fails the build. |
| `exportSchema` | `false` | When `true`, each KSP pass also writes the layouts it generates as `bytes-layouts.json` among its generated resources, see [Schema export](#schema-export). |

## Schema export

With `exportSchema`, the module's layouts are also written as a schema a codec generator in another language reads: the `kaluga-bytes-layout` JSON format, described in [ksp](../ksp/#schema-export). The common layouts land in `build/generated/ksp/metadata/commonMain/resources/bytes-layouts.json` after `kspCommonMainKotlinMetadata` (or, with a single target, in that target's pass's resources); a target's own layouts land in its pass's resources. The file is built output, not a source: a consumer copies it from there, for instance with a task that depends on the KSP task and copies the file into its own tree, or takes it from the resources of the published artifact.

## What a generated class cannot do

A generated view or frame that cannot do something a view usually does carries a `@Lacks` for each such
`MissingFeature`, with the reason; a class without one lacks nothing. Code generated from the layout, such as the
Bluetooth processor's, reads it to choose between the layout's DATA and its view: from the classpath for a layout of
another module, and from the generated sources a KSP round later for one of the same module. Which generations exist
it learns from which classes do: a view skipped by `skipUnsupportedViews` has no class; the warning that skipped it
says why, and so does the KDoc of the registry `<Prefix>BytesLayouts` of its package.

```kotlin
@JvmInline
@Lacks(MissingFeature.IN_PLACE_ENCODING, "it is byte-stuffed as a whole, so its view holds the frame unstuffed")
public value class FrameView(public val bytes: ByteArray) : Frame { /* … */ }
```

| `MissingFeature` | The view |
|---|---|
| `IN_PLACE_ENCODING` | does not hold the encoded bytes: the view of a layout byte-stuffed as a whole holds its frame unstuffed and converts with `fromWire`/`toWire`. |
| `ZERO_COPY_READS` | copies bytes to read some of them: it reads the items of a byte-stuffed collection from an unstuffed copy. |

## Example

Here is a complete example of a layout that encodes heart rate measurements:

```kotlin
import com.splendo.kaluga.bytes.annotations.*

@BytesLayout
interface HeartRate {
    @Size(Length.`8_BIT`)
    @Unsigned
    val bpm: Int
}
```

The plugin generates:

```kotlin
// Generated DATA class (can be used with BytesFormat)
@Serializable
data class HeartRateData(
    @Size(Length.`8_BIT`)
    @Unsigned
    val bpm: Int,
) : HeartRate

// Generated VIEW (zero-copy, @JvmInline value class), read-only
@JvmInline
value class HeartRateView(val bytes: ByteArray) : HeartRate {
    override val bpm: Int
        get() = /* read directly from bytes */
}

// Generated VIEW that also writes in place
@JvmInline
value class MutableHeartRateView(val bytes: ByteArray) : HeartRate {
    override var bpm: Int
        get() = /* read directly from bytes */
        set(value) { /* write directly into bytes */ }
}

// Usage
val data = HeartRateData(bpm = 72)

// Via BytesFormat (the default format)
val encoded = BytesFormat.encodeToByteArray(HeartRateData.serializer(), data)
val decoded = BytesFormat.decodeFromByteArray(HeartRateData.serializer(), encoded)

// Via VIEW (zero-copy, no allocations)
val view = HeartRateView.encode(data)
val sameBytes = view.bytes
val viewDecoded = HeartRateView.wrap(encoded)

// Writing: a mutable view, or a copy of a read-only one
val mutable = MutableHeartRateView.encode(data)
mutable.bpm = 80
val edited = view.toMutable().apply { bpm = 90 }
```

For a more complex example involving enums, sealed classes and nested structures, see [`example/validation/format/src/commonMain/kotlin/EnumsPolymorphismFixtures.kt`](example/validation/format/src/commonMain/kotlin/EnumsPolymorphismFixtures.kt).
For a stream of type-length-value records, each a type, a length and that many bytes, read back to back with unknown types kept and their shared time step read, see [`RecordFixtures.kt`](example/validation/format/src/commonMain/kotlin/RecordFixtures.kt). For records whose samples are delta-coded, the first sample and then the step to each next one, see [`DeltaCodedFixtures.kt`](example/validation/format/src/commonMain/kotlin/DeltaCodedFixtures.kt). For values and records sent with or without the fields at their end, read with those fields `null` when they are left out, see [`TrailingFixtures.kt`](example/validation/format/src/commonMain/kotlin/TrailingFixtures.kt).

## Bluetooth values

With the [Bluetooth plugin](../../bluetooth/plugin/) applied to the same module, a characteristic or descriptor value can
be typed by a layout. When the layout generates a view that reads the attribute's bytes in place, the generated client
and server read, notify and write that view over them, and the value needs no `@Serializable` class:

```kotlin
@BluetoothCharacteristic("2a37")
interface MeasurementCharacteristic {
    @Readable
    @Notifiable
    val heartRate: HeartRate // read and notified as HeartRateView
}
```

The Bluetooth processor reads which classes were generated and what a view lacks, and passes over a view that was
skipped or cannot read the attribute's bytes in place for the DATA; see
[values typed by a `@BytesLayout`](../../bluetooth/plugin/#values-typed-by-a-byteslayout).

## SerialName note for sealed/enum class discriminators

When using sealed classes or enums without an explicit `@SerializedByteValue`, the discriminator is the interface's fully qualified name encoded as UTF-8. To use a class-name-based discriminator without restating the serialName, rename the interface to match, or use `@SerializedByteValue` to specify the byte sequence explicitly.
