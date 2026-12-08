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

package com.splendo.kaluga.bytes.serialization

import com.splendo.kaluga.bytes.ByteOrder
import com.splendo.kaluga.bytes.annotations.FlagIndex
import com.splendo.kaluga.bytes.annotations.FlagWidth
import com.splendo.kaluga.bytes.annotations.Length
import com.splendo.kaluga.bytes.annotations.LengthPrefix
import com.splendo.kaluga.bytes.annotations.OtherFlags
import com.splendo.kaluga.bytes.annotations.Reserved
import com.splendo.kaluga.bytes.annotations.SerializedByteValue
import com.splendo.kaluga.bytes.annotations.Size
import com.splendo.kaluga.bytes.layout.ClaimedFlagBitsSet
import com.splendo.kaluga.bytes.layout.InternalBytesApi
import com.splendo.kaluga.bytes.layout.InvalidOtherFlagsLayout
import com.splendo.kaluga.bytes.layout.LayoutCompiler
import com.splendo.kaluga.bytes.layout.TypeLayout
import com.splendo.kaluga.bytes.layout.dump
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.EmptySerializersModule
import kotlin.jvm.JvmInline
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** `@OtherFlags`: the flag header bits no other property claims, kept as they are read and written back. */
@OptIn(InternalBytesApi::class)
class BytesFormatOtherFlagsTest : BytesFormatTestBase(BytesFormatBackend.Factory) {

    /** Named bits and the rest of the header: a flag header and no body. */
    @Serializable
    data class Options(@FlagIndex(0) val kelvin: Boolean, @FlagIndex(3) val calibrated: Boolean, @OtherFlags val other: UByte)

    @Serializable
    data class Wide(@FlagIndex(9) val high: Boolean, @OtherFlags val other: UShort)

    @Serializable
    data class Reading(val options: Options, val value: Short)

    @Serializable
    data class Words(val words: List<Options>)

    @Serializable
    sealed interface Message {
        @Serializable
        @SerializedByteValue(0x01)
        data class Configure(val options: Options, val level: UByte) : Message

        @Serializable
        @SerializedByteValue(0x02)
        data class Toggle(@FlagIndex(1) val on: Boolean, @OtherFlags val other: UByte) : Message
    }

    @Serializable
    data class Envelope(val message: Message)

    @Serializable
    data class Mixed(
        @FlagIndex(0) val active: Boolean,
        val note: UByte?,
        @FlagIndex(2) @Size(Length.`8_BIT`) @Size(Length.`16_BIT`) val level: Int,
        @FlagIndex(3) @FlagWidth(2) val mode: UByte,
        @FlagIndex(8) @LengthPrefix val items: List<UByte>,
        @OtherFlags val other: UShort,
        val tail: UByte,
    )

    @Serializable
    @com.splendo.kaluga.bytes.annotations.ByteOrder(ByteOrder.MOST_SIGNIFICANT_FIRST)
    data class Mirrored(@FlagIndex(9) val high: Boolean, @OtherFlags val other: UShort, val value: UShort)

    @Test
    fun aWordIsItsFlagHeader() {
        validateEncoding(Options(kelvin = true, calibrated = true, other = 0u), bytes(0x09))
        validateEncoding(Reading(Options(kelvin = true, calibrated = false, other = 0xF0u), 7), bytes(0xF1, 0x07, 0x00))
        validateEncoding(Wide(high = true, other = 0x8001u), bytes(0x01, 0x82))
    }

    @Test
    fun keepsTheBitsNothingClaims() {
        val reading = BytesFormat.decodeFromByteArray(Reading.serializer(), bytes(0xF6, 0x00, 0x00))
        assertEquals(Options(kelvin = false, calibrated = false, other = 0xF6u), reading.options)
        validateEncoding(reading, bytes(0xF6, 0x00, 0x00))
        assertEquals(Wide(high = false, other = 0xFDFFu), BytesFormat.decodeFromByteArray(Wide.serializer(), bytes(0xFF, 0xFD)))
    }

    @Test
    fun aWordIsAnItemOrAFieldOfAnOption() {
        validateEncoding(Words(listOf(Options(kelvin = true, calibrated = false, other = 0x80u), Options(kelvin = false, calibrated = true, other = 0u))), bytes(0x02, 0x81, 0x08))
        validateEncoding(Envelope(Message.Configure(Options(kelvin = true, calibrated = false, other = 0x40u), 5u)), bytes(0x01, 0x41, 0x05))
        validateEncoding(Envelope(Message.Toggle(on = true, other = 0xF0u)), bytes(0x02, 0xF2))
    }

