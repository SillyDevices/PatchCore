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
import com.sillydevices.patchcore.context.modules.TriggerFeedbackModuleContext
import com.sillydevices.patchcore.module.FactoryModule
import com.sillydevices.patchcore.module.factory.ModuleType

/**
 * [frame] is the exact absolute render frame of the edge. [timeNanos] is CLOCK_MONOTONIC
 * at detection on the render thread, not a sample clock or a device playback timestamp.
 */
data class TriggerTimestamp(val frame: Long, val timeNanos: Long)

/** A trigger sink. No audio output connection or Kotlin callback is required. */
class TriggerFeedbackModule(name: String = "triggerFeedback") :
    FactoryModule(name, ModuleType.TriggerFeedback) {

    val trigger = registerInput("trigger")

    /** Latest rising edge, or null before the first edge. Polling does not consume it. */
    val lastTrigger: TriggerTimestamp?
        get() {
            val control = moduleContext as? TriggerFeedbackModuleContext
                ?: error("Trigger feedback module not initialized")
            return control.lastTrigger
        }

    override fun createFrom(parentContext: PatchModuleContext) {
        require(parentContext !is PolyModuleContext && !parentContext.exposedIoAlreadyExists) {
            "Connect TriggerFeedbackModule outside the PolyModule"
        }
        val pointer = parentContext.createModule(this)
        applyContext(parentContext.getContextFactory().createModuleContext(
            TriggerFeedbackModuleContext::class, pointer, parentContext
        ))
    }
}
