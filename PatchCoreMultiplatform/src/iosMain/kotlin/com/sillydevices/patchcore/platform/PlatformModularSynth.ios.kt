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

package com.sillydevices.patchcore.platform

import com.sillydevices.patchcore.internal.pointers.ModuleFactoryPointer
import com.sillydevices.patchcore.internal.pointers.ModulePointer
import com.sillydevices.patchcore.internal.pointers.SynthLifetime
import com.sillydevices.patchcore.ios.wrappers.modularSynthGetFrameSize
import com.sillydevices.patchcore.ios.wrappers.modularSynthGetRenderFrame
import com.sillydevices.patchcore.ios.wrappers.modularSynthNew
import kotlinx.cinterop.ExperimentalForeignApi

@OptIn(ExperimentalForeignApi::class)
actual object PlatformModularSynth {

    actual fun new(moduleFactoryPointer: ModuleFactoryPointer, sampleRate: Int): ModulePointer {
        return ModulePointer(
            modularSynthNew(moduleFactoryPointer.nativePointer, sampleRate),
            SynthLifetime()
        )
    }

    actual fun getFrameSize(): Int = modularSynthGetFrameSize()

    actual fun getRenderFrame(pointer: ModulePointer): Long =
        modularSynthGetRenderFrame(pointer.nativePointer)
}