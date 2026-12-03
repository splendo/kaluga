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

package com.splendo.kaluga.bluetooth.views

import com.splendo.kaluga.bluetooth.annotations.Advertising
import com.splendo.kaluga.bluetooth.annotations.Bluetooth
import com.splendo.kaluga.bluetooth.annotations.BluetoothCharacteristic
import com.splendo.kaluga.bluetooth.annotations.BluetoothService
import com.splendo.kaluga.bluetooth.annotations.LayoutAs
import com.splendo.kaluga.bluetooth.annotations.Notifiable
import com.splendo.kaluga.bluetooth.annotations.Readable
import com.splendo.kaluga.bluetooth.annotations.Writable
import com.splendo.kaluga.bytes.annotations.Generate

@Bluetooth
interface ZoneDevice {
    @Advertising
    val zoneService: ZoneService
}

@BluetoothService("1826")
interface ZoneService {
    val zone: ZoneCharacteristic
}

/** [HeartRate], which generates both DATA and a view, handled as its DATA for one value and through its view for the other. */
@BluetoothCharacteristic("2ad9")
interface ZoneCharacteristic {
    @Readable
    @Notifiable
    @LayoutAs(Generate.DATA)
    val zone: HeartRate

    @Writable
    val target: HeartRate
}
