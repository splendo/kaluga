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

package com.splendo.kaluga.bluetooth.beacons

import com.splendo.kaluga.bluetooth.UUID
import com.splendo.kaluga.bluetooth.test.MockBluetoothClient
import com.splendo.kaluga.datetime.DefaultKalugaDate
import com.splendo.kaluga.datetime.KalugaDate
import com.splendo.kaluga.logging.RestrictedLogLevel
import com.splendo.kaluga.logging.RestrictedLogger
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class BeaconsOnTestScheduler(private val testScope: TestScope, beaconLifetime: Duration) {

    private val bluetooth = MockBluetoothClient()
    private val coroutineContext = testScope.backgroundScope.coroutineContext

    val now: KalugaDate get() = DefaultKalugaDate.epoch(testScope.testScheduler.currentTime.milliseconds)

    private val beacons = DefaultBeacons(
        bluetooth = bluetooth,
        beaconLifetime = beaconLifetime,
        logger = RestrictedLogger(RestrictedLogLevel.None),
        coroutineContext = coroutineContext,
        currentDate = { now },
    )

    val current: Set<BeaconInfo> get() = beacons.beacons.value

    /** Every value [DefaultBeacons.beacons] took, as the IDs of the beacons in it. */
    val history = mutableListOf<Set<String>>()

    init {
        testScope.backgroundScope.launch(UnconfinedTestDispatcher(testScope.testScheduler)) {
            beacons.beacons.collect { found -> history += found.map { it.beaconID.asString() }.toSet() }
        }
    }

    suspend fun start() {
        beacons.startMonitoring()
        testScope.runCurrent()
    }

    /** Advertises the beacons with [ids] now, the way a scan reports the devices it just saw. */
    suspend fun discover(vararg ids: String) {
        bluetooth.filteredDevicesFlow.emit(
            mapOf(emptySet<UUID>() to ids.map { BeaconMock.mockBeaconDevice(it, now, coroutineContext) }),
        )
        testScope.runCurrent()
    }
}
