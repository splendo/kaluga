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

import com.splendo.kaluga.bluetooth.GattResponse
import com.splendo.kaluga.bluetooth.fixtures.TestCentral.Instruction
import com.splendo.kaluga.bluetooth.fixtures.TestCentral.Report
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * Notifications from the server to a subscribed central.
 */
object CentralNotificationScenarios : CentralScenarios() {

    // Client Characteristic Configuration values.
    private const val NONE = 0x0000
    private const val NOTIFICATIONS = 0x0001
    private const val INDICATIONS = 0x0002

    // Declared before the scenarios, which read it as they are created.
    private val configures = setOf(TestCentral.Capability.ConfigureNotifications)
    private val HELD = 3.seconds
    private val holding = setOf(TestCentral.Capability.ConfigureNotifications, TestCentral.Capability.HoldConfirmations)

    // Bounds around the ATT transaction timeout: past NOT_AT_ONCE it was no answer at once, and TIMED_OUT leaves a loaded
    // run room while staying under CENTRAL_DISCONNECTS, where the central ends the link itself.
    private val NOT_AT_ONCE = 20.seconds
    private val TIMED_OUT = 60.seconds
    private val CENTRAL_DISCONNECTS = 65.seconds

    val notifiesASubscribedCentral by scenario {
        assertEquals(0, status(Instruction.Subscribe(TestCentral.NOTIFY)))
        assertEquals(listOf(central), within(10.seconds, "subscribed") { notify.subscribedDevices.first { it.isNotEmpty() } })
        assertTrue(notify.notifyAll(byteArrayOf(0x21, 0x22)))
        val (target, value) = within(10.seconds, "notification at the central") { forwarded.receive() }
        assertEquals(TestCentral.NOTIFY, target)
        assertContentEquals(byteArrayOf(0x21, 0x22), value)

        assertEquals(0, status(Instruction.Unsubscribe(TestCentral.NOTIFY)))
        assertEquals(emptyList(), within(10.seconds, "unsubscribed") { notify.subscribedDevices.first { it.isEmpty() } })
    }

    val disconnectEndsTheSubscription by scenario {
        assertEquals(0, status(Instruction.Subscribe(TestCentral.NOTIFY)))
        within(10.seconds, "subscribed") { notify.subscribedDevices.first { it.isNotEmpty() } }
        assertEquals(0, status(Instruction.Disconnect))
        awaitCentralDisconnected()
        assertEquals(emptyList(), within(10.seconds, "subscription ended") { notify.subscribedDevices.first { it.isEmpty() } })
        assertEquals(emptyList(), control.subscribedDevices.value)
    }

    val repeatedEnableSubscribesOnce by scenario {
        assertEquals(0, status(Instruction.Subscribe(TestCentral.NOTIFY)))
        within(10.seconds, "subscribed") { notify.subscribedDevices.first { it.isNotEmpty() } }
        assertEquals(0, status(Instruction.Subscribe(TestCentral.NOTIFY)))
        assertEquals(listOf(central), notify.subscribedDevices.value)
        assertEquals(0, status(Instruction.Disconnect))
        awaitCentralDisconnected()
        assertEquals(emptyList(), within(10.seconds, "subscription ended") { notify.subscribedDevices.first { it.isEmpty() } })
    }

    val notifyConfigurationReceivesNotifications by scenario(requires = configures) {
        assertEquals(0, status(Instruction.Configure(TestCentral.BOTH, NOTIFICATIONS)))
        assertEquals(CentralSession.Subscription(TestCentral.BOTH, subscribed = true), nextSubscription())
        assertArrives(byteArrayOf(0x31), Report.Forwarded.NOTIFICATION)
    }

    val indicateConfigurationReceivesIndications by scenario(requires = configures) {
        assertEquals(0, status(Instruction.Configure(TestCentral.BOTH, INDICATIONS)))
        assertEquals(CentralSession.Subscription(TestCentral.BOTH, subscribed = true), nextSubscription())
        assertArrives(byteArrayOf(0x32), Report.Forwarded.INDICATION)
    }

