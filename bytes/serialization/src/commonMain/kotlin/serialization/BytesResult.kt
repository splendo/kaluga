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

package com.splendo.kaluga.bytes.serialization

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transform
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlin.jvm.JvmInline

sealed interface BytesResult<T> {
    @JvmInline
    value class Valid<T>(val value: T) : BytesResult<T>

    data class Invalid<T>(val actual: ByteArray, val error: SerializationException) : BytesResult<T> {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other == null || this::class != other::class) return false

            other as Invalid<*>

            if (!actual.contentEquals(other.actual)) return false
            if (error != other.error) return false

            return true
        }

        override fun hashCode(): Int {
            var result = actual.contentHashCode()
            result = 31 * result + error.hashCode()
            return result
        }
    }
}

fun <T> BytesFormat.safeDecode(deserializer: DeserializationStrategy<T>, bytes: ByteArray): BytesResult<T> = try {
    BytesResult.Valid(decodeFromByteArray(deserializer, bytes))
} catch (e: SerializationException) {
    BytesResult.Invalid(bytes, e)
}

fun <T, R : T> BytesResult<R>.valueOrElse(alternative: (ByteArray) -> T): T = when (this) {
    is BytesResult.Valid -> value
    is BytesResult.Invalid -> alternative(actual)
}

fun <T, R : T> BytesResult<R>.valueOrDefault(default: T) = valueOrElse { default }

/**
 * Maps each [BytesResult] of this [Flow] to its value, or to [alternative] applied to the bytes it was decoded from.
 * @param T the type emitted by the resulting [Flow]
 * @param R the type held by a [BytesResult.Valid]
 * @param alternative provides the value to emit for a [BytesResult.Invalid], given the bytes it holds
 * @return the [Flow] of [T]
 */
fun <T, R : T> Flow<BytesResult<R>>.valueOrElse(alternative: suspend (ByteArray) -> T): Flow<T> = map { result ->
    when (result) {
        is BytesResult.Valid -> result.value
        is BytesResult.Invalid -> alternative(result.actual)
    }
}

/**
 * Maps each [BytesResult] of this [Flow] to its value, or to [default] if it is a [BytesResult.Invalid].
 * @param T the type emitted by the resulting [Flow]
 * @param R the type held by a [BytesResult.Valid]
 * @param default the value to emit for a [BytesResult.Invalid]
 * @return the [Flow] of [T]
 */
fun <T, R : T> Flow<BytesResult<R>>.valueOrDefault(default: T): Flow<T> = valueOrElse { default }

/**
 * Maps each [BytesResult] of this [Flow] to its value, or to `null` if it is a [BytesResult.Invalid].
 * @param T the type held by a [BytesResult.Valid]
 * @return the [Flow] of [T] or `null`
 */
fun <T> Flow<BytesResult<T>>.valueOrNull(): Flow<T?> = valueOrElse<T?, T> { null }

/**
 * The values of the [BytesResult.Valid] of this [Flow]. A [BytesResult.Invalid] is dropped.
 * @param T the type held by a [BytesResult.Valid]
 * @return the [Flow] of [T]
 */
fun <T> Flow<BytesResult<T>>.values(): Flow<T> = transform { result ->
    if (result is BytesResult.Valid) {
        emit(result.value)
    }
}

/**
 * Invokes [action] for each [BytesResult.Invalid] of this [Flow], passing the bytes it holds and the
 * [SerializationException] that rejected them. Every [BytesResult] is emitted unchanged.
 * @param T the type held by a [BytesResult.Valid]
 * @param action called with the bytes of a [BytesResult.Invalid] and the [SerializationException] rejecting them
 * @return this [Flow]
 */
fun <T> Flow<BytesResult<T>>.onInvalid(action: suspend (ByteArray, SerializationException) -> Unit): Flow<BytesResult<T>> = onEach { result ->
    if (result is BytesResult.Invalid) {
        action(result.actual, result.error)
    }
}
