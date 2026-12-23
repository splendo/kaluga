/*
 Copyright 2025 Splendo Consulting B.V. The Netherlands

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

package com.splendo.kaluga.bytes.serialization

import com.splendo.kaluga.bytes.ByteOrder
import com.splendo.kaluga.bytes.stuffing.ByteStuffingScheme
import com.splendo.kaluga.bytes.stuffing.DelimiterByteStuffingScheme
import com.splendo.kaluga.bytes.strings.Encoding
import com.splendo.kaluga.bytes.stuffing.NonDelimiterByteStuffingScheme
import com.splendo.kaluga.bytes.strings.StringEncodingSettings
import com.splendo.kaluga.bytes.strings.decodeAsciiChar
import com.splendo.kaluga.bytes.strings.decodeLatin1Char
import com.splendo.kaluga.bytes.decodeDouble
import com.splendo.kaluga.bytes.decodeFloat
import com.splendo.kaluga.bytes.medfloat.decodeMedFloat16
import com.splendo.kaluga.bytes.medfloat.decodeMedFloat32
import com.splendo.kaluga.bytes.strings.byteSizeOf
import com.splendo.kaluga.bytes.strings.decodeString
import com.splendo.kaluga.bytes.decodeUShort
import com.splendo.kaluga.bytes.strings.decodeUTF16Char
import com.splendo.kaluga.bytes.annotations.Length
import com.splendo.kaluga.bytes.layout.ByteArrayEndedBeforeSerializationCompleted
import com.splendo.kaluga.bytes.layout.UnsupportedCharEncoding
import com.splendo.kaluga.bytes.layout.CollectionSettings
import com.splendo.kaluga.bytes.layout.FrameSettings
import com.splendo.kaluga.bytes.layout.MaxLengthExceeded
import com.splendo.kaluga.bytes.layout.NumericCodec
import com.splendo.kaluga.bytes.layout.NumericSettings
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.CompositeDecoder.Companion.DECODE_DONE
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.modules.SerializersModule
import kotlin.math.pow

/**
 * [Decoder] of a single [BinaryDescriptor]. Its [decoder] should match the structure of the descriptor
 */
