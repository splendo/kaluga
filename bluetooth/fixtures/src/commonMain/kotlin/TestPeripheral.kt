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

import com.splendo.kaluga.bluetooth.UUID
import com.splendo.kaluga.bluetooth.uuidFrom
import com.splendo.kaluga.bytes.annotations.BytesLayout
import com.splendo.kaluga.bytes.annotations.SerializedByteValue
import com.splendo.kaluga.bytes.annotations.Unsized
import kotlin.time.Duration

/**
 * The GATT peripheral the client scenarios run against: `peripheral.py` in this module's `python` directory, or a
 * kaluga server playing it. The UUIDs, the values and the [Command]s are what every player of it serves.
 */
object TestPeripheral {
    val service: UUID = uuid("0000")
    val data: UUID = uuid("0001")
    val control: UUID = uuid("0002")
    val error: UUID = uuid("0003")
    val indicate: UUID = uuid("0004")
    val long: UUID = uuid("0005")
    val sink: UUID = uuid("0006")
    val twinService: UUID = uuid("0100")
    val twin: UUID = uuid("0101")
    val extraService: UUID = uuid("0200")
    val extra: UUID = uuid("0201")
    val beaconService: UUID = uuid("0300")

    val initialValue = byteArrayOf(1, 2, 3)
    val twinValues = listOf("A".encodeToByteArray(), "B".encodeToByteArray())
    val extraValue = "extra".encodeToByteArray()
    val errorCharacteristicValue = "ok".encodeToByteArray()

    const val NAME = "kaluga-netsim"
    const val BEACON_NAME = "kaluga-beacon"
    val beaconServiceDataUuid: UUID = uuidFrom("0000fff0-0000-1000-8000-00805f9b34fb")
    val beaconServiceData = byteArrayOf(0x5A, 0x01, 0x02, 0x03)
    const val BEACON_COMPANY = 0xFFFF
    val beaconManufacturerData = byteArrayOf(0xCA.toByte(), 0xFE.toByte(), 0x00, 0x01)

    private fun uuid(short: String): UUID = uuidFrom("6b7a$short-5d1c-4f0e-9a51-2f6f3c1d8e01")

    /** [length] bytes counting up from 0, as the peripheral fills its long values. */
    fun counting(length: Int) = ByteArray(length) { it.toByte() }

    /** What a scenario may need from the peripheral beyond serving its attributes and the commands every player obeys. */
    enum class Capability(val description: String) {
        HoldCccdWrite("hold the answer to a CCCD write"),
        HoldReadUntilLinkEnds("hold the answer to a read until the link ends"),
        EndLink("end the link"),
        ChangeServices("change its services while connected"),
        RefusePairing("refuse to pair"),
        CapMtu("cap the MTU of a connection"),
        ExceedAttributeLength("send more than an attribute holds in one read response or notification"),
        Beacon("advertise a beacon next to itself"),
        Notify("notify or indicate"),
        ErrorCodes("answer with ATT error codes the client can tell apart"),
    }

    /** Who plays the peripheral, and what it can do. */
    enum class Player(val capabilities: Set<Capability>) {

        /** `peripheral.py` on bumble. */
        Script(Capability.entries.toSet()),

        /**
         * A kaluga server on another device, which has no say over the link. A read it leaves unanswered CoreBluetooth
         * answers itself after about ten seconds, and Android sends at most an attribute's length in a read response or
         * a notification.
         */
        Kaluga(setOf(Capability.Notify, Capability.ErrorCodes)),

        /**
         * A peripheral of Chrome's simulated adapter, which the debugging connection of the browser plays. The adapter
         * has no command to notify, gives the page one failure for every ATT error code, and leaves a request it holds
         * unanswered for good when it ends the link, after which no connection gets through.
         */
        Simulated(setOf(Capability.HoldCccdWrite, Capability.ExceedAttributeLength)),
        ;

        companion object {
            /**
             * The player a test run's switch names: `true` for the script, `kaluga` for kaluga, `simulated` for Chrome's
             * simulated peripheral, anything else for none.
             */
            fun named(switch: String?): Player? = when (switch) {
                "true" -> Script
                "kaluga" -> Kaluga
                "simulated" -> Simulated
                else -> null
            }
        }
    }

    /**
     * A command the client writes to the control characteristic: a command byte, then the command's fields. A command that
     * holds back an answer has to be armed before the request it holds, as the client sends one ATT request at a time.
     */
    @BytesLayout
    sealed interface Command {

        /** Disarms everything, releases held answers and restores the values every connection starts with. */
        @SerializedByteValue(0x00)
        data object Reset : Command

        /** Holds the answer to the next read of the data characteristic for [releaseMillis], or until the link ends when 0. */
        @BytesLayout
        @SerializedByteValue(0x01)
        interface HoldRead : Command {
            val releaseMillis: UShort

            companion object {
                operator fun invoke(releaseAfter: Duration = Duration.ZERO): HoldRead = TestPeripheralCommandHoldReadData(releaseAfter.millis)
            }
        }

        /** Holds the answer to the next write of the data characteristic's CCCD for [releaseMillis], or until the link ends when 0. */
        @BytesLayout
        @SerializedByteValue(0x02)
        interface HoldCccdWrite : Command {
            val releaseMillis: UShort

