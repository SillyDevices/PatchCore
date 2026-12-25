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

#ifndef PATCHCORE_POLYPROXYOUTPUT_HPP
#define PATCHCORE_POLYPROXYOUTPUT_HPP

#include "patchcore/module/Module.hpp"
#include "patchcore/module/output/ModuleOutput.hpp"
#include <algorithm>

class PolyProxyOutput : public virtual ModuleOutput {
public:
    PolyProxyOutput(ModuleOutput *output, std::vector<Module *> modulesToProxy)
        : ModuleOutput(output->getName()) {
        for (auto &module : modulesToProxy) {
            auto voiceOutput = module->getModuleOutput(output->getName());
            if (voiceOutput) {
                voiceOutputs.push_back(voiceOutput);
            } else {
                throw std::runtime_error("PolyProxyOutput: Output not found in module");
            }
        }
    }
    virtual ~PolyProxyOutput() = default;
public:
    ModuleOutput* getVoice(int voiceIndex) {
        return voiceOutputs[voiceIndex];
    }
    //TODO this is a hack to update voiceOutput from PolyModule::exposeOutput
    void setVoiceOutput(int voiceIndex, ModuleOutput* output) {
        voiceOutputs[voiceIndex] = output;
    }
    void sumVoiceBlocks() { sumVoiceBlocks(voiceOutputs.size()); }

    virtual void sumVoiceBlocks(size_t activeVoiceCount) {
        value.fill(0.0f);
        // Inactive voices still contain the last block they rendered.
        const auto count = std::min(activeVoiceCount, voiceOutputs.size());
        for (size_t i = 0; i < count; ++i) {
            const auto* voiceOutput = voiceOutputs[i];
            for (int sampleIndex = 0; sampleIndex < PATCHCORE_BLOCK_SIZE; ++sampleIndex) {
                value[sampleIndex] += voiceOutput->value[sampleIndex];
            }
        }
    }
protected:
    std::vector<ModuleOutput*> voiceOutputs;
};

#endif //PATCHCORE_POLYPROXYOUTPUT_HPP
