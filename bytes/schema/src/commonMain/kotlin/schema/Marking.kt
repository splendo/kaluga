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
 * How the end of a string or collection is known, written as an object keyed on its `kind`.
 *
 * The length a prefix holds is the number of bytes of a string, and the number of items of a collection.
 */
sealed interface Marking {

    /** Nothing marks the end: it runs to the end of its holder. */
    @Serializable
    @SerialName("unmarked")
    data object Unmarked : TextMarking, CollectionMarking

    /** A one-byte length comes first. */
    @Serializable
    @SerialName("prefix8")
    data object Prefix8 : TextMarking, CollectionMarking

    /** A two-byte length comes first. */
    @Serializable
    @SerialName("prefix16")
    data object Prefix16 : TextMarking, CollectionMarking

    /**
     * A one-byte length comes first or, where the length does not fit in a byte, [sentinel] and a two-byte length.
     *
     * @property sentinel the byte that announces a two-byte length, in hex.
     */
    @Serializable
    @SerialName("prefix_overflow")
    data class PrefixOverflow(val sentinel: String) :
        TextMarking,
        CollectionMarking

    /**
     * A byte marks the end.
     *
     * @property terminator the byte, in hex.
     */
    @Serializable
    @SerialName("terminated")
    data class Terminated(val terminator: String) :
        TextMarking,
        CollectionMarking

    /**
     * A zero byte marks the end.
     * @property optional whether a value ending before the terminator is also read, the end of what holds it taken as
     * the end of the text. A writer always writes the terminator.
     */
    @Serializable
    @SerialName("null_terminated")
    data class NullTerminated(val optional: Boolean = false) : TextMarking

    /**
     * The bytes are stuffed, so a terminator marks the end.
     *
     * @property stuffing the byte stuffing.
     * @property terminator the byte that marks the end, in hex.
     */
    @Serializable
    @SerialName("stuffed")
    data class Stuffed(val stuffing: Stuffing, val terminator: String) : TextMarking

    /**
     * The string always takes [length] bytes, padded with zero bytes.
     *
     * @property length the number of bytes.
     */
    @Serializable
    @SerialName("fixed")
    data class Fixed(val length: Int) : TextMarking

    /**
     * The collection always has [count] items, so nothing is written for it.
     *
     * @property count the number of items, or entries of a map.
     */
    @Serializable
    @SerialName("fixed_count")
    data class FixedCount(val count: Int) : CollectionMarking

    /**
     * The number of items comes first.
     *
     * @property lengths the lengths the number is written in, in bits.
     */
    @Serializable
    @SerialName("count")
    data class Count(val lengths: List<Int>) : CollectionMarking

    /**
     * The number of items is held in the flag header, from the first bit of the field.
     *
     * @property bits the width of the number in the flag header.
     */
    @Serializable
    @SerialName("flag_count")
    data class FlagCount(val bits: Int) : CollectionMarking
}

/** How the end of a [Type.Text] is known. */
@Serializable
sealed interface TextMarking : Marking

/** How the number of items of a [Type.ListOf] or [Type.MapOf] is known. */
@Serializable
sealed interface CollectionMarking : Marking
