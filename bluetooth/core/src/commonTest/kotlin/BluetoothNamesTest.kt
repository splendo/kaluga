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

package com.splendo.kaluga.bluetooth

import com.splendo.kaluga.bluetooth.test.randomUUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class BluetoothNamesTest {

    private val thermometer = uuidFrom("A1B2C3D4-0000-1000-8000-00805F9B34FB")
    private val temperature = uuidFrom("A1B2C3D4-0001-1000-8000-00805F9B34FB")
    private val interval = uuidFrom("A1B2C3D4-0002-1000-8000-00805F9B34FB")
    private val label = uuidFrom("2901")

    private val thermometerNames = ServiceNames(
        thermometer,
        "Thermometer",
        ServiceNames.Characteristic(temperature, "temperature", ServiceNames.Descriptor(label, "label")),
        ServiceNames.Characteristic(interval, "interval"),
    )

    @Test
    fun namesTheAttributesOfItsService() {
        assertEquals("Thermometer", thermometerNames.serviceName(thermometer))
        assertEquals("temperature", thermometerNames.characteristicName(thermometer, temperature))
        assertEquals("interval", thermometerNames.characteristicName(thermometer, interval))
        assertEquals("label", thermometerNames.descriptorName(thermometer, temperature, label))
        assertNull(thermometerNames.descriptorName(thermometer, interval, label))
    }

    @Test
    fun matchesUuidsRegardlessOfCase() {
        assertEquals("temperature", thermometerNames.characteristicName(uuidFrom(thermometer.uuidString.lowercase()), uuidFrom(temperature.uuidString.lowercase())))
    }

    @Test
    fun namesNoCharacteristicOfAnotherService() {
        val other = randomUUID()
        assertNull(thermometerNames.serviceName(other))
        assertNull(thermometerNames.characteristicName(other, temperature))
        assertNull(thermometerNames.descriptorName(other, temperature, label))
    }

    @Test
    fun combinesServices() {
        val battery = randomUUID()
        val level = randomUUID()
        val names = thermometerNames + ServiceNames(battery, "Battery", ServiceNames.Characteristic(level, "level"))

        assertEquals("Thermometer", names.serviceName(thermometer))
        assertEquals("Battery", names.serviceName(battery))
        assertEquals("temperature", names.characteristicName(thermometer, temperature))
        assertEquals("level", names.characteristicName(battery, level))
        assertNull(names.characteristicName(battery, temperature))
    }

    @Test
    fun noneNamesNothing() {
        assertNull(BluetoothNames.None.serviceName(thermometer))
        assertNull(BluetoothNames.None.characteristicName(thermometer, temperature))
        assertNull(BluetoothNames.None.descriptorName(thermometer, temperature, label))
        assertSame(thermometerNames, BluetoothNames.None + thermometerNames)
    }
}
