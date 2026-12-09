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
    const val PEER_CONTROLLER = "bluetooth.peerController"
    const val PYTHON = "bluetooth.python"
    const val SCENARIO = "bluetooth.scenario"
    const val ANDROID_SERIAL = "bluetooth.androidSerial"
    const val AVD = "bluetooth.avd"
}

enum class AndroidKind(val text: String) {
    Emulator("the Android emulator"),
    Hardware("Android hardware"),
}

/** Where scenarios run or kaluga plays a peer: on netsim's virtual radio, or [onAir]. */
enum class Machine(val taskWord: String, val text: String, val android: AndroidKind?, val onAir: Boolean) {
    AndroidEmulator("androidEmulator", "the Android emulator", AndroidKind.Emulator, onAir = false),
    AndroidEmulatorOnAir("androidEmulatorOnAir", "the Android emulator on the air", AndroidKind.Emulator, onAir = true),
    AndroidHardware("androidHardware", "Android hardware", AndroidKind.Hardware, onAir = true),
    Mac("mac", "this Mac", null, onAir = true),
    ;

    val isAndroid: Boolean get() = android != null
}

/**
 * The other end of the link: the Python peers, or kaluga playing their part on [kalugaOn]. The emulator can only play
 * kaluga's part on the air, as nothing else reaches netsim's virtual radio, so as a peer it is just [AndroidEmulator].
 */
enum class Peer(val kalugaOn: Machine?) {
    BumbleVirtual(null),
    BumbleOnAir(null),
    Mac(Machine.Mac),
    AndroidHardware(Machine.AndroidHardware),
    AndroidEmulator(Machine.AndroidEmulatorOnAir),
}

enum class Sides(val taskWord: String, val text: String, val client: Boolean, val server: Boolean) {
    Client("Client", "client scenarios", true, false),
    Server("Server", "server scenarios", false, true),
    Both("", "client and server scenarios", true, true),
}

/** What a run needs around it, which its task checks before it starts. */
enum class Need {
    /** The emulator on netsim's virtual radio. */
    VirtualEmulator,

    /** The emulator on the air, through the bridge on the controller. */
    EmulatorOnAir,
    AndroidHardware,
    Mac,

    /** The controller [ScenarioProperties.CONTROLLER] names: the bridge's, or else the Python peer's. */
    Controller,

    /** A second controller, [ScenarioProperties.PEER_CONTROLLER], for the Python peer while the bridge has the first. */
    PeerController,

    /** A Python with bumble, for the Python peers or the bridge. */
    Python,
}

/** Runs the [sides] scenarios on [machine] against [peer]. */
data class ScenarioRun(val machine: Machine, val sides: Sides, val peer: Peer) : Serializable {

    init {
        require(possible(machine, peer)) { "$peer cannot play against scenarios on $machine" }
        require(sides in sidesAgainst(peer)) { "$peer cannot play the test peripheral and the test central at once" }
    }

    val taskName: String get() = "${machine.taskWord}${sides.taskWord}ScenariosWith${peer.name}"

    val description: String get() = "Runs the ${sides.text} on ${machine.text} against $peerText."

    val needs: Set<Need> get() = buildSet {
        val machines = listOfNotNull(machine, peer.kalugaOn)
        if (Machine.AndroidEmulator in machines) add(Need.VirtualEmulator)
        if (Machine.AndroidEmulatorOnAir in machines) addAll(listOf(Need.EmulatorOnAir, Need.Controller, Need.Python))
        if (Machine.AndroidHardware in machines) add(Need.AndroidHardware)
        if (Machine.Mac in machines) add(Need.Mac)
        if (peer.kalugaOn == null) add(Need.Python)
        if (peer == Peer.BumbleOnAir) add(if (Need.EmulatorOnAir in this) Need.PeerController else Need.Controller)
    }

    /** The kind of the Android device the run picks among those adb lists, as the scenarios' machine or the kaluga peer's. */
    val attachedAndroid: AndroidKind? get() = when {
        Need.VirtualEmulator in needs -> AndroidKind.Emulator
        Need.AndroidHardware in needs -> AndroidKind.Hardware
        else -> null
    }

    private val peerText: String get() = when (peer) {
        Peer.BumbleVirtual -> "${pythonPeers.joinToString(" and ")} on its netsim radio"
        Peer.BumbleOnAir -> "${pythonPeers.single()} on the controller -P$peerControllerProperty names"
        else -> "a kaluga test ${if (sides.client) "peripheral" else "central"} on ${peer.kalugaOn!!.text}"
    }

