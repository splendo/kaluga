/*
 Copyright 2022 Splendo Consulting B.V. The Netherlands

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

package com.splendo.kaluga.bluetooth.beacons

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class BeaconLostTest {

    private companion object {
        const val BEACON_1 = "f7826da6bc5b71e0893e4e4161460111"
        const val BEACON_2 = "f7826da6bc5b71e0893e4e4161460222"
        val lifetime = 2.seconds
    }

    private fun TestScope.advance(duration: Duration) {
        advanceTimeBy(duration)
        runCurrent()
    }

    private val BeaconsOnTestScheduler.currentIds get() = current.map { it.beaconID.asString() }.toSet()

    @Test
    fun testLostOnTimeout() = runTest {
        val beacons = BeaconsOnTestScheduler(this, lifetime)
        beacons.start()
        assertEquals(emptySet(), beacons.currentIds)

        beacons.discover(BEACON_1)
        assertEquals(setOf(BEACON_1), beacons.currentIds)

        advance(lifetime - 1.milliseconds)
        assertEquals(setOf(BEACON_1), beacons.currentIds, "beacon lost before its lifetime passed")

        advance(1.milliseconds)
        assertEquals(emptySet(), beacons.currentIds, "beacon not lost once its lifetime passed")

        assertEquals(listOf(emptySet(), setOf(BEACON_1), emptySet()), beacons.history)
    }

    @Test
    fun testLostOneByOneTimeout() = runTest {
        val beacons = BeaconsOnTestScheduler(this, lifetime)
        beacons.start()
        beacons.discover(BEACON_1)
        assertEquals(setOf(BEACON_1), beacons.currentIds)

        advance(1.seconds)
        beacons.discover(BEACON_2)
        assertEquals(setOf(BEACON_1, BEACON_2), beacons.currentIds)

        advance(lifetime - 1.seconds - 1.milliseconds)
        assertEquals(setOf(BEACON_1, BEACON_2), beacons.currentIds, "first beacon lost before its lifetime passed")

        advance(1.milliseconds)
        assertEquals(setOf(BEACON_2), beacons.currentIds, "first beacon not lost once its lifetime passed")

        advance(1.seconds - 1.milliseconds)
        assertEquals(setOf(BEACON_2), beacons.currentIds, "second beacon lost before its lifetime passed")

        advance(1.milliseconds)
        assertEquals(emptySet(), beacons.currentIds, "second beacon not lost once its lifetime passed")

        assertEquals(
            listOf(emptySet(), setOf(BEACON_1), setOf(BEACON_1, BEACON_2), setOf(BEACON_2), emptySet()),
            beacons.history,
        )
    }
}
