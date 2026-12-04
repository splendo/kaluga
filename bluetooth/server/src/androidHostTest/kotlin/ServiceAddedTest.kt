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

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattService
import com.splendo.kaluga.bluetooth.test.randomUUID
import com.splendo.kaluga.logging.LogLevel
import com.splendo.kaluga.logging.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * How the Android server learns that a service was added: from the platform's report of that add, which arrives on
 * another thread after addService returned.
 */
class ServiceAddedTest {

    private object Quiet : Logger {
        override fun log(level: LogLevel, tag: String?, throwable: Throwable?, message: (() -> String)?) = Unit
    }

    private val callback = KalugaBluetoothGattServerCallback(Quiet, Dispatchers.Unconfined)
    private val service = BluetoothGattService(randomUUID(), BluetoothGattService.SERVICE_TYPE_PRIMARY)
    private val identity = GattServiceIdentity(service)

    @Test
    fun addingAServiceAgainWaitsForItsOwnReport() = runBlocking {
        assertTrue(callback.addService(identity) { report(BluetoothGatt.GATT_SUCCESS) })
        // Added again, as the server does when Bluetooth comes back on, and refused this time.
        assertFalse(withTimeout(1.seconds) { callback.addService(identity) { report(BluetoothGatt.GATT_FAILURE) } })
    }

    @Test
    fun anAddThePlatformRefusesAtOnceFails() = runBlocking {
        assertFalse(withTimeout(1.seconds) { callback.addService(identity) { false } })
    }

    private fun kotlinx.coroutines.CoroutineScope.report(status: Int): Boolean {
        launch {
            delay(20.milliseconds)
            callback.onServiceAdded(status, service)
        }
        return true
    }
}
