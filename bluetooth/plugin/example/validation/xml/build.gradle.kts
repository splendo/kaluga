import com.splendo.kaluga.bluetooth.plugin.BluetoothPluginVersion

plugins {
    id("com.splendo.kaluga.plugin")
    id("com.splendo.kaluga.bluetooth.plugin")
    alias(libs.plugins.kotlin.serialization)
}

kaluga {
    moduleName = "bluetooth.validation.xml"
    dependencies {
        common {
            test {
                // Provides the iOS test entry point (mainBackground) so the round-trip tests can run, not just compile.
                implementation("com.splendo.kaluga.base:test:${BluetoothPluginVersion.kalugaVersion}")
            }
        }
    }
}

// Validates the GATT XML front-end end to end: definitions (including ScientificValue value classes for unit fields)
// are generated, processed by KSP and compiled.
bluetooth {
    apiOnly()
    useScientificUnits = true
    generateNames = true
    generateFromXml("Thermometer", "src/gatt")
}
