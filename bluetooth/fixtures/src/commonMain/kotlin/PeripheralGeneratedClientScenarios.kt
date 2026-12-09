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
import com.splendo.kaluga.bluetooth.fixtures.TestPeripheral.Capability
import com.splendo.kaluga.bluetooth.fixtures.TestPeripheral.Command
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/**
 * The client generated from [TestPeripheralDevice] by the Bluetooth code generator: it reads, writes and is notified of
 * the data characteristic, and writes commands to the control characteristic as frames of the control protocol.
 */
object PeripheralGeneratedClientScenarios : PeripheralScenarios() {

    val readsWritesAndNotifiesThroughTheGeneratedClient by scenario(requires = setOf(Capability.Notify)) {
        connectAndDiscover()
        val main = within(10.seconds, "generated client") { TestPeripheralDeviceClient.bluetooth(client, device.identifier).filterNotNull().first() }.main
        assertEquals<GattResponse>(GattResponse.ReadSuccess(TestPeripheral.initialValue), within(10.seconds, "read") { main.data.readValue() })
        assertEquals<GattResponse>(GattResponse.WriteSuccess.Acknowledged, within(10.seconds, "write") { main.data.writeValue(byteArrayOf(4, 5)) })
        assertEquals<GattResponse>(GattResponse.ReadSuccess(byteArrayOf(4, 5)), within(10.seconds, "read back") { main.data.readValue() })

        val notifications = Channel<ByteArray>(Channel.UNLIMITED)
        val collector = scope.launch { main.data.value.collect { notifications.trySend(it) } }
        try {
            within(10.seconds, "subscribed") { main.data.isNotifying.first { it } }
            val command = TestPeripheralCommandFrame.encode(Command.Notify(byteArrayOf(7, 7)))
            assertEquals<GattResponse>(GattResponse.WriteSuccess.Acknowledged, within(10.seconds, "command") { main.control.writeCommand(command) })
            assertContentEquals(byteArrayOf(7, 7), within(10.seconds, "notification") { notifications.receive() })
        } finally {
            collector.cancel()
        }
    }
}
