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

import com.sillydevices.patchcore.internal.pointers.ModuleFactoryPointer
import com.sillydevices.patchcore.internal.pointers.ModuleOutputPointer
import com.sillydevices.patchcore.internal.pointers.ModulePointer
import com.sillydevices.patchcore.internal.pointers.SynthLifetime
import com.sillydevices.patchcore.ios.wrappers.polyModuleGetActiveVoicesCount
import com.sillydevices.patchcore.ios.wrappers.polyModuleNew
import com.sillydevices.patchcore.ios.wrappers.polyModuleSetActiveVoicesCount
import com.sillydevices.patchcore.ios.wrappers.polyModuleExposeDemuxOutput
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.cstr

@OptIn(ExperimentalForeignApi::class)
actual object PlatformPolyModule {

    internal actual fun new(
        moduleFactoryPointer: ModuleFactoryPointer,
        name: String,
        sampleRate: Int,
        polyphonyCount: Int,
        lifetime: SynthLifetime
    ): ModulePointer {
        return ModulePointer(
            polyModuleNew(moduleFactoryPointer.nativePointer, name.cstr, sampleRate, polyphonyCount),
            lifetime
        )
    }

    actual fun setActiveVoicesCount(polyModulePointer: ModulePointer, count: Int) {
        polyModuleSetActiveVoicesCount(polyModulePointer.nativePointer, count)
    }

    actual fun getActiveVoicesCount(polyModulePointer: ModulePointer): Int {
        return polyModuleGetActiveVoicesCount(polyModulePointer.nativePointer)
    }

    actual fun exposeDemuxOutput(polyModulePointer: ModulePointer, outputPointer: ModuleOutputPointer, withName: String, defaultVoice: Int) {
        polyModuleExposeDemuxOutput(polyModulePointer.nativePointer, outputPointer.nativePointer, withName.cstr, defaultVoice)
    }

}
