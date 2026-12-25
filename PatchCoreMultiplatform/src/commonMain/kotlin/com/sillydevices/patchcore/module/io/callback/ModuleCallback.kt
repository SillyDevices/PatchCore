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

import com.sillydevices.patchcore.context.EmptyModuleCallbackContext
import com.sillydevices.patchcore.context.ModuleCallbackContext
import com.sillydevices.patchcore.internal.NativeContext
import com.sillydevices.patchcore.internal.pointers.ModuleCallbackPointer
import com.sillydevices.patchcore.internal.pointers.ModulePointer
import com.sillydevices.patchcore.module.io.NamedIO
import com.sillydevices.patchcore.platform.module.CallbackLock
import com.sillydevices.patchcore.platform.module.CallbackThread

/**
 * Asynchronous DSP events, delivered sequentially off the audio and UI threads.
 * The delivery thread drains queued events immediately and polls every 1–5 ms when idle.
 * Replace the single handler with port { ... }; port(null) unsubscribes and clears the queue.
 * A handler may unsubscribe itself. An exception stops only the failing subscription.
 */
class ModuleCallback<T> internal constructor(
    override val moduleName: String,
    override val name: String,
    private val decode: (CallbackEventReader) -> T
) : NamedIO {
    private class Subscription<T>(val handler: (T) -> Unit)

    // Only control and delivery threads take this lock. Never hold it across user code or join.
    private val lock = CallbackLock()
    private var subscription: Subscription<T>? = null
    private var worker: CallbackThread? = null
    private var context: ModuleCallbackContext = EmptyModuleCallbackContext
    private var ready = false
    private var released = false

    /** Number of incoming events rejected because the queue was full, excluding explicit clears. */
    val droppedEventCount: Long
        get() = lock.locked {
            check(!released) { "Callback already released" }
            context.droppedEventCount
        }

    operator fun invoke(callback: ((T) -> Unit)?) = lock.locked {
        check(!released) { "Callback already released" }
        val wasActive = subscription != null
        subscription = callback?.let { Subscription(it) }
        if (ready && wasActive != (callback != null)) updateDelivery()
    }

    internal fun applyParentContext(pointer: ModuleCallbackPointer, parentContext: NativeContext<ModulePointer>) {
        val newContext = parentContext.getContextFactory().createModuleCallbackContext(pointer)
        lock.locked {
            check(context === EmptyModuleCallbackContext && !released) { "Callback context already set" }
            context = newContext
        }
    }

    internal fun activate() = lock.locked {
        ready = true
        if (subscription != null) updateDelivery()
    }

    private fun updateDelivery() {
        context.setEnabled(subscription != null)
        if (subscription == null) {
            lock.wakeReader()
            return
        }
        if (worker == null) {
            try {
                val reader = CallbackEventReader(context.fieldTypes)
                val thread = CallbackThread("PatchCore.$moduleName.$name") { deliver(reader) }
                worker = thread
                thread.start()
            } catch (failure: Throwable) {
                worker = null
                subscription = null
                context.setEnabled(false)
                throw failure
            }
        }
    }

    private fun deliver(reader: CallbackEventReader) {
        while (true) {
            val recipient = dequeue(reader) ?: return
            try {
                recipient.handler(reader.decode(decode))
            } catch (failure: Throwable) {
                lock.locked {
                    if (subscription === recipient) {
                        subscription = null
                        updateDelivery()
                    }
                }
                failure.printStackTrace()
            }
        }
    }

    // Claim the handler and one event together. Each successful read resets the
    // backoff; as long as the queue has data the next call never sleeps.
    private fun dequeue(reader: CallbackEventReader): Subscription<T>? = lock.locked {
        var delayMs = 1
        var current = subscription
        while (current != null && !context.tryRead(reader.buffer)) {
            lock.awaitPoll(delayMs)
            delayMs = (delayMs + 1).coerceAtMost(5)
            current = subscription
        }
        // During shutdown the owner still needs this thread for the join phase.
        if (current == null && !released) worker = null
        current
    }

    internal fun isDeliveryThread() = lock.locked { worker?.isCurrent() == true }

    internal fun close() = lock.locked {
        released = true
        subscription = null
        if (context !== EmptyModuleCallbackContext) updateDelivery()
    }

    internal fun awaitClosed() {
        val thread = lock.locked { worker }
        thread?.join()
        lock.locked {
            worker = null
            context = EmptyModuleCallbackContext
        }
    }
}
