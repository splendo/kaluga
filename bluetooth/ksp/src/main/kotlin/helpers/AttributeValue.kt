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

package com.splendo.kaluga.bluetooth.ksp.helpers

import com.google.devtools.ksp.getClassDeclarationByName
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotation
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSPropertyDeclaration
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.symbol.KSTypeAlias
import com.google.devtools.ksp.symbol.KSValueArgument
import com.google.devtools.ksp.symbol.Modifier
import com.google.devtools.ksp.symbol.Origin
import com.splendo.kaluga.bluetooth.annotations.DecodeAs
import com.splendo.kaluga.bluetooth.annotations.Decoding
import com.splendo.kaluga.bluetooth.annotations.LayoutAs
import com.splendo.kaluga.bluetooth.ksp.Options
import com.google.devtools.ksp.validate
import com.splendo.kaluga.bytes.annotations.ByteStuffed
import com.splendo.kaluga.bytes.annotations.ByteStuffedCobs
import com.splendo.kaluga.bytes.annotations.ByteStuffedSlip
import com.splendo.kaluga.bytes.annotations.ByteStuffedXor
import com.splendo.kaluga.bytes.annotations.BytesLayout
import com.splendo.kaluga.bytes.annotations.Generate
import com.splendo.kaluga.bytes.annotations.Lacks
import com.splendo.kaluga.bytes.annotations.MissingFeature
import com.splendo.kaluga.ksp.processor.KspPass
import com.squareup.kotlinpoet.BYTE_ARRAY
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.ParameterizedTypeName.Companion.parameterizedBy
import com.squareup.kotlinpoet.TypeName
import com.squareup.kotlinpoet.ksp.toClassName
import com.squareup.kotlinpoet.ksp.toTypeName

/**
 * How the value of a characteristic or descriptor property becomes the bytes of the attribute, and back.
 */
internal sealed class AttributeValue {

    /** The type the generated API reads, writes and notifies. */
    abstract val typeName: TypeName

    /**
     * The type a read or a notification of the value is reported as, which is [typeName] unless the value is decoded
     * [Decoding.SAFE] and bytes that do not hold it are reported rather than raised.
     */
    open val readTypeName: TypeName get() = typeName

    /** Whether bytes that do not hold the value are reported rather than raised. */
    open val isSafelyDecoded: Boolean get() = false

    /** Whether converting the value needs the `BytesFormat` the generated classes are given. */
    open val needsFormat: Boolean get() = false

    /** The value held by the attribute bytes [bytes]. */
    abstract fun decode(bytes: CodeBlock): CodeBlock

    /** The attribute bytes holding [value]. */
    abstract fun encode(value: CodeBlock): CodeBlock

    /** The attribute bytes holding [value], from [offset] on, as a long read asks for them. */
    open fun encode(value: CodeBlock, offset: String): CodeBlock = CodeBlock.of("%L.$DROP($offset).$TO_BYTE_ARRAY()", encode(value))

    /** A `ByteArray`, the bytes themselves. */
    data object Bytes : AttributeValue() {
        override val typeName: TypeName = BYTE_ARRAY
        override fun decode(bytes: CodeBlock): CodeBlock = bytes
        override fun encode(value: CodeBlock): CodeBlock = value
    }

    /**
     * A `@BytesLayout` read and written in place through the zero-copy view the bytes processor generates for it,
     * [typeName], which wraps the attribute's own array.
     */
    data class View(override val typeName: ClassName) : AttributeValue() {
        override fun decode(bytes: CodeBlock): CodeBlock = CodeBlock.of("%T(%L)", typeName, bytes)
        override fun encode(value: CodeBlock): CodeBlock = CodeBlock.of("%L.bytes", value)

        // Most reads start at 0, which then hands out the view's array as it is.
        override fun encode(value: CodeBlock, offset: String): CodeBlock = CodeBlock.of("if ($offset == 0) %L else %L", encode(value), super.encode(value, offset))

        /** The bytes written so far as a value, failing as `BytesFormat` does while more are to come. */
        fun wrap(bytes: CodeBlock): CodeBlock = CodeBlock.of("%T.wrap(%L)", typeName, bytes)
    }

    /** Any other value, encoded by [serializer] through the `BytesFormat` and decoded by it as [decoding] says. */
    data class Serialized(override val typeName: TypeName, val serializer: CodeBlock, val decoding: Decoding = Decoding.STRICT) : AttributeValue() {
        override val needsFormat: Boolean get() = true

