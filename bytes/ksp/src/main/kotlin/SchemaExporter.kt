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

import com.google.devtools.ksp.getDeclaredProperties
import com.google.devtools.ksp.isAbstract
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSPropertyDeclaration
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.symbol.Modifier
import com.splendo.kaluga.bytes.ByteOrder
import com.splendo.kaluga.bytes.annotations.Length
import com.splendo.kaluga.bytes.layout.ByteArrayHolder
import com.splendo.kaluga.bytes.layout.ChecksumSpec
import com.splendo.kaluga.bytes.layout.CollectionSettings
import com.splendo.kaluga.bytes.layout.FieldLayout
import com.splendo.kaluga.bytes.layout.FrameSettings
import com.splendo.kaluga.bytes.layout.NumericSettings
import com.splendo.kaluga.bytes.layout.TypeLayout
import com.splendo.kaluga.bytes.layout.dump
import com.splendo.kaluga.bytes.schema.Checksum
import com.splendo.kaluga.bytes.schema.CollectionMarking
import com.splendo.kaluga.bytes.schema.Delta
import com.splendo.kaluga.bytes.schema.Definition
import com.splendo.kaluga.bytes.schema.DefinitionReference
import com.splendo.kaluga.bytes.schema.Field
import com.splendo.kaluga.bytes.schema.Frame
import com.splendo.kaluga.bytes.schema.Marking
import com.splendo.kaluga.bytes.schema.Order
import com.splendo.kaluga.bytes.schema.Schema
import com.splendo.kaluga.bytes.schema.Stuffing
import com.splendo.kaluga.bytes.schema.TextEncoding
import com.splendo.kaluga.bytes.schema.TextMarking
import com.splendo.kaluga.bytes.schema.Type
import com.splendo.kaluga.bytes.strings.Encoding
import com.splendo.kaluga.bytes.strings.StringEncodingSettings
import com.splendo.kaluga.bytes.stuffing.ByteStuffingScheme
import com.splendo.kaluga.bytes.schema.Layout as SchemaLayout

/**
 * Writes the compiled layouts of a module as a [Schema], the `kaluga-bytes-layout` format, for a codec generator in
 * another language to read. The schema is the resolved model as [com.splendo.kaluga.bytes.layout.LayoutCompiler]
 * leaves it, with what the model flattens recovered from the declarations: a nested layout is written once as a
 * definition every use refers to, as is an enumeration, and the properties every option of a sealed layout
 * inherits from one super-interface are its `base`. KDoc travels as `doc`.
 *
 * Names are the simple names of the layouts and enumerations; where two share one, both take their
 * nested name (`Outer.Inner`), and where that clashes too, their qualified name. A type compiled in more than one
 * way, under another byte order or frame, gets a numbered definition per further way (`Name#2`).
 *
 * @param named the enumerations the schema writes as definitions, which take part in the naming.
 */
internal class SchemaExporter private constructor(private val index: LayoutIndex, private val source: String, named: Collection<KSClassDeclaration>) {

    // The options of a sealed layout by serial name, its sub-layouts and its hand-written options alike.
    private val layoutsByName: Map<String, Layout> = (index.all + index.all.flatMap { it.sealedLeaves }).associateBy { it.serialName }
    private val shortNames: Map<String, String> = shortNames((index.all.map { it.declaration } + named).distinctBy { it.qualifiedName?.asString() })

    /** The enumerations met, by qualified name. */
    private val namedTypes = HashMap<String, KSClassDeclaration>()

    private class NamedDefinition(val name: String, val body: Definition)

    /**
     * One definition of [owner]: the fingerprint is the dump of the field without its placement in a parent, or for
     * an enumeration the definition written for it.
     */
    private data class DefinitionKey(val owner: String, val fingerprint: Any)

    private val definitions = LinkedHashMap<DefinitionKey, NamedDefinition>()
    private val definitionNames = mutableSetOf<String>()

    private class Base(val name: String, val count: Int)

