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

package com.splendo.kaluga.bluetooth.fixtures.scenarios

import groovy.json.JsonSlurper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LayoutSchemaTest {

    private val schema = LayoutSchema.load(File("../python/bytes-layouts.json"))

    @Test
    fun decodesEveryVectorOfTheControlProtocols() {
        val vectors = ((JsonSlurper().parse(File("../python/bytes-layouts-vectors.json")) as Map<*, *>)["vectors"] as List<*>).map { it as Map<*, *> }
        assertTrue(vectors.any { it["layout"] == "Command" })
        vectors.forEach { vector ->
            val bytes = vector["hex"].toString().hexBytes()
            val decoded = schema.decode(vector["layout"].toString(), bytes)
            assertEquals(vector["name"].toString(), normalized(vector["value"]), normalized(decoded))
        }
    }

    @Test
    fun rejectsWhatItDoesNotRead() {
        assertThrows(LayoutSchema.LayoutError::class.java) { schema.decode("Command", byteArrayOf(0x01, 0x20)) }
        assertThrows(LayoutSchema.LayoutError::class.java) { schema.decode("Command", byteArrayOf(0x00, 0x00)) }
        val unknownKind = mapOf("format" to "kaluga-bytes-layout", "version" to 2, "layouts" to mapOf("X" to mapOf("type" to mapOf("kind" to "float"))))
        assertThrows(LayoutSchema.UnsupportedLayout::class.java) { LayoutSchema(unknownKind) }
    }

    // The vectors write byte lists as spaced hex and numbers as JSON numbers.
    private fun normalized(value: Any?): Any? = when (value) {
        is Map<*, *> -> value.entries.associate { it.key.toString() to normalized(it.value) }
        is ByteArray -> value.joinToString(" ") { "%02x".format(it) }
        is Number -> value.toLong()
        else -> value
    }

    private fun String.hexBytes() = split(' ').filter { it.isNotEmpty() }.map { it.toInt(16).toByte() }.toByteArray()
}
