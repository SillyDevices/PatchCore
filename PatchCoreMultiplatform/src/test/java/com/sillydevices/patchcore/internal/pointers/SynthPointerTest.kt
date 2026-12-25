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

package com.sillydevices.patchcore.internal.pointers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SynthPointerTest {
    @Test
    fun allSavedPointersCheckTheSameLifetimeOnEveryAddressRead() {
        val lifetime = SynthLifetime()
        val pointers = listOf(
            ModulePointer(1uL, lifetime),
            ModuleInputPointer(2uL, lifetime),
            ModuleOutputPointer(3uL, lifetime),
            UserInputPointer(4uL, lifetime),
            ModuleCallbackPointer(5uL, lifetime)
        )
        assertEquals(listOf(1uL, 2uL, 3uL, 4uL, 5uL), pointers.map { it.nativePointer })

        lifetime.release()
        for (pointer in pointers) {
            assertThrows(IllegalStateException::class.java) { pointer.nativePointer }
        }
    }

    @Test
    fun aliasesKeepValueEqualityButReusingAnAddressDoesNotReviveAnOldPointer() {
        val lifetime = SynthLifetime()
        val first = ModulePointer(1uL, lifetime)
        val alias = ModulePointer(1uL, lifetime)
        val saved = setOf(first)
        lifetime.release()

        val other = ModulePointer(1uL, SynthLifetime())
        assertEquals(first, alias)
        assertEquals(saved, setOf(alias))
        assertNotEquals(first, other)
        assertNotEquals(first, UserInputPointer(1uL, lifetime))
        assertThrows(IllegalStateException::class.java) { alias.nativePointer }
        assertEquals(1uL, other.nativePointer)
    }
}
