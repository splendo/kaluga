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

package com.splendo.kaluga.bytes.schema

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class SchemaTest {

    @Test
    fun readingAndWritingGivesTheSameText() {
        assertEquals(validationSchema, Schema.read(validationSchema).write())
    }

    @Test
    fun readsTheModel() {
        val schema = Schema.read(validationSchema)

        assertEquals(Schema.FORMAT, schema.format)
        assertEquals(Schema.VERSION, schema.version)
        assertEquals(Definition(type = Type.Natural(lengths = listOf(8))), schema.definitions["u8"])
        val connection = assertIs<Definition>(schema.layouts["OpenEnumFixtures.Connection"])
        val fields = assertIs<Type.Structure>(connection.type).fields
        assertEquals("OpenEnumFixtures.Profile", fields.single { it.name == "profile" }.definition)
        assertIs<DefinitionReference>(schema.layouts.values.first { it is DefinitionReference })
    }

    @Test
    fun writesNothingForNullOrDefaultValues() {
        val schema = Schema(
            source = "test",
            layouts = mapOf(
                "Plain" to Definition(type = Type.Structure(fields = listOf(Field(name = "id", type = Type.Natural(lengths = listOf(8)))))),
                "Nested" to DefinitionReference("Nested"),
            ),
            definitions = mapOf("Nested" to Definition(order = Order.MOST_SIGNIFICANT_FIRST, type = Type.Bool)),
        )

        assertEquals(
            """
            {
              "format": "kaluga-bytes-layout",
              "version": 2,
              "source": "test",
              "layouts": {
                "Plain": {
                  "type": {
                    "kind": "struct",
                    "fields": [
                      { "name": "id", "type": { "kind": "natural", "lengths": [8] } }
                    ]
                  }
                },
                "Nested": { "definition": "Nested" }
              },
              "definitions": { "Nested": { "order": "msb", "type": { "kind": "bool" } } }
            }
            """.trimIndent() + "\n",
            schema.write(),
        )
    }

    @Test
    fun rejectsAnUnknownKey() {
        val error = assertFailsWith<IllegalArgumentException> {
            Schema.read(document("""{ "name": "id", "width": 8, "type": { "kind": "natural", "lengths": [8] } }"""))
        }
        assertContains(error.message.orEmpty(), "width")
    }

    @Test
    fun rejectsAnUnknownKeyOfAType() {
        assertFailsWith<IllegalArgumentException> {
            Schema.read(document("""{ "name": "id", "type": { "kind": "natural", "lengths": [8], "endian": "big" } }"""))
        }
        assertFailsWith<IllegalArgumentException> {
            Schema.read(document("""{ "name": "id", "type": { "kind": "bool", "endian": "big" } }"""))
        }
    }

    @Test
    fun rejectsAnUnknownKind() {
        val error = assertFailsWith<IllegalArgumentException> {
            Schema.read(document("""{ "name": "id", "type": { "kind": "float", "lengths": [32] } }"""))
        }
        assertContains(error.message.orEmpty(), "float")
    }

    @Test
    fun rejectsAnUnknownMarking() {
        assertFailsWith<IllegalArgumentException> {
            Schema.read(document("""{ "name": "id", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "fixed_count", "count": 2 } } }"""))
        }
    }

    @Test
    fun rejectsAnotherFormatOrVersion() {
        val valid = document("""{ "name": "id", "type": { "kind": "bool" } }""")
        Schema.read(valid)
        assertFailsWith<IllegalArgumentException> { Schema.read(valid.replace("\"kaluga-bytes-layout\"", "\"other\"")) }
        assertFailsWith<IllegalArgumentException> { Schema.read(valid.replace("\"version\": 2", "\"version\": 1")) }
        assertFailsWith<IllegalArgumentException> { Schema.read(valid.replace("\"version\": 2,", "")) }
    }

    @Test
    fun rejectsAFieldWithBothOrNeitherOfDefinitionAndType() {
        assertFailsWith<IllegalArgumentException> { Schema.read(document("""{ "name": "id", "definition": "u8", "type": { "kind": "bool" } }""")) }
        assertFailsWith<IllegalArgumentException> { Schema.read(document("""{ "name": "id" }""")) }
    }

    private fun document(field: String) =
        """
        {
          "format": "kaluga-bytes-layout",
          "version": 2,
          "source": "test",
          "layouts": { "Plain": { "type": { "kind": "struct", "fields": [$field] } } },
          "definitions": { "u8": { "type": { "kind": "natural", "lengths": [8] } } }
        }
        """.trimIndent()
}