        override val isSafelyDecoded: Boolean get() = decoding == Decoding.SAFE

        override val readTypeName: TypeName get() = if (isSafelyDecoded) References.Bluetooth.Serialization.bytesResult.parameterizedBy(typeName) else typeName

        // `safeDecode` is an extension of the format, so it is named as a member for the import it needs.
        override fun decode(bytes: CodeBlock): CodeBlock = if (isSafelyDecoded) {
            CodeBlock.of("$FORMAT.%M(%L, %L)", References.Bluetooth.Serialization.safeDecode, serializer, bytes)
        } else {
            CodeBlock.of("$FORMAT.$DECODE_FROM_BYTE_ARRAY(%L, %L)", serializer, bytes)
        }

        override fun encode(value: CodeBlock): CodeBlock = CodeBlock.of("$FORMAT.$ENCODE_TO_BYTE_ARRAY(%L, %L)", serializer, value)
    }
}

/** How the value of this property becomes the bytes of its attribute, and how those bytes are decoded back. */
internal fun KSPropertyDeclaration.attributeValue(options: Options): AttributeValue = options.layoutViews.attributeValueOf(this, options.defaultDecoding)

/**
 * Finds the `@BytesLayout` interfaces among the value types, what the bytes processor generated of each, and whether
 * each value is handled as its VIEW or its DATA.
 *
 * Which generations a layout has is read from which of its classes exist: on the classpath for a layout of another
 * module, and for one of this module among the sources the bytes processor wrote in an earlier round, which
 * [writtenByBytesProcessor] waits for. A view that exists but cannot do what a Bluetooth value needs carries the bytes
 * processor's `@Lacks`. Before its classes exist, a layout of this module has what its annotation, or else
 * [defaultGenerate], the `generate` option the bytes plugin passes to every processor of the module, says, and its view
 * is known not to hold the encoded bytes when the layout is byte-stuffed as a whole. The generated classes are referred
 * to by the names the bytes processor gives them.
 *
 * A value is handled as the first generation its `@LayoutAs` names, by default its view and else its DATA, that has
 * what a Bluetooth value needs: an implementation, and for a view the attribute's bytes in place. A single generation
 * is strict. A type alias of a layout is that layout. What is wrong with a value is reported on its property.
 *
 * @param skipUnsupportedViews the bytes plugin's `skipUnsupportedViews` option, which it always passes; null when the
 *   bytes plugin is not applied.
 * @param writtenByBytesProcessor the qualified names of the layouts of this module the bytes processor wrote the classes
 *   of in an earlier round: such a layout generated those of its classes that are there, as one of another module does.
 * @param registryPrefix the bytes plugin's `registryPrefix` option, which starts the name of the registry the bytes
 *   processor writes in each package, noting the views it skipped there.
 */
