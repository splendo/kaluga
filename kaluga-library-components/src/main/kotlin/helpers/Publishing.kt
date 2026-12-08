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

package com.splendo.kaluga.plugin.helpers

import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.gradle.api.Project

/**
 * The artifact information required by Maven Central, shared by every published Kaluga artifact.
 */
internal fun MavenPublishBaseExtension.configureKalugaPom(project: Project) {
    pom {
        name.set(project.name)
        description.set("Collection of Kotlin Flow based libraries")
        url.set("https://github.com/splendo/kaluga")

        licenses {
            license {
                name.set("The Apache Software License, Version 2.0")
                url.set("http://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("repo")
            }
        }
        developers {
            developer {
                id.set("splendo")
                name.set("Splendo Consulting BV")
            }
        }
        scm {
            url.set("https://github.com/splendo/kaluga")
        }
    }
}

internal fun MavenPublishBaseExtension.configureKalugaPublishTargets(project: Project) {
    publishToMavenCentral()
    // Only sign when a signing key is configured (CI / release builds). Without this guard
    // `publishToMavenLocal` fails locally with "no configured signatory" because the version
    // is a non-SNAPSHOT (`-alpha`) release that the publish plugin signs by default.
    if (project.providers.gradleProperty("signingInMemoryKey").getOrNull() != null) {
        signAllPublications()
    }
}
