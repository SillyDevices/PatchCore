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

import com.sillydevices.patchcore.context.EmptyUserInputContext
import com.sillydevices.patchcore.context.UserInputContext
import com.sillydevices.patchcore.context.factory.ContextFactory
import com.sillydevices.patchcore.context.factory.createContextFactory
import com.sillydevices.patchcore.internal.NativeContext
import com.sillydevices.patchcore.internal.pointers.ModulePointer
import com.sillydevices.patchcore.internal.pointers.SynthLifetime
import com.sillydevices.patchcore.internal.pointers.UserInputPointer
import com.sillydevices.patchcore.module.factory.ModuleType
import com.sillydevices.patchcore.module.io.user.DiscreteUserInput
import com.sillydevices.patchcore.module.io.user.EnumUserInput
import com.sillydevices.patchcore.module.io.user.UserInput
import com.sillydevices.patchcore.module.io.user.proxy.ExposedModuleUserInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class DiscreteUserInputTest {
    @JvmInline
    private value class Channel(val number: Int)
    private enum class Mode { FIRST, SECOND }

    private class Controls : FactoryModule("controls", ModuleType("TEST")) {
        val channel = registerDiscreteUserInput<Channel>("channel") { it.number - 1 }
        val count = registerIntUserInput("count")
        val mode = registerEnumUserInput<Mode>("mode")
    }

    private class Voices : PolyModule("voices") {
        val controls by module { Controls() }
        val channel by expose(controls.channel)
        val mode by expose(controls.mode)
    }

    private class Parent : PatchModule("parent") {
        val voices by module { Voices() }
        val channel by expose(voices.channel, "selectedChannel")
        val mode by expose(voices.mode)
    }

    // Capture the integer sent to the platform without loading a native library.
    private fun bind(input: UserInput): List<Int> {
        val writes = mutableListOf<Int>()
        val factory = object : ContextFactory by createContextFactory() {
            override fun createUserInputContext(pointer: UserInputPointer) =
                object : UserInputContext by EmptyUserInputContext {
                    override fun setEnumUserInputValue(value: Int) {
                        writes.add(value)
                    }
                }
        }
        input.applyParentContext(UserInputPointer(1uL, SynthLifetime()), object : NativeContext<ModulePointer> {
            override fun getContextFactory() = factory
        })
        return writes
    }

    @Test
    fun integerInputPreservesTheFullSignedValue() {
        val input = Controls().count
        val writes = bind(input)
        input.setValue(Int.MIN_VALUE)
        input set Int.MAX_VALUE
        assertEquals(listOf(Int.MIN_VALUE, Int.MAX_VALUE), writes)
    }

    @Test
    fun nestedExposureRetainsEncodingAndUsesTheExposedContext() {
        val parent = Parent()
        val original = parent.voices.controls.channel
        val direct = bind(original)
        val exposed = bind(parent.channel)

        original.setValue(Channel(1))
        parent.channel set Channel(16)

        assertEquals("selectedChannel", parent.channel.name)
        assertSame(parent.voices.channel, (parent.channel as ExposedModuleUserInput).userInput)
        assertEquals(listOf(0), direct)
        assertEquals(listOf(15), exposed)
    }

    @Test
    fun enumKeepsItsTypeAndOrdinalThroughExposure() {
        val input: EnumUserInput<Mode> = Parent().mode
        val writes = bind(input)
        val discrete: DiscreteUserInput<Mode> = input
        val value: Enum<Mode> = Mode.SECOND

        input.setValue(value)
        input set Mode.FIRST
        discrete.setValue(Mode.SECOND)

        assertEquals(listOf(1, 0, 1), writes)
    }
}
