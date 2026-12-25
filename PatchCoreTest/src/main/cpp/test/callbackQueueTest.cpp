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

#include <gtest/gtest.h>
#include <patchcore/module/callback/CallbackQueue.hpp>
#include <thread>
#include <vector>

namespace {
struct Event {
    int64_t frame;
    int64_t inverse;
};

TEST(CallbackQueueTest, DefaultCapacityAcceptsExactly128AndRejectsNewEventsWhenFull) {
    CallbackQueue<int32_t> queue;
    EXPECT_FALSE(queue.enqueue(-1));
    queue.enable();
    for (int i = 0; i < 128; ++i) ASSERT_TRUE(queue.enqueue(i));
    EXPECT_FALSE(queue.enqueue(128));
    EXPECT_FALSE(queue.enqueue(129));
    int32_t value{};
    for (int i = 0; i < 128; ++i) {
        ASSERT_TRUE(queue.tryDequeue(value));
        EXPECT_EQ(value, i);
    }
    EXPECT_FALSE(queue.tryDequeue(value));
    EXPECT_EQ(queue.droppedEventCount(), 2);
}

TEST(CallbackQueueTest, SingleSlotKeepsFirstAndDisableClears) {
    CallbackQueue<int32_t> queue(1);
    queue.enable();
    ASSERT_TRUE(queue.enqueue(1));
    EXPECT_FALSE(queue.enqueue(2));
    int32_t value{};
    ASSERT_TRUE(queue.tryDequeue(value));
    EXPECT_EQ(value, 1);
    ASSERT_TRUE(queue.enqueue(3));
    queue.disable();
    EXPECT_FALSE(queue.tryDequeue(value));
    queue.enable();
    EXPECT_FALSE(queue.tryDequeue(value));
    ASSERT_TRUE(queue.enqueue(4));
    ASSERT_TRUE(queue.tryDequeue(value));
    EXPECT_EQ(value, 4);
    EXPECT_EQ(queue.droppedEventCount(), 1);
}

TEST(CallbackQueueTest, FreedSlotsAreReusableAcrossWrapWithoutChangingOrder) {
    CallbackQueue<int32_t> queue(3);
    queue.enable();
    for (int i = 1; i <= 3; ++i) ASSERT_TRUE(queue.enqueue(i));
    EXPECT_FALSE(queue.enqueue(4));
    int32_t value{};
    for (int i = 1; i <= 2; ++i) {
        ASSERT_TRUE(queue.tryDequeue(value));
        EXPECT_EQ(value, i);
        ASSERT_TRUE(queue.enqueue(i + 4));
    }
    EXPECT_FALSE(queue.enqueue(7));
    for (int expected : {3, 5, 6}) {
        ASSERT_TRUE(queue.tryDequeue(value));
        EXPECT_EQ(value, expected);
    }
    EXPECT_FALSE(queue.tryDequeue(value));
    EXPECT_EQ(queue.droppedEventCount(), 2);
}

TEST(CallbackQueueTest, EmptyPollDoesNotConsumeTheNextEvent) {
    CallbackQueue<int32_t> queue;
    int32_t value = -1;
    EXPECT_FALSE(queue.tryDequeue(value));
    queue.enable();
    for (int i = 0; i < 100; ++i) {
        EXPECT_FALSE(queue.tryDequeue(value));
        EXPECT_EQ(value, i - 1);
        ASSERT_TRUE(queue.enqueue(i));
        ASSERT_TRUE(queue.tryDequeue(value));
        EXPECT_EQ(value, i);
    }
    EXPECT_EQ(queue.droppedEventCount(), 0);
}

TEST(CallbackQueueTest, ConcurrentReaderReceivesExactlyTheAcceptedRecordsInOrder) {
    constexpr int64_t count = 100000;
    for (const int capacity : {1, 3, 128}) {
        CallbackQueue<Event> queue(capacity);
        queue.enable();
        std::vector<int64_t> accepted, received;
        accepted.reserve(count);
        received.reserve(count);
        std::atomic<bool> finished{false};
        std::thread writer([&] {
            for (int64_t i = 1; i <= count; ++i) {
                if (queue.enqueue({i, ~i})) accepted.push_back(i);
            }
            finished.store(true);
        });
        Event event{};
        for (;;) {
            const bool done = finished.load();
            if (queue.tryDequeue(event)) {
                EXPECT_EQ(event.inverse, ~event.frame);
                received.push_back(event.frame);
            } else if (done) break;
        }
        writer.join();
        EXPECT_EQ(received, accepted);
        EXPECT_EQ(received.size() + queue.droppedEventCount(), count);
    }
}

TEST(CallbackQueueTest, ConcurrentDisableAndReopenCannotReplayOldRecords) {
    CallbackQueue<Event> queue(3);
    queue.enable();
    std::atomic<int64_t> completed{0};
    std::atomic<bool> done{false};
    std::thread writer([&] {
        for (int64_t i = 1; !done.load(); ++i) {
            queue.enqueue({i, ~i});
            completed.store(i);
        }
    });
    while (!completed.load()) std::this_thread::yield();
    for (int i = 1; i <= 2000; ++i) {
        const auto beforeClear = completed.load();
        queue.disable();
        queue.enable();
        Event event{};
        if (queue.tryDequeue(event)) {
            EXPECT_GT(event.frame, beforeClear);
            EXPECT_EQ(event.inverse, ~event.frame);
        }
    }
    done.store(true);
    writer.join();
    queue.disable();
    queue.enable();
    Event event{};
    EXPECT_FALSE(queue.tryDequeue(event));
}

TEST(CallbackQueueTest, PollingConsumesOnlyCurrentSubscriptionAcrossWraps) {
    CallbackQueue<Event> queue(8);
    for (int i = 0; i < 1000; ++i) {
        queue.enable();
        Event event{};
        ASSERT_FALSE(queue.tryDequeue(event));
        for (int j = 0; j < 32; ++j) {
            ASSERT_TRUE(queue.enqueue({i, j}));
            if (j % 4 != 3) continue;
            for (int k = j - 3; k <= j; ++k) {
                ASSERT_TRUE(queue.tryDequeue(event));
                EXPECT_EQ(event.frame, i);
                EXPECT_EQ(event.inverse, k);
            }
            EXPECT_FALSE(queue.tryDequeue(event));
        }
        ASSERT_TRUE(queue.enqueue({i, -1}));
        queue.disable();
    }
    EXPECT_EQ(queue.droppedEventCount(), 0);
}
} // namespace
