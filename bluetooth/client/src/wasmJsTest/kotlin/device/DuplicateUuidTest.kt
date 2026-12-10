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

import com.splendo.kaluga.base.test.testRunBlocking
import com.splendo.kaluga.bluetooth.GattResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

// A device whose service holds two characteristics with one UUID, each answering a read with its own value and taking
// a write of its own.
private fun seedTwins(identifier: String): Unit = js(
    """{
    var twin = function (value) {
        var c = {
            uuid: '6b7a0101-5d1c-4f0e-9a51-2f6f3c1d8e01',
            properties: { read: true, write: true },
            value: value,
            getDescriptors: function () { return Promise.resolve([]); },
            readValue: function () { return Promise.resolve(new DataView(new Uint8Array(c.value).buffer)); },
            writeValueWithResponse: function (bytes) { c.value = Array.from(new Uint8Array(bytes.buffer, bytes.byteOffset, bytes.byteLength)); return Promise.resolve(); },
            addEventListener: function () {},
            removeEventListener: function () {}
        };
        return c;
    };
    var twins = [twin([65]), twin([66])];
    var service = {
        uuid: '6b7a0100-5d1c-4f0e-9a51-2f6f3c1d8e01',
        isPrimary: true,
        getCharacteristics: function () { return Promise.resolve(twins); }
    };
    globalThis.__kbt.devices[identifier] = {
        id: identifier,
        gatt: {
            connected: false,
            connect: function () { this.connected = true; return Promise.resolve(this); },
            disconnect: function () { this.connected = false; },
            getPrimaryServices: function () { return Promise.resolve([service]); }
        },
        addEventListener: function () {}
    };
    }""",
)

class DuplicateUuidTest {

    @Test
    fun readsAndWritesReachEachOfTwoCharacteristicsWithOneUuid() = testRunBlocking {
        val identifier = "twins"
        webIsConnected(identifier)
        seedTwins(identifier)
        val scope = CoroutineScope(Job())
        try {
            val manager = DefaultDeviceConnectionManager(WebDeviceWrapper(identifier, null), ConnectionSettings(), scope, kotlin.time.Duration.ZERO)
            val events = Channel<DeviceConnectionManager.Event>(Channel.UNLIMITED)
            scope.launch { manager.events.collect { events.send(it) } }
            manager.connect()
            assertIs<DeviceConnectionManager.Event.Connected>(events.receive())
            manager.discoverServices()
            val twins = assertIs<DeviceConnectionManager.Event.DiscoveredServices>(events.receive()).services.single().characteristics
            assertEquals(2, twins.size)

            suspend fun perform(action: DeviceAction<*>): GattResponse {
                manager.performAction(action)
                return assertIs<DeviceConnectionManager.Event.CompletedAction<*>>(events.receive()).response
            }

            assertEquals(
                GattResponse.WriteSuccess.Acknowledged,
                perform(DeviceAction.Write.Characteristic(byteArrayOf(0x62), twins[1], com.splendo.kaluga.bluetooth.WriteType.WithResponse)),
            )
            assertEquals(
                listOf<GattResponse>(GattResponse.ReadSuccess(byteArrayOf(65)), GattResponse.ReadSuccess(byteArrayOf(0x62))),
                twins.map { perform(DeviceAction.Read.Characteristic(it)) },
            )
        } finally {
            scope.cancel()
        }
    }
}
