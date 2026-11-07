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
package com.splendo.kaluga.bytes.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import com.tschuchort.compiletesting.SourceFile
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `@MaxLength`, a bound on a string's bytes or a collection's items that both DATA and VIEW refuse to cross. */
@OptIn(ExperimentalCompilerApi::class)
class MaxLengthTest {

    private val layouts = layoutSource(
        """
        @BytesLayout
        interface Bounded {
            @MaxLength(4) val name: String
            @MaxLength(3) val values: List<UShort>
            @MaxLength(2) @NullTerminated val tags: List<Byte>
            @MaxLength(5) @Unsized val rest: ByteArray
        }

        @BytesLayout
        interface Steps {
            @MaxLength(3) @DeltaCoded(Length.`8_BIT`) val samples: List<Short>
        }

        @BytesLayout
        interface Note {
            val id: Byte
            @MaxLength(6) @NullTerminated val text: String
        }
        """,
    )

    @Test
    fun `refuses what BytesFormat refuses`() {
        val check = SourceFile.kotlin(
            "Check.kt",
            """
            package test

            import com.splendo.kaluga.bytes.layout.MaxLengthExceeded
            import com.splendo.kaluga.bytes.serialization.BytesFormat
            import kotlinx.serialization.KSerializer

            fun check(): List<String> = buildList {
                fun <T> compare(name: String, serializer: KSerializer<T>, value: T, encode: (T) -> ByteArray, decode: (ByteArray) -> T): ByteArray {
                    val expected = BytesFormat.encodeToByteArray(serializer, value)
                    val encoded = encode(value)
                    if (!encoded.contentEquals(expected)) add("encode " + name + ": " + encoded.toList() + " != " + expected.toList())
                    val decoded = decode(expected)
                    if (BytesFormat.encodeToByteArray(serializer, decoded).toList() != expected.toList()) add("decode " + name + ": " + decoded)
                    return expected
                }
                fun <T> refused(name: String, serializer: KSerializer<T>, value: T, encode: (T) -> ByteArray, decode: (ByteArray) -> T, bytes: ByteArray) {
                    val format = runCatching { BytesFormat.encodeToByteArray(serializer, value) }.exceptionOrNull()
                    val view = runCatching { encode(value) }.exceptionOrNull()
                    if (format !is MaxLengthExceeded || view !is MaxLengthExceeded || format.message != view.message) add("encode " + name + ": " + format + " / " + view)
                    val formatDecode = runCatching { BytesFormat.decodeFromByteArray(serializer, bytes) }.exceptionOrNull()
                    val viewDecode = runCatching { decode(bytes) }.exceptionOrNull()
                    if (formatDecode !is MaxLengthExceeded || viewDecode !is MaxLengthExceeded || formatDecode.message != viewDecode.message) {
                        add("decode " + name + ": " + formatDecode + " / " + viewDecode)
                    }
                }

                val bounded = BoundedData("abcd", listOf(1u, 2u, 3u), listOf(1, 2), byteArrayOf(1, 2, 3, 4, 5))
                val boundedBytes = compare("bounded", BoundedData.serializer(), bounded, { BoundedView.encode(it).bytes }, { BoundedView.wrap(it).toData() })
                compare("empty", BoundedData.serializer(), BoundedData("", emptyList(), emptyList(), byteArrayOf()), { BoundedView.encode(it).bytes }, { BoundedView.wrap(it).toData() })
                val encodeBounded = { it: BoundedData -> BoundedView.encode(it).bytes }
                val decodeBounded = { it: ByteArray -> BoundedView.wrap(it).toData() }
                // A length prefix, a count, a terminator and the end of the value each bound the collection on the way in.
                refused("name", BoundedData.serializer(), bounded.copy(name = "abcde"), encodeBounded, decodeBounded, byteArrayOf(5, 97, 98, 99, 100, 101) + boundedBytes.copyOfRange(5, boundedBytes.size))
                refused("values", BoundedData.serializer(), bounded.copy(values = listOf(1u, 2u, 3u, 4u)), encodeBounded, decodeBounded, byteArrayOf(4, 97, 98, 99, 100, 4, 1, 0, 2, 0, 3, 0, 4, 0, 1, 2, 0, 1, 2, 3, 4, 5))
                refused("tags", BoundedData.serializer(), bounded.copy(tags = listOf(1, 2, 3)), encodeBounded, decodeBounded, byteArrayOf(4, 97, 98, 99, 100, 3, 1, 0, 2, 0, 3, 0, 1, 2, 3, 0, 1, 2, 3, 4, 5))
                refused("rest", BoundedData.serializer(), bounded.copy(rest = ByteArray(6)), encodeBounded, decodeBounded, boundedBytes + 6)
                // A multi-byte character counts its bytes, not its characters.
                refused("wide", BoundedData.serializer(), bounded.copy(name = "ééé"), encodeBounded, decodeBounded, byteArrayOf(6, -61, -87, -61, -87, -61, -87) + boundedBytes.copyOfRange(5, boundedBytes.size))

                val steps = StepsData(listOf(100, 101, 103))
                val stepsBytes = compare("steps", StepsData.serializer(), steps, { StepsView.encode(it).bytes }, { StepsView.wrap(it).toData() })
                refused("steps", StepsData.serializer(), StepsData(listOf(1, 2, 3, 4)), { StepsView.encode(it).bytes }, { StepsView.wrap(it).toData() }, stepsBytes + 1)

                val note = NoteData(7, "note")
                val noteBytes = compare("note", NoteData.serializer(), note, { NoteView.encode(it).bytes }, { NoteView.wrap(it).toData() })
                refused("note", NoteData.serializer(), NoteData(7, "lengthy"), { NoteView.encode(it).bytes }, { NoteView.wrap(it).toData() }, byteArrayOf(7, 108, 101, 110, 103, 116, 104, 121, 0))
                if (runCatching { NoteView(7, "lengthy") }.exceptionOrNull() !is MaxLengthExceeded) add("note invoke")
                if (noteBytes.size != 6) add("note bytes " + noteBytes.toList())
            }
            """.trimIndent(),
        )
        val compilation = BytesCompilation(layouts, check, generate = "DATA,VIEW")

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        assertEquals(emptyList(), compilation.generatedWarnings)
        val problems = compilation.result.classLoader.loadClass("test.CheckKt").getMethod("check").invoke(null) as List<*>
        assertEquals(emptyList<Any?>(), problems)
    }

