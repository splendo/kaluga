# Bytes Annotations

| Android | iOS | JVM | JS | WasmJS | macOS | tvOS | watchOS |
|:-:|:-:|:-:|:-:|:-:|:-:|:-:|:-:|
| ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |

The `@BytesLayout` annotation and supporting annotations that describe a byte-packed wire layout. [serialization](../serialization/) reads these annotations at runtime to encode and decode a `@Serializable` class; the [bytes code generator](../ksp/) (applied by the [`com.splendo.kaluga.bytes.plugin`](../plugin/) Gradle plugin) reads them at compile time to generate data classes and zero-copy views.

## Installing

This library is available on Maven Central. You can import Kaluga Bytes Annotations as follows:

```kotlin
repositories {
    // ...
    mavenCentral()
}
// ...
dependencies {
    // ...
    implementation("com.splendo.kaluga.bytes:annotations:$kalugaVersion")
}
```

## The `@BytesLayout` annotation

Mark an interface with `@BytesLayout` to describe a byte-packed wire layout. The [bytes code generator](../ksp/) generates implementations from it:

```kotlin
@BytesLayout
interface HeartRate {
    @Size(Length.`8_BIT`)
    @Unsigned
    val bpm: Int
}
```

By default, both a `@Serializable` data class and a zero-copy view are generated. Override this per-interface:

```kotlin
@BytesLayout(generate = [Generate.DATA])
interface DataOnly { /* ... */ }

@BytesLayout(generate = [Generate.VIEW])
interface ViewOnly { /* ... */ }
```

A generated view comes as a read-only `XView` and a writing `MutableXView`, so the read-only one cannot override a property the interface declares `var`. Such a property is a compile error unless the interface asks for a read-only view whose setter throws an `UnsupportedOperationException`:

```kotlin
@BytesLayout(readOnlySetters = ReadOnlySetters.THROW)
interface Settings {
    var level: Byte // XView.level = 1 throws; MutableXView and XData write it
}
```

Either way a `var` must be a property every writing view can rewrite in place, of a fixed size, not optional and not deciding which other properties are present; a DATA-only layout can declare any property `var`.

## Annotations by purpose

### Sizing

Control the number of bytes used to encode numeric fields.

- `@Size(Length.`8_BIT` | `16_BIT` | `24_BIT` | `32_BIT` | `40_BIT` | `48_BIT` | `64_BIT`)` — Fixed size in bytes. Repeatable to let the encoder pick the smallest that fits, storing a flag to indicate which size was used.
- `@Unsigned` — Interpret a numeric field as unsigned (default is signed).
- `@Scalar(multiplier, decimalExponent, binaryExponent, offset)` — Scale a numeric value before encoding: `scaled = value * multiplier * 2^binaryExponent * 10^decimalExponent + offset`.
- `@Range(min, max)` — Map a `Double` or `Float` proportionally across the unsigned range of the wire integer. Useful for bounded fields like humidity (0–100%).
- `@MedFloat` — Encode as IEEE 11073 medical float format (MedFloat16 or MedFloat32).

### Flags / Presence

Control how nullable fields and boolean flags are encoded in a packed flag header.

- `@FlagIndex(index)` — Store a boolean (or the null-presence flag of a nullable field) at bit position `index` in the flag header.
- `@FlagWidth(bits)` — Allocate `bits` bits for a flag (default 1). Used when an integer field is packed directly into flag bits.

