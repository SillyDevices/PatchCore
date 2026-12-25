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

import com.sillydevices.patchcore.context.EmptyModuleCallbackContext
import com.sillydevices.patchcore.context.EmptyModuleContext
import com.sillydevices.patchcore.context.ModuleCallbackContext
import com.sillydevices.patchcore.context.ModuleContext
import com.sillydevices.patchcore.context.factory.ContextFactory
import com.sillydevices.patchcore.context.factory.createContextFactory
import com.sillydevices.patchcore.internal.pointers.ModuleCallbackPointer
import com.sillydevices.patchcore.internal.pointers.SynthLifetime
import com.sillydevices.patchcore.module.factory.ModuleType
import com.sillydevices.patchcore.module.io.NamedIO
import com.sillydevices.patchcore.module.io.callback.ModuleCallback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class ModuleCallbackTest {
    private class Monitor(name: String) : FactoryModule(name, ModuleType("TEST")) {
        val hit = registerCallback("hit") { it.readInt() }
    }

    private class TestPort : ModuleCallbackContext by EmptyModuleCallbackContext {
        val events = LinkedBlockingQueue<Int>()
        var active = false
        override val fieldTypes = "I"
        override val droppedEventCount = 7L

        override fun setEnabled(enabled: Boolean) {
            active = enabled
        }

        override fun tryRead(buffer: ByteArray): Boolean {
            val value = events.poll() ?: return false
            ByteBuffer.wrap(buffer).order(ByteOrder.LITTLE_ENDIAN).putInt(value)
            return true
        }
    }

    // Exercise the normal module binding and delivery path without loading JNI.
    private fun bind(monitor: Monitor): TestPort {
        val port = TestPort()
        val lifetime = SynthLifetime()
        val factory = object : ContextFactory by createContextFactory() {
            override fun createModuleCallbackContext(pointer: ModuleCallbackPointer): ModuleCallbackContext {
                assertEquals(ModuleCallbackPointer(42uL, lifetime), pointer)
                return port
            }
        }
        monitor.applyContext(object : ModuleContext by EmptyModuleContext {
            override fun getContextFactory() = factory
            override fun getModuleCallbackPointer(callback: ModuleCallback<*>): ModuleCallbackPointer {
                val io: NamedIO = callback
                assertEquals(monitor.name, io.moduleName)
                assertEquals("hit", io.name)
                return ModuleCallbackPointer(42uL, lifetime)
            }
        })
        return port
    }

    @Test
    fun subscriptionUsesTypedContextOnlyAfterGraphInitialization() {
        val monitor = Monitor("monitor")
        val received = LinkedBlockingQueue<Int>()
        monitor.hit { received.add(it) }
        assertEquals(0L, monitor.hit.droppedEventCount)
        val port = bind(monitor)
        assertFalse(port.active)
        assertEquals(7L, monitor.hit.droppedEventCount)
        try {
            monitor.onInitialized()
            assertTrue(port.active)
            port.events.add(123456)
            assertEquals(123456, received.poll(3, TimeUnit.SECONDS))
        } finally {
            monitor.onClosing()
            monitor.onClosed()
        }
        assertFalse(port.active)
    }

    @Test
    fun nestedModulesStopAllReadersBeforeJoiningAndRejectSelfRelease() {
        class Group : PatchModule("group") {
            val first by module { Monitor(auto) }
            val second by module { Monitor(auto) }
        }
        val graph = object : PatchModule("root") {
            val group by module { Group() }
        }
        val first = bind(graph.group.first)
        val second = bind(graph.group.second)
        val readers = LinkedBlockingQueue<Pair<Thread, Throwable?>>()
        val resume = CountDownLatch(1)
        graph.group.first.hit {
            readers.add(Thread.currentThread() to runCatching { graph.checkCanClose() }.exceptionOrNull())
            resume.await(5, TimeUnit.SECONDS)
        }
        graph.group.second.hit {}
        graph.onInitialized()
        val reader: Thread
        try {
            assertTrue(first.active && second.active)
            first.events.add(1)
            val (thread, failure) = checkNotNull(readers.poll(3, TimeUnit.SECONDS))
            reader = thread
            assertTrue(failure is IllegalStateException)
            graph.checkCanClose()
            graph.onClosing()
            assertFalse(first.active || second.active)
            assertTrue(reader.isAlive)
        } finally {
            resume.countDown()
            if (first.active || second.active) graph.onClosing()
            graph.onClosed()
        }
        assertFalse(reader.isAlive)
    }
}
