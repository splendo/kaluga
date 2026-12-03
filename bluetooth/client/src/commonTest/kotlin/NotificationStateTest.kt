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

package com.splendo.kaluga.bluetooth

import com.splendo.kaluga.base.test.BaseTest
import com.splendo.kaluga.base.test.mock.on
import com.splendo.kaluga.base.test.testBlockingAndCancelScope
import com.splendo.kaluga.bluetooth.device.ConnectableDeviceImpl
import com.splendo.kaluga.bluetooth.device.ConnectableDeviceState
import com.splendo.kaluga.bluetooth.device.ConnectionSettings
import com.splendo.kaluga.bluetooth.device.DeviceInfoImpl
import com.splendo.kaluga.bluetooth.test.ServiceWrapperBuilder
import com.splendo.kaluga.bluetooth.test.characteristic
import com.splendo.kaluga.bluetooth.test.createDeviceWrapper
import com.splendo.kaluga.bluetooth.test.createServiceWrapper
import com.splendo.kaluga.bluetooth.test.descriptor
import com.splendo.kaluga.bluetooth.test.device.MockAdvertisementData
import com.splendo.kaluga.bluetooth.test.device.MockDeviceConnectionManager
import com.splendo.kaluga.bluetooth.test.randomUUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * Which characteristic receives the notifications of a UUID after a request to enable or disable them failed.
 */
class NotificationStateTest : BaseTest() {

    private class Connection(scope: CoroutineScope, private val serviceWrappers: List<RemoteServiceWrapper>) {
        private val deviceWrapper = createDeviceWrapper()
        private val settings = ConnectionSettings(reconnectionSettings = ConnectionSettings.ReconnectionSettings.Never)
        private val managerBuilder = MockDeviceConnectionManager.Builder()
        private val device = ConnectableDeviceImpl(
            deviceWrapper.identifier,
            DeviceInfoImpl(deviceWrapper, rssi = -50, MockAdvertisementData(serviceUUIDs = serviceWrappers.map { it.uuid })),
            settings,
            { managerBuilder.create(deviceWrapper, settings, scope) },
            scope,
        )
        lateinit var manager: MockDeviceConnectionManager
            private set

        suspend fun connect(): List<RemoteService> {
            while (managerBuilder.createdDeviceConnectionManager.isEmpty()) delay(10)
            manager = managerBuilder.createdDeviceConnectionManager.first()
            manager.connectMock.on().doExecute { manager.handleConnect() }
            manager.disconnectMock.on().doExecute { manager.handleDisconnect() }
            assertTrue(device.connect())
            val services = serviceWrappers.map { manager.create(it) }
            device.state.filterIsInstance<ConnectableDeviceState.Connected.NoServices>().first().startDiscovering()
            device.state.filterIsInstance<ConnectableDeviceState.Connected.Discovering>().first()
            manager.discover(services)
            device.state.filterIsInstance<ConnectableDeviceState.Connected.Idle>().first()
            return services
        }

        suspend fun subscribe(characteristic: RemoteCharacteristic, onUpdate: (ByteArray) -> Unit): RemoteCharacteristic.SubscriptionResult = coroutineScope {
            val result = async { characteristic.subscribe(onUpdate) }
            manager.handleCurrentAction()
            result.await()
        }
    }

    private fun test(serviceWrappers: List<RemoteServiceWrapper>, block: suspend CoroutineScope.(Connection) -> Unit) = testBlockingAndCancelScope {
        val connection = Connection(this, serviceWrappers)
        withTimeout(10.seconds) { block(connection) }
    }

    @Test
    fun failedDisableKeepsDeliveringNotifications() = test(listOf(createServiceWrapper(BluetoothFlowTest.defaultService()))) { connection ->
        val characteristic = connection.connect().single().characteristics.single()
        val received = mutableListOf<ByteArray>()
        assertIs<RemoteCharacteristic.SubscriptionResult.DidSubscribe>(connection.subscribe(characteristic) { received += it })

        connection.manager.willActionSucceed = false
        val disable = async { characteristic.disableNotification() }
        connection.manager.handleCurrentAction()
        assertEquals(GattResponse.WriteNotPermitted, disable.await())
        assertTrue(characteristic.isNotifying.value)

        connection.manager.notify(characteristic.uuid, byteArrayOf(1))
        assertContentEquals(byteArrayOf(1), received.singleOrNull(), "the device still notifies, but the subscriber received $received")
    }

    @Test
    fun failedEnableOfATwinKeepsTheNotifyingCharacteristic() {
        val characteristicUuid = randomUUID()
        val twin: ServiceWrapperBuilder.() -> Unit = {
            characteristics {
                characteristic {
                    uuid = characteristicUuid
                    properties += setOf(CharacteristicProperty.Notify)
                    descriptors { descriptor(uuid = randomUUID()) }
                }
            }
        }
        test(listOf(createServiceWrapper(twin), createServiceWrapper(twin))) { connection ->
            val (notifying, failing) = connection.connect().map { it.characteristics.single() }
            val received = mutableListOf<ByteArray>()
            assertIs<RemoteCharacteristic.SubscriptionResult.DidSubscribe>(connection.subscribe(notifying) { received += it })

            connection.manager.willActionSucceed = false
            assertEquals(
                RemoteCharacteristic.SubscriptionResult.FailedToSubscribe(GattResponse.WriteNotPermitted),
                connection.subscribe(failing) {},
            )

            connection.manager.notify(characteristicUuid, byteArrayOf(1))
            assertContentEquals(byteArrayOf(1), received.singleOrNull(), "the notifying characteristic received $received")
        }
    }
}
