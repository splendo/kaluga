import com.splendo.kaluga.bytes.plugin.BytesPluginVersion
import com.splendo.kaluga.bytes.plugin.Generate

plugins {
    id("com.splendo.kaluga.plugin")
    id("com.splendo.kaluga.bytes.plugin")
    alias(libs.plugins.kotlin.serialization)
}

kaluga {
    moduleName = "bytes.validation.format"

    // Generated views run on every platform the library supports, so the suites run on the web targets too.
    supportJS = true
    supportWasmJS = true

    dependencies {
        common {
            main {
                implementation(project(":validation:parts", ""))
                implementation("com.splendo.kaluga.scientific:scientific:${BytesPluginVersion.kalugaVersion}")
                // The scientific units implement its Serializable, which the web compilations need on their classpath.
                implementation("com.splendo.kaluga.base:core:${BytesPluginVersion.kalugaVersion}")
            }
            test {
                implementation("com.splendo.kaluga.base:test:${BytesPluginVersion.kalugaVersion}")
            }
        }
    }
}

bytes {
    generate.set(setOf(Generate.DATA, Generate.VIEW))
    // The suite covers every feature, while VIEW generation grows phase by phase.
    skipUnsupportedViews.set(true)
    exportSchema.set(true)
}

// The schema of every fixture, read back as a consumer would: one file, parsing, with the fixtures in it.
val checkSchemaExport = tasks.register("checkSchemaExport") {
    description = "Checks the schema the KSP metadata pass exports for the fixtures."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    val kspTask = tasks.named("kspCommonMainKotlinMetadata")
    dependsOn(kspTask)
    val schema = layout.buildDirectory.file("generated/ksp/metadata/commonMain/resources/bytes-layouts.json")
    inputs.file(schema)
    doLast {
        @Suppress("UNCHECKED_CAST")
        val document = groovy.json.JsonSlurper().parse(schema.get().asFile) as Map<String, Any?>
        check(document["format"] == "kaluga-bytes-layout" && document["version"] == 2) { "Unexpected schema header in ${schema.get().asFile}" }
        val layouts = document["layouts"] as Map<String, Any?>
        val definitions = document["definitions"] as Map<String, Any?>
        listOf("FixedCountFixtures.Record", "Calibration", "Entry").forEach { check(it in layouts) { "$it is missing from the exported layouts: ${layouts.keys}" } }
        check("Sample" in definitions) { "The nested Sample layout is not a definition: ${definitions.keys}" }
        fun fields(layout: String): Map<Any?, Any?> =
            (((layouts[layout] as Map<String, Any?>)["type"] as Map<String, Any?>)["fields"] as List<Map<String, Any?>>).associate { it["name"] to it["definition"] }
        val referred = fields("OpenEnumFixtures.Connection")
        fun typeOf(definition: Any?): Map<String, Any?>? = (definitions[definition] as Map<String, Any?>?)?.get("type") as Map<String, Any?>?
        val profile = typeOf(referred["profile"])
        check(referred["profile"] == "OpenEnumFixtures.Profile" && profile?.let { it["kind"] == "enum" && it["open"] == true && it["definition"] == "u8" } == true) {
            "The open enumeration is not exported as the definition OpenEnumFixtures.Profile: ${referred["profile"]}, $profile"
        }
        // The same enumeration declared as a sealed layout of hand-written options is the same definition.
        val handWritten = fields("HandWrittenOptionFixtures.Connection")
        check(typeOf(handWritten["profile"]) == profile && typeOf(handWritten["command"]) == typeOf(referred["command"])) {
            "The sealed layouts of hand-written options are not exported as the open enumerations they are: ${handWritten["profile"]}, ${handWritten["command"]}"
        }
        // A hand-written option is named within its sealed type, a sub-layout as the layout it is.
        val mode = typeOf(fields("Machine")["mode"])
        val options = listOf("Idle", "HandWrittenOptionFixtures.Mode.Level", "Running", "Unknown")
        check(mode?.get("kind") == "sealed" && (mode["options"] as List<Map<String, Any?>>).map { it["name"] } == options && mode["fallback"] == "Unknown") {
            "The mixed sealed layout is not exported with its hand-written options: $mode"
        }
        // The open enumeration's simple name is a layout's too, so both take their nested names.
        check(referred["command"] == "OpenEnumFixtures.Command" && typeOf(referred["command"])?.get("kind") == "enum" && "RecordFixtures.Command" in layouts) {
            "The open enumeration and the layout named Command are not exported by their nested names: ${referred["command"]}, ${layouts.keys}"
        }
        // A word of named bits is a nested layout whose @OtherFlags property is a field of its own kind.
        val word = ((definitions["ReadingOptions"] as Map<String, Any?>?)?.get("type") as Map<String, Any?>?)?.get("fields") as List<Map<String, Any?>>?
        val other = word?.firstOrNull { it["name"] == "other" }?.get("type") as Map<String, Any?>?
        check(other?.get("kind") == "other_flags" && other["definition"] == "u8" && word.none { it["name"] == "other" && "bits" in it }) {
            "The header bits nothing claims are not exported as an other_flags field of the definition ReadingOptions: $word"
        }
    }
}
tasks.matching { it.name == "check" || it.name == "allTests" }.configureEach { dependsOn(checkSchemaExport) }

// C1 only: without escape analysis every allocation the generated views ask for is counted, whatever the JIT has warmed up.
val androidHostAllocationTest = tasks.register<Test>("androidHostAllocationTest") {
    description = "Checks what the generated views allocate per call."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    val hostTest = tasks.named<Test>("testAndroidHostTest").get()
    testClassesDirs = hostTest.testClassesDirs
    classpath = hostTest.classpath
    filter { includeTestsMatching("*AllocationTest") }
    jvmArgs("-XX:TieredStopAtLevel=1")
}

tasks.withType<Test>().matching { it.name == "testAndroidHostTest" }.configureEach {
    filter { excludeTestsMatching("*AllocationTest") }
    dependsOn(androidHostAllocationTest)
}
tasks.matching { it.name == "allTests" }.configureEach { dependsOn(androidHostAllocationTest) }
