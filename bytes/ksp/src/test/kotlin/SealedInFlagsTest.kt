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

/**
 * A sealed property with a `@FlagIndex` is told apart by its discriminator packed into the flag header of the layout
 * holding it, so the frame of the sealed type takes no bytes for it and is told which subtype it holds.
 */
@OptIn(ExperimentalCompilerApi::class)
class SealedInFlagsTest {

    private val layouts = layoutSource(
        """
        @BytesLayout
        sealed interface Speed {
            /** The first notification of a record, which carries the instantaneous speed. */
            @BytesLayout
            @SerializedByteValue(0x00)
            interface First : Speed {
                @Size(Length.`16_BIT`) @Unsigned val instantaneous: Int
            }

            /** A continuation of a record split across notifications, which leaves it out. */
            @BytesLayout
            @SerializedByteValue(0x01)
            interface Continued : Speed
        }

        @BytesLayout
        sealed interface Mode {
            @BytesLayout
            @SerializedByteValue(0x00)
            interface Off : Mode

            @BytesLayout
            @SerializedByteValue(0x01)
            interface Power : Mode {
                @Size(Length.`16_BIT`) @Unsigned val watts: Int
            }

            @BytesLayout
            @SerializedByteValue(0x03)
            interface Resistance : Mode {
                @Size(Length.`8_BIT`) val level: Byte
            }
        }

        @BytesLayout
        interface BikeData {
            @FlagIndex(0) val speed: Speed
            @FlagIndex(1) @Size(Length.`16_BIT`) @Unsigned val average: Int?
        }

        @BytesLayout
        interface Target {
            @FlagIndex(0) val mode: Mode
            @FlagIndex(2) val calibrated: Boolean
        }

        @BytesLayout
        interface WideTarget {
            @FlagIndex(0) @FlagWidth(bits = 4) val mode: Mode
            @FlagIndex(4) val calibrated: Boolean
        }

        @BytesLayout
        sealed interface Units {
            @BytesLayout @SerializedByteValue(0x00) interface Metric : Units
            @BytesLayout @SerializedByteValue(0x01) interface Imperial : Units
        }

        @BytesLayout
        interface Settings {
            @FlagIndex(0) val units: Units
            @Size(Length.`8_BIT`) val level: Byte
        }
        """,
    )

    @Test
    fun `reads and writes what BytesFormat does`() {
        val check = SourceFile.kotlin(
            "Check.kt",
            """
            package test

            import com.splendo.kaluga.bytes.serialization.BytesFormat
            import kotlinx.serialization.KSerializer

            fun check(): List<String> = buildList {
                fun <T> compare(name: String, serializer: KSerializer<T>, value: T, encode: (T) -> ByteArray, decode: (ByteArray) -> T, expected: ByteArray) {
                    val format = BytesFormat.encodeToByteArray(serializer, value)
                    if (!format.contentEquals(expected)) add("format " + name + ": " + format.toList() + " != " + expected.toList())
                    val encoded = encode(value)
                    if (!encoded.contentEquals(expected)) add("encode " + name + ": " + encoded.toList() + " != " + expected.toList())
                    if (decode(expected) != value) add("decode " + name + ": " + decode(expected) + " != " + value)
                    if (BytesFormat.decodeFromByteArray(serializer, expected) != value) add("format decode " + name)
                }
                val bike = { it: BikeDataData -> BikeDataView.encode(it).bytes }
                val unbike = { it: ByteArray -> BikeDataView.wrap(it).toData() }
                compare("first", BikeDataData.serializer(), BikeDataData(SpeedFirstData(300), 500), bike, unbike, byteArrayOf(0b10, 0x2C, 0x01, 0xF4.toByte(), 0x01))
                compare("continued", BikeDataData.serializer(), BikeDataData(SpeedContinuedData, 500), bike, unbike, byteArrayOf(0b11, 0xF4.toByte(), 0x01))
                compare("bare", BikeDataData.serializer(), BikeDataData(SpeedContinuedData, null), bike, unbike, byteArrayOf(0b01))

                val target = { it: TargetData -> TargetView.encode(it).bytes }
                val untarget = { it: ByteArray -> TargetView.wrap(it).toData() }
                compare("off", TargetData.serializer(), TargetData(ModeOffData, false), target, untarget, byteArrayOf(0b000))
                compare("power", TargetData.serializer(), TargetData(ModePowerData(200), true), target, untarget, byteArrayOf(0b101, 0xC8.toByte(), 0x00))
                compare("resistance", TargetData.serializer(), TargetData(ModeResistanceData(7), false), target, untarget, byteArrayOf(0b011, 0x07))

                val wide = { it: WideTargetData -> WideTargetView.encode(it).bytes }
                val unwide = { it: ByteArray -> WideTargetView.wrap(it).toData() }
                compare("wide", WideTargetData.serializer(), WideTargetData(ModePowerData(200), true), wide, unwide, byteArrayOf(0b10001, 0xC8.toByte(), 0x00))

                // Every subtype a value and nothing more: the bit is all there is to it, and the body is the rest.
                val settings = { it: SettingsData -> SettingsView.encode(it).bytes }
                val unsettings = { it: ByteArray -> SettingsView.wrap(it).toData() }
                compare("metric", SettingsData.serializer(), SettingsData(UnitsMetricData, 7), settings, unsettings, byteArrayOf(0b0, 0x07))
                compare("imperial", SettingsData.serializer(), SettingsData(UnitsImperialData, 7), settings, unsettings, byteArrayOf(0b1, 0x07))

                // The subtype is read in place, from the bits beside the ones its siblings own.
                val view = TargetView.wrap(byteArrayOf(0b101, 0xC8.toByte(), 0x00))
                if ((view.mode as Mode.Power).watts != 200 || !view.calibrated) add("in place " + view.mode)
                if (runCatching { TargetView.wrap(byteArrayOf(0b010)) }.exceptionOrNull() !is NoSuchElementException) add("unknown discriminator")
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
        assertContains(compilation.generatedFile("BikeDataData.kt"), "0 speed: sealed(flags=1) order=LSB/LSB bits=0+1")
    }
}
