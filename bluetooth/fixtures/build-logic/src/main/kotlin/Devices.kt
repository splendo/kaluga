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

package com.splendo.kaluga.bluetooth.fixtures.scenarios

import org.gradle.api.GradleException

data class AdbDevice(val serial: String, val state: String)

/** The devices `adb devices` lists, whatever their state. */
fun parseAdbDevices(output: String): List<AdbDevice> = output.lineSequence()
    .mapNotNull { Regex("""^(\S+)\t(\S+)""").find(it) }
    .map { AdbDevice(it.groupValues[1], it.groupValues[2]) }
    .toList()

/** The serial of the one device of the [wanted] kind among [devices], or of [requested] when it is one. */
fun chooseAndroidDevice(wanted: Machine, devices: List<AdbDevice>, requested: String?, isEmulator: (String) -> Boolean): String {
    require(wanted.isAndroid)
    val wantsEmulator = wanted == Machine.AndroidEmulator
    val listed = devices.joinToString { device ->
        val kind = when {
            device.state != "device" -> device.state
            isEmulator(device.serial) -> "emulator"
            else -> "hardware"
        }
        "${device.serial} ($kind)"
    }.ifEmpty { "nothing" }
    if (requested != null) {
        val device = devices.find { it.serial == requested }
            ?: throw GradleException("-P${ScenarioProperties.ANDROID_SERIAL}=$requested is not attached; adb lists $listed")
        if (device.state != "device") throw GradleException("$requested is ${device.state}; adb lists $listed")
        if (isEmulator(requested) != wantsEmulator) {
            throw GradleException("$requested is ${if (wantsEmulator) "hardware" else "an emulator"}, and this task runs on ${wanted.text}")
        }
        return requested
    }
    val matching = devices.filter { it.state == "device" && isEmulator(it.serial) == wantsEmulator }
    return when (matching.size) {
        1 -> matching.single().serial

        0 -> throw GradleException("This task runs on ${wanted.text}, and adb lists $listed")

        else -> throw GradleException(
            "This task runs on ${wanted.text}, and adb lists several: $listed. Pick one with -P${ScenarioProperties.ANDROID_SERIAL}=<serial>",
        )
    }
}

/** Whether Bluetooth is on, as `system_profiler SPBluetoothDataType` reports it, or null when it does not say. */
fun macBluetoothOn(systemProfiler: String): Boolean? = Regex("""^\s*(?:State|Bluetooth Power): (On|Off)\s*$""", RegexOption.MULTILINE)
    .find(systemProfiler)
    ?.let { it.groupValues[1] == "On" }

/** The device file of a bumble `serial:` transport, or null for another transport. */
fun controllerDeviceFile(controller: String): String? = controller.takeIf { it.startsWith("serial:") }
    ?.removePrefix("serial:")
    ?.substringBefore(',')
