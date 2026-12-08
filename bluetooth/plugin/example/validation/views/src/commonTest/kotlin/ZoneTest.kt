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

package com.splendo.kaluga.bluetooth.views

import com.splendo.kaluga.base.test.BaseTest
import com.splendo.kaluga.base.test.testRunBlocking
import com.splendo.kaluga.bluetooth.CharacteristicProperty
import com.splendo.kaluga.bluetooth.GattResponse
import com.splendo.kaluga.bluetooth.device.Identifier
import com.splendo.kaluga.bluetooth.test.ConnectedMockClient
import com.splendo.kaluga.bluetooth.test.characteristic
import com.splendo.kaluga.bluetooth.test.connectedMockClient
import com.splendo.kaluga.bluetooth.test.randomIdentifier
import com.splendo.kaluga.bluetooth.test.server.MockBluetoothServerBuilder
import com.splendo.kaluga.bluetooth.test.server.MockConnectedDevice
import com.splendo.kaluga.bytes.serialization.BytesFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * One characteristic with two values of [HeartRate], a layout generating both DATA and a view: the zone asks
 * `@LayoutAs(Generate.DATA)` and is serialized as the layout interface, the target keeps the view.
 */
class ZoneTest : BaseTest() {

    private val zoneBytes = BytesFormat.encodeToByteArray(HeartRateData.InterfaceSerializer, HeartRateData(bpm = 72, energy = 300))

    private val stuffedFrame = BytesFormat.encodeToByteArray(FramedData.InterfaceSerializer, FramedData(value = 0xF1.toByte(), values = listOf(0x00, 0xF2.toByte())))

    private suspend fun connect(scope: CoroutineScope): ConnectedMockClient = scope.connectedMockClient {
        uuid = RemoteZoneService.UUID
        characteristics {
            characteristic {
                uuid = RemoteZoneCharacteristic.UUID
                properties += setOf(CharacteristicProperty.Read, CharacteristicProperty.Write, CharacteristicProperty.Notify)
            }
            characteristic {
                uuid = RemoteFrameCharacteristic.UUID
                properties += CharacteristicProperty.Read
            }
        }
    }

    private suspend fun ConnectedMockClient.zone() = ZoneDeviceClient.bluetooth(client, identifier).filterNotNull().first().zoneService.zone

    @Test
    fun theLayoutIsViewedAndSerializedByteForByteAlike() {
        assertContentEquals(HeartRateView(bpm = 72, energy = 300).bytes, zoneBytes)
    }

    @Test
    fun clientDecodesTheReadZone() = testRunBlocking {
        withTimeout(5.seconds) {
            val mock = connect(this)
            try {
                mock.characteristicWrapper(RemoteZoneService.UUID, RemoteZoneCharacteristic.UUID).updateValue(zoneBytes)
                val zone = mock.zone()

                val read = async { zone.readZone() }
                mock.pump()
                val heartRate = assertIs<ZoneCharacteristicReadResponse.Success>(read.await()).response
                assertIs<HeartRateData>(heartRate)
                assertEquals(72, heartRate.bpm)
                assertEquals(300, heartRate.energy)
            } finally {
                mock.close()
            }
        }
    }

    @Test
    fun clientDecodesTheNotifiedZone() = testRunBlocking {
        withTimeout(5.seconds) {
            val mock = connect(this)
            try {
                val zone = mock.zone()

                val notified = async { zone.zone.first() }
                mock.pump()
                mock.connectionManager.notify(RemoteZoneCharacteristic.UUID, zoneBytes)
                assertEquals(HeartRateData(bpm = 72, energy = 300), notified.await())
            } finally {
                mock.close()
            }
        }
    }

    @Test
    fun clientWritesTheTargetViewsOwnBytes() = testRunBlocking {
        withTimeout(5.seconds) {
            val mock = connect(this)
            try {
                val zone = mock.zone()
                val target = HeartRateView(bpm = 150, energy = 0)

                val write = async { zone.writeTarget(target) }
                mock.pump()
                assertIs<GattResponse.WriteSuccess>(write.await())
                assertSame(target.bytes, mock.characteristicWrapper(RemoteZoneService.UUID, RemoteZoneCharacteristic.UUID).value)
            } finally {
                mock.close()
            }
        }
    }