            companion object {
                operator fun invoke(releaseAfter: Duration = Duration.ZERO): HoldCccdWrite = TestPeripheralCommandHoldCccdWriteData(releaseAfter.millis)
            }
        }

        /** Once a held request arrives, ends the link after [afterMillis]. */
        @BytesLayout
        @SerializedByteValue(0x03)
        interface DropWhenHeld : Command {
            val afterMillis: UShort

            companion object {
                operator fun invoke(after: Duration): DropWhenHeld = TestPeripheralCommandDropWhenHeldData(after.millis)
            }
        }

        /** Ends the link [afterMillis] after answering this command. */
        @BytesLayout
        @SerializedByteValue(0x04)
        interface Drop : Command {
            val afterMillis: UShort

            companion object {
                operator fun invoke(after: Duration): Drop = TestPeripheralCommandDropData(after.millis)
            }
        }

        /** Notifies [value] on the data characteristic [afterMillis] after answering this command. */
        @BytesLayout
        @SerializedByteValue(0x05)
        interface Notify : Command {
            val afterMillis: UShort

            @Unsized
            val value: ByteArray

            companion object {
                operator fun invoke(value: ByteArray, after: Duration = Duration.ZERO): Notify = TestPeripheralCommandNotifyData(after.millis, value)
            }
        }

        /** Answers every read and write of the error characteristic with the ATT error [code], or succeeds when 0. */
        @BytesLayout
        @SerializedByteValue(0x06)
        interface AnswerWithError : Command {
            val code: UByte

            companion object {
                operator fun invoke(code: Int): AnswerWithError = TestPeripheralCommandAnswerWithErrorData(code.toUByte())
            }
        }

        /** Indicates [value] on the indicate characteristic [afterMillis] after answering this command. */
        @BytesLayout
        @SerializedByteValue(0x07)
        interface Indicate : Command {
            val afterMillis: UShort

            @Unsized
            val value: ByteArray

            companion object {
                operator fun invoke(value: ByteArray, after: Duration = Duration.ZERO): Indicate = TestPeripheralCommandIndicateData(after.millis, value)
            }
        }

        /** Notifies [count] values on the data characteristic back to back, each its index as a little-endian u16. */
        @BytesLayout
        @SerializedByteValue(0x08)
        interface NotifyBurst : Command {
            val count: UShort

            companion object {
                operator fun invoke(count: Int): NotifyBurst = TestPeripheralCommandNotifyBurstData(count.toUShort())
            }
        }

        /** Sets the value of the long characteristic to [length] bytes counting up from 0. */
        @BytesLayout
        @SerializedByteValue(0x09)
        interface SetLongValue : Command {
            val length: UShort

            companion object {
                operator fun invoke(length: Int): SetLongValue = TestPeripheralCommandSetLongValueData(length.toUShort())
            }
        }

        /** Notifies [value] on twin characteristic [index] (0 or 1) [afterMillis] after answering this command. */
        @BytesLayout
        @SerializedByteValue(0x0A)
        interface NotifyTwin : Command {
            val afterMillis: UShort
            val index: UByte

            @Unsized
            val value: ByteArray

            companion object {
                operator fun invoke(index: Int, value: ByteArray, after: Duration = Duration.ZERO): NotifyTwin =
                    TestPeripheralCommandNotifyTwinData(after.millis, index.toUByte(), value)
            }
        }

        /** Adds the extra service and indicates Service Changed [afterMillis] after answering this command. */
        @BytesLayout
        @SerializedByteValue(0x0B)
        interface ChangeServices : Command {
            val afterMillis: UShort

            companion object {
                operator fun invoke(after: Duration = Duration.ZERO): ChangeServices = TestPeripheralCommandChangeServicesData(after.millis)
            }
        }

        /** Starts advertising the beacon, a second device with a name, manufacturer data and service data. */
        @SerializedByteValue(0x0C)
        data object StartBeacon : Command

        /** Stops advertising the beacon. The write is answered once it has stopped. */
        @SerializedByteValue(0x0D)
        data object StopBeacon : Command

        /** Notifies [length] bytes counting up from 0 on the data characteristic. */
        @BytesLayout
        @SerializedByteValue(0x0E)
        interface NotifyLength : Command {
            val length: UShort

            companion object {
                operator fun invoke(length: Int): NotifyLength = TestPeripheralCommandNotifyLengthData(length.toUShort())
            }
        }

        /** Sets the value of the long characteristic to [value]. */
        @BytesLayout
        @SerializedByteValue(0x0F)
        interface SetLongValueTo : Command {
            @Unsized
            val value: ByteArray

            companion object {
                operator fun invoke(value: ByteArray): SetLongValueTo = TestPeripheralCommandSetLongValueToData(value)
            }
        }

        /** Answers the MTU exchange of the next connection with at most [mtu]. */
        @BytesLayout
        @SerializedByteValue(0x10)
        interface CapMtu : Command {
            val mtu: UShort

            companion object {
                operator fun invoke(mtu: Int): CapMtu = TestPeripheralCommandCapMtuData(mtu.toUShort())
            }
        }
    }

    private val Duration.millis get() = inWholeMilliseconds.toUShort()
}

/** The bytes the control characteristic takes for this command. */
fun TestPeripheral.Command.encode(): ByteArray = TestPeripheralCommandFrame.encode(this).bytes
