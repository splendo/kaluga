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

import com.splendo.kaluga.bluetooth.fixtures.TestCentral.Instruction
import kotlinx.coroutines.flow.first
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The server generated from [TestCentralDevice] by the Bluetooth code generator: it notifies the central's messages
 * and takes its reports through the generated characteristics, which hold them as views of the control protocol.
 */
object CentralGeneratedServerScenarios : CentralScenarios() {

    val notifiesThroughTheGeneratedServer by generatedServerScenario { server ->
        val notify = server.test.notify
        assertEquals(0, status(Instruction.Subscribe(TestCentral.NOTIFY)))
        within(10.seconds, "subscribed") { notify.valueSubscribers.first { it.isNotEmpty() } }
        assertTrue(notify.notifyAllValueChanged(byteArrayOf(0x31, 0x32)))
        val (target, value) = within(10.seconds, "notification at the central") { forwarded.receive() }
        assertEquals(TestCentral.NOTIFY, target)
        assertContentEquals(byteArrayOf(0x31, 0x32), value)

        assertEquals(0, status(Instruction.Unsubscribe(TestCentral.NOTIFY)))
        within(10.seconds, "unsubscribed") { notify.valueSubscribers.first { it.isEmpty() } }
    }
}
