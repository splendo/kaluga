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
 * `@LayoutAs` on a value typed by a `@BytesLayout`: one generation is strict, several are an order of preference, and the
 * value handled as DATA is serialized exactly as a value of a layout generating only DATA is.
 */
@OptIn(ExperimentalCompilerApi::class)
class LayoutAsTest {

    private fun definitions(layout: String = "@BytesLayout", layoutAs: String = "", type: String = "Measurement", more: String = "") = bluetoothSource(
        """
        $layout
        interface Measurement {
            @Size(Length.`8_BIT`)
            @Unsigned
            val bpm: Int
        }

        @BluetoothCharacteristic("2a37")
        interface MeasurementCharacteristic {
            @Readable
            @Writable
            @Notifiable
            $layoutAs
            val measurement: $type

            val label: LabelDescriptor
        }

        @BluetoothDescriptor("2901")
        interface LabelDescriptor {
            @Readable
            @Writable
            val label: Measurement
        }

        $more
        """,
    )

    private fun BluetoothCompilation.remote() = generatedFile("RemoteMeasurementCharacteristic.kt")
    private fun BluetoothCompilation.local() = generatedFile("LocalMeasurementCharacteristic.kt")

    private fun assertSerialized(compilation: BluetoothCompilation) {
        val remote = compilation.remote()
        assertContains(remote, "public val measurement: Flow<Measurement>\n")
        assertContains(remote, "public suspend fun writeMeasurement(measurement: Measurement): GattResponse.WriteResponse")
        assertContains(remote, "characteristic.`value`(MeasurementData.InterfaceSerializer, format)")
        assertContains(remote, "format.decodeFromByteArray(MeasurementData.InterfaceSerializer, readResult.value)")
        assertContains(remote, "format.encodeToByteArray(MeasurementData.InterfaceSerializer, measurement)")
        assertFalse("measurementBytes" in remote, remote)
        assertFalse("collectMeasurement" in remote, remote)
        assertContains(remote, "measurement: Flow<Measurement>,")
        assertContains(remote, "override val measurement: MutableSharedFlow<Measurement> = MutableSharedFlow()")
        assertContains(compilation.generatedFile("MeasurementCharacteristicReadResponse.kt"), "public val response: Measurement,\n")

        val local = compilation.local()
        assertContains(local, "suspend fun LocalMeasurementCharacteristic.onWriteMeasurement(measurement: Measurement, identifier: Identifier): GattResponse.WriteResponse")
        assertContains(local, "deserializationStrategy = MeasurementData.InterfaceSerializer,")
        assertContains(local, "characteristic.notifyAll(measurement, MeasurementData.InterfaceSerializer, format)")
        assertContains(local, "public suspend fun notifyAllMeasurementChanged(measurement: Measurement): Boolean")
    }

    private fun assertViewed(compilation: BluetoothCompilation) {
        val remote = compilation.remote()
        assertContains(remote, "public val measurement: Flow<MeasurementView>\n        get() = measurementBytes.map { MeasurementView(it) }")
        assertContains(remote, "public suspend fun writeMeasurement(measurement: MeasurementView): GattResponse.WriteResponse")
        assertContains(remote, "public suspend inline fun RemoteMeasurementCharacteristic.collectMeasurement(")
        assertContains(compilation.local(), "decode = { MeasurementView.wrap(it) },")
    }

    private fun assertLabelViewed(compilation: BluetoothCompilation) {
        assertContains(compilation.generatedFile("RemoteLabelDescriptor.kt"), "public suspend fun writeLabel(label: MeasurementView): GattResponse.WriteResponse")
        assertContains(compilation.generatedFile("LocalLabelDescriptor.kt"), "decode = { MeasurementView.wrap(it) },")
    }

    private fun assertOneError(compilation: BluetoothCompilation, expected: String) {
        val errors = compilation.kspErrors
        assertEquals(1, errors.count { expected in it }, errors.joinToString("\n"))
        assertEquals(1, errors.size, errors.joinToString("\n"))
    }

    @Test
    fun `DATA serializes one value of a layout that has a view, and the others keep the view`() {
        val compilation = BluetoothCompilation(definitions(layoutAs = "@LayoutAs(Generate.DATA)"))
        assertEquals(emptyList(), compilation.kspErrors)
        assertSerialized(compilation)
        assertLabelViewed(compilation)
    }

    @Test
    fun `VIEW states what a value without the annotation is handled as`() {
        val explicit = BluetoothCompilation(definitions(layoutAs = "@LayoutAs(Generate.VIEW)"))
        assertEquals(emptyList(), explicit.kspErrors)
        assertViewed(explicit)
        val fallback = BluetoothCompilation(definitions(layoutAs = "@LayoutAs(Generate.VIEW, Generate.DATA)"))
        assertEquals(emptyList(), fallback.kspErrors)
        val default = BluetoothCompilation(definitions())
        assertEquals(default.remote(), explicit.remote())
        assertEquals(default.remote(), fallback.remote())
        assertEquals(default.local(), explicit.local())
    }

