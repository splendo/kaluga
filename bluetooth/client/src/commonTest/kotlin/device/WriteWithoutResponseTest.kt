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

package com.splendo.kaluga.bluetooth.device

import com.splendo.kaluga.base.test.testRunBlocking
import com.splendo.kaluga.bluetooth.GattResponse
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class WriteWithoutResponseTest {

    @Test
    fun sendsOnceAsReadyWhenReady() = testRunBlocking {
        var writes = 0
        val response = WriteWithoutResponseReadiness().send(canSendNow = { true }, timeout = 10.seconds, write = { writes++ })
        assertEquals(1, writes)
        assertIs<GattResponse.WriteSuccess.Ready>(response)
    }

    @Test
    fun sendsOnceAsReadyWhenNotReadyThenBecomesReady() = testRunBlocking {
        var writes = 0
        val readiness = WriteWithoutResponseReadiness()
        launch {
            delay(20.milliseconds)
            readiness.signal()
        }
        val response = readiness.send(canSendNow = { false }, timeout = 10.seconds, write = { writes++ })
        assertEquals(1, writes)
        assertIs<GattResponse.WriteSuccess.Ready>(response)
    }

    @Test
    fun sendsOnceBestEffortAsNotReadyWhenNeverReady() = testRunBlocking {
        var writes = 0
        val response = WriteWithoutResponseReadiness().send(canSendNow = { false }, timeout = 20.milliseconds, write = { writes++ })
        assertEquals(1, writes)
        assertIs<GattResponse.WriteSuccess.NotReady>(response)
    }

    @Test
    fun sendsAsReadyWhenTheSignalArrivesRightAfterTheFlagWasRead() = testRunBlocking {
        val readiness = WriteWithoutResponseReadiness()
        val started = TimeSource.Monotonic.markNow()
        val response = readiness.send(
            canSendNow = {
                readiness.signal()
                false
            },
            timeout = 2.seconds,
            write = {},
        )
        assertIs<GattResponse.WriteSuccess.Ready>(response)
        assertEquals(true, started.elapsedNow() < 1.seconds, "waited for the timeout")
    }

    @Test
    fun ignoresASignalFromBeforeTheWrite() = testRunBlocking {
        val readiness = WriteWithoutResponseReadiness()
        readiness.signal()
        val response = readiness.send(canSendNow = { false }, timeout = 20.milliseconds, write = {})
        assertIs<GattResponse.WriteSuccess.NotReady>(response)
    }
}