    private fun write(roots: List<Layout>, compiled: Map<Layout, FieldLayout>, skipped: (Layout, LayoutDeclarationException) -> Unit): String {
        val bodies = roots.sortedBy { shortName(it) }.mapNotNull { layout ->
            val field = compiled.getValue(layout)
            val definitionsBefore = definitions.keys.toSet()
            val namesBefore = definitionNames.toSet()
            try {
                val type = layout.declaration.asType(emptyList())
                // A sealed layout of hand-written options is an enumeration, written once as the definition any other is.
                val enumeration = (field.type as? TypeLayout.Sealed)?.asOpenEnumeration?.let { namedDefinition(field, type) }
                Triple(layout, definitionKey(layout, field), enumeration?.let { DefinitionReference(it) } ?: definitionBody(layout, field, type))
            } catch (e: LayoutDeclarationException) {
                definitions.keys.retainAll(definitionsBefore)
                definitionNames.retainAll(namesBefore)
                skipped(layout, e)
                null
            }
        }
        val layouts = LinkedHashMap<String, SchemaLayout>()
        bodies.forEach { (layout, key, body) ->
            // A root nested in another root is written once, as that definition.
            layouts[shortName(layout)] = definitions[key]?.let { DefinitionReference(it.name) } ?: body
        }
        return Schema(source, layouts, definitions.values.associate { it.name to it.body }).write()
    }

    /** A root or definition: the layout's doc, its resolved orders and frame, and its type. */
    private fun definitionBody(layout: Layout, field: FieldLayout, type: KSType): Definition = Definition(
        doc = layout.doc,
        order = field.byteOrder.key(),
        valueOrder = field.valueByteOrder.takeIf { it != field.byteOrder }?.key(),
        frame = frame(field.frame),
        type = typeNode(field, type, null),
    )

    /**
     * A field of a structure, an item of a collection or an option: how it sits in its holder, then its type inline,
     * or as the definition a nested layout is written once as.
     */
    private fun fieldNode(field: FieldLayout, position: Int, holder: FieldLayout, name: String, property: LayoutProperty?, type: KSType?): Field {
        (field.type as? TypeLayout.OtherFlags)?.let { return otherFlagsField(it, field, position, name, property) }
        // A sealed layout that is an open enumeration is written as the enumeration definition, as a hand-rolled one is.
        val nested = type?.let { layoutOf(it) }?.takeIf { field.type.let { kind -> kind is TypeLayout.Structure || (kind is TypeLayout.Sealed && kind.asOpenEnumeration == null) } }
        val named = if (nested == null) type?.let { namedDefinition(field, it) } else null
        val referenced = nested != null || named != null
        // An open enumeration is the number its discriminator is read as, in that number's order.
        val enumeration = (field.type as? TypeLayout.Sealed)?.asOpenEnumeration
        val order = enumeration?.byteOrder ?: field.byteOrder
        val valueOrder = enumeration?.byteOrder ?: field.valueByteOrder
        val definition = if (nested != null) definition(definitionKey(nested, field)) { definitionBody(nested, field, type) }.name else named
        return Field(
            name = name,
            doc = property?.doc,
            index = field.index.takeIf { it != position },
            bits = if (field.bitIndex >= 0) listOf(field.bitIndex, field.bitWidth) else null,
            // A value follows the values around it unless it says otherwise; a structure or collection always states its own direction.
            order = order.takeIf { !referenced && (it != holder.valueByteOrder || field.type.isStructural) }?.key(),
            valueOrder = valueOrder.takeIf { !referenced && it != order }?.key(),
            nullable = field.isNullable,
            presentWhen = field.presenceFlagIndices,
            trailing = field.isTrailing,
            reserved = if (field.reservedBefore != 0 || field.reservedAfter != 0) listOf(field.reservedBefore, field.reservedAfter) else null,
            maxLength = maxLength(field),
            definition = definition,
            frame = if (definition == null) frame(field.frame) else null,
            type = if (definition == null) typeNode(field, type, property) else null,
        )
    }

