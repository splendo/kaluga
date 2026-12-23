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

package com.splendo.kaluga.bytes.strings

import com.splendo.kaluga.bytes.ByteOrder
import com.splendo.kaluga.bytes.copyIntoByteArray
import com.splendo.kaluga.bytes.decodeUShort
import com.splendo.kaluga.bytes.strings.Encoding.ASCII
import com.splendo.kaluga.bytes.strings.Encoding.ISO_8859_1
import com.splendo.kaluga.bytes.strings.Encoding.UTF_16
import com.splendo.kaluga.bytes.strings.Encoding.UTF_8
import com.splendo.kaluga.bytes.stuffing.ByteStuffingScheme
import com.splendo.kaluga.bytes.stuffing.DelimiterByteStuffingScheme
import com.splendo.kaluga.bytes.stuffing.NonDelimiterByteStuffingScheme

/**
 * Encodes a [String] into a [ByteArray] using the given [Encoding] and [ByteOrder].
 * @param string the [String] to encode.
 * @param byteOrder the [ByteOrder] to use.
 */
fun Encoding.encodeString(string: String, byteOrder: ByteOrder) = when (this) {
    UTF_8 -> string.toUTF8(byteOrder)
    UTF_16 -> string.toUTF16(byteOrder)
    ASCII -> string.toAscii(byteOrder)
    ISO_8859_1 -> string.toLatin1(byteOrder)
}

/**
 * Encodes a [String] using the given [Encoding] and [ByteOrder] and copies it into a [ByteArray] at a given offset.
 * @param string the [String] to encode.
 * @param array the [ByteArray] to copy the encoded data into.
 * @param offset the offset at which to copy the encoded data.
 * @param byteOrder the [ByteOrder]
 * @throws IllegalArgumentException if [array] is not  is not large enough to hold [Encoding.byteSize] bytes at the [offset].
 * @return the encoded [ByteArray].
 */
fun Encoding.copyEncodedStringIntoArray(string: String, array: ByteArray, offset: Int = 0, byteOrder: ByteOrder) = when (this) {
    UTF_8 -> string.copyUTF8IntoArray(array, offset, byteOrder)
    UTF_16 -> string.copyUTF16IntoArray(array, offset, byteOrder)
    ASCII -> string.copyAsciiIntoArray(array, offset, byteOrder)
    ISO_8859_1 -> string.copyLatin1IntoArray(array, offset, byteOrder)
}

/**
 * Returns the number of [Byte]s required to encode a [String] using the given [Encoding].
 * @param string the [String] to encode.
 * @return the number of [Byte]s required to encode the [String] using the given [Encoding].
 */
fun Encoding.byteSizeOf(string: String): Int = when (this) {
    UTF_8 -> string.utf8Size
    UTF_16 -> string.utf16Size
    ASCII -> string.asciiSize
    ISO_8859_1 -> string.latin1Size
}

/**
 * Settings to determine how a String should be encoded into a ByteArray.
 * @property endMarking The [EndMarking] to use for encoding when the string ends.
 * @property encoding The [Encoding] to use for encoding the string.
 */
data class StringEncodingSettings(val endMarking: EndMarking = LengthPrefix.ByteLength, val encoding: Encoding = UTF_8) {

    /**
     * Method used for marking the end of a String when encoding it to a [ByteArray]
     */
    sealed interface EndMarking

    /**
     * An [EndMarking] that ends the String with a single [terminator] byte. Implemented by [NullTerminated],
     * [Terminated] and [ByteStuffed], letting callers read the terminator uniformly.
     */
    sealed interface WithTerminal : EndMarking {
        val terminator: Byte

        /**
         * Whether decoding also accepts a value whose bytes end before its [terminator] does, taking the end of what
         * holds it as the end of the String. Encoding always writes the terminator, so this only tolerates a value
         * written elsewhere by a writer that bounds the String another way.
         */
        val optionalTerminator: Boolean get() = false
    }

    /**
     * An [EndMarking] where the length of the String is encoded as a prefix.
     */
    sealed class LengthPrefix : EndMarking {

        /**
         * The expected number of [Byte]s required to encode the length of the String.
         * @param size the size of the String
         * @return the number of [Byte]s required to encode the length of the String
         */
        abstract fun expectedByteSize(size: UInt): Int

        /**
         * Encodes the length of the String as a prefix.
         * @param size the size of the String
         * @param order the [ByteOrder] to use.
         * @return the [ByteArray] containing the encoded length
         */
        fun encodeSize(size: UInt, order: ByteOrder): ByteArray = copyEncodedSizeInto(ByteArray(expectedByteSize(size)), size, order, 0)

