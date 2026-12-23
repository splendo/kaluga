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
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.symbol.Modifier
import com.splendo.kaluga.bytes.ByteOrder
import com.splendo.kaluga.bytes.strings.StringEncodingSettings
import com.splendo.kaluga.bytes.annotations.Checksum
import com.splendo.kaluga.bytes.annotations.Generate
import com.splendo.kaluga.bytes.annotations.Length
import com.splendo.kaluga.bytes.annotations.Postfix
import com.splendo.kaluga.bytes.annotations.Prefix
import com.splendo.kaluga.bytes.annotations.ReadOnlySetters
import com.splendo.kaluga.bytes.layout.CollectionSettings
import com.splendo.kaluga.bytes.layout.FieldLayout
import com.splendo.kaluga.bytes.layout.FrameSettings
import com.splendo.kaluga.bytes.layout.NumericSettings
import com.splendo.kaluga.bytes.layout.TypeKind
import com.splendo.kaluga.bytes.layout.TypeLayout
import com.splendo.kaluga.bytes.layout.dump
import com.squareup.kotlinpoet.BYTE
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.INT
import com.squareup.kotlinpoet.LONG
import com.squareup.kotlinpoet.SHORT
import com.squareup.kotlinpoet.U_BYTE
import com.squareup.kotlinpoet.U_INT
import com.squareup.kotlinpoet.U_LONG
import com.squareup.kotlinpoet.U_SHORT
import com.squareup.kotlinpoet.ksp.toClassName
import com.squareup.kotlinpoet.ksp.toTypeName

/**
 * Plans the VIEW of each layout: which compiled layout contexts it needs and where every property sits in their bytes.
 *
 * Positions follow what `BytesFormat` writes. A structure's frame is its prefix, then its flag header bits, then its
 * body, then its postfix. Body Booleans continue in the bits after the flag header; anything written as bytes starts
 * at the next byte boundary. A property whose presence or size is recorded in the flag header moves what follows it
 * at runtime, so positions after it are relative to an [Anchor]; everything else is constant-folded. Layout features
 * not planned yet are an [UnsupportedViewFeature].
 */
internal class ViewPlanner(private val layouts: LayoutIndex, private val materializer: AnnotationMaterializer) {

    private val contexts = mutableMapOf<String, MutableList<ViewContext>>()
    private val planning = mutableSetOf<ViewContext>()

    // The compiled roots of foreign layouts, from which every owner starts its own contexts of them.
    private val foreignRoots = mutableMapOf<String, FieldLayout>()

    // The names foreign layouts are nested as in each owner, by owner and then by nested name.
    private val nestedNames = mutableMapOf<String, MutableMap<String, String>>()

    // The layout of this module whose contexts are being planned, which owns the foreign contexts they need.
    private var owner: Layout? = null

    // Whether the frame being planned is accumulated MOST_SIGNIFICANT_FIRST, which mirrors its item frames too.
    private var mirrored = false

    /** Registers the root context of [layout], compiled as [root]; call for every VIEW layout before planning any. */
    fun registerRoot(layout: Layout, root: FieldLayout) {
        if (layout.isForeign) {
            foreignRoots[layout.qualifiedName] = root
        } else {
            contexts.getOrPut(layout.qualifiedName) { mutableListOf() }.add(0, ViewContext(layout, root, root.contextFingerprint(), 0))
        }
    }

    fun root(layout: Layout): ViewContext? = contexts[layout.qualifiedName]?.firstOrNull { it.index == 0 }

    /** Every context of [layout] that planned successfully, the root first. */
    fun plannedContexts(layout: Layout): List<ViewContext> = contexts[layout.qualifiedName].orEmpty().filter { it.isPlanned }.sortedBy { it.index }

    /** Every context of a foreign layout that planned successfully for [owner], in the order they were first needed. */
    fun foreignContexts(owner: Layout): List<ViewContext> =
        contexts.filterKeys { it.startsWith(foreignKeyPrefix(owner)) }.values.flatMap { known -> known.filter { it.isPlanned }.sortedBy { it.index } }

    private fun foreignKeyPrefix(owner: Layout): String = "${owner.qualifiedName}>"

    /** The contexts of [layout] known so far, for a foreign one those of the current owner, starting with its root. */
    private fun known(layout: Layout, node: KSNode): MutableList<ViewContext> {
        if (!layout.isForeign) {
            if (root(layout) == null) throw LayoutDeclarationException("A VIEW layout uses the @BytesLayout ${layout.qualifiedName}, so it must generate VIEW too", node)
            return contexts.getValue(layout.qualifiedName)
        }
        val owner = checkNotNull(owner) { "${layout.qualifiedName} is planned outside of a layout of this module" }
        val root = foreignRoots[layout.qualifiedName] ?: throw LayoutDeclarationException("The @BytesLayout ${layout.qualifiedName} of another module is not a valid layout", node)
        return contexts.getOrPut(foreignKeyPrefix(owner) + layout.qualifiedName) {
            mutableListOf(ViewContext(layout, root, root.contextFingerprint(), 0, owner, nestedName(owner, layout)))
        }
    }

