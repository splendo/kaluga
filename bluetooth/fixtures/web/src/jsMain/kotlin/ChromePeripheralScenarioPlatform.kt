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

package com.splendo.kaluga.bluetooth.fixtures

import com.splendo.kaluga.bluetooth.BaseBluetoothClientBuilder
import com.splendo.kaluga.bluetooth.BluetoothClientBuilder
import com.splendo.kaluga.bluetooth.device.ConnectableDevice
import kotlinx.coroutines.delay
import kotlin.test.fail
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

internal actual val peripheralScenarioPlatform: PeripheralScenarioPlatform = ChromePeripheralScenarioPlatform

/**
 * Runs the scenarios against the [TestPeripheral] in Chrome, with Web Bluetooth on the browser's simulated adapter, which
 * the scenario task sets up over Chrome's debugging connection. They run when the Karma configuration of the test run
 * names a [TestPeripheral.Player] as `kalugaBluetooth.testPeripheral`.
 */
object ChromePeripheralScenarioPlatform : PeripheralScenarioPlatform {

    /** Set on the page by the debugging connection once the simulated adapter is in place. */
    private const val DEBUGGING_CONNECTION_FLAG = "kalugaBluetoothDebuggingConnection"

    override val stack = PeripheralScenarioPlatform.Stack.ChromeSimulated

    override val player get() = TestPeripheral.Player.named(karmaSwitch("testPeripheral"))

    override val playerMayChangeAddress = false

    override val playsTestCentral = false

    override val hasBeacon = false

    override fun setUp() {
        if (!hasWebBluetooth()) fail("This browser has no Web Bluetooth")
    }

    // The twin service is not the one the scan filters on, and Web Bluetooth hides a service the page did not ask for.
    override fun clientBuilder(): BaseBluetoothClientBuilder = BluetoothClientBuilder(optionalServices = listOf(TestPeripheral.twinService, TestPeripheral.extraService))

    // Until the debugging connection simulates the adapter, a scan would reach the machine's own.
    override suspend fun awaitScanStart() {
        val start = TimeSource.Monotonic.markNow()
        while (!flag(DEBUGGING_CONNECTION_FLAG)) {
            if (start.elapsedNow() > 2.minutes) fail("No debugging connection set up the simulated adapter within 2 minutes")
            delay(100.milliseconds)
        }
    }

    // Chrome's link is gone once gatt.disconnect() returns.
    override suspend fun awaitLinkClosed(device: ConnectableDevice) = Unit

    override fun log(message: String) {
        println("[PeripheralTest] $message")
    }
}

private fun hasWebBluetooth(): Boolean = js("typeof navigator !== 'undefined' && !!navigator.bluetooth").unsafeCast<Boolean>()

private fun flag(name: String): Boolean = js("globalThis")[name] == true

private fun karmaSwitch(name: String): String? {
    val switches = js("globalThis.__karma__ && globalThis.__karma__.config.kalugaBluetooth")
    return if (switches) switches[name] as? String else null
}