        /**
         * Encodes the length of the String as a prefix and copies it into a [ByteArray] at a given offset.
         * @param array the [ByteArray] to copy the encoded length into.
         * @param size the size of the String
         * @param order the [ByteOrder] to use.
         * @param offset the offset at which to copy the encoded length.
         * @return the [ByteArray] containing the encoded length
         */
        abstract fun copyEncodedSizeInto(array: ByteArray, size: UInt, order: ByteOrder, offset: Int): ByteArray

        /**
         * A [LengthPrefix] where the size is always encoded as a single [UByte]
         */
        data object ByteLength : LengthPrefix() {

            override fun expectedByteSize(size: UInt): Int = Byte.SIZE_BYTES

            override fun copyEncodedSizeInto(array: ByteArray, size: UInt, order: ByteOrder, offset: Int): ByteArray {
                require(size <= UByte.MAX_VALUE) { "Size $size is too large to encode as byte" }
                require(array.size >= offset + Byte.SIZE_BYTES) { "Cannot copy into ByteArray. Must be at least ${offset + Byte.SIZE_BYTES} long" }
                array[offset] = size.toUByte().toByte()
                return array
            }
        }

        /**
         * A [LengthPrefix] where the size is always encoded as an [UShort]
         */
        data object ShortLength : LengthPrefix() {
            override fun expectedByteSize(size: UInt): Int = UShort.SIZE_BYTES

            override fun copyEncodedSizeInto(array: ByteArray, size: UInt, order: ByteOrder, offset: Int): ByteArray {
                require(size <= UShort.MAX_VALUE) { "Size $size is too large to encode as short" }
                return size.toUShort().copyIntoByteArray(array, offset, order)
            }
        }

        /**
         * A [LengthPrefix] where the size is encoded as an [UByte] if it fits, or using a [sentinel] prefix followed by a [UShort] length
         * @property sentinel the sentinel to indicate length was encoded as a short
         */
        data class WithOverflow(val sentinel: Byte = 0xFF.toByte()) : LengthPrefix() {

            override fun expectedByteSize(size: UInt): Int = when {
                size <= UByte.MAX_VALUE.toUInt() -> Byte.SIZE_BYTES
                else -> Byte.SIZE_BYTES + UShort.SIZE_BYTES
            }

            override fun copyEncodedSizeInto(array: ByteArray, size: UInt, order: ByteOrder, offset: Int): ByteArray = when {
                size <= UByte.MAX_VALUE.toUInt() -> ByteLength.copyEncodedSizeInto(array, size, order, offset)

                else -> {
                    require(array.size >= offset + Byte.SIZE_BYTES + 1) { "Cannot copy into ByteArray. Must be at least ${offset + Byte.SIZE_BYTES + 1} long" }
                    when (order) {
                        ByteOrder.MOST_SIGNIFICANT_FIRST -> {
                            ShortLength.copyEncodedSizeInto(array, size, order, offset)
                            array[offset + 2] = sentinel
                        }

                        ByteOrder.LEAST_SIGNIFICANT_FIRST -> {
                            array[offset] = sentinel
                            ShortLength.copyEncodedSizeInto(array, size, order, offset + 1)
                        }
                    }
                    array
                }
            }
        }
    }

    /**
     * An [EndMarking] where the end is marked by a final empty character `\u0000`. If the string contains this character encoding will fail.
     */
    data class NullTerminated(override val optionalTerminator: Boolean = false) : WithTerminal {
        override val terminator: Byte = 0x00
    }

    /**
     * No [EndMarking] will be used, the entire array should be decoded
     */
    data object NoMarking : EndMarking

    /**
     * An [EndMarking] where the String is always encoded as a fixed length [length].
     * If the string is longer, its final characters will be dropped.
     * If it is smaller, it will be padded with null characters.
     */

    data class FixedLength(val length: Int) : EndMarking

    /**
     * An [EndMarking] where the end is marked by a single [terminator] byte, but the content is first byte-stuffed
     * with [scheme] so the terminator value never appears literally in the content and stays unambiguous. This is the
     * only end marking under which the string may itself contain the [terminator] value.
     *
     * Constructed as either [Delimited] (the scheme supplies the terminator) or [Explicit] (a terminator is given for a
     * scheme that has no canonical one).
     */
    sealed class ByteStuffed : WithTerminal {
        abstract val scheme: ByteStuffingScheme

        /** Terminated by the [scheme]'s own [DelimiterByteStuffingScheme.delimiter], so no terminator is (or can be) chosen. */
        data class Delimited(override val scheme: DelimiterByteStuffingScheme) : ByteStuffed() {
            override val terminator: Byte get() = scheme.delimiter
        }