    /**
     * The name [layout] is nested as in [owner]: its flattened simple names, or, when another foreign layout there
     * has the same ones, prefixed by its package too.
     */
    private fun nestedName(owner: Layout, layout: Layout): String {
        val names = nestedNames.getOrPut(owner.qualifiedName) { mutableMapOf() }
        val simple = layout.viewClassName.simpleName.removeSuffix("View")
        val name = if (names[simple].let { it == null || it == layout.qualifiedName }) {
            simple
        } else {
            layout.interfaceClassName.packageName.split('.').joinToString("") { it.capitalized() } + simple
        }
        names[name] = layout.qualifiedName
        return name
    }

    private fun <T> owning(context: ViewContext, block: () -> T): T {
        val outer = owner
        owner = context.owner ?: context.layout
        try {
            return block()
        } finally {
            owner = outer
        }
    }

    fun plan(context: ViewContext): Result<ViewPlan> {
        context.plan?.let { return it }
        if (!planning.add(context)) return Result.failure(UnsupportedViewFeature("recursive layouts", context.layout.declaration))
        val result = try {
            Result.success(owning(context) { planFrame(context) })
        } catch (e: UnsupportedViewFeature) {
            Result.failure(e)
        } catch (e: LayoutDeclarationException) {
            Result.failure(e)
        } finally {
            planning.remove(context)
        }
        context.plan = result
        return result
    }

    /** Plans [context], a structure or a sealed layout, reporting only whether it could be planned. */
    fun planAny(context: ViewContext): Result<Unit> = (if (context.layout.isSealed) planSealed(context) else plan(context)).map { }

    fun planSealed(context: ViewContext): Result<SealedPlan> {
        context.sealedPlan?.let { return it }
        if (!planning.add(context)) return Result.failure(UnsupportedViewFeature("recursive layouts", context.layout.declaration))
        val result = try {
            Result.success(owning(context) { planSealedFrame(context) })
        } catch (e: UnsupportedViewFeature) {
            Result.failure(e)
        } catch (e: LayoutDeclarationException) {
            Result.failure(e)
        } finally {
            planning.remove(context)
        }
        context.sealedPlan = result
        return result
    }

    private fun planSealedFrame(context: ViewContext): SealedPlan {
        val layout = context.layout
        val field = context.field
        val type = field.type as? TypeLayout.Sealed ?: unsupported("a sealed layout compiling to ${field.type::class.simpleName}", layout.declaration)
        if (field.frame.byteStuffing != null) unsupported("byte stuffing on a sealed layout", layout.declaration)
        if (field.byteOrder != ByteOrder.LEAST_SIGNIFICANT_FIRST) unsupported("frames accumulated MOST_SIGNIFICANT_FIRST", layout.declaration)
        if (field.headerBits > 0) unsupported("flag bits on a sealed layout", layout.declaration)
        val subtypes = type.elements[1].type.children
        val leaves = subtypes.map { subtype ->
            val leaf =
                layout.sealedLeaves.firstOrNull { it.serialName == subtype.name }
                    ?: throw LayoutDeclarationException("${subtype.name} is not a @BytesLayout", layout.declaration)
            SealedLeaf(
                leaf,
                if (leaf.option != null) {
                    handWrittenContext(leaf, subtype)
                } else {
                    contextFor(leaf, subtype, leaf.declaration)
                },
                type.discriminators[subtype.name]?.array,
            )
        }
        val bySize = type.sizeDispatch.isNotEmpty() || type.sizeFallback != null
        val sizeDispatch = if (bySize) type.sizeDispatch.mapValues { (_, name) -> leaves.indexOfFirst { it.layout.serialName == name } } else null
        val fallback = (type.sizeFallback ?: type.fallback)?.let { name -> leaves.indexOfFirst { it.layout.serialName == name } }
        if (!bySize && leaves.withIndex().any { (index, leaf) -> index != fallback && (leaf.discriminator == null || leaf.discriminator.isEmpty()) }) {
            unsupported("sealed subtypes without a discriminator", layout.declaration)
        }
        val discriminatorSizes = leaves.mapNotNull { it.discriminator?.size }.distinct()
        if (type.lengthPrefix != null && discriminatorSizes.size > 1) unsupported("type-length-value records with discriminators of several sizes", layout.declaration)
        val recordDiscriminator = type.lengthPrefix?.let {
            fallback?.let { leaves[it].context.plan!!.getOrThrow().discriminator } ?: unsignedDiscriminator(discriminatorSizes.singleOrNull() ?: 0, field, layout)
        }
        return SealedPlan(
            field.frame.prefix?.array,
            field.frame.postfix?.array,
            leaves,
            sizeDispatch,
            fallback,
            layout.qualifiedName,
            field.frame.checksum,
            field.valueByteOrder,
            type.lengthPrefix,
            recordDiscriminator,
            type.fallbackOwnsDiscriminator,
            type.inFlagsBits,
        )
    }

    /** The unsigned number of [size] bytes in the byte order of [field] that a discriminator of [layout] is given as. */
    private fun unsignedDiscriminator(size: Int, field: FieldLayout, layout: Layout): FieldPlan {
        val length = Length.entries.firstOrNull { it.bytes == size } ?: unsupported("type-length-value records with discriminators of $size bytes", layout.declaration)
        val (unsigned, signed, kind) = when (length) {
            Length.`8_BIT` -> Triple(U_BYTE, BYTE, TypeKind.BYTE)
            Length.`16_BIT` -> Triple(U_SHORT, SHORT, TypeKind.SHORT)
            Length.`24_BIT`, Length.`32_BIT` -> Triple(U_INT, INT, TypeKind.INT)
            else -> Triple(U_LONG, LONG, TypeKind.LONG)
        }
        val value = ValueType.Unsigned(unsigned, ValueType.Primitive(signed, kind))
        return discriminatorField("discriminator", layout.declaration, field, value, NumericSettings.Natural(setOf(length), false), field.valueByteOrder)
    }

