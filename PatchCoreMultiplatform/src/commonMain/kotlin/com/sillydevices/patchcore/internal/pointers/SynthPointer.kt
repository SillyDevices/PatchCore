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

package com.sillydevices.patchcore.internal.pointers

import kotlin.concurrent.Volatile

/** Shared by one native graph. Callers must still stop external access before releasing it. */
internal class SynthLifetime {
    @Volatile
    private var released = false

    fun checkAlive() {
        check(!released) { "ModularSynth has been released" }
    }

    fun release() {
        released = true
    }
}

/** A borrowed address, valid only while its owning synth is alive. */
abstract class SynthPointer internal constructor(
    private val address: ULong,
    internal val lifetime: SynthLifetime
) : NativePointer {
    final override val nativePointer: ULong
        get() {
            lifetime.checkAlive()
            return address
        }

    // The same address may be reused by a later synth. Equality must also work after release.
    final override fun equals(other: Any?): Boolean =
        other is SynthPointer && this::class == other::class &&
            lifetime === other.lifetime && address == other.address

    final override fun hashCode(): Int = 31 * lifetime.hashCode() + address.hashCode()
}