class LayoutViews internal constructor(
    private val resolver: Resolver,
    private val defaultGenerate: Set<String>,
    private val skipUnsupportedViews: String?,
    private val writtenByBytesProcessor: Set<String>,
    private val registryPrefix: String,
    private val logger: KSPLogger,
) {

    /** Why a generation of a layout cannot handle a Bluetooth value, completing "its VIEW ...". */
    private sealed class Unusable(val phrase: String) {
        class NotGenerated(isOwn: Boolean) : Unusable(if (isOwn) "is not generated" else "was not generated in its module")

        // The bytes processor gives the reason in its warning and in the registry of the layout's package.
        class Skipped(layout: String, registry: String) :
            Unusable("was not generated; the bytes processor's warning on $layout in this build and the generated $registry say why")
        class NotInPlace(reason: String) : Unusable("cannot read an attribute's bytes in place: $reason")
    }

    private class Layout(
        val qualifiedName: String,
        val interfaceName: ClassName,
        val view: ClassName,
        val data: ClassName,
        val isOwn: Boolean,
        val unusable: Map<Generate, Unusable?>,
    ) {
        val generated: List<Generate> get() = Generate.entries.filter { unusable[it] !is Unusable.NotGenerated && unusable[it] !is Unusable.Skipped }
    }

    private val layouts = mutableMapOf<String, Layout>()
    private val values = mutableMapOf<String, AttributeValue?>()
    private val attributeValues = mutableMapOf<String, AttributeValue>()

    /**
     * The qualified names of the layouts of this module the bytes processor writes the classes of in this round, so that
     * this processor reads them in the next. The bytes processor writes a file in every round in which it has layouts
     * of its own, so that next round comes.
     */
    internal fun writtenByBytesProcessor(pass: KspPass): Set<String> {
        if (skipUnsupportedViews == null) return emptySet()
        val annotated = resolver.getSymbolsWithAnnotation(BYTES_LAYOUT).toList()
        // The bytes processor defers every layout while one of them waits for a type still to be generated.
        if (annotated.any { !it.validate() }) return emptySet()
        return annotated.filterIsInstance<KSClassDeclaration>().filter { it.classKind == ClassKind.INTERFACE && pass.owns(it) }.mapNotNull { it.qualifiedName?.asString() }.toSet()
    }

    /**
     * How the value of [property] becomes the bytes of its attribute, decoded by its [DecodeAs] or else [defaultDecoding].
     *
     * Every builder of the property asks for its value, so it is resolved, and what is wrong with it reported, once.
     */
    internal fun attributeValueOf(property: KSPropertyDeclaration, defaultDecoding: Decoding): AttributeValue {
        val propertyName = property.qualifiedName?.asString() ?: property.simpleName.asString()
        attributeValues[propertyName]?.let { return it }
        val type = property.type.resolve()
        val typeName = type.toTypeName()
        val value = valueOf(property, type) ?: when (typeName) {
            BYTE_ARRAY -> AttributeValue.Bytes
            else -> AttributeValue.Serialized(typeName, typeName.serializer())
        }
        return decoded(value, property, propertyName, defaultDecoding).also { attributeValues[propertyName] = it }
    }

    /** [value] decoded as its [DecodeAs] asks, reporting the annotation on a value that is not decoded at all. */
    private fun decoded(value: AttributeValue, property: KSPropertyDeclaration, propertyName: String, defaultDecoding: Decoding): AttributeValue {
        val annotation = property.annotations.firstOrNull { it.qualifiedName() == DECODE_AS }
        val named = annotation?.argument(DECODING)?.enumEntries()?.singleOrNull()
        val asked = named?.let { name -> Decoding.entries.firstOrNull { it.name == name } }
        if (value is AttributeValue.Serialized) {
            return value.copy(decoding = asked ?: defaultDecoding)
        }
        // A value that is never decoded cannot be decoded SAFE; only an explicit ask is wrong, a module default is not.
        if (asked == Decoding.SAFE) {
            error(notDecoded(propertyName, value), property)
        }
        return value
    }

    private fun notDecoded(propertyName: String, value: AttributeValue): String {
        val what = when (value) {
            is AttributeValue.View -> "is handled as the ${Generate.VIEW} of its layout, which reads the attribute's bytes in place rather than decoding them"
            else -> "is typed as ByteArray, which is the attribute's bytes themselves rather than a value decoded from them"
        }
        val instead = when (value) {
            is AttributeValue.View -> "Name Generate.${Generate.DATA} in @LayoutAs to have it decoded, or remove @DecodeAs"
            else -> "Remove @DecodeAs"
        }
        return "$propertyName is annotated @DecodeAs(Decoding.${Decoding.SAFE}), but it $what, so there is nothing that can reject its bytes. $instead"
    }

    internal fun valueOf(property: KSPropertyDeclaration, type: KSType): AttributeValue? {
        val propertyName = property.qualifiedName?.asString() ?: property.simpleName.asString()
        // Every builder of the property asks for its value, so what is wrong with it is reported once.
        if (propertyName in values) return values[propertyName]
        return resolve(property, propertyName, type).also { values[propertyName] = it }
    }

    private fun resolve(property: KSPropertyDeclaration, propertyName: String, type: KSType): AttributeValue? {
        val layoutAs = property.annotations.firstOrNull { it.qualifiedName() == LAYOUT_AS }
        val expanded = type.withoutAliases()
        val declaration = (expanded.declaration as? KSClassDeclaration)?.takeIf { it.classKind == ClassKind.INTERFACE }
        val annotation = declaration?.annotations?.firstOrNull { it.qualifiedName() == BYTES_LAYOUT }
        val qualifiedName = declaration?.qualifiedName?.asString()
        if (declaration == null || annotation == null || qualifiedName == null) {
            if (layoutAs != null) {
                error(
                    "$propertyName is annotated @LayoutAs, but its type ${type.declaration.qualifiedName?.asString() ?: type} is not a @BytesLayout " +
                        "interface, which is what has a VIEW or DATA to handle a value as. Remove @LayoutAs, or type the value by a layout",
                    property,
                )
            }
            return null
        }
        if (expanded.isMarkedNullable) {
            error(
                "$propertyName is typed by the nullable layout $qualifiedName?, but a layout-typed value cannot be nullable: " +
                    "the layout is the attribute's bytes, which hold no null. Type it as ${declaration.simpleName.asString()}; a read that " +
                    "fails already yields null as its valueOrNull, and a part of the value that may be absent belongs in the layout itself",
                property,
            )
            return null
        }
        val names = layoutAs?.generations() ?: DEFAULT_GENERATIONS.map { it.name }
        val asked = layoutAs?.let { "@LayoutAs(${names.joinToString { name -> "Generate.$name" }})" }
        if (asked != null && names.isEmpty()) {
            error("$propertyName is annotated @LayoutAs without a generation. Name Generate.VIEW or Generate.DATA, or both in order of preference", property)
            return null
        }
        names.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.firstOrNull()?.let { repeated ->
            error("$propertyName names Generate.$repeated more than once in $asked. Name each generation once, in order of preference", property)
            return null
        }
        val generations = names.mapNotNull { name -> Generate.entries.firstOrNull { it.name == name } }
        val layout = layouts.getOrPut(qualifiedName) { layout(declaration, annotation, qualifiedName) }
        return when (generations.firstOrNull { layout.unusable[it] == null }) {
            Generate.VIEW -> AttributeValue.View(layout.view)

            Generate.DATA -> AttributeValue.Serialized(layout.interfaceName, CodeBlock.of("%T.$INTERFACE_SERIALIZER", layout.data))

            null -> {
                error(unusable(propertyName, layout, generations, asked), property)
                null
            }
        }
    }

    private fun layout(declaration: KSClassDeclaration, annotation: KSAnnotation, qualifiedName: String): Layout {
        val interfaceName = declaration.toClassName()
        fun generated(suffix: String) = ClassName(interfaceName.packageName, interfaceName.simpleNames.joinToString("") + suffix)
        val view = generated(if (Modifier.SEALED in declaration.modifiers) FRAME else VIEW)
        val data = generated(DATA)
        val isOwn = declaration.containingFile != null
        val viewClass = resolver.getClassDeclarationByName(view.canonicalName)
        val dataClass = resolver.getClassDeclarationByName(data.canonicalName)
        val declared = if (isOwn) declaredGenerate(annotation) else emptySet()
        val written = !isOwn || qualifiedName in writtenByBytesProcessor
        val notInPlace = when (viewClass) {
            null -> STUFFED_AS_A_WHOLE.takeIf { declaration.annotations.any { it.qualifiedName() in STUFFING } }
            else -> viewClass.lacks(MissingFeature.IN_PLACE_ENCODING)
        }
        val unusable = Generate.entries.associateWith { generation ->
            val generated = if (written) (if (generation == Generate.VIEW) viewClass else dataClass) != null else generation.name in declared
            when {
                !generated && written && generation == Generate.VIEW && generation.name in declared -> Unusable.Skipped(
                    qualifiedName,
                    "${interfaceName.packageName}.$registryPrefix$REGISTRY".removePrefix("."),
                )

                !generated -> Unusable.NotGenerated(isOwn)

                generation == Generate.VIEW && notInPlace != null -> Unusable.NotInPlace(notInPlace)

                else -> null
            }
        }
        return Layout(qualifiedName, interfaceName, view, data, isOwn, unusable)
    }

    /** The reason this generated class gives for lacking [feature] in its `@Lacks`, or null when it does not lack it. */
    private fun KSClassDeclaration.lacks(feature: MissingFeature): String? = annotations.filter { it.qualifiedName() == LACKS }
        .firstOrNull { it.argument(FEATURE)?.enumEntries()?.singleOrNull() == feature.name }?.let { it.argument(REASON)?.value as? String }

    private fun KSAnnotation.argument(name: String): KSValueArgument? = arguments.firstOrNull { it.name?.asString() == name }

    private fun declaredGenerate(annotation: KSAnnotation): Set<String> =
        annotation.argument(GENERATE)?.takeUnless { it.origin == Origin.SYNTHETIC }?.enumEntries()?.toSet() ?: defaultGenerate

    private fun unusable(propertyName: String, layout: Layout, generations: List<Generate>, asked: String?): String {
        val name = layout.qualifiedName
        val single = generations.singleOrNull()?.takeIf { asked != null }
        val reasons = generations.joinToString(", and ") { "its $it ${layout.unusable.getValue(it)!!.phrase}" }
        return when {
            single != null && layout.unusable[single] is Unusable.NotGenerated -> {
                val generated = layout.generated.takeIf { it.isNotEmpty() }?.joinToString(prefix = "only ") ?: "neither DATA nor VIEW"
                val generates = if (layout.isOwn) "$name generates $generated" else "$name, compiled in another module, generated $generated"
                val where = if (layout.isOwn) "" else " in that module"
                "$propertyName is to be handled as the $single of $name by $asked, but $generates. Generate $single for $name$where, or name one it generates in @LayoutAs"
            }

            single != null -> {
                val other = Generate.entries.first { it != single }
                "$propertyName is to be handled as the $single of $name by $asked, but $reasons. Name Generate.$other in @LayoutAs instead, or type the value as ByteArray"
            }

            asked != null ->
                "$propertyName is to be handled as ${generations.joinToString(", else ") { "the $it" }} of $name by $asked, but none of them can be: $reasons. " +
                    "Let $name generate one that can, or type the value as ByteArray"

            else ->
                "$propertyName is typed by $name, which has no VIEW or DATA a Bluetooth value can be read through: $reasons. " +
                    "Let $name generate one that can, or type the value as ByteArray"
        }
    }

    private fun error(message: String, property: KSPropertyDeclaration) {
        logger.error(message, property)
    }

    private fun KSAnnotation.qualifiedName(): String? = annotationType.resolve().declaration.qualifiedName?.asString()

    private fun KSAnnotation.generations(): List<String> = argument(GENERATIONS)?.enumEntries().orEmpty()

    private fun KSValueArgument.enumEntries(): List<String> = ((value as? List<*>) ?: listOfNotNull(value)).mapNotNull {
        (it as? KSType)?.declaration?.simpleName?.asString() ?: (it as? KSClassDeclaration)?.simpleName?.asString()
    }

    // The `?` of a use is on the alias, not on the type the alias names.
    private tailrec fun KSType.withoutAliases(): KSType {
        val alias = declaration as? KSTypeAlias ?: return this
        val target = alias.type.resolve()
        return (if (isMarkedNullable) target.makeNullable() else target).withoutAliases()
    }

    companion object {
        /** The bytes plugin's option for what a layout generates without its own `generate`; the bytes processor's default without it. */
        internal const val GENERATE_OPTION = "generate"

        /** The bytes plugin's option for whether an unsupported view is skipped, which tells it is applied. */
        internal const val SKIP_UNSUPPORTED_VIEWS_OPTION = "skipUnsupportedViews"

        /** The bytes plugin's option starting the name of each registry the bytes processor writes; the processor's default without it. */
        internal const val REGISTRY_PREFIX_OPTION = "registryPrefix"
        internal const val DEFAULT_REGISTRY_PREFIX = "Generated"
        private const val REGISTRY = "BytesLayouts"

        internal fun defaultGenerate(option: String?): Set<String> =
            option?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet() ?: setOf(Generate.DATA.name, Generate.VIEW.name)

        /** What the bytes processor records for a view of a layout byte-stuffed as a whole. */
        private const val STUFFED_AS_A_WHOLE = "it is byte-stuffed as a whole, so its view holds the frame unstuffed"

        private val LAYOUT_AS = LayoutAs::class.qualifiedName
        private val DECODE_AS = DecodeAs::class.qualifiedName
        private val BYTES_LAYOUT = BytesLayout::class.qualifiedName!!
        private val LACKS = Lacks::class.qualifiedName
        private val STUFFING = listOf(ByteStuffed::class, ByteStuffedXor::class, ByteStuffedSlip::class, ByteStuffedCobs::class).map { it.qualifiedName }
        private const val GENERATE = "generate"
        private const val GENERATIONS = "generations"
        private const val DECODING = "decoding"
        private const val FEATURE = "feature"
        private const val REASON = "reason"
        private const val INTERFACE_SERIALIZER = "InterfaceSerializer"
        private const val VIEW = "View"
        private const val FRAME = "Frame"
        private const val DATA = "Data"

        private val DEFAULT_GENERATIONS = listOf(Generate.VIEW, Generate.DATA)
    }
}