    /**
     * The definition an enumeration of [type] is written once as, named after its class and documented
     * by its KDoc, or null where the field spells it out: an enumeration packed into the flag header holds its ordinal
     * in the field's bits, a place no definition has. A reference carries no order, so the definition states the order
     * its integer is read in where that is wider than a byte.
     */
    private fun namedDefinition(field: FieldLayout, type: KSType): String? {
        val declaration: KSClassDeclaration
        val bytes: Int
        val order: ByteOrder
        val node: Type
        when (val layout = field.type) {
            is TypeLayout.Enumeration -> {
                if (field.bitIndex >= 0) return null
                declaration = enumDeclaration(type) ?: return null
                node = enumeration(layout, field, declaration)
                bytes = layout.values.values.first().array.size
                order = field.valueByteOrder
            }

            is TypeLayout.Sealed -> {
                val enumeration = layout.asOpenEnumeration ?: return null
                declaration = sealedDeclaration(type) ?: return null
                node = openEnumeration(enumeration, declaration)
                bytes = enumeration.discriminator.supportedLengths.single().bytes
                order = enumeration.byteOrder
            }

            else -> return null
        }
        val body = Definition(
            doc = declaration.docString?.normalizedDoc(),
            order = order.takeIf { bytes > 1 }?.key(),
            frame = frame(field.frame),
            type = node,
        )
        val owner = declaration.qualifiedName!!.asString()
        namedTypes[owner] = declaration
        return definition(DefinitionKey(owner, body)) { body }.name
    }

    private fun maxLength(field: FieldLayout): Int? = when (val type = field.type) {
        is TypeLayout.Text -> type.settings.maxLength
        is TypeLayout.ListLayout -> type.settings.maxLength
        is TypeLayout.MapLayout -> type.settings.maxLength
        else -> null
    }

    private fun typeNode(field: FieldLayout, type: KSType?, property: LayoutProperty?): Type = when (val layout = field.type) {
        is TypeLayout.Bool -> Type.Bool

        is TypeLayout.Numeric -> numeric(layout.settings, forceUnsigned = false)

        is TypeLayout.OtherFlags -> otherFlags(layout)

        is TypeLayout.Discriminator -> Type.Discriminator(lengths(layout.settings.supportedLengths), layout.settings.signed)

        is TypeLayout.Text -> Type.Text(layout.settings.encoding.key(), textMarking(layout.settings.endMarking))

        is TypeLayout.Character -> Type.Character(layout.encoding.key())

        is TypeLayout.Enumeration -> enumeration(layout, field, type?.let { enumDeclaration(it) })

        is TypeLayout.Structure -> structure(type?.let { layoutOf(it) }, layout.fields, field, base = null)

        is TypeLayout.ListLayout -> {
            val itemType = type?.let { itemType(it) }
            Type.ListOf(
                marking = collectionMarking(layout.settings.lengthMarking),
                delta = delta(layout.settings),
                nullIfEmpty = layout.settings.nullIfEmpty,
                stuffing = layout.settings.byteStuffing?.let { stuffing(it) },
                item = itemNode(layout.item, 0, field, "0", itemType, property, bytes = type?.isByteArray() == true || itemType?.isByte() == true),
            )
        }

        is TypeLayout.MapLayout -> Type.MapOf(
            marking = collectionMarking(layout.settings.lengthMarking),
            delta = delta(layout.settings),
            nullIfEmpty = layout.settings.nullIfEmpty,
            stuffing = layout.settings.byteStuffing?.let { stuffing(it) },
            key = itemNode(layout.key, 0, field, "0", type?.argument(0), property, bytes = false),
            value = itemNode(layout.value, 1, field, "1", type?.argument(1), property, bytes = false),
        )

        is TypeLayout.Sealed -> layout.asOpenEnumeration?.let { openEnumeration(it, type?.let { sealedDeclaration(it) }) } ?: sealed(layout, type?.let { layoutOf(it) })

        is TypeLayout.Open -> Type.Open(
            discriminators = discriminators(layout.discriminators),
            options = layout.options.mapIndexed { position, option -> fieldNode(option, position, field, optionName(option.name), null, null) },
        )

        is TypeLayout.Contextual -> Type.Contextual(layout.elements.mapIndexed { position, element -> fieldNode(element, position, field, element.name, null, null) })
    }

    // The items of a ByteArray, or of another collection of Byte, are octets unless the property says they are numbers.
    private fun itemNode(item: FieldLayout, position: Int, holder: FieldLayout, name: String, type: KSType?, property: LayoutProperty?, bytes: Boolean): Field {
        val node = fieldNode(item, position, holder, name, null, type)
        val settings = (item.type as? TypeLayout.Numeric)?.settings
        return if (bytes && property?.isSigned != true && settings != null) node.copy(type = numeric(settings, forceUnsigned = true)) else node
    }