        /** Terminated by an explicit [terminator] that the [scheme] must escape. */
        data class Explicit(override val scheme: NonDelimiterByteStuffingScheme, override val terminator: Byte) : ByteStuffed() {
            init {
                require(scheme.canTerminateWith(terminator)) { "A ByteStuffed end marking's scheme must escape its terminator byte and never emit it literally" }
            }
        }
    }

    /**
     * An [EndMarking] where the end is marked by a single [terminator] byte, matched at the byte level. Unlike
     * [NullTerminated] — which is `0x00` with UTF-16-aware handling — the encoded content must not contain the
     * [terminator] byte, and encoding fails if it does. Use [ByteStuffed] when the content may legitimately contain it.
     * @property terminator the byte marking the end of the string.
     */
    data class Terminated(override val terminator: Byte, override val optionalTerminator: Boolean = false) : WithTerminal
}

/**
 * Returns the number of [Byte]s required to encode a [String] using the given [StringEncodingSettings].
 * @param settings the [StringEncodingSettings] to apply to the encoding.
 * @return the number of [Byte]s required to encode the [String] using the given [StringEncodingSettings].
 */
fun String.byteArraySize(settings: StringEncodingSettings): Int {
    val stringSize = settings.encoding.byteSizeOf(this)
    return when (val endMarking = settings.endMarking) {
        is StringEncodingSettings.LengthPrefix -> {
            val lengthSize = endMarking.expectedByteSize((stringSize / settings.encoding.byteSize).toUInt())
            stringSize + lengthSize
        }

        is StringEncodingSettings.ByteStuffed -> endMarking.scheme.stuffedSize(settings.encoding.encodeString(this, ByteOrder.LEAST_SIGNIFICANT_FIRST)) + 1

        is StringEncodingSettings.WithTerminal -> stringSize + 1

        is StringEncodingSettings.NoMarking -> stringSize

        is StringEncodingSettings.FixedLength -> settings.encoding.byteSize * endMarking.length
    }
}

/**
 * Encodes a [String] to a [ByteArray] using the given [StringEncodingSettings] and [ByteOrder].
 * @param settings the [StringEncodingSettings] to apply to the encoding.
 * @param order the [ByteOrder] to use. When passing [ByteOrder.MOST_SIGNIFICANT_FIRST] the first character will be at the end of the array.
 * @throws IllegalArgumentException if the string cannot be terminated by a [StringEncodingSettings.WithTerminal] marking
 * (see [StringEncodingSettings.NullTerminated] and [StringEncodingSettings.Terminated]),
 * or if the length of the string cannot be encoded by [StringEncodingSettings.LengthPrefix]
 * @return The encoded [ByteArray]
 */
fun String.toByteArray(settings: StringEncodingSettings, order: ByteOrder): ByteArray = when (val endMarking = settings.endMarking) {
    is StringEncodingSettings.ByteStuffed -> {
        val stuffed = stuffedContent(settings.encoding, endMarking)
        stuffed.copyTerminatedInto(ByteArray(stuffed.size + 1), endMarking.terminator, 0, order)
    }

    else -> copyIntoArray(ByteArray(byteArraySize(settings)), settings, order = order)
}

/**
 * Encodes a [String] using the given [StringEncodingSettings] and [ByteOrder] and copies it into a [ByteArray]
 * @param array the [ByteArray] to copy the encoded data into.
 * @param offset the offset at which to copy the encoded data.
 * @param order the [ByteOrder] to use. When passing [ByteOrder.MOST_SIGNIFICANT_FIRST] the first character will be at the end of the array.
 * @throws IllegalArgumentException if the string cannot be terminated by a [StringEncodingSettings.WithTerminal] marking
 * (see [StringEncodingSettings.NullTerminated] and [StringEncodingSettings.Terminated]),
 * or if the length of the string cannot be encoded by [StringEncodingSettings.LengthPrefix]
 * @return The encoded [ByteArray]
 */
