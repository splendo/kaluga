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
import com.splendo.kaluga.bluetooth.fixtures.PeripheralScenarioPlatform.Stack
import com.splendo.kaluga.bluetooth.fixtures.TestPeripheral.Command
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds

/**
 * The peripheral answers reads and writes with an ATT error, and the client hands it back as a [GattResponse].
 */
object PeripheralErrorResponseScenarios : PeripheralScenarios() {

    val readNotPermitted by answersWith(0x02, GattResponse.ReadNotPermitted)

    val writeNotPermitted by answersWith(0x03, GattResponse.WriteNotPermitted)

    // Both stacks answer this by pairing to encrypt the link, which the peripheral refuses. Android then fails the read
    // with its own GATT_AUTH_FAIL, CoreBluetooth with insufficient encryption, instead of the code the peripheral sent.
    val insufficientAuthenticationOnARead by scenario(requires = setOf(Capability.RefusePairing, Capability.ErrorCodes)) {
        val attributes = connectAndDiscover()
        attributes.send(Command.AnswerWithError(0x05))
        val expected = when (platform.stack) {
            Stack.Android -> GattResponse.ApplicationError(0x89)
            Stack.CoreBluetooth -> GattResponse.InsufficientEncryption
            Stack.ChromeSimulated -> fail("the simulated peripheral cannot refuse to pair")
        }
        assertEquals<GattResponse>(expected, within(20.seconds, "read") { attributes.error.read() })
        assertEquals<GattResponse>(GattResponse.ReadSuccess(TestPeripheral.initialValue), within(10.seconds, "read after the error") { attributes.data.read() })
    }

    // On a write Android tries to pair the same way, but after the refusal it never answers the write: it drops the
    // idle link about three seconds later, and the disconnect answers the write. CoreBluetooth answers the write as it
    // answers a read and keeps the link.
    val insufficientAuthenticationOnAWrite by scenario(requires = setOf(Capability.RefusePairing, Capability.ErrorCodes)) {
        val attributes = connectAndDiscover()
        attributes.send(Command.AnswerWithError(0x05))
        val response = within(20.seconds, "write") { attributes.error.write(byteArrayOf(1)) }
        when (platform.stack) {
            Stack.Android -> {
                assertIs<GattResponse.DeviceUnavailable>(response)
                awaitDisconnected()
            }

            Stack.CoreBluetooth -> {
                assertEquals<GattResponse>(GattResponse.InsufficientEncryption, response)
                assertEquals<GattResponse>(GattResponse.ReadSuccess(TestPeripheral.initialValue), within(10.seconds, "read after the error") { attributes.data.read() })
            }

            Stack.ChromeSimulated -> fail("the simulated peripheral cannot refuse to pair")
        }
    }

    val invalidAttributeValueLength by answersWith(0x0D, GattResponse.InvalidAttributeValueLength)

    val applicationError by answersWith(0x80, GattResponse.ApplicationError(0x80))

    // The same value as Android's own GATT_ERROR, which it also reports when it fails a request as the link drops. Sent
    // by the peripheral on a link that stays, it is the peripheral's answer, given on Android once the grace for a
    // disconnect has passed.
    val applicationErrorWithTheCodeOfAnAndroidGattError by answersWith(0x85, GattResponse.ApplicationError(0x85))

    private fun answersWith(code: Int, expected: GattResponse.Error) = scenario(requires = setOf(Capability.ErrorCodes)) {
        val attributes = connectAndDiscover()
        attributes.send(Command.AnswerWithError(code))
        assertEquals<GattResponse>(expected, within(40.seconds, "read") { attributes.error.read() })
        assertEquals<GattResponse>(expected, within(40.seconds, "write") { attributes.error.write(byteArrayOf(1)) })
        // An error answer completes the action, so the queue goes on.
        assertEquals<GattResponse>(GattResponse.ReadSuccess(TestPeripheral.initialValue), within(10.seconds, "read after the errors") { attributes.data.read() })
    }
}
