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
 * What wraps the bytes of a type: in order, the [prefix], the body, the [checksum] over the body and the [postfix],
 * with the body and checksum byte-stuffed by [stuffing].
 *
 * @property prefix the bytes before the body, in hex.
 * @property postfix the bytes after the checksum, in hex.
 * @property checksum the CRC written after the body.
 * @property stuffing the byte stuffing of the body and checksum.
 * @property terminator the byte that ends the stuffed bytes, in hex; without it, they run to the end of their holder.
 */
@Serializable
data class Frame(val prefix: String? = null, val postfix: String? = null, val checksum: Checksum? = null, val stuffing: Stuffing? = null, val terminator: String? = null)

/**
 * The parameters of a CRC, the [Rocksoft model](https://reveng.sourceforge.io/crc-catalogue/), written in the byte
 * order of the values of what it is computed over.
 *
 * @property width the width of the CRC, in bits.
 * @property polynomial the polynomial, in hex without its top bit.
 * @property init the initial value, in hex.
 * @property xorOut what the final value is XORed with, in hex.
 * @property reflectIn whether each input byte is reflected.
 * @property reflectOut whether the final value is reflected.
 */
@Serializable
data class Checksum(
    val width: Int,
    val polynomial: String,
    val init: String,
    @SerialName("xor_out") val xorOut: String,
    @SerialName("reflect_in") val reflectIn: Boolean,
    @SerialName("reflect_out") val reflectOut: Boolean,
)

/** A byte stuffing scheme, written as an object keyed on its `kind`. Bytes are in hex. */
@Serializable
sealed interface Stuffing {

    /**
     * CSAFE: the bytes that share the bits of [escape] outside [mask] are written as [escape] followed by their bits
     * within [mask].
     *
     * @property escape the escape byte.
     * @property mask the low bits that tell the escaped bytes apart.
     */
    @Serializable
    @SerialName("csafe")
    data class CSafe(val escape: String, val mask: String) : Stuffing

    /**
     * PPP or HDLC style: [delimiter], [escape] and every byte of [additional] are written as [escape] followed by the
     * byte XORed with [key].
     *
     * @property escape the escape byte.
     * @property delimiter the byte that delimits a frame.
     * @property additional the other bytes that are escaped.
     * @property key the key escaped bytes are XORed with.
     */
    @Serializable
    @SerialName("xor")
    data class Xor(val escape: String, val delimiter: String, val additional: List<String>, val key: String) : Stuffing

    /**
     * SLIP (RFC 1055): [end] is written as [escape] [escapedEnd], and [escape] as [escape] [escapedEsc].
     *
     * @property end the byte that ends a frame.
     * @property escape the escape byte.
     * @property escapedEnd the byte that follows [escape] for [end].
     * @property escapedEsc the byte that follows [escape] for [escape].
     */
    @Serializable
    @SerialName("slip")
    data class Slip(val end: String, val escape: String, @SerialName("escaped_end") val escapedEnd: String, @SerialName("escaped_esc") val escapedEsc: String) : Stuffing

    /** Consistent Overhead Byte Stuffing, which leaves no zero byte. */
    @Serializable
    @SerialName("cobs")
    data object Cobs : Stuffing
}
