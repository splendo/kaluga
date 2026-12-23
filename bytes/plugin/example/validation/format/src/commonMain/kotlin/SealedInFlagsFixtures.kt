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
import com.splendo.kaluga.bytes.annotations.FlagIndex
import com.splendo.kaluga.bytes.annotations.FlagWidth
import com.splendo.kaluga.bytes.annotations.SerializedByteValue

/**
 * Layouts holding a sealed property whose discriminator their flag header packs, as a characteristic reserving a bit
 * of its flags for the shape of the fields that follow would have.
 */
object SealedInFlagsFixtures {

    /** A record split across notifications, told apart by one bit of the header. */
    @BytesLayout
    sealed interface Speed {
        /** The first notification, which carries the instantaneous speed. */
        @BytesLayout
        @SerializedByteValue(0x00)
        interface First : Speed {
            val instantaneous: UShort
        }

        /** A continuation of a split record, which leaves it out. */
        @BytesLayout
        @SerializedByteValue(0x01)
        interface Continued : Speed
    }

    /** The speed in the first bit of the header, the presence of the average in the next. */
    @BytesLayout
    interface BikeData {
        @FlagIndex(0)
        val speed: Speed

        @FlagIndex(1)
        val average: UShort?
    }

    /** Three shapes, so two bits of the header hold the discriminator and the properties beside it start above them. */
    @BytesLayout
    sealed interface Mode {
        @BytesLayout
        @SerializedByteValue(0x00)
        interface Off : Mode

        @BytesLayout
        @SerializedByteValue(0x01)
        interface Power : Mode {
            val watts: UShort
        }

        @BytesLayout
        @SerializedByteValue(0x03)
        interface Resistance : Mode {
            val level: Byte
        }
    }

    @BytesLayout
    interface Target {
        @FlagIndex(0)
        val mode: Mode

        @FlagIndex(2)
        val calibrated: Boolean
    }

    /** The same discriminators in a field `@FlagWidth` widens past the two bits they need. */
    @BytesLayout
    interface WideTarget {
        @FlagIndex(0)
        @FlagWidth(bits = 4)
        val mode: Mode

        @FlagIndex(4)
        val calibrated: Boolean
    }
}
