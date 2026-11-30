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

import com.splendo.kaluga.bytes.example.format.HandWrittenOptionFixtures.Command
import com.splendo.kaluga.bytes.example.format.HandWrittenOptionFixtures.Mode
import com.splendo.kaluga.bytes.example.format.HandWrittenOptionFixtures.Profile
import com.splendo.kaluga.bytes.example.format.HandWrittenOptionFixtures.Record
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

/** The hand-written option tests every backend runs: the values a user declares are the values decoded. */
abstract class HandWrittenOptionSuite(backendFactory: ByteLayoutBackendFactory) : BytesFormatTestBase(backendFactory) {

    private val connection = HandWrittenOptionFixturesConnectionData.serializer()
    private val machine = HandWrittenOptionFixturesMachineData.serializer()

    @Test
    fun encodesAnEnumerationAsTheOpenEnumerationDoes() {
        validateEncoding(
            HandWrittenOptionFixturesConnectionData(Profile.Native, Command.Start, 7u, Profile.Legacy),
            connection,
            byteArrayOf(0x01, 0x02, 0x00, 0x10, 0x07, 0x01),
        )
        validateEncoding(
            HandWrittenOptionFixturesConnectionData(Profile.Unknown(0xF0u), Command.Other(0x1234), 7u, Profile.Unknown(0x7Fu)),
            connection,
            byteArrayOf(0x01, 0xF0.toByte(), 0x34, 0x12, 0x07, 0x7F),
        )
        val decoded = createBackend().decode(connection, byteArrayOf(0x00, 0x02, 0xFF.toByte(), 0xFE.toByte(), 0x00))
        assertSame(Profile.Native, decoded.profile)
        assertSame(Command.Stop, decoded.command)
    }

    @Test
    fun mixesHandWrittenOptionsWithSubLayouts() {
        validateEncoding(HandWrittenOptionFixturesMachineData(Mode.Idle, Mode.Running, listOf(Record.Ping)), machine, byteArrayOf(0x01, 0x01, 0x02, 0x01, 0x00))
        validateEncoding(
            HandWrittenOptionFixturesMachineData(HandWrittenOptionFixturesModeLevelData(0x0102), Mode.Unknown(0x7Fu), listOf(HandWrittenOptionFixturesRecordLevelData(5))),
            machine,
            byteArrayOf(0x01, 0x03, 0x02, 0x01, 0x7F, 0x02, 0x02, 0x05, 0x00),
        )
        val decoded = createBackend().decode(machine, byteArrayOf(0x01, 0x01, 0x02, 0x01, 0x00))
        assertSame(Mode.Idle, decoded.mode)
        assertSame(Mode.Running, decoded.next)
        assertSame(Record.Ping, decoded.records.single())
    }

    @Test
    fun keepsWhatNoOptionHas() {
        val bytes = byteArrayOf(0x00, 0x55, 0x30, 0x02, 0x0A, 0x0B)
        val decoded = createBackend().decode(machine, bytes)
        assertEquals(Mode.Unknown(0x55u), decoded.mode)
        val other = assertIs<Record.Other>(decoded.records.single())
        assertEquals(0x30u, other.type)
        assertContentEquals(byteArrayOf(0x0A, 0x0B), other.rest)
        assertContentEquals(bytes, createBackend().encode(machine, decoded))
    }

    @Test
    fun encodesTheSealedLayoutAsARootValue() {
        validateEncoding(Mode.Running, HandWrittenOptionFixturesModeData.InterfaceSerializer, byteArrayOf(0x02))
        validateEncoding(Mode.Unknown(0x09u), HandWrittenOptionFixturesModeData.InterfaceSerializer, byteArrayOf(0x09))
        assertSame(Mode.Idle, createBackend().decode(HandWrittenOptionFixturesModeData.InterfaceSerializer, byteArrayOf(0x01)))
    }

    @Test
    fun aWhenOverTheOptionsIsExhaustive() {
        fun describe(mode: Mode): String = when (mode) {
            Mode.Idle -> "idle"
            Mode.Running -> "running"
            is Mode.Level -> "level ${mode.value}"
            is Mode.Unknown -> "unknown ${mode.raw}"
        }
        assertEquals("running", describe(createBackend().decode(machine, byteArrayOf(0x00, 0x02)).mode))
        assertEquals("level 7", describe(createBackend().decode(machine, byteArrayOf(0x00, 0x03, 0x07, 0x00)).mode))
    }
}

class BytesFormatHandWrittenOptionTest : HandWrittenOptionSuite(BytesFormatBackend.Factory)

class ViewHandWrittenOptionTest : HandWrittenOptionSuite(ViewBackend.Factory) {

    @Test
    fun readsAndWritesInPlace() {
        val view = MutableHandWrittenOptionFixturesConnectionView(Profile.Legacy, Command.Start, 1u, null)
        assertSame(Profile.Legacy, view.profile)
        view.profile = Profile.Unknown(0x55u)
        view.command = Command.Other(0x0102)
        assertEquals(Profile.Unknown(0x55u), view.profile)
        assertEquals(Command.Other(0x0102), view.command)
        assertContentEquals(byteArrayOf(0x00, 0x55, 0x02, 0x01, 0x01), view.bytes)
        val machine = HandWrittenOptionFixturesMachineView.wrap(byteArrayOf(0x01, 0x01, 0x02, 0x01, 0x00))
        assertSame(Mode.Idle, machine.mode)
        assertSame(Record.Ping, machine.records.single())
        assertSame(Mode.Running, HandWrittenOptionFixturesModeFrame.wrap(byteArrayOf(0x02)).value)
    }
}

class HandWrittenOptionLayoutTest {

    @Test
    fun compilesAnEnumerationToTheLayoutOfTheOpenEnumeration() {
        assertEquals(
            OpenEnumFixturesConnectionData.LAYOUT_DUMP.replace("OpenEnumFixtures", "HandWrittenOptionFixtures"),
            HandWrittenOptionFixturesConnectionData.LAYOUT_DUMP,
        )
    }
}