    private fun numeric(settings: NumericSettings, forceUnsigned: Boolean): Type {
        val lengths = lengths(settings.supportedLengths)
        return when (settings) {
            is NumericSettings.Natural -> {
                val flagBits = settings.inFlagsBits
                Type.Natural(flagBits = flagBits, lengths = lengths.takeIf { flagBits == null }, signed = settings.signed && !forceUnsigned)
            }

            is NumericSettings.Scalar -> Type.Scalar(lengths, settings.signed, settings.multiplier, settings.decimalExponent, settings.binaryExponent, settings.offset)

            is NumericSettings.Decimal -> Type.Decimal(lengths)

            is NumericSettings.MedFloat -> Type.MedFloat(lengths)

            is NumericSettings.RangeEncoded -> Type.Range(lengths, settings.min, settings.max)
        }
    }

    /**
     * A closed enumeration of the integer its bytes spell in the field's order; one packed into the flag header holds
     * its ordinal there and names no integer definition.
     */
    private fun enumeration(layout: TypeLayout.Enumeration, field: FieldLayout, declaration: KSClassDeclaration?): Type {
        val docs = declaration?.declarations?.filterIsInstance<KSClassDeclaration>()?.filter { it.classKind == ClassKind.ENUM_ENTRY }
            ?.associate { (it.annotations.serialNameOverride() ?: it.simpleName.asString()) to it.docString?.normalizedDoc() }.orEmpty()
        val packed = field.bitIndex >= 0
        val definition = if (packed) {
            null
        } else {
            val width = layout.values.values.map { it.array.size }.distinct().singleOrNull()?.takeIf { it > 0 }
            val named = layout.entries.any { entry -> layout.values[entry.index]?.array?.contentEquals(entry.name.encodeToByteArray()) == true }
            if (width == null || named) {
                throw LayoutDeclarationException(
                    "The schema cannot describe the enum of '${field.name}', whose entries are identified by the bytes of their names; " +
                        "give it @ByOrdinal or every entry a @SerializedByteValue",
                    declaration,
                )
            }
            naturalDefinition(width, signed = false)
        }
        val values = layout.entries.map { entry ->
            val value = if (packed) entry.index.toLong() else layout.values.getValue(entry.index).integer(field.valueByteOrder)
            Type.Enumeration.Entry(entry.name, docs[entry.name], value)
        }
        return Type.Enumeration(definition, open = false, values)
    }

    /**
     * An open enumeration: the integer definition its discriminator is read as, and the value of each object with its
     * doc. A value the objects do not spell is the fallback's, kept as it is.
     */
    private fun openEnumeration(enumeration: TypeLayout.OpenEnumeration, declaration: KSClassDeclaration?): Type {
        val subtypes = declaration?.getSealedSubclasses()
            ?.associateBy { it.annotations.serialNameOverride() ?: it.qualifiedName?.asString() }.orEmpty()
        val signed = enumeration.discriminator.signed
        val definition = naturalDefinition(enumeration.discriminator.supportedLengths.single().bytes, signed)
        val values = enumeration.values.map { (serialName, bytes) ->
            val subtype = subtypes[serialName]
            Type.Enumeration.Entry(
                name = subtype?.simpleName?.asString() ?: serialName.substringAfterLast('.'),
                doc = subtype?.docString?.normalizedDoc(),
                value = bytes.array.discriminatorValue(enumeration.byteOrder, signed),
            )
        }
        return Type.Enumeration(definition, open = true, values)
    }

    /**
     * An `@OtherFlags` property: a field like any other, but for its place, the flag header bits no other field
     * claims, which it reads as the integer definition of its width. As it is the header it has no `bits` and no order.
     */
    private fun otherFlagsField(type: TypeLayout.OtherFlags, field: FieldLayout, position: Int, name: String, property: LayoutProperty?): Field =
        Field(name = name, doc = property?.doc, index = field.index.takeIf { it != position }, type = otherFlags(type))

    private fun otherFlags(type: TypeLayout.OtherFlags): Type = Type.OtherFlags(naturalDefinition(type.length.bytes, signed = false))

