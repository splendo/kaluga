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

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.register
import org.gradle.process.ExecOperations
import org.gradle.process.ExecSpec
import org.gradle.work.DisableCachingByDefault
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import javax.inject.Inject

abstract class BluetoothScenariosExtension {
    abstract val adb: RegularFileProperty
    abstract val emulator: RegularFileProperty
}

class BluetoothScenariosPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        val extension = extensions.create<BluetoothScenariosExtension>("bluetoothScenarios")
        val linkTestBinary = tasks.named { it == "linkDebugTestMacosArm64" }
        val linkIosFramework = tasks.named { it == "linkDebugFrameworkIosArm64" }
        val linkMacosFramework = tasks.named { it == "linkDebugFrameworkMacosArm64" }
        ScenarioRun.all.forEach { run ->
            tasks.register<BluetoothScenarios>(run.taskName) {
                group = "Bluetooth scenarios"
                description = run.description
                scenarioRun.set(run)
                controller.set(providers.gradleProperty(ScenarioProperties.CONTROLLER))
                peerController.set(providers.gradleProperty(ScenarioProperties.PEER_CONTROLLER))
                avd.set(providers.gradleProperty(ScenarioProperties.AVD))
                python.set(providers.gradleProperty(ScenarioProperties.PYTHON).orElse("python3"))
                scenario.set(providers.gradleProperty(ScenarioProperties.SCENARIO))
                androidSerial.set(providers.gradleProperty(ScenarioProperties.ANDROID_SERIAL))
                chrome.set(providers.gradleProperty(ScenarioProperties.CHROME))
                webTarget.set(providers.gradleProperty(ScenarioProperties.WEB_TARGET).orElse("js"))
                iosTeam.set(providers.gradleProperty(ScenarioProperties.IOS_TEAM))
                iosBundleId.set(providers.gradleProperty(ScenarioProperties.IOS_BUNDLE_ID))
                iosDerivedData.set(layout.buildDirectory.dir("ios"))
                schema.set(layout.projectDirectory.file("python/bytes-layouts.json"))
                adb.set(extension.adb.map { it.asFile.path }.orElse("adb"))
                emulator.set(extension.emulator.map { it.asFile.path }.orElse("emulator"))
                repository.set(isolated.rootProject.projectDirectory)
                testBinary.set(layout.buildDirectory.file("bin/macosArm64/debugTest/test.kexe"))
                logs.set(layout.buildDirectory.dir("bluetooth-scenarios/${run.taskName}"))
                if (run.machines.any { it.isMacTestBinary }) dependsOn(linkTestBinary)
                if (run.machines.any { it.isIosHostApp }) dependsOn(linkIosFramework)
                if (run.machines.any { it.isMacHostApp }) dependsOn(linkMacosFramework)
            }
        }
    }
}

/** The bundle id of the iOS host app when it is signed ad hoc and no bundle id is given. */
const val AD_HOC_BUNDLE_ID = "com.splendo.kaluga.bluetooth.scenarios"

@DisableCachingByDefault(because = "Runs scenarios against attached Bluetooth devices")
abstract class BluetoothScenarios : DefaultTask() {
    @get:Input abstract val scenarioRun: Property<ScenarioRun>

    @get:Input @get:Optional
    abstract val controller: Property<String>

    @get:Input @get:Optional
    abstract val peerController: Property<String>

    @get:Input @get:Optional
    abstract val avd: Property<String>

    @get:Input abstract val python: Property<String>

    @get:Input @get:Optional
    abstract val scenario: Property<String>

    @get:Input @get:Optional
    abstract val androidSerial: Property<String>

    @get:Input @get:Optional
    abstract val chrome: Property<String>

    @get:Input abstract val webTarget: Property<String>

    @get:Input @get:Optional
    abstract val iosTeam: Property<String>

    @get:Input @get:Optional
    abstract val iosBundleId: Property<String>

    @get:Internal abstract val iosDerivedData: DirectoryProperty

    @get:Internal abstract val schema: RegularFileProperty

    @get:Internal abstract val adb: Property<String>

    @get:Internal abstract val emulator: Property<String>

    @get:Internal abstract val repository: DirectoryProperty

