PatchCore is an open-source Kotlin Multiplatform library for building modular synthesizers and audio processing applications.

At its core, PatchCore is written in portable C++, enabling high-performance audio processing across platforms—from mobile and desktop to embedded systems. The Kotlin interface provides a modern, idiomatic API for composing and connecting audio modules in a flexible patching environment.

PatchCore is designed to let you build performant and agile synthesizers entirely in Kotlin, without needing to dive into C++ internals. At the same time, it offers deep flexibility: you can implement custom modules in C++ and expose them to Kotlin with just a few lightweight, template-based wrappers — or, in simple cases, with no additional code at all. 

---
# Example

```kotlin
class SoundEngine {

    class Synth: ModularSynth() {
        
        // PolyModule(name, polyphonyCount = 8)
        class Voice(name: String): PatchModule(name) { 
            val keyboard by module( KeyboardModule("keyboard") )

            val vco by module( VcoModule("vco") ) {
                userWaveForm.setValue(WaveForm.SQUARE)
                userPwm.setValue(0.5f)
            }

            val env by module(ADSREnvelopeModule("env") )
            val vca by module(VcaModule("vca"))

            val vcf by module( BiQuadVCFModule("vcf"))

            val lfo by module( LfoModule("lfo") )
            val pitchLfoAmount by module( AttenuverterModule("pitchAmount") )
            val cutoffLfoAmount by module( AttenuverterModule("cutoffAmount") )

            val cutoffEnvAmount by module( AttenuverterModule("cutoffEnvAmount") )

            val output = createOutput(vcf.output)

            override val patch = createPatch {
                keyboard.cv connect vco.cv
                vco.output connect vca.input

                keyboard.gate connect env.gate
                env.output connect vcf.input

                lfo.output connect pitchLfoAmount.input
                pitchLfoAmount.output connect vco.cv

                lfo.output connect cutoffLfoAmount.input
                cutoffLfoAmount.output connect vcf.cutoff

                env.output connect cutoffEnvAmount.input
                cutoffEnvAmount.output connect vcf.cutoff
            }
        }

        val voice by module( Voice("voice") )

        override val patch = createPatch {
            voice.output connect monoOutput
        }
    }

    private val patchCore = PatchCore()
    private val synth = patchCore.createSynth(Synth())
    private val audioInterface: AudioInterface = patchCore.createAudioInterface().apply {
        setOptions( AndroidAudioInterfaceOptions(), /*..., iOSAudioInterfaceOptions*/ )
        setSynth(synth)
    }

    // should be tied to the lifecycle of the app
    fun start() {
        audioInterface.start()
    }

    // should be tied to the lifecycle of the app
    fun stop() {
        audioInterface.stop()
    }

    // keyboard events
    fun onKeyDown(note: Float) {
        synth.voice.keyboard.onPress(note)
    }

    fun onKeyUp(note: Float) {
        synth.voice.keyboard.onRelease(note)
    }

    // set parameters values of the synth
    fun setCutoffValue(cutoff: Float) {
        synth.voice.vcf.userCutoff.setValue(cutoff)
    }

    //...

}
```

## Scheduling and observing triggers

`ScheduledTriggerModule` (in `modules.input`) emits one-frame pulses on the synth's render timeline. `TriggerFeedbackModule` (in `modules`) observes rising edges from any patchable signal, even without a connection to the audio output.

```kotlin
class TriggerSynth : ModularSynth() {
    val hits by module { ScheduledTriggerModule(auto, capacity = 1024) }
    val monitor by module { TriggerFeedbackModule(auto) }

    override val patch = createPatch {
        hits.output connect monitor.trigger
    }
}

val synth = patchCore.createSynth(TriggerSynth())
// Submit ahead of rendering. All lanes of a sequence should share one start frame.
val start = synth.renderFrame + synth.sampleRate / 10
val accepted = synth.hits.scheduleTrigger(frame = start, velocity = 0.8f)
// Poll while the synth is alive; null until the first edge is processed.
val latest = synth.monitor.lastTrigger
```

- `renderFrame` counts completed frames, advancing by `frameSize` per DSP block. Neither value describes device playback latency.
- Schedule in ascending order with at least one low frame between pulses. `false` means invalid velocity (must be finite and in `0..1`), full queue, known past frame or invalid order/spacing. Acceptance is not a playback acknowledgment. A lane that misses a deadline, e.g. while disconnected, skips expired events.
- `hits.velocity` changes on the pulse frame and holds until the next pulse. `hits.trigger()` requests a manual pulse in the first available gap. Only one manual request can be pending. `hits.clearScheduledTriggers()` cancels both kinds of pending requests, not a block already prepared.
- `lastTrigger` is a non-consuming snapshot, not an event log. `frame` is the exact frame at the input. `timeNanos` is `CLOCK_MONOTONIC` when DSP detected the edge, **not** when it reached the speakers. Multiple frames can be processed in quick succession in a single callback.
- Place these modules outside `PolyModule`. Stop scheduling and polling before releasing the synth.

---
# Setup
## Using as dependency
Add the dependency to your build.gradle.kts
```kotlin
// for kotlin multiplatform projects
commonMain.dependencies {
    implementation("com.sillydevices.patchcore:patchcore-multiplatform:0.4.0")
}
// for android projects
dependencies {
    implementation("com.sillydevices.patchcore:patchcore-multiplatform:0.4.0")
    // or
    implementation("com.sillydevices.patchcore:patchcore-multiplatform-android:0.4.0")
}

```

⚠️  IOS WARNING:

Don’t forget to add a swift package dependency to your iOS project from https://github.com/SillyDevices/PatchCore

⚠️  ANDROID WARNING:

`patchcore-multiplatform-android` depends transitively on the `android-jni` AAR,
which contains the unstripped native libraries. Gradle consumers receive it automatically;
when copying AARs manually, include this dependency too.
Make sure to strip native libraries in release builds to reduce the size of your app.

By default AGP strip native libraries only if you have ndk installed. Ensure you have it installed on your LOCAL and CI machines. 
AGP just skips stripReleaseDebugSymbols if ndk is not found.


## Using for development as submodule
Initialize the Git submodule and add it to your project
```bash
git submodule init

git submodule add git@github.com:SillyDevices/PatchCore.git PatchCore

git submodule update --init --recursive PatchCore

cp local.properties PatchCore/local.properties
```

Then, include the submodule in your build setup:
settings.gradle.kts
```kotlin
includeBuild("PatchCore") {
    dependencySubstitution {
        substitute(module("com.sillydevices.patchcore:native-android")).using(project(":PatchCore"))
        substitute(module("com.sillydevices.patchcore:android-jni")).using(project(":PatchCoreAndroidNative"))
        substitute(module("com.sillydevices.patchcore:patchcore-multiplatform")).using(project(":PatchCoreMultiplatform"))
        substitute(module("com.sillydevices.patchcore:patchcore-multiplatform-android")).using(project(":PatchCoreMultiplatform"))
    }
}
```

add dependency to app module build.gradle.kts

```kotlin
//build.gradle.kts
dependencies {
    implementation("com.sillydevices.patchcore:patchcore-multiplatform:0.4.0")
}
```

add local swift package dependency to your iOS project from PatchCore folder