    private fun structure(layout: Layout?, fields: List<FieldLayout>, field: FieldLayout, base: Base?): Type {
        val skipped = base?.count ?: 0
        return Type.Structure(
            base = base?.name,
            fields = fields.drop(skipped).mapIndexed { position, child ->
                val property = layout?.properties?.getOrNull(position + skipped)
                fieldNode(child, position + skipped, field, child.name, property, property?.type)
            },
        )
    }

    private fun collectionMarking(marking: CollectionSettings.LengthMarking): CollectionMarking = when (marking) {
        is CollectionSettings.Unmarked -> Marking.Unmarked

        is CollectionSettings.FixedCount -> Marking.FixedCount(marking.count)

        is CollectionSettings.NumericLength -> Marking.Count(lengths(marking.supportedLengths))

        is CollectionSettings.LengthPrefix -> when (val prefix = marking.endMarking) {
            is StringEncodingSettings.LengthPrefix.ByteLength -> Marking.Prefix8
            is StringEncodingSettings.LengthPrefix.ShortLength -> Marking.Prefix16
            is StringEncodingSettings.LengthPrefix.WithOverflow -> Marking.PrefixOverflow(prefix.sentinel.hex())
        }

        is CollectionSettings.TerminalMarked -> Marking.Terminated(marking.terminator.hex())

        is CollectionSettings.FlagIndexedLength -> Marking.FlagCount(marking.bits)
    }

    private fun delta(settings: CollectionSettings): Delta? = settings.deltaCoding?.let { Delta(it.step.bytes * Byte.SIZE_BITS) }

    private fun sealed(layout: TypeLayout.Sealed, sealedLayout: Layout?): Type {
        val value = layout.elements[1]
        val leaves = value.type.children.map { child -> layoutsByName[child.name] to child }
        val base = sealedLayout?.let { sharedBase(leaves) }
        return Type.Sealed(
            lengthPrefix = layout.lengthPrefix?.let {
                when (it) {
                    is StringEncodingSettings.LengthPrefix.ByteLength -> Type.Sealed.LengthPrefix.BYTE
                    is StringEncodingSettings.LengthPrefix.ShortLength -> Type.Sealed.LengthPrefix.SHORT
                    is StringEncodingSettings.LengthPrefix.WithOverflow -> Type.Sealed.LengthPrefix.OVERFLOW
                }
            },
            flagBits = layout.inFlagsBits,
            base = base?.name,
            fallback = layout.fallback?.let { optionName(it) },
            fallbackOwnsDiscriminator = layout.fallbackOwnsDiscriminator,
            sizeDispatch = layout.sizeDispatch.takeIf { it.isNotEmpty() }?.mapValues { (_, name) -> optionName(name) },
            sizeFallback = layout.sizeFallback?.let { optionName(it) },
            discriminators = discriminators(layout.discriminators),
            options = leaves.mapIndexed { position, (leaf, child) ->
                Field(
                    name = optionName(child.name),
                    doc = leaf?.doc,
                    index = child.index.takeIf { it != position },
                    frame = frame(child.frame),
                    type = structure(leaf, (child.type as TypeLayout.Structure).fields, child, base),
                )
            },
        )
    }

    private fun discriminators(discriminators: Map<String, ByteArrayHolder>): Map<String, String> =
        discriminators.entries.associate { (name, bytes) -> optionName(name) to bytes.hex() }

