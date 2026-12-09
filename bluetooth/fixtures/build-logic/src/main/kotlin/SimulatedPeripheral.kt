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

import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Plays the test peripheral of the client scenarios (`TestPeripheral.kt`) as a peripheral of Chrome's simulated adapter,
 * through the `BluetoothEmulation` domain of the [browser] connection: it serves the main and the twin service, answers
 * every request the page makes and carries out the commands written to the control characteristic, as `peripheral.py`
 * does. What the adapter cannot do (notify, indicate, end a link with a request held, advertise a beacon, change services
 * while connected, cap the MTU) it logs and leaves undone; the scenarios that need it skip for this player.
 */
class SimulatedPeripheral(private val browser: DevToolsSession, private val schema: LayoutSchema, private val log: (String) -> Unit) : AutoCloseable {

    private enum class Role { Data, Control, Error, Indicate, Long, Sink, Twin0, Twin1 }

    private class Held(val characteristicId: String, val type: String)

    private val roles = mutableMapOf<String, Role>()
    private val timers = Executors.newSingleThreadScheduledExecutor { Thread(it, "simulated peripheral timers").apply { isDaemon = true } }
    private val pendingTimers = mutableListOf<ScheduledFuture<*>>()

    private var value = INITIAL_VALUE
    private var longValue = ByteArray(0)
    private var sink = ByteArray(0)
    private val twinValues = TWIN_VALUES.toMutableList()
    private var errorCode = 0
    private var holdRead: Int? = null
    private var holdCccd: Int? = null

    fun start() {
        browser.on("BluetoothEmulation.gattOperationReceived", ::gattOperation)
        browser.on("BluetoothEmulation.characteristicOperationReceived", ::characteristicOperation)
        browser.on("BluetoothEmulation.descriptorOperationReceived") {
            val read = it["type"] == "read"
            val data = if (read) mapOf("data" to "") else emptyMap()
            emulation("simulateDescriptorOperationResponse", mapOf("descriptorId" to it["descriptorId"], "type" to it["type"], "code" to 0) + data)
        }
        emulation("enable", mapOf("state" to "powered-on", "leSupported" to true))
        emulation("simulatePreconnectedPeripheral", mapOf("address" to ADDRESS, "name" to NAME, "manufacturerData" to emptyList<Any>(), "knownServiceUuids" to listOf(SERVICE)))
        val main = service(SERVICE)
        characteristic(main, Role.Data, DATA, "read", "write", "notify")
        characteristic(main, Role.Control, CONTROL, "write")
        characteristic(main, Role.Error, ERROR, "read", "write")
        characteristic(main, Role.Indicate, INDICATE, "indicate")
        characteristic(main, Role.Long, LONG, "read", "write")
        characteristic(main, Role.Sink, SINK, "read", "writeWithoutResponse")
        val twins = service(TWIN_SERVICE)
        characteristic(twins, Role.Twin0, TWIN, "read", "write", "notify")
        characteristic(twins, Role.Twin1, TWIN, "read", "write", "notify")
        log("simulated peripheral $ADDRESS '$NAME' is ready")
    }

    private fun emulation(command: String, params: Json): Json = browser.call("BluetoothEmulation.$command", params)

    private fun service(uuid: String) = emulation("addService", mapOf("address" to ADDRESS, "serviceUuid" to uuid))["serviceId"].toString()

    private fun characteristic(service: String, role: Role, uuid: String, vararg properties: String) {
        val flags = properties.associateWith { true }
        val id = emulation("addCharacteristic", mapOf("serviceId" to service, "characteristicUuid" to uuid, "properties" to flags))["characteristicId"].toString()
        roles[id] = role
    }

    private fun gattOperation(event: Json) {
        val type = event["type"].toString()
        if (type == "connection") {
            synchronized(this) {
                // Held answers stay unanswered: the link they were held on is gone, and the page has given up on them.
                disarm()
                restore()
            }
            log("connection")
        }
        emulation("simulateGATTOperationResponse", mapOf("address" to ADDRESS, "type" to type, "code" to 0))
    }

    private fun characteristicOperation(event: Json) {
        val id = event["characteristicId"].toString()
        val type = event["type"].toString()
        val role = roles[id] ?: return log("$type of an unknown characteristic $id")
        val data = (event["data"] as? String)?.let { Base64.getDecoder().decode(it) }
        when (type) {
            "read" -> synchronized(this) { holdRead.takeIf { role == Role.Data }?.also { holdRead = null } }
                ?.let { hold(Held(id, type), it) }
                ?: answerRead(id, role)

            "write" -> {
                val code = synchronized(this) { write(role, data ?: ByteArray(0)) }
                if (event["writeType"] != "write-without-response") answer(id, type, code)
            }

            else -> synchronized(this) { holdCccd.takeIf { role == Role.Data }?.also { holdCccd = null } }
                ?.let { hold(Held(id, type), it) }
                ?: answer(id, type, 0)
        }
    }

