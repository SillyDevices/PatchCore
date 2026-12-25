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

import com.sillydevices.patchcore.modules.PassModule
import com.sillydevices.patchcore.modules.TriggerCallbackModule
import com.sillydevices.patchcore.synth.ModularSynth
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleRegistrationTest {
    @Test
    fun duplicateInstanceInOnePatchFailsDuringDslConstruction() {
        class Duplicate : PatchModule("patch") {
            val first by module { PassModule(auto) }
            val second by module { first }
        }

        val failure = assertThrows(IllegalStateException::class.java) { Duplicate() }
        assertTrue(failure.message.orEmpty().contains("first"))
    }

    @Test
    @Suppress("DEPRECATION")
    fun bothDelegatesRejectSharingBeforeEitherSynthIsBound() {
        class Modern(monitor: TriggerCallbackModule) : ModularSynth() {
            val feedback by module { monitor }
        }
        class Legacy(monitor: TriggerCallbackModule) : ModularSynth() {
            val feedback by module(monitor)
        }

        val modern = Modern(TriggerCallbackModule("monitor"))
        assertThrows(IllegalStateException::class.java) { Legacy(modern.feedback) }
        val legacy = Legacy(TriggerCallbackModule("monitor"))
        assertThrows(IllegalStateException::class.java) { Modern(legacy.feedback) }
    }

    @Test
    fun nestedPatchesAreSingleUseButAliasesAndFreshInstancesAreAllowed() {
        class Part : PatchModule("part") {
            val pass by module { PassModule(auto) }
            val input by expose(pass.input)
        }
        class Graph(part: Part) : ModularSynth() {
            val child by module { part }
            val alias = child.pass
            val input by expose(child.input)
        }

        val first = Graph(Part())
        val second = Graph(Part())
        assertSame(first.child.pass, first.alias)
        assertNotSame(first.child.pass, second.child.pass)
        assertThrows(IllegalStateException::class.java) { Graph(first.child) }
    }
}
