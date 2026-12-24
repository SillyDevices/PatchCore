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

#ifndef PATCHCORE_MODULE_HPP
#define PATCHCORE_MODULE_HPP

#include "patchcore/module/buffer/BlockConfig.hpp"
#include "patchcore/module/buffer/BlockContext.hpp"
#include "patchcore/module/input/ModuleInput.hpp"
#include "patchcore/module/output/ModuleOutput.hpp"
#include "patchcore/module/input/UserInput.hpp"
#include "patchcore/module/input/user/FloatUserInput.hpp"
#include "patchcore/module/input/user/BoolUserInput.hpp"
#include "patchcore/module/input/user/EnumUserInput.hpp"

#include <algorithm>
#include <unordered_map>
#include <unordered_set>
#include <string>
#include <vector>

class BaseModuleCallback;
class PolyModule;
class PolyProxyModule;

class Module {
public:
    Module(std::string name, int sampleRate);
    Module(const Module& other) = delete;
    virtual ~Module() = default;

    virtual void processSample(int sampleIndex) = 0;
    virtual void processBlock();

    const std::string& getModuleName() const;

    virtual const std::unordered_map<std::string, ModuleInput *>& getModuleInputs() const;
    virtual ModuleInput* getModuleInput(const std::string& moduleName);

    virtual const std::unordered_map<std::string, ModuleOutput *>& getModuleOutputs() const;
    virtual ModuleOutput* getModuleOutput(const std::string& outputName);

    virtual const std::unordered_map<std::string, UserInput *>& getUserInputs() const;
    virtual UserInput* getUserInput(const std::string& inputName);
    virtual const std::vector<FloatUserInput *>& getInterpolatedInputs();

    virtual const std::unordered_map<std::string, BaseModuleCallback*>& getCallbacks() const;
    virtual BaseModuleCallback* getCallback(const std::string& callbackName) const;

    virtual std::unique_ptr<Module> clone() const = 0;
    //TODO rename to createPolyProxyModule
    virtual std::unique_ptr<PolyProxyModule> createPolyModuleProxy(PolyModule* polyModule) const;

    virtual void onStartBlock(const BlockContext& context);

    int getSampleRate() const;

public:
    void onProxyOutputCreated(ModuleOutput* output, const std::string& withName);
    bool hasProxyOutputs() const;

protected:
    virtual void registerInput(ModuleInput& input, const std::string& withName = "") final {
        if (!withName.empty()) {
            inputs[withName] = &input;
        } else {
            inputs[input.getName()] = &input;
        }
        if (std::find(uniqueInputs.begin(), uniqueInputs.end(), &input) == uniqueInputs.end()) {
            uniqueInputs.push_back(&input);
        }
        input.setModule(this);
    }

    virtual void registerOutput(ModuleOutput& output, const std::string& withName = "") final {
        if (!withName.empty()) {
            outputs[withName] = &output;
        } else {
            outputs[output.getName()] = &output;
        }
        if (std::find(uniqueOutputs.begin(), uniqueOutputs.end(), &output) == uniqueOutputs.end()) {
            uniqueOutputs.push_back(&output);
        }
        output.setModule(this);
    }

    virtual void registerUserInput(UserInput& input, const std::string& withName = "") final {
        if (!withName.empty()) {
            userInputs[withName] = &input;
        } else {
            userInputs[input.getName()] = &input;
        }
        if (auto floatInput = dynamic_cast<FloatUserInput *>(&input)) {
            interpolatedInputs.push_back(floatInput);
        } else {
            // Do nothing
        }
        input.setModule(this);
    }

    virtual void registerCallback(BaseModuleCallback& callback, const std::string& withName = "") final;
    void requireNoCallbacksForDefaultProxy() const;

    void copyIOs(const Module& other) {
        for (auto &input: other.inputs) {
            getModuleInput(input.second->getName())->value = input.second->value;
        }
        for (auto &output: other.outputs) {
            getModuleOutput(output.second->getName())->value = output.second->value;
        }
        for (auto &userInput: other.userInputs) {
            auto userInputPtr = getUserInput(userInput.second->getName());
            auto type = userInputPtr->type;
            if (type == UserInputType::BOOL) {
                auto* boolInput = dynamic_cast<BoolUserInput*>(userInputPtr);
                auto* otherBoolInput = dynamic_cast<BoolUserInput*>(userInput.second);
                if (!boolInput) throw std::invalid_argument("Input is not BoolUserInput");
                boolInput->copyFrom(*otherBoolInput);
            } else if (type == UserInputType::ENUM) {
                auto* enumInput = dynamic_cast<EnumUserInput*>(userInputPtr);
                auto* otherEnumInput = dynamic_cast<EnumUserInput*>(userInput.second);
                if (!enumInput) throw std::invalid_argument("Input is not EnumUserInput");
                enumInput->copyFrom(*otherEnumInput);
            } else if (type == UserInputType::FLOAT) {
                auto* floatInput = dynamic_cast<FloatUserInput*>(userInputPtr);
                auto* otherFloatInput = dynamic_cast<FloatUserInput*>(userInput.second);
                if (!floatInput) throw std::invalid_argument("Input is not FloatUserInput");
                floatInput->copyFrom(*otherFloatInput);
            } else {
                throw std::invalid_argument("Invalid UserInput type");
            }
        }
    }

public:
    [[nodiscard]]
    virtual bool needEnvelopeOnInputConnection() const {
        return false;
    }
protected:
    std::unordered_map<std::string, ModuleInput *> inputs = {};
    std::unordered_map<std::string, ModuleOutput *> outputs = {};
    std::unordered_map<std::string, UserInput *> userInputs = {};
    std::vector<ModuleInput *> uniqueInputs = {};
    std::vector<ModuleOutput *> uniqueOutputs = {};
    std::vector<FloatUserInput *> interpolatedInputs = {};

    int sampleRate;
    std::string name;

private:
    std::unordered_map<std::string, BaseModuleCallback*> callbacks;
    bool _hasProxyOutputs = false;
};

#endif //PATCHCORE_MODULE_HPP
