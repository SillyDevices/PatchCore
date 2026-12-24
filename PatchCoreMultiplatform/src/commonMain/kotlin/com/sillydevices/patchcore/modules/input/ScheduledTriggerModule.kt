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

package com.sillydevices.patchcore.modules.input

import com.sillydevices.patchcore.context.PatchModuleContext
import com.sillydevices.patchcore.context.PolyModuleContext
import com.sillydevices.patchcore.context.modules.ScheduledTriggerModuleContext
import com.sillydevices.patchcore.module.FactoryModule
import com.sillydevices.patchcore.module.factory.ModuleParameter
import com.sillydevices.patchcore.module.factory.ModuleType

/**
 * One lane of one-frame pulses on the synth's absolute render timeline.
 * Connect it outside a PolyModule. Like other sources it only runs while reachable.
 * Submit events ahead of rendering: each block takes a snapshot of the queue.
 */
class ScheduledTriggerModule(
    name: String = "scheduledTrigger",
    val capacity: Int = 1024
) : FactoryModule(name, ModuleType.ScheduledTrigger) {
    init {
        require(capacity in 1..65536) { "Trigger capacity must be in 1..65536" }
    }

    override val parameters = listOf(ModuleParameter("capacity", capacity))
    val output = registerOutput("output")

    /** Changes on the pulse frame and holds its value until the next pulse. */
    val velocity = registerOutput("velocity")

    private val control: ScheduledTriggerModuleContext
        get() = moduleContext as? ScheduledTriggerModuleContext ?: error("Trigger module not initialized")

    /**
     * Enqueues an absolute [frame] in ascending order, with at least one low frame
     * between pulses. Returns false on invalid velocity (outside 0..1), a full queue,
     * a past frame or a spacing/order violation. Late events are dropped, never shifted.
     */
    fun scheduleTrigger(frame: Long, velocity: Float = 1f): Boolean =
        control.scheduleTrigger(frame, velocity)

    /** Requests the first available gap. Returns false if already pending or velocity is invalid. */
    fun trigger(velocity: Float = 1f): Boolean = control.trigger(velocity)

    /** Reopens the full queue immediately. Does not change a block already being processed. */
    fun clearScheduledTriggers() = control.clearScheduledTriggers()

    override fun createFrom(parentContext: PatchModuleContext) {
        require(parentContext !is PolyModuleContext && !parentContext.exposedIoAlreadyExists) {
            "Connect ScheduledTriggerModule outside the PolyModule"
        }
        val pointer = parentContext.createModule(this)
        applyContext(parentContext.getContextFactory().createModuleContext(
            ScheduledTriggerModuleContext::class, pointer, parentContext
        ))
    }
}
