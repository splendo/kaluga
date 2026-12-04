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

package com.splendo.kaluga.bluetooth.server

import com.splendo.kaluga.bluetooth.Service
import com.splendo.kaluga.bluetooth.UUID
import com.splendo.kaluga.bluetooth.test.randomUUID
import com.splendo.kaluga.logging.LogLevel
import com.splendo.kaluga.logging.Logger
import com.splendo.kaluga.bluetooth.uuidString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import platform.CoreBluetooth.CBMutableService
import platform.CoreBluetooth.CBUUID
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalNativeApi::class, NativeRuntimeApi::class)
class KalugaCBPeripheralManagerDelegateTest {

    private class RecordingLogger : Logger {
        val warnings = mutableListOf<String>()

        override fun log(level: LogLevel, tag: String?, throwable: Throwable?, message: (() -> String)?) {
            if (level == LogLevel.WARN) message?.invoke()?.let(warnings::add)
        }
    }

    private fun KalugaCBPeripheralManagerDelegate.notifiableService(serviceUuid: UUID, characteristicUuid: UUID): LocalService = LocalServiceDSL(
        serviceUuid,
        Service.Type.PRIMARY,
        { _, _, _ -> true },
        ::registerReadAction,
        ::registerWriteAction,
        { registerSubscriptionActions(this) },
        { null },
        DefaultLocalServiceWrapperBuilder(),
    ).apply {
        characteristic(characteristicUuid) { notifiable(onSubscribe = {}, onUnsubscribe = {}) }
    }.build()

    // Removed in a function of its own, so no local of the test still refers to it.
    private fun KalugaCBPeripheralManagerDelegate.removedCharacteristic(remove: KalugaCBPeripheralManagerDelegate.(LocalService) -> Unit): WeakReference<LocalCharacteristic> {
        val service = notifiableService(randomUUID(), randomUUID())
        remove(service)
        return WeakReference(service.characteristics.single())
    }

    @Test
    fun aRemovedServiceIsNotHeldByTheDelegate() {
        val delegate = KalugaCBPeripheralManagerDelegate(RecordingLogger(), Dispatchers.Unconfined)
        val removed = delegate.removedCharacteristic { removeService(it) }
        GC.collect()
        assertNull(removed.value, "the delegate still holds a characteristic of a removed service")
    }

    @Test
    fun removingAllServicesHoldsNoneOfThem() {
        val delegate = KalugaCBPeripheralManagerDelegate(RecordingLogger(), Dispatchers.Unconfined)
        val removed = delegate.removedCharacteristic { removeAllServices() }
        GC.collect()
        assertNull(removed.value, "the delegate still holds a characteristic after all services were removed")
    }

    @Test
    fun addingAServiceAgainWaitsForItsOwnReport() = runBlocking {
        val delegate = KalugaCBPeripheralManagerDelegate(RecordingLogger(), Dispatchers.Unconfined)
        val service = CBMutableService(CBUUID.UUIDWithString(randomUUID().uuidString), primary = true)
        val identity = CBServiceIdentity(service)
        assertTrue(delegate.addService(identity) { report(delegate, service, success = true) })
        // Added again, as the server does when Bluetooth comes back on, and refused this time.
        assertFalse(withTimeout(1.seconds) { delegate.addService(identity) { report(delegate, service, success = false) } })
    }

    @Test
    fun waitingForTheManagerAgainWaitsForItsNextReport() {
        val delegate = KalugaCBPeripheralManagerDelegate(RecordingLogger(), Dispatchers.Unconfined)
        val first = delegate.resetAvailable()
        delegate.handleReadyToUpdateSubscribers()
        assertTrue(first.isCompleted)
        assertFalse(delegate.resetAvailable().isCompleted, "a wait for the manager to be ready again ends at once")
    }

    private fun CoroutineScope.report(delegate: KalugaCBPeripheralManagerDelegate, service: CBMutableService, success: Boolean) {
        launch {
            delay(20.milliseconds)
            delegate.handleServiceAdded(service, success)
        }
    }
}
