import com.splendo.kaluga.bluetooth.plugin.BluetoothTarget
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest

plugins {
    id("com.splendo.kaluga.plugin")
    id("com.splendo.kaluga.bytes.plugin")
    id("com.splendo.kaluga.bluetooth.plugin")
}

kaluga {
    moduleName = "bluetooth.web.fixtures"
    supportJS = true
    dependencies {
        common {
            main {
                api(project(":bluetooth:client"))
                implementation(libs.kotlin.test)
            }
        }
    }
}

bluetooth {
    target.set(setOf(BluetoothTarget.CLIENT))
}

// KSP's JS pass generates from the scenarios in webMain, which cannot see what jsMain declares.
val generatedForJsMain = layout.buildDirectory.dir("generated/ksp/js/jsMain")
val generatedForJs = generatedForJsMain.map { it.dir("kotlin") }

// The client scenarios of the fixtures module, without the server side, which has no web target.
val scenarios = layout.projectDirectory.dir("../src")
val serverSide = listOf("Central*.kt", "KalugaTestCentral*.kt", "KalugaTestPeripheral*.kt", "DeviceScenarios*.kt")

kotlin {
    js {
        browser {
            testTask {
                useKarma {
                    useChromeHeadless()
                }
            }
        }
    }
    sourceSets {
        webMain {
            kotlin.srcDir(scenarios.dir("commonMain/kotlin"))
            kotlin.exclude(serverSide)
            kotlin.srcDir(files(generatedForJs).builtBy("kspKotlinJs"))
        }
        webTest {
            kotlin.srcDir(scenarios.dir("commonTest/kotlin"))
            // runScenario.kt: a browser test answers with a promise, which the runner waits for.
            kotlin.exclude(serverSide + "runScenario.kt")
        }
    }
}

afterEvaluate {
    kotlin.sourceSets.named("jsMain") {
        val generated = generatedForJsMain.get().asFile
        kotlin.setSrcDirs(kotlin.srcDirs.filterNot { it.startsWith(generated) })
    }
}

// Set by the scenario task, see the fixtures README; karma.config.d reads them.
tasks.withType<KotlinJsTest>().configureEach {
    mapOf(
        "bluetooth.chrome" to "CHROME_BIN",
        "bluetooth.chromeDebugPort" to "KALUGA_BLUETOOTH_CHROME_DEBUG_PORT",
        "bluetooth.testPeripheral" to "KALUGA_BLUETOOTH_TEST_PERIPHERAL",
    ).forEach { (property, variable) ->
        providers.gradleProperty(property).orNull?.let { environment(variable, it) }
    }
}