fun String.copyIntoArray(array: ByteArray, settings: StringEncodingSettings, offset: Int = 0, order: ByteOrder): ByteArray {
    fun requireRoom(totalSize: Int) = require(array.size >= offset + totalSize) { "Cannot copy into ByteArray. Must be at least ${offset + totalSize} long" }
    return when (val endMarking = settings.endMarking) {
        is StringEncodingSettings.LengthPrefix -> {
            val stringSize = settings.encoding.byteSizeOf(this)
            val size = (stringSize / settings.encoding.byteSize).toUInt()
            requireRoom(stringSize + endMarking.expectedByteSize(size))
            when (order) {
                ByteOrder.MOST_SIGNIFICANT_FIRST -> {
                    settings.encoding.copyEncodedStringIntoArray(this, array, offset, order)
                    endMarking.copyEncodedSizeInto(array, size, order, offset + stringSize)
                }

                ByteOrder.LEAST_SIGNIFICANT_FIRST -> {
                    endMarking.copyEncodedSizeInto(array, size, order, offset)
                    settings.encoding.copyEncodedStringIntoArray(this, array, offset + endMarking.expectedByteSize(size), order)
                }
            }
        }

        is StringEncodingSettings.ByteStuffed -> {
            val stuffed = stuffedContent(settings.encoding, endMarking)
            requireRoom(stuffed.size + 1)
            stuffed.copyTerminatedInto(array, endMarking.terminator, offset, order)
        }

        is StringEncodingSettings.WithTerminal -> {
            val stringSize = settings.encoding.byteSizeOf(this)
            requireRoom(stringSize + 1)
            if (endMarking is StringEncodingSettings.NullTerminated) {
                // The decoder reads a UTF-16 code unit low byte first and takes a 0x00 in that position as the
                // terminator, so any character with a 0x00 low byte would end the string early.
                val isNullByte: (Char) -> Boolean = if (settings.encoding == UTF_16) {
                    { it.code and 0xFF == 0 }
                } else {
                    { it == '\u0000' }
                }
                require(none(isNullByte)) {
                    "Null terminated string cannot contain a null character or, in UTF-16, a character with a 0x00 low byte; use a ByteStuffed end marking"
                }
            }
            val contentOffset = when (order) {
                ByteOrder.MOST_SIGNIFICANT_FIRST -> offset + 1
                ByteOrder.LEAST_SIGNIFICANT_FIRST -> offset
            }
            settings.encoding.copyEncodedStringIntoArray(this, array, contentOffset, order)
            if (endMarking is StringEncodingSettings.Terminated) {
                for (index in contentOffset until contentOffset + stringSize) {
                    require(array[index] != endMarking.terminator) {
                        "A string terminated by a byte cannot encode to bytes containing that terminator; use a ByteStuffed end marking"
                    }
                }
            }
            val terminatorOffset = when (order) {
                ByteOrder.MOST_SIGNIFICANT_FIRST -> offset
                ByteOrder.LEAST_SIGNIFICANT_FIRST -> offset + stringSize
            }
            array[terminatorOffset] = endMarking.terminator
            array
        }

        is StringEncodingSettings.NoMarking -> {
            requireRoom(settings.encoding.byteSizeOf(this))
            settings.encoding.copyEncodedStringIntoArray(this, array, offset, order)
        }

        is StringEncodingSettings.FixedLength -> {
            val totalSize = settings.encoding.byteSize * endMarking.length
            val stringSize = settings.encoding.byteSizeOf(this)
            requireRoom(totalSize)
            // FixedLength is a fixed BYTE length (totalSize). If the encoding of this string exceeds it,
            // drop whole trailing characters until the encoding fits within totalSize bytes. For fixed-width
            // encodings this equals take(length); for variable-width UTF-8 it may drop more characters (and,
            // when a multibyte character straddles the boundary, leave the buffer null-padded) so the result
            // never overflows the buffer.
            val fitted = if (stringSize <= totalSize) {
                this
            } else {
                var truncated = take(endMarking.length)
                while (truncated.isNotEmpty() && settings.encoding.byteSizeOf(truncated) > totalSize) {
                    truncated = truncated.dropLast(1)
                }
                truncated
            }
            val fittedSize = settings.encoding.byteSizeOf(fitted)
            when (order) {
                ByteOrder.MOST_SIGNIFICANT_FIRST -> settings.encoding.copyEncodedStringIntoArray(fitted, array, offset + (totalSize - fittedSize), order)
                ByteOrder.LEAST_SIGNIFICANT_FIRST -> settings.encoding.copyEncodedStringIntoArray(fitted, array, offset, order)
            }
            array
        }
    }
}

private fun String.stuffedContent(encoding: Encoding, endMarking: StringEncodingSettings.ByteStuffed): ByteArray =
    endMarking.scheme.stuff(encoding.encodeString(this, ByteOrder.LEAST_SIGNIFICANT_FIRST))

// Stuffing is directional, so the stuffed bytes are produced least significant first and mirrored as a whole for
// MOST_SIGNIFICANT_FIRST, the way the array decoder reads them back.
private fun ByteArray.copyTerminatedInto(array: ByteArray, terminator: Byte, offset: Int, order: ByteOrder): ByteArray {
    when (order) {
        ByteOrder.MOST_SIGNIFICANT_FIRST -> {
            array[offset] = terminator
            for (index in indices) array[offset + size - index] = this[index]
        }

        ByteOrder.LEAST_SIGNIFICANT_FIRST -> {
            copyInto(array, offset)
            array[offset + size] = terminator
        }
    }
    return array
}

/**
 * Returns the number of [Byte]s required to encode a [String] using UTF-8.
 */