    private fun hold(held: Held, releaseMillis: Int) {
        log("holding the answer to the ${held.type}" + if (releaseMillis > 0) " for $releaseMillis ms" else "")
        if (releaseMillis > 0) {
            synchronized(this) {
                pendingTimers += timers.schedule({
                    log("answering the held ${held.type}")
                    if (held.type == "read") answerRead(held.characteristicId, Role.Data) else answer(held.characteristicId, held.type, 0)
                }, releaseMillis.toLong(), TimeUnit.MILLISECONDS)
            }
        }
    }

    private fun answerRead(id: String, role: Role) {
        val (code, bytes) = synchronized(this) {
            when (role) {
                Role.Data -> 0 to value
                Role.Error -> errorCode to ERROR_CHARACTERISTIC_VALUE
                Role.Long -> 0 to longValue
                Role.Sink -> 0 to sink
                Role.Twin0 -> 0 to twinValues[0]
                Role.Twin1 -> 0 to twinValues[1]
                Role.Control, Role.Indicate -> READ_NOT_PERMITTED to ByteArray(0)
            }
        }
        log("read of $role -> " + if (code == 0) bytes.hex() else "ATT error 0x%02X".format(code))
        val data = if (code == 0) mapOf("data" to Base64.getEncoder().encodeToString(bytes)) else emptyMap()
        emulation("simulateCharacteristicOperationResponse", mapOf("characteristicId" to id, "type" to "read", "code" to code) + data)
    }

    private fun answer(id: String, type: String, code: Int) {
        emulation("simulateCharacteristicOperationResponse", mapOf("characteristicId" to id, "type" to type, "code" to code))
    }

    /** Takes a write to [role], and gives the ATT code to answer it with. */
    private fun write(role: Role, data: ByteArray): Int {
        when (role) {
            Role.Data -> value = data
            Role.Control -> command(data)
            Role.Error -> if (errorCode != 0) return errorCode.also { log("write to the error characteristic -> ATT error 0x%02X".format(it)) }
            Role.Long -> longValue = data
            Role.Sink -> sink += data
            Role.Twin0 -> twinValues[0] = data
            Role.Twin1 -> twinValues[1] = data
            Role.Indicate -> return WRITE_NOT_PERMITTED
        }
        if (role != Role.Sink && role != Role.Control) log("write of ${data.size} bytes to $role")
        return 0
    }

    private fun command(data: ByteArray) {
        val command = schema.decode("Command", data)
        log("command ${data.take(32).toByteArray().hex()} ${command["type"]}")
        when (command["type"]) {
            "Reset" -> {
                disarm()
                restore()
            }

            "HoldRead" -> holdRead = command.int("releaseMillis")

            "HoldCccdWrite" -> holdCccd = command.int("releaseMillis")

            "AnswerWithError" -> errorCode = command.int("code")

            "SetLongValue" -> longValue = counting(command.int("length"))

            "SetLongValueTo" -> longValue = command["value"] as ByteArray

            else -> log("cannot carry out ${command["type"]} on the simulated adapter")
        }
    }

    private fun disarm() {
        holdRead = null
        holdCccd = null
        errorCode = 0
        pendingTimers.forEach { it.cancel(false) }
        pendingTimers.clear()
    }

    private fun restore() {
        value = INITIAL_VALUE
        longValue = ByteArray(0)
        sink = ByteArray(0)
        twinValues.clear()
        twinValues += TWIN_VALUES
    }

    override fun close() {
        timers.shutdownNow()
    }

    companion object {
        /** The address of the simulated peripheral, which is also the id its device chooser lists it under. */
        const val ADDRESS = "4B:41:4C:55:47:41"
        const val NAME = "kaluga-netsim"
        val SERVICE = uuid("0000")
        val DATA = uuid("0001")
        val CONTROL = uuid("0002")
        val ERROR = uuid("0003")
        val INDICATE = uuid("0004")
        val LONG = uuid("0005")
        val SINK = uuid("0006")
        val TWIN_SERVICE = uuid("0100")
        val TWIN = uuid("0101")

        private val INITIAL_VALUE = byteArrayOf(1, 2, 3)
        private val TWIN_VALUES = listOf("A".encodeToByteArray(), "B".encodeToByteArray())
        private val ERROR_CHARACTERISTIC_VALUE = "ok".encodeToByteArray()
        private const val READ_NOT_PERMITTED = 0x02
        private const val WRITE_NOT_PERMITTED = 0x03

        private fun uuid(short: String) = "6b7a$short-5d1c-4f0e-9a51-2f6f3c1d8e01"

        private fun counting(length: Int) = ByteArray(length) { it.toByte() }

        private fun Map<String, Any>.int(key: String) = (getValue(key) as Number).toInt()

        private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    }
}
