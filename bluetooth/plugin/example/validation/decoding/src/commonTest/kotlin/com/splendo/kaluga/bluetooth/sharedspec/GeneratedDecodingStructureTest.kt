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

package com.splendo.kaluga.bluetooth.sharedspec

import com.splendo.kaluga.base.test.BaseTest
import com.splendo.kaluga.bytes.serialization.BytesResult
import kotlinx.coroutines.flow.Flow
import kotlin.test.Test
import kotlin.test.assertNotNull

// The `decoding` option of the `bluetooth { }` DSL reaches the symbol processor: the shared spec carries no @DecodeAs,
// so every value here follows the module default this module sets to SAFE. Each declared type below fails to compile
// if the option did not arrive, which is what proves the plugin passed it.
class GeneratedDecodingStructureTest : BaseTest() {

    @Test
    fun theModuleDefaultDecodesEveryValueSafely() {
        val client: RemoteSharedCharacteristic? = null

        // A notification of a safely decoded value carries the bytes it could not decode instead of failing the flow.
        val state: Flow<BytesResult<Short>>? = client?.state
        assertNotNull(state ?: emptyFlowOfResults())

        // A read of one answers with its own response for bytes that hold no value.
        val invalid: SharedCharacteristicReadResponse = SharedCharacteristicReadResponse.InvalidData(
            byteArrayOf(0x01),
            kotlinx.serialization.SerializationException("not an Int"),
        )
        assertNotNull(invalid)
    }

    private fun emptyFlowOfResults(): Flow<BytesResult<Short>> = kotlinx.coroutines.flow.emptyFlow()
}