    private fun sealedContextFor(layout: Layout, field: FieldLayout, node: KSNode): ViewContext {
        val known = known(layout, node)
        planSealed(known.first()).exceptionOrNull()?.let { throw it }
        val fingerprint = field.contextFingerprint()
        val context = known.firstOrNull { it.fingerprint == fingerprint } ?: known.first().sibling(field, fingerprint, known.size).also { known += it }
        planSealed(context).exceptionOrNull()?.let { throw it }
        return context
    }

    /**
     * The context of a hand-written option, planned for what its sealed frame needs, such as its `@Discriminator`; no
     * view of its own is generated, as the frame reads it as the option itself.
     */
    private fun handWrittenContext(layout: Layout, field: FieldLayout): ViewContext {
        val context = ViewContext(layout, field, field.contextFingerprint(), 0)
        plan(context).exceptionOrNull()?.let { throw it }
        return context
    }

    private fun contextFor(layout: Layout, field: FieldLayout, node: KSNode): ViewContext {
        // BytesFormat only stuffs the root frame it encodes.
        if (field.frame.byteStuffing != null) unsupported("byte stuffing on a nested layout", node)
        val known = known(layout, node)
        plan(known.first()).exceptionOrNull()?.let { throw it }
        val fingerprint = field.contextFingerprint()
        val context = known.firstOrNull { it.fingerprint == fingerprint } ?: known.first().sibling(field, fingerprint, known.size).also { known += it }
        plan(context).exceptionOrNull()?.let { throw it }
        return context
    }

    private fun planFrame(context: ViewContext): ViewPlan {
        val outer = mirrored
        mirrored = context.field.byteOrder == ByteOrder.MOST_SIGNIFICANT_FIRST
        try {
            return planFrameIn(context)
        } finally {
            mirrored = outer
        }
    }

    private fun planFrameIn(context: ViewContext): ViewPlan {
        val layout = context.layout
        val field = context.field
        if (layout.isSealed) unsupported("sealed layouts", layout.declaration)
        val stuffing = field.frame.byteStuffing
        if (stuffing != null && context.index != 0) unsupported("byte stuffing on a nested layout", layout.declaration)
        if (stuffing != null && mirrored) unsupported("byte stuffing on a frame accumulated MOST_SIGNIFICANT_FIRST", layout.declaration)
        val children = (field.type as? TypeLayout.Structure)?.fields ?: unsupported("a layout compiling to ${field.type::class.simpleName}", layout.declaration)
        val properties = layout.properties
        check(children.size == properties.size) { "${layout.qualifiedName} compiled to ${children.size} fields for ${properties.size} properties" }

        val prefix = field.frame.prefix?.array
        val postfix = field.frame.postfix?.array
        val headerStart = (prefix?.size ?: 0) * Byte.SIZE_BITS
        // The flag header covers the bits the children own and the bits a property's presence is derived from.
        val headerBits = field.headerBits
        val gates = children.flatMap { it.presenceFlagIndices }.toSet()

        var cursor = Cursor(null, headerStart + headerBits)
        var discriminator: FieldPlan? = null
        var discriminatorIndex = -1
        val fields = children.mapIndexedNotNull { index, child ->
            val property = properties[index]
            val node = property.declaration
            RESERVED_VIEW_PROPERTY_NAMES[property.name]?.let { member -> throw ReservedViewPropertyName(property.name, layout, member, node) }
            val value = valueType(property.type.makeNotNullable(), node)
            val type = child.type
            if (type is TypeLayout.Discriminator) {
                if (value !is ValueType.Primitive && value !is ValueType.Unsigned) unsupported("a @Discriminator property of type ${value.typeName}", node)
                if (property.isMutable) {
                    throw LayoutDeclarationException(
                        "${layout.qualifiedName}.${property.name} is a var, but no view can write a @Discriminator, as that would change which subtype the record is; declare it val",
                        node,
                    )
                }
                discriminator = discriminatorField(property.name, node, child, value, type.settings, child.valueByteOrder)
                discriminatorIndex = index
                return@mapIndexedNotNull null
            }
            val itemPrefix = context.layoutName.peerClass(context.layoutName.simpleName + property.name.capitalized())
            val (plan, next) = planField(property.name, node, child, value, property.type.isMarkedNullable, headerStart, gates, cursor, itemPrefix)
            if (property.isMutable) checkVar(layout, plan)
            cursor = next
            plan
        }
        if (mirrored) fields.forEach { checkMirrored(it) }
        return ViewPlan(prefix, postfix, headerStart, headerBits, fields, cursor, field.frame.checksum, field.valueByteOrder, mirrored, stuffing, discriminator, discriminatorIndex)
    }

    /**
     * A number read from and written to the discriminator of a sealed frame rather than a frame of its own, so it has no
     * position in one.
     */
    fun discriminatorField(name: String, node: KSNode, field: FieldLayout, value: ValueType, settings: NumericSettings.Natural, order: ByteOrder): FieldPlan =
        FieldPlan(name, node, field, value, false, discriminatorNumber(settings, order), null, Cursor(null, 0), null, false)

