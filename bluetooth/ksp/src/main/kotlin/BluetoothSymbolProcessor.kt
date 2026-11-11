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

package com.splendo.kaluga.bluetooth.ksp

import com.google.devtools.ksp.getAnnotationsByType
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSPropertyDeclaration
import com.splendo.kaluga.bluetooth.annotations.Bluetooth
import com.splendo.kaluga.bluetooth.annotations.BluetoothCharacteristic
import com.splendo.kaluga.bluetooth.annotations.BluetoothClientName
import com.splendo.kaluga.bluetooth.annotations.BluetoothDescriptor
import com.splendo.kaluga.bluetooth.annotations.BluetoothServerName
import com.splendo.kaluga.bluetooth.annotations.BluetoothService
import com.splendo.kaluga.bluetooth.annotations.LayoutAs
import com.splendo.kaluga.bluetooth.ksp.helpers.NameHelper
import com.splendo.kaluga.bluetooth.ksp.helpers.attributeValue
import com.splendo.kaluga.ksp.processor.KspPass
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.ksp.writeTo

class BluetoothSymbolProcessor(private val environment: SymbolProcessorEnvironment) : SymbolProcessor {

    private val codeGenerator = environment.codeGenerator
    private val logger = environment.logger

    private val pass = KspPass(environment)

    private val writtenByBytesProcessor = mutableSetOf<String>()

    override fun process(resolver: Resolver): List<KSAnnotated> {
        // Built per round, as the layouts it looks up are only valid in the round's resolver.
        val options = Options(environment, resolver, writtenByBytesProcessor.toSet())
        for ((key, value) in environment.options.entries) {
            logger.warn("\t$key = $value")
        }
        val apiDiffersFromOutput = (options.apiPackage ?: options.generatedPackage) != options.generatedPackage
        if (options.generateApi &&
            (options.generateBluetoothImplementation || options.generateSimulatorImplementation || options.generateMockImplementation) &&
            apiDiffersFromOutput
        ) {
            logger.error(
                "apiPackage must equal generatedPackage when a module generates both the API and an implementation; use apiOnly() or useExternalApi() to split them across modules.",
            )
            return emptyList()
        }

        // What the bytes processor writes this round, and what the DATA or VIEW of a layout cannot do, is read in the next.
        val awaited = options.layoutViews.writtenByBytesProcessor(pass)
        if (awaited.isNotEmpty()) {
            writtenByBytesProcessor += awaited
            return listOf(Bluetooth::class, BluetoothService::class, BluetoothCharacteristic::class, BluetoothDescriptor::class, LayoutAs::class)
                .flatMap { resolver.getSymbolsWithAnnotation(it.java.name) }
        }

        // distinctBy guards against KSP returning the same symbol more than once in certain
        // incremental-build scenarios (e.g. when multiple annotated classes share a UUID or when
        // a newly added source file causes dirty-set re-expansion).
        val bluetoothDeclarations = resolver.getSymbolsWithAnnotation(Bluetooth::class.java.name).filterIsInstance<KSClassDeclaration>().filter {
            pass.owns(it) && it.parentDeclaration == null && !options.isFromExternalSource(it)
        }.distinctBy { it.qualifiedName?.asString() }
        bluetoothDeclarations.forEach { bluetoothDeclaration ->
            bluetoothDeclaration.generateBluetoothClientFile(options)
            bluetoothDeclaration.generateBluetoothServerFile(options)
        }
        val serviceDeclarations = resolver.getSymbolsWithAnnotation(BluetoothService::class.java.name).filterIsInstance<KSClassDeclaration>().filter {
            pass.owns(it) && it.parentDeclaration == null && !options.isFromExternalSource(it)
        }.distinctBy { it.qualifiedName?.asString() }
        serviceDeclarations.forEach { serviceDeclaration ->
            serviceDeclaration.generateBluetoothServiceFile(serviceDeclaration.getAnnotationsByType(BluetoothService::class).first(), options)
        }
        if (options.generateNames && options.generateApi) {
            resolver.getSymbolsWithAnnotation(BluetoothService::class.java.name).filterIsInstance<KSClassDeclaration>().filter {
                pass.owns(it) && !options.isFromExternalSource(it)
            }.distinctBy { it.qualifiedName?.asString() }.forEach { serviceDeclaration ->
                serviceDeclaration.generateBluetoothNamesFile(serviceDeclaration.getAnnotationsByType(BluetoothService::class).first(), options)
            }
        }
        val characteristicDeclarations = resolver.getSymbolsWithAnnotation(BluetoothCharacteristic::class.java.name).filterIsInstance<KSClassDeclaration>().filter {
            pass.owns(it) && it.parentDeclaration == null && !options.isFromExternalSource(it)
        }.distinctBy { it.qualifiedName?.asString() }
        characteristicDeclarations.forEach { characteristicDeclaration ->
            characteristicDeclaration.generateBluetoothCharacteristicFile(characteristicDeclaration.getAnnotationsByType(BluetoothCharacteristic::class).first(), options)
        }
        val descriptorDeclarations = resolver.getSymbolsWithAnnotation(BluetoothDescriptor::class.java.name).filterIsInstance<KSClassDeclaration>().filter {
            pass.owns(it) && it.parentDeclaration == null && !options.isFromExternalSource(it)
        }.distinctBy { it.qualifiedName?.asString() }
        descriptorDeclarations.forEach { descriptorDeclaration ->
            descriptorDeclaration.generateBluetoothDescriptorFile(descriptorDeclaration.getAnnotationsByType(BluetoothDescriptor::class).first(), options)
        }
        // Reports a @LayoutAs on a property that is not an attribute's value, which no builder reads.
        resolver.getSymbolsWithAnnotation(LayoutAs::class.java.name).filterIsInstance<KSPropertyDeclaration>().filter { property ->
            pass.owns(property) && (property.parentDeclaration as? KSClassDeclaration)?.let(options::isFromExternalSource) != true
        }.forEach { it.attributeValue(options) }
        return emptyList()
    }

