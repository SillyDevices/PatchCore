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

internal expect object PlatformModuleCallback {
    fun fieldTypes(pointer: ModuleCallbackPointer): String
    fun setEnabled(pointer: ModuleCallbackPointer, enabled: Boolean)
    fun tryRead(pointer: ModuleCallbackPointer, buffer: ByteArray): Boolean
    fun droppedEventCount(pointer: ModuleCallbackPointer): Long
}

internal expect class CallbackLock() {
    fun <R> locked(block: () -> R): R

    // Both operations require the lock. Waiting releases it until timeout or shutdown.
    fun awaitPoll(delayMs: Int)
    fun wakeReader()
}

internal expect class CallbackThread(name: String, run: () -> Unit) {
    fun start()
    fun isCurrent(): Boolean
    fun join()
}
