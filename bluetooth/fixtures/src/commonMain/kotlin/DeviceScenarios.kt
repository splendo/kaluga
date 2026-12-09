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

/** Every device scenario, by group, for a host that lists and runs them itself rather than through test discovery. */
object DeviceScenarios {

    val groups: List<ScenarioGroup<*>> by lazy {
        listOf(
            PeripheralDisconnectScenarios,
            PeripheralDuplicateUuidScenarios,
            PeripheralErrorResponseScenarios,
            PeripheralLongValueScenarios,
            PeripheralNotificationScenarios,
            PeripheralScanScenarios,
            PeripheralServiceChangedScenarios,
            PeripheralTrailingLayoutScenarios,
            PeripheralUnansweredReadScenarios,
            PeripheralGeneratedClientScenarios,
            CentralLongWriteScenarios,
            CentralNotificationScenarios,
            CentralPreparedWriteScenarios,
            CentralGeneratedServerScenarios,
        )
    }

    val scenarios: List<Scenario> get() = groups.flatMap { it.scenarios }

    /** The scenario with this [Scenario.id]. */
    operator fun get(id: String): Scenario = scenarios.firstOrNull { it.id == id } ?: throw NoSuchElementException("no scenario $id")
}