internal class BinaryDecoder(
    private val binaryDescriptor: BinaryDescriptor,
    private val decoder: BinaryDescriptorDecoder,
    override val serializersModule: SerializersModule,
    // True only for the top-level frame. The root stuffed region spans the whole payload, so it is un-stuffed without a
    // terminator; a nested region (default `false`) is un-stuffed up to its terminator.
    private val isRootFrame: Boolean = false,
    // The discriminator a @Fallback subtype was read for, which its @Discriminator field decodes.
    private val discriminator: ByteArray? = null,
) : Decoder {

    override fun beginStructure(descriptor: SerialDescriptor): CompositeDecoder = when (descriptor.kind) {
        is StructureKind.LIST -> if (binaryDescriptor.isDeltaCoded) {
            DeltaCodedDecoder(binaryDescriptor, decoder, serializersModule)
        } else {
            stuffedCollection()?.let { (descriptor, subDecoder) ->
                BinaryCompositeDecoder.List(descriptor, subDecoder, serializersModule)
            } ?: BinaryCompositeDecoder.List(binaryDescriptor, decoder, serializersModule)
        }

        is StructureKind.MAP -> stuffedCollection()?.let { (descriptor, subDecoder) ->
            BinaryCompositeDecoder.Map(descriptor, subDecoder, serializersModule)
        } ?: BinaryCompositeDecoder.Map(binaryDescriptor, decoder, serializersModule)

        else -> stuffedStructure()?.let { subDecoder ->
            // The prefix/postfix were consumed from the parent frame, so decode the un-stuffed body+checksum with a
            // descriptor whose frame is stripped (checksum kept) — the sub-decoder must not expect them again.
            val innerDescriptor = binaryDescriptor.copy(
                structureSettings = binaryDescriptor.structureSettings.copy(prefix = null, postfix = null),
            )
            BinaryCompositeDecoder.Class(binaryDescriptor, subDecoder.beginStructure(innerDescriptor), serializersModule, discriminator)
        } ?: run {
            // The flag header holding a sealed type's discriminator is the one of the structure around it, which the
            // decoder of the sealed type itself nests in and so cannot reach.
            val parentFlags = decoder.flags.takeIf { binaryDescriptor.sealedInFlagsBits != null }
            BinaryCompositeDecoder.Class(binaryDescriptor, decoder.beginStructure(binaryDescriptor), serializersModule, discriminator, parentFlags)
        }
    }

    // For a byte-stuffed structure, un-stuff its body + checksum into a fresh sub-decoder that then decodes it as a
    // standalone structure. Any prefix/postfix frame the stuffed region untouched and are consumed here. A nested region
    // is bounded by its terminator (delimiter or @Terminal) or, when unterminated, by the remaining payload minus the
    // postfix; the root region spans the whole payload minus the postfix. Returns null when the structure is not stuffed.
    private fun stuffedStructure(): BinaryDescriptorDecoder? {
        val settings = binaryDescriptor.structureSettings
        val stuffing = settings.byteStuffing ?: return null
        decoder.consumePrefix(binaryDescriptor)
        val postfixSize = settings.postfix?.array?.size ?: 0
        val bodyAndChecksum = when (val terminator = if (isRootFrame) null else settings.byteStuffingTerminator) {
            null -> stuffing.unstuff(decoder.nextBytes(decoder.remainingPayloadBytes() - postfixSize))

            else -> when (stuffing) {
                is DelimiterByteStuffingScheme -> stuffing.unstuff(decoder.byteIterator())
                is NonDelimiterByteStuffingScheme -> stuffing.unstuff(decoder.byteIterator()) { it == terminator }
            }
        }
        decoder.consumePostfix(binaryDescriptor)
        return RootBinaryDescriptorDecoder(bodyAndChecksum, ByteOrder.LEAST_SIGNIFICANT_FIRST, decoder.validateChecksum)
    }

    // For a byte-stuffed terminated collection, un-stuff the body up to (and consuming) the raw terminator byte
    // into a fresh sub-decoder, and present the collection as Unmarked so it reads that body to the end.
    private fun stuffedCollection(): Pair<BinaryDescriptor, BinaryDescriptorDecoder>? {
        val settings = binaryDescriptor.collectionSettings ?: return null
        val stuffing = settings.byteStuffing ?: return null
        val body = when (stuffing) {
            is DelimiterByteStuffingScheme -> stuffing.unstuff(decoder.byteIterator())

            is NonDelimiterByteStuffingScheme -> {
                val terminalMarked = settings.lengthMarking as? CollectionSettings.TerminalMarked ?: return null
                stuffing.unstuff(decoder.byteIterator()) { it == terminalMarked.terminator }
            }
        }
        val unmarked = binaryDescriptor.copy(collectionSettings = settings.copy(lengthMarking = CollectionSettings.Unmarked))
        return unmarked to RootBinaryDescriptorDecoder(body, ByteOrder.LEAST_SIGNIFICANT_FIRST, decoder.validateChecksum)
    }

    override fun decodeBoolean(): Boolean = binaryDescriptor.decodeBoolean(decoder)

    override fun decodeByte(): Byte = binaryDescriptor.decodeByteElement(decoder)

    override fun decodeChar(): Char = binaryDescriptor.decodeCharElement(decoder)

    override fun decodeDouble(): Double = binaryDescriptor.decodeDoubleElement(decoder)

    override fun decodeEnum(enumDescriptor: SerialDescriptor): Int {
        val offset = if (binaryDescriptor.isNullable) 1 else 0
        return if (binaryDescriptor.bitIndex >= 0 && binaryDescriptor.bitWidth > offset) {
            // Packed into the flags as the ordinal, least-significant bit first.
            (0 until binaryDescriptor.bitWidth - offset).fold(0) { acc, bit ->
                if (decoder.flags[binaryDescriptor.bitIndex + offset + bit]) acc or (1 shl bit) else acc
            }
        } else {
            // Otherwise the enum is an (unsized) identifier in the body; check for the first match.
            // Prefix/postfix only apply here — flag-packed enums have no body bytes to wrap.
            decoder.consumePrefix(binaryDescriptor)
            val result = binaryDescriptor.enumMap.firstNotNullOf { (key, value) -> key.takeIf { decoder.peekNextIs(value.array, true) } }
            decoder.consumePostfix(binaryDescriptor)
            result
        }
    }

    override fun decodeFloat(): Float = binaryDescriptor.decodeFloatElement(decoder)

    override fun decodeInline(descriptor: SerialDescriptor): Decoder {
        val settings = binaryDescriptor.structureSettings
        if (settings.prefix == null && settings.postfix == null && settings.checksumAlgorithm == null) return this

        decoder.consumePrefix(binaryDescriptor)

        // A stuffed value class un-stuffs its body + checksum (bounded by the terminator, or the remaining payload when
        // unterminated or at the root) and decodes the inner value from it — the same framing a nested stuffed structure uses.
        val stuffing = settings.byteStuffing
        if (stuffing != null) {
            val postfixSize = settings.postfix?.array?.size ?: 0
            val bodyAndChecksum = when (val terminator = if (isRootFrame) null else settings.byteStuffingTerminator) {
                null -> stuffing.unstuff(decoder.nextBytes(decoder.remainingPayloadBytes() - postfixSize))

                else -> when (stuffing) {
                    is DelimiterByteStuffingScheme -> stuffing.unstuff(decoder.byteIterator())
                    is NonDelimiterByteStuffingScheme -> stuffing.unstuff(decoder.byteIterator()) { it == terminator }
                }
            }
            decoder.consumePostfix(binaryDescriptor)
            // Decode the inner value from the un-stuffed body+checksum: prefix/postfix consumed, stuffing stripped, checksum kept.
            val innerDescriptor = binaryDescriptor.copy(
                structureSettings = settings.copy(prefix = null, postfix = null, byteStuffing = null, byteStuffingTerminator = null),
            )
            return BinaryDecoder(
                innerDescriptor,
                RootBinaryDescriptorDecoder(bodyAndChecksum, ByteOrder.LEAST_SIGNIFICANT_FIRST, decoder.validateChecksum),
                serializersModule,
            )
        }

        val bodyStartOffset = decoder.currentOffset

        // A value class wrapping a structure/collection decodes its content with the frame stripped (the prefix is
        // consumed above and the footer by consumeFooter), so the inner beginStructure does not re-consume the boundary.
        val bodyDescriptor = binaryDescriptor.copy(structureSettings = FrameSettings(null, null, null))
        val bodyDecoder = BinaryDecoder(bodyDescriptor, decoder, serializersModule)

        return object : Decoder by this {
            private fun consumeFooter() {
                decoder.validateChecksum(binaryDescriptor, decoder, bodyStartOffset)
                decoder.consumePostfix(binaryDescriptor)
            }
            override fun decodeBoolean() = this@BinaryDecoder.decodeBoolean().also { consumeFooter() }
            override fun decodeByte() = this@BinaryDecoder.decodeByte().also { consumeFooter() }
            override fun decodeChar() = this@BinaryDecoder.decodeChar().also { consumeFooter() }
            override fun decodeShort() = this@BinaryDecoder.decodeShort().also { consumeFooter() }
            override fun decodeInt() = this@BinaryDecoder.decodeInt().also { consumeFooter() }
            override fun decodeLong() = this@BinaryDecoder.decodeLong().also { consumeFooter() }
            override fun decodeFloat() = this@BinaryDecoder.decodeFloat().also { consumeFooter() }
            override fun decodeDouble() = this@BinaryDecoder.decodeDouble().also { consumeFooter() }
            override fun decodeString() = this@BinaryDecoder.decodeString().also { consumeFooter() }
            override fun decodeEnum(enumDescriptor: SerialDescriptor) = this@BinaryDecoder.decodeEnum(enumDescriptor).also { consumeFooter() }
            override fun <T> decodeSerializableValue(deserializer: DeserializationStrategy<T>): T = deserializer.deserialize(this)

            // The frame is on the wire even when the wrapped value is absent (the encoder writes it either way),
            // so an absent value must still consume the footer. Route the nullable dispatch through this wrapper,
            // since the delegate's default would call its own decodeNull and leave the postfix unread.
            @ExperimentalSerializationApi
            override fun <T : Any> decodeNullableSerializableValue(deserializer: DeserializationStrategy<T?>): T? = if (decodeNotNullMark()) {
                decodeSerializableValue(deserializer)
            } else {
                decodeNull()
            }

            @ExperimentalSerializationApi
            override fun decodeNull(): Nothing? = this@BinaryDecoder.decodeNull().also { consumeFooter() }
            override fun beginStructure(descriptor: SerialDescriptor): CompositeDecoder {
                val inner = bodyDecoder.beginStructure(descriptor)
                return object : CompositeDecoder by inner {
                    override fun endStructure(descriptor: SerialDescriptor) {
                        inner.endStructure(descriptor)
                        consumeFooter()
                    }
                }
            }
        }
    }

    override fun decodeInt(): Int = binaryDescriptor.decodeIntElement(decoder)

    override fun decodeLong(): Long = binaryDescriptor.decodeLongElement(decoder)

    @ExperimentalSerializationApi
    override fun decodeNotNullMark(): Boolean = binaryDescriptor.isPresent(decoder)

    @ExperimentalSerializationApi
    override fun decodeNull(): Nothing? = null

    override fun decodeShort(): Short = binaryDescriptor.decodeShortElement(decoder)

    override fun decodeString(): String = binaryDescriptor.decodeStringElement(decoder)
}

