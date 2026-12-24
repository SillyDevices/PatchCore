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

#include "patchcore/modules/TriggerCallbackModule.hpp"
#include <ctime>

TriggerCallbackModule::TriggerCallbackModule(std::string name, int sampleRate)
        : Module(name, sampleRate) {
    registerInput(trigger);
    registerCallback(triggerEvents);
}

std::unique_ptr<Module> TriggerCallbackModule::clone() const {
    return std::make_unique<TriggerCallbackModule>(name, sampleRate);
}

void TriggerCallbackModule::onStartBlock(const BlockContext& context) {
    Module::onStartBlock(context);
    blockStart = context.blockStartSample;
}

void TriggerCallbackModule::processSample(int sampleIndex) {
    currentFrame = blockStart + sampleIndex;
    trigger.processSample(sampleIndex);
}

void TriggerCallbackModule::onTrigger() {
    timespec now{};
    clock_gettime(CLOCK_MONOTONIC, &now);
    const int64_t nanos = now.tv_sec * 1'000'000'000LL + now.tv_nsec;

    // One audio writer. Keep the pair coherent without a lock or a 128-bit atomic.
    // All accesses are sequentially consistent; only control readers can retry.
    const auto previous = version.load();
    version.store(previous + 1);
    frame.store(currentFrame);
    timeNanos.store(nanos);
    version.store(previous + 2);
    triggerEvents.emit({currentFrame, nanos});
}

bool TriggerCallbackModule::getLastTrigger(Timestamp& result) const noexcept {
    for (;;) {
        const auto before = version.load();
        if (before & 1u) continue;
        const Timestamp snapshot{frame.load(), timeNanos.load()};
        if (before == version.load()) {
            if (snapshot.frame < 0) return false;
            result = snapshot;
            return true;
        }
    }
}
