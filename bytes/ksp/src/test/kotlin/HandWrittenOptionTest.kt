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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Hand-written options of a sealed layout: objects with a `@SerializedByteValue` and a `@Fallback` class holding only
 * its `@Discriminator`, next to `@BytesLayout` sub-layouts. DATA serializes each as its internal twin and hands out
 * only the hand-written value; a view reads the hand-written value directly.
 */
@OptIn(ExperimentalCompilerApi::class)
class HandWrittenOptionTest {

    private val layouts = layoutSource(
        """
        @BytesLayout
        sealed interface Gear {
            @SerializedByteValue(0x01) data object Idle : Gear
            @SerializedByteValue(0x02) data object Running : Gear
            @BytesLayout @SerializedByteValue(0x03) interface Level : Gear { val value: Short }
            @Fallback data class Unknown(@Discriminator val raw: UByte) : Gear
        }

        @BytesLayout
        @LengthPrefix
        sealed interface Signal {
            @SerializedByteValue(0x01) data object Ping : Signal
            @BytesLayout @SerializedByteValue(0x02) interface Level : Signal { val value: Short }
            @BytesLayout @Fallback interface Other : Signal {
                @Discriminator val type: UByte
                @Unsized val rest: ByteArray
            }
        }

        @BytesLayout
        sealed interface Tier {
            @SerializedByteValue(0x01) data object Legacy : Tier
            @SerializedByteValue(0x02) data object Native : Tier
            @Fallback data class Unknown(@Discriminator val raw: UByte) : Tier
        }

        @BytesLayout
        interface Rig {
            val mode: Gear
            val next: Gear?
            val profile: Tier
            @Unsized val packets: List<Signal>
        }
        """,
    )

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
        val dump = compilation.generatedFile("RigData.kt")
        assertContains(dump, "2 profile: sealed order=LSB/LSB bytes=1")
        assertContains(dump, "= discriminator * -> test.Gear.Unknown")
        val data = compilation.generatedFile("GearData.kt")
        assertContains(data, "internal data object GearIdleTwin : GearData")
        assertFalse("GearIdleTwin" in compilation.generatedFile("RigData.kt"))
    }

    @Test
    fun `refuses a hand-written option it cannot write`() {
        listOf(
            """
            @BytesLayout
            sealed interface Unmarked {
                data object One : Unmarked
            }
            """ to refusal("test.Unmarked.One", "test.Unmarked", "test.Unmarked.One has no @SerializedByteValue"),
            """
            @BytesLayout
            sealed interface Classy {
                @SerializedByteValue(0x01) data class One(val a: Byte) : Classy
            }
            """ to refusal("test.Classy.One", "test.Classy", "test.Classy.One is neither an object nor the @Fallback"),
            """
            @BytesLayout
            sealed interface Loaded {
                @SerializedByteValue(0x01) data object One : Loaded
                @Fallback data class Other(@Discriminator val raw: UByte, val more: Byte) : Loaded
            }
            """ to refusal("test.Loaded.Other", "test.Loaded", "the @Fallback test.Loaded.Other holds more than its @Discriminator property"),
            """
            @BytesLayout
            sealed interface Undiscriminated {
                @SerializedByteValue(0x01) data object One : Undiscriminated
                @Fallback data class Other(val raw: UByte) : Undiscriminated
            }
            """ to refusal("test.Undiscriminated.Other", "test.Undiscriminated", "the property of the @Fallback test.Undiscriminated.Other is not its @Discriminator"),
            """
            @BytesLayout
            @SizePolymorphic
            sealed interface Sized {
                @SerializedByteValue(0x01) data object One : Sized
                @BytesLayout interface Two : Sized { val a: Short }
            }
            """ to "@SizePolymorphic test.Sized tells its subtypes apart by their size, so its subtype test.Sized.One must be a @BytesLayout interface",
        ).forEach { (source, message) ->
            val compilation = BytesCompilation(layoutSource(source))
            assertTrue(compilation.kspErrors.any { message in it }, compilation.result.messages)
        }
    }

    private fun refusal(option: String, parent: String, reason: String) =
        "$option is a subtype of sealed @BytesLayout $parent, so it must be a @BytesLayout interface, an object with a @SerializedByteValue, or a " +
            "@Fallback class holding nothing but its @Discriminator: $reason"

    @Test
    fun `reports two fallbacks`() {
        val compilation = BytesCompilation(
            layoutSource(
                """
                @BytesLayout
                sealed interface Twice {
                    @SerializedByteValue(0x01) data object One : Twice
                    @Fallback data class Other(@Discriminator val raw: UByte) : Twice
                    @BytesLayout @Fallback interface Another : Twice { @Discriminator val raw: UByte }
                }
                """,
            ),
        )
        assertTrue(compilation.kspErrors.any { "has more than one @Fallback subtype" in it }, compilation.result.messages)
    }
}
