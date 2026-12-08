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

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

/**
 * A `kaluga-bytes-layout` document: the byte layouts of a module, and the definitions they share.
 *
 * Read one with [read], write one with [write]. Reading is strict: a key or `kind` the format does not define, or a
 * document of another format or version, fails.
 *
 * @property format the name of the format, always [FORMAT].
 * @property version the version of the format, always [VERSION].
 * @property source what the layouts were exported from, for a reader to show.
 * @property layouts the top-level layouts by name, each written in place or referring to a definition.
 * @property definitions the types written once and referred to by name, in the order they were met.
 */
@Serializable
data class Schema(val format: String, val version: Int, val source: String, val layouts: Map<String, Layout>, val definitions: Map<String, Definition>) {

    /** A document of this format and version. */
    constructor(source: String, layouts: Map<String, Layout>, definitions: Map<String, Definition>) : this(FORMAT, VERSION, source, layouts, definitions)

    init {
        require(format == FORMAT) { "Not a $FORMAT document: $format" }
        require(version == VERSION) { "Unsupported $FORMAT version $version, expected $VERSION" }
    }

    /** This document as the text of a schema file, ending in a line break. */
    fun write(): String = SchemaPrinter.print(json.encodeToJsonElement(serializer(), this)) + "\n"

    companion object {
        /** The name of the format, the value of every document's `format`. */
        const val FORMAT = "kaluga-bytes-layout"

        /** The version of the format this model describes. */
        const val VERSION = 2

        /**
         * The document [text] holds.
         *
         * @throws IllegalArgumentException if [text] is not a document of this format and version, or holds a key or
         * `kind` the format does not define.
         */
        fun read(text: String): Schema = json.decodeFromString(serializer(), text)

        private val json = Json {
            classDiscriminator = "kind"
            explicitNulls = false
            serializersModule = SerializersModule {
                polymorphic(Layout::class) {
                    subclass(Definition::class)
                    subclass(DefinitionReference::class)
                }
            }
        }
    }
}
