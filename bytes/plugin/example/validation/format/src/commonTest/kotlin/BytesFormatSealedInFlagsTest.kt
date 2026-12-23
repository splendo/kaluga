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

package com.splendo.kaluga.bytes.example.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** The tests every backend runs on a sealed property whose discriminator the flag header of its holder packs. */
abstract class SealedInFlagsSuite(backendFactory: ByteLayoutBackendFactory) : BytesFormatTestBase(backendFactory) {

    private val bike = SealedInFlagsFixturesBikeDataData.serializer()
    private val target = SealedInFlagsFixturesTargetData.serializer()

    @Test
    fun packsTheDiscriminatorIntoAsManyBitsAsItNeeds() {
        validateEncoding(SealedInFlagsFixturesBikeDataData(SealedInFlagsFixturesSpeedFirstData(300u), 500u), bike, byteArrayOf(0b10, 0x2C, 0x01, 0xF4.toByte(), 0x01))
        validateEncoding(SealedInFlagsFixturesBikeDataData(SealedInFlagsFixturesSpeedContinuedData, 500u), bike, byteArrayOf(0b11, 0xF4.toByte(), 0x01))
        validateEncoding(SealedInFlagsFixturesBikeDataData(SealedInFlagsFixturesSpeedContinuedData, null), bike, byteArrayOf(0b01))
        validateEncoding(SealedInFlagsFixturesBikeDataData(SealedInFlagsFixturesSpeedFirstData(300u), null), bike, byteArrayOf(0b00, 0x2C, 0x01))
    }

    @Test
    fun leavesTheBitsAboveTheDiscriminatorToTheFieldsBesideIt() {
        validateEncoding(SealedInFlagsFixturesTargetData(SealedInFlagsFixturesModeOffData, false), target, byteArrayOf(0b000))
        validateEncoding(SealedInFlagsFixturesTargetData(SealedInFlagsFixturesModePowerData(200u), true), target, byteArrayOf(0b101, 0xC8.toByte(), 0x00))
        validateEncoding(SealedInFlagsFixturesTargetData(SealedInFlagsFixturesModeResistanceData(7), false), target, byteArrayOf(0b011, 0x07))

        val wide = SealedInFlagsFixturesWideTargetData.serializer()
        validateEncoding(SealedInFlagsFixturesWideTargetData(SealedInFlagsFixturesModePowerData(200u), true), wide, byteArrayOf(0b10001, 0xC8.toByte(), 0x00))
        validateEncoding(SealedInFlagsFixturesWideTargetData(SealedInFlagsFixturesModeResistanceData(7), false), wide, byteArrayOf(0b00011, 0x07))
    }

    @Test
    fun readsTheSubtypeTheHeaderNames() {
        val decoded = createBackend().decode(target, byteArrayOf(0b101, 0xC8.toByte(), 0x00))
        assertEquals(200u.toUShort(), assertIs<SealedInFlagsFixtures.Mode.Power>(decoded.mode).watts)
        assertEquals(true, decoded.calibrated)
    }

    @Test
    fun rejectsABitPatternNoSubtypeHas() {
        assertFailsWith<NoSuchElementException> { createBackend().decode(target, byteArrayOf(0b010)) }
    }
}

class BytesFormatSealedInFlagsTest : SealedInFlagsSuite(BytesFormatBackend.Factory)

class ViewSealedInFlagsTest : SealedInFlagsSuite(ViewBackend.Factory)
