# BlenderAiVideo

Native Android app for preparing 30-second vertical 9:16 3D story videos on-device.

## Implemented

- Native Kotlin + Jetpack Compose interface.
- Paste a story or import a plain-text story file.
- Offline rule-based Hindi/English scene planning with a 30-second duration budget.
- Scene cards include environment, character category, action, camera, lighting and story text.
- Export the generated scene plan as JSON.
- Ten built-in offline stylized low-poly characters generated on-device; no character download or import is required. Each includes embedded Idle, Walk and Talk clips.
- Optional import of a custom binary GLB character model from Android's document picker (up to 100 MB).
- Google Filament preview with touch orbit, pinch zoom and embedded glTF animation clip selection.
- Timed scene timeline preview; each scene selects an available embedded animation clip.
- Native Filament rendering to a MediaCodec input Surface and H.264 MP4 muxing.
- Export target: 720 × 1280 (9:16), 30 fps, 30 seconds.
- Scene-aware solid-color skybox, light color/intensity changes and subtle camera motion based on each scene's text hints.
- Optional AAC/M4A voiceover import and audio-track muxing (up to 30 seconds, 20 MB).
- MP4 destination selected through Android's Storage Access Framework.
- GitHub Actions builds a debug APK and uploads it as a 14-day artifact.
- No network or AI service is required for scene planning, GLB preview or video rendering.

## Current rendering limitations

- Environment matching currently changes a solid-color skybox; it does not create full 3D environment geometry or import environment assets automatically.
- Camera movement is a simple deterministic sway/framing variation based on camera keywords, not a cinematic path editor.
- Lighting uses a small set of keyword-based presets.
- Voiceover is an imported AAC/M4A file. The app does not synthesize dialogue from scene text, generate music, or mix multiple audio tracks.
- Built-in characters have simple rigid-part animation clips (Idle, Walk and Talk), including a basic animated mouth during Talk; they do not use a deforming humanoid skin/skeleton or advanced facial expressions. Custom rigged GLB models can provide more natural full-body and facial animation.
- One selected character is rendered throughout the video; scene-specific character/object asset switching is not implemented.
- Offline scene planning is keyword/rule based and does not have cloud-LLM narrative understanding.

Built-in animation is intentionally simple; use a custom rigged GLB for natural skin deformation and advanced facial animation. An AAC/M4A voiceover should be no longer than 30 seconds for best results.

## Verification

- GitHub Actions `:app:assembleDebug` has passed for the previous MP4 exporter and APK artifact workflow.
- Scene-look and AAC voiceover changes are being compiled by the current GitHub Actions run; do not consider them verified until that run passes.
- The renderer and audio muxing still require physical Android device testing for codec compatibility, playback, performance, memory and thermal behavior.

## Build

```bash
gradle --no-daemon :app:assembleDebug
```

For local development, open the project in Android Studio with JDK 17 and Android SDK 35.
