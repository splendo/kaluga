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
import java.io.File

/**
 * Decodes values by a `kaluga-bytes-layout` schema, the format `python/bytes-layouts.json` is exported in, covering what
 * `python/bytes_layout.py` covers. A structure decodes to a map of its fields, a sealed value to the same with its option's
 * name under `type`, a whole number to a [Long] and a byte list to a [ByteArray]. Anything else in the schema fails when
 * it is read, rather than misreading a message later.
 */
class LayoutSchema(document: Map<*, *>) {

    class UnsupportedLayout(message: String) : IllegalArgumentException(message)

    class LayoutError(message: String) : IllegalArgumentException(message)

    private val layouts: Map<*, *>
    private val definitions: Map<*, *>

    init {
        if (document["format"] != FORMAT || (document["version"] as? Number)?.toInt() != VERSION) {
            throw UnsupportedLayout("not a $FORMAT schema of version $VERSION")
        }
        layouts = document["layouts"] as Map<*, *>
        definitions = document["definitions"] as? Map<*, *> ?: emptyMap<String, Any>()
        (layouts + definitions).forEach { (name, root) -> validateRoot(root as Map<*, *>, name.toString()) }
    }

    fun decode(layout: String, data: ByteArray): Map<String, Any> {
        val root = root(layouts[layout] as? Map<*, *> ?: throw LayoutError("no layout $layout"))
        val (value, end) = decode(root.type, root.order, data, 0, data.size, layout, null)
        if (end != data.size) throw LayoutError("$layout: ${data.size - end} bytes left after the value")
        @Suppress("UNCHECKED_CAST")
        return value as Map<String, Any>
    }

    private val Map<*, *>.type get() = this["type"] as Map<*, *>
    private val Map<*, *>.order get() = this["order"] as? String ?: "lsb"

    private fun root(root: Map<*, *>): Map<*, *> = root["definition"]?.let { root(definitions[it] as Map<*, *>) } ?: root

    private fun validateRoot(root: Map<*, *>, where: String) {
        check(root, ROOT_KEYS, where)
        if (root.order !in setOf("lsb", "msb")) throw UnsupportedLayout("$where: order ${root.order}")
        (root["type"] as? Map<*, *>)?.let { validateType(it, where) }
    }

    private fun validateType(node: Map<*, *>, where: String) {
        val kind = node["kind"]
        val keys = TYPE_KEYS[kind] ?: throw UnsupportedLayout("$where: kind $kind")
        check(node, keys, "$where ($kind)")
        when (kind) {
            "struct" -> (node["fields"] as List<*>).forEach {
                val field = it as Map<*, *>
                check(field, FIELD_KEYS, "$where.${field["name"]}")
                (field["type"] as? Map<*, *>)?.let { type -> validateType(type, "$where.${field["name"]}") }
            }

            "sealed" -> {
                (node["options"] as List<*>).forEach {
                    val option = it as Map<*, *>
                    check(option, OPTION_KEYS, "$where.${option["name"]}")
                    validateType(option.type, "$where.${option["name"]}")
                }
                (node["discriminators"] as Map<*, *>).forEach { (name, discriminator) ->
                    if (discriminator.toString().length != 2) throw UnsupportedLayout("$where.$name: discriminator $discriminator")
                }
            }

            "natural", "discriminator" -> {
                val lengths = node["lengths"] as List<*>
                if (lengths.size != 1 || (lengths.single() as Number).toInt() % 8 != 0) throw UnsupportedLayout("$where: lengths $lengths")
            }

            "list" -> {
                val item = node["item"] as Map<*, *>
                check(item, FIELD_KEYS, "$where item")
                if (node["marking"] != mapOf("kind" to "unmarked") || item["type"] != mapOf("kind" to "natural", "lengths" to listOf(8))) {
                    throw UnsupportedLayout("$where: only a list of unsigned bytes to the end of the value")
                }
            }
        }
    }

    private fun check(node: Map<*, *>, allowed: Set<String>, where: String) {
        val unknown = node.keys.map { it.toString() } - allowed
        if (unknown.isNotEmpty()) throw UnsupportedLayout("$where: ${unknown.sorted()}")
    }

    private fun decode(node: Map<*, *>, order: String, data: ByteArray, start: Int, end: Int, where: String, discriminator: Int?): Pair<Any, Int> = when (node["kind"]) {
        "struct" -> {
            var position = start
            val value = linkedMapOf<String, Any>()
            (node["fields"] as List<*>).forEach {
                val field = it as Map<*, *>
                val name = field["name"].toString()
                val (type, fieldOrder) = field["definition"]?.let { definition ->
                    val root = definitions[definition] as Map<*, *>
                    root.type to (root["order"] as? String ?: order)
                } ?: (field.type to (field["order"] as? String ?: order))
                if (type["kind"] == "discriminator") {
                    value[name] = checkNotNull(discriminator).toLong()
                } else {
                    val (fieldValue, next) = decode(type, fieldOrder, data, position, end, "$where.$name", null)
                    value[name] = fieldValue
                    position = next
                }
            }
            value to position
        }

        "sealed" -> {
            if (start >= end) throw LayoutError("$where: no discriminator")
            val code = "%02x".format(data[start].toInt() and 0xFF)
            val name = (node["discriminators"] as Map<*, *>).entries.firstOrNull { it.value == code }?.key?.toString()
                ?: node["fallback"]?.toString()
                ?: throw LayoutError("$where: unknown discriminator $code")
            val option = (node["options"] as List<*>).map { it as Map<*, *> }.firstOrNull { it["name"] == name } ?: throw LayoutError("$where: no option $name")
            val (fields, next) = decode(option.type, order, data, start + 1, end, "$where.$name", data[start].toInt() and 0xFF)
            (linkedMapOf<String, Any>("type" to name) + fields as Map<*, *>).mapKeys { it.key.toString() } to next
        }

        "natural" -> {
            val width = (node["lengths"] as List<*>).single().let { (it as Number).toInt() / 8 }
            if (start + width > end) throw LayoutError("$where: ends after ${end - start} of $width bytes")
            val bytes = (start until start + width).map { data[it].toLong() and 0xFF }.let { if (order == "lsb") it.asReversed() else it }
            var number = bytes.fold(0L) { acc, byte -> (acc shl 8) or byte }
            if (node["signed"] == true && width < Long.SIZE_BYTES && number and (1L shl (width * 8 - 1)) != 0L) number -= 1L shl (width * 8)
            number to start + width
        }

        "list" -> data.copyOfRange(start, end) to end

        else -> throw UnsupportedLayout("$where: kind ${node["kind"]}")
    }

    companion object {
        private const val FORMAT = "kaluga-bytes-layout"
        private const val VERSION = 2
        private val ROOT_KEYS = setOf("doc", "order", "type", "definition")
        private val FIELD_KEYS = setOf("name", "doc", "order", "type", "definition")
        private val OPTION_KEYS = setOf("name", "doc", "type")
        private val TYPE_KEYS = mapOf(
            "struct" to setOf("kind", "fields"),
            "sealed" to setOf("kind", "discriminators", "options", "fallback"),
            "natural" to setOf("kind", "lengths", "signed"),
            "discriminator" to setOf("kind", "lengths"),
            "list" to setOf("kind", "marking", "item"),
        )

        fun load(file: File) = LayoutSchema(JsonSlurper().parse(file) as Map<*, *>)
    }
}
