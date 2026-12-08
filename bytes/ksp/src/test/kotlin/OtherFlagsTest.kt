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

/** `@OtherFlags`, the flag header bits no other property claims; DATA and VIEW keep them as `BytesFormat` does. */
@OptIn(ExperimentalCompilerApi::class)
class OtherFlagsTest {

    private val layouts = layoutSource(
        """
        /** How a reading was taken. */
        @BytesLayout
        interface Options {
            /** The reading is in kelvin. */
            @FlagIndex(0) val kelvin: Boolean
            @FlagIndex(3) val calibrated: Boolean
            /** The bits a later version sets. */
            @OtherFlags val other: UByte
        }

        @BytesLayout
        interface WideOptions {
            @FlagIndex(9) val high: Boolean
            @OtherFlags val other: UShort
        }

        @BytesLayout
        interface Reading {
            val options: Options
            val value: Short
            val wide: WideOptions
            val history: List<Options>
        }

        @BytesLayout
        interface Mixed {
            @FlagIndex(0) val active: Boolean
            val note: UByte?
            @FlagIndex(2) @Size(Length.`8_BIT`) @Size(Length.`16_BIT`) val level: Int
            @FlagIndex(3) @FlagWidth(2) val mode: UByte
            @OtherFlags val other: UShort
            @FlagIndex(8) @LengthPrefix val items: List<UByte>
            val tail: UByte
        }

        @BytesLayout
        sealed interface Instruction {
            @BytesLayout
            @SerializedByteValue(0x01)
            interface Configure : Instruction {
                val options: Options
                val level: UByte
            }

            @BytesLayout
            @SerializedByteValue(0x02)
            interface Toggle : Instruction {
                @FlagIndex(1) val on: Boolean
                @OtherFlags val other: UByte
            }
        }

        @BytesLayout
        interface Directive {
            val instruction: Instruction
        }
        """,
    )

