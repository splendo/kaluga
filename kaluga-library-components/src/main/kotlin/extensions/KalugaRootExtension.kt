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

package com.splendo.kaluga.plugin.extensions

import com.splendo.kaluga.plugin.helpers.CompilationWithSources
import com.splendo.kaluga.plugin.helpers.TestGroup
import com.splendo.kaluga.plugin.helpers.hasKotlinSources
import com.splendo.kaluga.plugin.helpers.kalugaVersion
import com.splendo.kaluga.plugin.helpers.testLegKinds
import com.splendo.kaluga.plugin.helpers.testLegs
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.model.ObjectFactory
import org.gradle.kotlin.dsl.closureOf
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.maven
import org.gradle.kotlin.dsl.repositories
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.owasp.dependencycheck.gradle.extension.AnalyzerExtension
import org.owasp.dependencycheck.gradle.extension.DependencyCheckExtension
import javax.inject.Inject

/**
 * A [BaseKalugaExtension] used for a [Project] that is the root of other projects
 */
open class KalugaRootExtension @Inject constructor(healthVersionCatalog: VersionCatalog, androidxVersionCatalog: VersionCatalog, objects: ObjectFactory) :
    BaseKalugaExtension(healthVersionCatalog, androidxVersionCatalog, objects) {

    /**
     * When `true` all projects will include Maven Local as a repository
     */
    var includeMavenLocal = false

    val additionalMavenRepos = mutableListOf<String>()

    override fun Project.beforeEvaluated() {}
    override fun Project.afterProjectEvaluated() {
        allprojects {
            repositories {
                if (includeMavenLocal) {
                    mavenLocal()
                }
                additionalMavenRepos.forEach {
                    maven(it)
                }
                google()
                mavenCentral()
            }
        }

        generateNonDependentProjectsFileTask()

        project.koverModules()

        project.logger.lifecycle("Kaluga version for publishing: ${project.kalugaVersion}")
        listOf("mavenCentralUsername", "mavenCentralPassword", "signingInMemoryKey", "signingInMemoryKeyId", "signingInMemoryKeyPassword").forEach { property ->
            val value = project.providers.gradleProperty(property).getOrElse("missing")
            if (value == "missing") {
                project.logger.debug("publishing: $property is not set. Publishing to Maven Central will fail.")
            } else {
                project.logger.info("publishing: $property is present: chars: ${value.length}, lines: ${value.lines().size}")
            }
        }

        afterEvaluate {
            // owasp dependency checker workaround

            // FIXME: If checks for the root project are enabled, a lot of false positives are picked up.
            // In addition it seems like the only working way to skip checks is to create
            // a dummy configuration with no dependencies
            val configuration = configurations.create("dummy")

            DependencyCheckExtension(this).apply {
                analyzers {
                    closureOf<AnalyzerExtension> {
                        assemblyEnabled = false
                    }
                }
                scanConfigurations = listOf(configuration.name)
            }
        }
        project.setupPublishingAfterEvaluation()
    }

    private fun Project.generateNonDependentProjectsFileTask() {
        tasks.register("generateNonDependentProjectsFile") {
            outputs.upToDateWhen { false }

            val outputFile = rootProject.file("non_dependent_projects.properties")
            val blacklist = properties["generateNonDependentProjectsFile.blacklist"]?.toString()
                ?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: listOf()
            // A directory such as `bluetooth` or `bluetooth/core`: the file then holds that one group, blacklisted or not.
            val onlyProject = properties["generateNonDependentProjectsFile.project"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }

            doLast {
                // One matrix entry per top-level feature group (the first Gradle path segment, e.g.
                // `bluetooth`, `permissions`, or a flat module like `date-time`). CI runs each entry
                // with `gradle -p <group> <testTask>`, which cascades to every submodule of the group
                // (core, client, compose, test-utils, ...) that has the task. A group's platform
                // capabilities are the union of its multiplatform submodules' configured targets.
                // A group is included if it has at least one multiplatform module. The set of
                // *registered* targets is host-dependent (Apple targets are only registered on a macOS
                // host — see `iosTargets`), so membership must NOT be derived from a specific target:
                // this same file is generated on the Linux runner that drives the JS/Android matrices.
                // The leg lists are host-dependent in the same way: each workflow reads only the list
                // of the targets its own host registers.
                val onlyProjectDir = onlyProject?.let { rootDir.resolve(it).normalize() }
                val groupTargets = linkedMapOf<TestGroup, MutableSet<String>>()
                val groupCompilations = linkedMapOf<TestGroup, MutableSet<CompilationWithSources>>()
                subprojects.forEach { subproject ->
                    val group = if (onlyProject != null) {
                        if (!subproject.projectDir.startsWith(onlyProjectDir!!)) {
                            return@forEach
                        }
                        TestGroup(onlyProject, onlyProject.replace(Regex("[:/]"), "-"))
                    } else {
                        val name = subproject.path.removePrefix(":").substringBefore(":")
                        if (name in blacklist) {
                            return@forEach
                        }
                        TestGroup(name, name)
                    }
                    val kotlin = subproject.extensions.findByType(KotlinMultiplatformExtension::class.java)
                        ?: return@forEach
                    groupTargets.getOrPut(group) { mutableSetOf() }.addAll(kotlin.targets.map { it.name })
                    val compilations = groupCompilations.getOrPut(group) { mutableSetOf() }
                    testLegKinds.forEach { kind ->
                        val compilation = kotlin.targets.findByName(kind.target)?.compilations?.findByName(kind.compilation) ?: return@forEach
                        if (hasKotlinSources(compilation.allKotlinSourceSets.flatMap { it.kotlin.srcDirs })) {
                            compilations += CompilationWithSources(kind.target, kind.compilation)
                        }
                    }
                }
                if (onlyProject != null && groupTargets.isEmpty()) {
                    throw GradleException("No multiplatform module in $onlyProject")
                }

                val entries = groupTargets.map { (group, targets) ->
                    fun targetsStartingWith(prefix: String) = targets.any { it.startsWith(prefix) }
                    // `ios` is always true (every Kaluga multiplatform module targets iOS); the rest
                    // reflect the targets registered on the host that generated this file.
                    """{"dir":"${group.dir}","name":"${group.name}",""" +
                        """"ios":true,""" +
                        """"supportMacOS":${targetsStartingWith("macos")},""" +
                        """"supportTvOS":${targetsStartingWith("tvos")},""" +
                        """"supportWatchOS":${targetsStartingWith("watchos")},""" +
                        """"supportJS":${targets.contains("js")},""" +
                        """"supportWasmJS":${targets.contains("wasmJs")}}"""
                }
                val legs = testLegs(groupCompilations)

                outputFile.writeText(
                    (listOf("projects=[${entries.joinToString(",")}]") + legs.map { (matrix, matrixLegs) -> "$matrix=[${matrixLegs.joinToString(",") { it.toJson() }}]" })
                        .joinToString("\n", postfix = "\n"),
                )
                logger.lifecycle(
                    "Generated ${outputFile.name} with ${entries.size} module groups and " +
                        legs.entries.joinToString { (matrix, matrixLegs) -> "${matrixLegs.size} $matrix" },
                )
            }
        }
    }

    private fun Project.koverModules() {
        dependencies {
            // Group container projects (e.g. `:bluetooth`, `:permissions`) have no build script and
            // apply no Kover plugin, so they expose no `kover` variant — skip them.
            subprojects.filter { it.buildFile.exists() }.forEach {
                add("kover", it)
            }
        }
    }
}
