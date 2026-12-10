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

import com.splendo.kaluga.bluetooth.requestMtu
import com.splendo.kaluga.bluetooth.discoveredServices
import com.splendo.kaluga.bluetooth.BluetoothClient
import com.splendo.kaluga.bluetooth.GattResponse
import com.splendo.kaluga.bluetooth.RemoteService
import com.splendo.kaluga.bluetooth.UUID
import com.splendo.kaluga.bluetooth.defaultBluetoothClientDispatcher
import com.splendo.kaluga.bluetooth.device.ConnectableDevice
import com.splendo.kaluga.bluetooth.device.ConnectableDeviceState
import com.splendo.kaluga.bluetooth.device.ConnectionSettings
import com.splendo.kaluga.bluetooth.device.DeviceAction
import com.splendo.kaluga.logging.defaultLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * A [BluetoothClient] for the [TestPeripheral], with a log of what the test saw and when.
 * One session serves every test class of a run, so the client scans for the peripheral only once, unless the peripheral
 * comes back under another address.
 */
class PeripheralSession(val platform: PeripheralScenarioPlatform) {

    companion object {
        val shared by lazy { PeripheralSession(peripheralScenarioPlatform) }
        private val READVERTISES = 2.seconds
        private val LINK_CLOSES = 1.seconds
    }

    /** Who plays the peripheral; only asked while a scenario runs, which it does only when somebody does. */
    val player: TestPeripheral.Player get() = checkNotNull(platform.player)

    private val start = TimeSource.Monotonic.markNow()
    private val job = SupervisorJob()
    val scope = CoroutineScope(defaultBluetoothClientDispatcher + job)

    val client = platform.clientBuilder().createClient(coroutineContext = defaultBluetoothClientDispatcher + job)
    val connectionSettings = ConnectionSettings(
        reconnectionSettings = ConnectionSettings.ReconnectionSettings.Never,
        logger = defaultLogger,
        dataLogger = defaultLogger,
    )

    lateinit var device: ConnectableDevice
    private var connected = false
        private set

    class Attributes(val services: List<RemoteService>) {
        val service = services.first { it.uuid == TestPeripheral.service }
        val data = service.characteristic(TestPeripheral.data)
        val control = service.characteristic(TestPeripheral.control)
        val error get() = service.characteristic(TestPeripheral.error)
        val indicate get() = service.characteristic(TestPeripheral.indicate)
        val long get() = service.characteristic(TestPeripheral.long)
        val sink get() = service.characteristic(TestPeripheral.sink)
        val twins get() = services.first { it.uuid == TestPeripheral.twinService }.characteristics

        private fun RemoteService.characteristic(uuid: UUID) = characteristics.first { it.uuid == uuid }
    }

    fun log(message: String) {
        platform.log("${start.elapsedNow().inWholeMilliseconds} ms: $message")
    }

    suspend fun <T> within(duration: Duration, what: String, block: suspend () -> T): T {
        // Wrapped, so a block that returns null is not taken for one that timed out.
        val result = (withTimeoutOrNull(duration) { Result.success(block()) } ?: fail("$what did not finish within $duration")).getOrThrow()
        log("$what -> $result")
        return result
    }

    suspend fun <T> Deferred<T>.answer(what: String, duration: Duration = 10.seconds): T = within(duration, what) { await() }

    /**
     * Finds the peripheral, once for the run unless it may change its address. A kaluga server on an Android phone
     * advertises under a new random address each time it starts advertising, as it does after every link, and neither
     * CoreBluetooth nor Android can connect to the device it found under the old one.
     */
    suspend fun scan() {
        val mayChangeAddress = platform.playerMayChangeAddress
        val found = if (::device.isInitialized) device else null
        if (found != null && !mayChangeAddress) return
        if (found == null) scope.launch { client.devices().collect { } }
        // Only a link makes the peripheral advertise again, so without one the address it was found under still holds.
        val gone = found?.identifier?.takeIf { connected }
        // The peripheral advertises again once it sees the link end, a moment after the client does, and may until then
        // still be found under an address it is about to leave.
        if (connected) delay(READVERTISES)
        connected = false
        platform.awaitScanStart()
        client.startScanning(setOf(TestPeripheral.service), connectionSettings = connectionSettings)
        // Starting a scan drops the devices of the last one, but the list may still hold them when it is first read, and
        // CoreBluetooth may still report the address the peripheral left. So that address only counts once the peripheral
        // advertises there again, as one that keeps its address does, such as the Android emulator on the air.
        device = within(30.seconds, "scan") {
            channelFlow {
                client.devices().collectLatest { devices ->
                    coroutineScope {
                        devices.filter { it !== found }.forEach { candidate ->
                            launch {
                                if (candidate.identifier == gone) candidate.info.drop(1).first()
                                send(candidate)
                            }
                        }
                    }
                }
            }.first()
        }
        client.stopScanning(BluetoothClient.CleanMode.RETAIN_ALL)
    }

