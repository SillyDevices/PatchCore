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

#include <jni.h>
#include <patchcore/modules/TriggerFeedbackModule.hpp>
#include <patchcore/modules/input/ScheduledTriggerModule.hpp>

static ScheduledTriggerModule* source(jlong pointer) {
    return dynamic_cast<ScheduledTriggerModule*>(reinterpret_cast<Module*>(pointer));
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_sillydevices_patchcore_android_jni_modules_TriggerModulesJni_scheduleTrigger(
        JNIEnv*, jobject, jlong pointer, jlong frame, jfloat velocity) {
    auto* module = source(pointer);
    return module && module->scheduleTrigger(frame, velocity);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_sillydevices_patchcore_android_jni_modules_TriggerModulesJni_trigger(
        JNIEnv*, jobject, jlong pointer, jfloat velocity) {
    auto* module = source(pointer);
    return module && module->trigger(velocity);
}

extern "C" JNIEXPORT void JNICALL
Java_com_sillydevices_patchcore_android_jni_modules_TriggerModulesJni_clearScheduledTriggers(
        JNIEnv*, jobject, jlong pointer) {
    if (auto* module = source(pointer)) module->clearScheduledTriggers();
}

extern "C" JNIEXPORT jlongArray JNICALL
Java_com_sillydevices_patchcore_android_jni_modules_TriggerModulesJni_lastTrigger(
        JNIEnv* env, jobject, jlong pointer) {
    auto* module = dynamic_cast<TriggerFeedbackModule*>(reinterpret_cast<Module*>(pointer));
    TriggerFeedbackModule::Timestamp snapshot;
    if (!module || !module->getLastTrigger(snapshot)) return nullptr;

    const jlong values[] = {snapshot.frame, snapshot.timeNanos};
    auto result = env->NewLongArray(2);
    if (result) env->SetLongArrayRegion(result, 0, 2, values);
    return result;
}
