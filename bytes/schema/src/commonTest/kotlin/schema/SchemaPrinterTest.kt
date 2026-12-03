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

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class SchemaPrinterTest {

    @Test
    fun writesAnArrayOfScalarsOnOneLine() {
        assertEquals("[8, 16, 32]", print("[8, 16, 32]"))
        assertEquals("[\"aa\", true, 1.5]", print("[\"aa\", true, 1.5]"))
        assertEquals("[]", print("[]"))
    }

    @Test
    fun writesAnArrayOfObjectsOrArraysOneItemPerLine() {
        assertEquals("[\n  { \"a\": 1 },\n  [1, 2]\n]", print("[{ \"a\": 1 }, [1, 2]]"))
    }

    @Test
    fun writesAnObjectThatFitsOnOneLine() {
        assertEquals("{ \"kind\": \"natural\", \"lengths\": [8] }", print("{ \"kind\": \"natural\", \"lengths\": [8] }"))
        assertEquals("{ \"type\": { \"kind\": \"bool\" } }", print("{ \"type\": { \"kind\": \"bool\" } }"))
        assertEquals("{}", print("{}"))
    }

    @Test
    fun breaksAnObjectWiderThanTheLine() {
        val fits = JsonObject(mapOf("doc" to JsonPrimitive("x".repeat(SchemaPrinter.INLINE_WIDTH - "{ \"doc\": \"\" }".length))))
        val wider = JsonObject(mapOf("doc" to JsonPrimitive("x".repeat(SchemaPrinter.INLINE_WIDTH + 1 - "{ \"doc\": \"\" }".length))))

        assertEquals(SchemaPrinter.INLINE_WIDTH, SchemaPrinter.print(fits).length)
        assertEquals("{\n  \"doc\": \"${"x".repeat(SchemaPrinter.INLINE_WIDTH + 1 - "{ \"doc\": \"\" }".length)}\"\n}", SchemaPrinter.print(wider))
    }

    @Test
    fun breaksAnObjectHoldingAListOfObjectsHoweverShort() {
        assertEquals(
            "{\n  \"type\": {\n    \"fields\": [\n      { \"name\": \"a\" }\n    ]\n  }\n}",
            print("{ \"type\": { \"fields\": [{ \"name\": \"a\" }] } }"),
        )
    }

    @Test
    fun measuresTheLineOfAnObjectWithoutItsIndentation() {
        val inner = "{ \"doc\": \"${"x".repeat(SchemaPrinter.INLINE_WIDTH - "{ \"doc\": \"\" }".length)}\" }"
        val printed = SchemaPrinter.print(JsonArray(listOf(JsonArray(listOf(Json.parseToJsonElement(inner))))))

        assertEquals("[\n  [\n    $inner\n  ]\n]", printed)
    }

    @Test
    fun escapesStrings() {
        assertEquals("\"a\\\"b\\\\c\\nd\\re\\tf\\u0001\"", SchemaPrinter.print(JsonPrimitive("a\"b\\c\nd\re\tf\u0001")))
    }

    @Test
    fun spellsADecimalAsTheJvmDoes() {
        assertEquals("0.0", 0.0.toDecimalText())
        assertEquals("-0.0", (-0.0).toDecimalText())
        assertEquals("100.0", 100.0.toDecimalText())
        assertEquals("-40.0", (-40.0).toDecimalText())
        assertEquals("0.5", 0.5.toDecimalText())
        assertEquals("123.45", 123.45.toDecimalText())
        assertEquals("0.001", 0.001.toDecimalText())
        assertEquals("1.0E-4", 0.0001.toDecimalText())
        assertEquals("1.5E-7", 1.5e-7.toDecimalText())
        assertEquals("9999999.0", 9999999.0.toDecimalText())
        assertEquals("1.0E7", 1e7.toDecimalText())
        assertEquals("-2.5E8", (-2.5e8).toDecimalText())
    }

    private fun print(json: String): String = SchemaPrinter.print(Json.parseToJsonElement(json))
}