private sealed class BinaryCompositeDecoder(protected val binaryDescriptor: BinaryDescriptor, override val serializersModule: SerializersModule) : CompositeDecoder {

    class Class(
        binaryDescriptor: BinaryDescriptor,
        private val decoder: BinaryDescriptorDecoder,
        serializersModule: SerializersModule,
        private val discriminator: ByteArray? = null,
        // The flag header of the structure around a sealed type whose discriminator it packs.
        private val parentFlags: BooleanArray? = null,
    ) : BinaryCompositeDecoder(binaryDescriptor, serializersModule) {

        var currentIndex = 0

        // Reserved padding belongs to the property's slot on the wire, so it is only present when the property
        // itself is — matching the encoder, which writes neither for an absent nullable.
        override fun decodeElementIndex(descriptor: SerialDescriptor): Int {
            // Consume reservedAfter bytes for the element we just finished decoding.
            if (currentIndex > 0) {
                val prev = binaryDescriptor.children[currentIndex - 1]
                if (prev.reservedAfter > 0 && prev.isPresent(decoder.flags)) decoder.nextBytes(prev.reservedAfter)
            }
            if (currentIndex >= binaryDescriptor.children.size) return DECODE_DONE
            // Consume reservedBefore bytes for the element we are about to decode.
            val child = binaryDescriptor.children[currentIndex]
            if (child.reservedBefore > 0 && child.isPresent(decoder.flags)) decoder.nextBytes(child.reservedBefore)
            return currentIndex++
        }

        override fun binaryDescriptorAtIndex(index: Int): BinaryDescriptor = binaryDescriptor.children[index]

        override fun endStructure(descriptor: SerialDescriptor) {
            decoder.endStructure()
        }

        override fun decoderAtIndex(index: Int): BinaryDescriptorDecoder = if (binaryDescriptor.children[index].isDiscriminator) {
            RootBinaryDescriptorDecoder(checkNotNull(discriminator), ByteOrder.LEAST_SIGNIFICANT_FIRST, decoder.validateChecksum)
        } else {
            decoder
        }

        // The bytes of a type-length-value record its discriminator was read for, which its subtype is decoded from.
        private var record: ByteArray? = null

        // The discriminator the fallback subtype was read for.
        private var fallbackDiscriminator: ByteArray? = null

        override fun takeSubtypeDiscriminator(): ByteArray? = fallbackDiscriminator.also { fallbackDiscriminator = null }

        override fun subtypeDecoder(index: Int): BinaryDescriptorDecoder = record?.let {
            record = null
            RootBinaryDescriptorDecoder(it, ByteOrder.LEAST_SIGNIFICANT_FIRST, decoder.validateChecksum)
        } ?: decoder

        /**
         * The subtype the discriminator at the decoder names. A discriminator no other subtype has is kept for the
         * fallback's `@Discriminator` field, or left where it is for a fallback that lays it out itself, and when a
         * length bounds the value, its bytes are kept for [subtypeDecoder].
         */
        override fun decodeSubtypeName(descriptor: SerialDescriptor, index: Int): String {
            binaryDescriptor.sealedInFlagsBits?.let { bits ->
                // Packed into the flag header of the structure around this one, least significant bit first.
                val flags = checkNotNull(parentFlags) { "A flag-packed sealed type is only held by a structure with a flag header" }
                val raw = (0 until bits).fold(0) { value, bit -> if (flags.getOrElse(binaryDescriptor.bitIndex + bit) { false }) value or (1 shl bit) else value }
                return binaryDescriptor.subtypeOfDiscriminatorValue(raw)
                    ?: throw NoSuchElementException("No subtype of ${descriptor.serialName} has the discriminator $raw its flag header holds")
            }
            val name = binaryDescriptor.polymorphicMap.firstNotNullOfOrNull { (key, value) -> key.takeIf { decoder.peekNextIs(value.array, true) } }
            val fallback = binaryDescriptor.polymorphicFallback
            if (name == null && fallback == null) throw NoSuchElementException("No subtype of ${descriptor.serialName} has the discriminator at ${decoder.currentOffset}")
            if (name == null && binaryDescriptor.polymorphicFallbackOwnsDiscriminator) return fallback!!
            if (name == null) fallbackDiscriminator = decoder.nextBytes(binaryDescriptor.polymorphicMap.values.first().array.size)
            val lengthPrefix = binaryDescriptor.lengthPrefix ?: return name ?: fallback!!
            val length = decoder.nextBytes(lengthPrefix.expectedByteSize(0u))
            val size = when (lengthPrefix) {
                is StringEncodingSettings.LengthPrefix.ShortLength -> length.decodeUShort(0, binaryDescriptor.childByteOrder).toInt()
                else -> length[0].toUByte().toInt()
            }
            record = decoder.nextBytes(size)
            return name ?: fallback!!
        }
    }