    /** A discriminator, of one size, read and written as a number in [order]. */
    private fun discriminatorNumber(settings: NumericSettings.Natural, order: ByteOrder): Access.Number =
        Access.Number(Width.Fixed(settings.supportedLengths.single()), settings, order, order)

    /**
     * A property declared `var` needs a setter on every view: one that writes in place on the writing view and the
     * slices, and on the read-only view only when [Layout.readOnlySetters] lets it throw.
     */
    private fun checkVar(layout: Layout, field: FieldPlan) {
        val name = "${layout.qualifiedName}.${field.name}"
        if (layout.readOnlySetters == ReadOnlySetters.REJECT) {
            throw LayoutDeclarationException(
                "$name is a var, which the read-only ${layout.viewClassName.simpleName} cannot override; declare it val, or give the read-only view a " +
                    "setter that throws with @BytesLayout(readOnlySetters = ReadOnlySetters.THROW)",
                field.node,
            )
        }
        if (!field.settable) {
            val reason = when {
                field.nullable -> "it is optional"
                field.end != null -> "its size or presence moves what follows it"
                else -> "its flag bits decide which other properties are present"
            }
            throw LayoutDeclarationException("$name is a var, but no view can rewrite it in place, as $reason; declare it val", field.node)
        }
    }

    /** What mirrored frames support so far: values at fixed or content-dependent sizes, no flag bits and no nested frames. */
    private fun checkMirrored(field: FieldPlan) {
        val access = field.access
        val supported = field.presence == null && when (access) {
            is Access.Number -> access.width is Width.Fixed
            is Access.Character, is Access.Text -> true
            is Access.EnumTable -> access.fixedBytes != null
            is Access.OpenEnum -> true
            is Access.Collection -> access.emptyBit == null && access.count !is Count.Flag && (access.count as? Count.Number)?.width !is Width.Selected
            else -> false
        }
        if (!supported) unsupported("${access::class.simpleName?.lowercase()} values in a frame accumulated MOST_SIGNIFICANT_FIRST", field.node)
        if (access is Access.Collection && field.field.valueByteOrder != ByteOrder.MOST_SIGNIFICANT_FIRST) {
            unsupported("collections of another byte order in a frame accumulated MOST_SIGNIFICANT_FIRST", field.node)
        }
    }

    /** Plans one property starting at [cursor], returning it and the cursor after it. */
    private fun planField(
        name: String,
        node: KSNode,
        child: FieldLayout,
        declared: ValueType,
        typeNullable: Boolean,
        headerStart: Int,
        gates: Set<Int>,
        from: Cursor,
        itemPrefix: ClassName,
    ): Pair<FieldPlan, Cursor> {
        val value = layoutOpenEnum(declared, child, node) ?: declared
        var cursor = from
        val isCollection = value is ValueType.Collection
        // A @NullIfEmpty collection compiles as nullable whatever its type; its flag bit then only says whether it is empty.
        val nullable = if (isCollection) typeNullable else child.isNullable || child.presenceFlagIndices.isNotEmpty() || child.isTrailing
        // The padding of a nullable property is only on the wire while it is present, which the planned positions
        // around it do not follow yet.
        if (child.isNullable && (child.reservedBefore > 0 || child.reservedAfter > 0)) unsupported("@Reserved on a nullable property", node)
        if (child.isTrailing && mirrored) unsupported("@Trailing properties in a frame accumulated MOST_SIGNIFICANT_FIRST", node)
        if (child.reservedBefore > 0) cursor = cursor.aligned().plus(child.reservedBefore * Byte.SIZE_BITS)

        // The encoder starts every nested frame, and every value class frame, on a fresh byte, as the decoder reads it.
        val start = if (value is ValueType.Nested || (value is ValueType.Wrapped && value.framed)) cursor.aligned() else cursor
        val presence = when {
            child.isTrailing -> Presence.Reached(start)
            child.presenceFlagIndices.isNotEmpty() -> Presence.AllSet(child.presenceFlagIndices.map { headerStart + it })
            nullable -> Presence.Owned(headerStart + child.bitIndex)
            else -> null
        }
        val access = if (value is ValueType.Collection) {
            collectionAccess(child, value, typeNullable, node, headerStart, start, itemPrefix)
        } else {
            access(child, value, node, headerStart)
        }
        val content = contentBits(access)
        val end = if (content == null || (presence != null && content != 0)) {
            val aligned = when {
                access is Access.BodyBit -> false

                access is Access.Collection -> (
                    presence == null && access.emptyBit == null && access.count !is Count.Flag && access.count !is Count.Unmarked &&
                        access.count !is Count.Delta
                    ) ||
                    start.isAligned

                else -> presence == null || start.isAligned
            }
            Anchor.End(name, aligned)
        } else {
            null
        }
        cursor = when {
            end != null -> Cursor(end, 0)
            content == 0 -> start
            access is Access.BodyBit -> cursor.plus(1)
            else -> cursor.aligned().plus(content!!)
        }
        if (child.reservedAfter > 0) cursor = cursor.aligned().plus(child.reservedAfter * Byte.SIZE_BITS)

        val owned = if (child.bitIndex >= 0) (child.bitIndex until child.bitIndex + child.bitWidth).toSet() else emptySet()
        val settable = !nullable && end == null && owned.none { it in gates }
        return FieldPlan(name, node, child, value, nullable, access, presence, start, end, settable) to cursor
    }

