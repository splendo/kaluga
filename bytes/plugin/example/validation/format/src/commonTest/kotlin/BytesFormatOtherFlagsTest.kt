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

import com.splendo.kaluga.bytes.layout.ClaimedFlagBitsSet
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The tests every backend runs on `@OtherFlags`: the header bits nothing claims survive a round trip. */
abstract class OtherFlagsSuite(backendFactory: ByteLayoutBackendFactory) : BytesFormatTestBase(backendFactory) {

    @Test
    fun aWordIsItsFlagHeader() {
        validateEncoding(OtherFlagsFixturesReadingOptionsData(kelvin = true, calibrated = true, other = 0u), OtherFlagsFixturesReadingOptionsData.serializer(), byteArrayOf(0x09))
        validateEncoding(
            OtherFlagsFixturesReadingOptionsData(kelvin = true, calibrated = false, other = 0xF0u),
            OtherFlagsFixturesReadingOptionsData.serializer(),
            byteArrayOf(0xF1.toByte()),
        )
    }

    @Test
    fun keepsTheBitsNothingClaims() {
        val bytes = byteArrayOf(0xF6.toByte())
        val decoded = createBackend().decode(OtherFlagsFixturesReadingOptionsData.serializer(), bytes)
        assertEquals(OtherFlagsFixturesReadingOptionsData(kelvin = false, calibrated = false, other = 0xF6u), decoded)
        assertContentEquals(bytes, createBackend().encode(OtherFlagsFixturesReadingOptionsData.serializer(), decoded))
    }

    @Test
    fun sharesTheHeaderWithEverythingElseInIt() {
        val serializer = OtherFlagsFixturesMeasurementData.serializer()
        val measurement = OtherFlagsFixturesMeasurementData(active = true, note = 0x11u, level = 0x1234, other = 0x00E0u, readings = listOf(1u, 2u), tail = 0x7Fu)
        validateEncoding(measurement, serializer, byteArrayOf(0xE7.toByte(), 0x02, 0x11, 0x34, 0x12, 0x01, 0x02, 0x7F))
        validateEncoding(measurement.copy(note = null, level = 5, other = 0x00F8u), serializer, byteArrayOf(0xF9.toByte(), 0x02, 0x05, 0x01, 0x02, 0x7F))
        val decoded = createBackend().decode(serializer, byteArrayOf(0xFF.toByte(), 0x00, 0x22, 0x01, 0x00, 0x00))
        assertEquals(OtherFlagsFixturesMeasurementData(active = true, note = 0x22u, level = 1, other = 0x00F8u, readings = emptyList(), tail = 0u), decoded)
    }

    @Test
    fun aWordIsAFieldAndAnItem() {
        val serializer = OtherFlagsFixturesHistoryData.serializer()
        val history = OtherFlagsFixturesHistoryData(
            OtherFlagsFixturesReadingOptionsData(kelvin = true, calibrated = false, other = 0x80u),
            listOf(
                OtherFlagsFixturesReadingOptionsData(kelvin = false, calibrated = true, other = 0x40u),
                OtherFlagsFixturesReadingOptionsData(kelvin = true, calibrated = true, other = 0x06u),
            ),
        )
        validateEncoding(history, serializer, byteArrayOf(0x81.toByte(), 0x02, 0x48, 0x0F))
    }

    @Test
    fun refusesToSetAClaimedBit() {
        assertFailsWith<ClaimedFlagBitsSet> {
            createBackend().encode(OtherFlagsFixturesReadingOptionsData.serializer(), OtherFlagsFixturesReadingOptionsData(kelvin = false, calibrated = false, other = 0x08u))
        }
        assertFailsWith<ClaimedFlagBitsSet> {
            createBackend().encode(
                OtherFlagsFixturesMeasurementData.serializer(),
                OtherFlagsFixturesMeasurementData(active = false, note = null, level = 0, other = 0x0100u, readings = emptyList(), tail = 0u),
            )
        }
    }
}

class BytesFormatOtherFlagsTest : OtherFlagsSuite(BytesFormatBackend.Factory)

class ViewOtherFlagsTest : OtherFlagsSuite(ViewBackend.Factory) {

    @Test
    fun readsAndWritesInPlace() {
        val word = MutableOtherFlagsFixturesReadingOptionsView(kelvin = true, calibrated = false, other = 0x80u)
        word.other = 0x70u
        word.calibrated = true
        assertEquals(0x70u, word.other)
        assertContentEquals(byteArrayOf(0x79), word.bytes)
        assertFailsWith<ClaimedFlagBitsSet> { word.other = 0x01u }
        assertContentEquals(byteArrayOf(0x79), word.bytes)

        val measurement = MutableOtherFlagsFixturesMeasurementView(active = false, note = null, level = 5, other = 0u, readings = listOf(9u), tail = 1u)
        measurement.other = 0x00E0u
        assertEquals(0x00E0u, measurement.other)
        assertEquals(5, measurement.level)
        assertContentEquals(listOf<UByte>(9u), measurement.readings)
        assertContentEquals(byteArrayOf(0xE0.toByte(), 0x01, 0x05, 0x09, 0x01), measurement.bytes)
    }
}
