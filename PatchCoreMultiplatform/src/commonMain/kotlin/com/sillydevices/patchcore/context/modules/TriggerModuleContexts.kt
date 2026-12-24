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

package com.sillydevices.patchcore.context.modules

import com.sillydevices.patchcore.context.ModuleContext
import com.sillydevices.patchcore.context.ModuleContextImpl
import com.sillydevices.patchcore.context.factory.ContextFactory
import com.sillydevices.patchcore.internal.pointers.ModulePointer
import com.sillydevices.patchcore.modules.TriggerTimestamp
import com.sillydevices.patchcore.platform.modules.PlatformTriggerModules

interface ScheduledTriggerModuleContext : ModuleContext {
    fun scheduleTrigger(frame: Long, velocity: Float): Boolean
    fun trigger(velocity: Float): Boolean
    fun clearScheduledTriggers()
}

internal class ScheduledTriggerModuleContextImpl(pointer: ModulePointer, factory: ContextFactory) :
    ModuleContextImpl(pointer, factory), ScheduledTriggerModuleContext {

    override fun scheduleTrigger(frame: Long, velocity: Float): Boolean =
        PlatformTriggerModules.scheduleTrigger(getPointer(), frame, velocity)

    override fun trigger(velocity: Float): Boolean =
        PlatformTriggerModules.trigger(getPointer(), velocity)

    override fun clearScheduledTriggers() =
        PlatformTriggerModules.clearScheduledTriggers(getPointer())
}

interface TriggerCallbackModuleContext : ModuleContext {
    val lastTrigger: TriggerTimestamp?
}

internal class TriggerCallbackModuleContextImpl(pointer: ModulePointer, factory: ContextFactory) :
    ModuleContextImpl(pointer, factory), TriggerCallbackModuleContext {

    override val lastTrigger: TriggerTimestamp?
        get() = PlatformTriggerModules.lastTrigger(getPointer())
}
