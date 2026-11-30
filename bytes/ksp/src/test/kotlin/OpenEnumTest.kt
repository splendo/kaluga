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

/**
 * A sealed layout of sub-layouts without properties held by a layout, an open enumeration VIEW reads as the number its
 * discriminator holds, allocating nothing for a known value.
 */
@OptIn(ExperimentalCompilerApi::class)
class OpenEnumTest {

    @Test
    fun `reads a sealed layout of empty sub-layouts as an open enumeration`() {
        val layouts = layoutSource(
            """
            @BytesLayout
            sealed interface Mode {
                @BytesLayout @SerializedByteValue(0x01) interface Idle : Mode
                @BytesLayout @SerializedByteValue(0x02) interface Running : Mode
                @BytesLayout @Fallback interface Other : Mode { @Discriminator val raw: UByte }
            }

            @BytesLayout
            interface Session {
                val mode: Mode
                val level: UByte
                val next: Mode?
            }

            @BytesLayout
            @com.splendo.kaluga.bytes.annotations.ByteOrder(ByteOrder.MOST_SIGNIFICANT_FIRST)
            interface MirroredSession {
                val mode: Mode
                val level: UByte
            }
            """,
        )
        val check = SourceFile.kotlin(
            "Check.kt",
            """
            package test

            import com.splendo.kaluga.bytes.serialization.BytesFormat

            fun check(): List<String> = buildList {
                fun compare(name: String, value: SessionData, expected: ByteArray) {
                    val format = BytesFormat.encodeToByteArray(SessionData.serializer(), value)
                    if (!format.contentEquals(expected)) add("format " + name + ": " + format.toList())
                    val encoded = SessionView.encode(value).bytes
                    if (!encoded.contentEquals(expected)) add("encode " + name + ": " + encoded.toList())
                    if (SessionView.wrap(expected).toData() != value) add("decode " + name + ": " + SessionView.wrap(expected).toData())
                }
                compare("known", SessionData(ModeRunningData, 3u, ModeIdleData), byteArrayOf(1, 2, 3, 1))
                compare("unknown", SessionData(ModeOtherData(0xF0u), 3u, null), byteArrayOf(0, -16, 3))
                val view = MutableSessionView(ModeIdleData, 7u, null)
                if (view.mode !== ModeIdleData) add("invoke " + view.mode)
                view.mode = ModeOtherData(0x7Fu)
                if (view.mode != ModeOtherData(0x7Fu)) add("set " + view.mode)
                view.mode = object : Mode.Running {}
                if (view.mode !== ModeRunningData || view.level.toInt() != 7) add("set another implementation " + view.mode + " " + view.level)
                if (!view.bytes.contentEquals(byteArrayOf(0, 2, 7))) add("set bytes " + view.bytes.toList())
                val mirrored = MirroredSessionData(ModeOtherData(9u), 4u)
                val bytes = byteArrayOf(4, 9)
                if (!BytesFormat.encodeToByteArray(MirroredSessionData.serializer(), mirrored).contentEquals(bytes)) add("mirrored format")
                if (!MirroredSessionView.encode(mirrored).bytes.contentEquals(bytes) || MirroredSessionView.wrap(bytes).toData() != mirrored) add("mirrored view")
            }
            """.trimIndent(),
        )
        val compilation = BytesCompilation(layouts, check, generate = "DATA,VIEW")

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        assertEquals(emptyList(), compilation.generatedWarnings)
        val problems = compilation.result.classLoader.loadClass("test.CheckKt").getMethod("check").invoke(null) as List<*>
        assertEquals(emptyList<Any?>(), problems)
        assertFalse("ModeSealed" in compilation.generatedFile("SessionView.kt"), "the view reads the number, not the sealed frame")
    }

    @Test
    fun `views a sealed layout without DATA as any sealed layout`() {
        val compilation = BytesCompilation(
            layoutSource(
                """
                @BytesLayout(generate = [Generate.VIEW])
                sealed interface Mode {
                    @BytesLayout(generate = [Generate.VIEW]) @SerializedByteValue(0x01) interface Idle : Mode
                    @BytesLayout(generate = [Generate.VIEW]) @Fallback interface Other : Mode { @Discriminator val raw: UByte }
                }

                @BytesLayout(generate = [Generate.VIEW])
                interface Session {
                    val mode: Mode
                }
                """,
            ),
            generate = "DATA,VIEW",
        )

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        assertContains(compilation.generatedFile("SessionView.kt"), "ModeSealed.getValue")
    }

    @Test
    fun `reads a sub-layout without properties as its DATA object`() {
        val layouts = layoutSource(
            """
            @BytesLayout
            sealed interface Packet {
                @BytesLayout @SerializedByteValue(0x01) interface Ping : Packet
                @BytesLayout @SerializedByteValue(0x02) interface Level : Packet { val value: Short }
            }

            @BytesLayout
            interface Holder {
                val packet: Packet
            }
            """,
        )
        val check = SourceFile.kotlin(
            "Check.kt",
            """
            package test

            fun check(): List<String> = buildList {
                if (HolderView.wrap(byteArrayOf(1)).packet !== PacketPingData) add("ping " + HolderView.wrap(byteArrayOf(1)).packet)
                if (PacketFrame.wrap(byteArrayOf(1)).value !== PacketPingData) add("frame " + PacketFrame.wrap(byteArrayOf(1)).value)
                val level = HolderView.wrap(byteArrayOf(2, 5, 0)).packet
                if (level !is PacketLevelSlice || level.value.toInt() != 5) add("level " + level)
                if (HolderView.wrap(byteArrayOf(1)).toData() != HolderData(PacketPingData)) add("data " + HolderView.wrap(byteArrayOf(1)).toData())
            }
            """.trimIndent(),
        )
        val compilation = BytesCompilation(layouts, check, generate = "DATA,VIEW")

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        val problems = compilation.result.classLoader.loadClass("test.CheckKt").getMethod("check").invoke(null) as List<*>
        assertEquals(emptyList<Any?>(), problems)
    }
}
