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
import com.splendo.kaluga.bluetooth.fixtures.PeripheralScenarioPlatform.Stack
import com.splendo.kaluga.bluetooth.fixtures.TestPeripheral.Capability
import com.splendo.kaluga.bluetooth.fixtures.TestPeripheral.Command
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * A peripheral that never answers a read. The client has no timeout of its own: the stack gives up after the 30 second
 * ATT timeout, and since a bearer that timed out may not be used again, it drops the link.
 */
object PeripheralUnansweredReadScenarios : PeripheralScenarios() {

    val readThatIsNeverAnswered by scenario(timeout = 150.seconds, requires = setOf(Capability.HoldReadUntilLinkEnds)) {
        val attributes = connectAndDiscover()
        attributes.send(Command.HoldRead())
        val unanswered = attributes.data.startRead()
        awaitInFlight(unanswered)
        val queued = attributes.data.startRead()
        val start = TimeSource.Monotonic.markNow()
        val response = unanswered.response.answer("unanswered read", 60.seconds)
        log("unanswered read failed after ${start.elapsedNow()}")
        // Either way the read is answered as a lost link. CoreBluetooth closes the link without failing the read, so the
        // disconnect answers it. An Android stack may do the same, or fail the read with its GATT_ERROR just before it
        // reports the link as closed, which then is the cause.
        val unavailable = assertIs<GattResponse.DeviceUnavailable>(response)
        when (platform.stack) {
            Stack.Android -> assertTrue(unavailable.cause == null || unavailable.cause == GattResponse.ApplicationError(0x85), "cause ${unavailable.cause}")
            Stack.CoreBluetooth -> assertEquals(null, unavailable.cause)
            Stack.ChromeSimulated -> fail("the simulated peripheral cannot hold a read until the link ends")
        }
        assertIs<GattResponse.DeviceUnavailable>(queued.response.answer("queued read"))
        awaitDisconnected()
        assertTrue(attributes.data.invalidated.isCompleted)

        // The stack reports the link lost when it gives up on the read, before the link is down.
        awaitLinkClosed()
        val reconnected = connectAndDiscover()
        assertEquals<GattResponse>(GattResponse.ReadSuccess(TestPeripheral.initialValue), within(10.seconds, "read after reconnecting") { reconnected.data.read() })
    }
}
