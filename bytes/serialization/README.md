# Bytes Serialization

| Android | iOS | JVM | JS | WasmJS | macOS | tvOS | watchOS |
|:-:|:-:|:-:|:-:|:-:|:-:|:-:|:-:|
| ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |

Runtime byte serialization using `BytesFormat`, a Kotlin Serialization [`BinaryFormat`](https://kotlinlang.org/docs/serialization.html#binary-format) that reads the [`@BytesLayout` annotations](../annotations/) to encode and decode compact binary wire formats.

## Installing

This library is available on Maven Central. You can import Kaluga Bytes Serialization as follows:

```kotlin
repositories {
    // ...
    mavenCentral()
}
// ...
dependencies {
    // ...
    implementation("com.splendo.kaluga.bytes:serialization:$kalugaVersion")
}
```

## Basic usage

Mark a `@Serializable` data class with the annotations of the [annotations](../annotations/) module to describe its wire format. (`@BytesLayout` itself only applies to the interfaces the [bytes code generator](../ksp/) generates from; a hand-written `@Serializable` class carries the layout annotations directly.)

```kotlin
@Serializable
data class HeartRate(
    @Size(Length.`8_BIT`)
    @Unsigned
    val bpm: Int,
)

// Encode to bytes, using the default format
val bytes = BytesFormat.encodeToByteArray(HeartRate.serializer(), HeartRate(bpm = 72))

// Decode from bytes
val decoded = BytesFormat.decodeFromByteArray(HeartRate.serializer(), bytes)
```

## Configuration

`BytesFormat` is a sealed class whose companion `Default` is itself a ready-to-use format — that's what `BytesFormat.encodeToByteArray`/`decodeFromByteArray` above call into. Build a configured format from it with the `BytesFormat { }` builder:

```kotlin
val format = BytesFormat {
    validateChecksum = false     // Validate @Checksum on decode (default: true)
    serializersModule = EmptySerializersModule()
}
```

## Serialization

The `BytesFormat` can be used to easily (De)Serialize Objects into ByteArrays usable by most Bluetooth-style binary protocols. By default this will serialize as follows:

Booleans will be added to the next available byte. Up to 8 booleans in a row will fit in a single byte, their bit position determined by their order.
Numbers will be serialized as their byte length implies (e.g. an Int is 4 bytes, a Short 2)
Strings and Collections will be prefixed with a single byte containing their length. If longer encoding will fail.
Polymorphic and Enum classes will serialize their serialName as a string with no length prefix.
When an element is nullable, a nullable flag will be added to the flags header. The position in the flags header is determined by order of the element within the object.

Multiple flags are available to change this behaviour:

- Use `@Prefix` to always add bytes to the start of the structure.
- Use `@Postfix` to always add bytes to the end of the structure.
- Use `@Checksum` to add checksum bytes (of width `Checksum.width`) between the body and the `Postfix`. Checksum will be calculated over body only.
When decoding, if `validateChecksum` is `true` the checksum will be automatically compared to the checksum in the data and throw an exception if they don't match.
- Use `@FlagIndex` to change the position of the header flag(s) to be used for storing headers.
If applied to a Boolean, the boolean will be stored as a flag instead of within the body itself.
- Use `@FlagWidth` to change the width of the flags to be used by this element. If the desired width is bigger than this width, flag will be ignored.
- Use `@OtherFlags` on an unsigned integer property to hold the flag header bits no other property uses. Its type fixes the width of the header, and encoding a value with a used bit set throws `ClaimedFlagBitsSet`. See [Flag header bits no property uses](../annotations/#flag-header-bits-no-property-uses).
- Use `@ByteOrder` to change the byte order in which this element is encoded. Nested structures must have the same byte order, though primary types can change.
- Use `@LengthPrefix` to change the length prefix used in Strings or Collections.
- Use `@Encoded` to change the encoding used in Strings.
- Use `@NullTerminated` to change the end marking of a Collection of String to be determined by a null byte instead of a length prefix. On a String, combining it (or `@Terminal(byte)`) with `@Unsized` makes the terminator optional on decode, so a value another writer bounded by its own length — writing no terminator — is read all the same; encoding still writes it
- Use `@Unsigned` to encode numbers as unsigned.
- Use `@Scalar` to encode numbers as a scalar value. Length can be modified using `@Size`, defaults to ``Length.`16_BIT` `` for Floats and ``Length.`32_BIT` `` for Doubles
- Use `@MedFloat` to encode numbers as a MedFloat value. Can have its sizing determined by `@Size`. When ``Length.`16_BIT` `` encodes as `com.splendo.kaluga.bytes.medfloat.MedFloat16`, when ``Length.`32_BIT` `` encodes as `com.splendo.kaluga.bytes.medfloat.MedFloat32`.
Any other `@Size` is not allowed.
- Use `@Size` to change the length of the bytes used to encode a numeric value.
When multiple are added, the smallest `Length` that fits the entire number will be used and flags will be added to the header to indicate which size was picked.
For Float/Double values, this can only be ``Length.`32_BIT` `` or ``Length.`64_BIT` ``, for `@MedFloat` it is restricted to ``Length.`16_BIT` `` and ``Length.`32_BIT` ``.
- Use `@Unsized` to mark a String or Collection as Unsized, meaning all remaining bytes (with the exception of any `@Checksum` or `@Postfix`) belong to this object.
Attempting to encode data after will lead to an exception. So does an item of a collection after an item that ends this way, such as a class whose last property is `@Unsized`, as it would take the items after it; a collection whose last item ends this way runs to the end as well. A type-length-value record is bounded by its length, so records may follow one another.
- Use `@Count(n)` to encode a Collection (including a `ByteArray`) as exactly `n` items with no length prefix or terminator, such as a raw register block in the middle of a record. Encoding another number of items throws `UnexpectedItemCount`; a `@Count` collection of fixed-size items keeps its structure's size fixed, so it can be part of a `@SizePolymorphic` subtype.
- Use `@DeltaCoded(step)` to encode a List or array of integers as its first item, then the signed difference to each next item in `step` bytes, wrapping around the size of an item. Like `@Unsized` it runs to the end of what holds it, such as a type-length-value record, and its count follows from the bytes left; no bytes decode as an empty list, and bytes that are not a first item and whole steps throw `ByteArrayEndedBeforeSerializationCompleted`. Encoding an item or a step that does not fit throws `IllegalArgumentException` rather than truncating it. ``@DeltaCoded(Length.`8_BIT`) val samples: List<Short>`` encodes 16, 18, 15 as `10 00 02 FD`.
- Use `@Trailing` on the nullable properties a protocol appends to a value, so a value sent without them decodes with them `null`: each is present when the bytes of the value (or of its type-length-value record) reach it. Only a tail of the properties can be `@Trailing`, a `null` one writes nothing, and a non-`null` one after a `null` one throws `TrailingAfterAbsent`. See [Optional tails](../annotations/#optional-tails) for what bounds a value and what a trailing property can be.
- Use `@NullIfEmpty` to mark a Collection as nullable if it is empty. When null its size will not be encoded. Without it, a nullable Collection that is empty is still present and its size is encoded.
- Use `@SerializedByteValue` to change the byte identifier of an Enum or Polymorphic class. This replaces serializing its serial name as an unsized string.
- Use one of `@ByteStuffed` (CSafe-style, escapes `0xF0`-`0xF3` via `0xF3`), `@ByteStuffedXor` (PPP/HDLC-style over an explicit byte set), `@ByteStuffedSlip` (SLIP/RFC 1055, delimiter `0xC0`) or `@ByteStuffedCobs` (COBS, eliminates `0x00` with ~1 byte per 254 overhead) to byte-stuff so a delimiter never appears literally in the content (only for `LEAST_SIGNIFICANT_FIRST` byte order). On the root structure it stuffs the body and `@Checksum` while leaving a `@Prefix`/`@Postfix` frame untouched (the CSafe frame `[start flag][stuffed body+checksum][stop flag]`). On a String or Collection property it is itself a terminated marking (no `@NullTerminated` needed), stuffing the content so the terminator stays unambiguous. A delimiter scheme terminates with its own delimiter and rejects `@Terminal`: use `@ByteStuffedXor(escapeByte = …, delimiter = …)` or `@ByteStuffedCobs` (always `0x00`), and `@ByteStuffedSlip(end = …)` (`0xC0` by default). CSafe has no delimiter of its own, so `@ByteStuffed` on a String or Collection requires a `@Terminal` drawn from the bytes it escapes (`0xF0`-`0xF2` by default, not its escape byte); it cannot protect a `0x00` terminator. Without stuffing, `@Terminal(byte)` is a plain byte terminator (the encoded content must not contain that byte). Stuffing also applies to nested structures and value classes: they stuff their body and `@Checksum` within any `@Prefix`/`@Postfix`, bounded by their terminator (a delimiter scheme's delimiter, or an explicit `@Terminal`) or, when unterminated, by being the last, unsized field. A stuffed structure inside another stuffed structure is stuffed once per layer.

Equivalent flags are available to encode items in a List (e.g. `@ItemSize`) or key/values in a Map (e.g. `@KeyEncoded`, `@ValueNullTerminated`). See the [annotations](../annotations/) module for the complete reference of every annotation and its parameters.

## Enums and polymorphism

In addition to `@SerializedByteValue` above:

- `@ByOrdinal(offset, size)` — Encode enum ordinals by position instead of the serialName, with an optional offset and custom byte width. A per-variant `@SerializedByteValue` can still override this for that variant.
- `@SizePolymorphic` — Identify sealed class subtypes by their payload byte count instead of a discriminator byte. Subtypes are fixed-width, except at most one variable-size subtype is allowed as a catch-all fallback for byte counts matching no fixed subtype.
- `@LengthPrefix` on a sealed class — Write each subtype as a type-length-value record: its discriminator, then the number of bytes that follow (a byte, or 16 bits with `lengthAsShort`), then the subtype. Decoding bounds the subtype by that length, skipping bytes it does not read, so a list of records `@Unsized` runs back to back to the end of what holds it.
- `@Fallback` — Mark the subtype decoded for any discriminator no other subtype has, so an unknown record is kept and encoded back unchanged.
- `@Discriminator` — Mark the one property of a `@Fallback` that holds the discriminator it was read for, which is read from and written to the discriminator rather than laid out in the subtype. The fallback's other properties are then laid out after the discriminator like any other subtype's. A `@Fallback` without one starts at the discriminator instead, which its own leading properties read as ordinary fields, of whatever types spell it out; not with `@LengthPrefix`, which writes a length between the two.
- `@FlagIndex` on a sealed property — Pack its discriminator into the flag header of the structure holding it rather than writing it before the subtype, across as many bits as the largest `@SerializedByteValue` needs or `@FlagWidth` asks for, so a flag bit selects which fields come next. Every subtype needs a one-byte `@SerializedByteValue` that fits; not with `@Fallback`, `@LengthPrefix`, `@SizePolymorphic` or a nullable property.
- An open enumeration is a sealed interface of objects with a `@SerializedByteValue` each and a `@Fallback` data class holding nothing but its `@Discriminator`: the discriminator alone on the wire, and a value no object has is kept in the fallback and written back as it was.

```kotlin
@Serializable
@LengthPrefix
sealed interface Reading

@Serializable
@SerializedByteValue(0x20)
data class Temperature(val celsius: Short) : Reading

@Serializable
@Fallback
data class Other(@Discriminator val type: UByte, @Unsized val value: ByteArray) : Reading

// Temperature(-5) encodes to 20 02 FB FF; 99 02 01 02 decodes to Other(0x99, [01, 02]).
```

## Integration

`BytesFormat` works with Kotlin Serialization's standard `@Serializable` plugin. Its `serializersModule` carries the same Contextual and Polymorphic serialization the rest of kotlinx.serialization uses — in particular, an *open* (non-sealed) class hierarchy needs its subtypes registered there, since they aren't known from the type declaration the way a sealed hierarchy's are:

```kotlin
// An open (non-sealed) hierarchy needs its subtypes registered in the SerializersModule;
// a sealed hierarchy dispatches automatically and needs no such registration.
val format = BytesFormat {
    serializersModule = SerializersModule {
        polymorphic(Base::class) {
            subclass(A::class)
            subclass(B::class)
        }
    }
}
```

When decoding with polymorphic types, discriminators are read as byte sequences (or byte counts for `@SizePolymorphic`) instead of as embedded serialNames.
