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

import com.splendo.kaluga.bluetooth.server.BluetoothServer
import com.splendo.kaluga.bluetooth.server.ConnectedDevice
import com.splendo.kaluga.bluetooth.server.LocalCharacteristic
import com.splendo.kaluga.bluetooth.server.ServerSettings
import com.splendo.kaluga.bluetooth.CharacteristicProperty
import com.splendo.kaluga.bluetooth.GattResponse
import com.splendo.kaluga.base.singleThreadDispatcher
import com.splendo.kaluga.bytes.serialization.BytesFormat
import com.splendo.kaluga.logging.defaultLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The dispatcher the servers of the scenarios and of [KalugaTestPeripheral] run on. */
internal val serverDispatcher by lazy { singleThreadDispatcher("BluetoothServer") }

/**
 * A [BluetoothServer] serving the [TestCentral] service, and the central connected to it.
 * The central reports each instruction's result, and every notification it receives, by writing to the result characteristic.
 */
class CentralSession(val platform: CentralScenarioPlatform) {

    private val start = TimeSource.Monotonic.markNow()
    private val job = SupervisorJob()
    val scope = CoroutineScope(serverDispatcher + job)

    private val results = Channel<TestCentral.Report.Result>(Channel.UNLIMITED)

    /** A notification or indication the central received, its [kind] one of the `Report.Forwarded` kinds. */
    data class Forwarded(val target: Int, val value: ByteArray, val kind: Int)

    /** A central subscribing ([subscribed]) to or unsubscribing from [target], as the server's onSubscribe and onUnsubscribe report it. */
    data class Subscription(val target: Int, val subscribed: Boolean)

    val forwarded = Channel<Forwarded>(Channel.UNLIMITED)

    /** A [TestCentral.Report.Confirming] for each held confirmation the central sends. */
    val confirming = Channel<Unit>(Channel.UNLIMITED)
    private val ready = Channel<Unit>(Channel.UNLIMITED)
    val subscriptions = Channel<Subscription>(Channel.UNLIMITED)
    val typedWrites = Channel<Record>(Channel.UNLIMITED)
    val typedFailures = Channel<Exception>(Channel.UNLIMITED)
    val rawWrites = Channel<Pair<ByteArray, Int>>(Channel.UNLIMITED)

    lateinit var server: BluetoothServer
        private set
    lateinit var control: LocalCharacteristic.Notifiable
        private set
    lateinit var notify: LocalCharacteristic.Notifiable
        private set

    /** Notifies and indicates, on the server [open] builds. */
    lateinit var both: LocalCharacteristic.Notifiable
        private set

    /** Only indicates, on the server [open] builds. */
    lateinit var indicate: LocalCharacteristic.Notifiable
        private set
    lateinit var central: ConnectedDevice
        private set
    private var nextId = 1

    fun log(message: String) {
        platform.log("${start.elapsedNow().inWholeMilliseconds} ms: $message")
    }

    suspend fun <T> within(duration: Duration, what: String, block: suspend () -> T): T {
        // Wrapped, so a block that returns null is not taken for one that timed out.
        val result = (withTimeoutOrNull(duration) { Result.success(block()) } ?: fail("$what did not finish within $duration")).getOrThrow()
        log("$what -> $result")
        return result
    }

    suspend fun open() {
        server = platform.serverBuilder().createServer(
            { ServerSettings(it, autoRequestPermission = false, autoEnableBluetooth = false, logger = defaultLogger) },
            serverDispatcher + job,
        ) {}
        val service = assertNotNull(
            within(10.seconds, "add the service") {
                server.add(TestCentral.service) {
                    characteristic(TestCentral.control) { notifiable(onSubscribe = {}, onUnsubscribe = {}) }
                    characteristic(TestCentral.result) {
                        writable { _, value, _ ->
                            when (val report = TestCentralReportFrame.wrap(value).value) {
                                is TestCentral.Report.Forwarded -> forwarded.trySend(Forwarded(report.target.toInt(), report.value, report.kind.toInt()))
                                is TestCentral.Report.Result -> results.trySend(report)
                                TestCentral.Report.Confirming -> confirming.trySend(Unit)
                                TestCentral.Report.Ready -> ready.trySend(Unit)
                            }
                            GattResponse.WriteSuccess.Acknowledged
                        }
                    }
                    characteristic(TestCentral.typed) {
                        writable(
                            decode = { BytesFormat.decodeFromByteArray(Record.serializer(), it) },
                            onFailedToWrite = { _, exception ->
                                typedFailures.trySend(exception)
                                GattResponse.ApplicationError(0x80)
                            },
                        ) { _, record ->
                            typedWrites.trySend(record)
                            GattResponse.WriteSuccess.Acknowledged
                        }
                    }
                    characteristic(TestCentral.raw) {
                        writable { _, value, offset ->
                            rawWrites.trySend(value to offset)
                            GattResponse.WriteSuccess.Acknowledged
                        }
                    }
                    characteristic(TestCentral.notify) { reportedNotifiable(TestCentral.NOTIFY, setOf(CharacteristicProperty.Notify)) }
                    characteristic(TestCentral.both) { reportedNotifiable(TestCentral.BOTH, setOf(CharacteristicProperty.Notify, CharacteristicProperty.Indicate)) }
                    characteristic(TestCentral.indicate) { reportedNotifiable(TestCentral.INDICATE, setOf(CharacteristicProperty.Indicate)) }
                }
            },
        )
        control = service.characteristics.first { it.uuid == TestCentral.control } as LocalCharacteristic.Notifiable
        notify = service.characteristics.first { it.uuid == TestCentral.notify } as LocalCharacteristic.Notifiable
        both = service.characteristics.first { it.uuid == TestCentral.both } as LocalCharacteristic.Notifiable
        indicate = service.characteristics.first { it.uuid == TestCentral.indicate } as LocalCharacteristic.Notifiable
        awaitCentral()
    }