    @Test
    fun `an order of preference takes the first generation the layout has`() {
        val first = BluetoothCompilation(definitions(layoutAs = "@LayoutAs(Generate.DATA, Generate.VIEW)"))
        assertEquals(emptyList(), first.kspErrors)
        assertSerialized(first)

        val second = BluetoothCompilation(definitions(layout = "@BytesLayout(generate = [Generate.DATA])", layoutAs = "@LayoutAs(Generate.VIEW, Generate.DATA)"))
        assertEquals(emptyList(), second.kspErrors)
        assertSerialized(second)

        val viewOnly = BluetoothCompilation(definitions(layout = "@BytesLayout(generate = [Generate.VIEW])", layoutAs = "@LayoutAs(Generate.DATA, Generate.VIEW)"))
        assertEquals(emptyList(), viewOnly.kspErrors)
        assertViewed(viewOnly)
    }

    @Test
    fun `what a layout generates follows the module default of the bytes plugin`() {
        val dataByDefault = BluetoothCompilation(definitions(layoutAs = "@LayoutAs(Generate.DATA)"), options = mapOf("generate" to "DATA"))
        assertEquals(emptyList(), dataByDefault.kspErrors)
        assertSerialized(dataByDefault)

        val viewByDefault = BluetoothCompilation(definitions(layoutAs = "@LayoutAs(Generate.DATA)"), options = mapOf("generate" to "VIEW"))
        assertOneError(
            viewByDefault,
            "test.MeasurementCharacteristic.measurement is to be handled as the DATA of test.Measurement by @LayoutAs(Generate.DATA), but test.Measurement " +
                "generates only VIEW. Generate DATA for test.Measurement, or name one it generates in @LayoutAs",
        )
    }

    @Test
    fun `a strict generation the layout does not have is reported`() {
        assertOneError(
            BluetoothCompilation(definitions(layout = "@BytesLayout(generate = [Generate.VIEW])", layoutAs = "@LayoutAs(Generate.DATA)")),
            "test.MeasurementCharacteristic.measurement is to be handled as the DATA of test.Measurement by @LayoutAs(Generate.DATA), but test.Measurement " +
                "generates only VIEW. Generate DATA for test.Measurement, or name one it generates in @LayoutAs",
        )
        assertOneError(
            BluetoothCompilation(definitions(layout = "@BytesLayout(generate = [Generate.DATA])", layoutAs = "@LayoutAs(Generate.VIEW)")),
            "test.MeasurementCharacteristic.measurement is to be handled as the VIEW of test.Measurement by @LayoutAs(Generate.VIEW), but test.Measurement " +
                "generates only DATA. Generate VIEW for test.Measurement, or name one it generates in @LayoutAs",
        )
    }

    @Test
    fun `an order of preference none of which the layout generates is reported`() {
        val compilation = BluetoothCompilation(definitions(layout = "@BytesLayout(generate = [])", layoutAs = "@LayoutAs(Generate.DATA, Generate.VIEW)"))
        val errors = compilation.kspErrors
        val expected = "test.MeasurementCharacteristic.measurement is to be handled as the DATA, else the VIEW of test.Measurement by " +
            "@LayoutAs(Generate.DATA, Generate.VIEW), but none of them can be: its DATA is not generated, and its VIEW is not generated. " +
            "Let test.Measurement generate one that can, or type the value as ByteArray"
        assertEquals(1, errors.count { expected in it }, errors.joinToString("\n"))
        val unannotated = "test.LabelDescriptor.label is typed by test.Measurement, which has no VIEW or DATA a Bluetooth value can be read through: its VIEW is " +
            "not generated, and its DATA is not generated. Let test.Measurement generate one that can, or type the value as ByteArray"
        assertEquals(1, errors.count { unannotated in it }, errors.joinToString("\n"))
    }

    @Test
    fun `an empty or repeated list of generations is reported`() {
        assertOneError(
            BluetoothCompilation(definitions(layoutAs = "@LayoutAs")),
            "test.MeasurementCharacteristic.measurement is annotated @LayoutAs without a generation. Name Generate.VIEW or Generate.DATA, or both in order of preference",
        )
        assertOneError(
            BluetoothCompilation(definitions(layoutAs = "@LayoutAs(Generate.DATA, Generate.VIEW, Generate.DATA)")),
            "test.MeasurementCharacteristic.measurement names Generate.DATA more than once in @LayoutAs(Generate.DATA, Generate.VIEW, Generate.DATA). " +
                "Name each generation once, in order of preference",
        )
    }

