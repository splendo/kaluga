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
 * Open enumerations held by a layout: a hand-rolled `@Serializable` sealed interface of hand-written options, which
 * DATA holds as it is, and a sealed layout of sub-layouts without properties. VIEW reads either as the number its
 * discriminator holds, allocating nothing for a known value.
 */
@OptIn(ExperimentalCompilerApi::class)
class OpenEnumTest {

    private val layouts = layoutSource(
        """
        @Serializable
        sealed interface Profile {
            /** The profile every device supports. */
            @Serializable @SerializedByteValue(0x01) data object Legacy : Profile
            @Serializable @SerializedByteValue(0x02) data object Native : Profile
            @Serializable @Fallback data class Unknown(@Discriminator val raw: UByte) : Profile
        }

        @Serializable
        sealed interface Command {
            @Serializable @SerializedByteValue(0x00, 0x10) data object Start : Command
            @Serializable @SerializedByteValue(0xFF.toByte(), 0xFE.toByte()) data object Stop : Command
            @Serializable @Fallback data class Other(@Discriminator val code: Short) : Command
        }

        @BytesLayout
        interface Connection {
            val profile: Profile
            val channel: UByte
            val command: Command
            @com.splendo.kaluga.bytes.annotations.ByteOrder(ByteOrder.MOST_SIGNIFICANT_FIRST) val wide: Command
            val optional: Profile?
        }

        @BytesLayout
        @com.splendo.kaluga.bytes.annotations.ByteOrder(ByteOrder.MOST_SIGNIFICANT_FIRST)
        interface Mirrored {
            val profile: Profile
            val command: Command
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
                fun <T> compare(name: String, serializer: KSerializer<T>, value: T, encode: (T) -> ByteArray, decode: (ByteArray) -> T, expected: ByteArray): ByteArray {
                    val format = BytesFormat.encodeToByteArray(serializer, value)
                    if (!format.contentEquals(expected)) add("format " + name + ": " + format.toList() + " != " + expected.toList())
                    val encoded = encode(value)
                    if (!encoded.contentEquals(expected)) add("encode " + name + ": " + encoded.toList() + " != " + expected.toList())
                    val decoded = decode(expected)
                    if (decoded != value) add("decode " + name + ": " + decoded + " != " + value)
                    if (BytesFormat.decodeFromByteArray(serializer, expected) != value) add("format decode " + name)
                    return expected
                }
                val encode = { it: ConnectionData -> ConnectionView.encode(it).bytes }
                val decode = { it: ByteArray -> ConnectionView.wrap(it).toData() }
                compare("known", ConnectionData.serializer(), ConnectionData(Profile.Native, 3u, Command.Start, Command.Stop, Profile.Legacy), encode, decode, byteArrayOf(1, 2, 3, 0, 0x10, -1, -2, 1))
                compare(
                    "unknown",
                    ConnectionData.serializer(),
                    ConnectionData(Profile.Unknown(0xF0u), 3u, Command.Other(0x1234), Command.Other(0x0102), null),
                    encode,
                    decode,
                    byteArrayOf(0, -16, 3, 0x34, 0x12, 1, 2),
                )
                val view = MutableConnectionView(Profile.Legacy, 0u, Command.Start, Command.Start, null)
                if (view.profile !== Profile.Legacy || view.command !== Command.Start) add("invoke " + view.profile + " " + view.command)
                view.profile = Profile.Unknown(0x7Fu)
                view.command = Command.Other(-1)
                if (view.profile != Profile.Unknown(0x7Fu) || view.command != Command.Other(-1)) add("set " + view.profile + " " + view.command)
                if (!view.bytes.contentEquals(byteArrayOf(0, 0x7F, 0, -1, -1, 0, 0x10))) add("set bytes " + view.bytes.toList())
                if (ConnectionView.wrap(view.bytes).profile != Profile.Unknown(0x7Fu)) add("wrap")

                val mirrored = { it: MirroredData -> MirroredView.encode(it).bytes }
                val unmirrored = { it: ByteArray -> MirroredView.wrap(it).toData() }
                compare("mirrored", MirroredData.serializer(), MirroredData(Profile.Native, Command.Other(0x1234)), mirrored, unmirrored, byteArrayOf(0x12, 0x34, 2))
                compare("mirrored unknown", MirroredData.serializer(), MirroredData(Profile.Unknown(9u), Command.Stop), mirrored, unmirrored, byteArrayOf(-1, -2, 9))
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
        val dump = compilation.generatedFile("ConnectionData.kt")
        assertContains(dump, "0 profile: sealed order=LSB/LSB bytes=1")
        assertContains(dump, "= discriminator * -> test.Profile.Unknown")
        assertContains(dump, "0 raw: discriminator natural(8 unsigned) order=LSB/LSB bytes=0")
    }

    @Test
    fun `holds an open enumeration of another module`() {
        val library = BytesCompilation(
            SourceFile.kotlin(
                "Library.kt",
                """
                package test.library

                import com.splendo.kaluga.bytes.annotations.*
                import kotlinx.serialization.Serializable

                @Serializable
                sealed interface Level {
                    @Serializable @SerializedByteValue(0x01) data object Low : Level
                    @Serializable @Fallback data class Other(@Discriminator val raw: UByte) : Level
                }
                """.trimIndent(),
            ),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, library.result.exitCode, library.result.messages)
        val compilation = BytesCompilation(
            layoutSource(
                """
                @BytesLayout
                interface LevelHolder {
                    val level: test.library.Level
                }
                """,
            ),
            SourceFile.kotlin(
                "Check.kt",
                """
                package test

                import com.splendo.kaluga.bytes.serialization.BytesFormat
                import test.library.Level

                fun check(): List<String> = buildList {
                    if (BytesFormat.decodeFromByteArray(LevelHolderData.serializer(), byteArrayOf(1)).level !== Level.Low) add("decode")
                    if (LevelHolderView.wrap(byteArrayOf(1)).level !== Level.Low || LevelHolderView.wrap(byteArrayOf(3)).level != Level.Other(3u)) add("view")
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
    fun `writes an option under its serial name`() {
        val compilation = BytesCompilation(
            layoutSource(
                """
                @Serializable
                sealed interface Named {
                    @Serializable @kotlinx.serialization.SerialName("first") @SerializedByteValue(0x01) data object One : Named
                    @Serializable @kotlinx.serialization.SerialName("any") @Fallback data class Other(@Discriminator val raw: UByte) : Named
                }

                @BytesLayout
                interface NamedHolder {
                    val named: Named
                }
                """,
            ),
            SourceFile.kotlin(
                "Check.kt",
                """
                @file:OptIn(com.splendo.kaluga.bytes.layout.InternalBytesApi::class)

                package test

                import com.splendo.kaluga.bytes.serialization.layoutDumpOf

                fun check(): List<String> = buildList {
                    GeneratedBytesLayouts.dataLayouts.forEach { (serializer, dump) ->
                        if (layoutDumpOf(serializer.descriptor) != dump) add("dump " + serializer.descriptor.serialName)
                    }
                    if (NamedHolderView.wrap(byteArrayOf(1)).named !== Named.One || NamedHolderView.wrap(byteArrayOf(2)).named != Named.Other(2u)) add("view")
                }
                """.trimIndent(),
            ),
            generate = "DATA,VIEW",
        )

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        val problems = compilation.result.classLoader.loadClass("test.CheckKt").getMethod("check").invoke(null) as List<*>
        assertEquals(emptyList<Any?>(), problems)
        assertContains(compilation.generatedFile("NamedHolderData.kt"), "= discriminator first=01")
    }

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

    @Test
    fun `refuses a sealed type that is neither a layout nor an open enumeration`() {
        listOf(
            """
            @Serializable
            sealed interface NoFallback {
                @Serializable @SerializedByteValue(0x01) data object One : NoFallback
            }
            """ to "it has no @Fallback",
            """
            @Serializable
            sealed interface Loaded {
                @Serializable @SerializedByteValue(0x01) data object One : Loaded
                @Serializable @Fallback data class Other(@Discriminator val raw: UByte, val more: Byte) : Loaded
            }
            """ to "the @Fallback test.Loaded.Other holds more than its @Discriminator property",
            """
            @Serializable
            sealed interface Unmarked {
                @Serializable @SerializedByteValue(0x01) data object One : Unmarked
                @Serializable data object Two : Unmarked
                @Serializable @Fallback data class Other(@Discriminator val raw: UByte) : Unmarked
            }
            """ to "test.Unmarked.Two has no @SerializedByteValue",
            """
            @Serializable
            sealed interface Classy {
                @Serializable @SerializedByteValue(0x01) data class One(val a: Byte) : Classy
                @Serializable @Fallback data class Other(@Discriminator val raw: UByte) : Classy
            }
            """ to "test.Classy.One is neither an object nor the @Fallback",
            """
            @Serializable
            sealed interface Undiscriminated {
                @Serializable @SerializedByteValue(0x01) data object One : Undiscriminated
                @Serializable @Fallback data class Other(val raw: UByte) : Undiscriminated
            }
            """ to "the property of the @Fallback test.Undiscriminated.Other is not its @Discriminator",
        ).forEach { (source, message) ->
            val name = source.trim().lines()[1].trim().removePrefix("sealed interface ").substringBefore(' ')
            val compilation = BytesCompilation(
                layoutSource(
                    """
                    $source

                    @BytesLayout
                    interface Holder {
                        val value: $name
                    }
                    """,
                ),
            )
            assertTrue(compilation.kspErrors.any { "test.$name is sealed but not a @BytesLayout, nor an open enumeration: $message" in it }, compilation.result.messages)
        }
    }

    @Test
    fun `reports a discriminator BytesFormat rejects`() {
        val compilation = BytesCompilation(
            layoutSource(
                """
                @Serializable
                sealed interface Wide {
                    @Serializable @SerializedByteValue(0x01) data object One : Wide
                    @Serializable @Fallback data class Other(@Discriminator val raw: UShort) : Wide
                }

                @BytesLayout
                interface Holder {
                    val value: Wide
                }
                """,
            ),
        )
        assertTrue(compilation.kspErrors.any { "must be a number of 1 byte(s)" in it }, compilation.result.messages)
    }
}
