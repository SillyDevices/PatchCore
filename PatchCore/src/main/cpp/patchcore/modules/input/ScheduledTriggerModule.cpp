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

#include "patchcore/modules/input/ScheduledTriggerModule.hpp"
#include <cmath>
#include <stdexcept>
#include <utility>

static_assert(std::atomic<float>::is_always_lock_free && std::atomic<size_t>::is_always_lock_free &&
              std::atomic<unsigned>::is_always_lock_free && std::atomic<int64_t>::is_always_lock_free);

ScheduledTriggerModule::ScheduledTriggerModule(std::string name, int sampleRate,
                                               const std::map<std::string, ModuleParameter>& parameters)
        : ScheduledTriggerModule(std::move(name), sampleRate, ModuleParameter::getIntOrDefault(
                parameters, SCHEDULED_TRIGGER_MODULE_PARAMETER_CAPACITY, DEFAULT_CAPACITY)) {}

ScheduledTriggerModule::ScheduledTriggerModule(std::string name, int sampleRate, int capacity)
        : Module(name, sampleRate) {
    if (capacity < 1 || capacity > MAX_CAPACITY) {
        throw std::invalid_argument("Invalid scheduled trigger capacity");
    }
    for (auto& queue : queues) {
        queue.events.resize(static_cast<size_t>(capacity) + 1); // one unused ring entry
    }
    registerOutput(output);
    registerOutput(velocity);
}

std::unique_ptr<Module> ScheduledTriggerModule::clone() const {
    // A new lane has no pending events, even when cloned during playback.
    return std::make_unique<ScheduledTriggerModule>(name, sampleRate, queues[0].events.size() - 1);
}

std::unique_ptr<PolyProxyModule> ScheduledTriggerModule::createPolyModuleProxy(PolyModule*) const {
    throw std::runtime_error("ScheduledTriggerModule does not support polyphony");
}

bool ScheduledTriggerModule::scheduleTrigger(int64_t frame, float level) {
    if (!std::isfinite(level) || level < 0.0f || level > 1.0f) return false;
    std::lock_guard<std::mutex> lock(controlMutex);
    if (frame < earliestFrame.load(std::memory_order_relaxed) ||
        (lastScheduled >= 0 && frame - lastScheduled < 2)) return false;

    auto& queue = queues[producer];
    const auto write = queue.write.load(std::memory_order_relaxed);
    const auto next = (write + 1) % queue.events.size();
    if (next == queue.read.load(std::memory_order_acquire)) return false;

    queue.events[write] = {frame, level};
    queue.write.store(next, std::memory_order_release);
    lastScheduled = frame;
    return true;
}

bool ScheduledTriggerModule::trigger(float level) {
    if (!std::isfinite(level) || level < 0.0f || level > 1.0f) return false;
    std::lock_guard<std::mutex> lock(controlMutex);
    auto& immediate = queues[producer].immediate;
    if (immediate.load(std::memory_order_acquire) >= 0.0f) return false;
    immediate.store(level, std::memory_order_release);
    return true;
}

void ScheduledTriggerModule::clearScheduledTriggers() {
    std::lock_guard<std::mutex> lock(controlMutex);
    auto& empty = queues[spare];
    empty.read.store(0, std::memory_order_relaxed);
    empty.write.store(0, std::memory_order_relaxed);
    empty.immediate.store(-1.0f, std::memory_order_relaxed);
    lastScheduled = -1;
    producer = spare;
    spare = exchangeSlot.exchange(producer | PENDING, std::memory_order_acq_rel) & ~PENDING;
}

size_t ScheduledTriggerModule::Queue::skipExpired(size_t first, size_t limit, int64_t minFrame) const {
    if (first == limit || events[first].frame >= minFrame) return first;

    // After a long disconnection even a full queue can be stale. Binary search
    // the sorted snapshot across the ring wrap rather than walking every hit.
    if (limit < first) limit += events.size();
    while (first < limit) {
        const size_t mid = first + (limit - first) / 2;
        if (events[mid % events.size()].frame < minFrame) first = mid + 1;
        else limit = mid;
    }
    return first % events.size();
}

void ScheduledTriggerModule::onStartBlock(const BlockContext& context) {
    Module::onStartBlock(context);
    pulses.fill(-1.0f);
    if (context.blockSize <= 0 || context.blockSize > PATCHCORE_BLOCK_SIZE) return;
    const auto start = context.blockStartSample;
    const auto end = start + context.blockSize;
    earliestFrame.store(end, std::memory_order_relaxed);
    if (exchangeSlot.load(std::memory_order_acquire) & PENDING) {
        consumer = exchangeSlot.exchange(consumer, std::memory_order_acq_rel) & ~PENDING;
    }

    // GraphRouter prepares output buffers after onStartBlock. Stage pulses locally
    // so both full-block and per-sample graph paths use the same schedule.
    auto& queue = queues[consumer];
    const auto first = queue.read.load(std::memory_order_relaxed);
    const auto write = queue.write.load(std::memory_order_acquire);
    auto read = queue.skipExpired(first, write, start + (previousHigh ? 1 : 0));
    while (read != write) {
        const auto& event = queue.events[read];
        if (event.frame >= end) break;
        pulses[event.frame - start] = event.velocity;
        read = (read + 1) % queue.events.size();
    }
    const bool nextBlockStartsHigh = read != write && queue.events[read].frame == end;
    if (read != first) queue.read.store(read, std::memory_order_release);

    // Manual triggers use the first free gap, never moving a timed event.
    const float immediate = queue.immediate.load(std::memory_order_acquire);
    if (immediate >= 0.0f) {
        for (int i = 0; i < context.blockSize; ++i) {
            const bool before = i == 0 ? previousHigh : pulses[i - 1] >= 0.0f;
            const bool after = i + 1 == context.blockSize ? nextBlockStartsHigh : pulses[i + 1] >= 0.0f;
            if (!before && pulses[i] < 0.0f && !after) {
                pulses[i] = immediate;
                queue.immediate.store(-1.0f, std::memory_order_release);
                break;
            }
        }
    }
    previousHigh = pulses[context.blockSize - 1] >= 0.0f;
    if (previousHigh) earliestFrame.store(end + 1, std::memory_order_relaxed);
}

void ScheduledTriggerModule::processSample(int sampleIndex) {
    const float level = pulses[sampleIndex];
    const bool fire = level >= 0.0f;
    if (fire) heldVelocity = level;
    output.value[sampleIndex] = fire ? 1.0f : 0.0f;
    velocity.value[sampleIndex] = heldVelocity;
}
