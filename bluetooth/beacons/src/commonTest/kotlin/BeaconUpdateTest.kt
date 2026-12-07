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

import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class BeaconUpdateTest {

    @Test
    fun testBeaconUpdatedTimestamp() = runTest {
        val beacons = BeaconsOnTestScheduler(this, beaconLifetime = 3.seconds)
        beacons.start()
        beacons.discover("f7826da6bc5b71e0893e4e4161460111")
        val lastSeen = beacons.current.single().lastSeen

        advanceTimeBy(1.seconds)
        beacons.discover("f7826da6bc5b71e0893e4e4161460111")

        // Last seen should be updated
        assertTrue {
            beacons.current.single().lastSeen.millisecondSinceEpoch > lastSeen.millisecondSinceEpoch
        }
        assertEquals(3, beacons.history.size)
    }
}
