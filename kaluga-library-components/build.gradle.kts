import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    `java-gradle-plugin`
    `kotlin-dsl`
    `kotlin-dsl-precompiled-script-plugins`
    `version-catalog`
    `maven-publish`
    alias(libs.plugins.kotlinter)
}

repositories {
    gradlePluginPortal() // To use 'maven-publish' and 'signing' plugins in our own plugin
    google()
    mavenCentral()
}

gradlePlugin {
    plugins.register("com.splendo.kaluga.plugin") {
        id = "com.splendo.kaluga.plugin"
        implementationClass = "com.splendo.kaluga.plugin.MultiplatformLibraryComponentsPlugin"
    }
    plugins.register("com.splendo.kaluga.plugin.android.compose") {
        id = "com.splendo.kaluga.plugin.android.compose"
        implementationClass = "com.splendo.kaluga.plugin.ComposeAndroidLibraryComponentsPlugin"
    }
    plugins.register("com.splendo.kaluga.plugin.android.databinding") {
        id = "com.splendo.kaluga.plugin.android.databinding"
        implementationClass = "com.splendo.kaluga.plugin.DatabindingAndroidLibraryComponentsPlugin"
    }
    plugins.register("com.splendo.kaluga.plugin.ksp") {
        id = "com.splendo.kaluga.plugin.ksp"
        implementationClass = "com.splendo.kaluga.plugin.KSPLibraryComponentsPlugin"
    }
    plugins.register("com.splendo.kaluga.plugin.gradle") {
        id = "com.splendo.kaluga.plugin.gradle"
        implementationClass = "com.splendo.kaluga.plugin.GradlePluginComponentsPlugin"
    }
}

kotlin {
    jvmToolchain(libs.versions.java.get().toInt())
}

dependencies {
    implementation(libs.android.gradle)
    implementation(libs.android.multiplatform.gradle)
    implementation(libs.android.legacy.kapt.gradle)
    implementation(libs.vanniktech.maven.publish)
    implementation(libs.compose.gradle)
    implementation(libs.dependencycheck.gradle)
    implementation(libs.dokka.gradle)
    implementation(libs.kotlin.gradle)
    implementation(libs.kotlinter.gradle)
    implementation(libs.kotlinx.atomicfu.gradle)
    implementation(libs.kotlinx.kover.gradle)
    implementation(libs.palantir.git.version)

    testImplementation(libs.junit)
    testImplementation(libs.mockito.core)
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        languageVersion.set(KotlinVersion.KOTLIN_2_4)
    }
}
