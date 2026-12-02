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
import com.splendo.kaluga.bytes.annotations.Discriminator
import com.splendo.kaluga.bytes.annotations.Fallback
import com.splendo.kaluga.bytes.annotations.SerializedByteValue
import com.splendo.kaluga.bytes.annotations.Unsized

/**
 * The GATT central the server scenarios run against: `central.py` in this module's `python` directory, or a kaluga
 * client playing it. It finds the [service] the scenario's server advertises, subscribes to its [control]
 * characteristic, writes [Report.Ready] to [result], carries out every [Message] notified there and answers each with a
 * [Report] written there too.
 */
object TestCentral {
    val service: UUID = uuid(0x00)
    val control: UUID = uuid(0x01)
    val result: UUID = uuid(0x02)
    const val TYPED = 0x03
    const val RAW = 0x04
    const val NOTIFY = 0x05
    const val BOTH = 0x06
    const val INDICATE = 0x07
    val typed: UUID = uuid(TYPED)
    val raw: UUID = uuid(RAW)
    val notify: UUID = uuid(NOTIFY)

    /** A characteristic that can both notify and indicate. */
    val both: UUID = uuid(BOTH)

    /** A characteristic that can only indicate. */
    val indicate: UUID = uuid(INDICATE)

    const val ECHO_MISMATCH = 0xE0
    const val NO_TARGET = 0xE1
    const val FAILURE = 0xE2

    /** The most an instruction can stage at once: a notification at the default MTU, less the message header. */
    const val STAGE_SIZE = 23 - 3 - 2

    /** The UUID of the characteristic of the service a [target] names: the last byte of its first group. */
    fun uuid(target: Int): UUID = uuidFrom("6b7b00${target.toString(16).padStart(2, '0')}-5d1c-4f0e-9a51-2f6f3c1d8e01")

    /** What a scenario may need from the central beyond the instructions every player carries out. */
    enum class Capability(val description: String) {
        PreparedWrites("send prepared writes of its own"),
        ConfigureNotifications("write a Client Characteristic Configuration value of its choosing or tell notifications from indications"),
        HoldConfirmations("hold back the confirmation of an indication"),
    }

    /** Who plays the central, and what it can do. */
    enum class Player(val capabilities: Set<Capability>) {

        /** `central.py` on bumble. */
        Script(Capability.entries.toSet()),

        /** A kaluga client on another device, whose stack splits a long write itself. */
        Kaluga(emptySet()),
        ;

        companion object {
            /** The player a test run's switch names: `true` for the script, `kaluga` for kaluga, anything else for none. */
            fun named(switch: String?): Player? = when (switch) {
                "true" -> Script
                "kaluga" -> Kaluga
                else -> null
            }
        }
    }

    /**
     * An [instruction] as the server notifies it on the control characteristic, under an [id] the result carries back:
     * 1 to 253, as the other reports start with 0x00, 0xFE and 0xFF.
     */
    @BytesLayout
    interface Message {
        val id: UByte
        val instruction: Instruction

        companion object {
            operator fun invoke(id: UByte, instruction: Instruction): Message = TestCentralMessageData(id, instruction)
        }
    }

    /** An instruction byte, then the instruction's fields. A target is the last byte of the UUID of a characteristic, see [uuid]. */
    @BytesLayout
    sealed interface Instruction {

        /** Stages [value] after what is staged already. The result holds the staged length as a little-endian u16. */
        @BytesLayout
        @SerializedByteValue(0x01)
        interface Stage : Instruction {
            @Unsized
            val value: ByteArray

            companion object {
                operator fun invoke(value: ByteArray): Stage = TestCentralInstructionStageData(value)
            }
        }

        /** Clears the staged bytes. */
        @SerializedByteValue(0x02)
        data object Clear : Instruction

        /** Writes the staged bytes to [target] with response, as a long write when they do not fit in one request. */
        @BytesLayout
        @SerializedByteValue(0x03)
        interface Write : Instruction {
            val target: UByte

            companion object {
                operator fun invoke(target: Int): Write = TestCentralInstructionWriteData(target.toUByte())
            }
        }

        /** Sends one Prepare Write Request of [length] staged bytes from [start] at [offset] of [target]. */
        @BytesLayout
        @SerializedByteValue(0x04)
        interface Prepare : Instruction {
            val target: UByte
            val offset: UShort
            val start: UShort
            val length: UShort

            companion object {
                operator fun invoke(target: Int, offset: Int, start: Int, length: Int): Prepare =
                    TestCentralInstructionPrepareData(target.toUByte(), offset.toUShort(), start.toUShort(), length.toUShort())
            }
        }

        /** Sends an Execute Write Request with these [flags]: 1 writes the prepared queue, 0 cancels it. */
        @BytesLayout
        @SerializedByteValue(0x05)
        interface Execute : Instruction {
            val flags: UByte