    val switchingToIndicationsKeepsOneSubscription by scenario(requires = configures) {
        assertEquals(0, status(Instruction.Configure(TestCentral.BOTH, NOTIFICATIONS)))
        assertEquals(CentralSession.Subscription(TestCentral.BOTH, subscribed = true), nextSubscription())
        assertArrives(byteArrayOf(0x33), Report.Forwarded.NOTIFICATION)

        assertEquals(0, status(Instruction.Configure(TestCentral.BOTH, INDICATIONS)))
        assertArrives(byteArrayOf(0x34), Report.Forwarded.INDICATION)
        assertNull(withTimeoutOrNull(1.seconds) { subscriptions.receive() }, "the switch was reported as another subscription")
        assertEquals(listOf(central), both.subscribedDevices.value)

        assertEquals(0, status(Instruction.Configure(TestCentral.BOTH, NONE)))
        assertEquals(CentralSession.Subscription(TestCentral.BOTH, subscribed = false), nextSubscription())
        assertEquals(emptyList(), both.subscribedDevices.value)
        assertTrue(both.notifyAll(byteArrayOf(0x35)))
        assertNull(withTimeoutOrNull(1.seconds) { forwarded.receive() }, "a value arrived after the subscription ended")
        assertNull(withTimeoutOrNull(1.seconds) { subscriptions.receive() }, "the end of the subscription was reported twice")
    }

    val notifyOnlyCharacteristicRefusesIndications by scenario(requires = configures) {
        assertRefused(TestCentral.NOTIFY, INDICATIONS)
    }

    val indicateOnlyCharacteristicRefusesNotifications by scenario(requires = configures) {
        assertRefused(TestCentral.INDICATE, NOTIFICATIONS)
    }

    val indicationReturnsOnceConfirmed by scenario(requires = holding) {
        indicate()
        assertEquals(0, status(Instruction.HoldConfirmation(HELD.inWholeMilliseconds.toInt(), Instruction.HoldConfirmation.CONFIRM)))
        assertSent(true, byteArrayOf(0x41))
        val confirmedAtAnswer = confirming.tryReceive().isSuccess
        when (platform.stack) {
            PeripheralScenarioPlatform.Stack.Android -> assertTrue(confirmedAtAnswer, "answered before the central confirmed")

            // CoreBluetooth reports no confirmation: the value is sent once it is queued.
            PeripheralScenarioPlatform.Stack.CoreBluetooth -> {
                assertFalse(confirmedAtAnswer, "answered once the central confirmed")
                within(10.seconds, "the central confirmed") { confirming.receive() }
            }
        }
        assertEquals(Report.Forwarded.INDICATION, within(10.seconds, "value at the central") { forwarded.receive() }.kind)
    }

    val notificationDoesNotWaitForAConfirmation by scenario(requires = holding) {
        assertEquals(0, status(Instruction.Configure(TestCentral.BOTH, NOTIFICATIONS)))
        nextSubscription()
        assertEquals(0, status(Instruction.HoldConfirmation(0, Instruction.HoldConfirmation.KEEP)))
        // Were it sent as an indication, the notify would wait as long as the link lasts.
        assertSent(true, byteArrayOf(0x42))
        assertEquals(Report.Forwarded.NOTIFICATION, within(10.seconds, "value at the central") { forwarded.receive() }.kind)
    }

    val secondIndicationWaitsForTheFirstConfirmation by scenario(requires = holding) {
        indicate()
        assertEquals(0, status(Instruction.HoldConfirmation(HELD.inWholeMilliseconds.toInt(), Instruction.HoldConfirmation.CONFIRM)))
        val first = scope.async { both.notifyAll(byteArrayOf(0x43)) }
        // The central forwards the first value while it holds back the confirmation.
        assertContentEquals(byteArrayOf(0x43), within(10.seconds, "first value at the central") { forwarded.receive() }.value)
        val secondSent = within(20.seconds, "second notify") { both.notifyAll(byteArrayOf(0x44)) }
        // One indication is outstanding at a time: the second leaves once the first is confirmed.
        assertTrue(confirming.tryReceive().isSuccess, "the second indication answered before the first was confirmed")
        assertTrue(within(10.seconds, "first notify") { first.await() } && secondSent)
        assertContentEquals(byteArrayOf(0x44), within(10.seconds, "second value at the central") { forwarded.receive() }.value)
    }