val String.utf8Size: Int get() = utf8Size(false)

/**
 * Returns the number of [Byte]s required to encode a [String] using UTF-8.
 * @param throwOnMalformed if true, throws a [KalugaCharacterCodingException] if the string contains malformed UTF-8.
 * @throws [KalugaCharacterCodingException] if the string contains malformed UTF-8
 * @return the number of [Byte]s required to encode the [String] using UTF-8.
 */
fun String.utf8Size(throwOnMalformed: Boolean): Int {
    var size = 0
    utf8Encoding(
        throwOnMalformed = throwOnMalformed,
        onSingleByte = { size++ },
        onDoubleByte = { size += 2 },
        onTripleByte = { size += 3 },
        onSurrogate = { size += 4 },
        onMalformedSurrogate = { size += 3 },
    )
    return size
}

/**
 * Encodes a [String] to a [ByteArray] using UTF-8.
 * @param byteOrder the [ByteOrder] to use.
 * @param throwOnMalformed if true, throws a [KalugaCharacterCodingException] if the string contains malformed UTF-8.
 * @throws [KalugaCharacterCodingException] if the string contains malformed UTF-8
 * @return The encoded [ByteArray]
 */
fun String.toUTF8(byteOrder: ByteOrder, throwOnMalformed: Boolean = false): ByteArray =
    copyUTF8IntoArray(ByteArray(utf8Size), byteOrder = byteOrder, throwOnMalformed = throwOnMalformed)

/**
 * Encodes a [String] using UTF-8 and copies it into a [ByteArray] at a given offset.
 * @param array the [ByteArray] to copy the encoded data into.
 * @param offset the offset at which to copy the encoded data.
 * @param byteOrder the [ByteOrder] to use.
 * @param throwOnMalformed if true, throws a [KalugaCharacterCodingException] if the string contains malformed UTF-8.
 * @throws [KalugaCharacterCodingException] if the string contains malformed UTF-8
 * @return The encoded [ByteArray]
 */
fun String.copyUTF8IntoArray(array: ByteArray, offset: Int = 0, byteOrder: ByteOrder, throwOnMalformed: Boolean = false): ByteArray {
    var pos = 0
    val writeByte: (Byte) -> Unit = when (byteOrder) {
        ByteOrder.MOST_SIGNIFICANT_FIRST -> {
            val size = utf8Size(throwOnMalformed)
            require(array.size >= offset + size) { "Cannot copy into ByteArray. Must be at least ${offset + size} long" }
            val function = { byte: Byte ->
                val index = offset + size - pos++ - 1
                array[index] = byte
            }
            function
        }

        ByteOrder.LEAST_SIGNIFICANT_FIRST -> {
            { byte: Byte ->
                val index = offset + pos++
                require(array.size > index) { "Cannot copy into ByteArray. Must be at least ${ offset + utf8Size(throwOnMalformed) } long" }
                array[index] = byte
            }
        }
    }
    utf8Encoding(
        throwOnMalformed,
        onSingleByte = { code ->
            writeByte(code.toByte())
        },
        onDoubleByte = { code ->
            writeByte(((code shr 6) or 0xC0).toByte())
            writeByte(((code and 0x3F) or 0x80).toByte())
        },
        onTripleByte = { code ->
            writeByte((0xE0 or (code shr 12)).toByte())
            writeByte((0x80 or ((code shr 6) and 0x3F)).toByte())
            writeByte((0x80 or (code and 0x3F)).toByte())
        },
        onSurrogate = { codePoint ->
            writeByte(((codePoint shr 18) or 0xF0).toByte())
            writeByte((((codePoint shr 12) and 0x3F) or 0x80).toByte())
            writeByte((((codePoint shr 6) and 0x3F) or 0x80).toByte())
            writeByte(((codePoint and 0x3F) or 0x80).toByte())
        },
        onMalformedSurrogate = {
            writeByte(REPLACEMENT_BYTE_SEQUENCE[0])
            writeByte(REPLACEMENT_BYTE_SEQUENCE[1])
            writeByte(REPLACEMENT_BYTE_SEQUENCE[2])
        },
    )
    return array
}

internal val REPLACEMENT_BYTE_SEQUENCE: ByteArray = byteArrayOf(0xEF.toByte(), 0xBF.toByte(), 0xBD.toByte())

/**
 * Decodes a single UTF-8 code point from an [Iterator] of [Byte] into [result], advancing the iterator past all the
 * bytes of the sequence. The lead byte's high bits determine the sequence length (1/2/3/4 bytes) and the
 * continuation bytes are pulled from the iterator. A code point outside the Basic Multilingual Plane is
 * appended as a surrogate pair.
 */
