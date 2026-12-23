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

package com.splendo.kaluga.bluetooth

import com.splendo.kaluga.base.test.mock.matcher.AnyOrNullCaptor
import com.splendo.kaluga.base.test.mock.verifyWithin
import com.splendo.kaluga.bluetooth.device.DeviceAction
import com.splendo.kaluga.bytes.serialization.BytesFormat
import com.splendo.kaluga.bytes.serialization.BytesResult
import com.splendo.kaluga.bytes.serialization.valueOrDefault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.yield
import kotlinx.serialization.builtins.serializer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

class BluetoothCharacteristicSafeValueTest :
    BluetoothFlowTest<BluetoothFlowTest.Configuration.DeviceWithCharacteristic, BluetoothFlowTest.CharacteristicContext, BytesResult<Int>?>() {

    private val tooShortForAnInt = byteArrayOf(0x01, 0x02)

    override val createTestContextWithConfiguration: suspend (Configuration.DeviceWithCharacteristic, CoroutineScope) -> CharacteristicContext = { configuration, scope ->
        CharacteristicContext(configuration, scope)
    }
    override val flowFromTestContext: suspend CharacteristicContext.() -> Flow<BytesResult<Int>?> = {
        flow {
            emit(null)
            emitAll(
                bluetoothClient.scannedDevices()[device.identifier]
                    .services().getOrNull(serviceUuid)
                    .characteristics().getOrNull(characteristicUuid)
                    .safeValue(Int.serializer()),
            )
        }
    }

    @Test
    fun testInvalidNotificationDoesNotEndTheFlow() = testWithFlowAndTestContext(
        Configuration.DeviceWithCharacteristic(),
    ) {
        val valid = BytesFormat.encodeToByteArray(Int.serializer(), 42)

        mainAction {
            bluetoothClient.startScanning()
            scanDevice()
        }
        test {
            assertEquals(null, it)
        }
        mainAction {
            connectDevice()
            discoverService()
            val captor = AnyOrNullCaptor<DeviceAction<*>>()
            connectionManager.performActionMock.verifyWithin(value = captor)
            assertIs<DeviceAction.Notification.Enable>(captor.lastCaptured)
            yield()
            connectionManager.handleCurrentAction()
            connectionManager.notify(characteristicUuid, tooShortForAnInt)
        }
        test {
            val invalid = assertIs<BytesResult.Invalid<Int>>(it)
            assertContentEquals(tooShortForAnInt, invalid.actual)
            assertEquals(-1, invalid.valueOrDefault(-1))
        }
        mainAction {
            connectionManager.notify(characteristicUuid, valid)
        }
        test {
            assertEquals(BytesResult.Valid(42), it)
        }
    }
}