    val linkDropWithAnUnconfirmedIndication by scenario(requires = holding) {
        indicate()
        assertEquals(0, status(Instruction.HoldConfirmation(1000, Instruction.HoldConfirmation.DISCONNECT)))
        when (platform.stack) {
            // The link drop ends the subscription, which answers the notify.
            PeripheralScenarioPlatform.Stack.Android -> assertSent(false, byteArrayOf(0x45))

            PeripheralScenarioPlatform.Stack.CoreBluetooth -> assertSent(true, byteArrayOf(0x45))
        }
        awaitCentralDisconnected()
    }

    val unconfirmedIndication by scenario(timeout = 150.seconds, requires = holding) {
        indicate()
        // The central ends the link itself well after the ATT transaction timeout, as nothing else may.
        assertEquals(0, status(Instruction.HoldConfirmation(CENTRAL_DISCONNECTS.inWholeMilliseconds.toInt(), Instruction.HoldConfirmation.DISCONNECT)))
        // The wall clock: a monotonic one stands still while a device sleeps, which a phone does during this wait.
        val start = Clock.System.now()
        when (platform.stack) {
            // Android sends nothing more to the central until the confirmation: the notify fails after the ATT transaction
            // timeout. Some Android stacks end the link themselves then; others keep it until the central ends it.
            PeripheralScenarioPlatform.Stack.Android -> {
                assertEquals(false, within(TIMED_OUT, "the notify") { both.notifyAll(byteArrayOf(0x46)) })
                val took = Clock.System.now() - start
                assertTrue(took >= NOT_AT_ONCE, "answered after $took")
                within(CENTRAL_DISCONNECTS, "the link ended") { while (isCentralConnected()) delay(100) }
            }

            // CoreBluetooth sends the value once it is queued, and ends the link itself after the ATT transaction timeout.
            PeripheralScenarioPlatform.Stack.CoreBluetooth -> {
                assertTrue(both.notifyAll(byteArrayOf(0x46)))
                within(TIMED_OUT, "the link ended") { while (isCentralConnected()) delay(100) }
                val ended = Clock.System.now() - start
                assertTrue(ended >= NOT_AT_ONCE, "the link ended after $ended")
            }
        }
    }

    private suspend fun CentralSession.assertSent(expected: Boolean, value: ByteArray) {
        assertEquals(expected, within(20.seconds, "notifyAll") { both.notifyAll(value) }, "the answer to notifyAll")
    }

    private suspend fun CentralSession.indicate() {
        assertEquals(0, status(Instruction.Configure(TestCentral.BOTH, INDICATIONS)))
        assertEquals(CentralSession.Subscription(TestCentral.BOTH, subscribed = true), nextSubscription())
    }

    private suspend fun CentralSession.nextSubscription() = within(10.seconds, "subscription reported") { subscriptions.receive() }

    private suspend fun CentralSession.assertArrives(value: ByteArray, kind: Int) {
        assertTrue(both.notifyAll(value))
        val arrived = within(10.seconds, "value at the central") { forwarded.receive() }
        assertEquals(TestCentral.BOTH, arrived.target)
        assertContentEquals(value, arrived.value)
        assertEquals(kind, arrived.kind, "kind of what arrived (1 notification, 2 indication)")
    }

    private suspend fun CentralSession.assertRefused(target: Int, value: Int) {
        val expected = when (platform.stack) {
            PeripheralScenarioPlatform.Stack.Android -> GattResponse.ClientCharacteristicConfigurationDescriptorImproperlyConfigured.statusCode

            // CoreBluetooth answers the descriptor itself, with a code of its own outside the ATT errors.
            PeripheralScenarioPlatform.Stack.CoreBluetooth -> 0xF5
        }
        assertEquals(expected, status(Instruction.Configure(target, value)), "status of the refused configuration")
        assertNull(withTimeoutOrNull(1.seconds) { subscriptions.receive() }, "the refused configuration subscribed the central")
    }
}