    @Test
    fun `keeps the bits nothing claims`() {
        val check = SourceFile.kotlin(
            "Check.kt",
            """
            package test

            import com.splendo.kaluga.bytes.layout.ClaimedFlagBitsSet
            import com.splendo.kaluga.bytes.serialization.BytesFormat
            import kotlinx.serialization.KSerializer

            fun check(): List<String> = buildList {
                fun <T> compare(name: String, serializer: KSerializer<T>, value: T, encode: (T) -> ByteArray, decode: (ByteArray) -> T, expected: ByteArray) {
                    val format = BytesFormat.encodeToByteArray(serializer, value)
                    if (!format.contentEquals(expected)) add("format " + name + ": " + format.toList() + " != " + expected.toList())
                    val encoded = encode(value)
                    if (!encoded.contentEquals(expected)) add("encode " + name + ": " + encoded.toList() + " != " + expected.toList())
                    val decoded = decode(expected)
                    if (decoded != value) add("decode " + name + ": " + decoded + " != " + value)
                    if (BytesFormat.decodeFromByteArray(serializer, expected) != value) add("format decode " + name)
                }
                compare(
                    "word",
                    OptionsData.serializer(),
                    OptionsData(kelvin = true, calibrated = true, other = 0x60u),
                    { OptionsView.encode(it).bytes },
                    { OptionsView.wrap(it).toData() },
                    byteArrayOf(0x69),
                )
                compare(
                    "nested",
                    ReadingData.serializer(),
                    ReadingData(OptionsData(true, false, 0xF0u), 7, WideOptionsData(true, 0x8001u), listOf(OptionsData(false, true, 0x80u))),
                    { ReadingView.encode(it).bytes },
                    { ReadingView.wrap(it).toData() },
                    byteArrayOf(-15, 7, 0, 1, -126, 1, -120),
                )
                compare(
                    "mixed",
                    MixedData.serializer(),
                    MixedData(active = true, note = 0x11u, level = 0x1234, mode = 2u, other = 0x00E0u, items = listOf(1u, 2u), tail = 0x7Fu),
                    { MixedView.encode(it).bytes },
                    { MixedView.wrap(it).toData() },
                    byteArrayOf(-9, 2, 0x11, 0x34, 0x12, 1, 2, 0x7F),
                )
                compare(
                    "option",
                    DirectiveData.serializer(),
                    DirectiveData(InstructionConfigureData(OptionsData(true, false, 0x40u), 5u)),
                    { DirectiveView.encode(it).bytes },
                    { DirectiveView.wrap(it).toData() },
                    byteArrayOf(1, 0x41, 5),
                )
                compare(
                    "option bits",
                    DirectiveData.serializer(),
                    DirectiveData(InstructionToggleData(true, 0xF0u)),
                    { DirectiveView.encode(it).bytes },
                    { DirectiveView.wrap(it).toData() },
                    byteArrayOf(2, -14),
                )

                val view = MutableOptionsView.wrap(byteArrayOf(0x09))
                view.other = 0xF0u
                view.kelvin = false
                if (view.other != 0xF0u.toUByte() || !view.calibrated || view.bytes[0] != 0xF8.toByte()) add("set " + view.bytes.toList())
                try {
                    view.other = 0x01u
                    add("set a claimed bit")
                } catch (e: ClaimedFlagBitsSet) {
                    if (e.bits != 0x01uL || view.bytes[0] != 0xF8.toByte()) add("claimed " + e.bits + " " + view.bytes.toList())
                }
                val mixed = MutableMixedView.wrap(byteArrayOf(0x15, 2, 0x34, 0x12, 1, 2, 0x7F))
                mixed.other = 0x00E0u
                if (mixed.other != 0x00E0u.toUShort() || mixed.bytes[0] != 0xF5.toByte() || mixed.level != 0x1234) add("set mixed " + mixed.bytes.toList())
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
    fun `compiles to the layout BytesFormat compiles`() {
        val parity = SourceFile.kotlin(
            "Parity.kt",
            """
            @file:OptIn(com.splendo.kaluga.bytes.layout.InternalBytesApi::class)

            package test

            import com.splendo.kaluga.bytes.serialization.layoutDumpOf

            fun check(): List<String> = GeneratedBytesLayouts.dataLayouts.mapNotNull { (serializer, dump) ->
                val runtime = layoutDumpOf(serializer.descriptor)
                if (runtime == dump) null else serializer.descriptor.serialName + "\n-- KSP:\n" + dump + "-- runtime:\n" + runtime
            }
            """.trimIndent(),
        )
        val compilation = BytesCompilation(layouts, parity, generate = "DATA")

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        val problems = compilation.result.classLoader.loadClass("test.ParityKt").getMethod("check").invoke(null) as List<*>
        assertEquals(emptyList<Any?>(), problems)
        assertContains(compilation.generatedFile("OptionsData.kt"), "2 other: otherFlags(8 claimed=9) order=LSB/LSB bytes=0")
        assertContains(compilation.generatedFile("MixedData.kt"), "4 other: otherFlags(16 claimed=ff1f) order=LSB/LSB bytes=0")
    }

    @Test
    fun `rejects what cannot hold the header`() {
        listOf(
            "@FlagIndex(8) val high: Boolean\n@OtherFlags val other: UByte" to
                "@OtherFlags 'other' of 'test.Reading' fixes the flag header at 8 bits, but its other properties claim 9",
            "@OtherFlags val other: Byte" to "@OtherFlags 'other' holds flag header bits, so it must be a UByte, UShort, UInt or ULong",
            "@OtherFlags val other: UByte?" to "@OtherFlags 'other' is the flag header itself, so it cannot be nullable",
            "@FlagIndex(0) @OtherFlags val other: UByte" to "so it cannot be combined with @FlagIndex",
            "@OtherFlags val some: UByte\n@OtherFlags val more: UByte" to "'test.Reading' has more than one @OtherFlags property: 'some', 'more'",
        ).forEach { (properties, message) ->
            val compilation = BytesCompilation(
                layoutSource(
                    """
                    @BytesLayout
                    interface Reading {
                        $properties
                    }
                    """,
                ),
            )
            assertTrue(compilation.kspErrors.any { message in it }, compilation.result.messages)
        }
    }
}
