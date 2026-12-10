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
import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.core.content.IntentCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.splendo.kaluga.base.ApplicationHolder
import com.splendo.kaluga.bluetooth.device.ConnectableDevice
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal actual val peripheralScenarioPlatform: PeripheralScenarioPlatform = AndroidPeripheralScenarioPlatform

/**
 * Runs the scenarios against the [TestPeripheral] on the emulator's radio. They run when the instrumentation argument
 * [ARGUMENT] names a [TestPeripheral.Player], and [PLAY_CENTRAL_ARGUMENT] `true` plays the test central instead.
 * [PLAYER_ON_ARGUMENT] `android` says the player is kaluga on another Android device.
 */
object AndroidPeripheralScenarioPlatform : PeripheralScenarioPlatform {

    const val ARGUMENT = "netsimPeripheral"
    const val PLAY_CENTRAL_ARGUMENT = "playTestCentral"
    const val PLAYER_ON_ARGUMENT = "playerOn"
    private const val TAG = "PeripheralTest"

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val bluetoothManager by lazy { context.getSystemService(BluetoothManager::class.java) }

    override val stack = PeripheralScenarioPlatform.Stack.Android

    override val player get() = TestPeripheral.Player.named(InstrumentationRegistry.getArguments().getString(ARGUMENT))

    override val playerMayChangeAddress get() =
        player == TestPeripheral.Player.Kaluga && InstrumentationRegistry.getArguments().getString(PLAYER_ON_ARGUMENT) == "android"

    override val playsTestCentral get() = InstrumentationRegistry.getArguments().getString(PLAY_CENTRAL_ARGUMENT) == "true"

    override val hasBeacon = true

    // Granted here rather than by a rule, which would run before the skip on API levels that lack these permissions.
    override fun setUp() {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT).forEach {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, it)
        }
        if (!ApplicationHolder.isInitialized) ApplicationHolder.applicationContext = context
        StayAwake.during(context)
        Links.track(context)
    }

    override fun clientBuilder(): BaseBluetoothClientBuilder = BluetoothClientBuilder(context)

    override suspend fun awaitScanStart() = ScanBudget.take()

    @SuppressLint("MissingPermission")
    override suspend fun awaitLinkClosed(device: ConnectableDevice) {
        while (bluetoothManager.getConnectedDevices(BluetoothProfile.GATT).any { it.address == device.identifier }) delay(100)
        Links.awaitClosed(device.identifier)
    }

    override fun log(message: String) {
        Log.i(TAG, message)
    }
}

/**
 * The links the stack has up, by its broadcasts since the first scenario was set up. `BluetoothManager.getConnectedDevices`
 * lists a device only while the GATT client or server of some app is connected to it, and the stack keeps a link for a
 * moment after its last client left.
 */
private object Links : BroadcastReceiver() {

    private val up = MutableStateFlow(emptySet<String>())
    private var tracking = false

    @Synchronized
    fun track(context: Context) {
        if (tracking) return
        tracking = true
        val changes = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        context.registerReceiver(this, changes)
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        val address = intent?.let { IntentCompat.getParcelableExtra(it, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) }?.address ?: return
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> up.update { it + address }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> up.update { it - address }
        }
    }

    suspend fun awaitClosed(address: String) {
        up.first { address !in it }
    }
}

/**
 * Android allows an app five scan starts in 30 seconds and silently returns no results after that. Every test that
 * starts a scan takes a start from here first, so a whole run stays under that limit.
 */
private object ScanBudget {
    private const val MAX_STARTS = 4
    private val window = 32.seconds
    private val mutex = Mutex()
    private val starts = ArrayDeque<TimeMark>()

    suspend fun take() = mutex.withLock {
        while (true) {
            while (starts.isNotEmpty() && starts.first().elapsedNow() > window) starts.removeFirst()
            if (starts.size < MAX_STARTS) break
            delay(window - starts.first().elapsedNow() + 1.seconds)
        }
        starts.addLast(TimeSource.Monotonic.markNow())
    }
}
