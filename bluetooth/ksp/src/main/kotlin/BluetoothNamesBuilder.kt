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
import com.google.devtools.ksp.isAnnotationPresent
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSDeclaration
import com.google.devtools.ksp.symbol.KSPropertyDeclaration
import com.splendo.kaluga.bluetooth.annotations.BluetoothCharacteristic
import com.splendo.kaluga.bluetooth.annotations.BluetoothDescriptor
import com.splendo.kaluga.bluetooth.annotations.BluetoothService
import com.splendo.kaluga.bluetooth.ksp.helpers.NameHelper
import com.splendo.kaluga.bluetooth.ksp.helpers.References
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.TypeSpec

/**
 * Builds the `<Service>Names` object of a `@BluetoothService`: its [com.splendo.kaluga.bluetooth.ServiceNames], naming the
 * service after its interface and each characteristic and descriptor after the property declaring it.
 */
internal class BluetoothNamesBuilder(private val declaration: KSClassDeclaration, private val service: BluetoothService, options: Options) {

    val className: ClassName = ClassName(
        NameHelper.filePackage(declaration, options),
        generateSequence<KSDeclaration>(declaration) { it.parentDeclaration }.toList().asReversed().joinToString(separator = "") { it.simpleName.asString() } + "Names",
    )

    fun generate(): TypeSpec = TypeSpec.objectBuilder(className)
        .addKdoc("The names of the attributes of `%L`.", declaration.simpleName.asString())
        .superclass(References.Bluetooth.serviceNames)
        .addSuperclassConstructorParameter(
            CodeBlock.builder()
                .add("\n⇥%M(%S),\n", References.Bluetooth.uuidFrom, service.uuid)
                .add("%S,\n", declaration.simpleName.asString())
                .apply {
                    declaration.attributeProperties<BluetoothCharacteristic>().forEach { (property, characteristicDeclaration) ->
                        add("%L,\n", characteristicNames(property, characteristicDeclaration))
                    }
                }
                .add("⇤")
                .build(),
        )
        .build()

    private fun characteristicNames(property: KSPropertyDeclaration, characteristicDeclaration: KSClassDeclaration): CodeBlock {
        val characteristic = characteristicDeclaration.getAnnotationsByType(BluetoothCharacteristic::class).first()
        val descriptors = characteristicDeclaration.attributeProperties<BluetoothDescriptor>().map { (descriptorProperty, descriptorDeclaration) ->
            val descriptor = descriptorDeclaration.getAnnotationsByType(BluetoothDescriptor::class).first()
            CodeBlock.of("%T(%M(%S), %S)", References.Bluetooth.descriptorNames, References.Bluetooth.uuidFrom, descriptor.uuid, descriptorProperty.simpleName.asString())
        }.toList()
        return CodeBlock.builder()
            .add("%T(%M(%S), %S", References.Bluetooth.characteristicNames, References.Bluetooth.uuidFrom, characteristic.uuid, property.simpleName.asString())
            .apply { descriptors.forEach { add(", %L", it) } }
            .add(")")
            .build()
    }

    /** The properties of this declaration typed by a declaration annotated with [Annotation], paired with that declaration. */
    private inline fun <reified Annotation : kotlin.Annotation> KSClassDeclaration.attributeProperties(): Sequence<Pair<KSPropertyDeclaration, KSClassDeclaration>> =
        declarations.filterIsInstance<KSPropertyDeclaration>().mapNotNull { property ->
            (property.type.resolve().declaration as? KSClassDeclaration)
                ?.takeIf { it.isAnnotationPresent(Annotation::class) }
                ?.let { property to it }
        }
}
