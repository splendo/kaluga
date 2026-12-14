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

import com.splendo.kaluga.bluetooth.GattResponse
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

/**
 * Send policy for a write that has no completion callback (the Apple write-without-response path): the value is sent
 * exactly once, and the answer tells whether the peripheral was ready to take it.
 *
 * The platform reports readiness two ways, a flag to read and a callback ([signal]) when the flag turns true again, and
 * the callback arrives on another thread than the one sending.
 */
internal class WriteWithoutResponseReadiness {

    private val signals = Channel<Unit>(Channel.CONFLATED)

    /** Reports that the peripheral can take a write without response again. */
    fun signal() {
        signals.trySend(Unit)
    }

    /**
     * Calls [write] once: at once when [canSendNow], otherwise when [signal] is called or [timeout] has passed.
     * @return [GattResponse.WriteSuccess.Ready] when the peripheral was ready, [GattResponse.WriteSuccess.NotReady]
     * when the value was written after the [timeout] and may have been dropped.
     */
    suspend fun send(canSendNow: () -> Boolean, timeout: Duration, write: () -> Unit): GattResponse.WriteResponse {
        // An earlier signal is dropped before the flag is read, not after: a signal between the two would be lost and
        // the wait would run into its timeout with the peripheral ready.
        signals.tryReceive()
        val ready = canSendNow() || withTimeoutOrNull(timeout) { signals.receive() } != null
        write()
        return if (ready) GattResponse.WriteSuccess.Ready else GattResponse.WriteSuccess.NotReady
    }
}
