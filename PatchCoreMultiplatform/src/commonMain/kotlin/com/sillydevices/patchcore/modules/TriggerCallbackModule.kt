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

package com.sillydevices.patchcore.modules

import com.sillydevices.patchcore.context.PatchModuleContext
import com.sillydevices.patchcore.context.PolyModuleContext
import com.sillydevices.patchcore.context.modules.TriggerCallbackModuleContext
import com.sillydevices.patchcore.module.FactoryModule
import com.sillydevices.patchcore.module.factory.ModuleType

/**
 * [frame] is the exact absolute render frame of the edge. [timeNanos] is CLOCK_MONOTONIC
 * at detection on the render thread, not a sample clock or a device playback timestamp.
 */
data class TriggerTimestamp(val frame: Long, val timeNanos: Long)

/**
 * A trigger sink. No audio output connection or Kotlin callback is required.
 *
 * Supported only directly in a `ModularSynth` or in a `FlatModule` that shares the synth's graph.
 * Placement inside a nested `PatchModule` or a `PolyModule` is not supported. To monitor a trigger
 * generated inside a patch, expose the signal as a patch output and connect it to [trigger]
 * in the synth's graph.
 *
 * Disconnecting does not reset the edge detector. After reconnecting, let the module process
 * a low [trigger] level before the next pulse so it can detect a new rising edge.
 */
class TriggerCallbackModule(name: String = "triggerCallback") :
    FactoryModule(name, ModuleType.TriggerCallback) {

    val trigger = registerInput("trigger")

    /** Rising edges on a dedicated delivery thread. Buffers up to 128 edges; drops new edges when full. */
    val onTrigger = registerCallback("onTrigger") {
        TriggerTimestamp(frame = it.readLong(), timeNanos = it.readLong())
    }

    /** Latest rising edge, or null before the first edge. Polling does not consume it. */
    val lastTrigger: TriggerTimestamp?
        get() {
            val control = moduleContext as? TriggerCallbackModuleContext
                ?: error("Trigger callback module not initialized")
            return control.lastTrigger
        }

    override fun createFrom(parentContext: PatchModuleContext) {
        require(parentContext !is PolyModuleContext && !parentContext.exposedIoAlreadyExists) {
            "Connect TriggerCallbackModule outside the PolyModule"
        }
        val pointer = parentContext.createModule(this)
        applyContext(parentContext.getContextFactory().createModuleContext(
            TriggerCallbackModuleContext::class, pointer, parentContext
        ))
    }
}
