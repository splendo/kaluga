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

package com.splendo.kaluga.bytes.annotations

/** Something a class generated for a [BytesLayout] cannot do, as [Lacks] records it. */
enum class MissingFeature {
    /**
     * It does not hold the bytes `BytesFormat` encodes, so it cannot wrap an encoded array in place: the view of a layout
     * byte-stuffed as a whole holds its frame unstuffed, and converts from and to the encoded bytes with `fromWire` and
     * `toWire`.
     */
    IN_PLACE_ENCODING,

    /** Reading it copies bytes: the view reads the items of a byte-stuffed collection from an unstuffed copy. */
    ZERO_COPY_READS,
}

/**
 * Written by the `com.splendo.kaluga.bytes.plugin` on a class it generated for a [BytesLayout] that cannot do [feature],
 * once for each such feature, so that code generated from the layout, in this module or another, can choose the
 * layout's other generation instead. A class without it lacks nothing.
 *
 * @property feature what the class cannot do.
 * @property reason why, as the processor puts it.
 */
@Repeatable
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS)
annotation class Lacks(val feature: MissingFeature, val reason: String)
