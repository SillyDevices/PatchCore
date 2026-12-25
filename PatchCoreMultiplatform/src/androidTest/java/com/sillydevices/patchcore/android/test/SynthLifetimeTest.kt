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

package com.sillydevices.patchcore.android.test

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sillydevices.patchcore.android.utils.BaseTest
import com.sillydevices.patchcore.module.FlatModule
import com.sillydevices.patchcore.module.PatchModule
import com.sillydevices.patchcore.module.PolyModule
import com.sillydevices.patchcore.modules.AttenuverterModule
import com.sillydevices.patchcore.modules.TriggerCallbackModule
import com.sillydevices.patchcore.modules.input.ScheduledTriggerModule
import com.sillydevices.patchcore.platform.module.PlatformModule
import com.sillydevices.patchcore.platform.module.PlatformPatchModule
import com.sillydevices.patchcore.synth.ModularSynth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SynthLifetimeTest : BaseTest() {
    private class Triggers : ModularSynth() {
        val source by module { ScheduledTriggerModule(auto) }
        val monitor by module { TriggerCallbackModule(auto) }
    }

    private fun assertReleased(action: () -> Unit) {
        val failure = runCatching(action).exceptionOrNull()
        assertTrue("Expected a released synth, got $failure", failure is IllegalStateException)
        assertEquals("ModularSynth has been released", failure?.message)
    }

    @Test
    fun releaseClosesSavedPointersAndTriggerOperationsOnlyForTheirOwner() {
        val other = patchCore.createSynth(Triggers())
        try {
            val synth = patchCore.createSynth(Triggers())
            val source = synth.source
            val monitor = synth.monitor
            val pointers = try {
                listOf(
                    synth.pointer, synth.monoOutput.pointer, source.pointer, source.output.pointer,
                    monitor.pointer, monitor.trigger.pointer,
                    PlatformPatchModule.getModule(synth.pointer, source.name),
                    PlatformModule.getModuleCallback(monitor.pointer, monitor.onTrigger.name)
                ).also { pointers -> pointers.forEach { assertTrue(it.nativePointer != 0uL) } }
            } finally {
                synth.release()
            }

            // Check the addresses before calling any method that would otherwise enter JNI.
            pointers.forEach { pointer -> assertReleased { pointer.nativePointer } }
            assertReleased { source.trigger() }
            assertReleased { source.scheduleTrigger(64) }
            assertReleased { source.clearScheduledTriggers() }
            assertReleased { monitor.lastTrigger }
            assertTrue(other.source.trigger())
            assertEquals(0L, other.renderFrame)
        } finally {
            other.release()
        }
    }

    @Test
    fun releaseReachesNestedPolyphonicProxiesAndExposedPorts() {
        class Gain(name: String) : PatchModule(name) {
            val attenuator by module { AttenuverterModule(auto) }
            val level by expose(attenuator.cv)
            val output by expose(attenuator.output)
        }
        class Voice(name: String) : FlatModule(name) {
            val gain by module { Gain(auto) }
        }
        class Voices(name: String) : PolyModule(name, 2) {
            val voice by module { Voice(auto) }
            val output by exposeDemux(voice.gain.output)
        }
        class Graph : ModularSynth() {
            val voices by module { Voices(auto) }
        }

        val synth = patchCore.createSynth(Graph())
        val voices = synth.voices
        val gain = voices.voice.gain
        val level = gain.level
        val pointers = try {
            level.setValue(0.5f)
            listOf(
                voices.pointer, voices.voice.pointer, gain.pointer, gain.attenuator.pointer,
                gain.attenuator.cv.pointer, level.pointer, gain.output.pointer, voices.output.pointer
            )
        } finally {
            synth.release()
        }
        pointers.forEach { pointer -> assertReleased { pointer.nativePointer } }
        assertReleased { level.setValue(0.25f) }
        assertReleased { voices.getActiveVoicesCount() }
        assertReleased { voices.output.setVoiceIndex(0) }
    }

    @Test
    fun failedConfigurationClosesAlreadyBoundPointersAndPreservesTheError() {
        val failure = IllegalArgumentException("configuration failed")
        class Invalid : ModularSynth() {
            val source by module { ScheduledTriggerModule(auto) }
            val gain by module { AttenuverterModule(auto) config { throw failure } }
        }

        val synth = Invalid()
        assertSame(failure, runCatching { patchCore.createSynth(synth) }.exceptionOrNull())
        assertReleased { synth.source.pointer.nativePointer }
        assertReleased { synth.gain.cv.pointer.nativePointer }
        assertReleased { synth.source.trigger() }
        assertReleased { synth.gain.cv.setValue(0.5f) }
    }
}
