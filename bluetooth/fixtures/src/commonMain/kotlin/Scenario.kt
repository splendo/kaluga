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

import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * A device scenario: a [name] within its [group], what it needs to run, and a suspending body. A host runs it with
 * [run], which returns when the scenario passed, throws [ScenarioSkipped] when it does not run here, and throws
 * anything else when it failed.
 */
abstract class Scenario internal constructor(val group: ScenarioGroup<*>, val name: String, val timeout: Duration) {

    /** The group's name and the scenario's, as in `PeripheralDisconnectScenarios.readsWritesAndNotifies`. */
    val id: String get() = "${group.name}.$name"

    abstract suspend fun run()

    override fun toString() = id

    companion object {
        val DEFAULT_TIMEOUT = 120.seconds
    }
}

/** Ends a scenario that does not run here, for the [reason] given. */
class ScenarioSkipped(val reason: String) : Exception(reason)

/** Ends the running scenario as skipped. */
fun skip(reason: String): Nothing = throw ScenarioSkipped(reason)

/**
 * Scenarios that belong together, each declared as a property delegated to an [Entry], which names the scenario after
 * the property and lists it in [scenarios] in the order of declaration.
 */
abstract class ScenarioGroup<S : Scenario> {

    val name: String get() = checkNotNull(this::class.simpleName)

    private val entries = mutableListOf<S>()
    val scenarios: List<S> get() = entries

    override fun toString() = name

    /** A scenario until it is named after the property it is declared as. */
    protected inner class Entry(private val create: (name: String) -> S) {
        operator fun provideDelegate(thisRef: ScenarioGroup<S>, property: KProperty<*>): ReadOnlyProperty<ScenarioGroup<S>, S> {
            val scenario = create(property.name)
            entries += scenario
            return ReadOnlyProperty { _, _ -> scenario }
        }
    }
}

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