    @Test
    fun sharesTheHeaderWithEverythingElseInIt() {
        val mixed = Mixed(active = true, note = 0x11u, level = 0x1234, mode = 2u, items = listOf(1u, 2u), other = 0x00E0u, tail = 0x7Fu)
        validateEncoding(mixed, bytes(0xF7, 0x02, 0x11, 0x34, 0x12, 0x01, 0x02, 0x7F))
        validateEncoding(mixed.copy(note = null, other = 0u), bytes(0x15, 0x02, 0x34, 0x12, 0x01, 0x02, 0x7F))
    }

    @Test
    fun followsTheByteOrderOfItsStructure() {
        val mirrored = Mirrored(high = true, other = 0x8001u, value = 0x0102u)
        validateRoundTrip(mirrored, Mirrored.serializer())
        assertEquals(mirrored, BytesFormat.decodeFromByteArray(Mirrored.serializer(), BytesFormat.encodeToByteArray(Mirrored.serializer(), mirrored)))
    }

    @Test
    fun refusesToSetAClaimedBit() {
        val claimed = assertFailsWith<ClaimedFlagBitsSet> { BytesFormat.encodeToByteArray(Options.serializer(), Options(kelvin = false, calibrated = false, other = 0x09u)) }
        assertEquals(0x09uL, claimed.bits)
        assertFailsWith<ClaimedFlagBitsSet> {
            BytesFormat.encodeToByteArray(Mixed.serializer(), Mixed(active = false, note = null, level = 0, mode = 0u, items = emptyList(), other = 0x0100u, tail = 0u))
        }
    }

    @Test
    fun isTheHeaderInTheModel() {
        val layout = LayoutCompiler.compile(SerialDescriptorShape(Mixed.serializer().descriptor, EmptySerializersModule()))
        assertEquals(TypeLayout.OtherFlags(Length.`16_BIT`, 0xFF1FuL), (layout.type as TypeLayout.Structure).fields[5].type)
        assertEquals(16, layout.headerBits)
        assertEquals(
            """
            0 com.splendo.kaluga.bytes.serialization.BytesFormatOtherFlagsTest.Options: struct order=LSB/LSB header=8 static=1
              0 kelvin: bool order=LSB/LSB bits=0+1 bytes=0
              1 calibrated: bool order=LSB/LSB bits=3+1 bytes=0
              2 other: otherFlags(8 claimed=9) order=LSB/LSB bytes=0
            """.trimIndent() + "\n",
            LayoutCompiler.compile(SerialDescriptorShape(Options.serializer().descriptor, EmptySerializersModule())).dump(),
        )
    }

    @Serializable
    data class Narrow(@FlagIndex(8) val high: Boolean, @OtherFlags val other: UByte)

    @Serializable
    data class Signed(@OtherFlags val other: Byte)

    @Serializable
    data class Nullable(@OtherFlags val other: UByte?)

    @Serializable
    data class Placed(@FlagIndex(0) @OtherFlags val other: UByte)

    @Serializable
    data class Sized(@Size(Length.`16_BIT`) @OtherFlags val other: UByte)

    @Serializable
    data class Padded(@Reserved(after = 1) @OtherFlags val other: UByte)

    @Serializable
    data class Twice(@OtherFlags val some: UByte, @OtherFlags val more: UByte)

    @Serializable
    @JvmInline
    value class Alone(@OtherFlags val other: UByte)

    @Serializable
    data class Items(val items: List<Alone>)

    @Test
    fun holdsTheHeaderAloneInAStructure() {
        assertFailsWith<InvalidOtherFlagsLayout> { BytesFormat.encodeToByteArray(Narrow.serializer(), Narrow(high = true, other = 0u)) }
        assertFailsWith<InvalidOtherFlagsLayout> { BytesFormat.encodeToByteArray(Signed.serializer(), Signed(0)) }
        assertFailsWith<InvalidOtherFlagsLayout> { BytesFormat.encodeToByteArray(Nullable.serializer(), Nullable(0u)) }
        assertFailsWith<InvalidOtherFlagsLayout> { BytesFormat.encodeToByteArray(Placed.serializer(), Placed(0u)) }
        assertFailsWith<InvalidOtherFlagsLayout> { BytesFormat.encodeToByteArray(Sized.serializer(), Sized(0u)) }
        assertFailsWith<InvalidOtherFlagsLayout> { BytesFormat.encodeToByteArray(Padded.serializer(), Padded(0u)) }
        assertFailsWith<InvalidOtherFlagsLayout> { BytesFormat.encodeToByteArray(Twice.serializer(), Twice(0u, 0u)) }
        assertFailsWith<InvalidOtherFlagsLayout> { BytesFormat.encodeToByteArray(Alone.serializer(), Alone(0u)) }
        assertFailsWith<InvalidOtherFlagsLayout> { BytesFormat.encodeToByteArray(Items.serializer(), Items(emptyList())) }
    }

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
}
