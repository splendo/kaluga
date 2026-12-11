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
    const val CHROME = "bluetooth.chrome"
    const val WEB_TARGET = "bluetooth.webTarget"
    const val IOS_TEAM = "bluetooth.ios.team"
    const val IOS_BUNDLE_ID = "bluetooth.ios.bundleId"

    /** Passed by a scenario task to the browser tests it runs, which hand them to Karma. */
    const val CHROME_DEBUG_PORT = "bluetooth.chromeDebugPort"
    const val TEST_PERIPHERAL = "bluetooth.testPeripheral"
}

enum class AndroidKind(val text: String) {
    Emulator("the Android emulator"),
    Hardware("Android hardware"),
}

/** What carries the link between the scenarios and their peer. */
enum class Radio {
    /** The virtual radio of netsim, the Android emulator's. */
    Netsim,
    Air,

    /** No radio: Chrome's simulated adapter, which the debugging connection of the browser steers. */
    ChromeSimulated,

    /**
     * No radio: this Mac's bluetoothd on a virtual controller of bumble's, through
     * `script/run_with_virtual_mac_bluetooth.sh`, with a controller on the same link for each Python peer.
     */
    MacVirtual,
}

/** Where scenarios run or kaluga plays a peer, and on which [radio]. */
enum class Machine(val taskWord: String, val text: String, val android: AndroidKind?, val radio: Radio) {
    AndroidEmulator("androidEmulator", "the Android emulator", AndroidKind.Emulator, Radio.Netsim),
    AndroidEmulatorOnAir("androidEmulatorOnAir", "the Android emulator on the air", AndroidKind.Emulator, Radio.Air),
    AndroidHardware("androidHardware", "Android hardware", AndroidKind.Hardware, Radio.Air),
    Mac("mac", "this Mac", null, Radio.Air),

    /** The iOS host app of the fixtures on this Mac, which runs the iOS binary as an iPad app would. */
    IosOnMac("iosOnMac", "this Mac as an iOS device", null, Radio.Air),
    Chrome("chrome", "Chrome", null, Radio.ChromeSimulated),
    MacVirtual("macVirtual", "this Mac on a virtual controller", null, Radio.MacVirtual),
    IosOnMacVirtual("iosOnMacVirtual", "this Mac as an iOS device on a virtual controller", null, Radio.MacVirtual),

    /** A macOS XCTest host of the fixtures on this Mac, which runs the same XCTest bridge as the iOS host. */
    MacVirtualXCTest("macVirtualXctest", "this Mac through an XCTest host on a virtual controller", null, Radio.MacVirtual),
    ;

    val isAndroid: Boolean get() = android != null

    /** Whether this machine runs on [other]'s Bluetooth controller: this Mac has one for the macOS and the iOS runs. */
    fun sharesControllerWith(other: Machine?): Boolean = this == other || (this in thisMac && other in thisMac)

    /** Whether this machine runs the macOS test binary, on the Mac's own controller or on a virtual one. */
    val isMacTestBinary: Boolean get() = this == Mac || this == MacVirtual

    /** Whether this machine runs the iOS host app on this Mac. */
    val isIosHostApp: Boolean get() = this == IosOnMac || this == IosOnMacVirtual

    /** Whether this machine runs the macOS XCTest host app on this Mac. */
    val isMacHostApp: Boolean get() = this == MacVirtualXCTest

    private companion object {
        val thisMac = setOf(Mac, IosOnMac, MacVirtual, IosOnMacVirtual, MacVirtualXCTest)
    }
}

/**
 * The other end of the link: the Python peers, kaluga playing their part on [kalugaOn], or the peripheral Chrome
 * simulates, on one of [radios]. The emulator can only play kaluga's part on the air, as nothing else reaches netsim's
 * virtual radio, so as a peer it is just [AndroidEmulator]. [BumbleVirtual] plays on whichever virtual radio the
 * scenarios run on.
 */
enum class Peer(val kalugaOn: Machine?, val radios: Set<Radio>) {
    BumbleVirtual(null, setOf(Radio.Netsim, Radio.MacVirtual)),
    BumbleOnAir(null, setOf(Radio.Air)),
    Mac(Machine.Mac, setOf(Radio.Air)),
    AndroidHardware(Machine.AndroidHardware, setOf(Radio.Air)),
    AndroidEmulator(Machine.AndroidEmulatorOnAir, setOf(Radio.Air)),
    IosOnMac(Machine.IosOnMac, setOf(Radio.Air)),
    ChromeSimulated(null, setOf(Radio.ChromeSimulated)),
    ;

