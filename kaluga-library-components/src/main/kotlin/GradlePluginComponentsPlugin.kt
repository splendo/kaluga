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

package com.splendo.kaluga.plugin

import com.splendo.kaluga.plugin.helpers.configureKalugaPom
import com.splendo.kaluga.plugin.helpers.configureKalugaPublishTargets
import com.splendo.kaluga.plugin.helpers.kalugaVersion
import com.vanniktech.maven.publish.GradlePublishPlugin
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import com.vanniktech.maven.publish.MavenPublishBasePlugin
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure

/**
 * Publishes a Gradle plugin built in the Kaluga repository under the same coordinates, POM and
 * signing setup as the libraries, alongside the Gradle Plugin Portal publication that
 * `com.gradle.plugin-publish` contributes.
 */
class GradlePluginComponentsPlugin : Plugin<Project> {

    override fun apply(target: Project) = target.run {
        pluginManager.apply(com.palantir.gradle.gitversion.GitVersionPlugin::class)
        pluginManager.apply(MavenPublishBasePlugin::class)

        version = kalugaVersion

        extensions.configure(MavenPublishBaseExtension::class) {
            coordinates(version = project.kalugaVersion)
            configureKalugaPom(project)
            configure(platform = GradlePublishPlugin())
            configureKalugaPublishTargets(project)
        }
    }
}