    private fun KSClassDeclaration.generateBluetoothClientFile(options: Options) {
        val prefix = if (!options.generateApi) options.implementationFilePrefix else ""
        val clientClass = ClassName(NameHelper.filePackage(this, options), clientName(prefix = prefix))
        FileSpec.builder(clientClass).generate(
            GenerationType.Side.CLIENT,
            BluetoothClientBuilder(this, options, logger),
            options,
        )
    }

    private fun KSClassDeclaration.generateBluetoothServerFile(options: Options) {
        val prefix = if (!options.generateApi) options.implementationFilePrefix else ""
        val serverClass = ClassName(NameHelper.filePackage(this, options), serverName(prefix = prefix))
        FileSpec.builder(serverClass).generate(
            GenerationType.Side.SERVER,
            BluetoothServerBuilder(this, options, logger),
            options,
        )
    }

    private fun KSClassDeclaration.generateBluetoothServiceFile(service: BluetoothService, options: Options) {
        val remoteServiceClass = ClassName(NameHelper.filePackage(this, options), clientName(prefix = "Remote", postFix = ""))
        FileSpec.builder(remoteServiceClass).generate(
            GenerationType.Side.CLIENT,
            BluetoothRemoteServiceBuilder(this, service, options, logger),
            options,
        )
        val localServiceClass = ClassName(NameHelper.filePackage(this, options), serverName(prefix = "Local", postFix = ""))
        FileSpec.builder(localServiceClass).generate(
            GenerationType.Side.SERVER,
            BluetoothLocalServiceBuilder(this, service, options, logger),
            options,
        )
    }

    private fun KSClassDeclaration.generateBluetoothNamesFile(service: BluetoothService, options: Options) {
        val builder = BluetoothNamesBuilder(this, service, options)
        FileSpec.builder(builder.className)
            .addType(builder.generate())
            .generate(listOfNotNull(containingFile))
    }

    private fun KSClassDeclaration.generateBluetoothCharacteristicFile(characteristic: BluetoothCharacteristic, options: Options) {
        BluetoothResultTypeBuilder.fromClassDeclaration(this, options, logger)?.let { resultTypeBuilder ->
            if (resultTypeBuilder.hasCustomResult && options.generateApi) {
                FileSpec.builder(resultTypeBuilder.responseClassName)
                    .apply {
                        resultTypeBuilder.generateType()?.let {
                            addType(it)
                        }
                    }
                    .generate()
            }
        }
        val remoteCharacteristicClass = ClassName(NameHelper.filePackage(this, options), clientName(prefix = "Remote", postFix = ""))
        FileSpec.builder(remoteCharacteristicClass).generate(
            GenerationType.Side.CLIENT,
            BluetoothRemoteCharacteristicBuilder(this, characteristic, options, logger),
            options,
        )
        val localCharacteristicClass = ClassName(NameHelper.filePackage(this, options), serverName(prefix = "Local", postFix = ""))
        FileSpec.builder(localCharacteristicClass).generate(
            GenerationType.Side.SERVER,
            BluetoothLocalCharacteristicBuilder(this, characteristic, options, logger),
            options,
        )
    }