    @get:Internal abstract val testBinary: RegularFileProperty

    @get:Internal abstract val logs: DirectoryProperty

    @get:Inject abstract val execOperations: ExecOperations

    init {
        doNotTrackState("Runs scenarios against attached Bluetooth devices")
    }

    @TaskAction
    fun runScenarios() {
        val run = scenarioRun.get()
        val needs = run.needs
        val controller = controller.orNull
        val peerController = peerController.orNull
        if (Need.Controller in needs) checkController(controller, ScenarioProperties.CONTROLLER)
        if (Need.PeerController in needs) {
            checkController(peerController, ScenarioProperties.PEER_CONTROLLER)
            if (peerController == controller) {
                throw GradleException("-P${ScenarioProperties.PEER_CONTROLLER} names the controller the emulator is bridged to; the peer needs a second one")
            }
        }
        if (Need.Python in needs) checkPython()
        if (Need.Mac in needs) checkMac()
        if (Need.VirtualMac in needs) checkVirtualMac()
        if (Need.MacosXCTest in needs) checkMacosXCTest()
        val ios = if (Need.IosOnMac in needs) iosOnMac() else null
        if (Need.Chrome in needs) checkChrome()
        val serial = run.attachedAndroid?.let { android ->
            chooseAndroidDevice(android, parseAdbDevices(adb("devices")), androidSerial.orNull) { serial ->
                adb("-s", serial, "shell", "getprop ro.kernel.qemu; getprop ro.boot.qemu").lines().any { it.trim() == "1" }
            }
        }
        if (Need.AndroidHardware in needs && adb("-s", serial!!, "shell", "settings get global bluetooth_on").trim() != "1") {
            throw GradleException("Bluetooth is off on $serial")
        }

        val chromeDebugPort = if (Need.Chrome in needs) ServerSocket(0).use { it.localPort } else null
        val logs = logs.get().asFile.apply {
            deleteRecursively()
            mkdirs()
        }
        val repository = repository.get().asFile
        val command = run.command(
            ScenarioSettings(
                repository = repository.path,
                gradlew = repository.resolve("gradlew").path,
                adb = adb.get(),
                emulator = emulator.get(),
                testBinary = testBinary.get().asFile.path,
                logs = logs.path,
                python = python.get(),
                controller = controller,
                peerController = peerController,
                avd = avd.orNull,
                scenarioClass = scenario.orNull?.let(::scenarioClass),
                androidSerial = serial,
                chrome = chrome.orNull,
                chromeDebugPort = chromeDebugPort,
                webTarget = webTarget.get(),
                ios = ios,
            ),
        )
        // The page server waits for the Chrome that the browser tests start, and serves it while they run.
        val pageServer = chromeDebugPort?.let { simulatedPeripheralServer(it, logs, LayoutSchema.load(schema.get().asFile)).apply { start() } }
        val adbDirectory = File(adb.get()).parent
        val result = try {
            execOperations.exec {
                commandLine(command.commandLine)
                workingDir(repository)
                environment(command.environment)
                if (adbDirectory != null) environment("PATH", adbDirectory + File.pathSeparator + System.getenv("PATH"))
                isIgnoreExitValue = true
            }
        } finally {
            pageServer?.close()
        }
        if (pageServer != null) {
            skippedInBrowser(logs.resolve("page.log").readLines()).forEach { (reason, scenarios) ->
                logger.lifecycle("Skipped ${scenarios.size}, as $reason: ${scenarios.joinToString()}")
            }
            pageServer.failure?.let { throw GradleException("Serving Chrome over its debugging connection failed: $it; see ${logs.resolve("chrome.log")}", it) }
        }
        if (result.exitValue != 0) {
            throw GradleException("The ${run.sides.text} failed (exit ${result.exitValue}); the peers' logs are in $logs")
        }
    }

    private fun checkChrome() {
        val chrome = chrome.orNull
        if (chrome != null && !File(chrome).canExecute()) throw GradleException("-P${ScenarioProperties.CHROME}=$chrome is not an executable")
        try {
            webBrowserTestTask(webTarget.get())
        } catch (e: IllegalArgumentException) {
            throw GradleException(e.message!!)
        }
    }

