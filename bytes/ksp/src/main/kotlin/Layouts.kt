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

import com.google.devtools.ksp.getVisibility
import com.google.devtools.ksp.isAbstract
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotation
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSNode
import com.google.devtools.ksp.symbol.KSPropertyDeclaration
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.symbol.KSValueParameter
import com.google.devtools.ksp.symbol.Modifier
import com.google.devtools.ksp.symbol.Visibility
import com.splendo.kaluga.bytes.annotations.BytesLayout
import com.splendo.kaluga.bytes.annotations.Generate
import com.splendo.kaluga.bytes.annotations.ReadOnlySetters
import com.splendo.kaluga.bytes.annotations.SizePolymorphic
import com.splendo.kaluga.bytes.annotations.Signed
import com.splendo.kaluga.bytes.layout.TypeKind
import com.squareup.kotlinpoet.ClassName

/** A declaration the processor cannot turn into a layout, reported as a KSP error on [node]. */
internal class LayoutDeclarationException(message: String, val node: KSNode?) : Exception(message)

/**
 * A `@BytesLayout` interface and what its DATA implementation looks like.
 *
 * A non-sealed layout becomes a data class (a data object when it has no properties); a sealed one becomes a sealed
 * interface that the data classes of its sub-layouts implement next to their own interface. That sealed interface
 * deliberately does not extend the layout interface, so the user's sealed hierarchy keeps exactly the subtypes the
 * user declared and a `when` over it stays exhaustive.
 *
 * A foreign layout ([isForeign]) is compiled into another module: this one only reads it to lay out and view the
 * layouts that hold it, and [generate] says what that module generated for it.
 */