private fun Iterator<Byte>.decodeUTF8CodePoint(result: StringBuilder) {
    val lead = next().toInt() and 0xFF
    val codePoint = when {
        lead < 0x80 -> lead
        lead < 0xE0 -> (lead and 0x1F) shl 6 or continuationByte()
        lead < 0xF0 -> (lead and 0x0F) shl 12 or (continuationByte() shl 6) or continuationByte()
        else -> (lead and 0x07) shl 18 or (continuationByte() shl 12) or (continuationByte() shl 6) or continuationByte()
    }
    if (codePoint > 0xFFFF) {
        val offset = codePoint - 0x10000
        result.append(((offset shr 10) + 0xD800).toChar()).append(((offset and 0x3FF) + 0xDC00).toChar())
    } else {
        result.append(codePoint.toChar())
    }
}

private fun Iterator<Byte>.continuationByte(): Int {
    require(hasNext()) { "Truncated UTF-8 sequence: missing continuation byte" }
    return next().toInt() and 0x3F
}

/**
 * Returns the number of [Byte]s required to encode a [String] using UTF-16.
 */
val String.utf16Size: Int get() = length * 2

/**
 * Encodes a [String] to a [ByteArray] using UTF-16.
 * @param byteOrder the [ByteOrder] to use.
 * @return The encoded [ByteArray]
 */
fun String.toUTF16(byteOrder: ByteOrder): ByteArray = copyUTF16IntoArray(ByteArray(utf16Size), byteOrder = byteOrder)

/**
 * Encodes a [String] using UTF-16 and copies it into a [ByteArray] at a given offset.
 * @param array the [ByteArray] to copy the encoded data into.
 * @param offset the offset at which to copy the encoded data.
 * @param byteOrder the [ByteOrder] to use.
 * @return The encoded [ByteArray]
 */
fun String.copyUTF16IntoArray(array: ByteArray, offset: Int = 0, byteOrder: ByteOrder): ByteArray {
    val byteLength = utf16Size
    require(array.size >= offset + byteLength) { "Cannot copy into ByteArray. Must be at least ${offset + byteLength} long" }

    forEachIndexed { index, character ->
        val utf16Char = character.toUTF16(byteOrder)
        when (byteOrder) {
            ByteOrder.MOST_SIGNIFICANT_FIRST -> {
                array[offset + byteLength - index * 2 - 1] = utf16Char[1]
                array[offset + byteLength - index * 2 - 2] = utf16Char[0]
            }

            ByteOrder.LEAST_SIGNIFICANT_FIRST -> {
                array[offset + index * 2] = utf16Char[0]
                array[offset + index * 2 + 1] = utf16Char[1]
            }
        }
    }
    return array
}

/**
 * Returns the number of [Byte]s required to encode a [String] using ASCII.
 */
val String.asciiSize: Int get() = length

/**
 * Encodes a [String] to a [ByteArray] using ASCII.
 * @param byteOrder the [ByteOrder] to use.
 * @throws [IllegalArgumentException] if the string contains a non-ASCII character. Use [String.toAsciiOrNull] to get a non-throwing variant
 * @return The encoded [ByteArray]
 */
fun String.toAscii(byteOrder: ByteOrder): ByteArray = copyAsciiIntoArray(ByteArray(asciiSize), byteOrder = byteOrder)

fun String.copyAsciiIntoArray(array: ByteArray, offset: Int = 0, byteOrder: ByteOrder): ByteArray = copySingleByteIntoArray(array, offset, byteOrder, Char::toAscii)

private inline fun String.copySingleByteIntoArray(array: ByteArray, offset: Int, byteOrder: ByteOrder, encode: (Char) -> Byte): ByteArray {
    require(array.size >= offset + length) { "Cannot copy into ByteArray. Must be at least ${offset + length} long" }
    forEachIndexed { index, character ->
        val index = when (byteOrder) {
            ByteOrder.MOST_SIGNIFICANT_FIRST -> length - index - 1
            ByteOrder.LEAST_SIGNIFICANT_FIRST -> index
        }

        array[offset + index] = encode(character)
    }
    return array
}

/**
 * Encodes a [String] to a [ByteArray] using ASCII or `null` if the string contains a non-ASCII character.
 * @param byteOrder the [ByteOrder] to use.
 * @return the [ByteArray] representing the [String] in ASCII if it can be represented in ASCII, `null` otherwise.
 */
fun String.toAsciiOrNull(byteOrder: ByteOrder): ByteArray? = try {
    toAscii(byteOrder)
} catch (_: IllegalArgumentException) {
    null
}

/**
 * Returns the number of [Byte]s required to encode a [String] using ISO/IEC 8859-1 (Latin-1).
 */
val String.latin1Size: Int get() = length

