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

package com.sillydevices.patchcore.module

import com.sillydevices.patchcore.module.io.callback.CallbackEventReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class CallbackEventReaderTest {
    @Test
    fun mixedFieldsAndSignedBitsRoundTrip() {
        val reader = CallbackEventReader("IDFJ")
        ByteBuffer.wrap(reader.buffer).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(-2).putDouble(1.0).putFloat(0.5f).putLong(Long.MIN_VALUE + 42)
        repeat(2) {
            reader.decode {
                assertEquals(-2, it.readInt())
                assertEquals(1.0, it.readDouble(), 0.0)
                assertEquals(0.5f, it.readFloat(), 0f)
                assertEquals(Long.MIN_VALUE + 42, it.readLong())
            }
        }
    }

    @Test
    fun rejectsTypeMismatchUnreadFieldsAndOverread() {
        val reader = CallbackEventReader("I")
        assertTrue(runCatching { reader.decode { it.readFloat() } }.isFailure)
        assertTrue(runCatching { reader.decode { Unit } }.isFailure)
        assertTrue(runCatching { reader.decode { it.readInt(); it.readInt() } }.isFailure)
    }
}
