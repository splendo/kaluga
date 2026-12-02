/*
 Copyright 2025 Splendo Consulting B.V. The Netherlands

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

package com.splendo.kaluga.plugin.extensions

import com.splendo.kaluga.plugin.extensions.BaseKalugaExtension.Companion.BASE_GROUP
import com.splendo.kaluga.plugin.helpers.configureKalugaPom
import com.splendo.kaluga.plugin.helpers.configureKalugaPublishTargets
import com.splendo.kaluga.plugin.helpers.jvmTarget
import com.splendo.kaluga.plugin.helpers.kalugaVersion
import com.vanniktech.maven.publish.AndroidMultiVariantLibrary
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinJvm
import com.vanniktech.maven.publish.KotlinMultiplatform
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.model.ObjectFactory
import org.gradle.api.plugins.catalog.VersionCatalogPlugin
import org.gradle.api.provider.Property
import org.gradle.api.publish.maven.tasks.AbstractPublishToMaven
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent
import org.gradle.api.tasks.testing.logging.TestLoggingContainer
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode
import org.jetbrains.kotlin.gradle.plugin.KotlinMultiplatformPluginWrapper
import org.jetbrains.kotlin.gradle.plugin.KotlinPluginWrapper
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

/**
 * An extension to a [Project] that allows for easily reusing logic in Splendo Health
 */
sealed class BaseKalugaExtension(protected val versionCatalog: VersionCatalog, protected val androidxVersionCatalog: VersionCatalog, objects: ObjectFactory) {

    companion object {
        const val BASE_GROUP = "com.splendo.kaluga"
        private val MAIN_CONFIGURATION = Regex("(^|Main)([aA]pi|[iI]mplementation|[cC]ompileOnly|[rR]untimeOnly)$")
    }

    internal data class TestLoggingContainerAction(val action: Action<in TestLoggingContainer>)
    private val testLogging: Property<TestLoggingContainerAction> = objects.property(TestLoggingContainerAction::class.java)

    /**
     * Configure a [TestLoggingContainer]
     */
    fun testLogging(action: Action<in TestLoggingContainer>) {
        testLogging.set(TestLoggingContainerAction(action))
    }

    fun beforeProjectEvaluated(project: Project) {
        // XXX: re-enable if there are problems with Dokka
        // this is currently sidestepped by excluding scientific units
        // project.extensions.configure(type = DokkaExtension::class) {
        //
        //     // use a separate dokka process
        //     dokkaGeneratorIsolation.set(ProcessIsolation {
        //         maxHeapSize.set("4g")
        //     })
        // }

        project.tasks.withType(KotlinCompile::class.java) {
            compilerOptions {
                jvmTarget.set(versionCatalog.jvmTarget)
                jvmDefault.set(JvmDefaultMode.ENABLE)
            }
        }
        project.beforeEvaluated()
        if (project.isFixtures) {
            project.tasks.withType(AbstractPublishToMaven::class.java).configureEach { enabled = false }
            project.useOwnProjectsForTheirCoordinates()
        } else {
            if (project != project.rootProject) project.checkNoMainDependencyOnFixtures()
            project.setupPublishingDuringEvaluation()
        }
    }

    private fun Project.setupPublishingDuringEvaluation() {
        project.extensions.configure(MavenPublishBaseExtension::class) {
            coordinates(version = project.kalugaVersion)

            // this specific android config must go early
            if (project.plugins.hasPlugin(com.android.build.gradle.LibraryPlugin::class.java)) {
                configure(
                    platform = AndroidMultiVariantLibrary(
                        sourcesJar = true,
                        publishJavadocJar = false,
                    ),
                )
            }

            configureKalugaPom(project)
        }
    }

