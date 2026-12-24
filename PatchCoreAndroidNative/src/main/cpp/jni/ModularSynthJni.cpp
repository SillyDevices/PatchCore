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

#include <patchcore/module/factory/ModuleFactory.hpp>
#include <patchcore/synth/ModularSynth.hpp>


extern "C"
JNIEXPORT jlong JNICALL
Java_com_sillydevices_patchcore_android_jni_ModularSynthJni_modularSynthNew(
        JNIEnv *env, jobject thiz, jlong module_factory_pointer, jint sample_rate) {
    auto factory = reinterpret_cast<ModuleFactory *>(module_factory_pointer);
    ModularSynth* synth = new ModularSynth(factory, sample_rate);
    auto modulePtr = static_cast<Module *>(synth);
    auto synthPtr = reinterpret_cast<jlong>(modulePtr);
    return synthPtr;
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_sillydevices_patchcore_android_jni_ModularSynthJni_modularSynthGetFrameSize(JNIEnv *, jobject) {
    return ModularSynth::getBlockSize();
}

extern "C"
JNIEXPORT jlong JNICALL
Java_com_sillydevices_patchcore_android_jni_ModularSynthJni_modularSynthGetRenderFrame(
        JNIEnv *, jobject, jlong module_pointer) {
    const auto *synth = dynamic_cast<const ModularSynth *>(reinterpret_cast<Module *>(module_pointer));
    return synth ? synth->getRenderFrame() : -1;
}