    private fun LocalCharacteristic.DSL.reportedNotifiable(target: Int, properties: Set<CharacteristicProperty.Notifiable>) = notifiable(
        properties,
        onSubscribe = { subscriptions.trySend(Subscription(target, subscribed = true)) },
        onUnsubscribe = { subscriptions.trySend(Subscription(target, subscribed = false)) },
    )

    /** Advertises until the central has connected and subscribed to the control characteristic, and says it is ready. */
    suspend fun awaitCentral() {
        assertEquals(true, within(10.seconds, "advertise") { server.advertise { serviceUUIDs(TestCentral.service) } })
        central = within(30.seconds, "central subscribed") { control.subscribedDevices.first { it.isNotEmpty() }.single() }
        server.stopAdvertising()
        within(10.seconds, "central ready") { ready.receive() }
    }

    /**
     * Whether the link is at [mtu] once the central was asked for it: a large one is requested, the default one is
     * there unless the central negotiated another on its own, which a CoreBluetooth central does.
     */
    suspend fun reachMtu(mtu: AttMtu): Boolean = when (mtu) {
        AttMtu.Default -> central.mtu == AttMtu.Default.size

        AttMtu.Large -> {
            val (status, data) = instruct(TestCentral.Instruction.RequestMtu(mtu.size))
            assertEquals(0, status, "MTU request")
            log("the central has an MTU of ${(data[0].toInt() and 0xFF) or (data[1].toInt() and 0xFF shl 8)}")
            within(5.seconds, "MTU at the server") {
                while ((central.mtu ?: 0) <= AttMtu.Default.size) delay(50)
                central.mtu
            }
            true
        }
    }

    /** Sends [instruction] to the central and returns its status and data. */
    suspend fun instruct(instruction: TestCentral.Instruction): Pair<Int, ByteArray> {
        val id = nextId.also { nextId = nextId % 253 + 1 }
        val message = TestCentral.Message(id.toUByte(), instruction)
        assertEquals(true, within(10.seconds, "send $instruction") { control.notifyAll(message.encode()) })
        val result = within(20.seconds, "result of $instruction") { results.receive() }
        assertEquals(id, result.id.toInt(), "result for another instruction")
        return result.status.toInt() to result.data
    }

    suspend fun status(instruction: TestCentral.Instruction): Int = instruct(instruction).first

    /** Stages [bytes] at the central, in as many instructions as it takes. */
    suspend fun stage(bytes: ByteArray) {
        assertEquals(0, status(TestCentral.Instruction.Clear))
        bytes.toList().chunked(TestCentral.STAGE_SIZE).forEach { assertEquals(0, status(TestCentral.Instruction.Stage(it.toByteArray()))) }
    }

    /** Whether the central is connected, told by its subscription to the control characteristic where the platform does not tell. */
    fun isCentralConnected() = ::central.isInitialized && (platform.isConnected(central) ?: control.subscribedDevices.value.contains(central))

    suspend fun awaitCentralDisconnected() = within(20.seconds, "central disconnected") {
        while (isCentralConnected()) delay(100)
    }

    suspend fun close() {
        if (::server.isInitialized) {
            server.stopAdvertising()
            if (isCentralConnected()) {
                withTimeoutOrNull(10.seconds) { instruct(TestCentral.Instruction.Disconnect) } ?: log("disconnect instruction timed out")
                awaitCentralDisconnected()
            }
            server.close()
        }
        scope.cancel()
        job.cancel()
    }
}

/**
 * Scenarios of a [BluetoothServer] against the [TestCentral]. Each opens a server of its own and waits for the central,
 * and is skipped unless the platform says who plays the central, since it has to be started next to the run, when that
 * player lacks a capability the scenario requires, and when the link cannot be brought to the MTU the scenario runs at.
 */
abstract class CentralScenarios : ScenarioGroup<CentralScenario>() {

    protected fun scenario(
        timeout: Duration = Scenario.DEFAULT_TIMEOUT,
        requires: Set<TestCentral.Capability> = emptySet(),
        mtu: AttMtu? = null,
        body: suspend CentralSession.() -> Unit,
    ) = Entry { CentralScenario(this, it, timeout, requires, mtu, body) }
}

/** A scenario of a [BluetoothServer] against the [TestCentral], run at [mtu] when it has one. */
class CentralScenario internal constructor(
    group: CentralScenarios,
    name: String,
    timeout: Duration,
    val requires: Set<TestCentral.Capability>,
    val mtu: AttMtu?,
    private val body: suspend CentralSession.() -> Unit,
) : Scenario(group, name, timeout) {

    override suspend fun run() {
        val platform = centralScenarioPlatform
        val player = platform.player ?: skip("the test central is not running")
        (requires - player.capabilities).firstOrNull()?.let { skip("the test central played by $player cannot ${it.description}") }
        platform.setUp()
        val session = CentralSession(platform)
        try {
            session.within(timeout, "test") {
                session.open()
                if (mtu != null && !session.reachMtu(mtu)) skip("the central negotiated an MTU of ${session.central.mtu} on its own")
                session.body()
            }
        } finally {
            session.close()
        }
    }
}
