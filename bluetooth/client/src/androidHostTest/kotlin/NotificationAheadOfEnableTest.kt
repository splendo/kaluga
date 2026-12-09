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

import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.content.ContextWrapper
import com.splendo.kaluga.base.test.mock.on
import com.splendo.kaluga.bluetooth.device.ConnectionSettings
import com.splendo.kaluga.bluetooth.device.DefaultDeviceConnectionManager
import com.splendo.kaluga.bluetooth.device.DeviceConnectionManager
import com.splendo.kaluga.bluetooth.device.DeviceWrapper
import com.splendo.kaluga.bluetooth.test.AndroidMockDeviceWrapper
import com.splendo.kaluga.bluetooth.test.MockBluetoothGattWrapper
import com.splendo.kaluga.bluetooth.test.MockCharacteristic
import com.splendo.kaluga.bluetooth.test.MockCharacteristicWrapperImpl
import com.splendo.kaluga.bluetooth.test.MockServiceWrapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Drives [DefaultDeviceConnectionManager] through the callbacks Android calls when a peripheral notifies in the instant
 * it acknowledges a central's subscription: Android was seen to report that notification before the CCCD write.
 */
class NotificationAheadOfEnableTest {

    private companion object {
        const val GATT_SUCCESS = 0
        const val WRITE_NOT_PERMITTED = 0x03
    }

    private class AndroidService(private val uuid: UUID) : BluetoothGattService(uuid, SERVICE_TYPE_PRIMARY) {
        override fun getUuid(): UUID = uuid
    }

    private class AndroidCharacteristic(private val uuid: UUID, private val service: BluetoothGattService) : BluetoothGattCharacteristic(uuid, 0, 0) {
        var currentValue = byteArrayOf()

        override fun getUuid(): UUID = uuid
        override fun getService(): BluetoothGattService = service

        @Deprecated("Deprecated in Java")
        override fun getValue(): ByteArray = currentValue
    }

    private class AndroidDescriptor(private val uuid: UUID, private val characteristic: BluetoothGattCharacteristic) : BluetoothGattDescriptor(uuid, 0) {
        override fun getUuid(): UUID = uuid
        override fun getCharacteristic(): BluetoothGattCharacteristic = characteristic
    }

    private class Connection(val callback: BluetoothGattCallback, val cccdWrites: Channel<Unit>, val characteristic: RemoteCharacteristic) {
        private val androidCharacteristic = AndroidCharacteristic(characteristic.uuid, AndroidService(characteristic.wrapper.service.uuid))

        suspend fun awaitCccdWrite() = withTimeout(1.seconds) { cccdWrites.receive() }

        @Suppress("DEPRECATION")
        fun notify(value: ByteArray) {
            androidCharacteristic.currentValue = value
            callback.onCharacteristicChanged(null, androidCharacteristic)
        }

        fun answerCccdWrite(status: Int) =
            callback.onDescriptorWrite(null, AndroidDescriptor(Descriptor.CLIENT_CHARACTERISTIC_CONFIGURATION_DESCRIPTOR, androidCharacteristic), status)
    }

    private fun connection(block: suspend Connection.(CoroutineScope) -> Unit) = runBlocking {
        val deviceWrapper = AndroidMockDeviceWrapper("device", "device", DeviceWrapper.BondState.NONE, setupMocks = false)
        val gatt = MockBluetoothGattWrapper()
        val cccdWrites = Channel<Unit>(Channel.UNLIMITED)
        gatt.writeDescriptorMock.on().doExecute {
            cccdWrites.trySend(Unit)
            true
        }
        lateinit var callback: BluetoothGattCallback
        deviceWrapper.connectGattMock.on().doExecute { (_, _, gattCallback) ->
            callback = gattCallback
            gatt
        }
        val scope = CoroutineScope(Dispatchers.Default + Job())
        val manager = DefaultDeviceConnectionManager(ContextWrapper(null), deviceWrapper, ConnectionSettings(), scope)
        val connected = Channel<DeviceConnectionManager.Event.Connected>(Channel.UNLIMITED)
        // The device answers an action from the manager's completion event.
        scope.launch {
            manager.events.collect {
                when (it) {
                    is DeviceConnectionManager.Event.Connected -> connected.send(it)
                    is DeviceConnectionManager.Event.CompletedAction<*> -> it.complete()
                    else -> Unit
                }
            }
        }
        manager.connect()
        callback.onConnectionStateChange(null, 0, BluetoothProfile.STATE_CONNECTED)
        withTimeout(5.seconds) { connected.receive() }
        val characteristic = MockCharacteristic(
            MockCharacteristicWrapperImpl(
                properties = setOf(CharacteristicProperty.Notify),
                service = MockServiceWrapper(),
                descriptorUUIDs = listOf(Descriptor.CLIENT_CHARACTERISTIC_CONFIGURATION_DESCRIPTOR),
            ),
        ) { scope.launch { manager.performAction(it.action) } }
        try {
            Connection(callback, cccdWrites, characteristic).block(scope)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun aNotificationReportedBeforeTheCccdWriteReachesTheSubscriber() = connection { scope ->
        val received = Channel<ByteArray>(Channel.UNLIMITED)
        val subscribed = scope.async { characteristic.subscribe { received.trySend(it) } }
        awaitCccdWrite()
        notify(byteArrayOf(1))
        answerCccdWrite(GATT_SUCCESS)

        assertIs<RemoteCharacteristic.SubscriptionResult.DidSubscribe>(withTimeout(1.seconds) { subscribed.await() })
        assertContentEquals(byteArrayOf(1), withTimeout(1.seconds) { received.receive() })
        notify(byteArrayOf(2))
        assertContentEquals(byteArrayOf(2), withTimeout(1.seconds) { received.receive() })
    }

    @Test
    fun aFailedEnableStopsRoutingNotifications() = connection { scope ->
        val failed = scope.async { characteristic.subscribe { } }
        awaitCccdWrite()
        answerCccdWrite(WRITE_NOT_PERMITTED)
        assertIs<RemoteCharacteristic.SubscriptionResult.FailedToSubscribe>(withTimeout(1.seconds) { failed.await() })

        // Routed to the characteristic, this would be replayed to the next subscriber as its last value.
        notify(byteArrayOf(1))
        val received = Channel<ByteArray>(Channel.UNLIMITED)
        val subscribed = scope.async { characteristic.subscribe { received.trySend(it) } }
        awaitCccdWrite()
        answerCccdWrite(GATT_SUCCESS)
        assertIs<RemoteCharacteristic.SubscriptionResult.DidSubscribe>(withTimeout(1.seconds) { subscribed.await() })
        assertNull(withTimeoutOrNull(200.milliseconds) { received.receive() })
    }
}
