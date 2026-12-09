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

import java.io.Serializable

const val SCENARIO_PACKAGE = "com.splendo.kaluga.bluetooth.fixtures"

object ScenarioProperties {
    const val CONTROLLER = "bluetooth.controller"
    const val PYTHON = "bluetooth.python"
    const val SCENARIO = "bluetooth.scenario"
    const val ANDROID_SERIAL = "bluetooth.androidSerial"
}

enum class Machine(val taskWord: String, val text: String, val isAndroid: Boolean) {
    AndroidEmulator("androidEmulator", "the Android emulator", true),
    AndroidHardware("androidHardware", "Android hardware", true),
    Mac("mac", "this Mac", false),
}

/** The other end of the link: the Python peers, or kaluga playing their part on [kalugaOn]. */
enum class Peer(val kalugaOn: Machine?) {
    BumbleVirtual(null),
    BumbleOnAir(null),
    Mac(Machine.Mac),
    AndroidHardware(Machine.AndroidHardware),
}

enum class Sides(val taskWord: String, val text: String, val client: Boolean, val server: Boolean) {
    Client("Client", "client scenarios", true, false),
    Server("Server", "server scenarios", false, true),
    Both("", "client and server scenarios", true, true),
}

/** Runs the [sides] scenarios on [machine] against [peer]. */
data class ScenarioRun(val machine: Machine, val sides: Sides, val peer: Peer) : Serializable {

    init {
        require(peer.kalugaOn == null || sides != Sides.Both) { "a kaluga peer plays either the test peripheral or the test central" }
    }

    val taskName: String get() = "${machine.taskWord}${sides.taskWord}ScenariosWith${peer.name}"

    val description: String get() = "Runs the ${sides.text} on ${machine.text} against $peerText."

    /** The Android device the run needs, as the scenarios' machine or the kaluga peer's. */
    val android: Machine? get() = listOf(machine, peer.kalugaOn).firstOrNull { it?.isAndroid == true }

    val needsMac: Boolean get() = machine == Machine.Mac || peer.kalugaOn == Machine.Mac

    private val peerText: String get() = when (peer) {
        Peer.BumbleVirtual -> "${pythonPeers.joinToString(" and ")} on its netsim radio"
        Peer.BumbleOnAir -> "${pythonPeers.single()} on the controller -P${ScenarioProperties.CONTROLLER} names"
        else -> "a kaluga test ${if (sides.client) "peripheral" else "central"} on ${peer.kalugaOn!!.text}"
    }

    private val pythonPeers get() = listOfNotNull("peripheral.py".takeIf { sides.client }, "central.py".takeIf { sides.server })

    fun command(settings: ScenarioSettings): ScenarioCommand {
        val android = listOfNotNull(settings.androidSerial?.let { "ANDROID_SERIAL" to it }).toMap()
        return when (peer.kalugaOn) {
            null -> bumbleCommand(settings)
            else -> kalugaPeerCommand(settings)
        }.let { it.copy(environment = android + it.environment) }
    }

    private fun bumbleCommand(settings: ScenarioSettings): ScenarioCommand {
        val only = when (sides) {
            Sides.Client -> listOf("--only", "peripheral")
            Sides.Server -> listOf("--only", "central")
            Sides.Both -> emptyList()
        }
        val transport = if (peer == Peer.BumbleOnAir) listOf("--transport", requireNotNull(settings.controller)) else emptyList()
        val scenarios = if (machine == Machine.Mac) {
            listOf(settings.testBinary, "--ktest_filter=${testBinaryFilter(settings.scenarioClass)}")
        } else {
            listOf(settings.gradlew, ":bluetooth:fixtures:connectedAndroidDeviceTest") +
                instrumentationArguments(settings.scenarioClass).map { (name, value) -> "-Pandroid.testInstrumentationRunnerArguments.$name=$value" }
        }
        val switches = if (machine == Machine.Mac) {
            listOfNotNull(
                ("KALUGA_BLUETOOTH_TEST_PERIPHERAL" to "true").takeIf { sides.client },
                ("KALUGA_BLUETOOTH_TEST_CENTRAL" to "true").takeIf { sides.server },
            ).toMap()
        } else {
            emptyMap()
        }
        return ScenarioCommand(
            listOf("${settings.repository}/script/start_netsim_devices.sh") + only + transport + "--" + scenarios,
            mapOf(
                "NETSIM" to "true",
                "NETSIM_PYTHON" to settings.python,
                "NETSIM_LOG" to "${settings.logs}/peripheral.log",
                "NETSIM_CENTRAL_LOG" to "${settings.logs}/central.log",
            ) + switches,
        )
    }

