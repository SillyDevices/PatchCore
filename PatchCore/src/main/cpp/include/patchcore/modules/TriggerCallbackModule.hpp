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

#ifndef PATCHCORE_TRIGGERCALLBACKMODULE_HPP
#define PATCHCORE_TRIGGERCALLBACKMODULE_HPP

#include "patchcore/module/Module.hpp"
#include "patchcore/module/callback/ModuleCallback.hpp"
#include "patchcore/module/input/module/TriggerModuleInput.hpp"
#include <atomic>
#include <cstdint>

#define TRIGGER_CALLBACK_MODULE_INPUT_TRIGGER "trigger"
#define TRIGGER_CALLBACK_MODULE_CALLBACK_ON_TRIGGER "onTrigger"

class TriggerCallbackModule final : public Module, private TriggerModuleInput::OnTriggerCallback {
public:
    struct Timestamp {
        int64_t frame;
        int64_t timeNanos; // CLOCK_MONOTONIC at edge detection, not device presentation time
    };

    TriggerCallbackModule(std::string name, int sampleRate);
    std::unique_ptr<Module> clone() const override;

    void onStartBlock(const BlockContext& context) override;
    void processSample(int sampleIndex) override;
    bool needEnvelopeOnInputConnection() const override { return true; }

    // Control side: non-destructive read, false until the first rising edge.
    bool getLastTrigger(Timestamp& result) const noexcept;

    TriggerModuleInput trigger{TRIGGER_CALLBACK_MODULE_INPUT_TRIGGER, this};

private:
    ModuleCallback<Timestamp> triggerEvents{
        TRIGGER_CALLBACK_MODULE_CALLBACK_ON_TRIGGER, callbackFormat(&Timestamp::frame, &Timestamp::timeNanos)
    };

    void onTrigger() override;

    int64_t blockStart = 0;
    int64_t currentFrame = 0;
    std::atomic<uint32_t> version{0};
    std::atomic<int64_t> frame{-1};
    std::atomic<int64_t> timeNanos{0};
};

#endif
