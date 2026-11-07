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

import com.splendo.kaluga.bytes.layout.MaxLengthExceeded
import kotlinx.serialization.KSerializer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The `@MaxLength` tests every backend runs: a bound is kept on the way in and on the way out. */
abstract class MaxLengthSuite(backendFactory: ByteLayoutBackendFactory) : BytesFormatTestBase(backendFactory) {

    private val entry = MaxLengthFixturesEntryData("sensor", listOf(1u, 2u), listOf(3, 4), byteArrayOf(5, 6, 7))
    private val entryBytes = byteArrayOf(6, 115, 101, 110, 115, 111, 114, 2, 1, 0, 2, 0, 3, 4, 0, 5, 6, 7)

    private fun <T> refusesEncoding(value: T, serializer: KSerializer<T>): MaxLengthExceeded = assertFailsWith<MaxLengthExceeded> { createBackend().encode(serializer, value) }

    private fun <T> refusesDecoding(bytes: ByteArray, serializer: KSerializer<T>): MaxLengthExceeded = assertFailsWith<MaxLengthExceeded> {
        createBackend().decode(serializer, bytes)
    }

    @Test
    fun encodesValuesWithinTheirBounds() {
        val backend = createBackend()
        val bytes = backend.encode(MaxLengthFixturesEntryData.serializer(), entry)
        assertContentEquals(entryBytes, bytes)
        val decoded = backend.decode(MaxLengthFixturesEntryData.serializer(), bytes)
        assertEquals(entry.name, decoded.name)
        assertEquals(entry.readings, decoded.readings)
        assertEquals(entry.tags, decoded.tags)
        assertContentEquals(entry.payload, decoded.payload)
        validateEncoding(MaxLengthFixturesLabelData(1u, "abc"), MaxLengthFixturesLabelData.serializer(), byteArrayOf(1, 97, 98, 99, 0))
        validateEncoding(MaxLengthFixturesSamplesData(listOf(10, 12, 11)), MaxLengthFixturesSamplesData.serializer(), byteArrayOf(10, 0, 2, -1))
    }

    @Test
    fun refusesEncodingMoreThanTheBound() {
        val serializer = MaxLengthFixturesEntryData.serializer()
        assertEquals("name", refusesEncoding(entry.copy(name = "sensor two"), serializer).name)
        assertEquals("readings", refusesEncoding(entry.copy(readings = List(5) { 0u }), serializer).name)
        assertEquals("tags", refusesEncoding(entry.copy(tags = listOf(1, 2, 3, 4)), serializer).name)
        assertEquals("payload", refusesEncoding(entry.copy(payload = ByteArray(17)), serializer).name)
        assertEquals("samples", refusesEncoding(MaxLengthFixturesSamplesData(List(6) { it.toShort() }), MaxLengthFixturesSamplesData.serializer()).name)
        // The bound is on bytes: a two-byte character takes two of them.
        assertEquals("text", refusesEncoding(MaxLengthFixturesLabelData(1u, "éééé"), MaxLengthFixturesLabelData.serializer()).name)
    }

    @Test
    fun refusesDecodingMoreThanTheBound() {
        val serializer = MaxLengthFixturesEntryData.serializer()
        val longName = byteArrayOf(9, 115, 101, 110, 115, 111, 114, 32, 116, 119) + entryBytes.copyOfRange(7, entryBytes.size)
        assertEquals("name", refusesDecoding(longName, serializer).name)
        val manyReadings = entryBytes.copyOfRange(0, 7) + byteArrayOf(5, 1, 0, 2, 0, 3, 0, 4, 0, 5, 0) + entryBytes.copyOfRange(12, entryBytes.size)
        assertEquals("readings", refusesDecoding(manyReadings, serializer).name)
        val manyTags = entryBytes.copyOfRange(0, 12) + byteArrayOf(3, 4, 5, 6, 0, 5, 6, 7)
        assertEquals("tags", refusesDecoding(manyTags, serializer).name)
        assertEquals("payload", refusesDecoding(entryBytes + ByteArray(14), serializer).name)
        assertEquals("samples", refusesDecoding(byteArrayOf(10, 0, 1, 1, 1, 1, 1), MaxLengthFixturesSamplesData.serializer()).name)
        assertEquals("text", refusesDecoding(byteArrayOf(1, 97, 98, 99, 100, 101, 102, 103, 0), MaxLengthFixturesLabelData.serializer()).name)
    }
}

class BytesFormatMaxLengthTest : MaxLengthSuite(BytesFormatBackend.Factory)

class ViewMaxLengthTest : MaxLengthSuite(ViewBackend.Factory)
