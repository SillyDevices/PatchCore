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

## Synth lifetime

Each `by module { ... }` declaration must return a fresh module instance, including nested patches.
Use a regular Kotlin property for an alias (e.g. `val onHit = monitor.onTrigger`) or `expose()` for
a patch port. Registering the same instance twice throws `IllegalStateException` while building
the DSL, even before `createSynth()`. Pass each synth instance to `createSynth()` only once.

Declare inputs, outputs, user inputs, callbacks and exposed ports (including `exposeDemux`) during
construction. A module's ports are fixed when the parent registers it, or at `createSynth()` for
the root. Late registration, for example through `by lazy` first accessed in `config {}`, throws
`IllegalStateException`. You can still set parameters, subscribe to existing callbacks and change
connections between existing ports.

Stop rendering and external access to the graph before calling `synth.release()` on the control thread.
It waits for callback handlers, then deletes the native graph. Do not call it from a handler.
After release, accessing native state through the synth, its modules, ports or saved Kotlin pointer
objects throws `IllegalStateException`. This also applies to objects already bound when Kotlin
configuration fails. Create a fresh graph to start again. The lifetime check cannot protect raw
addresses or direct buffer views already handed out, such as an `IndicatorBuffer` and its list.
Stop reading them before release.

## Scheduling and observing triggers

`ScheduledTriggerModule` (in `modules.input`) sets `output` to 1 on each trigger frame and 0 otherwise. `TriggerCallbackModule` (in `modules`) observes rising edges from any patchable signal, even without a connection to the audio output.

```kotlin
class TriggerSynth : ModularSynth() {
    val hits by module { ScheduledTriggerModule(auto, capacity = 1024) }
    val monitor by module { TriggerCallbackModule(auto) }

    override val patch = createPatch {
        hits.output connect monitor.trigger
    }
}

val synth = patchCore.createSynth(TriggerSynth())
synth.monitor.onTrigger { edge ->
    // Runs on this port's delivery thread, not on the audio or UI thread.
    println("frame=${edge.frame}, detected=${edge.timeNanos} ns")
}
// Submit ahead of rendering. All lanes of a sequence should share one start frame.
val start = synth.renderFrame + synth.sampleRate / 10
val accepted = synth.hits.scheduleTrigger(frame = start, velocity = 0.8f)
// Poll while the synth is alive; null until the first edge is processed.
val latest = synth.monitor.lastTrigger
```

- `renderFrame` counts completed frames, advancing by `frameSize` per DSP block. Neither value describes device playback latency.
- Schedule in strictly increasing frame order. `false` means invalid velocity (must be finite and in `0..1`), full queue, known past frame, duplicate frame or out-of-order frame. Acceptance is not a playback acknowledgment. A lane that misses a deadline, e.g. while disconnected, skips expired events.
- Adjacent triggers form a single high pulse, even across DSP blocks. For example, events at frames 63 and 64 update `hits.velocity` on both frames, but `monitor` reports only the rising edge at 63. Leave at least one low frame between triggers if you need separate callbacks.
- `hits.velocity` holds its value until the next trigger. `hits.trigger()` requests the first unscheduled frame, waiting for another block if necessary. Only one manual request can be pending. `hits.clearScheduledTriggers()` cancels both kinds of pending requests, not a block already prepared.
- `lastTrigger` is a non-consuming snapshot, not an event log. `frame` is the exact frame at the input. `timeNanos` is `CLOCK_MONOTONIC` when DSP detected the edge, **not** when it reached the speakers. Multiple frames can be processed in quick succession in a single callback.
- `monitor.onTrigger { ... }` installs or replaces one handler. You can also subscribe before `createSynth`. Replacement preserves unread edges. `monitor.onTrigger(null)` unsubscribes, clears the queue and wakes the reader; it is safe inside the handler. An exception is reported and stops that subscription.
- Only the Kotlin delivery thread polls the queue. It drains available events without pausing and backs off from 1 to 5 ms when idle. The audio thread never signals the reader. Polling affects delivery latency, not the recorded frame or timestamp.
- Each port delivers one event at a time. The default queue holds **128** unread events, including for `TriggerCallbackModule`. When full, it rejects new events without overwriting the queue. `monitor.onTrigger.droppedEventCount` counts rejections. `lastTrigger` still updates on every edge.
- Place these modules outside `PolyModule`. Stop rendering, scheduling and polling first, then call `synth.release()` from the control thread. It waits for running handlers to return. Don't call it from a handler.

**Reconnecting a trigger lane:** Disconnecting does not clear the schedule or reset the receiver's edge detector. If the last frame was high, the receiver can miss the first pulse after reconnection. To restart with a fresh schedule:

1. Stop submitting triggers and call `synth.hits.clearScheduledTriggers()` on the control thread before reconnecting.
2. Reconnect the lane and let both modules process one full DSP block with the trigger signal low.
3. Schedule new events using the current `synth.renderFrame` as the reference.

See [ModuleCallback architecture](docs/ModuleCallback-architecture.md) for the generic port API and the C++ field format.

---
# Setup
## Using as dependency
Add `patchcore` to `commonMain.dependencies` for Kotlin Multiplatform or `dependencies` for Android. Gradle selects the target automatically.

```kotlin
implementation("com.sillydevices.patchcore:patchcore:0.6.0")
```

**Migrating to 0.6.0:** The Maven group stays `com.sillydevices.patchcore`, but the artifact IDs have changed. Update dependency declarations and composite build substitutions, including those in native extensions. Gradle treats the old and new IDs as different libraries; do not mix them in one app.

| Previous artifact ID | New artifact ID | Purpose |
|---|---|---|
| `patchcore-multiplatform` | `patchcore` | Kotlin Multiplatform entry point |
| `native-android` | `patchcore-android-cpp` | Android C++ library and Prefab headers |
| `android-jni` | `patchcore-android-jni` | Android JNI and native runtime |

The platform artifacts are `patchcore-android`, `patchcore-iosarm64`, `patchcore-iossimulatorarm64` and `patchcore-iosx64`.

⚠️  IOS WARNING:

Don’t forget to add a swift package dependency to your iOS project from https://github.com/SillyDevices/PatchCore

⚠️  ANDROID WARNING:

`patchcore-android` depends transitively on the `patchcore-android-jni` AAR,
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
        substitute(module("com.sillydevices.patchcore:patchcore-android-cpp")).using(project(":PatchCore"))
        substitute(module("com.sillydevices.patchcore:patchcore-android-jni")).using(project(":PatchCoreAndroidNative"))
        listOf("", "-android", "-iosarm64", "-iossimulatorarm64", "-iosx64").forEach { suffix ->
            substitute(module("com.sillydevices.patchcore:patchcore$suffix"))
                .using(project(":PatchCoreMultiplatform"))
        }
    }
}
```

add dependency to app module build.gradle.kts

```kotlin
dependencies {
    implementation("com.sillydevices.patchcore:patchcore:0.6.0")
}
```

add local swift package dependency to your iOS project from PatchCore folder