/**
 * Encodes a [String] to a [ByteArray] using ISO/IEC 8859-1 (Latin-1).
 * @param byteOrder the [ByteOrder] to use.
 * @throws [IllegalArgumentException] if the string contains a character above `U+00FF`. Use [String.toLatin1OrNull] to get a non-throwing variant
 * @return The encoded [ByteArray]
 */
fun String.toLatin1(byteOrder: ByteOrder): ByteArray = copyLatin1IntoArray(ByteArray(latin1Size), byteOrder = byteOrder)

/**
 * Encodes a [String] using ISO/IEC 8859-1 (Latin-1) and copies it into a [ByteArray] at a given offset.
 * @param array the [ByteArray] to copy the encoded data into.
 * @param offset the offset at which to copy the encoded data.
 * @param byteOrder the [ByteOrder] to use.
 * @throws [IllegalArgumentException] if the string contains a character above `U+00FF`, or if [array] is not large enough to hold [latin1Size] bytes at the [offset].
 * @return The encoded [ByteArray]
 */
fun String.copyLatin1IntoArray(array: ByteArray, offset: Int = 0, byteOrder: ByteOrder): ByteArray = copySingleByteIntoArray(array, offset, byteOrder, Char::toLatin1)

/**
 * Encodes a [String] to a [ByteArray] using ISO/IEC 8859-1 (Latin-1) or `null` if the string contains a character above `U+00FF`.
 * @param byteOrder the [ByteOrder] to use.
 * @return the [ByteArray] representing the [String] in Latin-1 if it can be represented in Latin-1, `null` otherwise.
 */
fun String.toLatin1OrNull(byteOrder: ByteOrder): ByteArray? = if (all { it.code <= 0xFF }) toLatin1(byteOrder) else null

/**
 * Decodes a [ByteArray] ordered Least Significant first into a String using [StringEncodingSettings]
 * @param settings the [StringEncodingSettings] to be used for decoding the String
 * @param order the [ByteOrder] the string was encoded in.
 * @return the decoded String
 */
fun ByteArray.decodeString(settings: StringEncodingSettings, order: ByteOrder): String {
    val (startingIndex, change) = when (order) {
        ByteOrder.MOST_SIGNIFICANT_FIRST -> size - 1 to -1
        ByteOrder.LEAST_SIGNIFICANT_FIRST -> 0 to 1
    }
    var index = startingIndex
    val next = {
        getOrNull(index).also {
            index += change
        }
    }
    return generateSequence(next, { next() }).decodeString(settings)
}

/**
 * Decodes a Sequence of Byte ordered Least Significant first into a String using [StringEncodingSettings]
 * @throws [IllegalArgumentException] if the sequence terminates before allowed by [settings]
 * @param settings the [StringEncodingSettings] to be used for decoding the String
 * @return the decoded String
 */
fun Sequence<Byte>.decodeString(settings: StringEncodingSettings): String {
    val stringBytes = when (val endMarking = settings.endMarking) {
        is StringEncodingSettings.LengthPrefix -> {
            val length = when (endMarking) {
                is StringEncodingSettings.LengthPrefix.ShortLength -> {
                    val encodedShort = take(2).toList().toByteArray()
                    require(encodedShort.size == 2) { "Did not include a Short as length" }
                    encodedShort.decodeUShort(0, ByteOrder.LEAST_SIGNIFICANT_FIRST).toInt()
                }

                is StringEncodingSettings.LengthPrefix.WithOverflow -> {
                    val first = first()
                    if (first == endMarking.sentinel) {
                        val encodedShort = take(2).toList().toByteArray()
                        require(encodedShort.size == 2) { "Did not include a Short as length" }
                        encodedShort.decodeUShort(0, ByteOrder.LEAST_SIGNIFICANT_FIRST).toInt()
                    } else {
                        // A one-byte length is unsigned: 128..255 must not read back as a negative Byte.
                        first.toUByte().toInt()
                    }
                }

                else -> first().toUByte().toInt()
            } * settings.encoding.byteSize
            val stringBytes = take(length).toList()
            require(stringBytes.size == length) { "String size ${stringBytes.size} does not match encoded size $length" }
            stringBytes
        }

        is StringEncodingSettings.FixedLength -> {
            val length = settings.encoding.byteSize * endMarking.length
            val stringBytes = take(length).toList()
            require(stringBytes.size == length) { "String size ${stringBytes.size} does not match fixed size $length" }
            stringBytes
        }

        // Un-stuff on the fly: the terminator value is escaped in the content, so the only unescaped occurrence is
        // the real terminator. (This also avoids the UTF-16 odd-index exception the plain path needs.)
        is StringEncodingSettings.ByteStuffed.Delimited -> endMarking.scheme.unstuff(iterator()).toList()

        is StringEncodingSettings.ByteStuffed.Explicit -> endMarking.scheme.unstuff(iterator()) { it == endMarking.terminator }.toList()

        // A UTF-16 code unit arrives low byte first, so a 0x00 at an odd index is a high byte, not the terminator; the
        // encoder rejects characters whose low byte is 0x00 for the same reason.
        is StringEncodingSettings.WithTerminal -> {
            val allowUtf16NullByte = endMarking is StringEncodingSettings.NullTerminated && settings.encoding == UTF_16
            var hasFoundTerminator = false
            val stringBytes = withIndex().takeWhile { (index, byte) ->
                val isCharacterByte = (allowUtf16NullByte && index % 2 != 0) || byte != endMarking.terminator
                hasFoundTerminator = !isCharacterByte
                isCharacterByte
            }.map { (_, byte) -> byte }.toList()
            require(hasFoundTerminator || endMarking.optionalTerminator) { "Does not end with the terminator byte" }
            stringBytes
        }

        is StringEncodingSettings.NoMarking -> {
            toList()
        }
    }
    return stringBytes.iterator().decodeCharacters(settings.encoding, settings.endMarking is StringEncodingSettings.FixedLength)
}

