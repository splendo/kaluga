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
import com.splendo.kaluga.bluetooth.RemoteCharacteristic
import com.splendo.kaluga.bluetooth.WriteType
import com.splendo.kaluga.bluetooth.fixtures.PeripheralScenarioPlatform.Stack
import com.splendo.kaluga.bluetooth.fixtures.AttMtu.Companion.MAX_ATTRIBUTE_LENGTH
import com.splendo.kaluga.bluetooth.fixtures.TestPeripheral.Capability
import com.splendo.kaluga.bluetooth.fixtures.TestPeripheral.Command
import com.splendo.kaluga.bluetooth.fixtures.TestPeripheral.counting
import kotlinx.coroutines.channels.Channel
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

/**
 * Values that do not fit in one ATT packet at the default MTU of 23, where a value of more than 22 bytes takes a long
 * read or a long write, each at the default MTU and at the largest one.
 */
object PeripheralLongValueScenarios : PeripheralScenarios() {

    val longReadAtTheDefaultMtu by longRead(AttMtu.Default)

    val longReadAtALargeMtu by longRead(AttMtu.Large)

    private fun longRead(mtu: AttMtu) = scenarioAt(mtu) { attributes ->
        attributes.send(Command.SetLongValue(300))
        assertEquals<GattResponse>(GattResponse.ReadSuccess(counting(300)), within(10.seconds, "long read") { attributes.long.read() })
    }

    val readOfTheMaximumAttributeLengthAtTheDefaultMtu by readOfTheMaximumAttributeLength(AttMtu.Default)

    val readOfTheMaximumAttributeLengthAtALargeMtu by readOfTheMaximumAttributeLength(AttMtu.Large)

    private fun readOfTheMaximumAttributeLength(mtu: AttMtu) = scenarioAt(mtu) { attributes ->
        attributes.send(Command.SetLongValue(MAX_ATTRIBUTE_LENGTH))
        assertEquals<GattResponse>(GattResponse.ReadSuccess(counting(MAX_ATTRIBUTE_LENGTH)), within(10.seconds, "long read") { attributes.long.read() })
    }

    val readLongerThanTheMaximumAttributeLengthAtTheDefaultMtu by readLongerThanTheMaximumAttributeLength(AttMtu.Default)

    val readLongerThanTheMaximumAttributeLengthAtALargeMtu by readLongerThanTheMaximumAttributeLength(AttMtu.Large)

    // The stack stops reading at the maximum length of an attribute and reports what it has as the whole value. Android
    // cuts the value at that length; CoreBluetooth keeps every response it read, so the last one reaches past it when
    // the peripheral answers with MTU - 1 bytes each. Chrome's simulated adapter reads no parts: it hands over the
    // value the peripheral answered with.
    private fun readLongerThanTheMaximumAttributeLength(mtu: AttMtu) = scenarioAt(mtu) { attributes ->
        attributes.send(Command.SetLongValue(600))
        val response = if (Capability.ExceedAttributeLength in player.capabilities) mtu.size - 1 else minOf(mtu.size - 1, MAX_ATTRIBUTE_LENGTH)
        val length = when (platform.stack) {
            Stack.Android -> MAX_ATTRIBUTE_LENGTH
            Stack.CoreBluetooth -> (MAX_ATTRIBUTE_LENGTH + response - 1) / response * response
            Stack.ChromeSimulated -> 600
        }
        assertEquals<GattResponse>(GattResponse.ReadSuccess(counting(length)), within(10.seconds, "long read") { attributes.long.read() })
    }

    val longWriteAtTheDefaultMtu by longWrite(AttMtu.Default)

    val longWriteAtALargeMtu by longWrite(AttMtu.Large)

    private fun longWrite(mtu: AttMtu) = scenarioAt(mtu) { attributes ->
        assertEquals<GattResponse>(GattResponse.WriteSuccess.Acknowledged, within(10.seconds, "long write") { attributes.long.write(counting(300)) })
        assertEquals<GattResponse>(GattResponse.ReadSuccess(counting(300)), within(10.seconds, "read back") { attributes.long.read() })
    }

    val writeOfTheMaximumAttributeLengthAtTheDefaultMtu by writeOfTheMaximumAttributeLength(AttMtu.Default)

    val writeOfTheMaximumAttributeLengthAtALargeMtu by writeOfTheMaximumAttributeLength(AttMtu.Large)

