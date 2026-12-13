# BlenderAiVideo

Native Android app for preparing 30-second vertical 9:16 3D story videos on-device.

## Implemented

- Native Kotlin + Jetpack Compose interface.
- Paste a story or import a plain-text story file.
- Offline rule-based Hindi/English scene planning with a 30-second duration budget.
- Scene cards include environment, character category, action, camera, lighting and story text.
- Export the generated scene plan as JSON.
- Import a binary GLB character model from Android's document picker (up to 100 MB).
- Google Filament preview with touch orbit, pinch zoom and embedded glTF animation clip selection.
- Timed scene timeline preview; each scene selects an available embedded animation clip.
- Native MP4 export pipeline: Filament renders to a MediaCodec input Surface and MediaMuxer writes an H.264 MP4.
- Export target: 720 × 1280 (9:16), 30 fps, 30 seconds.
- MP4 destination selected through Android's Storage Access Framework.
- No network or AI service is required for scene planning, GLB preview or video rendering.

## Current MP4 export scope

The first MP4 exporter renders the imported GLB character and cycles its embedded animation clips according to scene durations. It currently exports a **silent** video.

Not included in this first export version:
- Scene-specific environment/background assets.
- Camera choreography and per-scene lighting changes.
- Voiceover, dialogue audio or music.
- Multiple characters and scene-specific object assets.

The offline scene planner is keyword/rule based; it does not have the narrative understanding of a cloud LLM. A rigged GLB with embedded animation clips is recommended for animated character output.

## Verification

- GitHub Actions `:app:assembleDebug` has passed for the native MP4 export integration.
- The renderer has not yet been exercised on a physical Android device. Actual codec support, GPU rendering, output playback, performance, memory use and thermal behavior still require device testing.

## Build

```bash
gradle --no-daemon :app:assembleDebug
```

For local development, open the project in Android Studio with JDK 17 and Android SDK 35.
