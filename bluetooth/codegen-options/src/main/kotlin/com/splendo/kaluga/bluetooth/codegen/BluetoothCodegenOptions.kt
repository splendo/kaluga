/*
 Copyright 2026 Splendo Consulting B.V. The Netherlands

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

package com.splendo.kaluga.bluetooth.codegen

/**
 * The names of the KSP processor options the Bluetooth Gradle plugin passes and the Bluetooth symbol processor reads.
 *
 * The plugin and the processor are built by separate Gradle builds, which both include this module, so that the two
 * ends of the contract are one declaration: an option renamed on one side alone would otherwise leave the processor
 * silently reading an unset option.
 *
 * Every member is a `const val`, so both sides inline it and neither needs this module at runtime. Keep it that way:
 * a non-`const` member would have to be resolvable at runtime, which a `compileOnly` dependency is not.
 */
object BluetoothCodegenOptions {

    /** The [com.splendo.kaluga.bluetooth.annotations.Bluetooth] roles to generate, [Targets] separated by [VALUE_SEPARATOR]. */
    const val TARGET = "target"

    /** The values of [TARGET]. The plugin enum offering them and the processor reading them both name these. */
    object Targets {

        /** A client connecting to and interacting with the device as a central. */
        const val CLIENT = "CLIENT"

        /** A server hosting the device as a peripheral. */
        const val SERVER = "SERVER"
    }

    /** The implementations to generate for each role, [Implementations] separated by [VALUE_SEPARATOR]. */
    const val IMPLEMENT_FOR = "implementFor"

    /** The values of [IMPLEMENT_FOR]. The plugin enum offering them and the processor reading them both name these. */
    object Implementations {

        /** The implementation backed by the platform Bluetooth stack. */
        const val BLUETOOTH = "BLUETOOTH"

        /** The in-process simulated implementation, where a simulated client talks directly to a simulated server. */
        const val SIMULATOR = "SIMULATOR"

        /** The Kaluga mock-backed test double. */
        const val MOCK = "MOCK"
    }

    /** Whether the API interfaces are generated, rather than imported from the module that generated them. */
    const val GENERATE_API = "generateApi"

    /** The package the generated code is placed in. */
    const val GENERATED_PACKAGE = "generatedPackage"

    /** The package the generated API interfaces live in. */
    const val API_PACKAGE = "apiPackage"

    /** The absolute paths of the source directories holding specs another module generates, separated by [EXTERNAL_SOURCES_SEPARATOR]. */
    const val EXTERNAL_SOURCES = "externalSources"

    /** Separates the paths in [EXTERNAL_SOURCES]. */
    const val EXTERNAL_SOURCES_SEPARATOR = ":"

    /** The module-wide default for `@DecodeAs`, the name of a `Decoding`. */
    const val DECODING = "decoding"

    /** Separates the entries of a multi-valued option. */
    const val VALUE_SEPARATOR = ","
}