internal class Layout(
    val declaration: KSClassDeclaration,
    val generate: Set<Generate>,
    private val types: TypeExpander,
    val isForeign: Boolean = false,
    val option: HandWrittenOption? = null,
) {

    val qualifiedName: String = declaration.qualifiedName!!.asString()

    /** The serial name DATA writes it under: a layout's qualified name, or a hand-written [option]'s own. */
    val serialName: String get() = option?.serialName ?: qualifiedName

    val interfaceClassName: ClassName = ClassName(declaration.packageName.asString(), declaration.nestedSimpleNames())

    /**
     * Nested interfaces flatten into one top-level name, since generated declarations cannot be added to the user's scopes.
     * A hand-written [option] is serialized as its internal twin of that name, which implements only the sealed DATA
     * interface, so DATA keeps one closed set of serializable classes.
     */
    val dataClassName: ClassName =
        ClassName(declaration.packageName.asString(), declaration.nestedSimpleNames().joinToString("") + if (option == null) "Data" else "Twin")

    /** The zero-copy frame value class of a sealed layout, flattened like [dataClassName]. */
    val frameClassName: ClassName = ClassName(declaration.packageName.asString(), declaration.nestedSimpleNames().joinToString("") + "Frame")

    /** The read-only zero-copy VIEW value class, flattened like [dataClassName]. */
    val viewClassName: ClassName = ClassName(declaration.packageName.asString(), declaration.nestedSimpleNames().joinToString("") + "View")

    /** The VIEW value class that writes in place, flattened like [dataClassName]. */
    val mutableViewClassName: ClassName = ClassName(declaration.packageName.asString(), "Mutable" + declaration.nestedSimpleNames().joinToString("") + "View")

    /** What the read-only view does with a property declared `var`, as [BytesLayout.readOnlySetters] says. */
    val readOnlySetters: ReadOnlySetters by lazy {
        declaration.annotations.firstOrNull { it.annotationType.resolve().declaration.qualifiedName?.asString() == BytesLayout::class.qualifiedName }
            ?.arguments?.find { it.name?.asString() == "readOnlySetters" }?.value
            ?.let { (it as? KSType)?.declaration?.simpleName?.asString() ?: (it as? KSClassDeclaration)?.simpleName?.asString() }
            ?.let(ReadOnlySetters::valueOf)
            ?: ReadOnlySetters.REJECT
    }

    val isSealed: Boolean = Modifier.SEALED in declaration.modifiers

    val isInternal: Boolean get() = declaration.getVisibility() == Visibility.INTERNAL || declaration.parentDeclarations().any { it.getVisibility() == Visibility.INTERNAL }

    /** Whether a hand-written [option] is among the [sealedLeaves], whose values DATA and the views map to and from its twin. */
    val hasHandWrittenLeaves: Boolean get() = sealedLeaves.any { it.option != null }

    /** The sealed layout this layout is a direct subtype of, resolved by [LayoutIndex]. */
    var sealedParent: Layout? = null
        internal set

    /** Direct sealed subtypes, ordered by [dataClassName] as the kotlinx plugin enumerates sealed inheritors. */
    var sealedChildren: List<Layout> = emptyList()
        internal set

    val sealedRoot: Layout get() = sealedParent?.sealedRoot ?: this

    /** The non-sealed layouts reachable through [sealedChildren], in the order the kotlinx sealed serializer lists them. */
    val sealedLeaves: List<Layout> get() = sealedChildren.flatMap { if (it.isSealed) it.sealedLeaves else listOf(it) }

    val properties: List<LayoutProperty> by lazy { collectProperties() }

    /** The KDoc of the interface, without its comment markers. */
    val doc: String? get() = declaration.docString?.normalizedDoc()

    private fun collectProperties(): List<LayoutProperty> {
        option?.let { return listOfNotNull(it.discriminator) }
        if (declaration.typeParameters.isNotEmpty()) {
            throw LayoutDeclarationException("@BytesLayout interface $qualifiedName cannot be generic; declare a concrete sub-interface instead", declaration)
        }
        // Supertype properties first, in supertype declaration order, then the interface's own; an override keeps the
        // position of the property it overrides but its own annotations and type. This is also the element order of
        // the generated data class, since kotlinx lists a class's elements in primary constructor order.
        val byName = LinkedHashMap<String, KSPropertyDeclaration>()
        fun collect(classDeclaration: KSClassDeclaration) {
            classDeclaration.superTypes.forEach { superType ->
                val superDeclaration = superType.resolve().declaration as? KSClassDeclaration
                if (superDeclaration != null && superDeclaration.classKind == ClassKind.INTERFACE) collect(superDeclaration)
            }
            classDeclaration.declarations.filterIsInstance<KSPropertyDeclaration>().forEach { byName[it.simpleName.asString()] = it }
        }
        collect(declaration)
        val type = declaration.asType(emptyList())
        return byName.values.filter { it.isAbstract() }.map { property ->
            if (property.extensionReceiver != null) {
                throw LayoutDeclarationException("Extension property ${property.simpleName.asString()} cannot be part of a @BytesLayout", property)
            }
            if (property.simpleName.asString() == "Companion") {
                throw LayoutDeclarationException("A @BytesLayout property cannot be named Companion, the name of the generated DATA class's companion object", property)
            }
            LayoutProperty(property, types.expand(property.asMemberOf(type)))
        }
    }

    override fun toString(): String = qualifiedName
}

/**
 * A property of a layout, with the type aliases in its [type] expanded. Of a constructor property, the annotations
 * KSP reports on its [parameter] count as its own.
 */
internal class LayoutProperty(val declaration: KSPropertyDeclaration, val type: KSType, private val parameter: KSValueParameter? = null) {
    val name: String = declaration.simpleName.asString()
    val isMutable: Boolean = declaration.isMutable
    val annotations: Sequence<KSAnnotation> get() = declaration.annotations + parameter?.annotations.orEmpty()

    /** The element name kotlinx uses: an explicit `@SerialName`, else the property name. */
    val serialName: String get() = declaration.annotations.serialNameOverride() ?: name

    /** The KDoc of the property, without its comment markers. */
    val doc: String? get() = declaration.docString?.normalizedDoc()

    /** The interface declaring the property: the layout itself, or the super-interface it is inherited from. */
    val declaredIn: KSClassDeclaration? get() = declaration.parentDeclaration as? KSClassDeclaration

    /** Whether the property is `@Signed`: its bytes are numbers rather than octets. */
    val isSigned: Boolean get() = annotations.any { it.qualifiedName() == Signed::class.qualifiedName }
}

// KSP hands a doc string over with its markers and line prefixes as written, which vary with the author's style.
internal fun String.normalizedDoc(): String? = removePrefix("/**").removeSuffix("*/").lines()
    .map { it.trim().removePrefix("*").trimStart() }
    .dropWhile { it.isEmpty() }
    .dropLastWhile { it.isEmpty() }
    .joinToString("\n")
    .takeIf { it.isNotEmpty() }

