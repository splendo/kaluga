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

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonUnquotedLiteral

/**
 * Prints a schema as a hand-written one reads: two spaces per level, an array of scalars on one line, and an object
 * on one line where it fits [INLINE_WIDTH] and holds no list of objects or arrays. Keys keep their order.
 */
internal object SchemaPrinter {

    const val INLINE_WIDTH = 160

    fun print(element: JsonElement): String = buildString { write(element, 0) }

    private fun StringBuilder.write(element: JsonElement, depth: Int) {
        when (element) {
            is JsonPrimitive -> append(if (element.isString) element.content.quoted() else element.content)

            is JsonArray -> if (element.isEmpty()) {
                append("[]")
            } else if (element.all { it is JsonPrimitive }) {
                element.forEachIndexed { index, item ->
                    append(if (index == 0) "[" else ", ")
                    write(item, depth)
                }
                append(']')
            } else {
                element.forEachIndexed { index, item ->
                    append(if (index == 0) "[\n" else ",\n")
                    indent(depth + 1)
                    write(item, depth + 1)
                }
                append('\n')
                indent(depth)
                append(']')
            }

            is JsonObject -> {
                val inline = element.inline()
                if (inline != null) {
                    append(inline)
                } else {
                    element.entries.forEachIndexed { index, (key, value) ->
                        append(if (index == 0) "{\n" else ",\n")
                        indent(depth + 1)
                        append(key.quoted()).append(": ")
                        write(value, depth + 1)
                    }
                    append('\n')
                    indent(depth)
                    append('}')
                }
            }
        }
    }

    private fun JsonObject.inline(): String? {
        if (isEmpty()) return "{}"
        if (holdsObjectList()) return null
        val line = buildString {
            entries.forEachIndexed { index, (key, value) ->
                append(if (index == 0) "{ " else ", ")
                append(key.quoted()).append(": ")
                write(value, 0)
            }
            append(" }")
        }
        return line.takeIf { it.length <= INLINE_WIDTH }
    }

    private fun JsonElement.holdsObjectList(): Boolean = when (this) {
        is JsonArray -> any { it !is JsonPrimitive }
        is JsonObject -> values.any { it.holdsObjectList() }
        else -> false
    }

    private fun StringBuilder.indent(depth: Int) = repeat(depth) { append("  ") }

    private fun String.quoted(): String = buildString {
        append('"')
        this@quoted.forEach { char ->
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char < ' ') append("\\u").append(char.code.toString(16).padStart(4, '0')) else append(char)
            }
        }
        append('"')
    }
}

/**
 * A [Double] spelled as the JVM spells it, `100.0` and `1.0E-4`, on every platform: JavaScript would write the first
 * as `100`, so a schema read and written there would not be the text it was read from.
 */
@OptIn(ExperimentalSerializationApi::class)
internal object DecimalSerializer : KSerializer<Double> {

    override val descriptor = PrimitiveSerialDescriptor("com.splendo.kaluga.bytes.schema.Decimal", PrimitiveKind.DOUBLE)

    override fun serialize(encoder: Encoder, value: Double) {
        if (encoder is JsonEncoder) encoder.encodeJsonElement(JsonUnquotedLiteral(value.toDecimalText())) else encoder.encodeDouble(value)
    }

    override fun deserialize(decoder: Decoder): Double = decoder.decodeDouble()
}

internal fun Double.toDecimalText(): String {
    if (!isFinite()) return toString()
    if (this == 0.0) return if (1.0 / this < 0) "-0.0" else "0.0"
    val text = toString()
    val negative = text.startsWith('-')
    val unsigned = text.removePrefix("-")
    val mantissa = unsigned.substringBefore('e').substringBefore('E')
    val exponent = unsigned.substring(mantissa.length).drop(1).removePrefix("+").ifEmpty { "0" }.toInt()
    val whole = mantissa.substringBefore('.')
    val allDigits = whole + mantissa.substringAfter('.', "")
    val significant = allDigits.trimStart('0')
    // The value is 0.significant times ten to the power of point.
    val point = whole.length + exponent - (allDigits.length - significant.length)
    val digits = significant.trimEnd('0')
    val body = if (point in -2..7) {
        when {
            point <= 0 -> "0." + "0".repeat(-point) + digits
            digits.length <= point -> digits + "0".repeat(point - digits.length) + ".0"
            else -> digits.substring(0, point) + "." + digits.substring(point)
        }
    } else {
        digits.first() + "." + digits.drop(1).ifEmpty { "0" } + "E" + (point - 1)
    }
    return if (negative) "-$body" else body
}