    private fun checkController(controller: String?, property: String) {
        if (controller == null) {
            val what = if (property == ScenarioProperties.PEER_CONTROLLER) {
                "its peer on a second Bluetooth controller, as the emulator is bridged to the first"
            } else if (Need.EmulatorOnAir in scenarioRun.get().needs) {
                "the emulator on a Bluetooth controller next to this machine"
            } else {
                "its peer on a Bluetooth controller of its own"
            }
            throw GradleException("${scenarioRun.get().taskName} runs $what: pass its bumble transport, such as -P$property=serial:/dev/cu.usbmodem0001")
        }
        val deviceFile = controllerDeviceFile(controller)
        if (deviceFile != null && !File(deviceFile).exists()) {
            throw GradleException("-P$property=$controller: $deviceFile does not exist; is the controller attached?")
        }
    }

    private fun checkPython() {
        val python = python.get()
        val imports = runCatching { exec(python, "-c", "import bumble").exitValue == 0 }.getOrDefault(false)
        if (!imports) {
            throw GradleException(
                "$python cannot import bumble: install bluetooth/fixtures/python/requirements.txt in a virtualenv " +
                    "and pass its python as -P${ScenarioProperties.PYTHON}",
            )
        }
    }

    private fun checkMac() {
        checkAppleSilicon()
        val output = ByteArrayOutputStream()
        exec("system_profiler", "SPBluetoothDataType") { standardOutput = output }
        if (macBluetoothOn(output.toString()) == false) throw GradleException("Bluetooth is off on this Mac")
    }

    private fun checkVirtualMac() {
        checkAppleSilicon()
        if (exec("sudo", "-n", "true").exitValue != 0) {
            throw GradleException("${scenarioRun.get().taskName} switches bluetoothd to a virtual controller, which needs sudo without a password")
        }
    }

    private fun checkAppleSilicon() {
        if (!System.getProperty("os.name").startsWith("Mac") || System.getProperty("os.arch") != "aarch64") {
            throw GradleException("${scenarioRun.get().taskName} needs an Apple Silicon Mac")
        }
    }

    private fun checkMacosXCTest() {
        val found = runCatching { exec("/usr/bin/env", "xcodegen", "--version").exitValue == 0 }.getOrDefault(false)
        if (!found) {
            throw GradleException("${scenarioRun.get().taskName} generates its Xcode project with xcodegen: install it, such as brew install xcodegen")
        }
    }

    private fun iosOnMac(): IosSettings {
        fun required(property: Property<String>, name: String, what: String) = property.orNull
            ?: throw GradleException("${scenarioRun.get().taskName} signs the iOS host app for $what: pass -P$name")
        // A Mac that takes a virtual controller may also run an ad-hoc signed iPad app, so these runs need no team.
        val adHoc = Need.VirtualMac in scenarioRun.get().needs
        val team = if (adHoc) iosTeam.orNull.orEmpty() else required(iosTeam, ScenarioProperties.IOS_TEAM, "a development team, the team id Xcode is signed in to")
        val bundleId = if (adHoc) {
            iosBundleId.orNull ?: AD_HOC_BUNDLE_ID
        } else {
            required(iosBundleId, ScenarioProperties.IOS_BUNDLE_ID, "a bundle id of that team, under which its tests get the id <bundle id>.tests")
        }
        val output = ByteArrayOutputStream()
        exec("system_profiler", "SPHardwareDataType") { standardOutput = output }
        val udid = provisioningUdid(output.toString())
            ?: throw GradleException("system_profiler SPHardwareDataType names no Provisioning UDID, the destination of this Mac as an iOS device")
        return IosSettings(destination = udid, team = team, bundleId = bundleId, derivedData = iosDerivedData.get().asFile.path)
    }

    private fun adb(vararg arguments: String): String {
        val output = ByteArrayOutputStream()
        exec(adb.get(), *arguments) { standardOutput = output }
        return output.toString()
    }

    private fun exec(vararg commandLine: String, configure: ExecSpec.() -> Unit = {}) = execOperations.exec {
        commandLine(*commandLine)
        isIgnoreExitValue = true
        errorOutput = ByteArrayOutputStream()
        configure()
    }
}
