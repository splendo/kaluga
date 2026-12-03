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

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonContentPolymorphicSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject

/**
 * A top-level layout of a [Schema]: a [Definition] written in place, or a [DefinitionReference] to one of its
 * definitions.
 */
@Serializable(with = LayoutSerializer::class)
sealed interface Layout

/**
 * A type and how it sits in its bytes, written once: one of [Schema.definitions], or a top-level layout written in
 * place.
 *
 * @property doc the documentation of the type.
 * @property order the byte order of the type, absent for a type of at most one byte.
 * @property valueOrder the byte order of the values inside the type, where it differs from [order].
 * @property frame what wraps the bytes of the type.
 * @property type the type.
 */
@Serializable
data class Definition(val doc: String? = null, val order: Order? = null, @SerialName("value_order") val valueOrder: Order? = null, val frame: Frame? = null, val type: Type) :
    Layout

/**
 * A top-level layout written as the definition it is also nested as.
 *
 * @property definition the name of the definition in [Schema.definitions].
 */
@Serializable
data class DefinitionReference(val definition: String) : Layout

/**
 * A field of a structure, an item or key or value of a collection, or an option of a sealed or open type: how it sits
 * in its holder, then either its [type] in place or the [definition] it refers to.
 *
 * @property name the name of the field; an item, key or value is named by its position.
 * @property doc the documentation of the field.
 * @property index the position of the field among the fields of its holder, where it differs from its place in the list.
 * @property bits the first bit and the width of the field in the flag header, where it is held there.
 * @property order the byte order of the field, where it differs from the values around it.
 * @property valueOrder the byte order of the values inside the field, where it differs from [order].
 * @property nullable whether the field may be absent.
 * @property presentWhen the flag header bits that, all set, mark the field as present.
 * @property trailing whether the field may be cut off at the end of its holder.
 * @property reserved the bytes reserved before and after the field.
 * @property maxLength the most items or characters the field holds.
 * @property definition the name of the definition in [Schema.definitions] that is the type of the field, or null where
 * [type] is set.
 * @property frame what wraps the bytes of the field, where [type] is set.
 * @property type the type of the field, or null where [definition] is set.
 */
@Serializable
data class Field(
    val name: String,
    val doc: String? = null,
    val index: Int? = null,
    val bits: List<Int>? = null,
    val order: Order? = null,
    @SerialName("value_order") val valueOrder: Order? = null,
    val nullable: Boolean = false,
    @SerialName("present_when") val presentWhen: List<Int> = emptyList(),
    val trailing: Boolean = false,
    val reserved: List<Int>? = null,
    @SerialName("max_length") val maxLength: Int? = null,
    val definition: String? = null,
    val frame: Frame? = null,
    val type: Type? = null,
) {
    init {
        require((definition == null) != (type == null)) { "Field '$name' needs either a definition or a type" }
        require(definition == null || frame == null) { "Field '$name' refers to a definition, which carries its own frame" }
        require(bits == null || bits.size == 2) { "The bits of field '$name' are its first bit and its width" }
        require(reserved == null || reserved.size == 2) { "The reserved bytes of field '$name' are those before and after it" }
    }
}

/** The byte order of a [Definition] or [Field]. */
@Serializable
enum class Order {
    @SerialName("lsb")
    LEAST_SIGNIFICANT_FIRST,

    @SerialName("msb")
    MOST_SIGNIFICANT_FIRST,
}

// A reference is the one layout that names a definition, and a definition never has a key of that name.
internal object LayoutSerializer : JsonContentPolymorphicSerializer<Layout>(Layout::class) {
    override fun selectDeserializer(element: JsonElement): DeserializationStrategy<Layout> =
        if ("definition" in element.jsonObject) DefinitionReference.serializer() else Definition.serializer()
}
