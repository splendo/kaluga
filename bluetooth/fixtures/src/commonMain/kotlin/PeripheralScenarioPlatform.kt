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
import com.splendo.kaluga.bluetooth.device.ConnectableDevice

/** The platform the scenarios against the [TestPeripheral] run on. */
internal expect val peripheralScenarioPlatform: PeripheralScenarioPlatform

/** What the scenarios against the [TestPeripheral] need from the platform they run on. */
interface PeripheralScenarioPlatform {

    /**
     * The Bluetooth stacks the scenarios run on, for the scenarios where they answer differently, and whether the client
     * can request an MTU on them.
     */
    enum class Stack(val canRequestMtu: Boolean) {
        Android(canRequestMtu = true),
        CoreBluetooth(canRequestMtu = true),

        /** Web Bluetooth in Chrome on its simulated adapter, which has no ATT bearer: no MTU, and each value whole. */
        ChromeSimulated(canRequestMtu = false),
    }

    val stack: Stack

    /** Who plays the [TestPeripheral] next to this test run, or `null` when nobody does: the scenarios are skipped then. */
    val player: TestPeripheral.Player?

    /**
     * Whether the [player] may advertise under a new address each time it starts advertising, as a kaluga server on
     * Android does on a phone, so a device found under the old address cannot be connected to again.
     */
    val playerMayChangeAddress: Boolean

    /** Whether this test run plays the [com.splendo.kaluga.bluetooth.server.TestCentral] for the server scenarios on another device. */
    val playsTestCentral: Boolean

    /** Whether the beacon of the [TestPeripheral] can advertise next to it, which takes a second controller. */
    val hasBeacon: Boolean

    /** Prepares the platform for a scenario, such as granting the permissions the client needs. */
    fun setUp()

    fun clientBuilder(): BaseBluetoothClientBuilder

    /** Waits until a scan can start without the platform holding back its results. */
    suspend fun awaitScanStart()

    /** Waits until the platform has closed its link to [device], after the client disconnected. */
    suspend fun awaitLinkClosed(device: ConnectableDevice)

    fun log(message: String)
}
