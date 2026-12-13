# BlenderAiVideo

Native Android app for turning a text script into a short vertical 3D video.

## Implemented

- Kotlin + Jetpack Compose native Android UI.
- Import a plain-text script and edit it in-app.
- Cohere Chat API v2 scene planning.
- Typed scene-plan parsing and validation: 1–12 scenes, positive durations, exactly 30 seconds total.
- Cohere API key encrypted with an AES-GCM key held by Android Keystore.
- GitHub Actions workflow that assembles a debug APK on pushes and pull requests.
- Google Filament and gltfio dependencies are present for the upcoming local renderer.

## Still required for a complete video generator

1. Import and validate GLB/glTF character and environment assets.
2. Build the Filament renderer, camera, lighting, and animation playback.
3. Connect each planned scene to its 3D assets and timed actions.
4. Add voice generation/recording, audio mixing, and lip-sync.
5. Capture rendered frames and encode/mux a 720p 9:16 MP4 on-device.
6. Save/export the finished MP4 through Android's Storage Access Framework.

The current app produces a validated production plan; it does **not yet render or export a video**. These renderer and media stages require implementation and device-level testing before the app can be called a working video generator.

## Build

The GitHub Actions workflow runs:

```bash
gradle --no-daemon :app:assembleDebug
```

For local development, open the project in Android Studio with JDK 17 and Android SDK 35.

## Security

The Cohere API key is encrypted at rest using Android Keystore AES-GCM. API requests still require an internet connection and a valid Cohere key.
