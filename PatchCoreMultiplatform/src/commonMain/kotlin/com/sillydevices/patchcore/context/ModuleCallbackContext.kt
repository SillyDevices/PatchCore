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

package com.sillydevices.patchcore.context

import com.sillydevices.patchcore.context.factory.ContextFactory
import com.sillydevices.patchcore.internal.NativeContextWithPointer
import com.sillydevices.patchcore.internal.pointers.ModuleCallbackPointer
import com.sillydevices.patchcore.platform.module.PlatformModuleCallback

interface ModuleCallbackContext : NativeContextWithPointer<ModuleCallbackPointer> {
    val fieldTypes: String
    val droppedEventCount: Long
    fun setEnabled(enabled: Boolean)
    fun tryRead(buffer: ByteArray): Boolean
}

class ModuleCallbackContextImpl(
    private val pointer: ModuleCallbackPointer,
    private val contextFactory: ContextFactory
) : ModuleCallbackContext {
    override fun getPointer(): ModuleCallbackPointer = pointer
    override fun getContextFactory(): ContextFactory = contextFactory

    override val fieldTypes: String
        get() = PlatformModuleCallback.fieldTypes(pointer)

    override val droppedEventCount: Long
        get() = PlatformModuleCallback.droppedEventCount(pointer)

    override fun setEnabled(enabled: Boolean) = PlatformModuleCallback.setEnabled(pointer, enabled)

    override fun tryRead(buffer: ByteArray): Boolean = PlatformModuleCallback.tryRead(pointer, buffer)
}

object EmptyModuleCallbackContext : ModuleCallbackContext {
    private fun notBound(): Nothing = error("ModuleCallback context is not set")

    override fun getPointer(): ModuleCallbackPointer = notBound()
    override fun getContextFactory(): ContextFactory = notBound()
    override val fieldTypes: String get() = notBound()
    override val droppedEventCount: Long get() = 0L
    override fun setEnabled(enabled: Boolean): Unit = notBound()
    override fun tryRead(buffer: ByteArray): Boolean = notBound()
}
