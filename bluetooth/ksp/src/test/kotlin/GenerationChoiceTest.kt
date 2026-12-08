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

package com.splendo.kaluga.bluetooth.ksp

import com.splendo.kaluga.bytes.ksp.BytesSymbolProcessorProvider
import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import com.tschuchort.compiletesting.SourceFile
import com.tschuchort.compiletesting.kspProcessorOptions
import com.tschuchort.compiletesting.symbolProcessorProviders
import com.tschuchort.compiletesting.useKsp2
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlinx.serialization.compiler.extensions.SerializationComponentRegistrar
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Whether a layout-typed value is handled as its VIEW or its DATA, chosen from the classes the bytes processor generated
 * and the `@Lacks` on them: one that was not generated, or lacks what a Bluetooth value needs, is passed over for the next
 * one, in this module a round after the bytes processor wrote them, and in another from the classpath.
 */
@OptIn(ExperimentalCompilerApi::class)
class GenerationChoiceTest {

    private val skipped = "was not generated; the bytes processor's warning on test.Measurement in this build and the generated " +
        "test.GeneratedBytesLayouts say why"

    private fun definitions(layout: String = "@BytesLayout", property: String = "@Reserved(before = 1)\nval bpm: Byte?", layoutAs: String = "") = bluetoothSource(
        """
        import com.splendo.kaluga.bytes.annotations.ByteStuffedCobs
        import com.splendo.kaluga.bytes.annotations.Reserved

        $layout
        interface Measurement {
            $property
        }

        @BluetoothCharacteristic("2a37")
        interface MeasurementCharacteristic {
            @Readable
            @Notifiable
            $layoutAs
            val measurement: Measurement
        }
        """,
    )

    private fun withBytes(definitions: SourceFile, skipUnsupportedViews: Boolean = true) = BluetoothCompilation(
        definitions,
        options = mapOf("skipUnsupportedViews" to skipUnsupportedViews.toString()),
        processors = listOf(BytesSymbolProcessorProvider()),
    )

    private fun BluetoothCompilation.remote() = generatedFile("RemoteMeasurementCharacteristic.kt")

    private fun assertOneError(compilation: BluetoothCompilation, expected: String) {
        val errors = compilation.kspErrors
        assertEquals(1, errors.count { expected in it }, errors.joinToString("\n"))
        assertEquals(1, errors.size, errors.joinToString("\n"))
    }

    @Test
    fun `a view skipped in this module is passed over for the DATA`() {
        for (layoutAs in listOf("", "@LayoutAs(Generate.VIEW, Generate.DATA)")) {
            val compilation = withBytes(definitions(layoutAs = layoutAs))
            assertEquals(emptyList(), compilation.kspErrors, layoutAs)
            assertContains(compilation.remote(), "public val measurement: Flow<Measurement>\n")
            assertContains(compilation.remote(), "characteristic.`value`(MeasurementData.InterfaceSerializer, format)")
        }
    }

    @Test
    fun `a view skipped in this module is reported when asked for alone`() {
        assertOneError(
            withBytes(definitions(layoutAs = "@LayoutAs(Generate.VIEW)")),
            "test.MeasurementCharacteristic.measurement is to be handled as the VIEW of test.Measurement by @LayoutAs(Generate.VIEW), but its VIEW " +
                "$skipped. Name Generate.DATA in @LayoutAs instead, or type the value as ByteArray",
        )
    }

    @Test
    fun `a layout of this module whose only generation is a skipped view is reported, and the rest is still generated`() {
        // The bytes processor writes no class for the layout, only its registry, which the wait is for.
        val compilation = withBytes(definitions(layout = "@BytesLayout(generate = [Generate.VIEW])"))
        assertOneError(
            compilation,
            "test.MeasurementCharacteristic.measurement is typed by test.Measurement, which has no VIEW or DATA a Bluetooth value can be read through: its VIEW " +
                "$skipped, and its DATA is not generated. Let test.Measurement generate one that can, or type the value as ByteArray",
        )
        assertContains(compilation.remote(), "public interface RemoteMeasurementCharacteristic")
    }

    @Test
    fun `a view the bytes processor generates is read once it is written`() {
        val compilation = withBytes(definitions(property = "val bpm: Byte"), skipUnsupportedViews = false)
        assertEquals(emptyList(), compilation.kspErrors)
        assertContains(compilation.remote(), "public val measurement: Flow<MeasurementView>\n")
        assertFalse("@Lacks" in compilation.generatedFile("MeasurementView.kt"))
    }

