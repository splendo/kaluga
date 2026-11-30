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

package com.splendo.kaluga.bytes.ksp

import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSPropertyDeclaration
import com.splendo.kaluga.bytes.ByteOrder
import com.splendo.kaluga.bytes.annotations.Discriminator
import com.splendo.kaluga.bytes.annotations.Fallback
import com.splendo.kaluga.bytes.annotations.SerializedByteValue

/**
 * An option of a sealed type written by hand: an object written as its `@SerializedByteValue`, or the `@Fallback`
 * class holding nothing but the [discriminator] it was read for. A sealed `@BytesLayout` holds such options beside its
 * sub-layouts and serializes them through twins in its DATA.
 * @property serialName the option's `@SerialName`, else its qualified name.
 */
internal class HandWrittenOption private constructor(val declaration: KSClassDeclaration, val serialName: String, val discriminator: LayoutProperty?) {

    val isFallback: Boolean get() = discriminator != null

    /** Why a subtype is no option, which the sealed type it belongs to reports in its own words. */
    class Refused(val reason: String) : Exception(reason)

    companion object {

        /** Reads [declaration] as an option, throwing [Refused] for one that is none. */
        fun read(declaration: KSClassDeclaration, types: TypeExpander): HandWrittenOption {
            val name = declaration.qualifiedName?.asString() ?: declaration.simpleName.asString()
            val serialName = declaration.annotations.serialNameOverride() ?: name
            val annotations = declaration.annotations.mapNotNull { it.qualifiedName() }.toSet()
            return when {
                Fallback::class.qualifiedName in annotations -> {
                    val parameter = declaration.primaryConstructor?.parameters?.singleOrNull()
                    val properties = declaration.declarations.filterIsInstance<KSPropertyDeclaration>().filter { it.extensionReceiver == null }.toList()
                    val property = properties.singleOrNull()?.takeIf { declaration.classKind == ClassKind.CLASS && it.simpleName == parameter?.name }
                        ?: throw Refused("the @Fallback $name holds more than its @Discriminator property")
                    val discriminator = LayoutProperty(property, types.expand(property.asMemberOf(declaration.asType(emptyList()))), parameter)
                    if (discriminator.annotations.none { it.qualifiedName() == Discriminator::class.qualifiedName }) {
                        throw Refused("the property of the @Fallback $name is not its @Discriminator")
                    }
                    HandWrittenOption(declaration, serialName, discriminator)
                }

                declaration.classKind != ClassKind.OBJECT -> throw Refused("$name is neither an object nor the @Fallback")

                SerializedByteValue::class.qualifiedName !in annotations -> throw Refused("$name has no @SerializedByteValue")

                else -> HandWrittenOption(declaration, serialName, null)
            }
        }
    }
}

/** The integer [this] discriminator spells read in [order], sign-extended when [signed]. */
internal fun ByteArray.discriminatorValue(order: ByteOrder, signed: Boolean): Long {
    val bytes = if (order == ByteOrder.LEAST_SIGNIFICANT_FIRST) reversedArray() else this
    val value = bytes.fold(0L) { acc, byte -> (acc shl 8) or (byte.toLong() and 0xFF) }
    if (!signed || size >= Long.SIZE_BYTES) return value
    val shift = Long.SIZE_BITS - size * Byte.SIZE_BITS
    return (value shl shift) shr shift
}
