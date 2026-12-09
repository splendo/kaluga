plugins {
    `kotlin-dsl`
    alias(libs.plugins.kotlinter)
}

gradlePlugin {
    plugins.register("com.splendo.kaluga.bluetooth.fixtures.scenarios") {
        id = "com.splendo.kaluga.bluetooth.fixtures.scenarios"
        implementationClass = "com.splendo.kaluga.bluetooth.fixtures.scenarios.BluetoothScenariosPlugin"
    }
}

dependencies {
    testImplementation(libs.junit)
}

tasks.test {
    // The tests check the task table of the module's README.
    inputs.file("../README.md")
}