    private fun KSClassDeclaration.generateBluetoothDescriptorFile(descriptor: BluetoothDescriptor, options: Options) {
        BluetoothResultTypeBuilder.fromClassDeclaration(this, options, logger)?.let { resultTypeBuilder ->
            if (resultTypeBuilder.hasCustomResult && options.generateApi) {
                FileSpec.builder(resultTypeBuilder.responseClassName)
                    .apply {
                        resultTypeBuilder.generateType()?.let {
                            addType(it)
                        }
                    }
                    .generate()
            }
        }
        val remoteDescriptorClass = ClassName(NameHelper.filePackage(this, options), clientName(prefix = "Remote", postFix = ""))
        FileSpec.builder(remoteDescriptorClass).generate(
            GenerationType.Side.CLIENT,
            BluetoothRemoteDescriptorBuilder(this, descriptor, options, logger),
            options,
        )
        val localDescriptorClass = ClassName(NameHelper.filePackage(this, options), serverName(prefix = "Local", postFix = ""))
        FileSpec.builder(localDescriptorClass).generate(
            GenerationType.Side.SERVER,
            BluetoothLocalDescriptorBuilder(this, descriptor, options, logger),
            options,
        )
    }

    private fun FileSpec.Builder.generate(side: GenerationType.Side, builder: AbstractBluetoothClassBuilder, options: Options) {
        val sourceFiles = listOfNotNull(builder.declaration.containingFile)
        val typesToAdd = when (side) {
            GenerationType.Side.CLIENT -> {
                listOfNotNull(
                    GenerationType.CLIENT_API.takeIf { options.generateApi },
                    GenerationType.CLIENT_BLUETOOTH.takeIf { options.generateBluetoothImplementation },
                    GenerationType.CLIENT_SIMULATOR.takeIf { options.generateSimulatorImplementation },
                    GenerationType.CLIENT_MOCK.takeIf { options.generateMockImplementation },
                ).takeIf { options.generateClient }
            }

            GenerationType.Side.SERVER -> {
                listOfNotNull(
                    GenerationType.SERVER_API.takeIf { options.generateApi },
                    GenerationType.SERVER_BLUETOOTH.takeIf { options.generateBluetoothImplementation },
                    GenerationType.SERVER_SIMULATOR.takeIf { options.generateSimulatorImplementation },
                    GenerationType.SERVER_MOCK.takeIf { options.generateMockImplementation },
                ).takeIf { options.generateServer }
            }
        }
        typesToAdd?.let {
            addTypes(
                typesToAdd.map { generationType ->
                    builder.generate(generationType)
                },
            )
            typesToAdd.forEach { generationType ->
                builder.generateExtensionFactories(generationType).forEach { addFunction(it) }
                builder.generateTopLevelFunctions(generationType).forEach { addFunction(it) }
            }
            generate(sourceFiles)
        }
    }

    private fun FileSpec.Builder.generate(sourceFiles: List<com.google.devtools.ksp.symbol.KSFile> = emptyList()) = apply {
        // aggregating = true: the output can depend on symbols across multiple files (needed for
        // annotationSource() modules that pull in declarations from external paths). KSP still
        // tracks the listed source files for cleanup — when they are removed or modified the old
        // output is deleted before the processor re-runs. This avoids the FileAlreadyExistsException
        // that arises with ALL_FILES when multiple annotated interfaces share a service UUID:
        // ALL_FILES marks every output dirty on any source change, so both services try to write
        // their file in the same processor run while the other's stale file still exists.
        val dependencies = if (sourceFiles.isEmpty()) {
            Dependencies.ALL_FILES
        } else {
            Dependencies(aggregating = true, *sourceFiles.toTypedArray())
        }
        indent("    ").build().writeTo(codeGenerator, dependencies)
    }

    private fun KSClassDeclaration.clientName(prefix: String = "", postFix: String = "Client") =
        getAnnotationsByType(BluetoothClientName::class).firstOrNull()?.name ?: "$prefix${simpleName.asString()}$postFix"
    private fun KSClassDeclaration.serverName(prefix: String = "", postFix: String = "Server") =
        getAnnotationsByType(BluetoothServerName::class).firstOrNull()?.name ?: "$prefix${simpleName.asString()}$postFix"
}

class BluetoothSymbolProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor = BluetoothSymbolProcessor(environment)
}