    @Test
    fun `a value not typed by a layout is reported`() {
        for ((type, name) in listOf("ByteArray" to "kotlin.ByteArray", "Level" to "test.Level", "Plain" to "test.Plain")) {
            val compilation = BluetoothCompilation(
                definitions(layoutAs = "@LayoutAs(Generate.DATA)", type = type, more = "@Serializable\ndata class Level(val value: Int)\n\ninterface Plain"),
            )
            assertOneError(
                compilation,
                "test.MeasurementCharacteristic.measurement is annotated @LayoutAs, but its type $name is not a @BytesLayout interface, which is what has " +
                    "a VIEW or DATA to handle a value as. Remove @LayoutAs, or type the value by a layout",
            )
        }
    }

    @Test
    fun `a property that is not an attribute's value is reported`() {
        val compilation = BluetoothCompilation(
            bluetoothSource(
                """
                @BytesLayout
                interface Measurement {
                    @Size(Length.`8_BIT`)
                    @Unsigned
                    val bpm: Int
                }

                @BluetoothCharacteristic("2a37")
                interface MeasurementCharacteristic {
                    @Readable
                    val measurement: Measurement

                    @LayoutAs(Generate.DATA)
                    val label: LabelDescriptor
                }

                @BluetoothDescriptor("2901")
                interface LabelDescriptor {
                    @Readable
                    val label: Measurement
                }
                """,
            ),
        )
        assertOneError(compilation, "test.MeasurementCharacteristic.label is annotated @LayoutAs, but its type test.LabelDescriptor is not a @BytesLayout interface")
    }

    @Test
    fun `a nullable value stays reported as nullable`() {
        val compilation = BluetoothCompilation(definitions(layoutAs = "@LayoutAs(Generate.DATA)", type = "Measurement?"))
        assertOneError(compilation, "test.MeasurementCharacteristic.measurement is typed by the nullable layout test.Measurement?")
    }

    @Test
    fun `the view of a layout stuffed as a whole is passed over for its DATA`() {
        for (stuffing in listOf("ByteStuffed", "ByteStuffedCobs", "ByteStuffedSlip", "ByteStuffedXor(escapeByte = 0x7D, delimiter = 0x00)").map {
            "@com.splendo.kaluga.bytes.annotations.$it"
        }) {
            for (layoutAs in listOf("", "@LayoutAs(Generate.VIEW, Generate.DATA)", "@LayoutAs(Generate.DATA)")) {
                val compilation = BluetoothCompilation(definitions(layout = "@BytesLayout\n$stuffing", layoutAs = layoutAs))
                assertEquals(emptyList(), compilation.kspErrors, "$stuffing $layoutAs")
                assertSerialized(compilation)
            }
        }
    }

    @Test
    fun `the view of a layout stuffed as a whole is reported when the DATA cannot be used instead`() {
        assertOneError(
            BluetoothCompilation(definitions(layout = "@BytesLayout\n@ByteStuffed", layoutAs = "@LayoutAs(Generate.VIEW)")),
            "test.MeasurementCharacteristic.measurement is to be handled as the VIEW of test.Measurement by @LayoutAs(Generate.VIEW), but its VIEW cannot " +
                "read an attribute's bytes in place: it is byte-stuffed as a whole, so its view holds the frame unstuffed. Name Generate.DATA in @LayoutAs instead, " +
                "or type the value as ByteArray",
        )
        val viewOnly = BluetoothCompilation(definitions(layout = "@BytesLayout(generate = [Generate.VIEW])\n@ByteStuffed"))
        val expected = "test.MeasurementCharacteristic.measurement is typed by test.Measurement, which has no VIEW or DATA a Bluetooth value can be read through: its " +
            "VIEW cannot read an attribute's bytes in place: it is byte-stuffed as a whole, so its view holds the frame unstuffed, and its DATA is not " +
            "generated. Let test.Measurement generate one that can, or type the value as ByteArray"
        assertEquals(1, viewOnly.kspErrors.count { expected in it }, viewOnly.kspErrors.joinToString("\n"))
    }

    @Test
    fun `an alias of a layout is handled as its DATA`() {
        val compilation = BluetoothCompilation(definitions(layoutAs = "@LayoutAs(Generate.DATA)", type = "Pulse", more = "typealias Pulse = Measurement"))
        assertEquals(emptyList(), compilation.kspErrors)
        assertSerialized(compilation)
        assertLabelViewed(compilation)
    }