    /**
     * The open enumeration a sealed layout of [declared] type is, when [child] compiled to one: viewed like a hand-written
     * one, reading a known value as its object, so it allocates nothing. That is the hand-written object, or the one DATA
     * generates for a sub-layout without properties; without DATA there is no such object, and a sealed layout with one
     * is viewed like any sealed layout.
     */
    private fun layoutOpenEnum(declared: ValueType, child: FieldLayout, node: KSNode): ValueType.OpenEnum? {
        val layout = (declared as? ValueType.Nested)?.layout?.takeIf { it.isSealed } ?: return null
        val enumeration = (child.type as? TypeLayout.Sealed)?.asOpenEnumeration ?: return null
        if (Generate.DATA !in layout.generate && layout.sealedLeaves.any { it.option == null }) return null
        val members = layout.sealedLeaves.map { leaf ->
            // A hand-written option is its own value; a sub-layout's is its DATA class.
            val value = if (leaf.option != null) leaf.interfaceClassName else leaf.dataClassName
            OpenEnumMember(value, leaf.interfaceClassName, leaf.serialName, leaf.properties.singleOrNull()?.takeIf { leaf.serialName == enumeration.fallback })
        }
        return openEnum(layout.interfaceClassName, members, node)
    }

    /** A value of an open enumeration: the class of [value], matched as a [type], and for the fallback its [discriminator]. */
    private class OpenEnumMember(val value: ClassName, val type: ClassName, val serialName: String, val discriminator: LayoutProperty?)

    /** The open enumeration of [members]: one of them, or the one with a discriminator constructed over any other number. */
    private fun openEnum(typeName: ClassName, members: List<OpenEnumMember>, node: KSNode): ValueType.OpenEnum {
        val (fallbacks, options) = members.partition { it.discriminator != null }
        val fallback = fallbacks.single()
        val raw = fallback.discriminator!!
        return ValueType.OpenEnum(
            typeName,
            options.map { ValueType.OpenEnum.Option(it.value, it.type, it.serialName) },
            fallback.value,
            fallback.type,
            raw.name,
            valueType(raw.type, node),
        )
    }

    private fun collectionAccess(
        child: FieldLayout,
        value: ValueType.Collection,
        typeNullable: Boolean,
        node: KSNode,
        headerStart: Int,
        start: Cursor,
        itemPrefix: ClassName,
    ): Access.Collection {
        val (settings, items) = when (val type = child.type) {
            is TypeLayout.ListLayout -> type.settings to listOf(type.item)
            is TypeLayout.MapLayout -> type.settings to listOf(type.key, type.value)
            else -> unsupported("a collection compiling to ${type::class.simpleName}", node)
        }
        settings.deltaCoding?.let { return deltaAccess(value, items.single(), it, settings.maxLength, node) }
        // BytesFormat stuffs only collections it builds least significant first.
        if (settings.byteStuffing != null && (mirrored || child.valueByteOrder != ByteOrder.LEAST_SIGNIFICANT_FIRST)) {
            unsupported("byte-stuffed collections encoded MOST_SIGNIFICANT_FIRST", node)
        }
        val offset = if (child.isNullable) 1 else 0
        val count = when (val marking = settings.lengthMarking) {
            is CollectionSettings.LengthPrefix -> Count.Prefix(marking.endMarking, child.valueByteOrder)

            is CollectionSettings.NumericLength -> {
                val lengths = marking.supportedLengths.toList()
                val width = if (lengths.size ==
                    1
                ) {
                    Width.Fixed(lengths.single())
                } else {
                    Width.Selected(headerStart + child.bitIndex + offset, child.bitWidth - offset, lengths, Width.Selected.Kind.INDEX)
                }
                Count.Number(width, child.valueByteOrder, child.valueByteOrder)
            }

            is CollectionSettings.FlagIndexedLength -> {
                if (child.isNullable) unsupported("@NullIfEmpty on a collection counted in the flag header", node)
                Count.Flag(headerStart + child.bitIndex, marking.bits)
            }

            is CollectionSettings.TerminalMarked -> settings.byteStuffing?.let { Count.Stuffed(it, marking.terminator) } ?: Count.Terminated(marking.terminator)

            is CollectionSettings.Unmarked -> Count.Unmarked

            is CollectionSettings.FixedCount -> Count.Fixed(marking.count)
        }
        val roles = if (value.kind == ValueType.Collection.Kind.MAP) listOf("Key", "Value") else listOf("Item")
        val frames = items.mapIndexed { index, item ->
            val itemValue = if (index == 0) value.item else value.value!!
            val itemNullable = if (index == 0) value.itemNullable else value.valueNullable
            itemFrame(itemPrefix.peerClass(itemPrefix.simpleName + roles[index]), roles[index].lowercase(), item, itemValue, itemNullable, node)
        }
        // Items of a stuffed collection are read from an unstuffed copy, where a layout's setters would write in vain.
        if (settings.byteStuffing != null && frames.any { it.field.access is Access.Nested || it.field.access is Access.Sealed }) {
            unsupported("layouts as items of byte-stuffed collections", node)
        }
        val first = frames.first().plan
        // Without count bytes before it, whether the first item frame starts on a fresh byte depends on the content: the
        // encoder only closes a partly filled byte of the parent's body Booleans when the collection writes any bytes.
        if (!start.isAligned && (count is Count.Flag || count is Count.Terminated || count is Count.Unmarked) && first.prefix == null &&
            (first.headerBits > 0 || first.fields.single().access is Access.BodyBit)
        ) {
            unsupported("a collection starting with bits after body Booleans", node)
        }
        return Access.Collection(count, frames, if (settings.nullIfEmpty) headerStart + child.bitIndex else null, settings.maxLength)
    }