    sealed class Collection(binaryDescriptor: BinaryDescriptor, private val decoder: BinaryDescriptorDecoder, serializersModule: SerializersModule) :
        BinaryCompositeDecoder(binaryDescriptor, serializersModule) {

        private val decoders = mutableMapOf<Int, BinaryDescriptorDecoder>()
        private val collectionSettings = binaryDescriptor.collectionSettings ?: CollectionSettings(
            CollectionSettings.NumericLength(setOf(Length.`8_BIT`)),
            false,
        )
        private val expectedSize = if (!binaryDescriptor.isNullable || !collectionSettings.nullIfEmpty || decoder.flags[binaryDescriptor.bitIndex]) {
            // When not null, we can check whether a size is known
            when (val lengthMarking = collectionSettings.lengthMarking) {
                is CollectionSettings.LengthPrefix -> {
                    // Length Prefix prefixes the length of the array
                    // A one-byte count is unsigned: 128..255 must not read back as a negative Byte.
                    when (val endMarking = lengthMarking.endMarking) {
                        is StringEncodingSettings.LengthPrefix.ByteLength -> decoder.nextBytes(1)[0].toUByte().toInt()

                        is StringEncodingSettings.LengthPrefix.ShortLength -> decoder.nextBytes(2).decodeUShort(0, binaryDescriptor.childByteOrder).toInt()

                        is StringEncodingSettings.LengthPrefix.WithOverflow -> {
                            if (decoder.peekNextIs(byteArrayOf(endMarking.sentinel), true)) {
                                decoder.nextBytes(2).decodeUShort(0, binaryDescriptor.childByteOrder).toInt()
                            } else {
                                decoder.nextBytes(1)[0].toUByte().toInt()
                            }
                        }
                    }
                }

                is CollectionSettings.NumericLength -> {
                    // Numeric Length encoded the length
                    binaryDescriptor.decodeNaturalNumericElement(decoder, NumericSettings.Natural(lengthMarking.supportedLengths, false)).toInt()
                }

                is CollectionSettings.FlagIndexedLength -> {
                    // Count is packed in the parent's flag header at the collection's bitIndex,
                    // least-significant bit first (mirrors the encoder).
                    (0 until lengthMarking.bits).fold(0) { acc, bit ->
                        if (decoder.flags[binaryDescriptor.bitIndex + bit]) acc or (1 shl bit) else acc
                    }
                }

                is CollectionSettings.FixedCount -> lengthMarking.count

                // For NullTerminated or Unmarked, the length is unknown when decoding starts
                is CollectionSettings.Unmarked -> -1

                is CollectionSettings.TerminalMarked -> -1
            }
        } else {
            0
        }

        init {
            collectionSettings.maxLength?.let { maxLength ->
                if (expectedSize > maxLength) throw MaxLengthExceeded(binaryDescriptor.fieldName, maxLength, expectedSize)
            }
        }

        protected fun hasElementAtIndex(index: Int): Boolean {
            val lengthMarking = collectionSettings.lengthMarking
            val hasElement = when {
                expectedSize >= 0 -> index < expectedSize
                lengthMarking is CollectionSettings.TerminalMarked -> !decoder.peekNextIs(byteArrayOf(lengthMarking.terminator), true)
                else -> !decoder.isEmpty()
            }
            // A count before the items was checked at once; items up to a terminator or the end are counted as they come.
            val maxLength = collectionSettings.maxLength
            if (hasElement && maxLength != null && index >= maxLength) throw MaxLengthExceeded(binaryDescriptor.fieldName, maxLength, index + 1)
            return hasElement
        }

        override fun decoderAtIndex(index: Int): BinaryDescriptorDecoder = decoders.getOrPut(index) {
            val elementDescriptor = binaryDescriptorAtIndex(index)
            // This decoder only reads the item's own flag bits. Any @Prefix/@Postfix/@Checksum the item type
            // carries is consumed by the item's own decoder, so strip the frame here to avoid reading it twice.
            val headerDescriptor = elementDescriptor.copy(
                structureSettings = elementDescriptor.structureSettings.copy(prefix = null, postfix = null, checksum = null),
            )
            decoder.beginStructure(headerDescriptor, elementDescriptor.bitWidth)
        }

        override fun endStructure(descriptor: SerialDescriptor) {}
    }