    @Test
    fun `compiles a bound to the layout BytesFormat compiles`() {
        val parity = SourceFile.kotlin(
            "Parity.kt",
            """
            @file:OptIn(com.splendo.kaluga.bytes.layout.InternalBytesApi::class)

            package test

            import com.splendo.kaluga.bytes.serialization.layoutDumpOf

            fun check(): List<String> = GeneratedBytesLayouts.dataLayouts.mapNotNull { (serializer, dump) ->
                val runtime = layoutDumpOf(serializer.descriptor)
                if (runtime == dump) null else serializer.descriptor.serialName + ":\n" + dump + "--\n" + runtime
            }
            """.trimIndent(),
        )
        val compilation = BytesCompilation(layouts, parity)

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        val data = compilation.generatedFile("BoundedData.kt")
        assertContains(data, "name: string(UTF_8 prefix8 max=4)")
        assertContains(data, "values: list(count(8) max=3)")
        assertContains(data, "rest: list(unmarked max=5)")
        val problems = compilation.result.classLoader.loadClass("test.ParityKt").getMethod("check").invoke(null) as List<*>
        assertEquals(emptyList<Any?>(), problems)
    }

    @Test
    fun `rejects a bound that cannot apply`() {
        val cases = listOf(
            """
            @BytesLayout
            interface Number {
                @MaxLength(3) val value: Int
            }
            """ to "@MaxLength only applies to a String or a collection, but 'value' is kotlin.Int",
            """
            @BytesLayout
            interface Negative {
                @MaxLength(-1) val values: List<Byte>
            }
            """ to "@MaxLength of 'values' must not be negative",
            """
            @BytesLayout
            interface Counted {
                @MaxLength(3) @Count(2) val values: List<Byte>
            }
            """ to "@Count(2) already fixes where a collection ends, so it cannot be combined with @MaxLength",
            """
            @BytesLayout
            interface Fixed {
                @MaxLength(3) @Size(Length.`16_BIT`) val text: String
            }
            """ to "@Size already fixes the length of a String, so it cannot be combined with @MaxLength(3)",
        )
        cases.forEach { (source, message) ->
            listOf("DATA", "VIEW").forEach { generate ->
                val compilation = BytesCompilation(layoutSource(source), generate = generate)
                assertTrue(compilation.kspErrors.any { message in it }, "$generate: " + compilation.result.messages)
            }
        }
    }
}
