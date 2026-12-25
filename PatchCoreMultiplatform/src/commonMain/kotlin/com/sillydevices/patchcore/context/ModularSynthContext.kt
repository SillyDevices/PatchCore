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
import com.sillydevices.patchcore.internal.pointers.ModulePointer
import com.sillydevices.patchcore.module.factory.ModuleFactory
import com.sillydevices.patchcore.platform.PlatformModularSynth

interface ModularSynthContext : PatchModuleContext {
    val frameSize: Int
    val renderFrame: Long
}


class ModularSynthContextImpl(
    pointer: ModulePointer,
    moduleFactory: ModuleFactory,
    contextFactory: ContextFactory
) : ModularSynthContext, PatchModuleContextImpl(pointer, moduleFactory, contextFactory) {
    override val frameSize: Int = PlatformModularSynth.getFrameSize()

    override fun release() {
        val lifetime = getPointer().lifetime
        super.release()
        lifetime.release()
    }

    override val renderFrame: Long
        get() {
            val frame = PlatformModularSynth.getRenderFrame(getPointer())
            check(frame >= 0) { "Invalid native ModularSynth" }
            return frame
        }
}