    class List(binaryDescriptor: BinaryDescriptor, decoder: BinaryDescriptorDecoder, serializersModule: SerializersModule) :
        Collection(binaryDescriptor, decoder, serializersModule) {

        var currentIndex = 0

        override fun decodeElementIndex(descriptor: SerialDescriptor): Int = if (hasElementAtIndex(currentIndex)) {
            currentIndex++
        } else {
            DECODE_DONE
        }

        override fun binaryDescriptorAtIndex(index: Int): BinaryDescriptor = binaryDescriptor.children.first()
    }

    class Map(binaryDescriptor: BinaryDescriptor, decoder: BinaryDescriptorDecoder, serializersModule: SerializersModule) :
        Collection(binaryDescriptor, decoder, serializersModule) {

        var currentIndex = 0

        override fun decodeElementIndex(descriptor: SerialDescriptor): Int = when {
            currentIndex % 2 == 0 && hasElementAtIndex(currentIndex / 2) -> currentIndex++
            currentIndex % 2 == 1 -> currentIndex++
            else -> DECODE_DONE
        }

        override fun binaryDescriptorAtIndex(index: Int): BinaryDescriptor = binaryDescriptor.children[index % 2]
    }

    abstract fun binaryDescriptorAtIndex(index: Int): BinaryDescriptor
    abstract fun decoderAtIndex(index: Int): BinaryDescriptorDecoder

    override fun decodeBooleanElement(descriptor: SerialDescriptor, index: Int): Boolean = binaryDescriptorAtIndex(index).decodeBoolean(decoderAtIndex(index))

    override fun decodeByteElement(descriptor: SerialDescriptor, index: Int): Byte = binaryDescriptorAtIndex(index).decodeByteElement(decoderAtIndex(index))

    override fun decodeCharElement(descriptor: SerialDescriptor, index: Int): Char = binaryDescriptorAtIndex(index).decodeCharElement(decoderAtIndex(index))

    override fun decodeDoubleElement(descriptor: SerialDescriptor, index: Int): Double = binaryDescriptorAtIndex(index).decodeDoubleElement(decoderAtIndex(index))

    override fun decodeFloatElement(descriptor: SerialDescriptor, index: Int): Float = binaryDescriptorAtIndex(index).decodeFloatElement(decoderAtIndex(index))

    override fun decodeInlineElement(descriptor: SerialDescriptor, index: Int): Decoder = BinaryDecoder(binaryDescriptorAtIndex(index), decoderAtIndex(index), serializersModule)

    override fun decodeIntElement(descriptor: SerialDescriptor, index: Int): Int = binaryDescriptorAtIndex(index).decodeIntElement(decoderAtIndex(index))

    override fun decodeLongElement(descriptor: SerialDescriptor, index: Int): Long = binaryDescriptorAtIndex(index).decodeLongElement(decoderAtIndex(index))

