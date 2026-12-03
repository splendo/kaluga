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

import com.splendo.kaluga.base.collections.concurrentMutableMapOf
import com.splendo.kaluga.bluetooth.CharacteristicProperty
import com.splendo.kaluga.bluetooth.Descriptor
import com.splendo.kaluga.bluetooth.GattResponse

/**
 * The Client Characteristic Configuration descriptor of a [LocalCharacteristic.Notifiable], which Android leaves to the
 * server: a central subscribes to the characteristic by writing it.
 */
internal class ClientCharacteristicConfiguration(private val characteristic: LocalCharacteristic.Notifiable) {

    private companion object {
        // Raw values, as the mockable android.jar of host tests has no BluetoothGattDescriptor constants.
        val DISABLED = byteArrayOf(0x00, 0x00)
        val NOTIFY = byteArrayOf(0x01, 0x00)
        val INDICATE = byteArrayOf(0x02, 0x00)
    }

    private val values = concurrentMutableMapOf<ConnectedDevice, ByteArray>()

    /** Whether [device] configured indications rather than notifications, or `null` if it is not subscribed through it. */
    fun indicates(device: ConnectedDevice): Boolean? = values[device]?.contentEquals(INDICATE)

    fun read(device: ConnectedDevice, offset: Int): GattResponse.ReadResponse = when {
        offset != 0 -> GattResponse.InvalidOffset
        else -> GattResponse.ReadSuccess(values[device] ?: DISABLED)
    }

    fun write(device: ConnectedDevice, value: ByteArray, offset: Int): GattResponse.WriteResponse = when {
        offset != 0 -> GattResponse.InvalidOffset

        value.size != DISABLED.size -> GattResponse.InvalidAttributeValueLength

        (value.contentEquals(INDICATE) && characteristic.properties.contains(CharacteristicProperty.Indicate)) ||
            (value.contentEquals(NOTIFY) && characteristic.properties.contains(CharacteristicProperty.Notify)) -> {
            // The value replaces the configuration: indications after notifications switch to indications.
            values[device] = value.copyOf()
            characteristic.subscribe(device)
            GattResponse.WriteSuccess.Acknowledged
        }

        value.contentEquals(DISABLED) -> {
            values.remove(device)
            characteristic.unsubscribe(device)
            GattResponse.WriteSuccess.Acknowledged
        }

        else -> GattResponse.ClientCharacteristicConfigurationDescriptorImproperlyConfigured
    }

    /** Ends the subscription of [device], which Android does not report when a central disconnects. */
    fun disconnected(device: ConnectedDevice) {
        values.remove(device)
        characteristic.unsubscribe(device)
    }

    fun descriptor(
        encrypted: Boolean,
        registerReadAction: LocalDescriptorRegisterReadAction,
        registerWriteAction: LocalDescriptorRegisterWriteAction,
        wrapperBuilder: LocalServiceWrapperBuilder,
    ): LocalDescriptor = LocalDescriptorDSL(Descriptor.CLIENT_CHARACTERISTIC_CONFIGURATION_DESCRIPTOR, registerReadAction, registerWriteAction).apply {
        readable(encrypted) { device, offset -> read(device, offset) }
        writable(encrypted) { device, value, offset -> write(device, value, offset) }
    }.build(characteristic, wrapperBuilder)
}
