/*
 Copyright 2026 Splendo Consulting B.V. The Netherlands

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

package com.splendo.kaluga.bytes.layout

import kotlinx.serialization.SerializationException

/**
 * Thrown when a Flag is set that has already been reserved by a sibling node.
 */
class FlagIndexException(message: String) : SerializationException(message)

/**
 * Thrown when ByteOrder is changed in a sub-structure. Changing byte orders is only allowed for predictable types such as numeric types.
 */
class InvalidByteOrderException(message: String) : SerializationException(message)

/**
 * Thrown when byte stuffing is used in an unsupported position or configuration
 * (e.g. a nested field, a non-LSB byte order, or a scheme that cannot protect the delimiter).
 */
class UnsupportedByteStuffing(message: String) : SerializationException(message)

/**
 * Thrown when the byte discriminators of an enum or polymorphic type do not all have the same length.
 */
class InconsistentDiscriminatorLength(message: String) : SerializationException(message)

/**
 * Thrown when the subtypes of a size-polymorphic sealed type cannot be told apart by their byte size.
 */
class InvalidSizePolymorphic(message: String) : SerializationException(message)

/**
 * Thrown when a sealed type's `@LengthPrefix` or `@Fallback` cannot apply, such as a fallback without a
 * `@Discriminator` property to hold the discriminator.
 */
class InvalidSealedLayout(message: String) : SerializationException(message)

/**
 * Thrown when `@DeltaCoded` cannot apply to a property, such as one that is not a list of integers of one size, or
 * one combined with another end marking.
 */
class InvalidDeltaCoding(message: String) : SerializationException(message)

/**
 * Thrown when an enum combines annotations that cannot apply to it, such as a checksum, or a prefix on a flag-packed enum.
 */
class InvalidEnumLayout(message: String) : SerializationException(message)

/**
 * Thrown when `@OtherFlags` cannot apply: a property that is not an unsigned integer, is nullable or placed by another
 * annotation, a second one in a structure, or a type narrower than the flag header bits the other properties claim.
 */
class InvalidOtherFlagsLayout(message: String) : SerializationException(message)

/**
 * Exception thrown when the `@OtherFlags` property [name] is encoded with [bits] set, flag header bits that other
 * properties of its structure claim, so they would not read back as it holds them.
 */
class ClaimedFlagBitsSet(val name: String, val bits: ULong) : SerializationException() {
    override val message: String = "@OtherFlags '$name' sets the flag header bits 0x${bits.toString(16)}, which other properties of its structure claim"
}

/**
 * Thrown when the numeric annotations on a property describe an encoding that cannot be represented,
 * such as a [NumericSettings.Decimal] with a 16-bit size.
 */
class InvalidNumericSettings(message: String) : SerializationException(message)

/**
 * Thrown when a [Char] is given an encoding without a fixed size, such as UTF-8.
 */
class UnsupportedCharEncoding(message: String) : SerializationException(message)

/**
 * Thrown when a `@Count` cannot apply: a negative count, a property that is not a collection, or a collection that
 * also marks its end another way.
 */
class InvalidCountLayout(message: String) : SerializationException(message)

/**
 * Thrown when a `@MaxLength` cannot apply: a negative length, a property that is not a String or a collection, or one
 * whose length is already fixed by `@Count` or a single `@Size`.
 */
class InvalidMaxLengthLayout(message: String) : SerializationException(message)

/**
 * Exception thrown when the String or collection [name], bounded by `@MaxLength` at [maxLength] bytes or items, is
 * encoded with, or decoded from, [size] of them; while decoding a collection with no count before its items, [size] is
 * how many had been read when the bound was passed.
 */
class MaxLengthExceeded(val name: String, val maxLength: Int, val size: Int) : SerializationException() {
    override val message: String = "'$name' holds $size, more than its @MaxLength of $maxLength"
}

/**
 * Thrown when `@Trailing` cannot apply: a property after a trailing one that is not trailing itself, a trailing
 * property that is not nullable or not written in whole bytes of the body, or a structure with a trailing tail where
 * nothing bounds it, such as before another property or as the item of a collection.
 */
class InvalidTrailingLayout(message: String) : SerializationException(message)

/**
 * Exception thrown when the `@Trailing` property [name] is encoded while [absent], a trailing property before it, is
 * `null`: the value ends at its first absent trailing property, so [name] would read back as [absent].
 */
class TrailingAfterAbsent(val name: String, val absent: String) : SerializationException() {
    override val message: String = "@Trailing '$name' is set while '$absent' before it is null; a value ends at its first null @Trailing property"
}

/**
 * Exception thrown when the collection [name], fixed at [count] items by `@Count`, is encoded with [size] items.
 */
class UnexpectedItemCount(val name: String, val count: Int, val size: Int) : SerializationException() {
    override val message: String = "'$name' must have exactly $count items, but has $size"
}

/**
 * Exception thrown if trying to add data after data of an unconstrained size, such as an `@Unsized` collection.
 * Since such data does not indicate an end point, there is no way to know when to stop decoding it.
 */
class DataAfterUnconstrainedData(override val message: String?) : SerializationException()

/**
 * Exception thrown if the [ByteArray] being decoded is smaller than its layout requires.
 */
class ByteArrayEndedBeforeSerializationCompleted(override val message: String) : SerializationException()

/**
 * Exception thrown if the [ByteArray] being decoded is bigger than its layout allows.
 */
class UnexpectedBytesRemaining(override val message: String) : SerializationException()

/**
 * Exception thrown when a terminator-marked collection has an item that starts with the terminator byte,
 * which would be indistinguishable from the end of the collection.
 */
class UnexpectedTerminator(override val message: String) : SerializationException()

/**
 * Exception thrown if the prefix of a structure does not match its configured prefix.
 */
class InvalidPrefix(override val message: String) : SerializationException()

/**
 * Exception thrown if the postfix of a structure does not match its configured postfix.
 */
class InvalidPostfix(override val message: String) : SerializationException()

/**
 * Exception thrown if the decoded checksum does not match the checksum computed over the body.
 */
class InvalidChecksumException(val expected: ULong, val actual: ULong) : SerializationException() {
    override val message: String = "Checksum expected $expected but got $actual"
}
