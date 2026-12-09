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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ScenarioRunTest {

    private val settings = ScenarioSettings(
        repository = "/kaluga",
        gradlew = "/kaluga/gradlew",
        adb = "/sdk/adb",
        testBinary = "/kaluga/test.kexe",
        logs = "/logs",
        python = "/venv/python",
        controller = "serial:/dev/cu.usbmodem1",
        scenarioClass = null,
        androidSerial = null,
    )

    @Test
    fun namesTheTasks() {
        assertEquals(
            listOf(
                "androidEmulatorClientScenariosWithBumbleVirtual",
                "androidEmulatorServerScenariosWithBumbleVirtual",
                "androidEmulatorScenariosWithBumbleVirtual",
                "androidHardwareClientScenariosWithBumbleOnAir",
                "androidHardwareServerScenariosWithBumbleOnAir",
                "macClientScenariosWithBumbleOnAir",
                "macServerScenariosWithBumbleOnAir",
                "androidHardwareClientScenariosWithMac",
                "androidHardwareServerScenariosWithMac",
                "macClientScenariosWithAndroidHardware",
                "macServerScenariosWithAndroidHardware",
            ),
            ScenarioRun.all.map { it.taskName },
        )
    }

    @Test
    fun runsBothSidesOnTheEmulatorInOneTestRun() {
        val command = ScenarioRun(Machine.AndroidEmulator, Sides.Both, Peer.BumbleVirtual).command(settings.copy(androidSerial = "emulator-5554"))
        assertEquals(
            listOf(
                "/kaluga/script/start_netsim_devices.sh",
                "--",
                "/kaluga/gradlew",
                ":bluetooth:fixtures:connectedAndroidDeviceTest",
                "-Pandroid.testInstrumentationRunnerArguments.netsimPeripheral=true",
                "-Pandroid.testInstrumentationRunnerArguments.netsimCentral=true",
            ),
            command.commandLine,
        )
        assertEquals("emulator-5554", command.environment["ANDROID_SERIAL"])
        assertEquals("/venv/python", command.environment["NETSIM_PYTHON"])
    }

    @Test
    fun startsOnePeerOnTheController() {
        val command = ScenarioRun(Machine.Mac, Sides.Server, Peer.BumbleOnAir).command(settings.copy(scenarioClass = scenarioClass("CentralLongWriteTest")))
        assertEquals(
            listOf(
                "/kaluga/script/start_netsim_devices.sh",
                "--only",
                "central",
                "--transport",
                "serial:/dev/cu.usbmodem1",
                "--",
                "/kaluga/test.kexe",
                "--ktest_filter=com.splendo.kaluga.bluetooth.fixtures.CentralLongWriteTest.*",
            ),
            command.commandLine,
        )
        assertEquals("true", command.environment["KALUGA_BLUETOOTH_TEST_CENTRAL"])
        assertNull(command.environment["KALUGA_BLUETOOTH_TEST_PERIPHERAL"])
        assertNull(command.environment["ANDROID_SERIAL"])
    }

    @Test
    fun leavesOutWhatTheControllerCannotDo() {
        assertEquals(
            "com.splendo.kaluga.bluetooth.fixtures.Peripheral*-com.splendo.kaluga.bluetooth.fixtures.PeripheralErrorResponseTest.insufficientAuthenticationOn*",
            ScenarioRun(Machine.Mac, Sides.Client, Peer.BumbleOnAir).testBinaryFilter(null),
        )
        val androidHardware = ScenarioRun(Machine.AndroidHardware, Sides.Client, Peer.BumbleOnAir)
        assertEquals("com.splendo.kaluga.bluetooth.fixtures.PeripheralScanTest", androidHardware.instrumentationArguments(null)["notClass"])
        assertEquals(
            mapOf("netsimPeripheral" to "true", "class" to "com.splendo.kaluga.bluetooth.fixtures.PeripheralScanTest"),
            androidHardware.instrumentationArguments(scenarioClass("PeripheralScanTest")),
        )
    }

    @Test
    fun hasKalugaPlayTheOtherSide() {
        val command = ScenarioRun(Machine.Mac, Sides.Client, Peer.AndroidHardware).command(settings.copy(androidSerial = "R5"))
        assertEquals(listOf("/kaluga/script/run_bluetooth_kaluga_peer_scenarios.sh", "client", "macos"), command.commandLine)
        assertEquals("/kaluga/test.kexe", command.environment["KEXE"])
        assertEquals("R5", command.environment["ANDROID_SERIAL"])
        assertEquals(Machine.AndroidHardware, ScenarioRun(Machine.Mac, Sides.Server, Peer.AndroidHardware).android)
        assertTrue(ScenarioRun(Machine.AndroidHardware, Sides.Server, Peer.Mac).needsMac)
    }

    @Test
    fun readsTheScenarioClass() {
        assertEquals("com.splendo.kaluga.bluetooth.fixtures.PeripheralLongValueTest", scenarioClass("PeripheralLongValueTest"))
        assertEquals("com.example.SomeTest", scenarioClass("com.example.SomeTest"))
        assertThrows(IllegalArgumentException::class.java) { scenarioClass("PeripheralLongValueTest#readsALongValue") }
    }

    @Test
    fun choosesTheAndroidDevice() {
        val devices = parseAdbDevices(
            """
            * daemon started successfully
            List of devices attached
            emulator-5554	device
            R5CT	device
            R9XX	unauthorized

            """.trimIndent(),
        )
        assertEquals(listOf(AdbDevice("emulator-5554", "device"), AdbDevice("R5CT", "device"), AdbDevice("R9XX", "unauthorized")), devices)
        val isEmulator = { serial: String -> serial.startsWith("emulator-") }
        assertEquals("emulator-5554", chooseAndroidDevice(Machine.AndroidEmulator, devices, null, isEmulator))
        assertEquals("R5CT", chooseAndroidDevice(Machine.AndroidHardware, devices, null, isEmulator))
        val onlyEmulator = devices.take(1)
        val missing = assertThrows(GradleException::class.java) { chooseAndroidDevice(Machine.AndroidHardware, onlyEmulator, null, isEmulator) }
        assertEquals("This task runs on Android hardware, and adb lists emulator-5554 (emulator)", missing.message)
        val wrongKind = assertThrows(GradleException::class.java) { chooseAndroidDevice(Machine.AndroidHardware, devices, "emulator-5554", isEmulator) }
        assertEquals("emulator-5554 is an emulator, and this task runs on Android hardware", wrongKind.message)
        val several = devices + AdbDevice("emulator-5556", "device")
        assertThrows(GradleException::class.java) { chooseAndroidDevice(Machine.AndroidEmulator, several, null, isEmulator) }
        assertEquals("emulator-5556", chooseAndroidDevice(Machine.AndroidEmulator, several, "emulator-5556", isEmulator))
    }

    @Test
    fun readsTheMacAndTheController() {
        assertEquals(true, macBluetoothOn("Bluetooth Controller:\n          Address: 84:2F:57:75:13:4B\n          State: On\n"))
        assertEquals(false, macBluetoothOn("          State: Off\n"))
        assertNull(macBluetoothOn(""))
        assertEquals("/dev/cu.usbmodem1", controllerDeviceFile("serial:/dev/cu.usbmodem1,1000000"))
        assertNull(controllerDeviceFile("tcp-client:127.0.0.1:1234"))
    }
}
