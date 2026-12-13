# BlenderAiVideo

Native Android app for preparing a 30-second vertical 9:16 3D story video entirely on-device.

## Implemented

- Native Kotlin + Jetpack Compose interface.
- Paste a story or import a plain-text story file.
- Offline rule-based sentence grouping and keyword-based scene planning.
- Generates 1–6 scene cards with a 30-second duration budget.
- Estimates environment, character category, action, camera and lighting from Hindi/English keywords.
- Exports the generated scene plan as JSON.
- No internet permission or AI API is required for scene generation.
- GitHub Actions assembles a debug APK on pushes and pull requests.

## Still required for actual video rendering

1. Build and connect the Google Filament renderer and glTF asset loader.
2. Bundle or import compatible rigged GLB character and environment assets.
3. Map each offline scene to real assets, animation clips, camera and lighting.
4. Add offline audio/voice support if desired.
5. Capture frames and encode/mux a 720p 9:16 MP4 on-device.
6. Save the finished MP4 through Android's Storage Access Framework.

**Important:** Generate Scene works offline now. Generate Video is currently a next-stage placeholder; it does not yet render or export an MP4. Rule-based parsing is deterministic and cannot understand every story nuance like a language model.

## Build

The GitHub Actions workflow runs:

```bash
gradle --no-daemon :app:assembleDebug
```

For local development, open the project in Android Studio with JDK 17 and Android SDK 35.