    /** A delta-coded list, whose items the view reads from the steps rather than from frames of their own. */
    private fun deltaAccess(value: ValueType.Collection, item: FieldLayout, deltaCoding: CollectionSettings.DeltaCoding, maxLength: Int?, node: KSNode): Access.Collection {
        val kind = (value.item as? ValueType.Primitive)?.leafKind
        val listed = value.kind == ValueType.Collection.Kind.LIST || value.kind == ValueType.Collection.Kind.PRIMITIVE_ARRAY
        if (!listed || (kind != TypeKind.SHORT && kind != TypeKind.INT && kind != TypeKind.LONG)) {
            unsupported("delta-coded items of type ${value.typeName}; use a List or primitive array of Short, Int or Long", node)
        }
        val settings = (item.type as TypeLayout.Numeric).settings as NumericSettings.Natural
        val count = Count.Delta(settings.supportedLengths.single(), settings.signed, deltaCoding.step, item.valueByteOrder, kind)
        return Access.Collection(count, emptyList(), null, maxLength)
    }

    private fun itemFrame(name: ClassName, role: String, item: FieldLayout, value: ValueType, nullable: Boolean, node: KSNode): ItemFrame {
        if (value is ValueType.Collection) unsupported("collections of collections", node)
        // The item frame is only the item's flag bits and body: the item writes its own prefix, postfix and checksum.
        val headerBits = (item.bitIndex + item.bitWidth).coerceAtLeast(0)
        val (field, end) = planField(role, node, item, value, nullable, 0, emptySet(), Cursor(null, headerBits), name)
        if (mirrored) {
            // The encoder builds an item into its collection's builder only in the same order; otherwise into a separate array.
            if (item.byteOrder != ByteOrder.MOST_SIGNIFICANT_FIRST) unsupported("items of another byte order in a frame accumulated MOST_SIGNIFICANT_FIRST", node)
            checkMirrored(field)
        }
        val plan = ViewPlan(null, null, 0, headerBits, listOf(field), end, mirrored = mirrored)
        if (plan.staticSize == 0) unsupported("collection items that encode to no bytes", node)
        return ItemFrame(name, plan)
    }

    /** The body bits [access] takes when that does not depend on the content, `null` when it does. */
    private fun contentBits(access: Access): Int? = when (access) {
        is Access.HeaderBit, is Access.PackedNumber, is Access.PackedEnum, is Access.OtherFlags -> 0

        is Access.BodyBit -> 1

        is Access.Number -> (access.width as? Width.Fixed)?.length?.bytes?.times(Byte.SIZE_BITS)

        is Access.Character -> access.encoding.byteSize * Byte.SIZE_BITS

        is Access.Text -> access.fixedBytes?.times(Byte.SIZE_BITS)

        is Access.EnumTable -> access.fixedBytes?.times(Byte.SIZE_BITS)

        is Access.OpenEnum -> contentBits(access.number)

        is Access.Nested -> access.context.plan!!.getOrThrow().staticSize?.times(Byte.SIZE_BITS)

        is Access.Collection -> fixedCountBits(access)

        is Access.Sealed -> null

        is Access.Framed -> contentBits(access.inner)?.let { inner ->
            val frame = (access.prefix?.size ?: 0) + (access.checksum?.crc?.byteWidth ?: 0) + (access.postfix?.size ?: 0)
            (frame + if (access.inner is Access.BodyBit) 1 else inner / Byte.SIZE_BITS) * Byte.SIZE_BITS
        }
    }

    private fun fixedCountBits(access: Access.Collection): Int? {
        val count = (access.count as? Count.Fixed)?.count ?: return null
        if (count == 0) return 0
        var entryBytes = 0
        for (item in access.items) entryBytes += item.plan.staticSize ?: return null
        return count * entryBytes * Byte.SIZE_BITS
    }

    private fun access(child: FieldLayout, value: ValueType, node: KSNode, headerStart: Int): Access {
        if (value is ValueType.Nested) {
            if (value.layout.isSealed) {
                // The discriminator of a flag-packed sealed type lives in this frame's header, so its position is read
                // and written here rather than by the sealed frame, which only knows where its own bytes start.
                val bits = (child.type as? TypeLayout.Sealed)?.inFlagsBits ?: 0
                return Access.Sealed(sealedContextFor(value.layout, child, node), if (bits > 0) headerStart + child.bitIndex else -1, bits)
            }
            if (child.type !is TypeLayout.Structure) unsupported("polymorphic properties", node)
            return Access.Nested(contextFor(value.layout, child, node))
        }
        if (value is ValueType.Wrapped && value.framed) {
            val inner = leafAccess(child, value, null, headerStart, node)
            if ((inner as? Access.Number)?.width is Width.Selected) unsupported("numbers with several sizes inside a value class with a prefix or postfix", node)
            if (inner is Access.Text && inner.fixedBytes == null) unsupported("variable length strings inside a value class with a prefix or postfix", node)
            if (inner is Access.EnumTable && inner.fixedBytes == null) unsupported("enums of varying size inside a value class with a prefix or postfix", node)
            return Access.Framed(child.frame.prefix?.array, inner, child.frame.checksum, child.valueByteOrder, child.frame.postfix?.array)
        }
        return leafAccess(child, value, child.frame, headerStart, node)
    }

