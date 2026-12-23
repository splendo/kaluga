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

import com.splendo.kaluga.bluetooth.codegen.BluetoothCodegenOptions
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * `@DecodeAs` on a value decoded through the `BytesFormat`: SAFE reports the bytes a device sends that do not hold the
 * value rather than raising what rejected them, and STRICT, the default, raises it as before.
 */
@OptIn(ExperimentalCompilerApi::class)
class DecodeAsTest {

    private fun definitions(decodeAs: String = "", type: String = "Level") = bluetoothSource(
        """
        @Serializable
        data class Level(val percentage: Int)

        @BluetoothCharacteristic("2a19")
        interface LevelCharacteristic {
            @Readable
            @Writable
            @Notifiable
            $decodeAs
            val level: $type
        }
        """,
    )

    private fun remote(decodeAs: String = "", options: Map<String, String> = emptyMap()) =
        BluetoothCompilation(definitions(decodeAs), options = options).let { it to it.generatedFile("RemoteLevelCharacteristic.kt") }

    @Test
    fun `a value is decoded STRICT without the annotation`() {
        val (compilation, remote) = remote()
        assertEquals(emptyList(), compilation.kspErrors)
        assertContains(remote, "public val level: Flow<Level>\n")
        assertContains(remote, "characteristic.`value`(format.serializer<Level>(), format)")
        assertContains(remote, "format.decodeFromByteArray(format.serializer<Level>(), readResult.value)")
        assertFalse("safeDecode" in remote, remote)
        assertFalse("BytesResult" in remote, remote)
    }

    @Test
    fun `STRICT states what a value without the annotation is decoded as`() {
        val (annotated, annotatedRemote) = remote("@DecodeAs(Decoding.STRICT)")
        assertEquals(emptyList(), annotated.kspErrors)
        assertEquals(remote().second, annotatedRemote)
    }

    @Test
    fun `SAFE notifies and reads the bytes a device sends that do not hold the value`() {
        val (compilation, remote) = remote("@DecodeAs(Decoding.SAFE)")
        assertEquals(emptyList(), compilation.kspErrors)

        assertContains(remote, "public val level: Flow<BytesResult<Level>>\n")
        assertContains(remote, "characteristic.safeValue(format.serializer<Level>(), format)")
        assertContains(remote, "format.safeDecode(format.serializer<Level>(), readResult.value)")
        assertContains(remote, "LevelCharacteristicReadResponse.InvalidData(decoded.actual, decoded.error)")
        // A write still takes the value itself.
        assertContains(remote, "public suspend fun writeLevel(level: Level): GattResponse.WriteResponse")

        val response = compilation.generatedFile("LevelCharacteristicReadResponse.kt")
        assertContains(response, "public data class InvalidData(")
        assertContains(response, "public val `actual`: ByteArray")
        assertContains(response, "public val error: SerializationException")
        // Success still holds the value, so only a read that decoded has one.
        assertContains(response, "public val response: Level,\n")
    }

    @Test
    fun `the module default decides a value without the annotation`() {
        val (safeByDefault, remote) = remote(options = mapOf(BluetoothCodegenOptions.DECODING to "SAFE"))
        assertEquals(emptyList(), safeByDefault.kspErrors)
        assertContains(remote, "public val level: Flow<BytesResult<Level>>\n")

        val (strictAgain, strictRemote) = remote("@DecodeAs(Decoding.STRICT)", mapOf(BluetoothCodegenOptions.DECODING to "SAFE"))
        assertEquals(emptyList(), strictAgain.kspErrors)
        assertContains(strictRemote, "public val level: Flow<Level>\n")
    }

    @Test
    fun `an unknown module default is reported`() {
        val compilation = BluetoothCompilation(definitions(), options = mapOf(BluetoothCodegenOptions.DECODING to "LENIENT"))
        assertEquals(
            1,
            compilation.kspErrors.count {
                "The decoding option of the Bluetooth processor is \"LENIENT\", which is not a Decoding. " +
                    "Set it to STRICT or SAFE, or leave it out for STRICT" in it
            },
            compilation.kspErrors.joinToString("\n"),
        )
    }

    @Test
    fun `SAFE on a value that is not decoded is reported`() {
        val bytes = BluetoothCompilation(definitions("@DecodeAs(Decoding.SAFE)", type = "ByteArray"))
        assertEquals(
            1,
            bytes.kspErrors.count {
                "test.LevelCharacteristic.level is annotated @DecodeAs(Decoding.SAFE), but it is typed as ByteArray, which is the attribute's bytes " +
                    "themselves rather than a value decoded from them, so there is nothing that can reject its bytes. Remove @DecodeAs" in it
            },
            bytes.kspErrors.joinToString("\n"),
        )
    }

    @Test
    fun `SAFE on a value read through a view is reported`() {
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
                    @Notifiable
                    @DecodeAs(Decoding.SAFE)
                    val measurement: Measurement
                }
                """,
            ),
        )
        assertEquals(
            1,
            compilation.kspErrors.count {
                "test.MeasurementCharacteristic.measurement is annotated @DecodeAs(Decoding.SAFE), but it is handled as the VIEW of its layout, " +
                    "which reads the attribute's bytes in place rather than decoding them, so there is nothing that can reject its bytes. " +
                    "Name Generate.DATA in @LayoutAs to have it decoded, or remove @DecodeAs" in it
            },
            compilation.kspErrors.joinToString("\n"),
        )
    }

    @Test
    fun `a layout handled as its DATA can be SAFE`() {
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
                    @Notifiable
                    @LayoutAs(Generate.DATA)
                    @DecodeAs(Decoding.SAFE)
                    val measurement: Measurement
                }
                """,
            ),
        )
        assertEquals(emptyList(), compilation.kspErrors)
        val remote = compilation.generatedFile("RemoteMeasurementCharacteristic.kt")
        assertContains(remote, "public val measurement: Flow<BytesResult<Measurement>>\n")
        assertContains(remote, "characteristic.safeValue(MeasurementData.InterfaceSerializer, format)")
    }
}
