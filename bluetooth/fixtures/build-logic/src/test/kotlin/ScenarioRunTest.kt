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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ScenarioRunTest {

    private val settings = ScenarioSettings(
        repository = "/kaluga",
        gradlew = "/kaluga/gradlew",
        adb = "/sdk/adb",
        emulator = "/sdk/emulator/emulator",
        testBinary = "/kaluga/test.kexe",
        logs = "/logs",
        python = "/venv/python",
        controller = "serial:/dev/cu.usbmodem1",
        peerController = "serial:/dev/cu.usbmodem2",
        avd = null,
        scenarioClass = null,
        androidSerial = null,
    )

    @Test
    fun namesTheTasks() {
        val names = ScenarioRun.all.map { it.taskName }
        assertEquals(names.size, names.toSet().size)
        assertTrue(
            names.containsAll(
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
                    "chromeClientScenariosWithChromeSimulated",
                    "iosOnMacClientScenariosWithBumbleOnAir",
                    "iosOnMacServerScenariosWithBumbleOnAir",
                    "iosOnMacClientScenariosWithAndroidEmulator",
                    "androidHardwareServerScenariosWithIosOnMac",
                    "macVirtualScenariosWithBumbleVirtual",
                    "macVirtualClientScenariosWithBumbleVirtual",
                    "iosOnMacVirtualServerScenariosWithBumbleVirtual",
                    "macVirtualXctestScenariosWithBumbleVirtual",
                    "macVirtualXctestClientScenariosWithBumbleVirtual",
                    "macVirtualXctestServerScenariosWithBumbleVirtual",
                ),
            ),
        )
    }

    @Test
    fun documentsEveryTask() {
        val readme = File("../README.md").readText()
        val documented = Regex(
            """\b(?:androidEmulator|androidEmulatorOnAir|androidHardware|macVirtualXctest|macVirtual|iosOnMacVirtual|iosOnMac|mac|chrome)(?:Client|Server)?ScenariosWith[A-Za-z]+""",
        )
            .findAll(readme).map { it.value }.toSet()
        assertEquals(ScenarioRun.all.map { it.taskName }.toSet(), documented)
    }

    @Test
    fun pairsEachSideWithThePeersThatReachIt() {
        assertFalse(ScenarioRun.possible(Machine.AndroidEmulator, Peer.Mac))
        assertFalse(ScenarioRun.possible(Machine.AndroidEmulatorOnAir, Peer.BumbleVirtual))
        assertFalse(ScenarioRun.possible(Machine.AndroidHardware, Peer.AndroidHardware))
        assertFalse(ScenarioRun.possible(Machine.AndroidEmulatorOnAir, Peer.AndroidEmulator))
        assertTrue(ScenarioRun.possible(Machine.AndroidHardware, Peer.AndroidEmulator))
        assertTrue(ScenarioRun.possible(Machine.AndroidEmulatorOnAir, Peer.BumbleOnAir))
        assertTrue(ScenarioRun.possible(Machine.Chrome, Peer.ChromeSimulated))
        assertFalse(ScenarioRun.possible(Machine.Chrome, Peer.BumbleVirtual))
        assertFalse(ScenarioRun.possible(Machine.Mac, Peer.ChromeSimulated))
        assertThrows(IllegalArgumentException::class.java) { ScenarioRun(Machine.Chrome, Sides.Server, Peer.ChromeSimulated) }
        assertEquals(setOf(Need.Chrome), ScenarioRun(Machine.Chrome, Sides.Client, Peer.ChromeSimulated).needs)
        assertThrows(IllegalArgumentException::class.java) { ScenarioRun(Machine.Mac, Sides.Both, Peer.BumbleOnAir) }
        assertEquals(
            setOf(Need.EmulatorOnAir, Need.Controller, Need.Python, Need.Mac),
            ScenarioRun(Machine.Mac, Sides.Client, Peer.AndroidEmulator).needs,
        )
        assertEquals(
            setOf(Need.EmulatorOnAir, Need.Controller, Need.PeerController, Need.Python),
            ScenarioRun(Machine.AndroidEmulatorOnAir, Sides.Server, Peer.BumbleOnAir).needs,
        )
        assertEquals(setOf(Need.VirtualEmulator, Need.Python), ScenarioRun(Machine.AndroidEmulator, Sides.Both, Peer.BumbleVirtual).needs)
        assertEquals(AndroidKind.Hardware, ScenarioRun(Machine.AndroidEmulatorOnAir, Sides.Client, Peer.AndroidHardware).attachedAndroid)
        assertNull(ScenarioRun(Machine.AndroidEmulatorOnAir, Sides.Client, Peer.Mac).attachedAndroid)
    }

    @Test
    fun keepsTheMacAndTheIosRunsOnItApart() {
        assertFalse(ScenarioRun.possible(Machine.Mac, Peer.IosOnMac))
        assertFalse(ScenarioRun.possible(Machine.IosOnMac, Peer.Mac))
        assertFalse(ScenarioRun.possible(Machine.IosOnMac, Peer.IosOnMac))
        assertFalse(ScenarioRun.possible(Machine.IosOnMac, Peer.BumbleVirtual))
        assertTrue(ScenarioRun.possible(Machine.IosOnMac, Peer.AndroidEmulator))
        assertTrue(ScenarioRun.possible(Machine.AndroidHardware, Peer.IosOnMac))
        assertEquals(
            setOf(Need.Mac, Need.IosOnMac, Need.Python, Need.Controller),
            ScenarioRun(Machine.IosOnMac, Sides.Client, Peer.BumbleOnAir).needs,
        )
        assertEquals(listOf(Machine.AndroidEmulatorOnAir, Machine.IosOnMac), ScenarioRun(Machine.AndroidEmulatorOnAir, Sides.Server, Peer.IosOnMac).machines)
    }

    @Test
    fun playsOnlyThePythonPeersOnTheVirtualController() {
        assertTrue(ScenarioRun.possible(Machine.MacVirtual, Peer.BumbleVirtual))
        assertTrue(ScenarioRun.possible(Machine.IosOnMacVirtual, Peer.BumbleVirtual))
        assertFalse(ScenarioRun.possible(Machine.MacVirtual, Peer.BumbleOnAir))
        assertFalse(ScenarioRun.possible(Machine.MacVirtual, Peer.AndroidEmulator))
        assertEquals(setOf(Need.VirtualMac, Need.Python), ScenarioRun(Machine.MacVirtual, Sides.Both, Peer.BumbleVirtual).needs)
        assertEquals(setOf(Need.VirtualMac, Need.IosOnMac, Need.Python), ScenarioRun(Machine.IosOnMacVirtual, Sides.Client, Peer.BumbleVirtual).needs)
    }

    @Test
    fun runsTheMacTestBinaryOnTheVirtualController() {
        val command = ScenarioRun(Machine.MacVirtual, Sides.Both, Peer.BumbleVirtual).command(settings)
        assertEquals(
            listOf(
                "/kaluga/script/run_with_virtual_mac_bluetooth.sh", "--logs", "/logs",
                "--peer", "tcp-server:_:7101", "--peer", "tcp-server:_:7102", "--peer", "tcp-server:_:7103",
                "--grant", "/kaluga/test.kexe", "--disclaim", "/logs/disclaim",
                "--",
                "/kaluga/script/start_netsim_devices.sh",
                "--peripheral-transport", "tcp-client:127.0.0.1:7101",
                "--beacon-transport", "tcp-client:127.0.0.1:7102",
                "--central-transport", "tcp-client:127.0.0.1:7103",
                "--",
                "/logs/disclaim", "/kaluga/test.kexe",
                "--ktest_filter=com.splendo.kaluga.bluetooth.fixtures.Peripheral*:com.splendo.kaluga.bluetooth.fixtures.Central*" +
                    "-com.splendo.kaluga.bluetooth.fixtures.PeripheralErrorResponseTest.insufficientAuthenticationOn*",
            ),
            command.commandLine,
        )
        assertEquals("/venv/python", command.environment["PYTHON"])
        assertEquals("true", command.environment["KALUGA_BLUETOOTH_TEST_PERIPHERAL"])
        assertEquals("true", command.environment["KALUGA_BLUETOOTH_TEST_CENTRAL"])
    }

    @Test
    fun runsTheMacosXCTestHostOnTheVirtualController() {
        assertTrue(ScenarioRun.possible(Machine.MacVirtualXCTest, Peer.BumbleVirtual))
        assertFalse(ScenarioRun.possible(Machine.MacVirtualXCTest, Peer.BumbleOnAir))
        val command = ScenarioRun(Machine.MacVirtualXCTest, Sides.Client, Peer.BumbleVirtual).command(settings)
        // The host app is granted Bluetooth by its bundle id, and runs through xcodebuild, not the disclaim launcher.
        assertEquals(listOf("--grant", "bundle:com.splendo.kaluga.bluetooth.scenarios", "--"), command.commandLine.dropWhile { it != "--grant" }.take(3))
        assertEquals(
            listOf(
                "/kaluga/script/run_bluetooth_macos_xctest_tests.sh",
                "com.splendo.kaluga.bluetooth.fixtures.Peripheral*" +
                    "-com.splendo.kaluga.bluetooth.fixtures.PeripheralErrorResponseTest.insufficientAuthenticationOn*",
            ),
            command.commandLine.takeLast(2),
        )
        assertEquals("true", command.environment["KALUGA_BLUETOOTH_TEST_PERIPHERAL"])
    }

    @Test
    fun grantsTheIosHostAppByItsBundleIdOnTheVirtualController() {
        val ios = IosSettings(destination = "0000-MAC", team = "", bundleId = "com.example.host", derivedData = "/kaluga/build/ios")
        val command = ScenarioRun(Machine.IosOnMacVirtual, Sides.Server, Peer.BumbleVirtual).command(settings.copy(ios = ios))
        assertEquals(listOf("--grant", "bundle:com.example.host", "--"), command.commandLine.dropWhile { it != "--grant" }.take(3))
        assertEquals(
            listOf("--only", "central"),
            command.commandLine.dropWhile { it != "/kaluga/script/start_netsim_devices.sh" }.drop(1).take(2),
        )
        assertEquals(
            listOf("/kaluga/script/run_bluetooth_ios_tests.sh", "com.splendo.kaluga.bluetooth.fixtures.Central*"),
            command.commandLine.takeLast(2),
        )
        assertEquals("", command.environment["IOS_TEAM"])
    }

    @Test
    fun runsTheTestsOfTheIosHostApp() {
        val ios = IosSettings(destination = "0000-MAC", team = "TEAM", bundleId = "com.example.host", derivedData = "/kaluga/build/ios")
        val command = ScenarioRun(Machine.IosOnMac, Sides.Client, Peer.BumbleOnAir).command(settings.copy(ios = ios))
        assertEquals(
            listOf(
                "--",
                "/kaluga/script/run_bluetooth_ios_tests.sh",
                "com.splendo.kaluga.bluetooth.fixtures.Peripheral*-com.splendo.kaluga.bluetooth.fixtures.PeripheralErrorResponseTest.insufficientAuthenticationOn*",
            ),
            command.commandLine.dropWhile { it != "--" },
        )
        assertEquals("true", command.environment["KALUGA_BLUETOOTH_TEST_PERIPHERAL"])
        assertEquals("0000-MAC", command.environment["IOS_DESTINATION"])
        assertEquals("com.example.host", command.environment["IOS_BUNDLE_ID"])
        val player = ScenarioRun(Machine.AndroidHardware, Sides.Client, Peer.IosOnMac).command(settings.copy(ios = ios, androidSerial = "R5"))
        assertEquals(listOf("/kaluga/script/run_bluetooth_kaluga_peer_scenarios.sh", "--player", "ios", "client", "android"), player.commandLine)
        assertEquals("TEAM", player.environment["IOS_TEAM"])
        val onAir = ScenarioRun(Machine.IosOnMac, Sides.Server, Peer.AndroidEmulator).command(settings.copy(ios = ios))
        assertEquals(listOf("--", "/kaluga/script/run_bluetooth_kaluga_peer_scenarios.sh", "server", "ios"), onAir.commandLine.dropWhile { it != "--" })
        assertEquals("/kaluga/build/ios", onAir.environment["IOS_DERIVED_DATA"])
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
        assertEquals(AndroidKind.Hardware, ScenarioRun(Machine.Mac, Sides.Server, Peer.AndroidHardware).attachedAndroid)
        assertTrue(Need.Mac in ScenarioRun(Machine.AndroidHardware, Sides.Server, Peer.Mac).needs)
    }

    @Test
    fun bridgesTheEmulatorAroundTheRun() {
        val command = ScenarioRun(Machine.AndroidEmulatorOnAir, Sides.Client, Peer.Mac).command(settings.copy(avd = "Pixel"))
        assertEquals(
            listOf(
                "/kaluga/script/run_with_bridged_emulator.sh",
                "--controller",
                "serial:/dev/cu.usbmodem1",
                "--logs",
                "/logs",
                "--refuse-connection-updates",
                "--avd",
                "Pixel",
                "--",
                "/kaluga/script/run_bluetooth_kaluga_peer_scenarios.sh",
                "client",
                "android",
            ),
            command.commandLine,
        )
        assertEquals("/sdk/emulator/emulator", command.environment["EMULATOR"])
        assertEquals("/venv/python", command.environment["PYTHON"])
        assertNull(command.environment["ANDROID_SERIAL"])
    }

    @Test
    fun namesTheAndroidDeviceNextToTheBridgedEmulator() {
        val scenariosOnHardware = ScenarioRun(Machine.AndroidHardware, Sides.Server, Peer.AndroidEmulator).command(settings.copy(androidSerial = "R5"))
        assertEquals(
            listOf("--", "/kaluga/script/run_bluetooth_kaluga_peer_scenarios.sh", "--player", "android", "server", "android"),
            scenariosOnHardware.commandLine.dropWhile { it != "--" },
        )
        assertEquals("R5", scenariosOnHardware.environment["SCENARIOS_SERIAL"])
        assertNull(scenariosOnHardware.environment["ANDROID_SERIAL"])
        val playerOnHardware = ScenarioRun(Machine.AndroidEmulatorOnAir, Sides.Client, Peer.AndroidHardware).command(settings.copy(androidSerial = "R5"))
        assertEquals("R5", playerOnHardware.environment["PLAYER_SERIAL"])
    }

    @Test
    fun runsTheScriptPeerOnASecondControllerNextToTheBridgedEmulator() {
        val run = ScenarioRun(Machine.AndroidEmulatorOnAir, Sides.Client, Peer.BumbleOnAir)
        val inner = run.command(settings).commandLine.dropWhile { it != "--" }.drop(1)
        assertEquals(
            listOf("/kaluga/script/start_netsim_devices.sh", "--only", "peripheral", "--transport", "serial:/dev/cu.usbmodem2", "--"),
            inner.take(6),
        )
        assertEquals("com.splendo.kaluga.bluetooth.fixtures.PeripheralScanTest", run.instrumentationArguments(null)["notClass"])
    }

    @Test
    fun runsTheBrowserTestsWithTheDebuggingPort() {
        val run = ScenarioRun(Machine.Chrome, Sides.Client, Peer.ChromeSimulated)
        val command = run.command(settings.copy(chromeDebugPort = 9333, chrome = "/chrome", scenarioClass = scenarioClass("PeripheralLongValueTest")))
        assertEquals(
            listOf(
                "/kaluga/gradlew",
                ":bluetooth:web-fixtures:jsBrowserTest",
                "--rerun",
                "-Pbluetooth.chromeDebugPort=9333",
                "-Pbluetooth.testPeripheral=simulated",
                "-Pbluetooth.chrome=/chrome",
                "--tests",
                "com.splendo.kaluga.bluetooth.fixtures.PeripheralLongValueTest",
            ),
            command.commandLine,
        )
        assertThrows(IllegalArgumentException::class.java) { webBrowserTestTask("wasmJs") }
    }

    @Test
    fun readsTheSkipsOffThePageConsole() {
        val skipped = skippedInBrowser(
            listOf(
                "log: [PeripheralTest] 12 ms: scan",
                "log: skipped PeripheralScanScenarios.advertisementFields: the test peripheral played by Simulated cannot advertise a beacon next to itself",
                "log: skipped PeripheralScanScenarios.filterByServiceUuid: the test peripheral played by Simulated cannot advertise a beacon next to itself",
                "log: skipped PeripheralLongValueScenarios.longReadAtALargeMtu: the client cannot request an MTU on ChromeSimulated",
            ),
        )
        assertEquals(
            mapOf(
                "the test peripheral played by Simulated cannot advertise a beacon next to itself" to
                    listOf("PeripheralScanScenarios.advertisementFields", "PeripheralScanScenarios.filterByServiceUuid"),
                "the client cannot request an MTU on ChromeSimulated" to listOf("PeripheralLongValueScenarios.longReadAtALargeMtu"),
            ),
            skipped,
        )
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
        assertEquals("emulator-5554", chooseAndroidDevice(AndroidKind.Emulator, devices, null, isEmulator))
        assertEquals("R5CT", chooseAndroidDevice(AndroidKind.Hardware, devices, null, isEmulator))
        val onlyEmulator = devices.take(1)
        val missing = assertThrows(GradleException::class.java) { chooseAndroidDevice(AndroidKind.Hardware, onlyEmulator, null, isEmulator) }
        assertEquals("This task needs Android hardware, and adb lists emulator-5554 (emulator)", missing.message)
        val wrongKind = assertThrows(GradleException::class.java) { chooseAndroidDevice(AndroidKind.Hardware, devices, "emulator-5554", isEmulator) }
        assertEquals("emulator-5554 is an emulator, and this task needs Android hardware", wrongKind.message)
        val several = devices + AdbDevice("emulator-5556", "device")
        assertThrows(GradleException::class.java) { chooseAndroidDevice(AndroidKind.Emulator, several, null, isEmulator) }
        assertEquals("emulator-5556", chooseAndroidDevice(AndroidKind.Emulator, several, "emulator-5556", isEmulator))
    }

    @Test
    fun readsTheMacAndTheController() {
        assertEquals(true, macBluetoothOn("Bluetooth Controller:\n          Address: 84:2F:57:75:13:4B\n          State: On\n"))
        assertEquals(false, macBluetoothOn("          State: Off\n"))
        assertNull(macBluetoothOn(""))
        assertEquals("/dev/cu.usbmodem1", controllerDeviceFile("serial:/dev/cu.usbmodem1,1000000"))
        assertNull(controllerDeviceFile("tcp-client:127.0.0.1:1234"))
        assertEquals("00008103-000A1B2C3D4E5F60", provisioningUdid("      Chip: Apple M4 Pro\n      Provisioning UDID: 00008103-000A1B2C3D4E5F60\n"))
        assertNull(provisioningUdid("      Chip: Apple M4 Pro\n"))
    }
}
