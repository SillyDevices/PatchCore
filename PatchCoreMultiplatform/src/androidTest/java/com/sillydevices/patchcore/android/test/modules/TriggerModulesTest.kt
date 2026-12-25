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
import com.sillydevices.patchcore.module.FactoryModule
import com.sillydevices.patchcore.module.FlatModule
import com.sillydevices.patchcore.module.PatchModule
import com.sillydevices.patchcore.module.PolyModule
import com.sillydevices.patchcore.module.factory.ModuleType
import com.sillydevices.patchcore.modules.TriggerCallbackModule
import com.sillydevices.patchcore.modules.TriggerTimestamp
import com.sillydevices.patchcore.modules.input.ScheduledTriggerModule
import com.sillydevices.patchcore.synth.ModularSynth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class TriggerModulesTest : BaseTest() {
    private class TestSynth : ModularSynth() {
        val source by module { ScheduledTriggerModule(auto, capacity = 2) }
        val feedback by module { TriggerCallbackModule(auto) }

        override val patch = createPatch {
            source.output connect feedback.trigger
        }
    }

    private fun render(synth: ModularSynth) =
        SynthTester().testModularSynth(synth, 0f, 0f, 1, 1, 0f)

    private fun fire(synth: TestSynth): Long {
        val frame = synth.renderFrame
        assertTrue(synth.source.trigger())
        render(synth)
        return frame
    }

    @Test
    fun preCreationSubscriptionReceivesBothEdgesOnOneNonRenderThread() {
        val synth = TestSynth()
        val events = LinkedBlockingQueue<Pair<Thread, TriggerTimestamp>>()
        synth.feedback.onTrigger { events.add(Thread.currentThread() to it) }
        patchCore.createSynth(synth)
        try {
            assertTrue(synth.source.scheduleTrigger(1))
            assertTrue(synth.source.scheduleTrigger(3))
            render(synth)
            val first = checkNotNull(events.poll(3, TimeUnit.SECONDS))
            val second = checkNotNull(events.poll(3, TimeUnit.SECONDS))
            assertTrue(first.first !== Thread.currentThread())
            assertTrue(first.first === second.first)
            assertEquals(1L, first.second.frame)
            assertEquals(3L, second.second.frame)
            assertTrue(first.second.timeNanos in 1L..second.second.timeNanos)
            assertEquals(second.second, synth.feedback.lastTrigger)
            assertEquals(0L, synth.feedback.onTrigger.droppedEventCount)
        } finally {
            synth.release()
        }
    }

    @Test
    fun lazyCallbackRegistrationFailsInConfigAndAfterCreation() {
        class LateMonitor(name: String) : FactoryModule(name, ModuleType.TriggerCallback) {
            val onTrigger by lazy {
                registerCallback("onTrigger") { TriggerTimestamp(it.readLong(), it.readLong()) }
            }
        }
        class Graph(subscribeInConfig: Boolean) : ModularSynth() {
            val monitor by module {
                LateMonitor(auto) config {
                    if (subscribeInConfig) onTrigger {}
                }
            }
        }

        val configFailure = runCatching { patchCore.createSynth(Graph(true)) }.exceptionOrNull()
        assertTrue(configFailure is IllegalStateException && configFailure.message.orEmpty().contains("monitor.onTrigger"))

        val synth = patchCore.createSynth(Graph(false))
        try {
            val failure = runCatching { synth.monitor.onTrigger {} }.exceptionOrNull()
            assertTrue(failure is IllegalStateException && failure.message.orEmpty().contains("monitor.onTrigger"))
        } finally {
            synth.release()
        }
    }

    @Test
    fun rejectedReuseLeavesTheOriginalSynthAndSubscriptionRunning() {
        val synth = patchCore.createSynth(TestSynth())
        class Duplicate : ModularSynth() {
            val monitor by module { synth.feedback }
        }

        val events = LinkedBlockingQueue<Long>()
        try {
            synth.feedback.onTrigger { events.add(it.frame) }
            assertTrue(runCatching { Duplicate() }.exceptionOrNull() is IllegalStateException)
            assertTrue(runCatching { patchCore.createSynth(synth) }.exceptionOrNull() is IllegalStateException)
            assertEquals(fire(synth), events.poll(3, TimeUnit.SECONDS))
        } finally {
            synth.release()
        }
        assertTrue(runCatching { Duplicate() }.exceptionOrNull() is IllegalStateException)
        assertTrue(runCatching { patchCore.createSynth(synth) }.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun replacementInheritsFirst128UnreadEventsAndOverflowRejectsNewEdges() {
        val synth = patchCore.createSynth(TestSynth())
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val port = synth.feedback.onTrigger
        val events = LinkedBlockingQueue<Long>()
        try {
            port {
                entered.countDown()
                resume.await(5, TimeUnit.SECONDS)
            }
            fire(synth)
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            val frames = List(132) { fire(synth) }
            assertEquals(4L, port.droppedEventCount)
            assertEquals(frames.last(), synth.feedback.lastTrigger?.frame)
            port { events.add(it.frame) }
            resume.countDown()
            frames.take(128).forEach { expected ->
                assertEquals(expected, events.poll(3, TimeUnit.SECONDS))
            }
            assertEquals(fire(synth), events.poll(3, TimeUnit.SECONDS))
        } finally {
            resume.countDown()
            synth.release()
        }
    }

    @Test
    fun selfUnsubscribeClearsUnreadEventsBeforeImmediateResubscription() {
        val synth = patchCore.createSynth(TestSynth())
        val switched = CountDownLatch(1)
        val events = LinkedBlockingQueue<Long>()
        val port = synth.feedback.onTrigger
        try {
            val resume = CountDownLatch(1)
            port {
                resume.await(3, TimeUnit.SECONDS)
                port(null)
                port { next -> events.add(next.frame) }
                switched.countDown()
            }
            fire(synth)
            fire(synth)
            resume.countDown()
            assertTrue(switched.await(3, TimeUnit.SECONDS))
            val expected = fire(synth)
            assertEquals(expected, events.poll(3, TimeUnit.SECONDS))
            assertEquals(0L, port.droppedEventCount)
        } finally {
            synth.release()
        }
    }

    @Test
    fun handlerFailureStopsSubscriptionAndAllowsRetry() {
        val synth = patchCore.createSynth(TestSynth())
        val worker = LinkedBlockingQueue<Thread>()
        val retried = LinkedBlockingQueue<Long>()
        try {
            synth.feedback.onTrigger {
                worker.add(Thread.currentThread())
                error("Test callback failure")
            }
            fire(synth)
            val failed = checkNotNull(worker.poll(3, TimeUnit.SECONDS))
            failed.join(3000)
            assertFalse(failed.isAlive)
            fire(synth)
            synth.feedback.onTrigger { retried.add(it.frame) }
            val expected = fire(synth)
            assertEquals(expected, retried.poll(3, TimeUnit.SECONDS))
        } finally {
            synth.release()
        }
    }

    private fun awaitIdlePoll(thread: Thread) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
        while (System.nanoTime() < deadline) {
            if (thread.state == Thread.State.TIMED_WAITING) return
            Thread.sleep(1)
        }
        error("Callback thread did not enter timed polling: ${thread.state}")
    }

    @Test
    fun idleReaderResumesForANewBurstAndStopsOnUnsubscribeWithoutMoreRendering() {
        val synth = patchCore.createSynth(TestSynth())
        val events = LinkedBlockingQueue<Pair<Thread, TriggerTimestamp>>()
        try {
            synth.feedback.onTrigger { events.add(Thread.currentThread() to it) }
            val first = fire(synth)
            val (worker, event) = checkNotNull(events.poll(3, TimeUnit.SECONDS))
            assertEquals(first, event.frame)
            awaitIdlePoll(worker)

            val burst = List(8) { fire(synth) }
            for (expected in burst) {
                val (thread, edge) = checkNotNull(events.poll(3, TimeUnit.SECONDS))
                assertTrue(worker === thread)
                assertEquals(expected, edge.frame)
            }

            awaitIdlePoll(worker)
            synth.feedback.onTrigger(null)
            worker.join(3000)
            assertFalse(worker.isAlive)
        } finally {
            synth.release()
        }
    }

    @Test
    fun releaseWakesNestedReaderAndClosesAllAliases() {
        class Monitor(name: String) : FlatModule(name) {
            private val feedback by module { TriggerCallbackModule(auto) }
            val input = feedback.trigger
            val onHit = feedback.onTrigger
        }
        class Nested : ModularSynth() {
            val source by module { ScheduledTriggerModule(auto) }
            val monitor by module { Monitor(auto) }
            override val patch = createPatch { source.output connect monitor.input }
        }
        val synth = patchCore.createSynth(Nested())
        val worker = AtomicReference<Thread>()
        val received = CountDownLatch(1)
        try {
            synth.monitor.onHit {
                worker.set(Thread.currentThread())
                received.countDown()
            }
            assertTrue(synth.source.trigger())
            render(synth)
            assertTrue(received.await(3, TimeUnit.SECONDS))
            awaitIdlePoll(worker.get())
        } finally {
            synth.release()
        }
        assertFalse(worker.get().isAlive)
        assertTrue(runCatching { synth.monitor.onHit {} }.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun independentPortsCanDeliverWhileAnotherHandlerIsBusy() {
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        class Dual : ModularSynth() {
            val source by module { ScheduledTriggerModule(auto) }
            val slow by module {
                TriggerCallbackModule(auto) config {
                    onTrigger {
                        entered.countDown()
                        resume.await(5, TimeUnit.SECONDS)
                    }
                }
            }
            val fast by module { TriggerCallbackModule(auto) }
            override val patch = createPatch {
                source.output connect slow.trigger
                source.output connect fast.trigger
            }
        }
        val synth = patchCore.createSynth(Dual())
        val fastEvents = LinkedBlockingQueue<Long>()
        try {
            synth.fast.onTrigger { fastEvents.add(it.frame) }
            assertTrue(synth.source.trigger())
            render(synth)
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            assertEquals(0L, fastEvents.poll(3, TimeUnit.SECONDS))
            val next = synth.renderFrame
            assertTrue(synth.source.trigger())
            render(synth)
            assertEquals(next, fastEvents.poll(3, TimeUnit.SECONDS))
        } finally {
            resume.countDown()
            synth.release()
        }
    }

    @Test
    fun nestedCallbackInPolyModuleIsRejectedBeforeNativeBinding() {
        class Child : PatchModule("child") {
            val feedback by module { TriggerCallbackModule(auto) }
        }
        class Voices : PolyModule("voices", 2) {
            val child by module { Child() }
        }
        class Invalid : ModularSynth() {
            val voices by module { Voices() }
        }
        val failure = runCatching { patchCore.createSynth(Invalid()) }.exceptionOrNull()
        assertTrue(failure is IllegalStateException && failure.message.orEmpty().contains("PolyModule"))
    }

    @Test
    fun adjacentTriggersAcrossBlockBoundaryProduceOneRisingEdge() {
        val synth = patchCore.createSynth(TestSynth())
        try {
            val boundary = synth.renderFrame + synth.frameSize
            assertTrue(synth.source.scheduleTrigger(boundary - 1, 0.75f))
            assertTrue(synth.source.scheduleTrigger(boundary, 0.5f))
            render(synth)
            val first = checkNotNull(synth.feedback.lastTrigger)
            assertEquals(boundary - 1, first.frame)
            render(synth)
            assertEquals(first, synth.feedback.lastTrigger)
            val next = fire(synth)
            assertEquals(next, checkNotNull(synth.feedback.lastTrigger).frame)
        } finally {
            synth.release()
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
            assertFalse(source.scheduleTrigger(target))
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
