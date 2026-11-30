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
import com.splendo.kaluga.bytes.annotations.Length
import com.splendo.kaluga.bytes.annotations.LengthPrefix
import com.splendo.kaluga.bytes.annotations.OtherFlags
import com.splendo.kaluga.bytes.annotations.Size

/**
 * Words of named bits, a protocol field of option bits that a later version extends: the bits a layout knows are its
 * `@FlagIndex` Booleans, and its `@OtherFlags` property keeps every other bit of the header as it was read.
 */
object OtherFlagsFixtures {

    /** How a reading was taken: the bits this version knows, over every other bit of the word. */
    @BytesLayout
    interface ReadingOptions {
        /** The reading is in kelvin rather than degrees. */
        @FlagIndex(0)
        val kelvin: Boolean

        @FlagIndex(3)
        val calibrated: Boolean

        /** The bits a later version sets. */
        @OtherFlags
        val other: UByte
    }

    /** A measurement whose header holds its presence bit, its size selector and the count of its readings besides the bits it knows. */
    @BytesLayout
    interface Measurement {
        @FlagIndex(0)
        val active: Boolean
        val note: UByte?

        @FlagIndex(2)
        @Size(Length.`8_BIT`)
        @Size(Length.`16_BIT`)
        val level: Int

        @OtherFlags
        val other: UShort

        @FlagIndex(8)
        @LengthPrefix
        val readings: List<UByte>
        val tail: UByte
    }

    /** The options of every reading in a log, one word each. */
    @BytesLayout
    interface History {
        val options: ReadingOptions
        val entries: List<ReadingOptions>
    }
}