    private fun kalugaPeerCommand(settings: ScenarioSettings) = ScenarioCommand(
        listOfNotNull(
            "${settings.repository}/script/run_bluetooth_kaluga_peer_scenarios.sh",
            if (sides.client) "client" else "server",
            if (machine.isAndroid) "android" else "macos",
            settings.scenarioClass,
        ),
        mapOf("GRADLEW" to settings.gradlew, "ADB" to settings.adb, "OUT" to settings.logs, "KEXE" to settings.testBinary),
    )

    fun instrumentationArguments(scenarioClass: String?): Map<String, String> = buildMap {
        if (sides.client) put("netsimPeripheral", "true")
        if (sides.server) put("netsimCentral", "true")
        when {
            scenarioClass != null -> put("class", scenarioClass)

            // On Android the scan scenarios count on the beacon, which needs a controller of its own.
            peer == Peer.BumbleOnAir && sides.client -> put("notClass", "$SCENARIO_PACKAGE.PeripheralScanTest")
        }
    }

    fun testBinaryFilter(scenarioClass: String?): String {
        val positive = scenarioClass?.let { "$it.*" }
            ?: listOfNotNull("$SCENARIO_PACKAGE.Peripheral*".takeIf { sides.client }, "$SCENARIO_PACKAGE.Central*".takeIf { sides.server })
                .joinToString(":")
        // CoreBluetooth answers Insufficient Authentication by trying to pair with the peripheral.
        return if (sides.client) "$positive-$SCENARIO_PACKAGE.PeripheralErrorResponseTest.insufficientAuthenticationOn*" else positive
    }

    companion object {
        val all = listOf(
            ScenarioRun(Machine.AndroidEmulator, Sides.Client, Peer.BumbleVirtual),
            ScenarioRun(Machine.AndroidEmulator, Sides.Server, Peer.BumbleVirtual),
            ScenarioRun(Machine.AndroidEmulator, Sides.Both, Peer.BumbleVirtual),
            ScenarioRun(Machine.AndroidHardware, Sides.Client, Peer.BumbleOnAir),
            ScenarioRun(Machine.AndroidHardware, Sides.Server, Peer.BumbleOnAir),
            ScenarioRun(Machine.Mac, Sides.Client, Peer.BumbleOnAir),
            ScenarioRun(Machine.Mac, Sides.Server, Peer.BumbleOnAir),
            ScenarioRun(Machine.AndroidHardware, Sides.Client, Peer.Mac),
            ScenarioRun(Machine.AndroidHardware, Sides.Server, Peer.Mac),
            ScenarioRun(Machine.Mac, Sides.Client, Peer.AndroidHardware),
            ScenarioRun(Machine.Mac, Sides.Server, Peer.AndroidHardware),
        )
    }
}

data class ScenarioSettings(
    val repository: String,
    val gradlew: String,
    val adb: String,
    val testBinary: String,
    val logs: String,
    val python: String,
    val controller: String?,
    val scenarioClass: String?,
    val androidSerial: String?,
)

data class ScenarioCommand(val commandLine: List<String>, val environment: Map<String, String>)

/** The test class [name] gives, with or without its package. */
fun scenarioClass(name: String): String {
    require(name.isNotEmpty() && name.none { it.isWhitespace() || it in ",:*#" }) {
        "-P${ScenarioProperties.SCENARIO} takes one test class, such as PeripheralLongValueTest, not '$name'"
    }
    return if ('.' in name) name else "$SCENARIO_PACKAGE.$name"
}
