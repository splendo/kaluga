/*
 Copyright 2025 Splendo Consulting B.V. The Netherlands

    Licensed under the Apache License, Version 2.0 (the "License");
    you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

      http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing, software
    distributed under the License is distributed on an "AS IS" BASIS,
    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
    See the License for the specific language governing permissions and
    limitations under the License.

 */

package com.splendo.kaluga.bytes.annotations

import com.splendo.kaluga.bytes.ByteOrder
import com.splendo.kaluga.bytes.strings.Encoding
import com.splendo.kaluga.bytes.strings.StringEncodingSettings
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialInfo

/**
 * When applied, the encoded object will be prefixed by [value]
 * @property value the [ByteArray] to add as a Prefix
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.CLASS)
annotation class Prefix(val value: ByteArray)

/**
 * When applied, the encoded object will be postfixed by [value]
 * @property value the [ByteArray] to add as a Postfix
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.CLASS)
annotation class Postfix(val value: ByteArray)

/**
 * When applied to a [Serializable] enum class, variants are encoded by their ordinal plus [offset], using [size]
 * bytes in the byte order of the enclosing structure.
 * This avoids annotating every variant individually with [@SerializedByteValue][SerializedByteValue].
 *
 * A per-variant [@SerializedByteValue][SerializedByteValue] overrides [ByOrdinal] for that specific variant —
 * mixing is allowed but all resulting byte arrays must have the same byte length.
 *
 * @property offset value added to the ordinal before encoding. Use `offset = 1` for 1-based protocols.
 * @property size wire byte length of each ordinal value. Defaults to 1 byte (max 255 values + offset).
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.CLASS)
annotation class ByOrdinal(val offset: Int = 0, val size: Length = Length.`8_BIT`)

/**
 * When applied to a property, [before] reserved (padding) bytes are silently skipped before decoding this
 * property and zero-filled bytes are written before encoding it; [after] bytes are skipped/written after it.
 *
 * Use this for wire profiles that include reserved or padding bytes that carry no information.
 * Unlike [@Postfix][Postfix], `@Reserved` does **not** validate the byte values on decode — any content is silently discarded.
 * The padding belongs to the property's slot, so a nullable property that is absent has none.
 *
 * @property before number of reserved bytes immediately before this property in the wire format
 * @property after number of reserved bytes immediately after this property in the wire format
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class Reserved(val before: Int = 0, val after: Int = 0)

/**
 * When applied, the position of the header flag(s) to be used for storing headers will be set to [index].
 * If applied to a Boolean, the boolean will be stored as a flag at [index] instead of within the body itself.
 * If applied to an enum, its ordinal is stored in the flags starting at [index], across enough bits for all its
 * cases (i.e. `ceil(log2(caseCount))`) unless a wider [FlagWidth] is given.
 * If applied to an integer with [@FlagWidth][FlagWidth] but no [@Size][Size], the integer value is packed
 * directly into the flag bits (sub-byte numeric subfield). It is signed, in two's complement within its bits, unless its
 * type is unsigned or it is [@Unsigned][Unsigned]. A signed one narrower than a byte is rejected as an invalid layout.
 * If applied to a List/Map together with [@LengthPrefix][LengthPrefix], the element count is packed into
 * the flag header bits starting at [index] (8 bits for byte-length, 16 bits for short-length).
 *
 * If the index was already claimed by another property a [FlagIndexException] may be thrown.
 *
 * @property index the position of the header flag(s) to be used for storing headers
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class FlagIndex(val index: Int)

/**
 * Marks an unsigned integer property (a [UByte], [UShort], [UInt] or [ULong]) that holds the bits of its structure's
 * flag header that no other property uses.
 *
 * A property uses a header bit when it is a [FlagIndex] Boolean, has a presence bit, selects one of several [Size]s,
 * is packed into the header, is a count in it, or is read by a [PresentWhenAllSet]. Every other bit of the header is
 * held by this property, at the position it has in the header. Decoding sets the property to the header with the used
 * bits cleared, and encoding writes the bits it holds into the header.
 *
 * The type of the property fixes the width of the header: the header is as wide as the property however few bits the
 * other properties use, and they may use no bit beyond it. Encoding a value that has a used bit set throws
 * [com.splendo.kaluga.bytes.layout.ClaimedFlagBitsSet]. The property takes no bytes of the body, and a structure whose
 * properties all live in the flag header takes only its header's bytes when another structure holds it.
 *
 * A structure has at most one. It cannot be nullable, [Reserved] or [Trailing], nor carry [FlagIndex], [FlagWidth],
 * [PresentWhenAllSet] or an annotation that changes how a number is written, such as [Size].
 *
 * For example, a field of option bits may gain bits in a later version of a protocol. Without this property a reader
 * drops the bits it has no property for and writes them back as 0. With it, a value that is read and written back
 * keeps them.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class OtherFlags

/**
 * Marks a nullable property whose presence is *derived* from the flag bits at [indices] rather than from a dedicated
 * flag bit of its own: it is present on the wire exactly when all of those bits are set, and reserves no flag bit
 * itself. The listed bits are owned (and reserved) by the properties or flags they belong to. Use for a field gated by
 * a compound condition such as "present if C1 and C2".
 *
 * @property indices the flag bit positions that must all be set for this property to be present
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class PresentWhenAllSet(vararg val indices: Int)

/**
 * When applied, the width of the flags to be used by this element will be at minimum [bits] bits
 *
 * @property bits the number of bits the flag for this property will take up at a minimum
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class FlagWidth(val bits: Int = 1)

/**
 * When applied, the [com.splendo.kaluga.bytes.ByteOrder] in which this element is encoded is set to [order].
 * When applied to a class or collection, a [InvalidByteOrderException] may be thrown if the byte order changed.
 *
 * @property order the [com.splendo.kaluga.bytes.ByteOrder] in which to encode the element.
 * @property excludeStructure when `true` and applied to a class, [order] propagates as the default byte order
 *   for all child property values but does **not** affect the class's own array accumulation direction.
 *   This allows all fields in a class to encode their values in [order] while the class itself is still
 *   written sequentially rather than reversed. Has no effect when applied to a property.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.CLASS)
annotation class ByteOrder(val order: ByteOrder = ByteOrder.LEAST_SIGNIFICANT_FIRST, val excludeStructure: Boolean = false)

/**
 * When applied to a String, a [StringEncodingSettings.LengthPrefix] will be used as the [StringEncodingSettings.endMarking].
 * Similar encoding will be used to add a length to a List/Map.
 * Defaults to [StringEncodingSettings.LengthPrefix.ByteLength]
 *
 * **Combined with [@FlagIndex][FlagIndex] on a List/Map**: instead of writing count bytes into the body,
 * the element count is packed into the parent structure's flag header at the bit position given by
 * [@FlagIndex][FlagIndex]. The bit width is 8 for the default [ByteLength][StringEncodingSettings.LengthPrefix.ByteLength]
 * or 16 for [ShortLength][StringEncodingSettings.LengthPrefix.ShortLength]. This lets the count
 * occupy flag-header bytes that are laid out before the body fields — useful when the wire format
 * places the count before unrelated body fields that precede the list data (e.g. a packet header
 * that has [count][2B] [otherField][4B] [anotherField][4B] [items…]).
 *
 * **On a sealed class whose subtypes have a [@SerializedByteValue][SerializedByteValue]**: every value is written as
 * a type-length-value record, its discriminator, then the number of bytes of the subtype that follow, then those
 * bytes. The length bounds the subtype when decoding: bytes it has beyond its
 * fields are skipped, an [@Unsized][Unsized] last property runs to its end, and a [@Fallback][Fallback] subtype
 * reads any discriminator no other subtype has. The length is a byte, or a 16-bit number in the class's byte order
 * with [lengthAsShort]; [canOverflow] does not apply.
 *
 * @property lengthAsShort if `true` will use [StringEncodingSettings.LengthPrefix.ShortLength] (16-bit count)
 * @property canOverflow if `true` will use [StringEncodingSettings.LengthPrefix.WithOverflow] (also 16-bit when combined with [@FlagIndex][FlagIndex])
 * @property sentinel the [Byte] to use as the sentinel for [StringEncodingSettings.LengthPrefix.WithOverflow]
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.CLASS)
annotation class LengthPrefix(val lengthAsShort: Boolean = false, val canOverflow: Boolean = false, val sentinel: Byte = 0xFF.toByte())

/**
 * When applied to a [String] or [Char], [encoding] will be used for encoding each char.
 * A [Char] has a fixed size, so it takes [Encoding.ASCII] (one byte, the default for a Char), [Encoding.ISO_8859_1]
 * (Latin-1, one byte) or [Encoding.UTF_16] (two bytes). [Encoding.UTF_8] is rejected for a Char; use a [String] for UTF-8 text.
 *
 * @property encoding the [Encoding] to use.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class Encoded(val encoding: Encoding = Encoding.UTF_8)

/**
 * When applied to a String or Collection, they will be marked with `0x00` to indicate completion.
 * Will throw an exception if:
 * - Encoding a String and it contains `\u0000`
 * - Encoding a List and an encoded item starts with `0x00`
 * - Encoding a Map and an encoded key starts with `0x00`
 *
 * Combined with [Unsized] on a String the terminator becomes optional on decode: a value whose bytes end before the
 * terminator does is read all the same, the end of what holds it taken as the end of the String. Encoding is unchanged,
 * so a value read without a terminator is written back with one. That is for reading what another writer produced — a
 * value whose length is already known from the bytes holding it, such as a GATT characteristic read, where a device may
 * terminate or pad the text with `0x00` or write neither. Without [Unsized] a String that ends before its terminator is
 * refused. The pair does not apply to a Collection, which [Unsized] alone leaves unmarked.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class NullTerminated

/**
 * When applied to a numeric value, will encode as an unsigned value.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class Unsigned

/**
 * When applied to a numeric value, will calculate an integer using (`value * [multiplier] * 2.pow([binaryExponent]) * 10.pow([decimalExponent]) + [offset])`)
 *
 * Combine with any [Size] to set the preferred [Length] of the value to be encoded
 *
 * @property multiplier the multiplier to multiply the value to be encoded with
 * @property decimalExponent the exponent of the decimal component the value will be multiplied with so that `scaled = value * 10.pow(decimalExponent)`
 * @property binaryExponent the exponent of the binary component the value will be multiplied with so that `scaled = value * 2.pow(binaryExponent)`
 * @property offset the offset the value will be offset by so that `scaled = value + offset`
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class Scalar(val multiplier: Int = 1, val decimalExponent: Int = 0, val binaryExponent: Int = 0, val offset: Int = 0)

/**
 * When applied to a numeric (Float or Double) field, encodes the value as a proportional mapping
 * across the full unsigned range of the wire integer:
 *   `wire = round((value − min) / (max − min) × (2^bits − 1))`
 *   `value = wire / (2^bits − 1) × (max − min) + min`
 *
 * Use [@Size][Size] to control the wire bit-width (defaults to the field type's natural size).
 * A single [@Size][Size] is required; multiple sizes are not supported.
 *
 * Example — 16-bit full-range humidity (0x0000 = 0 %, 0xFFFF = 100 %):
 * ```kotlin
 * @Range(0.0, 100.0) @Size(Length.`16_BIT`) val percent: Double
 * ```
 *
 * @property min the decoded value corresponding to a wire value of 0x00…0
 * @property max the decoded value corresponding to the maximum wire value (0xFF…F for the given bit-width)
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class Range(val min: Double = 0.0, val max: Double = 1.0)

/**
 * When applied to a numeric value, it will be encoded as either [com.splendo.kaluga.bytes.medfloat.MedFloat16] or [com.splendo.kaluga.bytes.medfloat.MedFloat32], depending on [Size]
 * Can only add [Length.`16_BIT`] or [Length.`32_BIT`] using [Size].
 * Size defaults to:
 * - [Length.`16_BIT`] for [Byte], [Short], and [Float]
 * - [Length.`32_BIT`] for [Int], [Long], and [Double]
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class MedFloat

/**
 * When applied to a numeric value this will set [length] as the length to be encoded.
 * When applied to Double or Float, [length] must be either [Length.`32_BIT`] or [Length.`64_BIT`].
 * When combined with [MedFloat], [length] must be either [Length.`16_BIT`] or [Length.`32_BIT`].
 *
 * When applied to a Collection, will determine the length of the size indicating bytes.
 *
 * When this flag is repeated, the best fitting [length] will be picked and flags will be added to the header to indicate which value was picked
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Repeatable
@Target(AnnotationTarget.PROPERTY)
annotation class Size(val length: Length)

/**
 * When applied to a String or Collection, no end marking will be applied.
 * This will result in a [DataAfterUnconstrainedData] exception if data (besides checksum or postfix) is added after this element,
 * including a next item after an item of a collection that ends in this element.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class Unsized

/**
 * Marks a nullable property as part of the optional tail of a structure, for a protocol that grows a value by
 * appending fields to it: the property is present when the bytes of the value reach it, and `null` when they end
 * before it. No flag bit records its presence, so the flag header is the same with or without it. Encoding writes no
 * bytes for a `null` one, so the value ends before it.
 *
 * The bytes "reach" the property when at least one byte is left where it starts; bytes that end inside it are as
 * short as any value that ends inside a property, and do not decode. The end of the value is the end of what bounds
 * the structure: the length of a type-length-value record (see [LengthPrefix] on a sealed class) for a subtype, else
 * the end of the whole value less any [Checksum] and [Postfix], so like [Unsized] such a structure is the last
 * property of what holds it, and cannot be an item of a collection.
 *
 * Only a tail of the properties can be optional: every property after a [Trailing] one is [Trailing] too, and a
 * non-`null` one after a `null` one is not encoded, as it would read back in the place of the `null` one. A [Trailing]
 * property is written in whole bytes of the body: it cannot be a Boolean, in the flag header ([FlagIndex] on a
 * Boolean, an enum or a flag-packed number, a collection counted in the flag header), [PresentWhenAllSet],
 * [NullIfEmpty], [Reserved], [Unsized] or [DeltaCoded], nor follow a property that runs to the end of the value.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class Trailing

/**
 * When applied to a Collection, a null flag will be added and set to 0 if the list is empty (resulting in no length being encoded in the body).
 * Without it, a nullable Collection that is empty is present: its flag is set and its count is encoded.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class NullIfEmpty

/**
 * When applied to a Collection (a List, Set, Map, array, or primitive array such as a [ByteArray]), it is encoded as
 * exactly [count] items (entries for a Map) with no length prefix and no terminator, so it can sit anywhere in a
 * structure. When every item has a fixed size the collection has one too, and so does a structure holding it.
 *
 * Encoding a collection of another size throws [UnexpectedItemCount]; decoding reads exactly [count] items. A nullable
 * Collection keeps its presence flag and encodes nothing when `null`.
 *
 * It cannot be combined with [LengthPrefix], [Unsized], [NullTerminated], [Terminal], [Size], [NullIfEmpty] or byte
 * stuffing, as those mark the end of the collection another way, and [count] must not be negative.
 *
 * @property count the number of items the collection always has.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class Count(val count: Int)

/**
 * Marks a [ByteArray], or another collection of [Byte] items, whose bytes are signed numbers rather than opaque octets.
 * It changes nothing in how the bytes are written or read: the layout export of the bytes code generator describes the
 * items of such a property as unsigned bytes unless it is `@Signed`. A number says so by its type, [Byte] or [UByte],
 * so the code generator reports `@Signed` on one as an error.
 */
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.PROPERTY)
annotation class Signed

