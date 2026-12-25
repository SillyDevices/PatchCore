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

#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <stdexcept>
#include <type_traits>

// One DSP writer. The Kotlin side serializes enable/disable and tryDequeue.
// The queue is passive: only the consumer decides when to poll.
template<class T>
class CallbackQueue {
    static_assert(std::is_trivially_copyable_v<T>);

    // Pair the ring position with the subscription generation so that a delayed
    // publication from before disable() cannot enter a reopened queue.
    struct Cursor {
        uint32_t generation;
        uint32_t index;

        bool enabled() const noexcept { return (generation & 1u) != 0; }
    };
    static_assert(std::atomic<Cursor>::is_always_lock_free);
    static_assert(std::atomic<uint64_t>::is_always_lock_free);

public:
    static constexpr size_t DefaultCapacity = 128;

    explicit CallbackQueue(size_t capacity = DefaultCapacity) : capacity(capacity) {
        if (!capacity || capacity >= UINT32_MAX) throw std::invalid_argument("Invalid callback capacity");
        // One sentinel slot distinguishes full from empty. All capacity events fit.
        slots = std::make_unique<T[]>(capacity + 1);
    }

    void enable() noexcept {
        const auto read = head.load(std::memory_order_relaxed);
        if (!read.enabled()) head.store({read.generation + 1, 0}, std::memory_order_release);
    }

    void disable() noexcept {
        const auto read = head.load(std::memory_order_relaxed);
        if (read.enabled()) head.store({read.generation + 1, 0}, std::memory_order_release);
    }

    bool enqueue(const T& event) noexcept {
        const auto read = head.load(std::memory_order_acquire);
        if (!read.enabled()) return false;
        const auto write = tail.load(std::memory_order_relaxed);
        const auto index = write.generation == read.generation ? write.index : 0u;
        const auto next = advance(index);
        if (next == read.index) {
            // Only the producer updates the loss count. Never touch unread slots.
            dropped.store(dropped.load(std::memory_order_relaxed) + 1, std::memory_order_relaxed);
            return false;
        }

        slots[index] = event;
        tail.store({read.generation, next}, std::memory_order_release);
        return true;
    }

    bool tryDequeue(T& result) noexcept {
        const auto read = head.load(std::memory_order_relaxed);
        const auto write = tail.load(std::memory_order_acquire);
        if (read.generation != write.generation || read.index == write.index) return false;

        result = slots[read.index];
        head.store({read.generation, advance(read.index)}, std::memory_order_release);
        return true;
    }

    uint64_t droppedEventCount() const noexcept {
        return dropped.load(std::memory_order_relaxed);
    }

private:
    uint32_t advance(uint32_t index) const noexcept {
        return index == capacity ? 0 : index + 1;
    }

    const size_t capacity;
    std::unique_ptr<T[]> slots;
    std::atomic<Cursor> head{Cursor{0, 0}}; // written only by the consumer/control side
    std::atomic<Cursor> tail{Cursor{0, 0}}; // written only by the DSP producer
    std::atomic<uint64_t> dropped{0};
};
