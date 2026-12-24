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

package com.sillydevices.patchcore.android.test.modules

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sillydevices.patchcore.android.utils.BaseTest
import com.sillydevices.patchcore.android.utils.SynthTester
import com.sillydevices.patchcore.modules.TriggerFeedbackModule
import com.sillydevices.patchcore.modules.input.ScheduledTriggerModule
import com.sillydevices.patchcore.synth.ModularSynth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TriggerModulesTest : BaseTest() {
    private class TestSynth : ModularSynth() {
        val source by module { ScheduledTriggerModule(auto, capacity = 2) }
        val feedback by module { TriggerFeedbackModule(auto) }

        override val patch = createPatch {
            source.output connect feedback.trigger
        }
    }

    @Test
    fun scheduleAndReadLastTriggerWithoutConnectingAudioOutput() {
        val synth = patchCore.createSynth(TestSynth())
        try {
            val tester = SynthTester()
            val source = synth.source
            val feedback = synth.feedback
            val target = synth.renderFrame + synth.frameSize + 3
            assertNull(feedback.lastTrigger)
            assertTrue(source.scheduleTrigger(target, 0.75f))
            assertFalse(source.scheduleTrigger(target + 1))
            assertTrue(source.scheduleTrigger(target + 2))
            assertFalse(source.scheduleTrigger(target + 4))

            tester.testModularSynth(synth, 0f, 0f, 1, 1, 0f)
            assertNull(feedback.lastTrigger)
            tester.testModularSynth(synth, 0f, 0f, 1, 1, 0f)
            val last = checkNotNull(feedback.lastTrigger)
            assertEquals(target + 2, last.frame)
            assertTrue(last.timeNanos > 0L)
            assertEquals(last, feedback.lastTrigger)
            assertFalse(source.scheduleTrigger(target))

            val now = synth.renderFrame
            assertTrue(source.scheduleTrigger(now + 5))
            source.clearScheduledTriggers()
            assertTrue(source.trigger(0f))
            tester.testModularSynth(synth, 0f, 0f, 1, 1, 0f)
            val manual = checkNotNull(feedback.lastTrigger)
            assertEquals(now, manual.frame)
            assertTrue(manual.timeNanos >= last.timeNanos)
        } finally {
            synth.release()
        }
    }
}