    val isBumble: Boolean get() = this == BumbleVirtual || this == BumbleOnAir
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

    /** The iOS host app on this Mac, signed for the team and the bundle id the properties give. */
    IosOnMac,

    /** This Mac with its bluetoothd switched to a virtual controller, which needs sudo and a Mac that allows the switch. */
    VirtualMac,

    /** The macOS XCTest host app, generated with xcodegen and built against the fixtures' macosArm64 framework. */
    MacosXCTest,

    /** The controller [ScenarioProperties.CONTROLLER] names: the bridge's, or else the Python peer's. */
    Controller,

    /** A second controller, [ScenarioProperties.PEER_CONTROLLER], for the Python peer while the bridge has the first. */
    PeerController,

    /** A Python with bumble, for the Python peers or the bridge. */
    Python,

    /** Chrome, which Karma starts for the browser tests, with a web target of the web fixtures to run them on. */
    Chrome,
}

/** Runs the [sides] scenarios on [machine] against [peer]. */
data class ScenarioRun(val machine: Machine, val sides: Sides, val peer: Peer) : Serializable {

    init {
        require(possible(machine, peer)) { "$peer cannot play against scenarios on $machine" }
        require(sides in sidesAgainst(peer)) { "$peer cannot play the test peripheral and the test central at once" }
    }

    val taskName: String get() = "${machine.taskWord}${sides.taskWord}ScenariosWith${peer.name}"

    val description: String get() = "Runs the ${sides.text} on ${machine.text} against $peerText."

    /** The machine of the scenarios and the one kaluga plays the peer on, if it does. */
    val machines: List<Machine> get() = listOfNotNull(machine, peer.kalugaOn)

    val needs: Set<Need> get() = buildSet {
        if (Machine.AndroidEmulator in machines) add(Need.VirtualEmulator)
        if (Machine.AndroidEmulatorOnAir in machines) addAll(listOf(Need.EmulatorOnAir, Need.Controller, Need.Python))
        if (Machine.AndroidHardware in machines) add(Need.AndroidHardware)
        if (Machine.Mac in machines) add(Need.Mac)
        if (Machine.IosOnMac in machines) addAll(listOf(Need.Mac, Need.IosOnMac))
        if (Machine.MacVirtual in machines) add(Need.VirtualMac)
        if (Machine.IosOnMacVirtual in machines) addAll(listOf(Need.VirtualMac, Need.IosOnMac))
        if (Machine.MacVirtualXCTest in machines) addAll(listOf(Need.VirtualMac, Need.MacosXCTest))
        if (Machine.Chrome in machines) add(Need.Chrome)
        if (peer.isBumble) add(Need.Python)
        if (peer == Peer.BumbleOnAir) add(if (Need.EmulatorOnAir in this) Need.PeerController else Need.Controller)
    }

    /** The kind of the Android device the run picks among those adb lists, as the scenarios' machine or the kaluga peer's. */
    val attachedAndroid: AndroidKind? get() = when {
        Need.VirtualEmulator in needs -> AndroidKind.Emulator
        Need.AndroidHardware in needs -> AndroidKind.Hardware
        else -> null
    }

    private val peerText: String get() = when (peer) {
        Peer.BumbleVirtual -> "${pythonPeers.joinToString(" and ")} on ${if (machine.radio == Radio.MacVirtual) "the virtual controller's link" else "its netsim radio"}"
        Peer.BumbleOnAir -> "${pythonPeers.single()} on the controller -P$peerControllerProperty names"
        Peer.ChromeSimulated -> "the test peripheral on its simulated adapter, played over its debugging connection"
        else -> "a kaluga test ${if (sides.client) "peripheral" else "central"} on ${peer.kalugaOn!!.text}"
    }

    private val peerControllerProperty get() = if (Need.PeerController in needs) ScenarioProperties.PEER_CONTROLLER else ScenarioProperties.CONTROLLER

    private val pythonPeers get() = listOfNotNull("peripheral.py".takeIf { sides.client }, "central.py".takeIf { sides.server })