/**
 * Decodes the characters [encoding] encodes in `[from, to)` of this array, as [decodeString] decodes the characters
 * of a string once it has found where they are: without its length prefix or terminator.
 * @param trimTrailingNulls whether to drop the `0x00` characters padding a fixed length string.
 * @throws NoSuchElementException when the last character is cut off.
 * @throws IllegalArgumentException when a UTF-8 sequence is cut off.
 */
fun ByteArray.decodeCharacters(from: Int, to: Int, encoding: Encoding, trimTrailingNulls: Boolean = false): String {
    require(from in 0..to && to <= size) { "Range [$from, $to) is not within an array of $size bytes" }
    val array = this
    return object : Iterator<Byte> {
        var index = from
        override fun hasNext(): Boolean = index < to
        override fun next(): Byte = if (index < to) array[index++] else throw NoSuchElementException("No byte at $index")
    }.decodeCharacters(encoding, trimTrailingNulls)
}

private fun Iterator<Byte>.decodeCharacters(encoding: Encoding, trimTrailingNulls: Boolean): String {
    val result = StringBuilder()
    while (hasNext()) {
        when (encoding) {
            UTF_8 -> decodeUTF8CodePoint(result)

            UTF_16 -> {
                val low = next().toInt() and 0xFF
                val high = next().toInt() and 0xFF
                result.append(Char(low or (high shl Byte.SIZE_BITS)))
            }

            ASCII -> result.append(next().decodeAsciiChar())

            ISO_8859_1 -> result.append(next().decodeLatin1Char())
        }
    }
    if (trimTrailingNulls) {
        var length = result.length
        while (length > 0 && result[length - 1] == 0x00.toChar()) length--
        result.setLength(length)
    }
    return result.toString()
}

/**
 * Exception thrown when a character cannot be encoded into UTF-8
 */
class KalugaCharacterCodingException(override val message: String?) : Exception()

private inline fun String.utf8Encoding(
    throwOnMalformed: Boolean,
    onSingleByte: (Int) -> Unit,
    onDoubleByte: (Int) -> Unit,
    onTripleByte: (Int) -> Unit,
    onSurrogate: (Int) -> Unit,
    onMalformedSurrogate: () -> Unit,
) {
    var charIndex = 0
    while (charIndex < length) {
        val code = this[charIndex++].code
        when {
            code < 0x80 -> onSingleByte(code)

            code < 0x800 -> onDoubleByte(code)

            code in 0xD800..<0xE000 -> { // Surrogate char value
                val codePoint = codePointFromSurrogate(this, code, charIndex, length, throwOnMalformed)
                if (codePoint <= 0) {
                    onMalformedSurrogate()
                } else {
                    onSurrogate(codePoint)
                    charIndex++
                }
            }

            else -> onTripleByte(code)
        }
    }
}

private fun codePointFromSurrogate(string: String, high: Int, index: Int, endIndex: Int, throwOnMalformed: Boolean): Int {
    if (high !in 0xD800..0xDBFF || index >= endIndex) {
        return malformed(0, index, throwOnMalformed)
    }
    val low = string[index].code
    if (low !in 0xDC00..0xDFFF) {
        return malformed(0, index, throwOnMalformed)
    }
    return 0x10000 + ((high and 0x3FF) shl 10) or (low and 0x3FF)
}

private fun malformed(size: Int, index: Int, throwOnMalformed: Boolean): Int {
    if (throwOnMalformed) throw KalugaCharacterCodingException("Malformed sequence starting at ${index - 1}")
    return -size
}
