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

package com.sillydevices.patchcore.platform.modules

import com.sillydevices.patchcore.android.jni.modules.TriggerModulesJni
import com.sillydevices.patchcore.internal.pointers.ModulePointer
import com.sillydevices.patchcore.modules.TriggerTimestamp

internal actual object PlatformTriggerModules {
    actual fun scheduleTrigger(pointer: ModulePointer, frame: Long, velocity: Float): Boolean =
        TriggerModulesJni.scheduleTrigger(pointer.nativePointer, frame, velocity)

    actual fun trigger(pointer: ModulePointer, velocity: Float): Boolean =
        TriggerModulesJni.trigger(pointer.nativePointer, velocity)

    actual fun clearScheduledTriggers(pointer: ModulePointer) =
        TriggerModulesJni.clearScheduledTriggers(pointer.nativePointer)

    actual fun lastTrigger(pointer: ModulePointer): TriggerTimestamp? =
        TriggerModulesJni.lastTrigger(pointer.nativePointer)?.let { TriggerTimestamp(it[0], it[1]) }
}