    private fun leafAccess(child: FieldLayout, value: ValueType, enumFrame: FrameSettings?, headerStart: Int, node: KSNode): Access {
        // As in the encoder, the first bit of a nullable property is its presence bit.
        val offset = if (child.isNullable) 1 else 0
        val ownsBits = child.bitIndex >= 0 && child.bitWidth > offset
        val bitPos = headerStart + child.bitIndex + offset
        return when (val type = child.type) {
            is TypeLayout.Bool -> if (ownsBits) Access.HeaderBit(bitPos) else Access.BodyBit

            is TypeLayout.Numeric -> numberAccess(child, type.settings, bitPos, offset, headerStart)

            is TypeLayout.OtherFlags -> Access.OtherFlags(headerStart, type.bits, type.claimed)

            is TypeLayout.Character -> Access.Character(type.encoding, child.byteOrder, child.valueByteOrder)

            is TypeLayout.Enumeration -> if (ownsBits) {
                Access.PackedEnum(bitPos, child.bitWidth - offset)
            } else {
                val table = type.entries.indices.map { ordinal -> type.values[ordinal]?.array ?: unsupported("enums without a value for every entry", node) }
                if (table.isEmpty() || table.any { it.isEmpty() }) unsupported("enums with an empty identifier", node)
                Access.EnumTable(enumFrame?.prefix?.array, table, enumFrame?.postfix?.array)
            }

            is TypeLayout.Text -> {
                val endMarking = type.settings.endMarking
                if (endMarking is StringEncodingSettings.ByteStuffed && mirrored) unsupported("byte-stuffed strings in a frame accumulated MOST_SIGNIFICANT_FIRST", node)
                // A string is laid out in the frame's accumulation order, which a mirrored frame reads from the end.
                Access.Text(type.settings.encoding, endMarking, child.byteOrder, type.settings.maxLength)
            }

            is TypeLayout.Discriminator -> error("A @Discriminator property is planned apart from the frame")

            is TypeLayout.ListLayout, is TypeLayout.MapLayout -> unsupported("collections", node)

            is TypeLayout.Sealed -> {
                val enumeration = type.asOpenEnumeration
                val options = (value.leaf() as? ValueType.OpenEnum)?.options
                if (enumeration == null || options == null) unsupported("polymorphic properties", node)
                Access.OpenEnum(
                    discriminatorNumber(enumeration.discriminator, enumeration.byteOrder),
                    options.map { option ->
                        enumeration.values.getValue(option.serialName).array.discriminatorValue(enumeration.byteOrder, enumeration.discriminator.signed)
                    },
                )
            }

            is TypeLayout.Open -> unsupported("polymorphic properties", node)

            is TypeLayout.Structure, is TypeLayout.Contextual -> unsupported("value classes wrapping a layout", node)
        }.also { access ->
            val expected = when (access) {
                is Access.HeaderBit, is Access.BodyBit -> TypeKind.BOOLEAN
                is Access.Character -> TypeKind.CHAR
                is Access.Text -> TypeKind.STRING
                is Access.PackedEnum, is Access.EnumTable -> TypeKind.ENUM
                else -> null
            }
            if (expected != null && expected != value.leafKind) unsupported("a ${value.typeName} property encoded as ${expected.name.lowercase()}", node)
            if ((access is Access.Number || access is Access.PackedNumber || access is Access.OtherFlags) && !value.leafKind.isNumeric) {
                unsupported("a ${value.typeName} property encoded as a number", node)
            }
        }
    }

    private fun numberAccess(child: FieldLayout, settings: NumericSettings, bitPos: Int, offset: Int, headerStart: Int): Access {
        val packedBits = (settings as? NumericSettings.Natural)?.inFlagsBits
        if (packedBits != null) return Access.PackedNumber(headerStart + child.bitIndex, packedBits, settings.signed)
        val lengths = settings.supportedLengths.toList()
        val width = when {
            lengths.size == 1 -> Width.Fixed(lengths.single())
            settings is NumericSettings.Decimal || settings is NumericSettings.MedFloat -> Width.Selected(bitPos, 1, lengths, Width.Selected.Kind.LARGER)
            else -> Width.Selected(bitPos, child.bitWidth - offset, lengths, Width.Selected.Kind.INDEX)
        }
        return Access.Number(width, settings, child.valueByteOrder, child.valueByteOrder)
    }

    /** The [ValueType] of a property of [type], resolved like [ShapeBuilder] shapes it. */
    fun valueType(type: KSType, origin: KSNode): ValueType = expandedValueType(layouts.types.expand(type), origin)

