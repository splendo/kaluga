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

package com.splendo.kaluga.bytes.serialization

import com.splendo.kaluga.bytes.ByteOrder
import com.splendo.kaluga.bytes.annotations.Discriminator
import com.splendo.kaluga.bytes.annotations.Fallback
import com.splendo.kaluga.bytes.annotations.SerializedByteValue
import com.splendo.kaluga.bytes.layout.InternalBytesApi
import com.splendo.kaluga.bytes.layout.LayoutCompiler
import com.splendo.kaluga.bytes.layout.NumericSettings
import com.splendo.kaluga.bytes.layout.TypeLayout
import com.splendo.kaluga.bytes.annotations.Length
import com.splendo.kaluga.bytes.annotations.Unsized
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.EmptySerializersModule
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * An open enumeration: a sealed interface of objects with a `@SerializedByteValue` each and a `@Fallback` holding
 * nothing but its `@Discriminator`, so a value no object has is kept as it is and written back unchanged.
 */
@OptIn(InternalBytesApi::class)
class BytesFormatOpenEnumTest : BytesFormatTestBase(BytesFormatBackend.Factory) {

    @Serializable
    sealed interface Profile {
        @Serializable
        @SerializedByteValue(0x01)
        data object Legacy : Profile

        @Serializable
        @SerializedByteValue(0x02)
        data object Native : Profile

        @Serializable
        @Fallback
        data class Unknown(@Discriminator val raw: UByte) : Profile
    }

    @Serializable
    data class Connection(val profile: Profile, val channel: UByte)

    @Serializable
    sealed interface Command {
        @Serializable
        @SerializedByteValue(0x00, 0x10)
        data object Start : Command

        @Serializable
        @Fallback
        data class Other(@Discriminator val code: UShort) : Command
    }

    @Serializable
    data class Request(val command: Command, val argument: Byte)

    @Test
    fun encodesAKnownValueAsItsBytes() {
        validateEncoding(Connection(Profile.Legacy, 3u), bytes(0x01, 0x03))
        validateEncoding(Connection(Profile.Native, 3u), bytes(0x02, 0x03))
    }

    @Test
    fun keepsAValueNoObjectHas() {
        validateEncoding(Connection(Profile.Unknown(0x7Fu), 3u), bytes(0x7F, 0x03))
        val decoded = BytesFormat.decodeFromByteArray(Connection.serializer(), bytes(0xFE, 0x00))
        assertEquals(Connection(Profile.Unknown(0xFEu), 0u), decoded)
        assertContentEquals(bytes(0xFE, 0x00), BytesFormat.encodeToByteArray(Connection.serializer(), decoded))
    }

    @Test
    fun readsAWiderValueInTheDiscriminatorsOrder() {
        validateEncoding(Request(Command.Start, 1), bytes(0x00, 0x10, 0x01))
        validateEncoding(Request(Command.Other(0x1234u), 1), bytes(0x34, 0x12, 0x01))
    }

    @Test
    fun isAnOpenEnumerationInTheModel() {
        val layout = LayoutCompiler.compile(SerialDescriptorShape(Connection.serializer().descriptor, EmptySerializersModule()))
        val sealed = (layout.type as TypeLayout.Structure).fields.first().type as TypeLayout.Sealed
        val enumeration = sealed.asOpenEnumeration!!
        assertEquals(listOf(Profile.Legacy.serializer().descriptor.serialName, Profile.Native.serializer().descriptor.serialName), enumeration.values.keys.toList())
        assertContentEquals(bytes(0x01), enumeration.values.values.first().array)
        assertEquals(Profile.Unknown.serializer().descriptor.serialName, enumeration.fallback)
        assertEquals(NumericSettings.Natural(setOf(Length.`8_BIT`), signed = false), enumeration.discriminator)
        assertEquals(ByteOrder.LEAST_SIGNIFICANT_FIRST, enumeration.byteOrder)
    }

    @Serializable
    sealed interface Record {
        @Serializable
        @SerializedByteValue(0x01)
        data object Mark : Record

        @Serializable
        @Fallback
        data class Other(@Discriminator val type: UByte, @Unsized val payload: ByteArray) : Record
    }

    @Serializable
    data class Holder(val record: Record)

    @Test
    fun aFallbackWithMoreThanTheDiscriminatorIsNoEnumeration() {
        val layout = LayoutCompiler.compile(SerialDescriptorShape(Holder.serializer().descriptor, EmptySerializersModule()))
        assertNull(((layout.type as TypeLayout.Structure).fields.first().type as TypeLayout.Sealed).asOpenEnumeration)
    }

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
}
