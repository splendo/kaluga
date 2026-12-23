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

import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSPropertyDeclaration
import com.splendo.kaluga.bluetooth.ksp.helpers.ACTUAL
import com.splendo.kaluga.bluetooth.ksp.helpers.AS
import com.splendo.kaluga.bluetooth.ksp.helpers.AttributeValue
import com.splendo.kaluga.bluetooth.ksp.helpers.DROP
import com.splendo.kaluga.bluetooth.ksp.helpers.INVALID_DATA
import com.splendo.kaluga.bluetooth.ksp.helpers.attributeValue
import com.splendo.kaluga.bluetooth.ksp.helpers.ERROR
import com.splendo.kaluga.bluetooth.ksp.helpers.FAILURE
import com.splendo.kaluga.bluetooth.ksp.helpers.IS
import com.splendo.kaluga.bluetooth.ksp.helpers.OR_NULL
import com.splendo.kaluga.bluetooth.ksp.helpers.THIS
import com.splendo.kaluga.bluetooth.ksp.helpers.NameHelper
import com.splendo.kaluga.bluetooth.ksp.helpers.OFFSET
import com.splendo.kaluga.bluetooth.ksp.helpers.READ
import com.splendo.kaluga.bluetooth.ksp.helpers.RESPONSE
import com.splendo.kaluga.bluetooth.ksp.helpers.RETURN
import com.splendo.kaluga.bluetooth.ksp.helpers.References
import com.splendo.kaluga.bluetooth.ksp.helpers.SUCCESS
import com.splendo.kaluga.bluetooth.ksp.helpers.TO_BYTE_ARRAY
import com.splendo.kaluga.bluetooth.ksp.helpers.VAL
import com.splendo.kaluga.bluetooth.ksp.helpers.VALUE
import com.splendo.kaluga.bluetooth.ksp.helpers.WHEN
import com.splendo.kaluga.bluetooth.ksp.helpers.isReadable
import com.squareup.kotlinpoet.BYTE_ARRAY
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier
import com.squareup.kotlinpoet.ParameterizedTypeName.Companion.parameterizedBy
import com.squareup.kotlinpoet.PropertySpec
import com.squareup.kotlinpoet.TypeSpec

