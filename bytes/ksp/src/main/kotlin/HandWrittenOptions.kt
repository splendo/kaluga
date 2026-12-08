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
import com.google.devtools.ksp.symbol.KSNode
import com.google.devtools.ksp.symbol.KSPropertyDeclaration
import com.google.devtools.ksp.symbol.Modifier
import com.splendo.kaluga.bytes.ByteOrder
import com.splendo.kaluga.bytes.annotations.Discriminator
import com.splendo.kaluga.bytes.annotations.Fallback
import com.splendo.kaluga.bytes.annotations.SerializedByteValue

/**
 * An option of a sealed type written by hand: an object written as its `@SerializedByteValue`, or the `@Fallback`
 * class holding nothing but the [discriminator] it was read for. A sealed `@BytesLayout` holds such options beside its
 * sub-layouts and serializes them through twins in its DATA; a [HandRolledSealed] type consists of them alone and is
 * serialized by kotlinx as it is.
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

/**
 * A hand-rolled sealed type a layout holds: `@Serializable` and no `@BytesLayout`, consisting of [HandWrittenOption]s
 * alone, one of them the fallback. kotlinx serializes it as the type it is, so nothing is generated for it, and
 * [com.splendo.kaluga.bytes.layout.TypeLayout.Sealed.asOpenEnumeration] recognizes its compiled form.
 *
 * The [options] are in the order kotlinx lists sealed subtypes, by their qualified name.
 */
internal class HandRolledSealed(val declaration: KSClassDeclaration, val options: List<HandWrittenOption>) {

    companion object {

        /**
         * Reads [declaration], a sealed class or interface that is no layout, as a hand-rolled sealed type, or says on
         * [origin] why it is none: a sealed type a layout holds is either a `@BytesLayout` or such a type.
         */
        fun of(declaration: KSClassDeclaration, types: TypeExpander, origin: KSNode): HandRolledSealed {
            val name = declaration.qualifiedName?.asString()
            fun refuse(reason: String): Nothing = throw LayoutDeclarationException(
                "$name is sealed but not a @BytesLayout, nor an open enumeration: $reason. A layout holds a sealed type as a @BytesLayout, or as an open " +
                    "enumeration of @Serializable objects with a @SerializedByteValue each and one @Fallback class holding nothing but its @Discriminator",
                origin,
            )
            val options = declaration.getSealedSubclasses().sortedBy { it.qualifiedName!!.asString() }.toList().map { subtype ->
                if (subtype.annotations.none { it.qualifiedName() == ShapeBuilder.SERIALIZABLE }) refuse("${subtype.qualifiedName?.asString()} is not @Serializable")
                try {
                    HandWrittenOption.read(subtype, types)
                } catch (e: HandWrittenOption.Refused) {
                    refuse(e.reason)
                }
            }
            val fallbacks = options.count { it.isFallback }
            if (fallbacks != 1) refuse(if (fallbacks == 0) "it has no @Fallback" else "it has more than one @Fallback")
            if (options.none { !it.isFallback }) refuse("it has no objects")
            return HandRolledSealed(declaration, options)
        }

        /** Whether [declaration] is a sealed class or interface. */
        fun isSealed(declaration: KSClassDeclaration): Boolean = Modifier.SEALED in declaration.modifiers &&
            (declaration.classKind == ClassKind.INTERFACE || declaration.classKind == ClassKind.CLASS)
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
