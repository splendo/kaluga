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

/** Every scenario of the registry is a test of its own, named after it, in the test class named after its group. */
class ScenarioWrappersTest {

    @Test
    fun everyScenarioIsATest() {
        DeviceScenarios.groups.forEach { group ->
            val wrapper = Class.forName("${javaClass.packageName}.${group.name.removeSuffix("Scenarios")}Test")
            val tests = wrapper.methods.filter { it.isAnnotationPresent(org.junit.Test::class.java) }.map { it.name }
            assertEquals(group.scenarios.map { it.name }.sorted(), tests.sorted(), group.name)
        }
    }
}
