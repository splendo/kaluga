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

import com.splendo.kaluga.bluetooth.CharacteristicProperty
import com.splendo.kaluga.bluetooth.GattResponse
import com.splendo.kaluga.bluetooth.Service
import com.splendo.kaluga.bluetooth.test.randomUUID
import com.splendo.kaluga.bluetooth.test.server.MockConnectedDevice
import com.splendo.kaluga.bluetooth.test.server.MockLocalServiceWrapperBuilder
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * What a central's writes to the Client Characteristic Configuration descriptor of the Android server do.
 */
class ClientCharacteristicConfigurationTest {

    private class Fixture(properties: Set<CharacteristicProperty.Notifiable>) {
        var subscribed = 0
        var unsubscribed = 0
        val characteristic: LocalCharacteristic.Notifiable = LocalServiceDSL(
            randomUUID(),
            Service.Type.PRIMARY,
            { _, _, _ -> true },
            { _, _ -> },
            { _, _ -> },
            { },
            { uuid -> LocalDescriptorDSL(uuid, { _, _ -> }, { _, _ -> }) },
            MockLocalServiceWrapperBuilder(),
        ).apply {
            characteristic(randomUUID()) {
                notifiable(properties, onSubscribe = { subscribed++ }, onUnsubscribe = { unsubscribed++ })
            }
        }.build().characteristics.single() as LocalCharacteristic.Notifiable
        val configuration = ClientCharacteristicConfiguration(characteristic)
        val device = MockConnectedDevice()

        fun write(vararg value: Byte) = configuration.write(device, value, 0)
        fun read() = assertIs<GattResponse.ReadSuccess>(configuration.read(device, 0)).value
    }

    @Test
    fun aWriteSetsTheConfigurationToTheValueWritten() {
        val fixture = Fixture(setOf(CharacteristicProperty.Notify, CharacteristicProperty.Indicate))
        assertEquals(GattResponse.WriteSuccess.Acknowledged, fixture.write(0x01, 0x00))
        assertEquals(GattResponse.WriteSuccess.Acknowledged, fixture.write(0x02, 0x00))
        assertContentEquals(byteArrayOf(0x02, 0x00), fixture.read())
        assertEquals(true, fixture.configuration.indicates(fixture.device))

        assertEquals(GattResponse.WriteSuccess.Acknowledged, fixture.write(0x01, 0x00))
        assertContentEquals(byteArrayOf(0x01, 0x00), fixture.read())
        assertEquals(false, fixture.configuration.indicates(fixture.device))
    }

    @Test
    fun switchingTheKindKeepsOneSubscription() {
        val fixture = Fixture(setOf(CharacteristicProperty.Notify, CharacteristicProperty.Indicate))
        fixture.write(0x01, 0x00)
        fixture.write(0x02, 0x00)
        assertEquals(listOf(fixture.device), fixture.characteristic.subscribedDevices.value)
        assertEquals(1, fixture.subscribed)

        assertEquals(GattResponse.WriteSuccess.Acknowledged, fixture.write(0x00, 0x00))
        assertContentEquals(byteArrayOf(0x00, 0x00), fixture.read())
        assertTrue(fixture.characteristic.subscribedDevices.value.isEmpty())
        assertEquals(1, fixture.unsubscribed)
    }

    @Test
    fun aKindTheCharacteristicLacksIsRefused() {
        val fixture = Fixture(setOf(CharacteristicProperty.Notify))
        assertEquals(GattResponse.ClientCharacteristicConfigurationDescriptorImproperlyConfigured, fixture.write(0x02, 0x00))
        assertContentEquals(byteArrayOf(0x00, 0x00), fixture.read())
        assertTrue(fixture.characteristic.subscribedDevices.value.isEmpty())
    }
}
