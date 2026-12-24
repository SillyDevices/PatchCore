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
#include <patchcore/module/callback/ModuleCallback.hpp>
#include <patchcore/modules/TriggerCallbackModule.hpp>
#include <patchcore/module/PolyModule.hpp>
#include <patchcore/module/factory/DefaultModuleFactory.hpp>

namespace {
struct Event {
    int64_t frame;
    int64_t inverse;
};

TEST(ModuleCallbackTest, MixedFieldsAreLittleEndianWithoutPaddingAndPortsAreIndependent) {
    struct Step { int32_t step; double beat; float velocity; };
    ModuleCallback<Step> port("step", callbackFormat(&Step::step, &Step::beat, &Step::velocity));
    ModuleCallback<Event> other("other", callbackFormat(&Event::frame, &Event::inverse), 1);
    port.setEnabled(true);
    other.setEnabled(true);
    port.emit({-2, 1.0, 0.5f});
    EXPECT_TRUE(other.emit({1, -2}));
    EXPECT_FALSE(other.emit({2, -3}));
    EXPECT_EQ(other.droppedEventCount(), 1);
    EXPECT_EQ(port.droppedEventCount(), 0);
    EXPECT_EQ(port.fieldTypes(), "IDF");
    EXPECT_EQ(port.tryRead(15), nullptr);
    const uint8_t expected[]{0xfe, 0xff, 0xff, 0xff, 0, 0, 0, 0, 0, 0, 0xf0, 0x3f, 0, 0, 0, 0x3f};
    const auto* bytes = port.tryRead(sizeof(expected));
    ASSERT_NE(bytes, nullptr);
    EXPECT_EQ(std::memcmp(bytes, expected, sizeof(expected)), 0);
    EXPECT_EQ(port.tryRead(sizeof(expected)), nullptr);
}

TEST(ModuleCallbackTest, RegistersPortsByNameWithoutMutatingOnMissingLookup) {
    struct Monitor : Module {
        ModuleCallback<Event> hit{"hit", callbackFormat(&Event::frame)};
        ModuleCallback<Event> step{"step", callbackFormat(&Event::inverse)};
        Monitor() : Module("monitor", 44100) {
            registerCallback(hit);
            registerCallback(step, "position");
        }
        void processSample(int) override {}
        std::unique_ptr<Module> clone() const override { return std::make_unique<Monitor>(); }
        void duplicate() { registerCallback(step, "hit"); }
    } monitor;

    const Module& module = monitor;
    EXPECT_EQ(module.getCallback("hit"), &monitor.hit);
    EXPECT_EQ(module.getCallback("position"), &monitor.step);
    EXPECT_EQ(module.getCallback("step"), nullptr);
    EXPECT_EQ(module.getCallbacks().size(), 2u);
    EXPECT_EQ(module.getCallbacks().at("position"), &monitor.step);
    EXPECT_THROW(monitor.duplicate(), std::invalid_argument);
    EXPECT_EQ(module.getCallback("hit"), &monitor.hit);
}

TEST(ModuleCallbackTest, RejectedProxiesLeaveAllVoicesUnchanged) {
    DefaultModuleFactory factory(nullptr, nullptr);
    PolyModule poly(&factory, "poly", 44100, 2);
    auto* existing = poly.createModule(VCA_MODULE_TYPE_NAME, "vca", {});
    EXPECT_THROW(poly.createModule(TRIGGER_CALLBACK_MODULE_TYPE_NAME, "feedback", {}), std::runtime_error);
    EXPECT_THROW(poly.createModule(SCHEDULED_TRIGGER_MODULE_TYPE_NAME, "source", {}), std::runtime_error);
    EXPECT_EQ(poly.getModule("vca"), existing);
    for (size_t i = 0; i < poly.getVoiceCount(); ++i) {
        EXPECT_NE(poly.getVoice(i)->getModule("vca"), nullptr);
        EXPECT_EQ(poly.getVoice(i)->getModule("feedback"), nullptr);
        EXPECT_EQ(poly.getVoice(i)->getModule("source"), nullptr);
    }
    EXPECT_NE(poly.createModule(VCA_MODULE_TYPE_NAME, "feedback", {}), nullptr);
}

TEST(ModuleCallbackTest, RejectsUnsupportedChildrenBeforeAndAfterAddingPatchToPolyModule) {
    DefaultModuleFactory factory(nullptr, nullptr);
    PolyModule poly(&factory, "poly", 44100, 2);
    auto nested = std::make_unique<PatchModule>(&factory, "nested", 44100);
    nested->addModule(std::make_unique<TriggerCallbackModule>("feedback", 44100));
    EXPECT_THROW(poly.addModule(std::move(nested)), std::runtime_error);
    for (size_t i = 0; i < poly.getVoiceCount(); ++i) {
        EXPECT_EQ(poly.getVoice(i)->getModule("nested"), nullptr);
    }

    auto* proxy = dynamic_cast<PolyModule*>(poly.addModule(std::make_unique<PatchModule>(&factory, "nested", 44100)));
    ASSERT_NE(proxy, nullptr);
    EXPECT_THROW(proxy->addModule(std::make_unique<TriggerCallbackModule>("feedback", 44100)), std::runtime_error);
    EXPECT_THROW(proxy->createModule(SCHEDULED_TRIGGER_MODULE_TYPE_NAME, "source", {}), std::runtime_error);
    for (size_t i = 0; i < proxy->getVoiceCount(); ++i) {
        EXPECT_EQ(proxy->getVoice(i)->getModule("feedback"), nullptr);
        EXPECT_EQ(proxy->getVoice(i)->getModule("source"), nullptr);
    }
}

TEST(ModuleCallbackTest, PrebuiltPatchUsesCustomProxyForCallbackModule) {
    // This module explicitly chooses to expose events from the first voice only.
    struct FirstVoiceProxy : PolyProxyModule {
        using PolyProxyModule::PolyProxyModule;

        const std::unordered_map<std::string, BaseModuleCallback*>& getCallbacks() const override {
            return modulesToProxy.at(0)->getCallbacks();
        }
        BaseModuleCallback* getCallback(const std::string& callbackName) const override {
            return modulesToProxy.at(0)->getCallback(callbackName);
        }
    };
    struct Monitor : Module {
        ModuleCallback<Event> hit{"hit", callbackFormat(&Event::frame)};
        Monitor() : Module("monitor", 44100) { registerCallback(hit); }
        void processSample(int) override {}
        std::unique_ptr<Module> clone() const override { return std::make_unique<Monitor>(); }
        std::unique_ptr<PolyProxyModule> createPolyModuleProxy(PolyModule* poly) const override {
            return std::make_unique<FirstVoiceProxy>(this, poly);
        }
    };
    DefaultModuleFactory factory(nullptr, nullptr);
    PolyModule poly(&factory, "poly", 44100, 2);
    auto nested = std::make_unique<PatchModule>(&factory, "nested", 44100);
    nested->addModule(std::make_unique<Monitor>());
    auto* proxy = dynamic_cast<PolyModule*>(poly.addModule(std::move(nested)));
    ASSERT_NE(proxy, nullptr);
    auto* hit = proxy->getModule("monitor")->getCallback("hit");
    ASSERT_NE(hit, nullptr);
    EXPECT_EQ(proxy->getModule("monitor")->getCallbacks().at("hit"), hit);
    EXPECT_EQ(hit, proxy->getVoice(0)->getModule("monitor")->getCallback("hit"));
    EXPECT_NE(hit, proxy->getVoice(1)->getModule("monitor")->getCallback("hit"));
}

TEST(ModuleCallbackTest, TriggerCallbackKeepsFirst128AndPollingIncludesRejectedEdges) {
    TriggerCallbackModule module("feedback", 44100);
    auto* port = module.getCallback(TRIGGER_CALLBACK_MODULE_CALLBACK_ON_TRIGGER);
    ASSERT_NE(port, nullptr);
    ASSERT_EQ(port->fieldTypes(), "JJ");
    EXPECT_EQ(module.getCallback("other"), nullptr);
    port->setEnabled(true);
    auto clone = module.clone();
    auto* clonePort = clone->getCallback(TRIGGER_CALLBACK_MODULE_CALLBACK_ON_TRIGGER);
    ASSERT_NE(clonePort, nullptr);
    ASSERT_NE(port, clonePort);
    clonePort->setEnabled(true);
    const int64_t start = 1LL << 40;
    TriggerCallbackModule::Timestamp lastAccepted{};
    for (int i = 0; i < 132; ++i) {
        module.onStartBlock(BlockContext{PATCHCORE_BLOCK_SIZE, 44100, start + i * PATCHCORE_BLOCK_SIZE});
        module.trigger.value.fill(0);
        module.trigger.value[0] = 1;
        module.processBlock();
        if (i == 127) ASSERT_TRUE(module.getLastTrigger(lastAccepted));
    }
    EXPECT_EQ(port->droppedEventCount(), 4);
    EXPECT_EQ(clonePort->tryRead(16), nullptr);
    TriggerCallbackModule::Timestamp last{};
    ASSERT_TRUE(module.getLastTrigger(last));
    EXPECT_EQ(last.frame, start + 131 * PATCHCORE_BLOCK_SIZE);
    for (int i = 0; i < 128; ++i) {
        auto* bytes = port->tryRead(16);
        ASSERT_NE(bytes, nullptr);
        auto readLong = [](const uint8_t* p) {
            uint64_t bits = 0;
            for (int j = 0; j < 8; ++j) bits |= uint64_t(p[j]) << (8 * j);
            return static_cast<int64_t>(bits);
        };
        EXPECT_EQ(readLong(bytes), start + i * PATCHCORE_BLOCK_SIZE);
        if (i == 127) EXPECT_EQ(readLong(bytes + 8), lastAccepted.timeNanos);
    }
    EXPECT_EQ(port->tryRead(16), nullptr);
}
} // namespace
