# BlenderAiVideo

Native Android app for turning a text script into a short vertical 3D video.

## Current status

Initial Android project scaffold:
- Kotlin + Jetpack Compose native UI
- TXT script picker and editable script field
- Cohere scene-planning request
- Google Filament Android dependencies added for the on-device 3D renderer

## Planned pipeline

1. Import `script.txt`.
2. Ask Cohere to produce a timed 30-second scene plan.
3. Resolve/create 3D assets and animation instructions.
4. Render scenes locally on Android with Google Filament.
5. Encode frames and audio into a 9:16 MP4 saved to device storage.

## Build

Open this project in Android Studio with JDK 17 and Android SDK 35, then sync Gradle.

## Important

This is an early scaffold, not a complete video generator. Filament scene loading, animation playback,
audio/lip-sync, frame capture, and MP4 encoding still need implementation. The Cohere key is stored
in app preferences on-device; use a dedicated key and do not share builds containing secrets.