An integer with `@FlagIndex` and `@FlagWidth` but no `@Size` is packed straight into the flag bits. Like any number it is signed unless its type is unsigned (`UByte`, `UShort`, `UInt`, `ULong`) or it carries `@Unsigned`, and a signed one is two's complement within its bits: `BytesFormat` sign-extends it when decoding, so a 2-bit `Byte` reads `2` back as `-2`, and refuses to encode a value outside `-2..1`. A field narrower than a byte is hardly ever meant that way, so a layout with a signed one is rejected, by `BytesFormat` when it first encodes or decodes the type and by the [bytes code generator](../ksp/) at compile time; declare it with the unsigned type or `@Unsigned`, which holds `0..3` in 2 bits. From 8 bits up a signed type is accepted and keeps its sign.
A sealed property with `@FlagIndex` is told apart by its discriminator packed into the flag header, rather than by bytes before its subtype, so a bit or two of a flags byte select between shapes the way a leading discriminator byte does elsewhere. See [A sealed type in the flag header](#a-sealed-type-in-the-flag-header).
- `@PresentWhenAllSet(vararg indices: Int)` — A nullable field is present only when all listed flag bit positions are set. The field reserves no flag bit itself; the listed bits belong to other properties or flags.
- `@Trailing` — A nullable field at the end of a layout is present when the bytes of the value reach it, and `null` when they end before it, with no flag bit at all. See [Optional tails](#optional-tails).
- `@OtherFlags` — An unsigned integer property (`UByte`, `UShort`, `UInt`, `ULong`) that holds the flag header bits no other property uses. See [Flag header bits no property uses](#flag-header-bits-no-property-uses).

#### Flag header bits no property uses

`@OtherFlags` marks an unsigned integer property that holds the bits of the flag header no other property uses. Decoding sets it to the header with the used bits cleared, and encoding writes the bits it holds into the header.

```kotlin
/** How a reading was taken. */
@BytesLayout
interface ReadingOptions {
    /** The reading is in kelvin rather than degrees. */
    @FlagIndex(0) val kelvin: Boolean
    @FlagIndex(3) val calibrated: Boolean
    @OtherFlags val other: UByte
}

@BytesLayout
interface Reading {
    val options: ReadingOptions
    val value: Short
}
```

| Bit | 7–4 | 3 | 2–1 | 0 |
|---|---|---|---|---|
| Used by | nothing | `calibrated` | nothing | `kelvin` |
| `F1` | 1111 | 0 | 00 | 1 |

The byte `F1` reads as `ReadingOptions(kelvin = true, calibrated = false, other = 0xF0)` and is written back as `F1`.

- **Used bits**: a property uses a header bit as a `@FlagIndex` Boolean, a presence bit, the bits selecting one of several `@Size`s, a value packed into the header or a count in it, or when a `@PresentWhenAllSet` reads it. `@OtherFlags` reads a used bit as clear, and encoding a value with one set throws `ClaimedFlagBitsSet`, as it would not read back as it was written. Everything else in the header works beside it.
- **Width**: the type of the property fixes the width of the header, however few bits the other properties use. They may use no bit beyond that width.
- **Placement**: it takes no bytes of the body, so it may be declared anywhere among the properties. A layout has at most one; it cannot be nullable, `@Reserved` or `@Trailing`, nor carry `@FlagIndex`, `@FlagWidth`, `@PresentWhenAllSet` or an annotation that changes how a number is written, such as `@Size`. Only a structure has a header for it to hold: as a value class property encoded alone, or the item of a collection, it is refused.
- **Nested**: a layout whose properties all live in the flag header takes only its header's bytes when another layout holds it. `F1 07 00` reads as `Reading(ReadingOptions(kelvin = true, calibrated = false, other = 0xF0), 7)`.

**Example of use.** A field of option bits can gain bits in a later version of a protocol. A reader without `@OtherFlags` drops the bits it has no property for and writes them back as 0, so a value it rewrites or relays loses them. With `@OtherFlags` those bits are kept.

#### A sealed type in the flag header

A sealed property with `@FlagIndex` holds its discriminator in the flag header of the layout around it, in place of the bytes that would otherwise go before its subtype. The subtype's own bytes follow the header like any other property's, so a flag bit selects which fields come next:

```kotlin
@BytesLayout
sealed interface Speed {
    /** The first notification of a record, which carries the instantaneous speed. */
    @BytesLayout @SerializedByteValue(0x00) interface First : Speed { val instantaneous: UShort }

    /** A continuation of a record split across notifications, which leaves it out. */
    @BytesLayout @SerializedByteValue(0x01) interface Continued : Speed
}

@BytesLayout
interface BikeData {
    @FlagIndex(0) val speed: Speed
    @FlagIndex(1) val average: UShort?
}
```

| Bit | 1 | 0 |
|---|---|---|
| Used by | `average` is present | which `speed` |
| `02 2C 01 F4 01` | 1 | 0 |

`02 2C 01 F4 01` reads as `BikeData(Speed.First(300), 500)`, `03 F4 01` as `BikeData(Speed.Continued, 500)` and `01` as `BikeData(Speed.Continued, null)`.

- **Width**: as many bits as the largest `@SerializedByteValue` needs — one bit for `0x00` and `0x01`, two up to `0x03` — or the wider field `@FlagWidth` asks for. The bits above it are free for the properties beside it.
- **Discriminators**: every subtype has a `@SerializedByteValue` of one byte that fits in those bits; the header has no room for more, and nothing is written before the subtype to tell them apart by. A value no subtype has throws `NoSuchElementException` when decoding.
- **Not with**: `@Fallback`, which holds a discriminator no other subtype has; `@LengthPrefix` or `@SizePolymorphic`, which tell subtypes apart another way; and nullable, as the header has no room for a presence bit as well — a subtype standing for "absent" says the same thing.

**Example of use.** A GATT characteristic whose flags byte reserves a bit for "more data follows", where the fields it gates are present only when the bit is clear. Modelling those fields as the subtypes of a sealed type packed at that bit decodes both shapes, instead of reading one of them wrong.

### Numbers

Control numeric encoding options.

- `@Unsigned` — Encode as unsigned instead of signed.
- `@Scalar(...)` — Apply a scaling transformation.
- `@Range(...)` — Map to a bounded range.
- `@MedFloat` — Use IEEE 11073 medical float encoding.
- `@Size(...)` — Specify byte length(s).

### Strings

Control how strings are terminated and encoded.

- `@Encoded(Encoding.UTF_8 | ASCII | ...)` — Specify the character encoding (default UTF-8). A `Char` has a fixed size, so it takes ASCII (the default for a `Char`), ISO-8859-1 (Latin-1) or UTF-16; UTF-8 is rejected for it, so use a `String` for UTF-8 text.
- `@LengthPrefix(lengthAsShort, canOverflow, sentinel)` — Prefix the string with a length byte (or short if `lengthAsShort = true`). Supports overflow detection if `canOverflow = true`. On a sealed class it makes records of the subtypes, see [Enums and polymorphism](#enums-and-polymorphism).
- `@NullTerminated` — Terminate the string with a null byte (0x00) instead of a length prefix. The string must not contain null bytes.
- `@Unsized` — Consume all remaining bytes (except checksum/postfix). No other field may follow, and no other item may follow an item of a collection that ends in one, unless that item is a type-length-value record.

Combining `@Unsized` with `@NullTerminated` or `@Terminal(byte)` on a **string** makes the terminator optional on decode: a value whose bytes end before the terminator does is read all the same, the end of what holds it taken as the end of the string. Encoding is unchanged, so a value read without a terminator is written back with one. That is for reading what another writer produced — a GATT characteristic read, say, where a device may terminate or pad the text with `0x00` or write neither. Without `@Unsized` such a value is refused, as it always was. On a collection `@Unsized` still means no marking at all.
- `@MaxLength(length)` — At most `length` bytes of encoded characters, whatever marks the end of the string; see [Collections](#collections). Not on a string of one `@Size`, whose length is fixed.
- `@ByteStuffed` / `@ByteStuffedXor` / `@ByteStuffedSlip` / `@ByteStuffedCobs` — Byte-stuff the string so a delimiter never appears literally in the content. The delimiter schemes (`Xor`, `Slip`, `Cobs`) terminate with their own delimiter; `@ByteStuffed` has none and needs a `@Terminal`.
- `@Terminal(terminator)` — Terminate with a custom byte instead of 0x00. With `@ByteStuffed` it must be one of the bytes the scheme escapes (`0xF0..0xF2` by default); a delimiter scheme rejects it, so choose its terminator through the scheme (`@ByteStuffedXor(delimiter = ...)`, `@ByteStuffedSlip(end = ...)`). Without stuffing the content must not contain it.

### Collections

Control how lists and maps are prefixed, terminated and their items/keys/values encoded.

- `@Size(...)` — Length prefix size (byte, short, etc.).
- `@LengthPrefix(...)` — Length prefix behavior (as with strings). Combined with `@FlagIndex` on a List/Map, packs the count into flag header bits instead of writing it into the body.
- `@Unsized` — Consume remaining bytes.
- `@NullIfEmpty` — Encode an empty list as null instead of encoding a zero count. Without it a nullable empty list is present, with a zero count.
- `@NullTerminated` — Terminate with 0x00 instead of a length prefix.
- `@Count(count)` — Always exactly `count` items (entries for a map), with no length prefix or terminator, so the collection can sit anywhere in a structure; with fixed-size items its size is fixed too. Encoding another number of items throws `UnexpectedItemCount`. Cannot be combined with another end marking, `@Size` or `@NullIfEmpty`.
- `@MaxLength(length)` — At most `length` items (entries for a map), whatever marks the end of the collection. Nothing changes on the wire: the bound is part of the layout, for a reader with fixed buffers or a codec generated from the layout in another language, and is kept on both sides: encoding more items throws `MaxLengthExceeded`, and decoding more refuses them the same way. Not with `@Count`, which already fixes the number of items.
- `@Signed` — The bytes of a `ByteArray` (or another collection of `Byte`) are signed numbers rather than opaque octets. Nothing changes on the wire or in Kotlin: the [schema export](../ksp/#schema-export) describes such items as unsigned bytes unless the property is `@Signed`. A number's type (`Byte`, `UByte`, …) already says so, and `@Signed` on one is rejected by the code generator.
- `@DeltaCoded(step)` — Store a list of integers as its first item, then a signed `step`-sized difference from each item to the next, added modulo 2 to the power of an item's size, so a step wraps around as an item does. The first item has the size and signedness of an item (its type, `@ItemSize`, `@ItemUnsigned`), in the items' byte order. Like `@Unsized` it runs to the end of what holds it, a type-length-value record or the whole value, so nothing can follow it; no bytes is an empty list, and bytes that are not a first item and whole steps do not decode. Encoding throws when an item or a step does not fit, see [Delta-coded lists](#delta-coded-lists).
- `@ByteStuffed` / `@ByteStuffedXor` / `@ByteStuffedSlip` / `@ByteStuffedCobs` — Byte-stuff the collection content.
- `@Terminal(terminator)` — Terminate with a custom byte, under the same rules as for strings.
- `@ItemSize(...)` — Fixed size for each item.
- `@ItemByteOrder(order)` — Byte order for items.
- `@KeyByteOrder(order)` — Byte order for map keys.
- `@ValueByteOrder(order)` — Byte order for map values.
- `@KeyEncoded(encoding)` — Character encoding for string keys.
- `@ValueNullTerminated` — Null-terminate string values in a map.

### Delta-coded lists

A sensor that samples faster than it can send stores most samples as the small difference from the sample before. Here a record of signed 16-bit samples holds the first one, then a signed byte per further sample, to the end of the bytes its length counts:

```kotlin
@BytesLayout
@LengthPrefix
sealed interface Packet {
    @BytesLayout
    @SerializedByteValue(0x01)
    interface Raw : Packet {
        @Unsized val samples: List<Short>
    }

    @BytesLayout
    @SerializedByteValue(0x02)
    interface Waveform : Packet {
        @DeltaCoded(Length.`8_BIT`) val samples: List<Short>
    }
}

// 02 04 10 00 02 FD is a Waveform of 16, 18 and 15: 0x0010, then +2, then -3.
```

`@DeltaCoded` takes the items from the `List` or primitive array it annotates as they are, so the encoder never decides on its own between differences and items: a protocol that sends either has a record type for each. The sample count follows from the bytes, `1 + (bytes - first item) / step`. With an `Int` list, ``@ItemSize(Length.`16_BIT`)`` makes the first item 16 bits, and `@ItemUnsigned` makes it count from 0 to 65535, a step past 65535 wrapping to 0.

It applies to a `List`, `ShortArray`, `IntArray` or other array of integers of one size whose items are not nullable, not to a `Set`, which would drop the items a step of 0 repeats, in a frame accumulated least significant first (big-endian items take `@ItemByteOrder` or `@ByteOrder(excludeStructure = true)`), and cannot be nullable or combined with another end marking or `@NullIfEmpty`. Generated views read `List<Short>`, `List<Int>` and `List<Long>` items as they go, see [ksp](../ksp/#delta-coded-lists).

### Optional tails

A value may be sent with or without the fields at its end, both as a whole value and inside a type-length-value record, for example when a later version of a protocol appends fields that an earlier version does not send. Declare the appended properties nullable and `@Trailing`: each is present when the bytes of the value reach it, and `null` when they end before it.

```kotlin
@BytesLayout
interface Status {
    @FlagIndex(0) val charging: Boolean
    @Size(Length.`8_BIT`) @Unsigned val battery: Int
    val voltage: UShort
    @Trailing val serviceVersion: UShort?
}

@BytesLayout
@LengthPrefix
sealed interface Info {
    @BytesLayout
    @SerializedByteValue(0x01)
    interface Device : Info {
        val model: UShort
        @Trailing val serial: ULong?
    }
}

// 01 50 E4 0C 02 01 is a charging Status at 80 % and 3300 mV of service version 0x0102; sent without its tail it is
// 01 50 E4 0C, which reads with serviceVersion null.
// 01 02 07 00 is a Device of model 7 without a serial, 01 0A 07 00 88 77 66 55 44 33 22 11 one with a serial.
```

- **Where the value ends**: a root value ends at the end of its bytes, less its `@Checksum` and `@Postfix`, which stay at the end of the value with or without the tail. A subtype of a sealed class with `@LengthPrefix` ends at the length of its record, so records with and without their tail follow each other in one list. Like `@Unsized`, a layout ending in a tail runs to the end of what holds it: it can be the last property of another layout, whose end then bounds it too, but nothing can follow it, and it cannot be the item of a collection unless a record's length bounds it.
- **Reaching a property**: the bytes reach a trailing property when at least one byte is left where it starts. Bytes that end inside it are as short as a value that ends inside any other property, and throw `ByteArrayEndedBeforeSerializationCompleted`, as do bytes that end before the tail.
- **Only a tail**: every property after a `@Trailing` one is `@Trailing` too, or the layout is rejected with `InvalidTrailingLayout` (a KSP error for a `@BytesLayout`). The `@Discriminator` of a `@Fallback` takes no bytes, so it may still be declared after the tail.
- **The flag header**: a trailing property has no flag bit, so the header is the same with or without the tail. A trailing number of several `@Size`s keeps the bits that select its size in the header, which are ignored when the number is absent.
- **Encoding**: a `null` trailing property writes nothing, so the value ends before it, and the length of a record counts what was written. A trailing property that is not `null` after one that is throws `TrailingAfterAbsent`, as it would read back in the place of the `null` one.
- **What a trailing property can be**: any nullable value written in whole bytes of the body, such as a number, a string, a collection or a layout. It cannot be a Boolean, live in the flag header (an enum or number packed into it, a collection counted in it), be `@PresentWhenAllSet`, `@NullIfEmpty` or `@Reserved`, or be written as no bytes at all. It cannot run to the end of the value itself, such as an `@Unsized` or `@DeltaCoded` value or a layout with a tail of its own, as an empty one would read back as `null`, and it cannot follow such a property, which would take its bytes.

### Framing and structure

Control the overall structure of the encoded bytes.

- `@Prefix(byteArray)` — Prepend these bytes (before any body fields).
- `@Postfix(byteArray)` — Append these bytes (after any body fields, but after checksum).
- `@Checksum(width, polynomial, init, xorOut, reflectIn, reflectOut)` — Compute a CRC over the body and append it (between body and postfix). On decode, validate if `BytesFormat.validateChecksum = true`.
- `@Reserved(before, after)` — Skip/write padding bytes around this field. Unlike `@Postfix`, reserved bytes are not validated on decode — any content is silently discarded. An absent nullable field has no padding. Padding after a field that runs to the end of what holds it, such as an `@Unsized` one, is data after it, which encoding refuses.
- `@ByteOrder(ByteOrder.LEAST_SIGNIFICANT_FIRST | MOST_SIGNIFICANT_FIRST, excludeStructure)` — Specify byte order for this field or structure. When `excludeStructure = true` on a class, the byte order applies to field values but not the class's sequential accumulation direction.

### Enums and polymorphism

Control how enum and sealed class variants are identified on the wire.

- `@SerializedByteValue(vararg value: Byte)` — Use a specific byte sequence (instead of the serialName) to identify this variant. All variants must use the same byte length.
- `@ByOrdinal(offset, size)` — Encode an enum by its ordinal (optionally offset and with a custom byte length). Variants can still override with `@SerializedByteValue`.
- `@SizePolymorphic` — Identify sealed class subtypes by their payload size instead of a discriminator byte. Subtypes are fixed-width, except at most one variable-size subtype is allowed as a catch-all fallback for sizes matching no fixed subtype.
- `@LengthPrefix(lengthAsShort)` on a sealed class — Write every subtype as a type-length-value record: its discriminator, then its length, then its bytes. The length counts the bytes after it, the subtype's whole frame; it is a byte, or 16 bits in the class's byte order with `lengthAsShort`. Decoding bounds the subtype by the length: bytes it has beyond its fields are skipped, so a later version may append fields, an `@Unsized` last property and a `@Trailing` tail end at the length, and fields may follow the record. Not with `@SizePolymorphic` or `canOverflow`.
- `@Fallback` — The subtype of a sealed class decoded for a discriminator no other subtype has, so a reader keeps going past a type it does not know. At most one per sealed class, with no `@SerializedByteValue`. Encoding one that encodes to the discriminator of another subtype throws, as it would read back as that subtype. Whether it holds the discriminator apart from its bytes or lays it out itself follows from whether it declares a `@Discriminator`.
- `@Discriminator` — The one property of a `@Fallback` that holds the discriminator it was read for, an integer of the discriminators' size in its own byte order. It takes no bytes in the subtype: it is read from, and written to, the discriminator, so it may be declared anywhere among the properties, inherited ones included. It cannot be nullable or in the flag header, and as it takes no bytes it has no `@Reserved` bytes, nor the `@Prefix`, `@Postfix` or `@Checksum` of a value class, around it. The fallback's other properties are then laid out after the discriminator (and the length, with `@LengthPrefix`) like those of any other subtype: it may have a flag header, a frame of its own, and extend the interfaces the other subtypes share, so the fields every record starts with read the same for a type nobody knows, and an `@Unsized` `ByteArray` keeps the rest as it was. Encoded on its own rather than through its sealed class, the fallback lays the property out where it is declared, so it goes before an `@Unsized` last property.
- A `@Fallback` **without** a `@Discriminator` lays the discriminator out itself: the sealed class reads it without consuming it, and the fallback's leading properties cover those bytes as ordinary fields, of whatever types and however many spell the discriminator out. That suits a discriminator with structure of its own — an op code and a result code together, say, each its own enum — which a single integer would flatten. Not with `@LengthPrefix`, which writes a length between the discriminator and the subtype, leaving the subtype no bytes of it to lay out; such a sealed class needs a `@Discriminator`. The frame must be accumulated `LEAST_SIGNIFICANT_FIRST`, as the discriminator is read from the bytes the subtype starts with.

```kotlin
@BytesLayout
sealed interface Reply {
    @BytesLayout
    @SerializedByteValue(0x13, 0x01)
    interface SpinDownSucceeded : Reply {
        val lowSpeed: UShort
        val highSpeed: UShort
    }

    /** Any other op code or result, read as the two bytes the known reply is told apart by. */
    @BytesLayout
    @Fallback
    interface Other : Reply {
        val request: RequestOpCode
        val result: ResultCode
        @Unsized val parameters: ByteArray
    }
}
```

A stream of records, each a type, a length and that many bytes, back to back to the end of a message. Every record starts with a time step whose size its flag header records, shared through a plain interface, the unknown ones included:

```kotlin
interface Timed {
    @FlagIndex(0) @Size(Length.`8_BIT`) @Size(Length.`16_BIT`) @Size(Length.`32_BIT`)
    val step: Int
}

@BytesLayout
@LengthPrefix
sealed interface Record {
    @BytesLayout
    @SerializedByteValue(0x20)
    interface Temperature : Record, Timed {
        val celsius: Short
    }

    @BytesLayout
    @Fallback
    interface Unknown : Record, Timed {
        @Discriminator val type: UByte
        @Unsized val value: ByteArray
    }
}

@BytesLayout
interface Chunk {
    val first: UInt
    @Unsized val records: List<Record>
}
```

`Temperature(step = 1000, celsius = -5)` is `20 05 01 E8 03 FB FF`: its type, its length, then a flag header picking a 16-bit step, the step and the temperature. `77 06 01 2C 01 AA BB CC` reads as `Unknown(step = 300, type = 0x77, value = AA BB CC)` and is written back as it was.

#### Hand-written options

A sealed `@BytesLayout` tells its subtypes apart by a discriminator. A subtype with fields is a sub-layout, a `@BytesLayout` interface. A subtype that is a value and nothing more needs no interface: it is a **hand-written option**, an object with the `@SerializedByteValue` it is written as. The `@Fallback` may be hand-written too, as a class holding nothing but its `@Discriminator`. Hand-written options need no `@Serializable`, and sit beside sub-layouts in one sealed type:

```kotlin
@BytesLayout
sealed interface Mode {
    @SerializedByteValue(0x01) data object Idle : Mode
    @SerializedByteValue(0x02) data object Running : Mode
    @BytesLayout @SerializedByteValue(0x03) interface Level : Mode { val value: Short }
    @Fallback data class Unknown(@Discriminator val raw: UByte) : Mode
}
```

`02` reads as `Mode.Running`, `03 07 00` as a `Mode.Level` of 7, and `7F` as `Mode.Unknown(0x7F)`, written back as it was. A `when` over the type is exhaustive, with the unknown case carrying the value.

- **Values**: DATA and the views hand out the options themselves, never anything generated in their place, so `Mode.Idle` is the value read wherever a `Mode` is. A root value is encoded and decoded with `ModeData.InterfaceSerializer`, as a property of a layout is; see [ksp](../ksp/#open-enumerations).
- **Fallback**: either kind, a hand-written class or a sub-layout. The `@Discriminator` property's type gives the width and signedness, `UByte` for one byte, `Short` for two read in the property's byte order, and must match the size of the `@SerializedByteValue`s.
- **Serial names**: an option is written under its `@SerialName`, else its qualified name, as kotlinx names it.
- **Sub-layouts without properties** read as the objects DATA generates for them.
- **`@SizePolymorphic`**: such a sealed layout tells its subtypes apart by their size, so all of them must be sub-layouts.

#### Open enumerations

A protocol field that holds one of a set of named values grows with the other side: a later version sends a value this version does not know. An enum class cannot hold such a value, so an open enumeration keeps it as it is and writes it back unchanged, and the [bytes code generator](../ksp/) exports it as one. Bits a later version adds to a field of option bits are kept by an [`@OtherFlags` property](#flag-header-bits-no-property-uses).

A sealed layout of hand-written options alone is an **open enumeration**: objects for the values it names and a `@Fallback` class for any other. On the wire it is the discriminator and nothing else, a number of one size, so it is read and written as one wherever a number can be:

```kotlin
@BytesLayout
sealed interface Profile {
    /** The profile every device supports. */
    @SerializedByteValue(0x01) data object Legacy : Profile
    @SerializedByteValue(0x02) data object Native : Profile
    @Fallback data class Unknown(@Discriminator val raw: UByte) : Profile
}

@BytesLayout
interface Connection {
    val profile: Profile
}
```

`Connection(Profile.Native)` is `02`; `7F` reads as `Connection(Profile.Unknown(0x7F))` and is written back as it was.

- **Hand-rolled**: a `@Serializable` sealed interface that is no `@BytesLayout`, with `@Serializable` options of the same kinds and nothing else, is held as the type it is: kotlinx serializes it and nothing is generated for it, so it serves a type declared where the code generator does not run. On the wire, and in a view, it is the same open enumeration.

### Byte stuffing

Escape delimiter bytes so they never appear literally in the content.

- `@ByteStuffed(escapeByte, mask)` — CSafe-style byte stuffing. Escapes a contiguous block aligned to the high bits of `escapeByte`.
- `@ByteStuffedXor(escapeByte, delimiter, additionalEscapedBytes, xorKey)` — PPP/HDLC-style byte stuffing. XORs escaped bytes with `xorKey`.
- `@ByteStuffedSlip(end, escapeByte, escapedEnd, escapedEsc)` — SLIP (RFC 1055) byte stuffing. Escapes the frame delimiter and the escape marker itself.
- `@ByteStuffedCobs` — COBS (Consistent Overhead Byte Stuffing) byte stuffing. Eliminates 0x00 bytes with ~1 byte overhead per 254 bytes.

### Generated classes

Written by the code generator, not by hand.

- `@Lacks(feature, reason)` — on a generated view or frame, once for each `MissingFeature` it lacks (`IN_PLACE_ENCODING`, `ZERO_COPY_READS`). See [what a generated class cannot do](../plugin/#what-a-generated-class-cannot-do).
