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

import com.splendo.kaluga.bluetooth.fixtures.TestCentral.Instruction
import com.splendo.kaluga.bluetooth.fixtures.TestCentral.Message
import com.splendo.kaluga.bluetooth.fixtures.TestCentral.Report
import com.splendo.kaluga.bytes.serialization.BytesFormat
import com.splendo.kaluga.bytes.toHexString
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import com.splendo.kaluga.bluetooth.fixtures.TestPeripheral.Command as C

/**
 * The control protocols of the device scenarios' peers against the byte vectors in `bytes-layouts-vectors.json`, which
 * the Python peers' schema reader is checked against as well. Each value encodes to its vector's bytes through the
 * generated views and through `BytesFormat`, and the bytes read back, through either, as a value of the same option
 * that encodes to them again.
 */
class ControlProtocolVectorsTest {

    private class Value<T : Any>(val value: T, val serializer: KSerializer<T>, val encode: (T) -> ByteArray, val view: (ByteArray) -> T)

    private val values: Map<String, Value<*>> = mapOf(
        "Command.Reset" to command(C.Reset),
        "Command.HoldRead" to command(TestPeripheralCommandHoldReadData(800u)),
        "Command.HoldCccdWrite" to command(TestPeripheralCommandHoldCccdWriteData(0u)),
        "Command.DropWhenHeld" to command(TestPeripheralCommandDropWhenHeldData(1000u)),
        "Command.Drop" to command(TestPeripheralCommandDropData(200u)),
        "Command.Notify" to command(TestPeripheralCommandNotifyData(300u, byteArrayOf(0x33))),
        "Command.AnswerWithError" to command(TestPeripheralCommandAnswerWithErrorData(0x85u)),
        "Command.Indicate" to command(TestPeripheralCommandIndicateData(0u, byteArrayOf(0x11, 0x22))),
        "Command.NotifyBurst" to command(TestPeripheralCommandNotifyBurstData(200u)),
        "Command.SetLongValue" to command(TestPeripheralCommandSetLongValueData(600u)),
        "Command.NotifyTwin" to command(TestPeripheralCommandNotifyTwinData(0u, 1u, byteArrayOf(0x71))),
        "Command.ChangeServices" to command(TestPeripheralCommandChangeServicesData(200u)),
        "Command.StartBeacon" to command(C.StartBeacon),
        "Command.StopBeacon" to command(C.StopBeacon),
        "Command.NotifyLength" to command(TestPeripheralCommandNotifyLengthData(514u)),
        "Command.SetLongValueTo" to command(TestPeripheralCommandSetLongValueToData(byteArrayOf(1, 2, 3))),
        "Command.CapMtu" to command(TestPeripheralCommandCapMtuData(23u)),
        "Message.Stage" to message(1, Instruction.Stage(byteArrayOf(1, 2, 3))),
        "Message.Clear" to message(2, Instruction.Clear),
        "Message.Write" to message(3, Instruction.Write(3)),
        "Message.Prepare" to message(4, Instruction.Prepare(3, offset = 22, start = 18, length = 18)),
        "Message.Execute" to message(5, Instruction.Execute(write = true)),
        "Message.Disconnect" to message(6, Instruction.Disconnect),
        "Message.Subscribe" to message(7, Instruction.Subscribe(5)),
        "Message.Unsubscribe" to message(8, Instruction.Unsubscribe(5)),
        "Message.RequestMtu" to message(9, Instruction.RequestMtu(517)),
        "Message.Configure" to message(10, Instruction.Configure(6, 0x0002)),
        "Message.HoldConfirmation" to message(11, Instruction.HoldConfirmation(1500, Instruction.HoldConfirmation.DISCONNECT)),
        "Report.Forwarded" to report(Report.Forwarded(5u, Report.Forwarded.INDICATION, byteArrayOf(0x21, 0x22))),
        "Report.Result" to report(Report.Result(9u, 0u, byteArrayOf(0x05, 0x02))),
        "Report.Result.Empty" to report(Report.Result(253u, TestCentral.ECHO_MISMATCH.toUByte(), byteArrayOf())),
        "Report.Confirming" to report(Report.Confirming),
        "Report.Ready" to report(Report.Ready),
    )

    private val vectors: List<JsonObject> = Json.parseToJsonElement(File("python/bytes-layouts-vectors.json").readText())
        .jsonObject.getValue("vectors").jsonArray.map { it.jsonObject }

    @Test
    fun everyValueHasAVector() {
        assertEquals(values.keys, vectors.map { it.name }.toSet())
    }

    @Test
    fun encodesToTheVectors() {
        vectors.forEach { vector -> values.getValue(vector.name).checkEncodes(vector.hex, vector.name) }
    }

    @Test
    fun decodesTheVectors() {
        vectors.forEach { vector -> values.getValue(vector.name).checkDecodes(vector.hex, vector.name) }
    }

    private fun <T : Any> Value<T>.checkEncodes(hex: String, name: String) {
        assertEquals(hex, encode(value).toHexString(" "), "$name through the views")
        assertEquals(hex, BytesFormat.encodeToByteArray(serializer, value).toHexString(" "), "$name through BytesFormat")
    }

    private fun <T : Any> Value<T>.checkDecodes(hex: String, name: String) {
        val bytes = hex.split(" ").filter { it.isNotEmpty() }.map { it.toInt(16).toByte() }.toByteArray()
        listOf(view(bytes), BytesFormat.decodeFromByteArray(serializer, bytes)).forEach { decoded ->
            assertEquals(option(value), option(decoded), name)
            assertEquals(hex, encode(decoded).toHexString(" "), name)
        }
    }

    // The interface of a layout's option, which its data class and its view both implement, or the option itself.
    private fun option(value: Any): Class<*> = when (value) {
        is Message -> option(value.instruction)
        else -> value.javaClass.interfaces.firstOrNull { it.enclosingClass?.isInterface == true } ?: value.javaClass
    }

    private val JsonObject.name get() = getValue("name").jsonPrimitive.content
    private val JsonObject.hex get() = getValue("hex").jsonPrimitive.content

    private fun command(value: C) = Value(value, TestPeripheralCommandData.InterfaceSerializer, { it.encode() }) { TestPeripheralCommandFrame.wrap(it).value }

    private fun message(id: Int, instruction: Instruction) =
        Value(Message(id.toUByte(), instruction), TestCentralMessageData.InterfaceSerializer, { it.encode() }) { TestCentralMessageView.wrap(it) }

    private fun report(value: Report) = Value(value, TestCentralReportData.InterfaceSerializer, { it.encode() }) { TestCentralReportFrame.wrap(it).value }
}
