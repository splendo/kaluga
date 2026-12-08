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
import com.splendo.kaluga.bytes.annotations.SerializedByteValue
import kotlinx.serialization.Serializable

/**
 * Open enumerations: a value the reader does not know is kept as it is and written back unchanged, so a reader
 * survives what a later version of the other side sends.
 */
object OpenEnumFixtures {

    /** The profile a connection runs, one of the known ones or any other. */
    @Serializable
    sealed interface Profile {
        /** The profile every device supports. */
        @Serializable
        @SerializedByteValue(0x01)
        data object Legacy : Profile

        @Serializable
        @SerializedByteValue(0x02)
        data object Native : Profile

        /** A profile this version does not know, kept as its value. */
        @Serializable
        @Fallback
        data class Unknown(@Discriminator val raw: UByte) : Profile
    }

    /** A command code of two bytes, read as a signed number in the frame's order. */
    @Serializable
    sealed interface Command {
        @Serializable
        @SerializedByteValue(0x00, 0x10)
        data object Start : Command

        @Serializable
        @SerializedByteValue(0xFF.toByte(), 0xFE.toByte())
        data object Stop : Command

        @Serializable
        @Fallback
        data class Other(@Discriminator val code: Short) : Command
    }

    @BytesLayout
    interface Connection {
        val profile: Profile
        val command: Command
        val channel: UByte
        val fallback: Profile?
    }

    /** An open enumeration declared as a sealed layout, read as the DATA objects of its sub-layouts. */
    @BytesLayout
    sealed interface Mode {
        @BytesLayout
        @SerializedByteValue(0x01)
        interface Idle : Mode

        @BytesLayout
        @SerializedByteValue(0x02)
        interface Running : Mode

        /** A mode this version does not know, kept as its value. */
        @BytesLayout
        @Fallback
        interface Other : Mode {
            @Discriminator val raw: UByte
        }
    }

    @BytesLayout
    interface Session {
        val mode: Mode
        val level: UByte
    }
}