    protected fun Project.setupPublishingAfterEvaluation() {
        if (isFixtures) return
        project.extensions.configure(MavenPublishBaseExtension::class) {
            // scientific docs take an enormous amount of RAM so we skip them
            when {
                project.plugins.hasPlugin(KotlinMultiplatformPluginWrapper::class.java) -> configure(
                    KotlinMultiplatform(
                        // scientific converters docs take an enormous amount of RAM so we skip them
                        javadocJar = if (project.name.startsWith("converters")) {
                            JavadocJar.Empty()
                        } else {
                            JavadocJar.Dokka("dokkaGeneratePublicationHtml")
                        },
                        sourcesJar = true,
                    ),
                )

                project.plugins.hasPlugin(VersionCatalogPlugin::class.java) -> configure(platform = com.vanniktech.maven.publish.VersionCatalog())

                project.plugins.hasPlugin(com.android.build.gradle.LibraryPlugin::class.java) -> {
                    // noop, android went in before evaluate
                }

                project.plugins.hasPlugin(KotlinPluginWrapper::class.java) -> configure(
                    KotlinJvm(
                        javadocJar = JavadocJar.Dokka("dokkaGeneratePublicationHtml"),
                        sourcesJar = true,
                    ),
                )

                else -> {
                    project.logger.info(
                        "No plugin type detected that can be published for ${project.name}, skipping configuration. Plugins: ${project.plugins.joinToString {
                            it.javaClass.name
                        }}",
                    )
                }
            }
            configureKalugaPublishTargets(project)
        }
    }

    protected abstract fun Project.beforeEvaluated()

    /**
     * Sets up a [Project] with the configuration of this extension after it has been evaluated.
     */
    @OptIn(ExperimentalStdlibApi::class)
    @JvmName("handleProjectEvaluated")
    fun afterProjectEvaluated(project: Project) {
        project.group = project.mavenGroup()

        project.tasks.withType(Test::class.java) {
            testLogging {
                events = TestLogEvent.entries.toSet()
                exceptionFormat = TestExceptionFormat.FULL
                showExceptions = true
                showCauses = true
                showStackTraces = true
                this@BaseKalugaExtension.testLogging.orNull?.action?.execute(this)
            }
        }

        project.afterProjectEvaluated()
    }

    /**
     * The Maven groupId for this project, following the Gradle project nesting: [BASE_GROUP] plus
     * every path segment *above* the project itself (the artifactId is the project's own name).
     *
     * - `:base` → `com.splendo.kaluga` (flat module)
     * - `:architecture:compose` → `com.splendo.kaluga.architecture` (artifactId `compose`)
     * - `:bluetooth:test-client` → `com.splendo.kaluga.bluetooth` (artifactId `test-client`)
     *
     * Group container projects (e.g. `:architecture`) have no build script and are never published.
     *
     * Neither is a fixtures project: one named `fixtures`, or whose name ends in `-fixtures`, holding code that the
     * tests of other projects run, such as scenarios and the peers they run against. It gets no publishing plugin, no
     * ABI dump check and no documentation, and only the test configurations of other projects may depend on it. Where a
     * plugin adds a project of this build by its published coordinates, as the code generators do with their processors
     * and runtimes, a fixtures project uses the project itself: Gradle substitutes the coordinates of included builds,
     * not those of a build's own projects.
     */
    private fun Project.mavenGroup(): String {
        val parentSegments = path.split(":").filter { it.isNotEmpty() }.dropLast(1)
        return (listOf(BASE_GROUP) + parentSegments).joinToString(".")
    }

    // Mapped from the projects by the group they publish under, so the mapping follows what is published.
    private fun Project.useOwnProjectsForTheirCoordinates() {
        val published = rootProject.subprojects.filter { it.buildFile.exists() && !it.isFixtures }
        configurations.configureEach {
            resolutionStrategy.dependencySubstitution {
                published.forEach { published -> substitute(module("${published.mavenGroup()}:${published.name}")).using(project(published.path)) }
            }
        }
    }

    private fun Project.checkNoMainDependencyOnFixtures() {
        configurations.matching { MAIN_CONFIGURATION.containsMatchIn(it.name) }.configureEach {
            val configuration = name
            dependencies.withType(ProjectDependency::class.java).configureEach {
                if (rootProject.project(path).isFixtures) {
                    throw GradleException(
                        "${this@checkNoMainDependencyOnFixtures.path} depends on the fixtures project $path in $configuration: only tests may depend on fixtures, which are never published",
                    )
                }
            }
        }
    }

    /**
     * Abstract setup of a [Project] with the configuration of this extension after it has been evaluated.
     */
    protected abstract fun Project.afterProjectEvaluated()
}

/** Whether this is a fixtures project, which is never published: see the Maven group of a [BaseKalugaExtension]. */
val Project.isFixtures: Boolean get() = name == "fixtures" || name.endsWith("-fixtures")
