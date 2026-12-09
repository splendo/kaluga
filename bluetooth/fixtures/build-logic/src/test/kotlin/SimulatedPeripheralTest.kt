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

package com.splendo.kaluga.bluetooth.fixtures.scenarios

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64

class SimulatedPeripheralTest {

    private var nextId = 0
    private val chrome = FakeChrome { method, params ->
        when (method) {
            "BluetoothEmulation.addService" -> mapOf("serviceId" to "s${++nextId}")
            "BluetoothEmulation.addCharacteristic" -> mapOf("characteristicId" to "${params["characteristicUuid"].toString().substring(4, 8)}-${++nextId}")
            else -> emptyMap()
        }
    }
    private val peripheral = SimulatedPeripheral(chrome.session, LayoutSchema.load(File("../python/bytes-layouts.json"))) { }.apply { start() }
    private fun id(short: String, nth: Int = 0): String {
        val added = chrome.sentOf("BluetoothEmulation.addCharacteristic").map { it["characteristicUuid"].toString().substring(4, 8) }
        val position = added.indices.filter { added[it] == short }[nth]
        // The fake numbers a characteristic after the services added before it.
        val servicesBefore = if (short == "0101") 2 else 1
        return "$short-${position + 1 + servicesBefore}"
    }

    private fun operation(characteristic: String, type: String, bytes: ByteArray? = null, writeType: String? = null) = chrome.event(
        "BluetoothEmulation.characteristicOperationReceived",
        mapOfNotNull("characteristicId" to characteristic, "type" to type, "data" to bytes?.let { Base64.getEncoder().encodeToString(it) }, "writeType" to writeType),
    )

    private fun responses() = chrome.sentOf("BluetoothEmulation.simulateCharacteristicOperationResponse")

    private fun read(characteristic: String): Json {
        val before = responses().size
        operation(characteristic, "read")
        return responses().drop(before).single()
    }

    private fun command(vararg bytes: Int) = operation(id("0002"), "write", bytes.map { it.toByte() }.toByteArray(), "write-with-response")

    private fun Json.data() = Base64.getDecoder().decode(this["data"].toString()).toList()

    @Test
    fun servesTheTestPeripheral() {
        val enable = chrome.sentOf("BluetoothEmulation.enable").single()
        assertEquals("powered-on", enable["state"])
        assertEquals(SimulatedPeripheral.ADDRESS, chrome.sentOf("BluetoothEmulation.simulatePreconnectedPeripheral").single()["address"])
        val added = chrome.sentOf("BluetoothEmulation.addCharacteristic").map { it["characteristicUuid"].toString().substring(4, 8) }
        assertEquals(listOf("0001", "0002", "0003", "0004", "0005", "0006", "0101", "0101"), added)
        assertEquals(listOf<Byte>(1, 2, 3), read(id("0001")).data())
        assertEquals(listOf('A'.code.toByte()), read(id("0101", 0)).data())
        assertEquals(listOf('B'.code.toByte()), read(id("0101", 1)).data())
    }

    @Test
    fun answersAConnectionAndResetsWhatACommandArmed() {
        command(0x06, 0x80)
        assertEquals(0x80, read(id("0003"))["code"])
        chrome.event("BluetoothEmulation.gattOperationReceived", mapOf("address" to SimulatedPeripheral.ADDRESS, "type" to "connection"))
        assertEquals(0, chrome.sentOf("BluetoothEmulation.simulateGATTOperationResponse").single()["code"])
        assertEquals(0, read(id("0003"))["code"])
    }

    @Test
    fun holdsTheNextReadOfTheDataCharacteristic() {
        command(0x01, 0x00, 0x00)
        val before = responses().size
        operation(id("0001"), "read")
        assertEquals(before, responses().size)
        assertEquals(listOf<Byte>(1, 2, 3), read(id("0001")).data())
    }

    @Test
    fun releasesAHeldReadWithTheValueAtThatTime() {
        command(0x01, 0x32, 0x00)
        operation(id("0001"), "read")
        operation(id("0001"), "write", byteArrayOf(9), "write-with-response")
        Thread.sleep(300)
        assertEquals(listOf<Byte>(9), responses().last { it["type"] == "read" }.data())
    }

    @Test
    fun holdsTheNextSubscription() {
        command(0x02, 0x00, 0x00)
        val before = responses().size
        operation(id("0001"), "subscribe-to-notifications")
        assertEquals(before, responses().size)
        operation(id("0001"), "subscribe-to-notifications")
        assertEquals(0, responses().last()["code"])
    }

    @Test
    fun takesLongValuesAndWritesWithoutResponse() {
        command(0x09, 0x58, 0x02)
        assertEquals(600, read(id("0005")).data().size)
        val before = responses().size
        repeat(3) { operation(id("0006"), "write", byteArrayOf(it.toByte()), "write-without-response") }
        assertEquals(before, responses().size)
        assertEquals(listOf<Byte>(0, 1, 2), read(id("0006")).data())
        command(0x00)
        assertTrue(read(id("0006")).data().isEmpty())
    }

    private fun mapOfNotNull(vararg pairs: Pair<String, Any?>): Json = pairs.filter { it.second != null }.toMap()
}
