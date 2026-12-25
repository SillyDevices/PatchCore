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

#include <patchcore/module/factory/DefaultModuleFactory.hpp>
#include <gtest/gtest.h>
#include <patchcore/modules/ConstModule.hpp>
#include <patchcore/modules/vco/MultiVCOModule.hpp>
#include <patchcore/module/buffer/BlockContext.hpp>

TEST(CopyModuleTest, CloneKeepsIndependentEnumAndBoolValues) {
    DefaultWaveTableProvider tables(44100);
    MultiVCOModule source("vco", 44100, &tables);
    auto* waveform = dynamic_cast<EnumUserInput*>(source.getUserInput(VCO_INPUT_WAVEFORM));
    auto* singleShot = dynamic_cast<BoolUserInput*>(source.getUserInput(VCO_INPUT_SINGLE_SHOT));
    ASSERT_NE(waveform, nullptr);
    ASSERT_NE(singleShot, nullptr);
    waveform->setValue(static_cast<int>(WaveForm::TRIANGLE));
    singleShot->setValue(true);

    auto clone = source.clone();
    waveform->setValue(static_cast<int>(WaveForm::SAW));
    singleShot->setValue(false);

    auto* clonedWaveform = dynamic_cast<EnumUserInput*>(clone->getUserInput(VCO_INPUT_WAVEFORM));
    auto* clonedSingleShot = dynamic_cast<BoolUserInput*>(clone->getUserInput(VCO_INPUT_SINGLE_SHOT));
    ASSERT_NE(clonedWaveform, nullptr);
    ASSERT_NE(clonedSingleShot, nullptr);
    EXPECT_EQ(clonedWaveform->getValue(), static_cast<int>(WaveForm::TRIANGLE));
    EXPECT_TRUE(clonedSingleShot->getValue());
}

TEST(CopyModuleTest, constModuleCopyTest) {
    auto waveTableProvider = new DefaultWaveTableProvider(44100);
    auto factory = new DefaultModuleFactory(waveTableProvider, nullptr);
    ASSERT_NE(factory, nullptr);

    auto constModule = factory->createModule(CONST_MODULE_TYPE_NAME, "testConst", 44100, {{CONST_MODULE_PARAMETER_VALUE, ModuleParameter(0.5f) } } );

    BlockContext context;
    context.blockSize = PATCHCORE_BLOCK_SIZE;
    context.sampleRate = 44100;
    constModule->onStartBlock(context);
    constModule->processBlock();
    auto result = constModule->getModuleOutput(CONST_MODULE_OUTPUT)->value[0];
    ASSERT_FLOAT_EQ(result, 0.5f);

    //TODO copy and test
    auto copy = new ConstModule(*dynamic_cast<ConstModule*>(constModule.get()));

    copy->onStartBlock(context);
    copy->processBlock();
    auto resultOfCopy = copy->getModuleOutput(CONST_MODULE_OUTPUT)->value[0];
    ASSERT_FLOAT_EQ(resultOfCopy, 0.5f);

    auto clone = constModule.get()->clone();
    ASSERT_NE(clone, nullptr);
    clone->onStartBlock(context);
    clone->processBlock();
    auto resultOfClone = clone->getModuleOutput(CONST_MODULE_OUTPUT)->value[0];
    ASSERT_FLOAT_EQ(resultOfClone, 0.5f);

    delete factory;
    delete waveTableProvider;
}