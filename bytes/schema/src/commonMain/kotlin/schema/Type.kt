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

package com.splendo.kaluga.bytes.schema

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The type of a [Definition] or [Field], written as an object keyed on its `kind`.
 *
 * Lengths are in bits: `[8, 16]` is one or two bytes, the one a field takes being chosen by its flag header bits.
 */
@Serializable
sealed interface Type {

    /** A boolean: a bit of the flag header, or of the body. */
    @Serializable
    @SerialName("bool")
    data object Bool : Type

    /**
     * An integer.
     *
     * @property flagBits the width of the integer where it is held in the flag header, in place of [lengths].
     * @property lengths the lengths the integer is written in, in bits, where it has bytes of its own.
     * @property signed whether the integer is two's complement.
     */
    @Serializable
    @SerialName("natural")
    data class Natural(@SerialName("flag_bits") val flagBits: Int? = null, val lengths: List<Int>? = null, val signed: Boolean = false) : Type {
        init {
            require((flagBits == null) != (lengths == null)) { "A natural has either flag_bits or lengths" }
        }
    }

    /**
     * A number written as the integer `round(value * multiplier * 10^decimalExponent * 2^binaryExponent + offset)`.
     *
     * @property lengths the lengths the integer is written in, in bits.
     * @property signed whether the integer is two's complement.
     * @property multiplier the multiplier of the value.
     * @property decimalExponent the power of ten the value is multiplied by.
     * @property binaryExponent the power of two the value is multiplied by.
     * @property offset what is added last.
     */
    @Serializable
    @SerialName("scalar")
    data class Scalar(
        val lengths: List<Int>,
        val signed: Boolean = false,
        val multiplier: Int,
        @SerialName("decimal_exponent") val decimalExponent: Int,
        @SerialName("binary_exponent") val binaryExponent: Int,
        val offset: Int,
    ) : Type

    /**
     * An IEEE 754 floating point number.
     *
     * @property lengths the lengths it is written in, in bits: 32 for single, 64 for double precision.
     */
    @Serializable
    @SerialName("decimal")
    data class Decimal(val lengths: List<Int>) : Type

    /**
     * An IEEE 11073 medical float.
     *
     * @property lengths the lengths it is written in, in bits: 16 for an SFLOAT, 32 for a FLOAT.
     */
    @Serializable
    @SerialName("medfloat")
    data class MedFloat(val lengths: List<Int>) : Type

    /**
     * A number in [min] to [max], written as an unsigned integer spanning that range in equal steps.
     *
     * @property lengths the lengths the integer is written in, in bits.
     * @property min the number the integer 0 stands for.
     * @property max the number the largest integer stands for.
     */
    @Serializable
    @SerialName("range")
    data class Range(val lengths: List<Int>, @Serializable(with = DecimalSerializer::class) val min: Double, @Serializable(with = DecimalSerializer::class) val max: Double) : Type

    /**
     * The integer that selects the option of a sealed type, as a field of the option.
     *
     * @property lengths the lengths the integer is written in, in bits.
     * @property signed whether the integer is two's complement.
     */
    @Serializable
    @SerialName("discriminator")
    data class Discriminator(val lengths: List<Int>, val signed: Boolean = false) : Type

    /**
     * A string.
     *
     * @property encoding the encoding of its characters.
     * @property marking where it ends.
     */
    @Serializable
    @SerialName("text")
    data class Text(val encoding: TextEncoding, val marking: TextMarking) : Type

    /**
     * A single character.
     *
     * @property encoding the encoding of the character.
     */
    @Serializable
    @SerialName("char")
    data class Character(val encoding: TextEncoding) : Type

    /**
     * An enumeration: an integer, each value of which names an entry.
     *
     * @property definition the name of the integer definition in [Schema.definitions] the value is read as; absent
     * where the enumeration is held in the flag header, as the ordinal of its entry in the bits of its field.
     * @property open whether a value no entry names is kept rather than rejected.
     * @property values the entries.
     */
    @Serializable
    @SerialName("enum")
    data class Enumeration(val definition: String? = null, val open: Boolean, val values: List<Entry>) : Type {

        /**
         * An entry of an [Enumeration].
         *
         * @property name the name of the entry.
         * @property doc the documentation of the entry.
         * @property value the integer the entry is written as.
         */
        @Serializable
        data class Entry(val name: String, val doc: String? = null, val value: Long)
    }

    /**
     * The flag header as an integer, with the bits other fields claim cleared.
     *
     * @property definition the name of the integer definition in [Schema.definitions] the header is read as.
     */
    @Serializable
    @SerialName("other_flags")
    data class OtherFlags(val definition: String) : Type

