/*
 Copyright 2024 Splendo Consulting B.V. The Netherlands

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

package com.splendo.kaluga.plugin

import com.splendo.kaluga.plugin.extensions.BaseKalugaSubprojectExtension
import com.splendo.kaluga.plugin.extensions.ComposeKalugaAndroidSubprojectExtension
import com.splendo.kaluga.plugin.extensions.DatabindingKalugaAndroidSubprojectExtension
import com.splendo.kaluga.plugin.extensions.KSPSubprojectExtension
import com.splendo.kaluga.plugin.extensions.KalugaMultiplatformSubprojectExtension
import com.splendo.kaluga.plugin.extensions.KalugaRootExtension
import com.splendo.kaluga.plugin.extensions.isFixtures
import kotlinx.kover.gradle.plugin.KoverGradlePlugin
import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.api.InvalidUserDataException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.UnknownDomainObjectException
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.plugins.ExtensionContainer
import org.gradle.api.plugins.PluginManager
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.findByType
import org.jetbrains.dokka.gradle.DokkaExtension
import org.jetbrains.dokka.gradle.DokkaPlugin
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jmailen.gradle.kotlinter.KotlinterPlugin
import org.owasp.dependencycheck.gradle.DependencyCheckPlugin
import kotlin.reflect.KClass

abstract class BaseLibraryComponentsPlugin<SubExtension : BaseKalugaSubprojectExtension> : Plugin<Project> {

    companion object {
        const val EXTENSION_NAME = "kaluga"
    }

    protected abstract val subExtensionClass: KClass<SubExtension>

    override fun apply(target: Project) = target.run {
        val versionCatalog: VersionCatalog = try {
            extensions.getByType(VersionCatalogsExtension::class.java).named("libs")
        } catch (e: UnknownDomainObjectException) {
            project.logger.error("Missing Version Catalog Extension. Make sure the version catalog provided by this plugin is linked to your project as \"libs\"")
            throw e
        } catch (e: InvalidUserDataException) {
            project.logger.error(
                "Missing Version Catalog named \"libs\". " +
                    "Make sure the version catalog provided by this plugin is linked to your project as \"libs\"",
            )
            throw e
        }
        // The plugin resolves dependencies by alias, so it needs the androidx catalog as well as
        // `libs` — settings.gradle.kts exposes androidx's monthly catalog under this name.
        val androidxVersionCatalog: VersionCatalog =
            extensions.getByType(VersionCatalogsExtension::class.java).named("androidxLibs")
        pluginManager.apply(KotlinterPlugin::class)
        pluginManager.apply(DependencyCheckPlugin::class)
        if (!isFixtures) pluginManager.apply(DokkaPlugin::class)
        // Identify modules by their full project path so the aggregated docs stay hierarchical and
        // unique (e.g. `bluetooth/client`, `base/test`) instead of the leaf name (`client`, `test`).
        // A group's primary module (`:alerts:alerts`) collapses back to the group name (`alerts`).
        if (rootProject != this && !isFixtures) {
            val segments = path.removePrefix(":").split(":")
            val documentationPath = if (segments.size == 2 && segments[0] == segments[1]) {
                segments[0]
            } else {
                segments.joinToString("/")
            }
            extensions.configure<DokkaExtension> {
                moduleName.set(documentationPath)
                modulePath.set(documentationPath)
            }
        }
        pluginManager.apply(com.palantir.gradle.gitversion.GitVersionPlugin::class)

        val kalugaExtension = when {
            rootProject == this -> {
                extensions.create<KalugaRootExtension>(EXTENSION_NAME, versionCatalog, androidxVersionCatalog)
            }

            subExtensionClass == ComposeKalugaAndroidSubprojectExtension::class -> {
                pluginManager.addSubprojectExtensionPlugins(extensions)
                val libraryExtension = extensions.findByType(com.android.build.api.dsl.LibraryExtension::class)!!
                extensions.create<ComposeKalugaAndroidSubprojectExtension>(EXTENSION_NAME, versionCatalog, androidxVersionCatalog, libraryExtension, project.objects)
            }

            subExtensionClass == DatabindingKalugaAndroidSubprojectExtension::class -> {
                pluginManager.addSubprojectExtensionPlugins(extensions)
                val libraryExtension = extensions.findByType(com.android.build.api.dsl.LibraryExtension::class)!!
                extensions.create<DatabindingKalugaAndroidSubprojectExtension>(EXTENSION_NAME, versionCatalog, androidxVersionCatalog, libraryExtension, project.objects)
            }

            subExtensionClass == KalugaMultiplatformSubprojectExtension::class -> {
                pluginManager.addSubprojectExtensionPlugins(extensions)
                val multiplatformExtension = extensions.findByType(KotlinMultiplatformExtension::class)!!
                extensions.create<KalugaMultiplatformSubprojectExtension>(EXTENSION_NAME, multiplatformExtension, versionCatalog, androidxVersionCatalog, project.objects)
            }

            subExtensionClass == KSPSubprojectExtension::class -> {
                pluginManager.addSubprojectExtensionPlugins(extensions)
                extensions.create<KSPSubprojectExtension>(EXTENSION_NAME, versionCatalog, androidxVersionCatalog, project.objects)
            }

            else -> {
                error("Unknown project project applied plugin: ${project.name} subExtensionClass: ${subExtensionClass.simpleName}")
            }
        }

        if (!isFixtures) pluginManager.apply(com.vanniktech.maven.publish.MavenPublishBasePlugin::class)
        kalugaExtension.beforeProjectEvaluated(this)
        // Must be applied after setup due to https://github.com/Kotlin/kotlinx-kover/issues/772
        pluginManager.apply(KoverGradlePlugin::class)
        // The processor tests run the Kotlin compiler in the test JVM. Kover's instrumentation adds a static field to
        // every class it loads, which the compiler's own reflection over the static fields of its token classes trips on.
        extensions.configure<KoverProjectExtension> {
            currentProject {
                instrumentation {
                    excludedClasses.add("org.jetbrains.kotlin.*")
                }
            }
        }

        afterEvaluate {
            kalugaExtension.afterProjectEvaluated(this)
        }
    }

    protected abstract fun PluginManager.addSubprojectExtensionPlugins(extensions: ExtensionContainer)
}
