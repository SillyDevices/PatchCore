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

#ifndef PATCHCORE_SCHEDULEDTRIGGERMODULE_HPP
#define PATCHCORE_SCHEDULEDTRIGGERMODULE_HPP

#include "patchcore/module/Module.hpp"
#include "patchcore/module/ModuleParameter.hpp"
#include <array>
#include <atomic>
#include <cstdint>
#include <map>
#include <mutex>
#include <vector>

#define SCHEDULED_TRIGGER_MODULE_PARAMETER_CAPACITY "capacity"
#define SCHEDULED_TRIGGER_MODULE_OUTPUT_OUTPUT "output"
#define SCHEDULED_TRIGGER_MODULE_OUTPUT_VELOCITY "velocity"

// One trigger lane. Control calls are serialized; rendering never takes the control lock.
class ScheduledTriggerModule final : public Module {
public:
    static constexpr int DEFAULT_CAPACITY = 1024;
    static constexpr int MAX_CAPACITY = 65536;

    ScheduledTriggerModule(std::string name, int sampleRate, const std::map<std::string, ModuleParameter>& parameters);
    ScheduledTriggerModule(std::string name, int sampleRate, int capacity = DEFAULT_CAPACITY);
    std::unique_ptr<Module> clone() const override;
    std::unique_ptr<PolyProxyModule> createPolyModuleProxy(PolyModule*) const override;

    // Absolute render frames, in order, with a low frame between pulses.
    bool scheduleTrigger(int64_t frame, float velocity = 1.0f);
    bool trigger(float velocity = 1.0f);
    void clearScheduledTriggers();

    void onStartBlock(const BlockContext& context) override;
    void processSample(int sampleIndex) override;

    ModuleOutput output{SCHEDULED_TRIGGER_MODULE_OUTPUT_OUTPUT};
    ModuleOutput velocity{SCHEDULED_TRIGGER_MODULE_OUTPUT_VELOCITY};

private:
    struct Event {
        int64_t frame;
        float velocity;
    };

    struct Queue {
        std::vector<Event> events;
        std::atomic<size_t> read{0};
        std::atomic<size_t> write{0};
        std::atomic<float> immediate{-1.0f};

        size_t skipExpired(size_t first, size_t limit, int64_t minFrame) const;
    };

    // The producer appends to the current SPSC queue. On clear, it publishes a
    // fresh queue instead of rewinding indices that the audio thread may be using.
    // The third queue lets repeated clears replace a pending one without waiting.
    static constexpr unsigned PENDING = 4;
    std::array<Queue, 3> queues;
    std::atomic<unsigned> exchangeSlot{2};
    std::atomic<int64_t> earliestFrame{0};

    // Control side only.
    std::mutex controlMutex;
    unsigned producer = 0;
    unsigned spare = 1;
    int64_t lastScheduled = -1;

    // Audio side only. A negative value means no pulse; zero velocity is valid.
    unsigned consumer = 0;
    FixedBuffer pulses{};
    float heldVelocity = 0.0f;
    bool previousHigh = false;
};

#endif