    /**
     * The base of a sealed layout: the leading properties every option inherits from the super-interfaces they all
     * implement, compiled the same in each. They are written once as a struct definition the options refer to, so a
     * reader can take them from any option without knowing which. The base holds whole fields a reader can stop after,
     * so none of them is trailing or runs to the end, and no option widens the flag header beyond the base's.
     */
    private fun sharedBase(leaves: List<Pair<Layout?, FieldLayout>>): Base? {
        if (leaves.size < 2 || leaves.any { it.first == null }) return null
        val layouts = leaves.map { it.first!! }
        val fields = leaves.map { (it.second.type as TypeLayout.Structure).fields }
        val common = layouts.map { superInterfaces(it.declaration).map { declaration -> declaration.qualifiedName!!.asString() }.toSet() }
            .reduce { a, b -> a intersect b }
        if (common.isEmpty()) return null
        // The leading run of properties every subtype inherits from the interfaces they share.
        var count = layouts.minOf { layout -> layout.properties.takeWhile { it.declaredIn?.qualifiedName?.asString() in common }.size }
        while (count > 0 && fields.any { it.size < count || it[count - 1].dump() != fields.first()[count - 1].dump() }) count--
        val base = fields.first().take(count)
        if (count == 0 || base.any { it.isTrailing || it.runsToEnd() }) return null
        val baseHeader = base.maxOf {
            maxOf(if (it.bitIndex >= 0) it.bitIndex + it.bitWidth else 0, it.presenceFlagIndices.maxOrNull()?.plus(1) ?: 0, (it.type as? TypeLayout.OtherFlags)?.bits ?: 0)
        }
        if (leaves.any { (it.second.headerBits + 7) / 8 > (baseHeader + 7) / 8 }) return null
        val names = base.map { it.name }
        val declaring = superInterfaces(layouts.first().declaration).firstOrNull { it.qualifiedName!!.asString() in common && interfaceProperties(it) == names }
            ?: layouts.first().properties.first().declaredIn!!
        val key = DefinitionKey(declaring.qualifiedName!!.asString(), base.joinToString("") { it.dump() })
        val first = leaves.first().second
        val definition = definition(key) {
            Definition(
                doc = declaring.docString?.normalizedDoc(),
                order = first.byteOrder.key(),
                valueOrder = first.valueByteOrder.takeIf { it != first.byteOrder }?.key(),
                type = structure(layouts.first(), base, first, base = null),
            )
        }
        return Base(definition.name, count)
    }

    private fun FieldLayout.runsToEnd(): Boolean = when (val type = type) {
        is TypeLayout.Text -> type.settings.endMarking is StringEncodingSettings.NoMarking
        is TypeLayout.ListLayout -> type.settings.lengthMarking is CollectionSettings.Unmarked
        is TypeLayout.MapLayout -> type.settings.lengthMarking is CollectionSettings.Unmarked
        is TypeLayout.Structure -> (frame.byteStuffing != null && frame.byteStuffingTerminator == null) || type.fields.any { it.isTrailing || it.runsToEnd() }
        is TypeLayout.Sealed -> type.sizeDispatch.isNotEmpty() || type.sizeFallback != null || (type.lengthPrefix == null && type.elements[1].runsToEnd())
        is TypeLayout.Open, is TypeLayout.Contextual -> type.children.any { it.runsToEnd() }
        else -> false
    }

    /** The interfaces [declaration] extends, nearest first, that are neither layouts nor sealed. */
    private fun superInterfaces(declaration: KSClassDeclaration): List<KSClassDeclaration> = buildList {
        fun visit(declaration: KSClassDeclaration) {
            declaration.superTypes.mapNotNull { it.resolve().declaration as? KSClassDeclaration }
                .filter { it.classKind == ClassKind.INTERFACE && Modifier.SEALED !in it.modifiers && index[it] == null }
                .forEach { if (add(it)) visit(it) }
        }
        visit(declaration)
    }

    private fun interfaceProperties(declaration: KSClassDeclaration): List<String> {
        val names = LinkedHashSet<String>()
        fun collect(declaration: KSClassDeclaration) {
            declaration.superTypes.mapNotNull { it.resolve().declaration as? KSClassDeclaration }.filter { it.classKind == ClassKind.INTERFACE }.forEach(::collect)
            declaration.declarations.filterIsInstance<KSPropertyDeclaration>().filter { it.isAbstract() }.forEach { names += it.simpleName.asString() }
        }
        collect(declaration)
        return names.toList()
    }

    // A layout or an enumeration owns its name; a base interface or an integer definition steps aside from every such name.
    private fun definition(key: DefinitionKey, body: () -> Definition): NamedDefinition = definitions.getOrPut(key) {
        val preferred = shortNames[key.owner] ?: key.owner.substringAfterLast('.')
        val reserved = if (key.owner in shortNames) definitionNames else definitionNames + shortNames.values
        val name = generateSequence(1) { it + 1 }.map { if (it == 1) preferred else "$preferred#$it" }.first { it !in reserved }
        definitionNames += name
        NamedDefinition(name, body())
    }

    private fun definitionKey(layout: Layout, field: FieldLayout) = DefinitionKey(layout.qualifiedName, fingerprint(field))

