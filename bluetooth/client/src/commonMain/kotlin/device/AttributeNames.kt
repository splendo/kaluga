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

package com.splendo.kaluga.bluetooth.device

import com.splendo.kaluga.bluetooth.BluetoothNames
import com.splendo.kaluga.bluetooth.RemoteCharacteristic
import com.splendo.kaluga.bluetooth.RemoteDescriptor
import com.splendo.kaluga.bluetooth.RemoteService
import com.splendo.kaluga.bluetooth.uuidString

internal fun BluetoothNames.describe(service: RemoteService): String = named(serviceName(service.uuid), service.uuid.uuidString)

internal fun BluetoothNames.describe(characteristic: RemoteCharacteristic): String =
    named(characteristicName(characteristic.service.uuid, characteristic.uuid), characteristic.uuid.uuidString)

internal fun BluetoothNames.describe(descriptor: RemoteDescriptor): String = named(
    descriptorName(descriptor.characteristic.service.uuid, descriptor.characteristic.uuid, descriptor.uuid),
    descriptor.uuid.uuidString,
)

private fun named(name: String?, uuid: String): String = if (name == null) uuid else "$name $uuid"