    /**
     * A structure: its fields one after another, after the flag header that holds their bits.
     *
     * @property base the name of the struct definition in [Schema.definitions] whose fields come first, shared with
     * the other options of a sealed type.
     * @property fields the fields, after those of [base].
     */
    @Serializable
    @SerialName("struct")
    data class Structure(val base: String? = null, val fields: List<Field>) : Type

    /**
     * A list.
     *
     * @property marking how the number of items is known.
     * @property delta the coding of each item as its difference from the one before.
     * @property nullIfEmpty whether an empty list stands for the field being absent.
     * @property stuffing the byte stuffing applied to the items.
     * @property item the field every item is.
     */
    @Serializable
    @SerialName("list")
    data class ListOf(
        val marking: CollectionMarking,
        val delta: Delta? = null,
        @SerialName("null_if_empty") val nullIfEmpty: Boolean = false,
        val stuffing: Stuffing? = null,
        val item: Field,
    ) : Type

    /**
     * A map: its entries one after another, each a key followed by its value.
     *
     * @property marking how the number of entries is known.
     * @property delta the coding of each entry as its difference from the one before.
     * @property nullIfEmpty whether an empty map stands for the field being absent.
     * @property stuffing the byte stuffing applied to the entries.
     * @property key the field every key is.
     * @property value the field every value is.
     */
    @Serializable
    @SerialName("map")
    data class MapOf(
        val marking: CollectionMarking,
        val delta: Delta? = null,
        @SerialName("null_if_empty") val nullIfEmpty: Boolean = false,
        val stuffing: Stuffing? = null,
        val key: Field,
        val value: Field,
    ) : Type

    /**
     * A sealed type: a discriminator, then the option it selects.
     *
     * @property lengthPrefix the length written between the discriminator and the option.
     * @property base the name of the struct definition in [Schema.definitions] every option starts with.
     * @property fallback the option a discriminator no other option claims selects.
     * @property fallbackOwnsDiscriminator whether the [fallback] starts at the discriminator, which its own leading
     * fields read, rather than after it.
     * @property sizeDispatch the option selected by the size of the bytes, by that size, where there is no discriminator.
     * @property sizeFallback the option a size [sizeDispatch] does not name selects.
     * @property flagBits the width of the discriminator where the flag header of the struct holding the sealed type
     * holds it, at the field's bit index, in place of bytes before the option.
     * @property discriminators the bytes of the discriminator of each option, in hex, by option name.
     * @property options the options, each a field holding a struct.
     */
    @Serializable
    @SerialName("sealed")
    data class Sealed(
        @SerialName("length_prefix") val lengthPrefix: LengthPrefix? = null,
        @SerialName("flag_bits") val flagBits: Int? = null,
        val base: String? = null,
        val fallback: String? = null,
        @SerialName("fallback_owns_discriminator") val fallbackOwnsDiscriminator: Boolean = false,
        @SerialName("size_dispatch") val sizeDispatch: Map<Int, String>? = null,
        @SerialName("size_fallback") val sizeFallback: String? = null,
        val discriminators: Map<String, String>,
        val options: List<Field>,
    ) : Type {

        /** The length of the option of a [Sealed] type, written after its discriminator. */
        @Serializable
        enum class LengthPrefix {
            /** One byte. */
            @SerialName("prefix8")
            BYTE,

            /** Two bytes. */
            @SerialName("prefix16")
            SHORT,

            /** One byte, or a sentinel byte followed by two. */
            @SerialName("prefix_overflow")
            OVERFLOW,
        }
    }

    /**
     * A sequence of options, each preceded by the discriminator that selects it.
     *
     * @property discriminators the bytes of the discriminator of each option, in hex, by option name.
     * @property options the options.
     */
    @Serializable
    @SerialName("open")
    data class Open(val discriminators: Map<String, String>, val options: List<Field>) : Type

    /**
     * Elements whose layout their holder decides.
     *
     * @property elements the elements.
     */
    @Serializable
    @SerialName("contextual")
    data class Contextual(val elements: List<Field>) : Type
}

/** The encoding of the characters of a [Type.Text] or [Type.Character]. */
@Serializable
enum class TextEncoding {
    @SerialName("utf8")
    UTF_8,

    @SerialName("ascii")
    ASCII,

    @SerialName("iso_8859_1")
    ISO_8859_1,

    @SerialName("utf16")
    UTF_16,
}

/**
 * The coding of the items of a collection as differences: the first item in full, each next one as the difference
 * from the one before.
 *
 * @property step the width of a difference, in bits.
 */
@Serializable
data class Delta(val step: Int)