    @ExperimentalSerializationApi
    override fun <T : Any> decodeNullableSerializableElement(descriptor: SerialDescriptor, index: Int, deserializer: DeserializationStrategy<T?>, previousValue: T?): T? {
        val binaryDescriptor = binaryDescriptorAtIndex(index)
        return if (binaryDescriptor.isPresent(decoderAtIndex(index))) {
            decodeSerializableElement(descriptor, index, deserializer, previousValue)
        } else {
            null
        }
    }

    /** The decoder of the subtype a sealed type holds at [index]. */
    protected open fun subtypeDecoder(index: Int): BinaryDescriptorDecoder = decoderAtIndex(index)

    /** The discriminator the subtype a sealed type holds was read for, when it is the fallback. */
    protected open fun takeSubtypeDiscriminator(): ByteArray? = null

    /** The serial name of the subtype whose discriminator is next, when it is not picked by size. */
    protected open fun decodeSubtypeName(descriptor: SerialDescriptor, index: Int): String = binaryDescriptor.polymorphicMap.firstNotNullOf { (key, value) ->
        val decoder = decoderAtIndex(index)
        key.takeIf { decoder.peekNextIs(value.array, true) }
    }

    override fun <T> decodeSerializableElement(descriptor: SerialDescriptor, index: Int, deserializer: DeserializationStrategy<T>, previousValue: T?): T = when (descriptor.kind) {
        is PolymorphicKind.SEALED -> {
            val binaryDescriptor = binaryDescriptorAtIndex(index).children.first { binaryDescriptor ->
                binaryDescriptor.fieldName == deserializer.descriptor.serialName
            }
            BinaryDecoder(binaryDescriptor, subtypeDecoder(index), serializersModule, discriminator = takeSubtypeDiscriminator()).decodeSerializableValue(deserializer)
        }

        is PolymorphicKind.OPEN -> {
            val binaryDescriptor = binaryDescriptor.children.first { binaryDescriptor -> binaryDescriptor.fieldName == deserializer.descriptor.serialName }
            BinaryDecoder(binaryDescriptor, decoderAtIndex(index), serializersModule).decodeSerializableValue(deserializer)
        }

        else -> {
            BinaryDecoder(binaryDescriptorAtIndex(index), decoderAtIndex(index), serializersModule).decodeSerializableValue(deserializer)
        }
    }

    override fun decodeShortElement(descriptor: SerialDescriptor, index: Int): Short = binaryDescriptorAtIndex(index).decodeShortElement(decoderAtIndex(index))

    override fun decodeStringElement(descriptor: SerialDescriptor, index: Int): String = if (descriptor.kind is PolymorphicKind && index == 0) {
        val sizeMap = binaryDescriptor.sizePolymorphicMap
        val sizeFallback = binaryDescriptor.sizePolymorphicFallback
        if (sizeMap.isNotEmpty() || sizeFallback != null) {
            // Size-based dispatch: no prefix consumed; fixed sizes matched first, fallback used otherwise.
            val remaining = decoderAtIndex(index).remainingPayloadBytes()
            sizeMap[remaining]
                ?: sizeFallback
                ?: throw SerializationException(
                    "No @SizePolymorphic subtype registered for size $remaining in ${descriptor.serialName}. " +
                        "Expected one of ${sizeMap.keys}.",
                )
        } else {
            decodeSubtypeName(descriptor, index)
        }
    } else {
        binaryDescriptorAtIndex(index).decodeStringElement(decoderAtIndex(index))
    }
}

internal fun BinaryDescriptor.decodeBoolean(decoder: BinaryDescriptorDecoder): Boolean {
    val offset = if (isNullable) 1 else 0
    // For boolean elements, if there is a flag available, we should encode to it, otherwise encode in the body
    return if (bitIndex >= 0 && bitWidth > offset) {
        decoder.flags[bitIndex + offset]
    } else {
        decoder.isNextBitSet()
    }
}

internal fun BinaryDescriptor.decodeNaturalNumericElement(decoder: BinaryDescriptorDecoder, settings: NumericSettings.Natural): Long {
    otherFlags?.let { otherFlags ->
        return (0 until otherFlags.bits).fold(0L) { acc, bit ->
            if ((otherFlags.claimed shr bit) and 1uL == 0uL && decoder.flags[bit]) acc or (1L shl bit) else acc
        }
    }
    settings.inFlagsBits?.let { bits ->
        // Value packed into the flag region, least-significant bit first (mirrors the encoder).
        val raw = (0 until bits).fold(0L) { acc, bit -> if (decoder.flags[bitIndex + bit]) acc or (1L shl bit) else acc }
        return NumericCodec.signExtend(raw, bits, settings.signed)
    }
    val supportedLengths = settings.supportedLengths.toList()
    val expectedLength = when (supportedLengths.size) {
        0 -> throw IllegalArgumentException("Size should be set")

        1 -> supportedLengths.first()

        else -> {
            // For multiple sizes, check the flags for the preferred size
            val offset = if (isNullable) 1 else 0
            val lengthIndex = (0..<bitWidth - offset).fold(0) { acc, index ->
                if (decoder.flags[bitIndex + index + offset]) 2.0.pow(index).toInt() + acc else acc
            }
            supportedLengths[lengthIndex]
        }
    }
    val bytes = decoder.nextBytes(expectedLength.bytes)
    // childByteOrder is the value encoding direction the encoder used. For a primitive field it equals byteOrder;
    // they differ for a collection's own count, whose descriptor accumulates in the enclosing structure's direction.
    return NumericCodec.readNatural(bytes, 0, expectedLength, settings.signed, childByteOrder)
}

