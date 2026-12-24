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

package com.sillydevices.patchcore.module.io.user

import com.sillydevices.patchcore.module.io.user.proxy.ExposedModuleDiscreteUserInput

/**
 * A typed control backed by PatchCore's integer (ENUM) input.
 * [encode] runs on the caller's thread, never as part of audio rendering.
 */
open class DiscreteUserInput<in T>(
    moduleName: String,
    name: String,
    internal val encode: (T) -> Int
) : UserInputImpl(moduleName, name) {

    open fun setValue(value: T) {
        context.setEnumUserInputValue(encode(value))
    }

    open infix fun set(value: T) {
        setValue(value)
    }

    @Suppress("UNCHECKED_CAST")
    override fun <R : UserInput> createExposed(moduleName: String, withName: String): R {
        return ExposedModuleDiscreteUserInput(moduleName, withName, this) as R
    }
}
