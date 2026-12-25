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
#include <patchcore/module/factory/DefaultModuleFactory.hpp>
#include <patchcore/synth/ModularSynth.hpp>
#include <cmath>
#include <thread>

namespace {
constexpr int block = PATCHCORE_BLOCK_SIZE;

void render(ScheduledTriggerModule& lane, int64_t start) {
    lane.onStartBlock(BlockContext{block, 44100, start});
    lane.processBlock();
}

TEST(ScheduledTriggerTest, NoPulsesBeforeFirstBlockPreparation) {
    ScheduledTriggerModule lane("source", 44100);
    lane.processBlock(); // Connected after onStartBlock().
    for (int i = 0; i < block; ++i) {
        ASSERT_EQ(lane.output.value[i], 0.0f) << "frame " << i;
    }
}

TEST(ScheduledTriggerTest, ExactPulsesAndHeldVelocityAcrossBlockBoundaries) {
    ScheduledTriggerModule lane("source", 44100);
    const int64_t start = 1LL << 34;
    ASSERT_TRUE(lane.scheduleTrigger(start, 0.25f));
    ASSERT_TRUE(lane.scheduleTrigger(start + block / 2, 0.0f));
    ASSERT_TRUE(lane.scheduleTrigger(start + block - 1, 0.75f));
    ASSERT_TRUE(lane.scheduleTrigger(start + 2 * block, 1.0f));

    float held = 0;
    for (int b = 0; b < 3; ++b) {
        render(lane, start + b * block);
        for (int i = 0; i < block; ++i) {
            const int offset = b * block + i;
            const bool fire = offset == 0 || offset == block / 2 ||
                              offset == block - 1 || offset == 2 * block;
            if (offset == 0) held = 0.25f;
            if (offset == block / 2) held = 0.0f;
            if (offset == block - 1) held = 0.75f;
            if (offset == 2 * block) held = 1.0f;
            EXPECT_EQ(lane.output.value[i], fire ? 1.0f : 0.0f);
            EXPECT_EQ(lane.velocity.value[i], held);
        }
    }
}

TEST(ScheduledTriggerTest, AdjacentFramesKeepTheirVelocitiesAcrossBlocks) {
    ScheduledTriggerModule lane("source", 44100);
    ASSERT_TRUE(lane.scheduleTrigger(block - 1, 0.75f));
    ASSERT_TRUE(lane.scheduleTrigger(block, 0.0f));
    ASSERT_TRUE(lane.scheduleTrigger(block + 1, 0.5f));

    render(lane, 0);
    EXPECT_EQ(lane.output.value[block - 2], 0.0f);
    EXPECT_EQ(lane.output.value[block - 1], 1.0f);
    EXPECT_EQ(lane.velocity.value[block - 1], 0.75f);
    render(lane, block);
    EXPECT_EQ(lane.output.value[0], 1.0f);
    EXPECT_EQ(lane.velocity.value[0], 0.0f);
    EXPECT_EQ(lane.output.value[1], 1.0f);
    EXPECT_EQ(lane.velocity.value[1], 0.5f);
    EXPECT_EQ(lane.output.value[2], 0.0f);
    EXPECT_EQ(lane.velocity.value[2], 0.5f);
}

TEST(ScheduledTriggerTest, RejectsInvalidInputAndReusesConsumedRingEntries) {
    ScheduledTriggerModule lane("source", 44100, 2);
    EXPECT_FALSE(lane.scheduleTrigger(-1));
    EXPECT_FALSE(lane.scheduleTrigger(0, NAN));
    EXPECT_FALSE(lane.trigger(-0.2f));
    EXPECT_FALSE(lane.scheduleTrigger(0, 1.1f));
    ASSERT_TRUE(lane.scheduleTrigger(3));
    EXPECT_FALSE(lane.scheduleTrigger(2));
    EXPECT_FALSE(lane.scheduleTrigger(3));
    ASSERT_TRUE(lane.scheduleTrigger(block + 3));
    EXPECT_FALSE(lane.scheduleTrigger(8 * block));
    render(lane, 0);
    EXPECT_EQ(lane.output.value[3], 1.0f);
    ASSERT_TRUE(lane.scheduleTrigger(2 * block + 3));
    render(lane, block);
    EXPECT_EQ(lane.output.value[3], 1.0f);
    render(lane, 2 * block);
    EXPECT_EQ(lane.output.value[3], 1.0f);
    EXPECT_FALSE(lane.scheduleTrigger(3 * block - 1));
}

TEST(ScheduledTriggerTest, SkipsStalePrefixAcrossRingWrapWithoutLosingFuturePulses) {
    ScheduledTriggerModule lane("source", 44100, 4);
    for (int i = block - 3; i < block; ++i) ASSERT_TRUE(lane.scheduleTrigger(i));
    render(lane, 0);
    ASSERT_EQ(lane.output.value[block - 1], 1.0f);
    for (int i = 1; i <= 4; ++i) ASSERT_TRUE(lane.scheduleTrigger(block * i, i * 0.25f));
    render(lane, 3 * block); // The last high frame before disconnection must not suppress this one.
    EXPECT_EQ(lane.output.value[0], 1.0f);
    EXPECT_EQ(lane.velocity.value[0], 0.75f);
    render(lane, 4 * block);
    EXPECT_EQ(lane.output.value[0], 1.0f);
    EXPECT_EQ(lane.velocity.value[0], 1.0f);
}

TEST(ScheduledTriggerTest, ClearReplacesEvenAFullQueueBeforeNextRender) {
    ScheduledTriggerModule lane("source", 44100, 1);
    for (int i = 0; i < 10; ++i) {
        ASSERT_TRUE(lane.scheduleTrigger(2 * block));
        ASSERT_TRUE(lane.trigger());
        lane.clearScheduledTriggers();
    }
    ASSERT_TRUE(lane.scheduleTrigger(3, 0.5f));
    lane.onStartBlock(BlockContext{block, 44100, 0});
    lane.clearScheduledTriggers(); // must not rewrite an already prepared block
    ASSERT_TRUE(lane.scheduleTrigger(block + 2));
    for (int i = 0; i < block; ++i) lane.processSample(i);
    EXPECT_EQ(lane.output.value[0], 0.0f);
    EXPECT_EQ(lane.output.value[3], 1.0f);
    render(lane, block);
    EXPECT_EQ(lane.output.value[2], 1.0f);
    render(lane, 2 * block);
    EXPECT_EQ(lane.output.value[0], 0.0f);
}

TEST(ScheduledTriggerTest, ManualPulseUsesFirstFreeFrameAndExpiredEventsAreNotReplayed) {
    ScheduledTriggerModule lane("source", 44100);
    ASSERT_TRUE(lane.scheduleTrigger(3));
    ASSERT_TRUE(lane.scheduleTrigger(block + 1, 0.75f));
    ASSERT_TRUE(lane.scheduleTrigger(2 * block));
    ASSERT_TRUE(lane.trigger(0.25f));
    EXPECT_FALSE(lane.trigger());
    render(lane, block); // first event missed while disconnected
    EXPECT_EQ(lane.output.value[0], 1.0f);
    EXPECT_EQ(lane.velocity.value[0], 0.25f);
    EXPECT_EQ(lane.output.value[1], 1.0f);
    EXPECT_EQ(lane.velocity.value[1], 0.75f);
    EXPECT_EQ(lane.output.value[2], 0.0f);
    EXPECT_EQ(lane.output.value[3], 0.0f);
    render(lane, 2 * block);
    EXPECT_EQ(lane.output.value[0], 1.0f);
    EXPECT_EQ(lane.velocity.value[0], 1.0f);
}

TEST(ScheduledTriggerTest, ManualPulseOnLastFrameDoesNotBlockNextScheduledFrame) {
    ScheduledTriggerModule lane("source", 44100);
    for (int i = 0; i < block - 1; ++i) ASSERT_TRUE(lane.scheduleTrigger(i, 0.0f));
    ASSERT_TRUE(lane.trigger(0.25f));
    render(lane, 0);
    EXPECT_EQ(lane.velocity.value[block - 2], 0.0f);
    EXPECT_EQ(lane.output.value[block - 1], 1.0f);
    EXPECT_EQ(lane.velocity.value[block - 1], 0.25f);

    ASSERT_TRUE(lane.scheduleTrigger(block, 0.5f));
    render(lane, block);
    EXPECT_EQ(lane.output.value[0], 1.0f);
    EXPECT_EQ(lane.velocity.value[0], 0.5f);
    EXPECT_EQ(lane.output.value[1], 0.0f);
}

TEST(ScheduledTriggerTest, FullBlockDefersManualPulseWithoutReplacingScheduledEvents) {
    ScheduledTriggerModule lane("source", 44100);
    for (int i = 0; i <= block; ++i) ASSERT_TRUE(lane.scheduleTrigger(i, 0.5f));
    ASSERT_TRUE(lane.trigger(0.25f));
    render(lane, 0);
    for (int i = 0; i < block; ++i) {
        EXPECT_EQ(lane.output.value[i], 1.0f);
        EXPECT_EQ(lane.velocity.value[i], 0.5f);
    }
    EXPECT_FALSE(lane.trigger()); // The first request is still pending.
    render(lane, block);
    EXPECT_EQ(lane.output.value[0], 1.0f);
    EXPECT_EQ(lane.velocity.value[0], 0.5f);
    EXPECT_EQ(lane.output.value[1], 1.0f);
    EXPECT_EQ(lane.velocity.value[1], 0.25f);
    EXPECT_EQ(lane.output.value[2], 0.0f);
}

TEST(TriggerCallbackTest, ConnectedSinkRunsWithoutAudioOutputAndReportsOnlyLatestEdge) {
    DefaultModuleFactory factory(nullptr, nullptr);
    ModularSynth synth(&factory, 44100);
    auto* lane = dynamic_cast<ScheduledTriggerModule*>(synth.createModule(
            SCHEDULED_TRIGGER_MODULE_TYPE_NAME, "source", {{SCHEDULED_TRIGGER_MODULE_PARAMETER_CAPACITY, ModuleParameter(2)}}));
    auto* sink = dynamic_cast<TriggerCallbackModule*>(synth.createModule(
            TRIGGER_CALLBACK_MODULE_TYPE_NAME, "monitor", {}));
    ASSERT_NE(lane, nullptr);
    ASSERT_NE(sink, nullptr);
    EXPECT_EQ(lane->getModuleOutput(SCHEDULED_TRIGGER_MODULE_OUTPUT_OUTPUT), &lane->output);
    EXPECT_EQ(lane->getModuleOutput(SCHEDULED_TRIGGER_MODULE_OUTPUT_VELOCITY), &lane->velocity);
    EXPECT_EQ(sink->getModuleInput(TRIGGER_CALLBACK_MODULE_INPUT_TRIGGER), &sink->trigger);
    synth.addPatch(&lane->output, &sink->trigger);
    TriggerCallbackModule::Timestamp snapshot{};
    ASSERT_FALSE(sink->getLastTrigger(snapshot));
    ASSERT_TRUE(lane->scheduleTrigger(0));
    ASSERT_TRUE(lane->scheduleTrigger(block - 1));
    EXPECT_FALSE(lane->scheduleTrigger(2 * block));

    StereoBlock out;
    synth.computeBlock(out);
    ASSERT_TRUE(sink->getLastTrigger(snapshot));
    EXPECT_EQ(snapshot.frame, block - 1);
    EXPECT_GT(snapshot.timeNanos, 0);
    const auto firstTime = snapshot.timeNanos;
    ASSERT_TRUE(lane->scheduleTrigger(block + 1));
    synth.computeBlock(out);
    ASSERT_TRUE(sink->getLastTrigger(snapshot));
    EXPECT_EQ(snapshot.frame, block + 1);
    EXPECT_GE(snapshot.timeNanos, firstTime);
    const auto secondTime = snapshot.timeNanos;
    synth.computeBlock(out);
    ASSERT_TRUE(sink->getLastTrigger(snapshot));
    EXPECT_EQ(snapshot.frame, block + 1);
    EXPECT_EQ(snapshot.timeNanos, secondTime);
}

TEST(TriggerCallbackTest, HeldHighAcrossBlocksNeedsAnotherRisingEdge) {
    TriggerCallbackModule sink("monitor", 44100);
    TriggerCallbackModule::Timestamp snapshot{};
    const int64_t start = 1LL << 34;
    sink.onStartBlock(BlockContext{block, 44100, start});
    sink.trigger.value.fill(1.0f);
    sink.processBlock();
    ASSERT_TRUE(sink.getLastTrigger(snapshot));
    EXPECT_EQ(snapshot.frame, start);
    sink.onStartBlock(BlockContext{block, 44100, start + block});
    sink.processBlock();
    ASSERT_TRUE(sink.getLastTrigger(snapshot));
    EXPECT_EQ(snapshot.frame, start);
    sink.trigger.value[0] = 0;
    sink.processSample(0);
    sink.processSample(1);
    ASSERT_TRUE(sink.getLastTrigger(snapshot));
    EXPECT_EQ(snapshot.frame, start + block + 1);
}

TEST(TriggerCallbackTest, ConcurrentClearScheduleAndSnapshotPolling) {
    ScheduledTriggerModule lane("source", 44100, 8);
    TriggerCallbackModule sink("monitor", 44100);
    std::atomic<bool> done{false};
    std::thread audio([&] {
        for (int i = 0; i < 2000; ++i) {
            render(lane, i * block);
            sink.onStartBlock(BlockContext{block, 44100, i * block});
            sink.trigger.value = lane.output.value;
            sink.processBlock();
        }
        done.store(true);
    });
    TriggerCallbackModule::Timestamp last{-1, 0};
    while (!done.load()) {
        lane.clearScheduledTriggers();
        lane.trigger();
        lane.scheduleTrigger(last.frame + block * 2);
        TriggerCallbackModule::Timestamp current{};
        if (sink.getLastTrigger(current)) {
            EXPECT_GE(current.frame, last.frame);
            EXPECT_GE(current.timeNanos, last.timeNanos);
            if (current.frame == last.frame) EXPECT_EQ(current.timeNanos, last.timeNanos);
            last = current;
        }
    }
    audio.join();
}
} // namespace
