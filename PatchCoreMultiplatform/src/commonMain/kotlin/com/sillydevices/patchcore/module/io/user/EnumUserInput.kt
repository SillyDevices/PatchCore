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

import com.sillydevices.patchcore.module.io.user.proxy.ExposedModuleEnumUserInput

open class EnumUserInput<T : Enum<T>>(moduleName: String, name: String) :
    DiscreteUserInput<Enum<T>>(moduleName, name, { it.ordinal }) {

    // Keep the original Enum-typed method signatures for existing callers.
    override fun setValue(value: Enum<T>) = super.setValue(value)

    final override infix fun set(value: Enum<T>) = setValue(value)

    @Suppress("UNCHECKED_CAST")
    override fun <R : UserInput> createExposed(moduleName: String, withName: String): R {
        return ExposedModuleEnumUserInput(moduleName, withName, this) as R
    }
}