/**
 * Bounds a String or a Collection (a List, Set, Map, array or primitive array such as a [ByteArray]): a String holds at
 * most [length] bytes of encoded characters, a Collection at most [length] items (entries for a Map). It changes nothing
 * in how the value is written, so the bound is part of the layout wherever the layout is read, such as by a codec
 * generated from it in another language, and it is checked on both sides: encoding a longer value throws
 * [MaxLengthExceeded], and decoding one refuses it the same way.
 *
 * It cannot be combined with [Count], which already fixes the number of items, nor applies to a String of one [Size],
 * whose length is fixed; [length] must not be negative.
 *
 * @property length the most bytes a String, or items a Collection, may hold.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class MaxLength(val length: Int)

/**
 * Encodes a List or primitive array of integers as its first item, then a signed step of [step] per further item: the
 * difference from the item before it. The first item has the size and signedness of an item, from its type,
 * [@ItemSize][ItemSize] and [@ItemUnsigned][ItemUnsigned], in the items' byte order, and every further item is the
 * one before it plus its step modulo 2 to the power of that size, so a step wraps around as the first item does.
 *
 * Nothing records how many items there are: like [Unsized] the list runs to the end of what holds it, the bytes the
 * length of a type-length-value record counts (see [LengthPrefix] on a sealed class) or the whole value less any
 * checksum and postfix, so nothing can follow it. It holds `1 + (bytes - first item) / step` items; no bytes at all is
 * an empty list, and bytes that are not a first item and whole steps do not decode.
 *
 * Encoding throws when an item does not fit the size of an item or the step to it does not fit [step], so a list is
 * never written truncated. It cannot be combined with another end marking or [NullIfEmpty], cannot be nullable, and
 * needs items that are integers of one size, in a frame accumulated least significant first. It does not apply to a
 * Set, which would drop the items a step of 0 repeats.
 *
 * @property step the size of every step, at most the size of an item.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class DeltaCoded(val step: Length)

/**
 * When applied to a sealed polymorphic class, subtypes are identified by their remaining payload
 * byte count instead of a prefix byte identifier. The expected byte count for each subtype is
 * computed automatically from its field annotations — no manual size declaration is required.
 *
 * All subtypes must have statically-known sizes (fixed-width numerics, nested structures and [Count] collections of
 * fixed-size items only).
 * A subtype with variable-size fields (unsized strings, collections, nullable body fields, etc.)
 * causes a [SerializationException] at descriptor construction time.
 *
 * A field of a [SizePolymorphic] type must be the last field in its parent structure; any sibling
 * that follows will throw [DataAfterUnconstrainedData] when encoding. [Prefix], [Postfix], and
 * [Checksum] on the parent class are unaffected — they are written in [BinaryBuilder.build], not
 * via [BinaryBuilder.addAction].
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.CLASS)
annotation class SizePolymorphic

/**
 * Marks the subtype of a sealed class that is decoded for any discriminator none of its other subtypes has, so a
 * reader can skip a type it does not know and keep going. It has no [@SerializedByteValue][SerializedByteValue], and at
 * most one subtype is a fallback. Where it holds the discriminator follows from whether it declares a
 * [@Discriminator][Discriminator] property.
 *
 * **With a [@Discriminator][Discriminator] property** that property holds the discriminator it was read for, in no
 * bytes of its own, and an encoder writes that number where the discriminator goes. Its other properties are laid out
 * after the discriminator (and the length, with [@LengthPrefix][LengthPrefix] on the sealed class) like those of any
 * other subtype, so it may have a flag header, extend the interfaces that give the other subtypes their leading fields,
 * and keep the rest of the bytes in an [@Unsized][Unsized] `ByteArray` as they were. Encoded on its own rather than
 * through the sealed class, the fallback lays that property out where it is declared, like any other, so it goes before
 * an [@Unsized][Unsized] last property. A [@LengthPrefix][LengthPrefix] sealed class needs one, as its length is
 * written between the discriminator and the subtype, leaving no room for the subtype to cover it.
 *
 * **Without one** the discriminator is part of the fallback's own layout: the sealed class reads it without consuming
 * it, and the fallback's leading properties cover those bytes as ordinary fields, of whatever types and however many
 * spell the discriminator out — an enum each, say, where the discriminator is an op code and a result code together.
 *
 * Either way, a fallback that encodes to the discriminator of another subtype is refused, as it would read back as that
 * subtype.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.CLASS)
annotation class Fallback

/**
 * Marks the property of a [@Fallback][Fallback] subtype that holds the discriminator it was read for. It is not laid
 * out in the subtype's bytes: it is read from, and written to, the discriminator of the sealed class, so it can be any
 * property of the subtype, one inherited from a shared interface included. It is an integer of the size of the other
 * subtypes' discriminators, read in its own byte order, and cannot be nullable or packed into the flag header. As it
 * takes no bytes in the subtype, it cannot have [Reserved] bytes, or a [Prefix], a [Postfix] or a [Checksum] of a value
 * class, around it either.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class Discriminator

/**
 * Adds a [com.splendo.kaluga.bytes.crc.CRC] value of size [width] to the end of the body (before any prefix)
 * If the decoded checksum does not match the calculated checksum of the body and BytesFormat.validateChecksum is `true` will result in a [InvalidChecksumException].
 *
 * @see [com.splendo.kaluga.bytes.crc.CRC.invoke]
 *
 * @param width the width of the CRC in bits. Must be between 1 and 64 bits.
 * @param polynomial the polynomial used to compute the CRC.
 * @param init the initial value of the CRC.
 * @param xorOut the value to XOR with the result to get the final CRC.
 * @param reflectIn whether to reflect the input bytes before computing the CRC.
 * @param reflectOut whether to reflect the output bytes after computing the CRC.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.CLASS)
annotation class Checksum(val width: Int, val polynomial: ULong, val init: ULong, val xorOut: ULong = 0u, val reflectIn: Boolean = false, val reflectOut: Boolean = false)

/**
 * Can be added to elements of an Enum or Polymorphic class. This replaces serializing using the encoded SerialName with [value].
 *
 * All entries in the same sealed class or enum must supply the same number of bytes.
 * The format validates this at descriptor construction time and throws if lengths are inconsistent.
 *
 * @property value the byte sequence to use as an identifier. A single byte is the common case; multi-byte
 *   values allow 2-byte (or wider) discriminators as long as every entry in the class uses the same length.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.CLASS)
annotation class SerializedByteValue(vararg val value: Byte)

/**
 * Applies CSafe-style byte stuffing so a delimiter never appears literally in the content, using a
 * [com.splendo.kaluga.bytes.stuffing.ByteStuffingScheme.CSafe] scheme. Only for [ByteOrder.LEAST_SIGNIFICANT_FIRST].
 *
 * - On the **root class** the body and any [Checksum] are stuffed after encoding (and un-stuffed before decoding), while a
 *   [Prefix] and [Postfix] frame the stuffed region untouched — the CSafe frame `[start flag][stuffed body+checksum][stop flag]`.
 * - On a **nested class** the body and any [Checksum] are stuffed while a [Prefix]/[Postfix] frame it untouched (as on the
 *   root), bounded by its terminator ([Terminal]) or — with no [Terminal], as CSafe has no delimiter — by being the last, unsized field.
 * - On a **String or Collection property** CSafe has no delimiter of its own, so it requires an explicit [Terminal] drawn
 *   from the bytes it escapes (`0xF0..0xF2` by default — not [escapeByte], which is still emitted literally as a prefix).
 *   It cannot protect a `0x00` terminator; use `@ByteStuffedXor(delimiter = 0x00)` or [ByteStuffedCobs] for that.
 *
 * The escaped values are the contiguous `[mask]`-aligned block sharing the high bits of [escapeByte]; defaults escape `0xF0..0xF3`.
 *
 * @property escapeByte the byte prepended to an escaped value (and itself always escaped)
 * @property mask the low-bit mask of the escaped block sharing the high bits of [escapeByte]
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.CLASS, AnnotationTarget.PROPERTY)
annotation class ByteStuffed(val escapeByte: Byte = 0xF3.toByte(), val mask: Byte = 0x03)

/**
 * Terminates a String or Collection with [terminator] instead of the default `0x00`.
 *
 * - **With** [ByteStuffed] — the one scheme that has no delimiter of its own — it is required, and the content is
 *   stuffed so it may contain [terminator] freely. The scheme must escape [terminator], so it must be one of
 *   `0xF0..0xF2` by default.
 * - **With a delimiter scheme** ([ByteStuffedXor], [ByteStuffedSlip], [ByteStuffedCobs]) it is rejected: the
 *   terminator is the scheme's own delimiter, which is what the stuffing escapes. Choose it through the scheme
 *   instead — `@ByteStuffedXor(delimiter = ...)` or `@ByteStuffedSlip(end = ...)`. [ByteStuffedCobs] always
 *   terminates with `0x00`.
 * - **Without** stuffing it is a plain byte terminator: the encoded content must not contain [terminator] (encoding
 *   fails if it does), and for a Collection no item may start with it.
 *
 * @property terminator the byte marking the end of the String or Collection
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class Terminal(val terminator: Byte)

/**
 * Applies PPP/HDLC-style byte stuffing, using a [com.splendo.kaluga.bytes.stuffing.ByteStuffingScheme.Xor] scheme. Only for
 * [ByteOrder.LEAST_SIGNIFICANT_FIRST]. Applies in the same positions as [ByteStuffed]; because the delimiter is explicit,
 * this can protect a `0x00` terminator (use `delimiter = 0x00` on a String or Collection — no [NullTerminated] needed).
 *
 * Each escaped byte is stored XOR-ed with [xorKey]. [escapeByte] and [delimiter] are always escaped in addition to [additionalEscapedBytes].
 *
 * @property escapeByte the byte prepended to an escaped value (and itself always escaped)
 * @property delimiter the terminator byte the content is framed with (always escaped)
 * @property additionalEscapedBytes further byte values to escape beyond [escapeByte] and [delimiter]
 * @property xorKey the value XOR-ed with an escaped byte to produce its stored form
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.CLASS, AnnotationTarget.PROPERTY)
annotation class ByteStuffedXor(val escapeByte: Byte, val delimiter: Byte, val additionalEscapedBytes: ByteArray = [], val xorKey: Byte = 0x20)

/**
 * Applies SLIP-style byte stuffing (RFC 1055), using a [com.splendo.kaluga.bytes.stuffing.ByteStuffingScheme.Slip] scheme.
 * Only for [ByteOrder.LEAST_SIGNIFICANT_FIRST]. Applies in the same positions as [ByteStuffed]. Its delimiter is
 * [end] (`0xC0`), so on a String or Collection that is the terminator. Set [end] to use a different one — a [Terminal]
 * is rejected, as only [end] and [escapeByte] are escaped and any other byte could appear literally in the content.
 *
 * @property end the frame delimiter byte, escaped within the content (also the terminator)
 * @property escapeByte the escape marker
 * @property escapedEnd the stored byte representing an escaped [end]
 * @property escapedEsc the stored byte representing an escaped [escapeByte]
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.CLASS, AnnotationTarget.PROPERTY)
annotation class ByteStuffedSlip(val end: Byte = 0xC0.toByte(), val escapeByte: Byte = 0xDB.toByte(), val escapedEnd: Byte = 0xDC.toByte(), val escapedEsc: Byte = 0xDD.toByte())

/**
 * Applies COBS byte stuffing (Consistent Overhead Byte Stuffing), using [com.splendo.kaluga.bytes.stuffing.ByteStuffingScheme.Cobs].
 * Only for [ByteOrder.LEAST_SIGNIFICANT_FIRST]. Applies in the same positions as [ByteStuffed]. COBS eliminates `0x00`
 * from the output with ~1 byte overhead per 254, so on a String or Collection it uses the default `0x00` terminator.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialInfo
@Target(AnnotationTarget.CLASS, AnnotationTarget.PROPERTY)
annotation class ByteStuffedCobs