    private fun writeOfTheMaximumAttributeLength(mtu: AttMtu) = scenarioAt(mtu) { attributes ->
        assertEquals<GattResponse>(GattResponse.WriteSuccess.Acknowledged, within(10.seconds, "long write") { attributes.long.write(counting(MAX_ATTRIBUTE_LENGTH)) })
        assertEquals<GattResponse>(GattResponse.ReadSuccess(counting(MAX_ATTRIBUTE_LENGTH)), within(10.seconds, "read back") { attributes.long.read() })
    }

    val writeLongerThanTheMaximumAttributeLengthAtTheDefaultMtu by writeLongerThanTheMaximumAttributeLength(AttMtu.Default)

    val writeLongerThanTheMaximumAttributeLengthAtALargeMtu by writeLongerThanTheMaximumAttributeLength(AttMtu.Large)

    private fun writeLongerThanTheMaximumAttributeLength(mtu: AttMtu) = scenarioAt(mtu) { attributes ->
        assertEquals<GattResponse>(GattResponse.InvalidAttributeValueLength, within(10.seconds, "long write") { attributes.long.write(counting(600)) })
        assertEquals<GattResponse>(GattResponse.ReadSuccess(TestPeripheral.initialValue), within(10.seconds, "read after the write") { attributes.data.read() })
    }

    val notificationOfTheFullPayloadAtTheDefaultMtu by scenarioAt(AttMtu.Default, requires = setOf(Capability.Notify)) { attributes ->
        val notifications = Channel<ByteArray>(Channel.UNLIMITED)
        assertIs<RemoteCharacteristic.SubscriptionResult.DidSubscribe>(within(10.seconds, "subscribe") { attributes.data.subscribe { notifications.trySend(it) } })
        attributes.send(Command.NotifyLength(AttMtu.Default.size - 3))
        assertContentEquals(counting(AttMtu.Default.size - 3), within(10.seconds, "notification") { notifications.receive() })
    }

    // A large MTU leaves room for a notification longer than an attribute can hold. Android drops such a notification
    // without telling the app; CoreBluetooth hands it over whole.
    val notificationOfTheFullPayloadAtALargeMtu by scenarioAt(AttMtu.Large, requires = setOf(Capability.Notify)) { attributes ->
        val notifications = Channel<ByteArray>(Channel.UNLIMITED)
        assertIs<RemoteCharacteristic.SubscriptionResult.DidSubscribe>(within(10.seconds, "subscribe") { attributes.data.subscribe { notifications.trySend(it) } })
        if (Capability.ExceedAttributeLength in player.capabilities) {
            attributes.send(Command.NotifyLength(AttMtu.Large.size - 3))
            if (platform.stack == Stack.CoreBluetooth) {
                assertContentEquals(counting(AttMtu.Large.size - 3), within(10.seconds, "longest notification") { notifications.receive() })
            }
        }
        attributes.send(Command.NotifyLength(MAX_ATTRIBUTE_LENGTH))
        // Notifications arrive in order, so on Android a longer one that got through would come first.
        assertContentEquals(counting(MAX_ATTRIBUTE_LENGTH), within(10.seconds, "notification") { notifications.receive() })
    }

    val writesWithoutResponseInQuickSuccessionAtTheDefaultMtu by writesWithoutResponseInQuickSuccession(AttMtu.Default)

    val writesWithoutResponseInQuickSuccessionAtALargeMtu by writesWithoutResponseInQuickSuccession(AttMtu.Large)

    // Android confirms a write without response once the stack has taken it, so it answers as acknowledged, as Web
    // Bluetooth does once the browser has. CoreBluetooth confirms nothing, so the answer tells that the peripheral was
    // ready to take the write.
    private fun writesWithoutResponseInQuickSuccession(mtu: AttMtu) = scenarioAt(mtu) { attributes ->
        val count = 100
        val writes = List(count) { attributes.sink.startWrite(byteArrayOf(it.toByte()), WriteType.WithoutResponse) }
        val responses = writes.mapIndexed { index, write -> write.response.answer("write without response $index") }
        val expected = when (platform.stack) {
            Stack.Android, Stack.ChromeSimulated -> GattResponse.WriteSuccess.Acknowledged
            Stack.CoreBluetooth -> GattResponse.WriteSuccess.Ready
        }
        assertEquals(List<GattResponse>(count) { expected }, responses)
        assertEquals<GattResponse>(GattResponse.ReadSuccess(counting(count)), within(10.seconds, "read what arrived") { attributes.sink.read() })
    }
}
