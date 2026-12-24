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

package com.sillydevices.patchcore.platform.module

import com.sillydevices.patchcore.android.jni.module.ModuleCallbackJni
import com.sillydevices.patchcore.internal.pointers.ModuleCallbackPointer

internal actual object PlatformModuleCallback {
    actual fun fieldTypes(pointer: ModuleCallbackPointer): String =
        ModuleCallbackJni.fieldTypes(pointer.nativePointer)

    actual fun setEnabled(pointer: ModuleCallbackPointer, enabled: Boolean) =
        ModuleCallbackJni.setEnabled(pointer.nativePointer, enabled)

    actual fun tryRead(pointer: ModuleCallbackPointer, buffer: ByteArray): Boolean =
        ModuleCallbackJni.tryRead(pointer.nativePointer, buffer)

    actual fun droppedEventCount(pointer: ModuleCallbackPointer): Long =
        ModuleCallbackJni.droppedEventCount(pointer.nativePointer)
}

internal actual class CallbackLock {
    private val monitor = Object()

    actual fun <R> locked(block: () -> R): R = synchronized(monitor, block)

    actual fun awaitPoll(delayMs: Int) {
        try {
            monitor.wait(delayMs.toLong())
        } catch (_: InterruptedException) {
            // Recheck the subscription instead of abandoning a live port.
        }
    }

    actual fun wakeReader() = monitor.notify()
}

internal actual class CallbackThread actual constructor(name: String, run: () -> Unit) {
    private val thread = Thread(run, name)

    actual fun start() = thread.start()
    actual fun isCurrent() = Thread.currentThread() === thread

    actual fun join() {
        // An interrupt must not allow native deletion while a reader is still inside JNI.
        var interrupted = false
        while (thread.isAlive) {
            try {
                thread.join()
            } catch (_: InterruptedException) {
                interrupted = true
            }
        }
        if (interrupted) Thread.currentThread().interrupt()
    }
}
