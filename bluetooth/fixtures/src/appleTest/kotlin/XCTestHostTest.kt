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
import kotlin.test.assertNull
import kotlin.test.assertTrue

class XCTestHostTest {

    private val prefix = "com.splendo.kaluga.bluetooth.fixtures"

    @Test
    fun namesEveryScenarioAsItsTestAndAddsThePlayers() {
        val tests = XCTestHost.tests(null).map { it.toString() }
        assertEquals(DeviceScenarios.scenarios.size + 2, tests.size)
        assertTrue("PeripheralDisconnectTest.readsWritesAndNotifies" in tests)
        assertTrue("CentralLongWriteTest.longWriteOfATypedValueAtTheDefaultMtu" in tests)
        assertEquals(listOf("KalugaTestPeripheralTest.playTheTestPeripheral", "KalugaTestCentralTest.playTheTestCentral"), tests.takeLast(2))
    }

    @Test
    fun selectsByTheFilterOfTheTestBinary() {
        val client = XCTestHost.tests("$prefix.Peripheral*-$prefix.PeripheralErrorResponseTest.insufficientAuthenticationOn*")
        assertEquals(DeviceScenarios.groups.filterIsInstance<PeripheralScenarios>().sumOf { it.scenarios.size } - 2, client.size)
        assertTrue(client.none { it.name.startsWith("insufficientAuthentication") })
        assertEquals(
            listOf("CentralLongWriteTest", "CentralGeneratedServerTest"),
            XCTestHost.tests("$prefix.CentralLongWriteTest.*:$prefix.CentralGeneratedServer?est.*").map { it.className }.distinct(),
        )
        assertEquals(listOf("KalugaTestPeripheralTest.playTheTestPeripheral"), XCTestHost.tests("$prefix.KalugaTestPeripheralTest.*").map { it.toString() })
        assertEquals(XCTestHost.tests(null).size, XCTestHost.tests("").size)
    }

    @Test
    fun reportsASkipWithItsReason() {
        val result = XCTestHost.tests("$prefix.PeripheralDisconnectTest.readsWritesAndNotifies").single().run()
        assertEquals("the test peripheral is not running", result.skipped)
        assertNull(result.failure)
    }
}
