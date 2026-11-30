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

import com.splendo.kaluga.bytes.example.format.OpenEnumFixtures.Command
import com.splendo.kaluga.bytes.example.format.OpenEnumFixtures.Profile
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** The open enumeration tests every backend runs: a value the reader does not know survives a round trip. */
abstract class OpenEnumSuite(backendFactory: ByteLayoutBackendFactory) : BytesFormatTestBase(backendFactory) {

    private val serializer = OpenEnumFixturesConnectionData.serializer()

    @Test
    fun encodesKnownValuesAsTheirBytes() {
        validateEncoding(
            OpenEnumFixturesConnectionData(Profile.Native, Command.Start, 7u, Profile.Legacy),
            serializer,
            byteArrayOf(0x01, 0x02, 0x00, 0x10, 0x07, 0x01),
        )
        validateEncoding(
            OpenEnumFixturesConnectionData(Profile.Legacy, Command.Stop, 0u, null),
            serializer,
            byteArrayOf(0x00, 0x01, 0xFF.toByte(), 0xFE.toByte(), 0x00),
        )
    }

    @Test
    fun keepsAValueNoObjectHas() {
        validateEncoding(
            OpenEnumFixturesConnectionData(Profile.Unknown(0xF0u), Command.Other(0x1234), 7u, Profile.Unknown(0x7Fu)),
            serializer,
            byteArrayOf(0x01, 0xF0.toByte(), 0x34, 0x12, 0x07, 0x7F),
        )
        val bytes = byteArrayOf(0x00, 0x7F, 0xFF.toByte(), 0xFF.toByte(), 0x00)
        val decoded = createBackend().decode(serializer, bytes)
        assertEquals(Profile.Unknown(0x7Fu), decoded.profile)
        assertEquals(Command.Other(-1), decoded.command)
        assertContentEquals(bytes, createBackend().encode(serializer, decoded))
    }

    @Test
    fun aWhenOverTheValuesIsExhaustive() {
        fun describe(profile: Profile): String = when (profile) {
            Profile.Legacy -> "legacy"
            Profile.Native -> "native"
            is Profile.Unknown -> "unknown ${profile.raw}"
        }
        val decoded = createBackend().decode(serializer, byteArrayOf(0x00, 0x02, 0x00, 0x10, 0x00))
        assertEquals("native", describe(decoded.profile))
        assertEquals("unknown 200", describe(createBackend().decode(serializer, byteArrayOf(0x00, 0xC8.toByte(), 0x00, 0x10, 0x00)).profile))
    }

    @Test
    fun keepsAValueNoSubLayoutHas() {
        val serializer = OpenEnumFixturesSessionData.serializer()
        validateEncoding(OpenEnumFixturesSessionData(OpenEnumFixturesModeRunningData, 3u), serializer, byteArrayOf(0x02, 0x03))
        validateEncoding(OpenEnumFixturesSessionData(OpenEnumFixturesModeOtherData(0x7Fu), 3u), serializer, byteArrayOf(0x7F, 0x03))
    }
}

class BytesFormatOpenEnumTest : OpenEnumSuite(BytesFormatBackend.Factory)

class ViewOpenEnumTest : OpenEnumSuite(ViewBackend.Factory) {

    @Test
    fun readsAndWritesInPlace() {
        val view = MutableOpenEnumFixturesConnectionView(Profile.Legacy, Command.Start, 1u, null)
        assertEquals(Profile.Legacy, view.profile)
        view.profile = Profile.Unknown(0x55u)
        view.command = Command.Other(0x0102)
        assertEquals(Profile.Unknown(0x55u), view.profile)
        assertEquals(Command.Other(0x0102), view.command)
        assertContentEquals(byteArrayOf(0x00, 0x55, 0x02, 0x01, 0x01), view.bytes)
    }

    @Test
    fun readsASealedLayoutAsItsObjects() {
        val view = MutableOpenEnumFixturesSessionView(OpenEnumFixturesModeIdleData, 1u)
        assertSame(OpenEnumFixturesModeIdleData, view.mode)
        view.mode = OpenEnumFixturesModeOtherData(0x55u)
        assertEquals(OpenEnumFixturesModeOtherData(0x55u), view.mode)
        view.mode = OpenEnumFixturesModeRunningData
        assertContentEquals(byteArrayOf(0x02, 0x01), view.bytes)
    }
}
