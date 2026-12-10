import com.splendo.kaluga.bluetooth.plugin.BluetoothTarget

plugins {
    id("com.splendo.kaluga.plugin")
    id("com.splendo.kaluga.bytes.plugin")
    id("com.splendo.kaluga.bluetooth.plugin")
    id("com.splendo.kaluga.bluetooth.fixtures.scenarios")
}

kaluga {
    moduleName = "bluetooth.fixtures"
    supportMacOS = true
    dependencies {
        android {
            main {
                implementation(androidxLibs.test.runner)
                implementation(libs.kotlin.test.junit)
            }
            test {
                implementation(libs.kotlinx.serialization.json)
            }
        }
        common {
            main {
                api(project(":bluetooth:client"))
                api(project(":bluetooth:server"))
                implementation(libs.kotlin.test)
            }
            test {
                implementation(project(":base:test", ""))
            }
        }
    }
    // Linked into the unit tests of the iOS host app, ios/ScenarioHost.xcodeproj.
    appleFramework {
        baseName = "BluetoothFixtures"
        isStatic = true
    }
}

bytes {
    exportSchema.set(true)
}

bluetooth {
    target.set(setOf(BluetoothTarget.CLIENT, BluetoothTarget.SERVER))
}

bluetoothScenarios {
    adb.set(androidComponents.sdkComponents.adb)
    emulator.set(androidComponents.sdkComponents.sdkDirectory.map { it.file("emulator/emulator") })
}

// The Python peers load the schema of the control protocols from python/, so it has to be the one the layouts export.
// The KSP metadata pass exports it, or the Android pass where Android is the only target, on a host without the Apple
// targets.
val schemaPasses = tasks.matching { it.name == "kspCommonMainKotlinMetadata" || it.name == "kspAndroidMain" }
val schemaPass = provider { if ("kspCommonMainKotlinMetadata" in tasks.names) "metadata/commonMain" else "android/androidMain" }
val exportedSchema = layout.buildDirectory.file(schemaPass.map { "generated/ksp/$it/resources/bytes-layouts.json" })
val peerSchema = layout.projectDirectory.file("python/bytes-layouts.json")

val checkSchemaExport = tasks.register("checkSchemaExport") {
    description = "Checks that the schema the Python peers load is the one the control protocols export."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    dependsOn(schemaPasses)
    inputs.file(exportedSchema)
    inputs.file(peerSchema)
    doLast {
        check(exportedSchema.get().asFile.readText() == peerSchema.asFile.readText()) {
            "${peerSchema.asFile} differs from the schema the control protocols export: run updateSchemaExport"
        }
    }
}

tasks.register("updateSchemaExport") {
    description = "Writes the schema the control protocols export to where the Python peers load it."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    dependsOn(schemaPasses)
    inputs.file(exportedSchema)
    outputs.file(peerSchema)
    doLast {
        exportedSchema.get().asFile.copyTo(peerSchema.asFile, overwrite = true)
    }
}

tasks.matching { it.name in setOf("check", "allTests", "testAndroidHostTest") }.configureEach { dependsOn(checkSchemaExport) }