    @Test
    fun `a view reading stuffed items from a copy still reads the attribute's bytes`() {
        val compilation = withBytes(definitions(property = "@ByteStuffedCobs\nval values: List<Byte>"), skipUnsupportedViews = false)
        assertEquals(emptyList(), compilation.kspErrors)
        assertContains(compilation.generatedSources, "MissingFeature.ZERO_COPY_READS")
        assertContains(compilation.remote(), "public val measurement: Flow<MeasurementView>\n")
    }

    @Test
    fun `the frame of a sealed layout is read once it is written`() {
        val compilation = withBytes(
            bluetoothSource(
                """
                @BytesLayout
                sealed interface Reading {
                    @BytesLayout
                    @SerializedByteValue(1)
                    interface Pulse : Reading {
                        val bpm: Byte
                    }
                }

                @BluetoothCharacteristic("2a38")
                interface ReadingCharacteristic {
                    @Readable
                    val reading: Reading
                }
                """,
            ),
            skipUnsupportedViews = false,
        )
        assertEquals(emptyList(), compilation.kspErrors)
        assertContains(compilation.generatedFile("RemoteReadingCharacteristic.kt"), "ReadingCharacteristicReadResponse.Success(ReadingFrame(readResult.value))")
    }

    private val layouts: JvmCompilationResult by lazy {
        KotlinCompilation().apply {
            sources = listOf(
                SourceFile.kotlin(
                    "Layouts.kt",
                    """
                    package test.layouts

                    import com.splendo.kaluga.bytes.annotations.*

                    @BytesLayout
                    interface Skipped {
                        @Reserved(before = 1)
                        val level: Byte?
                    }

                    @BytesLayout
                    @Prefix([0xF1.toByte()])
                    @Postfix([0xF2.toByte()])
                    @ByteStuffed
                    interface Stuffed {
                        val level: Byte
                    }
                    """.trimIndent(),
                ),
            )
            inheritClassPath = true
            messageOutputStream = ByteArrayOutputStream()
            compilerPluginRegistrars = listOf(SerializationComponentRegistrar())
            useKsp2()
            symbolProcessorProviders += BytesSymbolProcessorProvider()
            kspProcessorOptions += mapOf("generate" to "DATA,VIEW", "skipUnsupportedViews" to "true")
        }.compile()
    }

    private fun crossModule(layoutAs: String = ""): BluetoothCompilation {
        assertEquals(KotlinCompilation.ExitCode.OK, layouts.exitCode, layouts.messages)
        return BluetoothCompilation(
            bluetoothSource(
                """
                @BluetoothCharacteristic("2a19")
                interface LevelCharacteristic {
                    @Readable
                    $layoutAs
                    val skipped: test.layouts.Skipped

                    @Writable
                    $layoutAs
                    val stuffed: test.layouts.Stuffed
                }
                """,
            ),
            classpaths = listOf(layouts.outputDirectory),
        )
    }

    @Test
    fun `views of layouts of another module missing what a value needs are passed over for the DATA`() {
        for (layoutAs in listOf("", "@LayoutAs(Generate.VIEW, Generate.DATA)")) {
            val compilation = crossModule(layoutAs)
            assertEquals(emptyList(), compilation.kspErrors, layoutAs)
            val remote = compilation.generatedFile("RemoteLevelCharacteristic.kt")
            assertContains(remote, "format.decodeFromByteArray(SkippedData.InterfaceSerializer, readResult.value)")
            assertContains(remote, "format.encodeToByteArray(StuffedData.InterfaceSerializer, stuffed)")
        }
    }

    @Test
    fun `views of layouts of another module missing what a value needs are reported when asked for alone`() {
        val errors = crossModule("@LayoutAs(Generate.VIEW)").kspErrors
        val skippedView = "test.LevelCharacteristic.skipped is to be handled as the VIEW of test.layouts.Skipped by @LayoutAs(Generate.VIEW), but " +
            "test.layouts.Skipped, compiled in another module, generated only DATA. Generate VIEW for test.layouts.Skipped in that module, or name one it " +
            "generates in @LayoutAs"
        val stuffedView = "test.LevelCharacteristic.stuffed is to be handled as the VIEW of test.layouts.Stuffed by @LayoutAs(Generate.VIEW), but its VIEW " +
            "cannot read an attribute's bytes in place: it is byte-stuffed as a whole, so its view holds the frame unstuffed"
        assertEquals(1, errors.count { skippedView in it }, errors.joinToString("\n"))
        assertEquals(1, errors.count { stuffedView in it }, errors.joinToString("\n"))
        assertEquals(2, errors.size, errors.joinToString("\n"))
    }
}
