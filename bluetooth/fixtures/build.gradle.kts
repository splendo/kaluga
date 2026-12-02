plugins {
    id("com.splendo.kaluga.plugin")
    id("com.splendo.kaluga.bytes.plugin")
}

kaluga {
    moduleName = "bluetooth.fixtures"
    supportMacOS = true
    dependencies {
        android {
            test {
                implementation(libs.kotlinx.serialization.json)
            }
        }
        common {
            main {
                api(project(":bluetooth:client"))
                api(project(":bluetooth:server"))
            }
        }
    }
}