    // What the field is apart from where it sits: a nested layout is the same definition wherever its placement differs only.
    private fun fingerprint(field: FieldLayout): String = field.copy(
        name = "",
        index = 0,
        bitIndex = -1,
        bitWidth = 0,
        isNullable = false,
        presenceFlagIndices = emptyList(),
        reservedBefore = 0,
        reservedAfter = 0,
        isTrailing = false,
    ).dump()

    private fun naturalDefinition(bytes: Int, signed: Boolean): String {
        val name = (if (signed) "i" else "u") + bytes * Byte.SIZE_BITS
        return definition(DefinitionKey(name, name)) { Definition(type = Type.Natural(lengths = listOf(bytes * Byte.SIZE_BITS), signed = signed)) }.name
    }

    private fun shortName(layout: Layout): String = shortNames.getValue(layout.qualifiedName)

    // A hand-written option is never a definition, so its simple name only has to tell it apart within its sealed type.
    private fun optionName(serialName: String): String =
        layoutsByName[serialName]?.takeIf { it.option != null }?.declaration?.simpleName?.asString() ?: shortNames[serialName] ?: serialName

    private fun layoutOf(type: KSType): Layout? = declarationOf(type) { index[it] != null }?.let { index[it] }

    private fun enumDeclaration(type: KSType): KSClassDeclaration? = declarationOf(type) { it.classKind == ClassKind.ENUM_CLASS }

    private fun sealedDeclaration(type: KSType): KSClassDeclaration? = declarationOf(type) { HandRolledSealed.isSealed(it) }

    /** The class of [type] that is [wanted], or that a value class of [type] wraps, as the compiled layout forwards to it. */
    private fun declarationOf(type: KSType, wanted: (KSClassDeclaration) -> Boolean): KSClassDeclaration? {
        val expanded = index.types.expand(type).makeNotNullable()
        val declaration = expanded.declaration as? KSClassDeclaration ?: return null
        if (wanted(declaration)) return declaration
        if (Modifier.VALUE !in declaration.modifiers && Modifier.INLINE !in declaration.modifiers) return null
        val wrapped = declaration.primaryConstructor?.parameters?.singleOrNull()?.name
        val property = declaration.getDeclaredProperties().firstOrNull { it.simpleName == wrapped } ?: return null
        return declarationOf(property.asMemberOf(expanded), wanted)
    }

    private fun KSType.argument(position: Int): KSType? = index.types.expand(this).arguments.getOrNull(position)?.type?.resolve()

    private fun itemType(type: KSType): KSType? = if (type.isByteArray()) null else type.argument(0)

    private fun KSType.isByteArray(): Boolean = index.types.expand(this).declaration.qualifiedName?.asString() == "kotlin.ByteArray"

    private fun KSType.isByte(): Boolean = index.types.expand(this).declaration.qualifiedName?.asString() == "kotlin.Byte"

    private fun frame(frame: FrameSettings): Frame? {
        if (frame.prefix == null && frame.postfix == null && frame.checksum == null && frame.byteStuffing == null) return null
        return Frame(
            prefix = frame.prefix?.hex(),
            postfix = frame.postfix?.hex(),
            checksum = frame.checksum?.let { checksum(it) },
            stuffing = frame.byteStuffing?.let { stuffing(it) },
            terminator = frame.byteStuffingTerminator?.hex(),
        )
    }

    private fun checksum(spec: ChecksumSpec): Checksum =
        Checksum(spec.width, spec.polynomial.toString(16), spec.init.toString(16), spec.xorOut.toString(16), spec.reflectIn, spec.reflectOut)

    private fun stuffing(scheme: ByteStuffingScheme): Stuffing = when (scheme) {
        is ByteStuffingScheme.CSafe -> Stuffing.CSafe(scheme.escapeByte.hex(), scheme.mask.hex())

        is ByteStuffingScheme.Xor -> Stuffing.Xor(
            escape = scheme.escapeByte.hex(),
            delimiter = scheme.delimiter.hex(),
            additional = scheme.additionalEscapedBytes.sorted().map { it.hex() },
            key = scheme.xorKey.hex(),
        )

        is ByteStuffingScheme.Slip -> Stuffing.Slip(scheme.end.hex(), scheme.escapeByte.hex(), scheme.escapedEnd.hex(), scheme.escapedEsc.hex())

        is ByteStuffingScheme.Cobs -> Stuffing.Cobs
    }

