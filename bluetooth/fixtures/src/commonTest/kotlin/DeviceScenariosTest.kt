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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class DeviceScenariosTest {

    @Test
    fun everyScenarioHasAnIdOfItsOwn() {
        val ids = DeviceScenarios.scenarios.map { it.id }
        assertEquals(ids.distinct(), ids)
    }

    @Test
    fun scenariosAreNamedAfterTheirProperties() {
        assertSame(PeripheralDisconnectScenarios.readsWritesAndNotifies, DeviceScenarios["PeripheralDisconnectScenarios.readsWritesAndNotifies"])
        assertEquals(
            listOf("longWriteOfATypedValueAtTheDefaultMtu", "longWriteOfATypedValueAtALargeMtu"),
            CentralLongWriteScenarios.scenarios.take(2).map { it.name },
        )
    }
}
