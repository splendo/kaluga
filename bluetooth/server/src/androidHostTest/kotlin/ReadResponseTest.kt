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

package com.splendo.kaluga.bluetooth.server

import org.junit.Test
import kotlin.test.assertContentEquals

class ReadResponseTest {

    private val value = ByteArray(300) { it.toByte() }

    @Test
    fun aReadResponseCarriesAllButOneByteOfTheMtu() {
        assertContentEquals(value.copyOf(22), readResponsePart(value, 23))
        assertContentEquals(value.copyOf(184), readResponsePart(value, 185))
    }

    @Test
    fun aShorterValueIsSentWhole() {
        assertContentEquals(value.copyOf(10), readResponsePart(value.copyOf(10), 23))
        assertContentEquals(value, readResponsePart(value, 517))
    }
}