    fun command(settings: ScenarioSettings): ScenarioCommand {
        val command = when {
            peer == Peer.ChromeSimulated -> chromeCommand(settings)
            peer.kalugaOn == null -> bumbleCommand(settings)
            else -> kalugaPeerCommand(settings)
        }
        val serial = settings.androidSerial
        val withIos = if (Need.IosOnMac in needs) command.withEnvironment(requireNotNull(settings.ios).environment) else command
        val named = when {
            serial == null -> withIos

            Need.EmulatorOnAir !in needs -> withIos.withEnvironment("ANDROID_SERIAL" to serial)

            // The bridge runner names the emulator in ANDROID_SERIAL, so the other Android device is named apart.
            machine == Machine.AndroidHardware -> withIos.withEnvironment("SCENARIOS_SERIAL" to serial)

            else -> withIos.withEnvironment("PLAYER_SERIAL" to serial)
        }
        return when {
            Need.EmulatorOnAir in needs -> bridged(named, settings)
            Need.VirtualMac in needs -> onVirtualMac(named, settings)
            else -> named
        }
    }

    /** Runs [command] with this Mac's bluetoothd on a virtual controller, with a controller on its link for each Python peer. */
    private fun onVirtualMac(command: ScenarioCommand, settings: ScenarioSettings) = ScenarioCommand(
        listOf("${settings.repository}/script/run_with_virtual_mac_bluetooth.sh", "--logs", settings.logs) +
            VirtualMacPeer.entries.flatMap { listOf("--peer", "tcp-server:_:${it.port}") } +
            listOf(
                "--grant",
                when {
                    machine.isIosHostApp -> "bundle:${requireNotNull(settings.ios).bundleId}"
                    machine.isMacHostApp -> "bundle:$AD_HOC_BUNDLE_ID"
                    else -> settings.testBinary
                },
            ) +
            listOfNotNull("--disclaim", disclaim(settings)).takeIf { machine.isMacTestBinary }.orEmpty() +
            "--" + command.commandLine,
        command.environment + ("PYTHON" to settings.python),
    )

    /** The launcher that starts the macOS test binary as its own responsible process, so that its own grant applies. */
    private fun disclaim(settings: ScenarioSettings) = "${settings.logs}/disclaim"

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
        val transport = when {
            peer == Peer.BumbleOnAir -> listOf("--transport", requireNotNull(controller))
            machine.radio == Radio.MacVirtual -> VirtualMacPeer.entries.flatMap { listOf(it.option, "tcp-client:127.0.0.1:${it.port}") }
            else -> emptyList()
        }
        val scenarios = when (machine) {
            Machine.Mac -> listOf(settings.testBinary, "--ktest_filter=${testBinaryFilter(settings.scenarioClass)}")

            Machine.MacVirtual -> listOf(disclaim(settings), settings.testBinary, "--ktest_filter=${testBinaryFilter(settings.scenarioClass)}")

            Machine.IosOnMac, Machine.IosOnMacVirtual ->
                listOf("${settings.repository}/script/run_bluetooth_ios_tests.sh", testBinaryFilter(settings.scenarioClass))

            Machine.MacVirtualXCTest ->
                listOf("${settings.repository}/script/run_bluetooth_macos_xctest_tests.sh", testBinaryFilter(settings.scenarioClass))

            else ->
                listOf(settings.gradlew, ":bluetooth:fixtures:connectedAndroidDeviceTest") +
                    instrumentationArguments(settings.scenarioClass).map { (name, value) -> "-Pandroid.testInstrumentationRunnerArguments.$name=$value" }
        }
        val switches = if (!machine.isAndroid) {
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

    /** Runs the browser tests of the web fixtures in a Chrome that Karma starts with its debugging port at [ScenarioSettings.chromeDebugPort]. */
    private fun chromeCommand(settings: ScenarioSettings) = ScenarioCommand(
        listOfNotNull(
            settings.gradlew,
            ":bluetooth:web-fixtures:${webBrowserTestTask(settings.webTarget)}",
            // Up to date with the last run, the test task would not start Chrome.
            "--rerun",
            "-P${ScenarioProperties.CHROME_DEBUG_PORT}=${requireNotNull(settings.chromeDebugPort)}",
            "-P${ScenarioProperties.TEST_PERIPHERAL}=simulated",
            settings.chrome?.let { "-P${ScenarioProperties.CHROME}=$it" },
        ) + listOfNotNull(settings.scenarioClass?.let { listOf("--tests", it) }).flatten(),
        emptyMap(),
    )

    private fun kalugaPeerCommand(settings: ScenarioSettings) = ScenarioCommand(
        listOfNotNull(
            "${settings.repository}/script/run_bluetooth_kaluga_peer_scenarios.sh",
            // Unless told otherwise, the script plays the peer of scenarios on Android in the macOS test binary.
            *(if (machine.isAndroid && peer.kalugaOn != Machine.Mac) arrayOf("--player", scriptEnd(peer.kalugaOn!!)) else emptyArray()),
            if (sides.client) "client" else "server",
            scriptEnd(machine),
            settings.scenarioClass,
        ),
        mapOf("GRADLEW" to settings.gradlew, "ADB" to settings.adb, "OUT" to settings.logs, "KEXE" to settings.testBinary),
    )

    private fun scriptEnd(machine: Machine) = when {
        machine.isAndroid -> "android"
        machine.isIosHostApp -> "ios"
        else -> "macos"
    }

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
         * Whether [peer] can play against scenarios on [machine]: on the same radio, as the Python peers on the virtual
         * radio reach only the emulator there and Chrome's simulated peripheral only Chrome, and kaluga on another
         * Bluetooth controller than the scenarios', as this Mac, the one emulator and one Android device each run one end.
         */
        fun possible(machine: Machine, peer: Peer): Boolean = machine.radio in peer.radios && !machine.sharesControllerWith(peer.kalugaOn)

        /**
         * Both Python peers run at once only on the virtual radio: on the air a controller carries one, and a kaluga peer
         * plays one of the two. Chrome simulates only a peripheral, as Web Bluetooth has no server.
         */
        fun sidesAgainst(peer: Peer): List<Sides> = when (peer) {
            Peer.BumbleVirtual -> Sides.entries
            Peer.ChromeSimulated -> listOf(Sides.Client)
            else -> listOf(Sides.Client, Sides.Server)
        }

        /** Every run the matrix of machines and peers allows: one task each. */
        val all: List<ScenarioRun> = Machine.entries.flatMap { machine ->
            Peer.entries.filter { possible(machine, it) }.flatMap { peer -> sidesAgainst(peer).map { ScenarioRun(machine, it, peer) } }
        }
    }
}

