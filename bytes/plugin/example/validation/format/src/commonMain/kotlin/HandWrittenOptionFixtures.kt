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

package com.splendo.kaluga.bytes.example.format

import com.splendo.kaluga.bytes.annotations.BytesLayout
import com.splendo.kaluga.bytes.annotations.Discriminator
import com.splendo.kaluga.bytes.annotations.Fallback
import com.splendo.kaluga.bytes.annotations.LengthPrefix
import com.splendo.kaluga.bytes.annotations.SerializedByteValue
import com.splendo.kaluga.bytes.annotations.Unsized

/**
 * Hand-written options of sealed layouts: objects and a fallback class the user declares, beside sub-layouts with
 * fields, which DATA and the views hand out as they are.
 */
object HandWrittenOptionFixtures {

    /** The open enumeration [OpenEnumFixtures.Profile], declared as a sealed layout of hand-written options. */
    @BytesLayout
    sealed interface Profile {
        /** The profile every device supports. */
        @SerializedByteValue(0x01)
        data object Legacy : Profile

        @SerializedByteValue(0x02)
        data object Native : Profile

        /** A profile this version does not know, kept as its value. */
        @Fallback
        data class Unknown(@Discriminator val raw: UByte) : Profile
    }

    /** [OpenEnumFixtures.Command], declared as a sealed layout of hand-written options. */
    @BytesLayout
    sealed interface Command {
        @SerializedByteValue(0x00, 0x10)
        data object Start : Command

        @SerializedByteValue(0xFF.toByte(), 0xFE.toByte())
        data object Stop : Command

        @Fallback
        data class Other(@Discriminator val code: Short) : Command
    }

    /** [OpenEnumFixtures.Connection] of the enumerations above, written as the same bytes. */
    @BytesLayout
    interface Connection {
        val profile: Profile
        val command: Command
        val channel: UByte
        val fallback: Profile?
    }

    /** A mode of named values beside one that carries a level, and any other kept as its value. */
    @BytesLayout
    sealed interface Mode {
        @SerializedByteValue(0x01)
        data object Idle : Mode

        @SerializedByteValue(0x02)
        data object Running : Mode

        @BytesLayout
        @SerializedByteValue(0x03)
        interface Level : Mode {
            val value: Short
        }

        @Fallback
        data class Unknown(@Discriminator val raw: UByte) : Mode
    }

    /** Type-length-value records of a hand-written option, a sub-layout and a sub-layout fallback keeping the rest. */
    @BytesLayout
    @LengthPrefix
    sealed interface Record {
        @SerializedByteValue(0x01)
        data object Ping : Record

        @BytesLayout
        @SerializedByteValue(0x02)
        interface Level : Record {
            val value: Short
        }

        @BytesLayout
        @Fallback
        interface Other : Record {
            @Discriminator val type: UByte

            @Unsized val rest: ByteArray
        }
    }

    @BytesLayout
    interface Machine {
        val mode: Mode
        val next: Mode?

        @Unsized val records: List<Record>
    }
}
