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