internal class BluetoothResultTypeBuilder(
    val classDeclaration: KSClassDeclaration,
    val propertyDeclaration: KSPropertyDeclaration,
    val options: Options,
    private val logger: KSPLogger,
) {

    companion object {
        fun fromClassDeclaration(declaration: KSClassDeclaration, options: Options, logger: KSPLogger): BluetoothResultTypeBuilder? =
            declaration.declarations.filterIsInstance<KSPropertyDeclaration>().firstOrNull { it.isReadable }?.let {
                BluetoothResultTypeBuilder(declaration, it, options, logger)
            }
    }

    private val value = propertyDeclaration.attributeValue(options)

    internal val hasCustomResult = value != AttributeValue.Bytes

    /** Whether bytes the device sends that do not hold the value are a response of their own rather than thrown. */
    private val isSafelyDecoded = value.isSafelyDecoded

    /**
     * The response holding the bytes the device sent for a value they do not hold, and the [SerializationException]
     * rejecting them.
     */
    private fun invalidDataType(): TypeSpec = TypeSpec.classBuilder(INVALID_DATA)
        .superclass(responseClassName)
        .addModifiers(KModifier.DATA)
        .primaryConstructor(
            FunSpec.constructorBuilder()
                .addParameter(ACTUAL, BYTE_ARRAY)
                .addParameter(ERROR, References.KotlinX.Serialization.serializationException)
                .build(),
        )
        .addProperty(PropertySpec.builder(ACTUAL, BYTE_ARRAY).initializer(ACTUAL).build())
        .addProperty(PropertySpec.builder(ERROR, References.KotlinX.Serialization.serializationException).initializer(ERROR).build())
        .build()

    val responseClassName: ClassName get() = if (hasCustomResult) {
        val className = NameHelper.nameFor(classDeclaration, if (options.generateClient) GenerationType.CLIENT_API else GenerationType.SERVER_API, options)
        ClassName(className.packageName, className.simpleNames.dropLast(1) + "${classDeclaration.simpleName.asString()}ReadResponse")
    } else {
        References.Bluetooth.readResponse
    }

    fun generateType() = if (hasCustomResult) {
        val valueType = value.typeName
        val successClassName = responseClassName.nestedClass(SUCCESS)
        TypeSpec.classBuilder(responseClassName)
            .addModifiers(KModifier.SEALED)
            .addType(
                TypeSpec.classBuilder(SUCCESS)
                    .superclass(responseClassName)
                    .addModifiers(KModifier.DATA)
                    .primaryConstructor(
                        FunSpec.constructorBuilder()
                            .addParameter(RESPONSE, valueType)
                            .build(),
                    )
                    .addProperty(
                        PropertySpec.builder(RESPONSE, valueType)
                            .initializer(RESPONSE)
                            .build(),
                    )
                    .build(),
            )
            .addType(
                TypeSpec.classBuilder(FAILURE)
                    .superclass(responseClassName)
                    .addModifiers(KModifier.DATA)
                    .primaryConstructor(
                        FunSpec.constructorBuilder()
                            .addParameter(ERROR, References.Bluetooth.readError)
                            .build(),
                    )
                    .addProperty(
                        PropertySpec.builder(ERROR, References.Bluetooth.readError)
                            .initializer(ERROR)
                            .build(),
                    )
                    .build(),
            )
            .apply { if (isSafelyDecoded) addType(invalidDataType()) }
            // Convenience: unwrap or throw / unwrap or null
            .addProperty(
                PropertySpec.builder(VALUE, valueType)
                    .getter(
                        FunSpec.getterBuilder()
                            .beginControlFlow("$RETURN $WHEN ($THIS)")
                            .addStatement("$IS %T -> $RESPONSE", successClassName)
                            .addStatement(
                                "$IS %T -> throw %T(\"Read failed: \$$ERROR\")",
                                responseClassName.nestedClass(FAILURE),
                                ClassName("kotlin", "IllegalStateException"),
                            )
                            .apply {
                                if (isSafelyDecoded) {
                                    addStatement(
                                        "$IS %T -> throw $ERROR",
                                        responseClassName.nestedClass(INVALID_DATA),
                                    )
                                }
                            }
                            .endControlFlow()
                            .build(),
                    )
                    .build(),
            )
            .addProperty(
                PropertySpec.builder("$VALUE$OR_NULL", valueType.copy(nullable = true))
                    .getter(
                        FunSpec.getterBuilder()
                            .addStatement("$RETURN ($THIS $AS? %T)?.$RESPONSE", successClassName)
                            .build(),
                    )
                    .build(),
            )
            .build()
    } else {
        null
    }

    fun generateBluetoothResult(funSpec: FunSpec.Builder, attributeName: String) = if (hasCustomResult) {
        val readResult = "readResult"
        funSpec.addCode(
            CodeBlock.builder()
                .beginControlFlow("$RETURN $WHEN ($VAL $readResult = $attributeName.$READ())")
                .beginControlFlow("$IS %T ->", References.Bluetooth.readSuccess)
                .add(decodedSuccess(CodeBlock.of("$readResult.$VALUE")))
                .endControlFlow()
                .beginControlFlow("$IS %T ->", References.Bluetooth.readError)
                .addStatement("%T.$FAILURE($readResult)", responseClassName)
                .endControlFlow()
                .endControlFlow()
                .build(),
        )
    } else {
        funSpec.addStatement("$RETURN $attributeName.$READ()")
    }

    /** The response the [bytes] read hold: decoded straight into a [SUCCESS], or, when safely decoded, each case of the result. */
    private fun decodedSuccess(bytes: CodeBlock): CodeBlock = if (isSafelyDecoded) {
        val decoded = "decoded"
        CodeBlock.builder()
            .beginControlFlow("$WHEN ($VAL $decoded = %L)", value.decode(bytes))
            .addStatement(
                "$IS %T -> %T.$SUCCESS($decoded.$VALUE)",
                References.Bluetooth.Serialization.bytesResultValid.parameterizedBy(value.typeName),
                responseClassName,
            )
            .addStatement(
                "$IS %T -> %T.$INVALID_DATA($decoded.$ACTUAL, $decoded.$ERROR)",
                References.Bluetooth.Serialization.bytesResultInvalid.parameterizedBy(value.typeName),
                responseClassName,
            )
            .endControlFlow()
            .build()
    } else {
        CodeBlock.of("%T.$SUCCESS(%L)\n", responseClassName, value.decode(bytes))
    }

    fun parseBluetoothResult(addReadStatement: CodeBlock) = if (hasCustomResult) {
        CodeBlock.builder()
            .beginControlFlow("$WHEN ($VAL $RESPONSE = %L)) {", addReadStatement)
            .beginControlFlow("$IS %T.$SUCCESS -> {", responseClassName)
            .addStatement("%T(%L)", References.Bluetooth.readSuccess, value.encode(CodeBlock.of("$RESPONSE.$RESPONSE"), OFFSET))
            .endControlFlow()
            .beginControlFlow("$IS %T.$FAILURE -> {", responseClassName)
            .addStatement("$RESPONSE.$ERROR")
            .endControlFlow()
            // A server holding bytes it cannot decode can only serve them as they are.
            .apply {
                if (isSafelyDecoded) {
                    beginControlFlow("$IS %T.$INVALID_DATA -> {", responseClassName)
                    addStatement("%T($RESPONSE.$ACTUAL.$DROP($OFFSET).$TO_BYTE_ARRAY())", References.Bluetooth.readSuccess)
                    endControlFlow()
                }
            }
            .endControlFlow()
            .build()
    } else {
        CodeBlock.builder()
            .addStatement("%L, $OFFSET)", addReadStatement)
            .build()
    }
}