internal fun BinaryDescriptor.decodeRangeNumericElement(decoder: BinaryDescriptorDecoder, settings: NumericSettings.RangeEncoded): Double {
    val rawValue = decodeNaturalNumericElement(decoder, NumericSettings.Natural(settings.supportedLengths, false))
    return NumericCodec.rangeFromWire(settings, rawValue)
}

internal fun BinaryDescriptor.decodeScalarNumericElement(decoder: BinaryDescriptorDecoder, settings: NumericSettings.Scalar): Double {
    val decoded = decodeNaturalNumericElement(decoder, NumericSettings.Natural(settings.supportedLengths, settings.signed))
    return NumericCodec.scalarFromWire(settings, decoded)
}

internal fun BinaryDescriptor.decodeDecimalNumericElement(decoder: BinaryDescriptorDecoder, settings: NumericSettings.Decimal): Double {
    val lengthToDecode = if (settings.supportedLengths.size > 1) {
        val flagIndex = bitIndex + if (isNullable) 1 else 0
        if (decoder.flags[flagIndex]) {
            Length.`64_BIT`
        } else {
            Length.`32_BIT`
        }
    } else {
        settings.supportedLengths.first()
    }
    val bytes = decoder.nextBytes(lengthToDecode.bytes)
    return when (lengthToDecode) {
        Length.`32_BIT` -> bytes.decodeFloat(0, childByteOrder).toDouble()
        Length.`64_BIT` -> bytes.decodeDouble(0, childByteOrder)
        else -> throw IllegalArgumentException("Decimal only supports 32 and 64 bit decoding")
    }
}

internal fun BinaryDescriptor.decodeMedFloatNumericElement(decoder: BinaryDescriptorDecoder, settings: NumericSettings.MedFloat): Double {
    val lengthToDecode = if (settings.supportedLengths.size > 1) {
        val flagIndex = bitIndex + if (isNullable) 1 else 0
        if (decoder.flags[flagIndex]) {
            Length.`32_BIT`
        } else {
            Length.`16_BIT`
        }
    } else {
        settings.supportedLengths.first()
    }
    val bytes = decoder.nextBytes(lengthToDecode.bytes)
    return when (lengthToDecode) {
        Length.`16_BIT` -> bytes.decodeMedFloat16(0).value
        Length.`32_BIT` -> bytes.decodeMedFloat32(0).value
        else -> throw IllegalArgumentException("MedFloat only supports 16 and 32 bit decoding")
    }
}

internal fun BinaryDescriptor.numericSettingsOrNaturalDefault(defaultLength: Length) = numericSettings ?: NumericSettings.Natural(setOf(defaultLength), false)
internal fun BinaryDescriptor.numericSettingsOrDecimalDefault(defaultLength: Length) = numericSettings ?: NumericSettings.Decimal(setOf(defaultLength))

internal fun BinaryDescriptor.decodeByteElement(decoder: BinaryDescriptorDecoder) = numericSettingsOrNaturalDefault(Length.`8_BIT`).let { settings ->
    when (settings) {
        is NumericSettings.Natural -> if (settings.signed) {
            decodeNaturalNumericElement(decoder, settings).toByte()
        } else {
            // Convert over ULong to keep higher values
            decodeNaturalNumericElement(decoder, settings).toULong().toUInt().toByte()
        }

        is NumericSettings.Scalar -> decodeScalarNumericElement(decoder, settings).toInt().toByte()

        is NumericSettings.Decimal -> decodeDecimalNumericElement(decoder, settings).toInt().toByte()

        is NumericSettings.MedFloat -> decodeMedFloatNumericElement(decoder, settings).toInt().toByte()

        is NumericSettings.RangeEncoded -> decodeRangeNumericElement(decoder, settings).toInt().toByte()
    }
}

internal fun BinaryDescriptor.decodeShortElement(decoder: BinaryDescriptorDecoder) = numericSettingsOrNaturalDefault(Length.`16_BIT`).let { settings ->
    when (settings) {
        is NumericSettings.Natural -> if (settings.signed) {
            decodeNaturalNumericElement(decoder, settings).toShort()
        } else {
            // Convert over ULong to keep higher values
            decodeNaturalNumericElement(decoder, settings).toULong().toUShort().toShort()
        }

        is NumericSettings.Scalar -> decodeScalarNumericElement(decoder, settings).toInt().toShort()

        is NumericSettings.Decimal -> decodeDecimalNumericElement(decoder, settings).toInt().toShort()

        is NumericSettings.MedFloat -> decodeMedFloatNumericElement(decoder, settings).toInt().toShort()

        is NumericSettings.RangeEncoded -> decodeRangeNumericElement(decoder, settings).toInt().toShort()
    }
}

