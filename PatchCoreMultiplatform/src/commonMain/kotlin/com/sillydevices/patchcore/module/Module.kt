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

package com.sillydevices.patchcore.module

import com.sillydevices.patchcore.context.EmptyModuleContext
import com.sillydevices.patchcore.context.ModuleContext
import com.sillydevices.patchcore.context.PatchModuleContext
import com.sillydevices.patchcore.internal.pointers.ModulePointer
import com.sillydevices.patchcore.module.io.callback.CallbackEventReader
import com.sillydevices.patchcore.module.io.callback.ModuleCallback
import com.sillydevices.patchcore.module.io.input.ModuleInput
import com.sillydevices.patchcore.module.io.output.ModuleOutput
import com.sillydevices.patchcore.module.io.user.UserInput

abstract class Module(val name: String) {

    private val inputs = mutableListOf<ModuleInput>()
    private val outputs = mutableListOf<ModuleOutput>()
    private val userInputs = mutableListOf<UserInput>()
    private val callbacks = mutableListOf<ModuleCallback<*>>()

    protected val registeredInputs: List<ModuleInput> get() = inputs
    protected val registeredOutputs: List<ModuleOutput> get() = outputs
    protected val registeredUserInputs: List<UserInput> get() = userInputs

    // Registration is permanent, even if graph creation fails or the synth is released.
    private var registered = false
    private val registrationOpen: Boolean get() = !registered && moduleContext === EmptyModuleContext

    internal fun registerOnce() {
        check(registrationOpen) {
            "Module '$name' is already registered. Create a new instance for each declaration."
        }
        registered = true
    }

    /** Declare ports during construction. Configuration may only use existing ports. */
    protected fun checkCanRegisterIO(portName: String) {
        check(registrationOpen) {
            "Cannot register port '$name.$portName' after module registration"
        }
    }

    protected fun <T> registerCallback(name: String, decode: (CallbackEventReader) -> T): ModuleCallback<T> {
        checkCanRegisterIO(name)
        require(callbacks.none { it.name == name }) { "Duplicate callback $name" }
        return ModuleCallback(this.name, name, decode).also { callbacks.add(it) }
    }

    internal open fun forEachCallback(action: (ModuleCallback<*>) -> Unit) {
        callbacks.forEach(action)
    }

    protected fun registerInput(name: String): ModuleInput {
        checkCanRegisterIO(name)
        return ModuleInput(this.name, name).also { inputs.add(it) }
    }

    protected fun registerOutput(name: String): ModuleOutput {
        checkCanRegisterIO(name)
        return ModuleOutput(this.name, name).also { outputs.add(it) }
    }

    protected fun <T : UserInput> registerUserInput(userInput: T): T {
        checkCanRegisterIO(userInput.name)
        userInputs.add(userInput)
        return userInput
    }

    protected var moduleContext: ModuleContext = EmptyModuleContext
        private set

    open fun applyContext(context: ModuleContext) {
        if (moduleContext !is EmptyModuleContext) {
            throw IllegalStateException("Module context is already set. Cannot apply context again.")
        }
        this.moduleContext = context
        for (callback in callbacks) {
            callback.applyParentContext(context.getModuleCallbackPointer(callback), context)
        }
    }

    // Run each phase across the whole graph before starting the next one.
    internal open fun onInitialized() {
        callbacks.forEach { it.activate() }
    }

    internal open fun checkCanClose() {
        callbacks.forEach {
            check(!it.isDeliveryThread()) { "Cannot release a synth from its callback" }
        }
    }

    internal open fun onClosing() {
        callbacks.forEach { it.close() }
    }

    internal open fun onClosed() {
        callbacks.forEach { it.awaitClosed() }
    }

    internal abstract fun createFrom(context: PatchModuleContext)

    open val pointer: ModulePointer
        get() = moduleContext.getPointer()
}