    private fun textMarking(marking: StringEncodingSettings.EndMarking): TextMarking = when (marking) {
        is StringEncodingSettings.LengthPrefix.ByteLength -> Marking.Prefix8
        is StringEncodingSettings.LengthPrefix.ShortLength -> Marking.Prefix16
        is StringEncodingSettings.LengthPrefix.WithOverflow -> Marking.PrefixOverflow(marking.sentinel.hex())
        is StringEncodingSettings.NullTerminated -> Marking.NullTerminated(marking.optionalTerminator)
        is StringEncodingSettings.Terminated -> Marking.Terminated(marking.terminator.hex())
        is StringEncodingSettings.ByteStuffed -> Marking.Stuffed(stuffing(marking.scheme), marking.terminator.hex())
        is StringEncodingSettings.NoMarking -> Marking.Unmarked
        is StringEncodingSettings.FixedLength -> Marking.Fixed(marking.length)
    }

    private val TypeLayout.isStructural: Boolean
        get() = this is TypeLayout.Structure || (this is TypeLayout.Sealed && asOpenEnumeration == null) || this is TypeLayout.ListLayout ||
            this is TypeLayout.MapLayout || this is TypeLayout.Open || this is TypeLayout.Contextual

    private fun lengths(lengths: Collection<Length>): List<Int> = lengths.map { it.bytes * Byte.SIZE_BITS }

    private fun ByteOrder.key(): Order = when (this) {
        ByteOrder.LEAST_SIGNIFICANT_FIRST -> Order.LEAST_SIGNIFICANT_FIRST
        ByteOrder.MOST_SIGNIFICANT_FIRST -> Order.MOST_SIGNIFICANT_FIRST
    }

    private fun Encoding.key(): TextEncoding = when (this) {
        Encoding.UTF_8 -> TextEncoding.UTF_8
        Encoding.ASCII -> TextEncoding.ASCII
        Encoding.ISO_8859_1 -> TextEncoding.ISO_8859_1
        Encoding.UTF_16 -> TextEncoding.UTF_16
    }

    private fun ByteArrayHolder.hex(): String = array.joinToString(" ") { it.hex() }

    private fun Byte.hex(): String = (toInt() and 0xFF).toString(16).padStart(2, '0')

    private fun ByteArrayHolder.integer(order: ByteOrder): Long {
        val bytes = if (order == ByteOrder.LEAST_SIGNIFICANT_FIRST) array.reversedArray() else array
        return bytes.fold(0L) { value, byte -> (value shl 8) or (byte.toLong() and 0xFF) }
    }

    companion object {

        /**
         * The schema of [roots], as [compiled], described as [source]. A root the schema cannot describe is left out,
         * reported to [skipped] with what it holds that the schema has no construct for, and the rest are written.
         */
        fun export(index: LayoutIndex, source: String, roots: List<Layout>, compiled: Map<Layout, FieldLayout>, skipped: (Layout, LayoutDeclarationException) -> Unit): String {
            // Whether an enumeration's simple name clashes, renaming a layout with it, shows only once the layouts are written.
            val probe = SchemaExporter(index, source, emptyList())
            probe.write(roots, compiled) { _, _ -> }
            val named = probe.definitions.keys.mapNotNull { probe.namedTypes[it.owner] }.distinct()
            return SchemaExporter(index, source, named).write(roots, compiled, skipped)
        }

        /**
         * The export name of every type: its simple name, its nested name where two types share a simple name, and
         * its qualified name where the nested names clash too.
         */
        private fun shortNames(declarations: Collection<KSClassDeclaration>): Map<String, String> {
            val simple = declarations.groupBy { it.simpleName.asString() }
            val nested = declarations.groupBy { it.nestedSimpleNames().joinToString(".") }
            return declarations.associate { declaration ->
                val simpleName = declaration.simpleName.asString()
                val nestedName = declaration.nestedSimpleNames().joinToString(".")
                val qualifiedName = declaration.qualifiedName!!.asString()
                qualifiedName to when {
                    simple.getValue(simpleName).size == 1 -> simpleName
                    nested.getValue(nestedName).size == 1 -> nestedName
                    else -> qualifiedName
                }
            }
        }
    }
}