/** All layouts of this compilation, keyed by qualified name, with their sealed relations resolved. */
internal class LayoutIndex(layouts: List<Layout>, val types: TypeExpander) {

    private val byName = layouts.associateBy { it.qualifiedName }

    val all: Collection<Layout> get() = byName.values

    operator fun get(declaration: KSClassDeclaration): Layout? = declaration.qualifiedName?.asString()?.let(byName::get)

    init {
        layouts.forEach { layout ->
            val sealedParents = layout.declaration.superTypes
                .mapNotNull { it.resolve().declaration as? KSClassDeclaration }
                .filter { Modifier.SEALED in it.modifiers }
                .toList()
            if (sealedParents.size > 1) {
                throw LayoutDeclarationException("@BytesLayout ${layout.qualifiedName} can extend at most one sealed interface", layout.declaration)
            }
            layout.sealedParent = sealedParents.firstOrNull()?.let { parent ->
                // Taking a plain sealed parent as a mere grouping would turn a forgotten @BytesLayout into a layout
                // encoded without its discriminator.
                val parentName = parent.qualifiedName?.asString()
                this[parent] ?: throw LayoutDeclarationException(
                    "@BytesLayout ${layout.qualifiedName} extends sealed $parentName, which is not a @BytesLayout. A layout's sealed super-interface is the " +
                        "layout it is dispatched from by discriminator or size: annotate $parentName with @BytesLayout, or, to only group layouts, " +
                        "make it an interface that is not sealed",
                    layout.declaration,
                )
            }
        }
        layouts.filter { it.isSealed }.forEach { layout ->
            layout.sealedChildren = layout.declaration.getSealedSubclasses().map { subclass ->
                this[subclass]?.takeIf { subclass.classKind == ClassKind.INTERFACE } ?: handWritten(layout, subclass)
            }.sortedBy { it.dataClassName.canonicalName }.toList()
        }
    }

    /** The hand-written option [subclass] of [parent], see [HandWrittenOption]. */
    private fun handWritten(parent: Layout, subclass: KSClassDeclaration): Layout {
        val name = subclass.qualifiedName?.asString()
        val option = try {
            HandWrittenOption.read(subclass, types)
        } catch (e: HandWrittenOption.Refused) {
            throw LayoutDeclarationException(
                "$name is a subtype of sealed @BytesLayout ${parent.qualifiedName}, so it must be a @BytesLayout interface, an object with a " +
                    "@SerializedByteValue, or a @Fallback class holding nothing but its @Discriminator: ${e.reason}",
                subclass,
            )
        }
        if (parent.declaration.annotations.any { it.qualifiedName() == SizePolymorphic::class.qualifiedName }) {
            throw LayoutDeclarationException(
                "@SizePolymorphic ${parent.qualifiedName} tells its subtypes apart by their size, so its subtype $name must be a @BytesLayout interface",
                subclass,
            )
        }
        return Layout(subclass, parent.generate, types, parent.isForeign, option).also { it.sealedParent = parent }
    }
}

internal fun KSClassDeclaration.nestedSimpleNames(): List<String> = (parentDeclarations().toList().reversed() + this).map { it.simpleName.asString() }

private fun KSClassDeclaration.parentDeclarations(): Sequence<KSClassDeclaration> = generateSequence(parentDeclaration as? KSClassDeclaration) {
    it.parentDeclaration as? KSClassDeclaration
}

/** Whether this is a `ByteArray` or a collection whose items are `Byte`, which `@Signed` describes. */
internal fun KSType.isByteCollection(types: TypeExpander): Boolean {
    val expanded = types.expand(this)
    val name = expanded.declaration.qualifiedName?.asString()
    if (name == "kotlin.ByteArray") return true
    val item = expanded.arguments.singleOrNull()?.type?.resolve()?.let { types.expand(it) } ?: return false
    return ShapeBuilder.COLLECTIONS[name]?.second == TypeKind.LIST && item.declaration.qualifiedName?.asString() == "kotlin.Byte"
}

private const val SERIAL_NAME = "kotlinx.serialization.SerialName"

internal fun Sequence<KSAnnotation>.serialNameOverride(): String? = firstOrNull { it.qualifiedName() == SERIAL_NAME }?.argument("value") as? String

internal fun KSAnnotation.qualifiedName(): String? = annotationType.resolve().declaration.qualifiedName?.asString()
