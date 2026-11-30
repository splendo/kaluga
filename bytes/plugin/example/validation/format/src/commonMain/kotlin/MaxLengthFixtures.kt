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
import com.splendo.kaluga.bytes.annotations.DeltaCoded
import com.splendo.kaluga.bytes.annotations.Length
import com.splendo.kaluga.bytes.annotations.MaxLength
import com.splendo.kaluga.bytes.annotations.NullTerminated
import com.splendo.kaluga.bytes.annotations.Unsized

object MaxLengthFixtures {
    /** A log line: a short name, a few readings, and whatever bytes follow, each bounded for a reader with fixed buffers. */
    @BytesLayout
    interface Entry {
        @MaxLength(8)
        val name: String

        @MaxLength(4)
        val readings: List<UShort>

        @MaxLength(3)
        @NullTerminated
        val tags: List<Byte>

        @MaxLength(16)
        @Unsized
        val payload: ByteArray
    }

    @BytesLayout
    interface Samples {
        @MaxLength(5)
        @DeltaCoded(Length.`8_BIT`)
        val samples: List<Short>
    }

    @BytesLayout
    interface Label {
        val id: UByte

        @MaxLength(6)
        @NullTerminated
        val text: String
    }
}