/** The controllers on the link of this Mac's virtual controller that the Python peers run on, each served on [port]. */
enum class VirtualMacPeer(val option: String, val port: Int) {
    Peripheral("--peripheral-transport", 7101),
    Beacon("--beacon-transport", 7102),
    Central("--central-transport", 7103),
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
    val chrome: String? = null,
    val chromeDebugPort: Int? = null,
    val webTarget: String = "js",
    val ios: IosSettings? = null,
)

/** Where and as what the iOS host app runs: [destination] is the UDID of the device, or of this Mac to run it there. */
data class IosSettings(val destination: String, val team: String, val bundleId: String, val derivedData: String) {
    val environment: Map<String, String> get() = mapOf(
        "IOS_DESTINATION" to destination,
        "IOS_TEAM" to team,
        "IOS_BUNDLE_ID" to bundleId,
        "IOS_DERIVED_DATA" to derivedData,
    )
}

data class ScenarioCommand(val commandLine: List<String>, val environment: Map<String, String>) {
    fun withEnvironment(variable: Pair<String, String>) = copy(environment = environment + variable)

    fun withEnvironment(variables: Map<String, String>) = copy(environment = environment + variables)
}

/** The browser test task of the web fixtures for [webTarget], as `-P${ScenarioProperties.WEB_TARGET}` gives it. */
fun webBrowserTestTask(webTarget: String): String {
    require(webTarget == "js") { "-P${ScenarioProperties.WEB_TARGET}=$webTarget: the web fixtures have a js target only" }
    return "${webTarget}BrowserTest"
}

/**
 * The scenarios the browser tests skipped, by reason, from the console of their page: a browser test that skips a
 * scenario passes, as the runner has no skipped state, and logs it.
 */
fun skippedInBrowser(console: List<String>): Map<String, List<String>> = console
    .mapNotNull { Regex("""^log: skipped (\S+): (.*)$""").find(it) }
    .groupBy({ it.groupValues[2] }, { it.groupValues[1] })

/** The test class [name] gives, with or without its package. */
fun scenarioClass(name: String): String {
    require(name.isNotEmpty() && name.none { it.isWhitespace() || it in ",:*#" }) {
        "-P${ScenarioProperties.SCENARIO} takes one test class, such as PeripheralLongValueTest, not '$name'"
    }
    return if ('.' in name) name else "$SCENARIO_PACKAGE.$name"
}
