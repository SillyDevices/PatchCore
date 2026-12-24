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

#ifndef PATCHCORE_TRIGGERMODULESWRAPPER_H
#define PATCHCORE_TRIGGERMODULESWRAPPER_H

#include <stdbool.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

bool scheduledTriggerSchedule(uintptr_t pointer, int64_t frame, float velocity);
bool scheduledTriggerNow(uintptr_t pointer, float velocity);
void scheduledTriggerClear(uintptr_t pointer);

typedef struct {
    int64_t frame;
    int64_t timeNanos;
} TriggerCallbackSnapshot;

TriggerCallbackSnapshot triggerCallbackLast(uintptr_t pointer);

#ifdef __cplusplus
}
#endif
#endif
