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
import com.splendo.kaluga.bytes.stuffing.ByteStuffingScheme
import com.splendo.kaluga.bytes.toByteArray
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith

class StringExtensionTests {

    companion object {
        const val SHORT_STRING = "This is a short string"
        const val LONG_STRING = "Lorem ipsum dolor sit amet, consectetuer adipiscing elit. " +
            "Aenean commodo ligula eget dolor. " +
            "Aenean massa. Cum sociis natoque penatibus et magnis dis parturient montes, nascetur ridiculus mus. " +
            "Donec quam felis, ultricies nec, pellentesque eu, pretium quis, sem. " +
            "Nulla consequat massa quis enim. Donec pede justo, fringilla vel, aliquet nec, vulputate eget, arcu. " +
            "In enim justo, rhoncus ut, imperdiet a, venenatis vitae, justo. " +
            "Nullam dictum felis eu pede mollis pretium. Integer tincidunt. " +
            "Cras dapibu"
    }

    @Test
    fun encodeShortStringWithPrefix() {
        assertContentEquals(
            SHORT_STRING.toUTF8(ByteOrder.MOST_SIGNIFICANT_FIRST),
            SHORT_STRING.encodeToByteArray().reversedArray(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ByteLength, Encoding.UTF_8),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(SHORT_STRING.length.toByte()) + SHORT_STRING.map { it.code.toByte() }.toByteArray(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ByteLength, Encoding.UTF_8),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            SHORT_STRING.encodeToByteArray().reversedArray() + SHORT_STRING.length.toByte(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ByteLength, Encoding.UTF_16),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(SHORT_STRING.length.toByte()) + SHORT_STRING.fold(byteArrayOf()) { acc, char -> acc + char.toUTF16(ByteOrder.LEAST_SIGNIFICANT_FIRST) },
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ByteLength, Encoding.UTF_16),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            SHORT_STRING.fold(byteArrayOf()) { acc, char -> char.toUTF16(ByteOrder.MOST_SIGNIFICANT_FIRST) + acc } + SHORT_STRING.length.toByte(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ByteLength, Encoding.ASCII),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(SHORT_STRING.length.toByte()) + SHORT_STRING.map { it.toAscii() }.toByteArray(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ByteLength, Encoding.ASCII),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            SHORT_STRING.reversed().map { it.toAscii() }.toByteArray() + SHORT_STRING.length.toByte(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ShortLength, Encoding.UTF_8),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.length.toUShort().toByteArray(ByteOrder.LEAST_SIGNIFICANT_FIRST) + SHORT_STRING.encodeToByteArray(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ShortLength, Encoding.UTF_8),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            SHORT_STRING.encodeToByteArray().reversedArray() + SHORT_STRING.length.toUShort().toByteArray(ByteOrder.MOST_SIGNIFICANT_FIRST),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ShortLength, Encoding.UTF_16),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.length.toUShort().toByteArray(ByteOrder.LEAST_SIGNIFICANT_FIRST) +
                SHORT_STRING.fold(byteArrayOf()) { acc, char -> acc + char.toUTF16(ByteOrder.LEAST_SIGNIFICANT_FIRST) },
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ShortLength, Encoding.UTF_16),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            SHORT_STRING.fold(byteArrayOf()) { acc, char -> char.toUTF16(ByteOrder.MOST_SIGNIFICANT_FIRST) + acc } +
                SHORT_STRING.length.toUShort().toByteArray(ByteOrder.MOST_SIGNIFICANT_FIRST),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ShortLength, Encoding.ASCII),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.length.toUShort().toByteArray(ByteOrder.LEAST_SIGNIFICANT_FIRST) + SHORT_STRING.map { it.toAscii() }.toByteArray(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ShortLength, Encoding.ASCII),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            SHORT_STRING.reversed().map { it.toAscii() }.toByteArray() + SHORT_STRING.length.toUShort().toByteArray(ByteOrder.MOST_SIGNIFICANT_FIRST),
        )

        assertFails {
            val settings = StringEncodingSettings(StringEncodingSettings.LengthPrefix.ByteLength, Encoding.UTF_8)
            val encoded = SHORT_STRING.toByteArray(settings, ByteOrder.LEAST_SIGNIFICANT_FIRST).dropLast(5).toByteArray()
            encoded.decodeString(settings, ByteOrder.LEAST_SIGNIFICANT_FIRST)
        }
    }

    @Test
    fun encodeLongStringWithPrefix() {
        LONG_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ShortLength, Encoding.UTF_8),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            LONG_STRING.length.toUShort().toByteArray(ByteOrder.LEAST_SIGNIFICANT_FIRST) + LONG_STRING.encodeToByteArray(),
        )

        LONG_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ShortLength, Encoding.UTF_8),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            LONG_STRING.encodeToByteArray().reversedArray() + LONG_STRING.length.toUShort().toByteArray(ByteOrder.MOST_SIGNIFICANT_FIRST),
        )

        LONG_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ShortLength, Encoding.UTF_16),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            LONG_STRING.length.toUShort().toByteArray(ByteOrder.LEAST_SIGNIFICANT_FIRST) +
                LONG_STRING.fold(byteArrayOf()) { acc, char -> acc + char.toUTF16(ByteOrder.LEAST_SIGNIFICANT_FIRST) },
        )

        LONG_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ShortLength, Encoding.UTF_16),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            LONG_STRING.fold(byteArrayOf()) { acc, char -> char.toUTF16(ByteOrder.MOST_SIGNIFICANT_FIRST) + acc } +
                LONG_STRING.length.toUShort().toByteArray(ByteOrder.MOST_SIGNIFICANT_FIRST),
        )

        LONG_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ShortLength, Encoding.ASCII),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            LONG_STRING.length.toUShort().toByteArray(ByteOrder.LEAST_SIGNIFICANT_FIRST) + LONG_STRING.map { it.toAscii() }.toByteArray(),
        )

        LONG_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ShortLength, Encoding.ASCII),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            LONG_STRING.reversed().map { it.toAscii() }.toByteArray() + LONG_STRING.length.toUShort().toByteArray(ByteOrder.MOST_SIGNIFICANT_FIRST),
        )

        assertFails { LONG_STRING.toByteArray(StringEncodingSettings(StringEncodingSettings.LengthPrefix.ByteLength, Encoding.UTF_8), ByteOrder.LEAST_SIGNIFICANT_FIRST) }

        LONG_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.WithOverflow(), Encoding.UTF_8),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(0xFF.toByte()) + LONG_STRING.length.toUShort().toByteArray(ByteOrder.LEAST_SIGNIFICANT_FIRST) + LONG_STRING.encodeToByteArray(),
        )

        LONG_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.WithOverflow(), Encoding.UTF_8),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            LONG_STRING.encodeToByteArray().reversedArray() + LONG_STRING.length.toUShort().toByteArray(ByteOrder.MOST_SIGNIFICANT_FIRST) + 0xFF.toByte(),
        )

        LONG_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.WithOverflow(), Encoding.UTF_16),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(0xFF.toByte()) + LONG_STRING.length.toUShort().toByteArray(ByteOrder.LEAST_SIGNIFICANT_FIRST) +
                LONG_STRING.fold(byteArrayOf()) { acc, char -> acc + char.toUTF16(ByteOrder.LEAST_SIGNIFICANT_FIRST) },
        )

        LONG_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.WithOverflow(), Encoding.UTF_16),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            LONG_STRING.fold(byteArrayOf()) { acc, char -> char.toUTF16(ByteOrder.MOST_SIGNIFICANT_FIRST) + acc } +
                LONG_STRING.length.toUShort().toByteArray(ByteOrder.MOST_SIGNIFICANT_FIRST) +
                0xFF.toByte(),
        )

        LONG_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.WithOverflow(), Encoding.ASCII),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(0xFF.toByte()) + LONG_STRING.length.toUShort().toByteArray(ByteOrder.LEAST_SIGNIFICANT_FIRST) + LONG_STRING.map { it.toAscii() }.toByteArray(),
        )

        LONG_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.WithOverflow(), Encoding.ASCII),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            LONG_STRING.reversed().map { it.toAscii() }.toByteArray() + LONG_STRING.length.toUShort().toByteArray(ByteOrder.MOST_SIGNIFICANT_FIRST) + 0xFF.toByte(),
        )
    }

    @Test
    fun encodeFixedLength() {
        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.FixedLength(100), Encoding.UTF_8),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.encodeToByteArray() + ByteArray(100 - SHORT_STRING.length),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.FixedLength(100), Encoding.UTF_8),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            ByteArray(100 - SHORT_STRING.length) + SHORT_STRING.encodeToByteArray().reversedArray(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.FixedLength(10), Encoding.UTF_8),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.take(10).encodeToByteArray(),
            SHORT_STRING.take(10),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.FixedLength(10), Encoding.UTF_8),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            SHORT_STRING.take(10).encodeToByteArray().reversedArray(),
            SHORT_STRING.take(10),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.FixedLength(100), Encoding.UTF_16),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.fold(byteArrayOf()) { acc, char -> acc + char.toUTF16(ByteOrder.LEAST_SIGNIFICANT_FIRST) } + ByteArray(2 * (100 - SHORT_STRING.length)),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.FixedLength(100), Encoding.UTF_16),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            ByteArray(2 * (100 - SHORT_STRING.length)) + SHORT_STRING.fold(byteArrayOf()) { acc, char -> char.toUTF16(ByteOrder.MOST_SIGNIFICANT_FIRST) + acc },
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.FixedLength(10), Encoding.UTF_16),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.take(10).fold(byteArrayOf()) { acc, char -> acc + char.toUTF16(ByteOrder.LEAST_SIGNIFICANT_FIRST) },
            SHORT_STRING.take(10),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.FixedLength(10), Encoding.UTF_16),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            SHORT_STRING.take(10).fold(byteArrayOf()) { acc, char -> char.toUTF16(ByteOrder.MOST_SIGNIFICANT_FIRST) + acc },
            SHORT_STRING.take(10),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.FixedLength(100), Encoding.ASCII),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.map { it.toAscii() }.toByteArray() + ByteArray(100 - SHORT_STRING.length),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.FixedLength(100), Encoding.ASCII),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            ByteArray(100 - SHORT_STRING.length) + SHORT_STRING.reversed().map { it.toAscii() }.toByteArray(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.FixedLength(10), Encoding.ASCII),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.take(10).map { it.toAscii() }.toByteArray(),
            SHORT_STRING.take(10),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.FixedLength(10), Encoding.ASCII),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            SHORT_STRING.take(10).reversed().map { it.toAscii() }.toByteArray(),
            SHORT_STRING.take(10),
        )
    }

    @Test
    fun encodeNullTerminated() {
        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.NullTerminated(), Encoding.UTF_8),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.encodeToByteArray() + 0x00.toByte(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.NullTerminated(), Encoding.UTF_8),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            byteArrayOf(0x00.toByte()) + SHORT_STRING.encodeToByteArray().reversedArray(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.NullTerminated(), Encoding.UTF_16),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.fold(byteArrayOf()) { acc, character -> acc + character.toUTF16(ByteOrder.LEAST_SIGNIFICANT_FIRST) } + 0x00.toByte(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.NullTerminated(), Encoding.UTF_16),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            byteArrayOf(0x00.toByte()) + SHORT_STRING.fold(byteArrayOf()) { acc, character -> character.toUTF16(ByteOrder.MOST_SIGNIFICANT_FIRST) + acc },
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.NullTerminated(), Encoding.ASCII),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.map { it.toAscii() }.toByteArray() + 0x00.toByte(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.NullTerminated(), Encoding.ASCII),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            byteArrayOf(0x00.toByte()) + SHORT_STRING.reversed().map { it.toAscii() }.toByteArray(),
        )

        assertFails {
            "Empty\u0000Test".toByteArray(StringEncodingSettings(StringEncodingSettings.NullTerminated(), Encoding.UTF_8), ByteOrder.LEAST_SIGNIFICANT_FIRST)
        }
        assertFails {
            "Empty\u0000Test".toByteArray(StringEncodingSettings(StringEncodingSettings.NullTerminated(), Encoding.UTF_16), ByteOrder.LEAST_SIGNIFICANT_FIRST)
        }
        assertFails {
            "Empty\u0000Test".toByteArray(StringEncodingSettings(StringEncodingSettings.NullTerminated(), Encoding.ASCII), ByteOrder.LEAST_SIGNIFICANT_FIRST)
        }
    }

    @Test
    fun encodeNoEndMarking() {
        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.NoMarking, Encoding.UTF_8),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.encodeToByteArray(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.NoMarking, Encoding.UTF_8),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            SHORT_STRING.encodeToByteArray().reversedArray(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.NoMarking, Encoding.UTF_16),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.fold(byteArrayOf()) { acc, character -> acc + character.toUTF16(ByteOrder.LEAST_SIGNIFICANT_FIRST) },
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.NoMarking, Encoding.UTF_16),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            SHORT_STRING.fold(byteArrayOf()) { acc, character -> character.toUTF16(ByteOrder.MOST_SIGNIFICANT_FIRST) + acc },
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.NoMarking, Encoding.ASCII),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            SHORT_STRING.map { it.toAscii() }.toByteArray(),
        )

        SHORT_STRING.encodeDecode(
            StringEncodingSettings(StringEncodingSettings.NoMarking, Encoding.ASCII),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            SHORT_STRING.reversed().map { it.toAscii() }.toByteArray(),
        )
    }

    @Test
    fun copyUTF8IntoArrayOffsetBoundCheck() {
        // "abc" needs 3 UTF-8 bytes; writing at offset 1 needs 4 bytes but only 3 are available.
        // Both byte orders must reject this with IllegalArgumentException (the documented contract),
        // not an ArrayIndexOutOfBoundsException.
        assertFailsWith<IllegalArgumentException> {
            "abc".copyUTF8IntoArray(ByteArray(3), offset = 1, byteOrder = ByteOrder.MOST_SIGNIFICANT_FIRST)
        }
        assertFailsWith<IllegalArgumentException> {
            "abc".copyUTF8IntoArray(ByteArray(3), offset = 1, byteOrder = ByteOrder.LEAST_SIGNIFICANT_FIRST)
        }
        // Exactly enough room at the offset must succeed for both orders.
        "abc".copyUTF8IntoArray(ByteArray(4), offset = 1, byteOrder = ByteOrder.MOST_SIGNIFICANT_FIRST)
        "abc".copyUTF8IntoArray(ByteArray(4), offset = 1, byteOrder = ByteOrder.LEAST_SIGNIFICANT_FIRST)
    }

    @Test
    fun encodeFixedLengthMultibyteUTF8() {
        // FixedLength is a fixed BYTE length: UTF_8.byteSize(1) * length(3) = 3 bytes.
        val settings = StringEncodingSettings(StringEncodingSettings.FixedLength(3), Encoding.UTF_8)
        assertEquals(3, "ééé".byteArraySize(settings))

        // Each 'é' (U+00E9) is 2 UTF-8 bytes. Truncation must drop whole trailing characters until the
        // encoding fits the 3-byte buffer: only one 'é' (2 bytes) fits, leaving a single null pad byte.
        // The result must be exactly the allocated buffer size and never overflow it.
        val encodedLsb = "ééé".toByteArray(settings, ByteOrder.LEAST_SIGNIFICANT_FIRST)
        assertEquals(3, encodedLsb.size)
        assertContentEquals("é".encodeToByteArray() + ByteArray(1), encodedLsb)

        val encodedMsb = "ééé".toByteArray(settings, ByteOrder.MOST_SIGNIFICANT_FIRST)
        assertEquals(3, encodedMsb.size)
        assertContentEquals(ByteArray(1) + "é".encodeToByteArray().reversedArray(), encodedMsb)

        // When the buffer is an exact multiple of the multibyte width, all characters fit with no padding.
        val exactSettings = StringEncodingSettings(StringEncodingSettings.FixedLength(6), Encoding.UTF_8)
        assertEquals(6, "ééé".byteArraySize(exactSettings))
        val exactEncoded = "ééé".toByteArray(exactSettings, ByteOrder.LEAST_SIGNIFICANT_FIRST)
        assertEquals(6, exactEncoded.size)
        assertContentEquals("ééé".encodeToByteArray(), exactEncoded)
    }

    @Test
    fun roundTripMultibyteUTF8() {
        // A multibyte UTF-8 string must round-trip through encode then decode. The encoder emits proper
        // multi-byte sequences (2/3/4 bytes), so decoding one byte per char would be wrong.
        val multibyte = "café€日本"
        for (endMarking in listOf(StringEncodingSettings.NoMarking, StringEncodingSettings.LengthPrefix.ByteLength)) {
            val settings = StringEncodingSettings(endMarking, Encoding.UTF_8)
            val encoded = multibyte.toByteArray(settings, ByteOrder.LEAST_SIGNIFICANT_FIRST)
            assertEquals(multibyte, encoded.decodeString(settings, ByteOrder.LEAST_SIGNIFICANT_FIRST))
        }
    }

    @Test
    fun nullTerminatedByteStuffing() {
        // A scheme that escapes the 0x00 terminator and its own escape byte (PPP-style, XOR 0x20).
        val scheme = ByteStuffingScheme.Xor(escapeByte = 0x7D, delimiter = 0x00)

        // Plain ASCII text has no escaped bytes: stuffing only appends the terminator.
        "Hi".encodeDecode(
            StringEncodingSettings(StringEncodingSettings.ByteStuffed.Delimited(scheme), Encoding.UTF_8),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(0x48, 0x69, 0x00),
        )

        // '}' (0x7D) is the escape byte, so it is escaped as 0x7D, (0x7D xor 0x20 = 0x5D).
        "a}b".encodeDecode(
            StringEncodingSettings(StringEncodingSettings.ByteStuffed.Delimited(scheme), Encoding.ASCII),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(0x61, 0x7D, 0x5D, 0x62, 0x00),
        )

        // UTF-16 packs a 0x00 byte into each ASCII character; stuffing escapes them so only the terminator is a raw 0x00.
        "AB".encodeDecode(
            StringEncodingSettings(StringEncodingSettings.ByteStuffed.Delimited(scheme), Encoding.UTF_16),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(0x41, 0x7D, 0x20, 0x42, 0x7D, 0x20, 0x00),
        )

        // A literal null character is allowed with stuffing (it is escaped); without stuffing it would be rejected.
        ("a" + 0.toChar() + "b").encodeDecode(
            StringEncodingSettings(StringEncodingSettings.ByteStuffed.Delimited(scheme), Encoding.UTF_8),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(0x61, 0x7D, 0x20, 0x62, 0x00),
        )

        // The terminator need not be 0x00: here 0x7C ('|') terminates, and a '|' in the content is escaped.
        val pipeScheme = ByteStuffingScheme.Xor(escapeByte = 0x7D, delimiter = 0x7C)
        "A|B".encodeDecode(
            StringEncodingSettings(StringEncodingSettings.ByteStuffed.Delimited(pipeScheme), Encoding.ASCII),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(0x41, 0x7D, 0x5C, 0x42, 0x7C),
        )
    }

    @Test
    fun byteStuffingMostSignificantFirst() {
        val scheme = ByteStuffingScheme.Xor(escapeByte = 0x7D, delimiter = 0x00)
        // The terminator comes first and the stuffed bytes are mirrored as a whole, so the escape pair reads back in
        // order when the array is walked from the end.
        "a}b".encodeDecode(
            StringEncodingSettings(StringEncodingSettings.ByteStuffed.Delimited(scheme), Encoding.ASCII),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            byteArrayOf(0x00, 0x62, 0x5D, 0x7D, 0x61),
        )
        "AB".encodeDecode(
            StringEncodingSettings(StringEncodingSettings.ByteStuffed.Delimited(scheme), Encoding.UTF_16),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            byteArrayOf(0x00, 0x20, 0x7D, 0x42, 0x20, 0x7D, 0x41),
        )
        ("a" + 0.toChar() + "b").encodeDecode(
            StringEncodingSettings(StringEncodingSettings.ByteStuffed.Delimited(ByteStuffingScheme.Cobs), Encoding.UTF_8),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            byteArrayOf(0x00, 0x62, 0x02, 0x61, 0x02),
        )
        ("a" + 0.toChar() + "b").encodeDecode(
            StringEncodingSettings(StringEncodingSettings.ByteStuffed.Explicit(ByteStuffingScheme.CSafe(), 0xF2.toByte()), Encoding.UTF_8),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            byteArrayOf(0xF2.toByte(), 0x62, 0x00, 0x61),
        )
        // The same content lands at an offset with the content mirrored after the terminator.
        val array = "a}b".copyIntoArray(
            ByteArray(7),
            StringEncodingSettings(StringEncodingSettings.ByteStuffed.Delimited(scheme), Encoding.ASCII),
            offset = 1,
            order = ByteOrder.MOST_SIGNIFICANT_FIRST,
        )
        assertContentEquals(byteArrayOf(0x00, 0x00, 0x62, 0x5D, 0x7D, 0x61, 0x00), array)
    }

    @Test
    fun nullTerminatedUTF16RejectsNullLowByte() {
        val settings = StringEncodingSettings(StringEncodingSettings.NullTerminated(), Encoding.UTF_16)
        // U+0100 encodes as 0x00 0x01: the leading 0x00 would read as the terminator, so encoding must refuse it.
        for (order in ByteOrder.entries) {
            assertFailsWith<IllegalArgumentException> { "Ā".toByteArray(settings, order) }
            assertFailsWith<IllegalArgumentException> { "a b".toByteArray(settings, order) }
        }
        // A 0x00 high byte is fine: it sits at an odd index.
        "Aÿ".encodeDecode(settings, ByteOrder.LEAST_SIGNIFICANT_FIRST, byteArrayOf(0x41, 0x00, 0xFF.toByte(), 0x00, 0x00))
        // Stuffing is the way to carry such characters under a null terminator.
        val stuffed = StringEncodingSettings(StringEncodingSettings.ByteStuffed.Delimited(ByteStuffingScheme.Xor(escapeByte = 0x7D, delimiter = 0x00)), Encoding.UTF_16)
        "Ā".encodeDecode(stuffed, ByteOrder.LEAST_SIGNIFICANT_FIRST, byteArrayOf(0x7D, 0x20, 0x01, 0x00))
        // UTF-8 and ASCII only produce a 0x00 byte for U+0000, so other characters stay allowed.
        "Ā".encodeDecode(
            StringEncodingSettings(StringEncodingSettings.NullTerminated(), Encoding.UTF_8),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(0xC4.toByte(), 0x80.toByte(), 0x00),
        )
    }

    @Test
    fun byteTerminatedWithoutStuffing() {
        // A plain byte terminator (0x0A): the content is matched at the byte level and must not contain it.
        "Hi".encodeDecode(
            StringEncodingSettings(StringEncodingSettings.Terminated(0x0A), Encoding.ASCII),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(0x48, 0x69, 0x0A),
        )
        // MSB places the terminator first, then the (reversed) content.
        "Hi".encodeDecode(
            StringEncodingSettings(StringEncodingSettings.Terminated(0x0A), Encoding.ASCII),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            byteArrayOf(0x0A, 0x69, 0x48),
        )
        // Encoding fails when the content encodes the terminator byte.
        assertFails {
            "a\nb".toByteArray(StringEncodingSettings(StringEncodingSettings.Terminated(0x0A), Encoding.ASCII), ByteOrder.LEAST_SIGNIFICANT_FIRST)
        }
        // Including a terminator byte inside a multibyte UTF-8 sequence ('é' is 0xC3 0xA9), in either order.
        for (order in ByteOrder.entries) {
            assertFailsWith<IllegalArgumentException> {
                "é".toByteArray(StringEncodingSettings(StringEncodingSettings.Terminated(0xA9.toByte()), Encoding.UTF_8), order)
            }
        }
        "é".encodeDecode(
            StringEncodingSettings(StringEncodingSettings.Terminated(0x0A), Encoding.UTF_8),
            ByteOrder.MOST_SIGNIFICANT_FIRST,
            byteArrayOf(0x0A, 0xA9.toByte(), 0xC3.toByte()),
        )
    }

    @Test
    fun byteStuffedTerminator() {
        // A delimiter scheme supplies its own terminator via ByteStuffed.Delimited — no override is possible.
        assertEquals(0x00.toByte(), StringEncodingSettings.ByteStuffed.Delimited(ByteStuffingScheme.Cobs).terminator)
        assertEquals(0xC0.toByte(), StringEncodingSettings.ByteStuffed.Delimited(ByteStuffingScheme.Slip()).terminator)
        // A non-delimiter scheme requires an explicit terminator it escapes (CSafe escapes 0xF0..0xF3).
        assertEquals(0xF2.toByte(), StringEncodingSettings.ByteStuffed.Explicit(ByteStuffingScheme.CSafe(), 0xF2.toByte()).terminator)
        // A byte the scheme does not escape (0x00) cannot terminate; nor can the escape byte itself (0xF3), which is
        // escaped yet still emitted literally as a prefix.
        assertFailsWith<IllegalArgumentException> { StringEncodingSettings.ByteStuffed.Explicit(ByteStuffingScheme.CSafe(), 0x00) }
        assertFailsWith<IllegalArgumentException> { StringEncodingSettings.ByteStuffed.Explicit(ByteStuffingScheme.CSafe(), 0xF3.toByte()) }
    }

    @Test
    fun latin1RoundTripsEveryByte() {
        val allBytes = ByteArray(256) { it.toByte() }
        val allChars = CharArray(256) { it.toChar() }.concatToString()
        val settings = StringEncodingSettings(StringEncodingSettings.NoMarking, Encoding.ISO_8859_1)
        allChars.encodeDecode(settings, ByteOrder.LEAST_SIGNIFICANT_FIRST, allBytes)
        allChars.encodeDecode(settings, ByteOrder.MOST_SIGNIFICANT_FIRST, allBytes.reversedArray())
        assertEquals(allChars, allBytes.decodeCharacters(0, allBytes.size, Encoding.ISO_8859_1))

        val endMarkings = listOf(
            StringEncodingSettings.LengthPrefix.ShortLength,
            StringEncodingSettings.LengthPrefix.WithOverflow(),
            StringEncodingSettings.FixedLength(256),
            StringEncodingSettings.ByteStuffed.Delimited(ByteStuffingScheme.Cobs),
        )
        for (endMarking in endMarkings) {
            for (order in ByteOrder.entries) {
                val markedSettings = StringEncodingSettings(endMarking, Encoding.ISO_8859_1)
                val encoded = allChars.toByteArray(markedSettings, order)
                assertEquals(allChars.byteArraySize(markedSettings), encoded.size, "$endMarking $order")
                assertEquals(allChars, encoded.decodeString(markedSettings, order), "$endMarking $order")
            }
        }
        "été".encodeDecode(
            StringEncodingSettings(StringEncodingSettings.LengthPrefix.ByteLength, Encoding.ISO_8859_1),
            ByteOrder.LEAST_SIGNIFICANT_FIRST,
            byteArrayOf(0x03, 0xE9.toByte(), 0x74, 0xE9.toByte()),
        )
        val withoutNull = allChars.drop(1)
        val nullTerminated = StringEncodingSettings(StringEncodingSettings.NullTerminated(), Encoding.ISO_8859_1)
        assertEquals(withoutNull, withoutNull.toByteArray(nullTerminated, ByteOrder.LEAST_SIGNIFICANT_FIRST).decodeString(nullTerminated, ByteOrder.LEAST_SIGNIFICANT_FIRST))
    }

    @Test
    fun latin1RejectsCharsAboveFF() {
        val settings = StringEncodingSettings(StringEncodingSettings.LengthPrefix.ByteLength, Encoding.ISO_8859_1)
        val error = assertFailsWith<IllegalArgumentException> { "café €".toByteArray(settings, ByteOrder.LEAST_SIGNIFICANT_FIRST) }
        assertEquals("Non-Latin-1 character: '€' (0x20ac)", error.message)
        assertEquals(null, "€".toLatin1OrNull(ByteOrder.LEAST_SIGNIFICANT_FIRST))
        assertContentEquals(byteArrayOf(0xFF.toByte()), "ÿ".toLatin1OrNull(ByteOrder.LEAST_SIGNIFICANT_FIRST))
    }

    @Test
    fun optionalTerminatorReadsAValueThatEndsWithoutOne() {
        listOf(Encoding.UTF_8, Encoding.ASCII, Encoding.ISO_8859_1, Encoding.UTF_16).forEach { encoding ->
            val strict = StringEncodingSettings(StringEncodingSettings.NullTerminated(), encoding)
            val optional = StringEncodingSettings(StringEncodingSettings.NullTerminated(optionalTerminator = true), encoding)
            val terminated = "Acme".toByteArray(strict, ByteOrder.LEAST_SIGNIFICANT_FIRST)
            val bare = terminated.copyOfRange(0, terminated.size - 1)

            // A terminated value reads the same either way; one ending without the terminator only with an optional one.
            assertEquals("Acme", terminated.decodeString(optional, ByteOrder.LEAST_SIGNIFICANT_FIRST), "$encoding terminated")
            assertEquals("Acme", bare.decodeString(optional, ByteOrder.LEAST_SIGNIFICANT_FIRST), "$encoding bare")
            assertFailsWith<IllegalArgumentException>("$encoding bare, strict") { bare.decodeString(strict, ByteOrder.LEAST_SIGNIFICANT_FIRST) }

            // Encoding is unchanged, so a value read without a terminator is written back with one.
            assertContentEquals(terminated, "Acme".toByteArray(optional, ByteOrder.LEAST_SIGNIFICANT_FIRST), "$encoding encode")
        }

        // Any other terminator byte behaves the same.
        val pipe = StringEncodingSettings(StringEncodingSettings.Terminated(0x7C, optionalTerminator = true), Encoding.ASCII)
        assertEquals("Acme", byteArrayOf(0x41, 0x63, 0x6D, 0x65).decodeString(pipe, ByteOrder.LEAST_SIGNIFICANT_FIRST))
        assertEquals("Acme", byteArrayOf(0x41, 0x63, 0x6D, 0x65, 0x7C).decodeString(pipe, ByteOrder.LEAST_SIGNIFICANT_FIRST))
    }

    private fun String.encodeDecode(settings: StringEncodingSettings, order: ByteOrder, expectedBytes: ByteArray, expectedString: String = this) {
        val actual = toByteArray(settings, order)
        assertContentEquals(expectedBytes, actual)
        assertEquals(expectedString, actual.decodeString(settings, order))
    }
}