            companion object {
                operator fun invoke(write: Boolean): Execute = TestCentralInstructionExecuteData(if (write) 1u else 0u)
            }
        }

        /** Disconnects, after answering. */
        @SerializedByteValue(0x06)
        data object Disconnect : Instruction

        /** Subscribes to [target] and forwards each notification as a [Report.Forwarded]. */
        @BytesLayout
        @SerializedByteValue(0x07)
        interface Subscribe : Instruction {
            val target: UByte

            companion object {
                operator fun invoke(target: Int): Subscribe = TestCentralInstructionSubscribeData(target.toUByte())
            }
        }

        @BytesLayout
        @SerializedByteValue(0x08)
        interface Unsubscribe : Instruction {
            val target: UByte

            companion object {
                operator fun invoke(target: Int): Unsubscribe = TestCentralInstructionUnsubscribeData(target.toUByte())
            }
        }

        /**
         * Writes [value] to the Client Characteristic Configuration descriptor of [target]: 0x0001 for notifications, 0x0002
         * for indications, 0x0000 for neither. From then on it forwards each notification and indication of [target] as a
         * [Report.Forwarded] that says which it was. The status is that of the write.
         */
        @BytesLayout
        @SerializedByteValue(0x0A)
        interface Configure : Instruction {
            val target: UByte
            val value: UShort

            companion object {
                operator fun invoke(target: Int, value: Int): Configure = TestCentralInstructionConfigureData(target.toUByte(), value.toUShort())
            }
        }

        /**
         * Holds back the confirmation of the next indication for [millis], then confirms it after a [Report.Confirming]
         * ([CONFIRM]), disconnects instead ([DISCONNECT]), or keeps it back until the link ends ([KEEP], which ignores
         * [millis]).
         */
        @BytesLayout
        @SerializedByteValue(0x0B)
        interface HoldConfirmation : Instruction {
            val millis: UShort
            val then: UByte

            companion object {
                const val CONFIRM = 0x00
                const val DISCONNECT = 0x01
                const val KEEP = 0x02

                operator fun invoke(millis: Int, then: Int): HoldConfirmation = TestCentralInstructionHoldConfirmationData(millis.toUShort(), then.toUByte())
            }
        }

        /** Requests an MTU of [mtu]. The result holds the MTU the central then has as a little-endian u16. */
        @BytesLayout
        @SerializedByteValue(0x09)
        interface RequestMtu : Instruction {
            val mtu: UShort

            companion object {
                operator fun invoke(mtu: Int): RequestMtu = TestCentralInstructionRequestMtuData(mtu.toUShort())
            }
        }
    }

    /** What the central writes to the result characteristic. */
    @BytesLayout
    sealed interface Report {

        /** A notification or indication of [target] the central received, as [kind] says. */
        @BytesLayout
        @SerializedByteValue(0x00)
        interface Forwarded : Report {
            val target: UByte

            /** [NOTIFICATION], [INDICATION], or [UNKNOWN] for a player that cannot tell them apart. */
            val kind: UByte

            @Unsized
            val value: ByteArray

            companion object {
                const val UNKNOWN = 0x00
                const val NOTIFICATION = 0x01
                const val INDICATION = 0x02

                operator fun invoke(target: UByte, kind: Int, value: ByteArray): Forwarded = TestCentralReportForwardedData(target, kind.toUByte(), value)
            }
        }

        /**
         * Written as the central is about to send a confirmation it held back. It sends the confirmation once this write
         * is answered, so a server has taken this report by the time the confirmation arrives.
         */
        @SerializedByteValue(0xFF.toByte())
        data object Confirming : Report

        /**
         * Written once the central's subscription to the control characteristic is in place at the central. A stack may
         * report a notification that arrives as it acknowledges the subscription before it reports the subscription
         * done, so the server sends its first instruction after this report.
         */
        @SerializedByteValue(0xFE.toByte())
        data object Ready : Report

        /**
         * The result of the message with this [id]: [status] 0 for success, the ATT error code, [ECHO_MISMATCH] when an echoed
         * part of a prepared write differed from what was sent, [NO_TARGET] for a missing target or [FAILURE] for anything else.
         */
        @BytesLayout
        @Fallback
        interface Result : Report {
            @Discriminator
            val id: UByte
            val status: UByte

            @Unsized
            val data: ByteArray

            companion object {
                operator fun invoke(id: UByte, status: UByte, data: ByteArray): Result = TestCentralReportResultData(id, status, data)
            }
        }
    }
}

/** The bytes the server notifies on the control characteristic for this message. */
fun TestCentral.Message.encode(): ByteArray = TestCentralMessageView.encode(this).bytes

/** The bytes the central writes to the result characteristic for this report. */
fun TestCentral.Report.encode(): ByteArray = TestCentralReportFrame.encode(this).bytes
