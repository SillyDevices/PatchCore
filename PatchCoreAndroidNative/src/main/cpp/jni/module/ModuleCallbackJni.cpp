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
#include <patchcore/module/callback/ModuleCallback.hpp>

static BaseModuleCallback* port(jlong pointer) {
    return reinterpret_cast<BaseModuleCallback*>(pointer);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_sillydevices_patchcore_android_jni_module_ModuleCallbackJni_fieldTypes(
        JNIEnv* env, jobject, jlong pointer) {
    return env->NewStringUTF(port(pointer)->fieldTypes().c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_sillydevices_patchcore_android_jni_module_ModuleCallbackJni_setEnabled(
        JNIEnv*, jobject, jlong pointer, jboolean enabled) {
    port(pointer)->setEnabled(enabled);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_sillydevices_patchcore_android_jni_module_ModuleCallbackJni_tryRead(
        JNIEnv* env, jobject, jlong pointer, jbyteArray buffer) {
    const auto size = env->GetArrayLength(buffer);
    const auto* bytes = port(pointer)->tryRead(size);
    if (!bytes) return false;
    env->SetByteArrayRegion(buffer, 0, size, reinterpret_cast<const jbyte*>(bytes));
    return true;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_sillydevices_patchcore_android_jni_module_ModuleCallbackJni_droppedEventCount(
        JNIEnv*, jobject, jlong pointer) {
    return static_cast<jlong>(port(pointer)->droppedEventCount());
}
