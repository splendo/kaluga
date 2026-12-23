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

import com.splendo.kaluga.base.test.testRunBlocking
import com.splendo.kaluga.bytes.layout.ByteArrayEndedBeforeSerializationCompleted
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.serializer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

class BytesResultFlowTest {

    private val valid = BytesFormat.encodeToByteArray(Int.serializer(), 7)
    private val tooShortForAnInt = byteArrayOf(0x01, 0x02)

    private fun results(): Flow<BytesResult<Int>> = flowOf(valid, tooShortForAnInt, valid).map { BytesFormat.safeDecode(Int.serializer(), it) }

    @Test
    fun testValueOrElse() = testRunBlocking {
        assertContentEquals(listOf(7, -2, 7), results().valueOrElse { bytes -> -bytes.size }.toList())
    }

    @Test
    fun testValueOrDefault() = testRunBlocking {
        assertContentEquals(listOf(7, 0, 7), results().valueOrDefault(0).toList())
    }

    @Test
    fun testValueOrNull() = testRunBlocking {
        assertContentEquals(listOf(7, null, 7), results().valueOrNull().toList())
    }

    @Test
    fun testValues() = testRunBlocking {
        assertContentEquals(listOf(7, 7), results().values().toList())
    }

    @Test
    fun testOnInvalid() = testRunBlocking {
        val rejected = mutableListOf<ByteArray>()
        val emitted = results().onInvalid { bytes, _ -> rejected += bytes }.toList()

        assertEquals(1, rejected.size)
        assertContentEquals(tooShortForAnInt, rejected.single())
        assertEquals(3, emitted.size)
        assertEquals(1, emitted.count { it is BytesResult.Invalid })
    }

    @Test
    fun testOnInvalidReceivesTheRejectingException() = testRunBlocking {
        val errors = mutableListOf<SerializationException>()
        val emitted = results().onInvalid { _, error -> errors += error }.values().toList()

        assertIs<ByteArrayEndedBeforeSerializationCompleted>(errors.single())
        assertContentEquals(listOf(7, 7), emitted)
    }
}