    @Test
    fun clientDecodesAByteStuffedFrame() = testRunBlocking {
        withTimeout(5.seconds) {
            val mock = connect(this)
            try {
                // 0xF1 is escaped inside the frame, which a view over these bytes would read as they are.
                mock.characteristicWrapper(RemoteZoneService.UUID, RemoteFrameCharacteristic.UUID).updateValue(stuffedFrame)
                val frame = ZoneDeviceClient.bluetooth(mock.client, mock.identifier).filterNotNull().first().zoneService.frame

                val read = async { frame.readFrame() }
                mock.pump()
                assertEquals(FramedData(value = 0xF1.toByte(), values = listOf(0x00, 0xF2.toByte())), assertIs<FrameCharacteristicReadResponse.Success>(read.await()).response)
            } finally {
                mock.close()
            }
        }
    }

    private class Delegate(val zone: HeartRate, val frame: Framed = FramedData(value = 0xF1.toByte(), values = listOf(0x00, 0xF2.toByte()))) : LocalZoneCharacteristic.Delegate {
        val targets = mutableListOf<HeartRateView>()

        val server = object : ZoneDeviceServer.Delegate {
            override val zoneServiceDelegate = object : LocalZoneService.Delegate {
                override val zoneDelegate = this@Delegate
                override val frameDelegate = object : LocalFrameCharacteristic.Delegate {
                    override suspend fun LocalFrameCharacteristic.onReadFrame(identifier: Identifier) = FrameCharacteristicReadResponse.Success(frame)
                }
            }
        }

        override suspend fun LocalZoneCharacteristic.onReadZone(identifier: Identifier) = ZoneCharacteristicReadResponse.Success(zone)

        override suspend fun LocalZoneCharacteristic.onWriteTarget(target: HeartRateView, identifier: Identifier): GattResponse.WriteResponse {
            targets += target
            return GattResponse.WriteSuccess.Acknowledged
        }

        override suspend fun LocalZoneCharacteristic.onFailedToWriteTarget(exception: Exception, identifier: Identifier) = GattResponse.ApplicationError(0x80)

        override fun LocalZoneCharacteristic.onSubscribeToZone(identifier: Identifier) = Unit

        override fun LocalZoneCharacteristic.onUnsubscribeToZone(identifier: Identifier) = Unit
    }

    @Test
    fun serverEncodesTheZoneAndWrapsTheWrittenTarget() = testRunBlocking {
        withTimeout(10.seconds) {
            val delegate = Delegate(HeartRateData(bpm = 72, energy = 300))
            val builder = MockBluetoothServerBuilder()
            val server = ZoneDeviceServer.bluetooth(builder, delegate.server)
            val mock = builder.createdServers.last()
            try {
                assertContentEquals(zoneBytes, assertIs<GattResponse.ReadSuccess>(mock.triggerRead(LocalZoneCharacteristic.UUID)).value)
                assertContentEquals(stuffedFrame, assertIs<GattResponse.ReadSuccess>(mock.triggerRead(LocalFrameCharacteristic.UUID)).value)

                val target = HeartRateView(bpm = 160, energy = 1).bytes
                assertIs<GattResponse.WriteSuccess>(mock.triggerWrite(LocalZoneCharacteristic.UUID, target))
                assertSame(target, delegate.targets.single().bytes)

                mock.subscribe(LocalZoneCharacteristic.UUID, MockConnectedDevice())
                assertTrue(server.zoneService.zone.notifyAllZoneChanged(HeartRateData(bpm = 80, energy = 301)))
            } finally {
                server.close()
            }
        }
    }

    @Test
    fun simulatedClientAndServerPassTheZoneAndTheTargetAsTheyAre() = testRunBlocking {
        withTimeout(5.seconds) {
            val delegate = Delegate(HeartRateData(bpm = 72, energy = 300))
            val server = ZoneDeviceServer.simulated(delegate.server)
            try {
                val zone = ZoneDeviceClient.simulated(randomIdentifier(), server).zoneService.zone

                assertSame(delegate.zone, assertIs<ZoneCharacteristicReadResponse.Success>(zone.readZone()).response)

                val target = HeartRateView(bpm = 170, energy = 2)
                assertIs<GattResponse.WriteSuccess>(zone.writeTarget(target))
                assertSame(target.bytes, delegate.targets.single().bytes)

                val notified = async(start = CoroutineStart.UNDISPATCHED) { zone.zone.first() }
                val changed = HeartRateData(bpm = 90, energy = 3)
                assertTrue(server.zoneService.zone.notifyAllZoneChanged(changed))
                assertSame(changed, notified.await())
            } finally {
                server.close()
            }
        }
    }
}