    /**
     * Connects at [mtu]. Android exchanges no MTU until the client requests one, so the default takes nothing and a
     * large one a request. CoreBluetooth negotiates the largest on its own, so for the default the peripheral caps the
     * next connection, and this connects again. Where the client cannot request an MTU only the default runs, at
     * whatever the stack uses.
     */
    suspend fun connectAndDiscover(mtu: AttMtu): Attributes = when (platform.stack) {
        PeripheralScenarioPlatform.Stack.Android -> connectAndDiscover().also {
            if (mtu == AttMtu.Large) assertEquals<GattResponse>(GattResponse.MTUSuccess(mtu.size), device.requestMtu(mtu.size).response.answer("MTU request"))
        }

        PeripheralScenarioPlatform.Stack.CoreBluetooth -> {
            if (mtu == AttMtu.Default) {
                connectAndDiscover().send(TestPeripheral.Command.CapMtu(mtu.size))
                disconnect()
            }
            connectAndDiscover().also {
                // CoreBluetooth tells only the longest value the app may write without response, which it caps at the maximum
                // attribute length.
                val reported = minOf(mtu.size, AttMtu.MAX_ATTRIBUTE_LENGTH + 3)
                assertEquals<GattResponse>(GattResponse.MTUSuccess(reported), device.requestMtu(mtu.size).response.answer("MTU request"))
            }
        }

        PeripheralScenarioPlatform.Stack.ChromeSimulated -> connectAndDiscover()
    }

    /** Connects and discovers, and resets the peripheral, which not every player can do on a link of its own. */
    suspend fun connectAndDiscover(): Attributes {
        assertTrue(within(30.seconds, "connect") { device.connect() })
        connected = true
        return Attributes(within(30.seconds, "discover") { device.discoveredServices().first() }).also { it.send(TestPeripheral.Command.Reset) }
    }

    suspend fun Attributes.send(command: TestPeripheral.Command) {
        assertEquals<GattResponse>(GattResponse.WriteSuccess.Acknowledged, within(10.seconds, "command $command") { control.write(command.encode()) })
    }

    suspend fun awaitInFlight(action: DeviceAction<*>, queued: Int = 0) = within(10.seconds, "in flight with $queued queued") {
        device.state.filterIsInstance<ConnectableDeviceState.Connected.HandlingAction>().first { it.action === action && it.nextActions.size == queued }
    }

    suspend fun awaitDisconnected(timeout: Duration = 20.seconds) = within(timeout, "disconnected") { device.state.filterIsInstance<ConnectableDeviceState.Disconnected>().first() }

    /**
     * Waits for the stack to close the link, which it may keep for a moment after it reported the device disconnected. A
     * connection made before that reuses the link, along with any request still held on it, and service discovery then
     * waits for the ATT timeout of that request.
     */
    suspend fun awaitLinkClosed() = within(20.seconds, "link closed") { platform.awaitLinkClosed(device) }

    /**
     * Fails while the link of an earlier scenario is still up. A scenario that connects then gets that link along with
     * the request held on it, and fails in the place of the one that left it.
     */
    suspend fun requireLinkClosed() {
        if (!::device.isInitialized) return
        withTimeoutOrNull(LINK_CLOSES) { platform.awaitLinkClosed(device) }
            ?: fail("the link to the test peripheral is still up after an earlier scenario asked to close it, with whatever that scenario left pending on it")
    }

    /** Disconnects and waits for the stack to close the link, see [awaitLinkClosed]. */
    suspend fun disconnect() {
        if (!::device.isInitialized) return
        withTimeoutOrNull(20.seconds) { device.disconnect() } ?: log("disconnect after the test timed out")
        awaitLinkClosed()
    }
}

/**
 * Scenarios of the client against the [TestPeripheral]. Each runs on the session the scenarios share, connecting as it
 * needs, and is skipped unless the platform says who plays the peripheral, since it has to be started next to the run,
 * and when that player lacks a capability the scenario requires.
 */
abstract class PeripheralScenarios : ScenarioGroup<PeripheralScenario>() {

    protected fun scenario(timeout: Duration = Scenario.DEFAULT_TIMEOUT, requires: Set<TestPeripheral.Capability> = emptySet(), body: suspend PeripheralSession.() -> Unit) =
        Entry { PeripheralScenario(this, it, timeout, requires, mtu = null, body) }

    /** A scenario connected at [mtu], see [PeripheralSession.connectAndDiscover]. */
    protected fun scenarioAt(
        mtu: AttMtu,
        timeout: Duration = Scenario.DEFAULT_TIMEOUT,
        requires: Set<TestPeripheral.Capability> = emptySet(),
        body: suspend PeripheralSession.(PeripheralSession.Attributes) -> Unit,
    ) = Entry { PeripheralScenario(this, it, timeout, requires, mtu) { body(connectAndDiscover(mtu)) } }
}

/** A scenario of the client against the [TestPeripheral], connected at [mtu] when it has one. */
class PeripheralScenario internal constructor(
    group: PeripheralScenarios,
    name: String,
    timeout: Duration,
    val requires: Set<TestPeripheral.Capability>,
    val mtu: AttMtu?,
    private val body: suspend PeripheralSession.() -> Unit,
) : Scenario(group, name, timeout) {

    /** What it needs from the peripheral on [stack]: on CoreBluetooth the default MTU takes a peripheral that can cap it. */
    fun requirements(stack: PeripheralScenarioPlatform.Stack): Set<TestPeripheral.Capability> =
        if (stack == PeripheralScenarioPlatform.Stack.CoreBluetooth && mtu == AttMtu.Default) requires + TestPeripheral.Capability.CapMtu else requires

    override suspend fun run() {
        val platform = peripheralScenarioPlatform
        val player = platform.player ?: skip("the test peripheral is not running")
        (requirements(platform.stack) - player.capabilities).firstOrNull()?.let { skip("the test peripheral played by $player cannot ${it.description}") }
        if (mtu == AttMtu.Large && !platform.stack.canRequestMtu) skip("the client cannot request an MTU on ${platform.stack}")
        platform.setUp()
        val session = PeripheralSession.shared
        session.requireLinkClosed()
        try {
            session.within(timeout, "test") {
                session.scan()
                session.body()
            }
        } finally {
            session.disconnect()
        }
    }
}
