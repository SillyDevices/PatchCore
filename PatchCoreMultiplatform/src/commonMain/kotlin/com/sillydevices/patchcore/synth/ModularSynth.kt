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

package com.sillydevices.patchcore.synth

import com.sillydevices.patchcore.context.ModularSynthContext
import com.sillydevices.patchcore.context.ModuleContext
import com.sillydevices.patchcore.module.PatchModule

open class ModularSynth(): PatchModule("synth") {
    val monoOutput = registerInput("mono")
    val leftOutput = registerInput("left")
    val rightOutput = registerInput("right")

    private var released = false
    private val synthContext: ModularSynthContext
        get() {
            check(!released) { "ModularSynth has been released" }
            return moduleContext as? ModularSynthContext ?: error("ModularSynth has not been created")
        }

    /** Audio frames per DSP block, independent of the device's callback buffer size. */
    val frameSize: Int
        get() = synthContext.frameSize

    /**
     * Number of frames rendered by this synth, starting at zero and advancing by [frameSize] per block.
     * This is not the device playback position. The next block may already be in progress,
     * so schedule events ahead of this value. Stop reading before calling [release].
     */
    val renderFrame: Long
        get() = synthContext.renderFrame

    override fun applyContext(context: ModuleContext) {
        context as? ModularSynthContext ?: throw IllegalArgumentException("Context must be of type ModularSynthContext not ${context::class.simpleName}")
        check(moduleContext !== context) { "ModularSynth already initialized" }
        try {
            super.applyContext(context)
            onInitialized()
        } catch (failure: Throwable) {
            // Binding or initialization can fail partway through the graph.
            if (moduleContext === context && !released) release()
            throw failure
        }
    }

    /**
     * Stop rendering and external access to the graph first. Call on the control thread, not
     * from a delivery handler. After release, native access through any module or port of this
     * synth throws [IllegalStateException].
     */
    fun release() {
        val context = synthContext
        checkCanClose()
        released = true
        // Stop the whole graph before waiting for any module. Only the root owns native deletion.
        onClosing()
        onClosed()
        context.release()
    }
}