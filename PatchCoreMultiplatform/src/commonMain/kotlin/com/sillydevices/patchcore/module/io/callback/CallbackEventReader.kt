/*
 * PatchCore — Modular Synthesizer Engine
 * Copyright (c) 2025 Evgenii Petrov
 *
 * This file is part of PatchCore.
 *
 * PatchCore is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * PatchCore is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU AGPL License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * Commercial licensing available: contact sillydevices@gmail.com
 */

package com.sillydevices.patchcore.module.io.callback

/** Valid only while decoding one event. Field order and types must match callbackFormat in C++. */
class CallbackEventReader internal constructor(private val types: String) {
    internal val buffer = ByteArray(types.fold(0) { size, type ->
        size + when (type) {
            'I', 'F' -> 4
            'J', 'D' -> 8
            else -> error("Unknown callback field: $type")
        }
    })
    private var field = 0
    private var offset = 0

    fun readInt(): Int = bits('I', 4).toInt()
    fun readLong(): Long = bits('J', 8)
    fun readFloat(): Float = Float.fromBits(bits('F', 4).toInt())
    fun readDouble(): Double = Double.fromBits(bits('D', 8))

    private fun bits(type: Char, size: Int): Long {
        check(types.getOrNull(field) == type) { "Expected $type at callback field $field in $types" }
        field++
        var value = 0L
        repeat(size) { i ->
            value = value or ((buffer[offset++].toLong() and 255) shl (8 * i))
        }
        return value
    }

    internal fun <T> decode(decoder: (CallbackEventReader) -> T): T {
        field = 0
        offset = 0
        val value = decoder(this)
        check(field == types.length) { "Unread callback fields in $types" }
        return value
    }
}
