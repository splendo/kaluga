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
    fun `reads and writes what BytesFormat does with the hand-written values`() {
        val check = SourceFile.kotlin(
            "Check.kt",
            """
            package test

            import com.splendo.kaluga.bytes.serialization.BytesFormat

            fun describe(mode: Gear): String = when (mode) {
                Gear.Idle -> "idle"
                Gear.Running -> "running"
                is Gear.Level -> "level " + mode.value
                is Gear.Unknown -> "unknown " + mode.raw
            }

            fun check(): List<String> = buildList {
                fun compare(name: String, value: RigData, expected: ByteArray) {
                    val format = BytesFormat.encodeToByteArray(RigData.serializer(), value)
                    if (!format.contentEquals(expected)) add("format " + name + ": " + format.toList())
                    val decoded = BytesFormat.decodeFromByteArray(RigData.serializer(), expected)
                    if (decoded != value) add("format decode " + name + ": " + decoded)
                    val encoded = RigView.encode(value).bytes
                    if (!encoded.contentEquals(expected)) add("encode " + name + ": " + encoded.toList())
                    val data = RigView.wrap(expected).toData()
                    if (data != value) add("view data " + name + ": " + data)
                }
                compare(
                    "objects",
                    RigData(Gear.Idle, Gear.Running, Tier.Native, listOf(Signal.Ping, SignalLevelData(5))),
                    byteArrayOf(1, 1, 2, 2, 1, 0, 2, 2, 5, 0),
                )
                compare(
                    "fallbacks",
                    RigData(Gear.Unknown(0x7Fu), null, Tier.Unknown(9u), emptyList()),
                    byteArrayOf(0, 0x7F, 9),
                )
                val other = RigView.wrap(byteArrayOf(0, 0x7F, 9, 0x30, 1, 7)).toData().packets.single()
                if (other !is Signal.Other || other.type.toInt() != 0x30 || !other.rest.contentEquals(byteArrayOf(7))) add("layout fallback " + other)
                compare("level", RigData(GearLevelData(0x0102), null, Tier.Legacy, emptyList()), byteArrayOf(0, 3, 2, 1, 1))

                val decoded = BytesFormat.decodeFromByteArray(RigData.serializer(), byteArrayOf(1, 1, 2, 2, 1, 0))
                if (decoded.mode !== Gear.Idle || decoded.next !== Gear.Running || decoded.packets.single() !== Signal.Ping) add("format identity " + decoded)
                val view = RigView.wrap(byteArrayOf(1, 1, 2, 2, 1, 0))
                if (view.mode !== Gear.Idle || view.next !== Gear.Running || view.profile !== Tier.Native || view.packets.single() !== Signal.Ping) {
                    add("view identity " + view)
                }
                if (describe(RigView.wrap(byteArrayOf(0, 0x55, 1)).mode) != "unknown 85") add("view fallback")
                val mutable = MutableRigView(Gear.Idle, null, Tier.Legacy, emptyList())
                mutable.profile = Tier.Unknown(3u)
                if (mutable.profile != Tier.Unknown(3u) || !mutable.bytes.contentEquals(byteArrayOf(0, 1, 3))) add("profile setter " + mutable.bytes.toList())

                val root = BytesFormat.encodeToByteArray(GearData.InterfaceSerializer, Gear.Running)
                if (!root.contentEquals(byteArrayOf(2))) add("root " + root.toList())
                if (BytesFormat.decodeFromByteArray(GearData.InterfaceSerializer, byteArrayOf(2)) !== Gear.Running) add("root decode")
                if (BytesFormat.decodeFromByteArray(GearData.InterfaceSerializer, byteArrayOf(9)) != Gear.Unknown(9u)) add("root fallback")
                if (GearFrame.wrap(byteArrayOf(1)).value !== Gear.Idle) add("frame")
                if (GearFrame.wrap(byteArrayOf(1)).toData() !== Gear.Idle) add("frame data")
                if (!GearFrame.encode(Gear.Unknown(4u)).bytes.contentEquals(byteArrayOf(4))) add("frame encode")
                if (SignalFrame.wrapValue(1u, byteArrayOf()) !== Signal.Ping) add("wrap value")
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
        val dump = compilation.generatedFile("RigData.kt")
        assertContains(dump, "2 profile: sealed order=LSB/LSB bytes=1")
        assertContains(dump, "= discriminator * -> test.Gear.Unknown")
        val data = compilation.generatedFile("GearData.kt")
        assertContains(data, "internal data object GearIdleTwin : GearData")
        assertFalse("GearIdleTwin" in compilation.generatedFile("RigData.kt"))
    }

    @Test
    fun `maps the hand-written options of a nested sealed layout`() {
        val compilation = BytesCompilation(
            layoutSource(
                """
                @BytesLayout
                sealed interface Shell {
                    @SerializedByteValue(0x01) data object Top : Shell

                    @BytesLayout
                    sealed interface Core : Shell {
                        @SerializedByteValue(0x02) data object Deep : Core
                        @BytesLayout @SerializedByteValue(0x03) interface Level : Core { val value: Byte }
                    }
                }

                @BytesLayout
                interface Rig {
                    val outer: Shell
                    val inner: Shell.Core
                }
                """,
            ),
            SourceFile.kotlin(
                "Check.kt",
                """
                package test

                import com.splendo.kaluga.bytes.serialization.BytesFormat

                fun check(): List<String> = buildList {
                    val value = RigData(Shell.Core.Deep, ShellCoreLevelData(5))
                    val bytes = byteArrayOf(2, 3, 5)
                    if (!BytesFormat.encodeToByteArray(RigData.serializer(), value).contentEquals(bytes)) add("format")
                    val decoded = BytesFormat.decodeFromByteArray(RigData.serializer(), bytes)
                    if (decoded.outer !== Shell.Core.Deep || decoded != value) add("format decode " + decoded)
                    if (BytesFormat.decodeFromByteArray(RigData.serializer(), byteArrayOf(1, 2)).inner !== Shell.Core.Deep) add("inner decode")
                    if (!RigView.encode(value).bytes.contentEquals(bytes) || RigView.wrap(bytes).toData() != value) add("view")
                    if (RigView.wrap(bytes).outer !== Shell.Core.Deep) add("view identity")
                    if (BytesFormat.decodeFromByteArray(ShellData.InterfaceSerializer, byteArrayOf(2)) !== Shell.Core.Deep) add("root")
                }
                """.trimIndent(),
            ),
            generate = "DATA,VIEW",
        )

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        assertEquals(emptyList(), compilation.generatedWarnings)
        val problems = compilation.result.classLoader.loadClass("test.CheckKt").getMethod("check").invoke(null) as List<*>
        assertEquals(emptyList<Any?>(), problems)
    }

    @Test
    fun `reads an enumeration of hand-written options without DATA`() {
        val compilation = BytesCompilation(
            layoutSource(
                """
                @BytesLayout(generate = [Generate.VIEW])
                sealed interface Profile {
                    @SerializedByteValue(0x01) data object Legacy : Profile
                    @Fallback data class Unknown(@Discriminator val raw: UByte) : Profile
                }

                @BytesLayout(generate = [Generate.VIEW])
                interface Holder {
                    val profile: Profile
                }
                """,
            ),
            SourceFile.kotlin(
                "Check.kt",
                """
                package test

                fun check(): List<String> = buildList {
                    if (HolderView.wrap(byteArrayOf(1)).profile !== Profile.Legacy) add("legacy")
                    if (HolderView.wrap(byteArrayOf(2)).profile != Profile.Unknown(2u)) add("unknown")
                }
                """.trimIndent(),
            ),
            generate = "DATA,VIEW",
        )

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        val problems = compilation.result.classLoader.loadClass("test.CheckKt").getMethod("check").invoke(null) as List<*>
        assertEquals(emptyList<Any?>(), problems)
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
    fun `writes a hand-written option under its serial name`() {
        val compilation = BytesCompilation(
            layoutSource(
                """
                @BytesLayout
                sealed interface Titled {
                    @kotlinx.serialization.SerialName("first") @SerializedByteValue(0x01) data object One : Titled
                    @BytesLayout @SerializedByteValue(0x02) interface Two : Titled { val value: Byte }
                    @kotlinx.serialization.SerialName("any") @Fallback data class Other(@Discriminator val raw: UByte) : Titled
                }

                @BytesLayout
                interface TitledHolder {
                    val named: Titled
                }
                """,
            ),
            SourceFile.kotlin(
                "Check.kt",
                """
                @file:OptIn(com.splendo.kaluga.bytes.layout.InternalBytesApi::class)

                package test

                import com.splendo.kaluga.bytes.serialization.BytesFormat
                import com.splendo.kaluga.bytes.serialization.layoutDumpOf

                fun check(): List<String> = buildList {
                    GeneratedBytesLayouts.dataLayouts.forEach { (serializer, dump) ->
                        if (layoutDumpOf(serializer.descriptor) != dump) add("dump " + serializer.descriptor.serialName)
                    }
                    if (BytesFormat.decodeFromByteArray(TitledHolderData.serializer(), byteArrayOf(1)).named !== Titled.One) add("decode")
                    if (BytesFormat.decodeFromByteArray(TitledHolderData.serializer(), byteArrayOf(9)).named != Titled.Other(9u)) add("fallback")
                    if (TitledHolderView.wrap(byteArrayOf(1)).named !== Titled.One) add("view")
                }
                """.trimIndent(),
            ),
            generate = "DATA,VIEW",
        )

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        val problems = compilation.result.classLoader.loadClass("test.CheckKt").getMethod("check").invoke(null) as List<*>
        assertEquals(emptyList<Any?>(), problems)
        val dump = compilation.generatedFile("TitledData.kt")
        assertContains(dump, "= discriminator first=01")
        assertContains(dump, "= discriminator * -> any")
        assertContains(dump, "@SerialName(\"first\")")
        assertContains(dump, "0 first: struct")
    }

    @Test
    fun `holds a sealed layout of another module with hand-written options`() {
        val library = BytesCompilation(
            SourceFile.kotlin(
                "Library.kt",
                """
                package test.library

                import com.splendo.kaluga.bytes.annotations.*

                @BytesLayout
                sealed interface Gauge {
                    @SerializedByteValue(0x01) data object Empty : Gauge
                    @BytesLayout @SerializedByteValue(0x02) interface Partial : Gauge { val level: Byte }
                    @Fallback data class Other(@Discriminator val raw: UByte) : Gauge
                }
                """.trimIndent(),
            ),
            generate = "DATA,VIEW",
        )
        assertEquals(KotlinCompilation.ExitCode.OK, library.result.exitCode, library.result.messages)
        val compilation = BytesCompilation(
            layoutSource(
                """
                @BytesLayout
                interface GaugeHolder {
                    val gauge: test.library.Gauge
                }
                """,
            ),
            SourceFile.kotlin(
                "Check.kt",
                """
                package test

                import com.splendo.kaluga.bytes.serialization.BytesFormat
                import test.library.Gauge

                fun check(): List<String> = buildList {
                    if (BytesFormat.decodeFromByteArray(GaugeHolderData.serializer(), byteArrayOf(1)).gauge !== Gauge.Empty) add("decode")
                    if (BytesFormat.decodeFromByteArray(GaugeHolderData.serializer(), byteArrayOf(7)).gauge != Gauge.Other(7u)) add("decode fallback")
                    if (GaugeHolderView.wrap(byteArrayOf(1)).gauge !== Gauge.Empty || GaugeHolderView.wrap(byteArrayOf(7)).gauge != Gauge.Other(7u)) add("view")
                }
                """.trimIndent(),
            ),
            generate = "DATA,VIEW",
            classpaths = listOf(library.result.outputDirectory),
        )

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        val problems = compilation.result.classLoader.loadClass("test.CheckKt").getMethod("check").invoke(null) as List<*>
        assertEquals(emptyList<Any?>(), problems)
    }

    @Test
    fun `keeps a serializer of the user's own beside the twins`() {
        val compilation = BytesCompilation(
            layoutSource(
                """
                @Serializable
                @BytesLayout
                sealed interface Kept {
                    @Serializable @SerializedByteValue(0x01) data object One : Kept
                    @Serializable @Fallback data class Other(@Discriminator val raw: UByte) : Kept
                }

                @Serializable
                @BytesLayout
                sealed interface Mixed {
                    @SerializedByteValue(0x01) data object One : Mixed
                    @BytesLayout @SerializedByteValue(0x02) interface Two : Mixed { val value: Byte }
                }

                @BytesLayout
                interface KeptHolder {
                    val kept: Kept
                    val mixed: Mixed
                }
                """,
            ),
            SourceFile.kotlin(
                "Check.kt",
                """
                package test

                import com.splendo.kaluga.bytes.serialization.BytesFormat

                fun check(): List<String> = buildList {
                    val value = KeptHolderData(Kept.Other(7u), Mixed.One)
                    val bytes = byteArrayOf(7, 1)
                    if (!BytesFormat.encodeToByteArray(KeptHolderData.serializer(), value).contentEquals(bytes)) add("encode")
                    val decoded = BytesFormat.decodeFromByteArray(KeptHolderData.serializer(), bytes)
                    if (decoded != value || decoded.mixed !== Mixed.One) add("decode " + decoded)
                    if (!BytesFormat.encodeToByteArray(Kept.serializer(), Kept.One).contentEquals(BytesFormat.encodeToByteArray(KeptData.InterfaceSerializer, Kept.One))) {
                        add("own serializer")
                    }
                    if (BytesFormat.decodeFromByteArray(Kept.serializer(), byteArrayOf(5)) != Kept.Other(5u)) add("own serializer decode")
                }
                """.trimIndent(),
            ),
            generate = "DATA,VIEW",
        )

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        assertEquals(emptyList(), compilation.generatedWarnings)
        val problems = compilation.result.classLoader.loadClass("test.CheckKt").getMethod("check").invoke(null) as List<*>
        assertEquals(emptyList<Any?>(), problems)
    }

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
