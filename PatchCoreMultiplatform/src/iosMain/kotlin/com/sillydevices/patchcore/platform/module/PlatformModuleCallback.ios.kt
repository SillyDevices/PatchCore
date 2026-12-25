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

import com.sillydevices.patchcore.internal.pointers.ModuleCallbackPointer
import com.sillydevices.patchcore.ios.wrappers.moduleCallbackDroppedEventCount
import com.sillydevices.patchcore.ios.wrappers.moduleCallbackFieldTypes
import com.sillydevices.patchcore.ios.wrappers.moduleCallbackSetEnabled
import com.sillydevices.patchcore.ios.wrappers.moduleCallbackTryRead
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.NSThread
import platform.Foundation.dateWithTimeIntervalSinceNow

@OptIn(ExperimentalForeignApi::class)
internal actual object PlatformModuleCallback {
    actual fun fieldTypes(pointer: ModuleCallbackPointer): String =
        checkNotNull(moduleCallbackFieldTypes(pointer.nativePointer)).toKString()

    actual fun setEnabled(pointer: ModuleCallbackPointer, enabled: Boolean) =
        moduleCallbackSetEnabled(pointer.nativePointer, enabled)

    actual fun tryRead(pointer: ModuleCallbackPointer, buffer: ByteArray): Boolean = buffer.usePinned {
        moduleCallbackTryRead(pointer.nativePointer, it.addressOf(0), buffer.size)
    }

    actual fun droppedEventCount(pointer: ModuleCallbackPointer): Long =
        moduleCallbackDroppedEventCount(pointer.nativePointer)
}

internal actual class CallbackLock {
    private val condition = NSCondition()

    actual fun <R> locked(block: () -> R): R {
        condition.lock()
        try {
            return block()
        } finally {
            condition.unlock()
        }
    }

    @OptIn(ExperimentalForeignApi::class)
    actual fun awaitPoll(delayMs: Int) {
        autoreleasepool {
            condition.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(delayMs / 1000.0))
        }
    }

    actual fun wakeReader() = condition.signal()
}

internal actual class CallbackThread actual constructor(name: String, run: () -> Unit) {
    private val completion = NSCondition()
    private var finished = false
    private val thread = NSThread {
        try {
            run()
        } finally {
            completion.lock()
            finished = true
            completion.broadcast()
            completion.unlock()
        }
    }.apply { this.name = name }

    actual fun start() = thread.start()
    actual fun isCurrent() = NSThread.currentThread == thread
    actual fun join() {
        completion.lock()
        while (!finished) completion.wait()
        completion.unlock()
    }
}
