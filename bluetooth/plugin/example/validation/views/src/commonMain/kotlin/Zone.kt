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
import com.splendo.kaluga.bytes.annotations.ByteStuffed
import com.splendo.kaluga.bytes.annotations.ByteStuffedCobs
import com.splendo.kaluga.bytes.annotations.BytesLayout
import com.splendo.kaluga.bytes.annotations.Generate
import com.splendo.kaluga.bytes.annotations.Postfix
import com.splendo.kaluga.bytes.annotations.Prefix

@Bluetooth
interface ZoneDevice {
    @Advertising
    val zoneService: ZoneService
}

@BluetoothService("1826")
interface ZoneService {
    val zone: ZoneCharacteristic
    val frame: FrameCharacteristic
}

/**
 * Byte-stuffed as a whole, so its view holds the frame unstuffed and cannot read an attribute's bytes in place; its view
 * also reads [values] from an unstuffed copy, so it lacks two things.
 */
@BytesLayout
@Prefix([0xF1.toByte()])
@Postfix([0xF2.toByte()])
@ByteStuffed
interface Framed {
    val value: Byte

    @ByteStuffedCobs
    val values: List<Byte>
}

/** [Framed] passes its view over for its DATA, without asking. */
@BluetoothCharacteristic("2ada")
interface FrameCharacteristic {
    @Readable
    val frame: Framed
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