internal fun BinaryDescriptor.decodeIntElement(decoder: BinaryDescriptorDecoder) = numericSettingsOrNaturalDefault(Length.`32_BIT`).let { settings ->
    when (settings) {
        is NumericSettings.Natural -> if (settings.signed) {
            decodeNaturalNumericElement(decoder, settings).toInt()
        } else {
            // Convert over ULong to keep higher values
            decodeNaturalNumericElement(decoder, settings).toULong().toUInt().toInt()
        }

        is NumericSettings.Scalar -> decodeScalarNumericElement(decoder, settings).toInt()

        is NumericSettings.Decimal -> decodeDecimalNumericElement(decoder, settings).toInt()

        is NumericSettings.MedFloat -> decodeMedFloatNumericElement(decoder, settings).toInt()

        is NumericSettings.RangeEncoded -> decodeRangeNumericElement(decoder, settings).toInt()
    }
}

internal fun BinaryDescriptor.decodeLongElement(decoder: BinaryDescriptorDecoder) = numericSettingsOrNaturalDefault(Length.`64_BIT`).let { settings ->
    when (settings) {
        is NumericSettings.Natural -> decodeNaturalNumericElement(decoder, settings)
        is NumericSettings.Scalar -> decodeScalarNumericElement(decoder, settings).toLong()
        is NumericSettings.Decimal -> decodeDecimalNumericElement(decoder, settings).toLong()
        is NumericSettings.MedFloat -> decodeMedFloatNumericElement(decoder, settings).toLong()
        is NumericSettings.RangeEncoded -> decodeRangeNumericElement(decoder, settings).toLong()
    }
}

internal fun BinaryDescriptor.decodeFloatElement(decoder: BinaryDescriptorDecoder) = numericSettingsOrDecimalDefault(Length.`32_BIT`).let { settings ->
    when (settings) {
        is NumericSettings.Natural -> decodeNaturalNumericElement(decoder, settings).toDouble().toFloat()
        is NumericSettings.Scalar -> decodeScalarNumericElement(decoder, settings).toFloat()
        is NumericSettings.Decimal -> decodeDecimalNumericElement(decoder, settings).toFloat()
        is NumericSettings.MedFloat -> decodeMedFloatNumericElement(decoder, settings).toFloat()
        is NumericSettings.RangeEncoded -> decodeRangeNumericElement(decoder, settings).toFloat()
    }
}

internal fun BinaryDescriptor.decodeDoubleElement(decoder: BinaryDescriptorDecoder) = numericSettingsOrDecimalDefault(Length.`64_BIT`).let { settings ->
    when (settings) {
        is NumericSettings.Natural -> decodeNaturalNumericElement(decoder, settings).toDouble()
        is NumericSettings.Scalar -> decodeScalarNumericElement(decoder, settings)
        is NumericSettings.Decimal -> decodeDecimalNumericElement(decoder, settings)
        is NumericSettings.MedFloat -> decodeMedFloatNumericElement(decoder, settings)
        is NumericSettings.RangeEncoded -> decodeRangeNumericElement(decoder, settings)
    }
}

internal fun BinaryDescriptor.decodeCharElement(decoder: BinaryDescriptorDecoder): Char = when (stringSettings?.encoding ?: Encoding.ASCII) {
    Encoding.UTF_16 -> decoder.nextBytes(2).decodeUTF16Char(0, childByteOrder)
    Encoding.ASCII -> decoder.nextBytes(1).first().decodeAsciiChar()
    Encoding.ISO_8859_1 -> decoder.nextBytes(1).first().decodeLatin1Char()
    Encoding.UTF_8 -> throw UnsupportedCharEncoding("A Char has a fixed size, so it cannot be UTF-8")
}

internal fun BinaryDescriptor.decodeStringElement(decoder: BinaryDescriptorDecoder): String {
    val settings = stringSettings?.let {
        StringEncodingSettings(it.endMarking, it.encoding)
    } ?: StringEncodingSettings(StringEncodingSettings.LengthPrefix.ByteLength, Encoding.UTF_8)
    val next = {
        // Decode until the decoder is empty.
        // Since the sequence will terminate automatically if its known length has been consumed, the empty check will only kick in for arrays too small or for unsized strings
        if (!decoder.isEmpty()) {
            decoder.nextBytes(1)[0]
        } else {
            null
        }
    }
    val stringSequence = generateSequence(next) {
        next()
    }
    // Decode String. Since the sequence would simply terminate if decoder is empty, any unexpected data will be thrown by ByteArray.decodeString
    // Treat these exceptions as a ByteArrayEndedBeforeSerializationCompleted
    val decoded = try {
        stringSequence.decodeString(settings)
    } catch (e: IllegalArgumentException) {
        throw ByteArrayEndedBeforeSerializationCompleted(e.message.orEmpty())
    } catch (e: NoSuchElementException) {
        throw ByteArrayEndedBeforeSerializationCompleted(e.message.orEmpty())
    }
    stringSettings?.maxLength?.let { maxLength ->
        val size = settings.encoding.byteSizeOf(decoded)
        if (size > maxLength) throw MaxLengthExceeded(fieldName, maxLength, size)
    }
    return decoded
}