    private fun sealedDefinitions(layoutAs: String) = bluetoothSource(
        """
        @BytesLayout
        sealed interface Reading {
            @BytesLayout
            @SerializedByteValue(1)
            interface Pulse : Reading {
                @Size(Length.`8_BIT`)
                @Unsigned
                val bpm: Int
            }
        }

        @BluetoothCharacteristic("2a38")
        interface ReadingCharacteristic {
            @Readable
            @Notifiable
            $layoutAs
            val reading: Reading

            @Writable
            val written: Reading
        }
        """,
    )

    @Test
    fun `a sealed layout is handled as its DATA or its frame`() {
        val data = BluetoothCompilation(sealedDefinitions("@LayoutAs(Generate.DATA)"))
        assertEquals(emptyList(), data.kspErrors)
        val remote = data.generatedFile("RemoteReadingCharacteristic.kt")
        assertContains(remote, "public val reading: Flow<Reading>\n")
        assertContains(remote, "characteristic.`value`(ReadingData.InterfaceSerializer, format)")
        assertFalse("readingBytes" in remote, remote)
        assertContains(remote, "public suspend fun writeWritten(written: ReadingFrame): GattResponse.WriteResponse")

        val frame = BluetoothCompilation(sealedDefinitions("@LayoutAs(Generate.VIEW)"))
        assertEquals(emptyList(), frame.kspErrors)
        assertContains(frame.generatedFile("RemoteReadingCharacteristic.kt"), "public val reading: Flow<ReadingFrame>\n        get() = readingBytes.map { ReadingFrame(it) }")
    }

    @Test
    fun `the DATA the code names is the one the bytes processor generates`() {
        val compilation = BluetoothCompilation(definitions(layoutAs = "@LayoutAs(Generate.DATA)"), processors = listOf(BytesSymbolProcessorProvider()))
        assertEquals(emptyList(), compilation.kspErrors)
        assertContains(compilation.generatedSources, "public data class MeasurementData(")
        assertContains(compilation.generatedSources, "public object InterfaceSerializer : KSerializer<Measurement>")
        val unresolved = Regex("Unresolved reference '(Measurement\\w*|InterfaceSerializer)'")
        assertEquals(emptyList(), compilation.compilerErrors.filter { unresolved.containsMatchIn(it) })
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
                    interface Viewed {
                        @Size(Length.`8_BIT`)
                        @Unsigned
                        val level: Int
                    }

                    @BytesLayout(generate = [Generate.DATA])
                    interface Serialized {
                        @Size(Length.`8_BIT`)
                        @Unsigned
                        val level: Int
                    }
                    """.trimIndent(),
                ),
            )
            inheritClassPath = true
            messageOutputStream = ByteArrayOutputStream()
            compilerPluginRegistrars = listOf(SerializationComponentRegistrar())
            useKsp2()
            symbolProcessorProviders += BytesSymbolProcessorProvider()
            kspProcessorOptions += "generate" to "DATA,VIEW"
        }.compile()
    }

    private fun crossModule(viewed: String, serialized: String): BluetoothCompilation {
        assertEquals(KotlinCompilation.ExitCode.OK, layouts.exitCode, layouts.messages)
        return BluetoothCompilation(
            bluetoothSource(
                """
                @BluetoothCharacteristic("2a19")
                interface LevelCharacteristic {
                    @Readable
                    @Notifiable
                    $viewed
                    val viewed: test.layouts.Viewed

                    @Writable
                    $serialized
                    val serialized: test.layouts.Serialized
                }
                """,
            ),
            // The other module's layouts generated what it generated, whatever this module's default.
            options = mapOf("generate" to "VIEW"),
            classpaths = listOf(layouts.outputDirectory),
        )
    }

    @Test
    fun `a layout of another module is handled as what that module generated`() {
        val compilation = crossModule(viewed = "@LayoutAs(Generate.DATA)", serialized = "@LayoutAs(Generate.VIEW, Generate.DATA)")
        assertEquals(emptyList(), compilation.kspErrors)
        val remote = compilation.generatedFile("RemoteLevelCharacteristic.kt")
        assertContains(remote, "public val viewed: Flow<Viewed>\n")
        assertContains(remote, "characteristic.`value`(ViewedData.InterfaceSerializer, format)")
        assertContains(remote, "format.encodeToByteArray(SerializedData.InterfaceSerializer, serialized)")
    }

    @Test
    fun `a generation a layout of another module does not have is reported`() {
        assertOneError(
            crossModule(viewed = "", serialized = "@LayoutAs(Generate.VIEW)"),
            "test.LevelCharacteristic.serialized is to be handled as the VIEW of test.layouts.Serialized by @LayoutAs(Generate.VIEW), but " +
                "test.layouts.Serialized, compiled in another module, generated only DATA. Generate VIEW for test.layouts.Serialized in that module, " +
                "or name one it generates in @LayoutAs",
        )
    }
}