    private val peerControllerProperty get() = if (Need.PeerController in needs) ScenarioProperties.PEER_CONTROLLER else ScenarioProperties.CONTROLLER

    private val pythonPeers get() = listOfNotNull("peripheral.py".takeIf { sides.client }, "central.py".takeIf { sides.server })

    fun command(settings: ScenarioSettings): ScenarioCommand {
        val command = when (peer.kalugaOn) {
            null -> bumbleCommand(settings)
            else -> kalugaPeerCommand(settings)
        }
        val serial = settings.androidSerial
        val named = when {
            serial == null -> command

            Need.EmulatorOnAir !in needs -> command.withEnvironment("ANDROID_SERIAL" to serial)

            // The bridge runner names the emulator in ANDROID_SERIAL, so the other Android device is named apart.
            machine == Machine.AndroidHardware -> command.withEnvironment("SCENARIOS_SERIAL" to serial)

            else -> command.withEnvironment("PLAYER_SERIAL" to serial)
        }
        return if (Need.EmulatorOnAir in needs) bridged(named, settings) else named
    }

    private fun bridged(command: ScenarioCommand, settings: ScenarioSettings) = ScenarioCommand(
        listOfNotNull(
            "${settings.repository}/script/run_with_bridged_emulator.sh",
            "--controller",
            requireNotNull(settings.controller),
            "--logs",
            settings.logs,
            // Over the air a link now and then ended at the supervision timeout right after it moved from the 7.5 ms
            // interval Android asks for during discovery to a longer one.
            "--refuse-connection-updates",
        ) + listOfNotNull(settings.avd?.let { listOf("--avd", it) }).flatten() + "--" + command.commandLine,
        command.environment + mapOf("PYTHON" to settings.python, "ADB" to settings.adb, "EMULATOR" to settings.emulator),
    )

    private fun bumbleCommand(settings: ScenarioSettings): ScenarioCommand {
        val only = when (sides) {
            Sides.Client -> listOf("--only", "peripheral")
            Sides.Server -> listOf("--only", "central")
            Sides.Both -> emptyList()
        }
        val controller = if (Need.PeerController in needs) settings.peerController else settings.controller
        val transport = if (peer == Peer.BumbleOnAir) listOf("--transport", requireNotNull(controller)) else emptyList()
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
            *(if (machine.isAndroid && peer.kalugaOn!!.isAndroid) arrayOf("--player", "android") else emptyArray()),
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
        /**
         * Whether [peer] can play against scenarios on [machine]: the Python peers on the virtual radio only against
         * the emulator there, everything else on the air, and kaluga on another machine than the scenarios', as this
         * Mac, the one emulator and one Android device each run one end.
         */
        fun possible(machine: Machine, peer: Peer): Boolean = when (peer) {
            Peer.BumbleVirtual -> !machine.onAir
            Peer.BumbleOnAir -> machine.onAir
            else -> machine.onAir && peer.kalugaOn != machine
        }

        /**
         * Both Python peers run at once only on the virtual radio: on the air a controller carries one, and a kaluga peer
         * plays one of the two.
         */
        fun sidesAgainst(peer: Peer): List<Sides> = if (peer == Peer.BumbleVirtual) Sides.entries else listOf(Sides.Client, Sides.Server)

        /** Every run the matrix of machines and peers allows: one task each. */
        val all: List<ScenarioRun> = Machine.entries.flatMap { machine ->
            Peer.entries.filter { possible(machine, it) }.flatMap { peer -> sidesAgainst(peer).map { ScenarioRun(machine, it, peer) } }
        }
    }
}

data class ScenarioSettings(
    val repository: String,
    val gradlew: String,
    val adb: String,
    val emulator: String,
    val testBinary: String,
    val logs: String,
    val python: String,
    val controller: String?,
    val peerController: String?,
    val avd: String?,
    val scenarioClass: String?,
    val androidSerial: String?,
)

data class ScenarioCommand(val commandLine: List<String>, val environment: Map<String, String>) {
    fun withEnvironment(variable: Pair<String, String>) = copy(environment = environment + variable)
}

/** The test class [name] gives, with or without its package. */
fun scenarioClass(name: String): String {
    require(name.isNotEmpty() && name.none { it.isWhitespace() || it in ",:*#" }) {
        "-P${ScenarioProperties.SCENARIO} takes one test class, such as PeripheralLongValueTest, not '$name'"
    }
    return if ('.' in name) name else "$SCENARIO_PACKAGE.$name"
}
