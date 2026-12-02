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

package com.splendo.kaluga.bluetooth.fixtures

import com.splendo.kaluga.bluetooth.annotations.Advertising
import com.splendo.kaluga.bluetooth.annotations.Bluetooth
import com.splendo.kaluga.bluetooth.annotations.BluetoothCharacteristic
import com.splendo.kaluga.bluetooth.annotations.BluetoothService
import com.splendo.kaluga.bluetooth.annotations.Notifiable
import com.splendo.kaluga.bluetooth.annotations.Readable
import com.splendo.kaluga.bluetooth.annotations.Writable

/** The data and control characteristics of the [TestPeripheral], for the scenarios that run through a generated client. */
@Bluetooth
interface TestPeripheralDevice {
    @Advertising
    val main: TestPeripheralMainService
}

@BluetoothService("6b7a0000-5d1c-4f0e-9a51-2f6f3c1d8e01")
interface TestPeripheralMainService {
    val data: TestPeripheralDataCharacteristic
    val control: TestPeripheralControlCharacteristic
}

@BluetoothCharacteristic("6b7a0001-5d1c-4f0e-9a51-2f6f3c1d8e01")
interface TestPeripheralDataCharacteristic {
    @Readable
    @Writable
    @Notifiable
    val value: ByteArray
}

@BluetoothCharacteristic("6b7a0002-5d1c-4f0e-9a51-2f6f3c1d8e01")
interface TestPeripheralControlCharacteristic {
    @Writable
    val command: TestPeripheral.Command
}

/** The control, result and notify characteristics a server serves the [TestCentral], for the scenarios that run through a generated server. */
@Bluetooth
interface TestCentralDevice {
    @Advertising
    val test: TestCentralService
}

@BluetoothService("6b7b0000-5d1c-4f0e-9a51-2f6f3c1d8e01")
interface TestCentralService {
    val control: TestCentralControlCharacteristic
    val result: TestCentralResultCharacteristic
    val notify: TestCentralNotifyCharacteristic
}

@BluetoothCharacteristic("6b7b0001-5d1c-4f0e-9a51-2f6f3c1d8e01")
interface TestCentralControlCharacteristic {
    @Notifiable
    val message: TestCentral.Message
}

@BluetoothCharacteristic("6b7b0002-5d1c-4f0e-9a51-2f6f3c1d8e01")
interface TestCentralResultCharacteristic {
    @Writable
    val report: TestCentral.Report
}

@BluetoothCharacteristic("6b7b0005-5d1c-4f0e-9a51-2f6f3c1d8e01")
interface TestCentralNotifyCharacteristic {
    @Notifiable
    val value: ByteArray
}
