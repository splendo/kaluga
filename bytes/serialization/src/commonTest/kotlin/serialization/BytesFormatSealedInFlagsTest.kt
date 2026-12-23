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

import com.splendo.kaluga.bytes.annotations.Discriminator
import com.splendo.kaluga.bytes.annotations.Fallback
import com.splendo.kaluga.bytes.annotations.FlagIndex
import com.splendo.kaluga.bytes.annotations.FlagWidth
import com.splendo.kaluga.bytes.annotations.Length
import com.splendo.kaluga.bytes.annotations.LengthPrefix
import com.splendo.kaluga.bytes.annotations.SerializedByteValue
import com.splendo.kaluga.bytes.annotations.Size
import com.splendo.kaluga.bytes.annotations.Unsigned
import com.splendo.kaluga.bytes.layout.InvalidSealedLayout
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * A sealed property with a `@FlagIndex` is told apart by its discriminator packed into the flag header of the structure
 * holding it, rather than by bytes before its subtype, so a bit of a flags byte can select between shapes the way a
 * leading discriminator byte does elsewhere.
 */
class BytesFormatSealedInFlagsTest : BytesFormatTestBase(BytesFormatBackend.Factory) {

    // A record split across notifications: the first carries the instantaneous speed, a continuation sets the bit and
    // leaves it out. The fields after it keep their own flag bits either way.
    @Serializable
    sealed interface Speed {
        @Serializable
        @SerializedByteValue(0x00)
        data class First(@Size(Length.`16_BIT`) @Unsigned val instantaneous: Int) : Speed

        @Serializable
        @SerializedByteValue(0x01)
        data object Continued : Speed
    }

    @Serializable
    data class BikeData(@FlagIndex(0) val speed: Speed, @FlagIndex(1) @Size(Length.`16_BIT`) @Unsigned val average: Int?)

    @Test
    fun packsTheDiscriminatorIntoAsManyBitsAsItNeeds() {
        // Discriminators 0x00 and 0x01 need one bit, at index 0; the nullable average keeps its presence bit at 1.
        validateEncoding(BikeData(Speed.First(300), 500), bytes(0b10, 0x2C, 0x01, 0xF4, 0x01))
        validateEncoding(BikeData(Speed.Continued, 500), bytes(0b11, 0xF4, 0x01))
        validateEncoding(BikeData(Speed.Continued, null), bytes(0b01))
        validateEncoding(BikeData(Speed.First(300), null), bytes(0b00, 0x2C, 0x01))
    }

    @Serializable
    sealed interface Mode {
        @Serializable
        @SerializedByteValue(0x00)
        data object Off : Mode

        @Serializable
        @SerializedByteValue(0x01)
        data class Power(@Size(Length.`16_BIT`) @Unsigned val watts: Int) : Mode

        @Serializable
        @SerializedByteValue(0x03)
        data class Resistance(@Size(Length.`8_BIT`) val level: Byte) : Mode
    }

    @Serializable
    data class Target(@FlagIndex(0) val mode: Mode, @FlagIndex(2) val calibrated: Boolean)

    // @FlagWidth widens the field past the two bits the discriminators need.
    @Serializable
    data class WideTarget(@FlagIndex(0) @FlagWidth(bits = 4) val mode: Mode, @FlagIndex(4) val calibrated: Boolean)

    @Test
    fun leavesTheBitsAboveTheDiscriminatorToTheFieldsBesideIt() {
        // Discriminators up to 0x03 need two bits, so the boolean beside them sits at index 2.
        validateEncoding(Target(Mode.Off, false), bytes(0b000))
        validateEncoding(Target(Mode.Power(200), true), bytes(0b101, 0xC8, 0x00))
        validateEncoding(Target(Mode.Resistance(7), false), bytes(0b011, 0x07))

        validateEncoding(WideTarget(Mode.Power(200), true), bytes(0b10001, 0xC8, 0x00))
        validateEncoding(WideTarget(Mode.Resistance(7), false), bytes(0b00011, 0x07))
    }

    @Test
    fun rejectsABitPatternNoSubtypeHas() {
        assertFailsWith<NoSuchElementException> { BytesFormat.decodeFromByteArray(Target.serializer(), bytes(0b010)) }
    }

    @Serializable
    sealed interface Wide {
        @Serializable
        @SerializedByteValue(0x00, 0x01)
        data object A : Wide
    }

    @Serializable
    data class WideHolder(@FlagIndex(0) val value: Wide)

    @Serializable
    data class OptionalHolder(@FlagIndex(0) val value: Wide?)

    @Serializable
    sealed interface Narrow {
        @Serializable
        @SerializedByteValue(0x00)
        data object A : Narrow

        @Serializable
        @SerializedByteValue(0x04)
        data object B : Narrow
    }

    @Serializable
    data class NarrowHolder(@FlagIndex(0) @FlagWidth(bits = 2) val value: Narrow)

    @Serializable
    sealed interface Caught {
        @Serializable
        @SerializedByteValue(0x00)
        data object A : Caught

        @Serializable
        @Fallback
        data class Other(@Discriminator val raw: UByte) : Caught
    }

    @Serializable
    data class CaughtHolder(@FlagIndex(0) val value: Caught)

    @Serializable
    @LengthPrefix
    sealed interface Record {
        @Serializable
        @SerializedByteValue(0x00)
        data class A(val a: Byte) : Record
    }

    @Serializable
    data class RecordHolder(@FlagIndex(0) val value: Record)

    @Test
    fun rejectsDiscriminatorsTheFlagHeaderCannotHold() {
        val wide = assertFailsWith<InvalidSealedLayout> { BytesFormat.encodeToByteArray(WideHolder.serializer(), WideHolder(Wide.A)) }
        assertEquals(
            "The @SerializedByteValue of '${serialName(Wide.A.serializer())}' is 2 bytes, but the flag header of 'value' holds a discriminator of one byte",
            wide.message,
        )
        val narrow = assertFailsWith<InvalidSealedLayout> { BytesFormat.encodeToByteArray(NarrowHolder.serializer(), NarrowHolder(Narrow.A)) }
        assertEquals(
            "The @SerializedByteValue 4 of '${serialName(Narrow.B.serializer())}' does not fit in the 2 bit(s) the flag header of 'value' holds its discriminator in",
            narrow.message,
        )
        val optional = assertFailsWith<InvalidSealedLayout> { BytesFormat.encodeToByteArray(OptionalHolder.serializer(), OptionalHolder(null)) }
        assertEquals(
            "'value' holds the discriminator of '${serialName(Wide.serializer())}?' in the flag header, which has no room for a presence bit as well, so it cannot be nullable",
            optional.message,
        )
        val caught = assertFailsWith<InvalidSealedLayout> { BytesFormat.encodeToByteArray(CaughtHolder.serializer(), CaughtHolder(Caught.A)) }
        assertEquals(
            "@Fallback '${serialName(Caught.Other.serializer())}' holds a discriminator no other subtype of '${serialName(Caught.serializer())}' has, " +
                "which the flag header of 'value' has no room for; give every subtype a @SerializedByteValue of its own",
            caught.message,
        )
        val record = assertFailsWith<InvalidSealedLayout> { BytesFormat.encodeToByteArray(RecordHolder.serializer(), RecordHolder(Record.A(1))) }
        val recordName = serialName(Record.serializer())
        assertEquals(
            "'value' holds the discriminator of '$recordName' in the flag header, so '$recordName' cannot be told apart by @LengthPrefix",
            record.message,
        )
    }

    private fun serialName(serializer: KSerializer<*>): String = serializer.descriptor.serialName

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
}
