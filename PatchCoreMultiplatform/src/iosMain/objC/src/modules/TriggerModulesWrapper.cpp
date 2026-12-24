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

#include "modules/TriggerModulesWrapper.h"
#include <patchcore/modules/TriggerFeedbackModule.hpp>
#include <patchcore/modules/input/ScheduledTriggerModule.hpp>

static ScheduledTriggerModule* source(uintptr_t pointer) {
    return dynamic_cast<ScheduledTriggerModule*>(reinterpret_cast<Module*>(pointer));
}

bool scheduledTriggerSchedule(uintptr_t pointer, int64_t frame, float velocity) {
    auto* module = source(pointer);
    return module && module->scheduleTrigger(frame, velocity);
}

bool scheduledTriggerNow(uintptr_t pointer, float velocity) {
    auto* module = source(pointer);
    return module && module->trigger(velocity);
}

void scheduledTriggerClear(uintptr_t pointer) {
    if (auto* module = source(pointer)) module->clearScheduledTriggers();
}

TriggerFeedbackSnapshot triggerFeedbackLast(uintptr_t pointer) {
    auto* module = dynamic_cast<TriggerFeedbackModule*>(reinterpret_cast<Module*>(pointer));
    TriggerFeedbackModule::Timestamp snapshot;
    if (!module || !module->getLastTrigger(snapshot)) return {-1, 0};
    return {snapshot.frame, snapshot.timeNanos};
}
