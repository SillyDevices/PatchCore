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

import com.sillydevices.patchcore.context.EmptyModuleContext
import com.sillydevices.patchcore.context.ModuleContext
import com.sillydevices.patchcore.module.factory.ModuleType
import com.sillydevices.patchcore.modules.AttenuverterModule
import com.sillydevices.patchcore.synth.ModularSynth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PortRegistrationTest {
    private class Ports(name: String) : FactoryModule(name, ModuleType("TEST")) {
        val input by lazy { registerInput("input") }
        val output by lazy { registerOutput("output") }
        val gain by lazy { registerFloatUserInput("gain", 0f..1f) }
        val enabled by lazy { registerBooleanUserInput("enabled") }
        val layer by lazy { registerEnumUserInput<PatchLayer>("layer") }
        val index by lazy { registerIntUserInput("index") }
        val hit by lazy { registerCallback("hit") { it.readInt() } }

        fun portCount(): Int {
            var count = registeredInputs.size + registeredOutputs.size + registeredUserInputs.size
            forEachCallback { count++ }
            return count
        }
    }

    @Test
    fun registrationClosesAllPortKindsBeforeNativeBinding() {
        val graph = object : ModularSynth() {
            val ports by module { Ports(auto) }
        }
        val ports = graph.ports
        assertThrows(IllegalStateException::class.java) { ports.input }
        assertThrows(IllegalStateException::class.java) { ports.output }
        assertThrows(IllegalStateException::class.java) { ports.gain }
        assertThrows(IllegalStateException::class.java) { ports.enabled }
        assertThrows(IllegalStateException::class.java) { ports.layer }
        assertThrows(IllegalStateException::class.java) { ports.index }
        val failure = assertThrows(IllegalStateException::class.java) { ports.hit }
        assertTrue(failure.message.orEmpty().contains("ports.hit"))
        assertEquals(0, ports.portCount())
    }

    @Test
    fun directContextBindingAlsoClosesRegistration() {
        val ports = Ports("standalone")
        ports.applyContext(object : ModuleContext by EmptyModuleContext {})
        assertThrows(IllegalStateException::class.java) { ports.hit }
        assertThrows(IllegalStateException::class.java) { ports.input }
        assertEquals(0, ports.portCount())
    }

    @Test
    fun lateExposeCallsFailImmediately() {
        class Voices : PolyModule("voices") {
            val gain by module { AttenuverterModule(auto) }

            fun checkLateDeclarations() {
                assertThrows(IllegalStateException::class.java) { expose(gain.input) }
                assertThrows(IllegalStateException::class.java) { expose(gain.output) }
                assertThrows(IllegalStateException::class.java) { expose(gain.cv) }
                assertThrows(IllegalStateException::class.java) { exposeDemux(gain.output) }
            }
        }
        val graph = object : ModularSynth() {
            val voices by module { Voices() }
        }
        graph.voices.checkLateDeclarations()
    }

    @Test
    @Suppress("DEPRECATION")
    fun savedDelegatesCannotAddExposedPortsAfterRegistration() {
        class Voices : PolyModule("voices") {
            val gain by module { AttenuverterModule(auto) }
            val level by expose(gain.cv)
            private val input = expose(gain.input)
            private val output = expose(gain.output)
            private val control = expose(gain.cv)
            private val demux = exposeDemux(gain.output)

            fun addInput() = input.provideDelegate(this, ::gain)
            fun addOutput() = output.provideDelegate(this, ::gain)
            fun addControl() = control.provideDelegate(this, ::gain)
            fun addDemux() = demux.provideDelegate(this, ::gain)
            fun portCount() = exposedInputs.size + exposedOutputs.size + exposedUserInputs.size + demuxOutputs.size
        }
        val graph = object : ModularSynth() {
            val voices by module { Voices() }
        }
        val voices = graph.voices
        assertEquals(1, voices.portCount())
        assertThrows(IllegalStateException::class.java) { voices.addInput() }
        assertThrows(IllegalStateException::class.java) { voices.addOutput() }
        assertThrows(IllegalStateException::class.java) { voices.addControl() }
        assertThrows(IllegalStateException::class.java) { voices.addDemux() }
        assertThrows(IllegalStateException::class.java) { voices.exposeDemuxOutput(voices.gain.output, defaultVoice = 0) }
        assertEquals(1, voices.portCount())
    }
}