    private fun expandedValueType(type: KSType, origin: KSNode): ValueType {
        val declaration = type.declaration
        val qualifiedName = declaration.qualifiedName?.asString() ?: throw LayoutDeclarationException("Cannot resolve the type $type", origin)
        builtin(qualifiedName, origin)?.let { return it }
        ShapeBuilder.PRIMITIVE_ARRAYS[qualifiedName]?.let { item ->
            return ValueType.Collection(type.toTypeName(), ValueType.Collection.Kind.PRIMITIVE_ARRAY, builtin(item, origin)!!, itemNullable = false)
        }
        if (qualifiedName in ShapeBuilder.COLLECTIONS) {
            val kind = when (qualifiedName) {
                "kotlin.collections.List", "kotlin.collections.Collection" -> ValueType.Collection.Kind.LIST
                "kotlin.collections.Set" -> ValueType.Collection.Kind.SET
                "kotlin.collections.Map" -> ValueType.Collection.Kind.MAP
                "kotlin.Array" -> ValueType.Collection.Kind.ARRAY
                else -> unsupported("mutable collections", origin)
            }
            val arguments = type.arguments.map { it.type?.resolve() ?: throw LayoutDeclarationException("Star projections are not supported in $type", origin) }
            val item = arguments[0]
            val value = arguments.getOrNull(1)
            return ValueType.Collection(
                type.toTypeName(),
                kind,
                valueType(item.makeNotNullable(), origin),
                item.isMarkedNullable,
                value?.let { valueType(it.makeNotNullable(), origin) },
                value?.isMarkedNullable == true,
            )
        }
        if (declaration !is KSClassDeclaration) throw LayoutDeclarationException("Unsupported type $qualifiedName", origin)
        layouts[declaration]?.let { return ValueType.Nested(it.interfaceClassName, it) }
        return when {
            declaration.classKind == ClassKind.ENUM_CLASS -> ValueType.Enumeration(
                declaration.toClassName(),
                declaration.annotations.serialNameOverride() ?: qualifiedName,
            )

            HandRolledSealed.isSealed(declaration) -> {
                val members = HandRolledSealed.of(declaration, layouts.types, origin).options.map { option ->
                    option.declaration.toClassName().let { OpenEnumMember(it, it, option.serialName, option.discriminator) }
                }
                openEnum(declaration.toClassName(), members, origin)
            }

            Modifier.VALUE in declaration.modifiers || Modifier.INLINE in declaration.modifiers -> {
                val parameter = declaration.primaryConstructor?.parameters?.singleOrNull()
                    ?: throw LayoutDeclarationException("Value class $qualifiedName must have a single constructor property", origin)
                val property = declaration.declarations.filterIsInstance<KSPropertyDeclaration>().firstOrNull { it.simpleName == parameter.name }
                    ?: throw LayoutDeclarationException("Value class $qualifiedName must declare its constructor parameter as a property", origin)
                val frame = materializer.serialInfo(declaration.annotations)
                ValueType.Wrapped(
                    type.toTypeName(),
                    declaration.toClassName(),
                    property.simpleName.asString(),
                    property.asMemberOf(type.makeNotNullable()).also { if (it.isMarkedNullable) unsupported("value classes wrapping a nullable value", origin) }
                        .let { valueType(it, origin) },
                    hasFrame = frame.any { it is Prefix || it is Postfix || it is Checksum },
                )
            }

            else -> throw LayoutDeclarationException("Unsupported type $qualifiedName in a VIEW layout", origin)
        }
    }

    private fun builtin(qualifiedName: String, origin: KSNode): ValueType? {
        ShapeBuilder.PRIMITIVES[qualifiedName]?.let { kind ->
            return ValueType.Primitive(ClassName.bestGuess(qualifiedName), kind)
        }
        ShapeBuilder.UNSIGNED[qualifiedName]?.let { signed ->
            return ValueType.Unsigned(ClassName.bestGuess(qualifiedName), builtin(signed, origin) as ValueType.Primitive)
        }
        ShapeBuilder.SPECIAL_NUMERICS[qualifiedName]?.let { underlying ->
            val className = ClassName.bestGuess(qualifiedName)
            return ValueType.Wrapped(className, className, "value", builtin(underlying, origin)!!, hasFrame = false)
        }
        return null
    }

    /** Checks that every layout [layout] nests generates VIEW; a VIEW needs their slices. */
    fun checkViewReferences(layout: Layout) {
        if (layout.isSealed) return
        layout.properties.forEach { property ->
            val declaration = property.type.declaration as? KSClassDeclaration ?: return@forEach
            val referenced = layouts[declaration] ?: return@forEach
            if (Generate.VIEW !in referenced.generate) {
                throw LayoutDeclarationException(
                    "${layout.qualifiedName} generates VIEW, so the @BytesLayout ${referenced.qualifiedName} it uses must generate VIEW too",
                    property.declaration,
                )
            }
        }
    }
}

private fun unsupported(feature: String, node: KSNode?): Nothing = throw UnsupportedViewFeature(feature, node)

/**
 * The dump of this layout without what only its parent uses (its name, position, presence and padding), so the same
 * layout nested in two places, or used as a root, is recognized as one context.
 */
private fun FieldLayout.contextFingerprint(): String =
    copy(name = "", index = 0, bitIndex = -1, bitWidth = 0, isNullable = false, presenceFlagIndices = emptyList(), reservedBefore = 0, reservedAfter = 0, isTrailing = false).dump()
