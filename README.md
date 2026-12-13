# BlenderAiVideo

Native Android app for preparing a 30-second vertical 9:16 3D story video entirely on-device.

## Implemented

- Native Kotlin + Jetpack Compose interface.
- Paste a story or import a plain-text story file.
- Offline rule-based sentence grouping and keyword-based scene planning.
- Generates 1–6 scene cards with a 30-second duration budget.
- Estimates environment, character category, action, camera and lighting from Hindi/English keywords.
- Exports the generated scene plan as JSON.
- Import a binary GLB character model from Android's document picker (up to 100 MB).
- Google Filament ModelViewer preview with touch orbit and pinch zoom.
- GLB preview runs locally; no network or AI service is used.
- GitHub Actions assembles a debug APK on pushes and pull requests.

## Still required for actual video rendering

1. Connect each generated scene to the selected character and compatible environment assets.
2. Select and play appropriate glTF animation clips for each scene, with timed camera and lighting changes.
3. Add offline voice/audio support if desired.
4. Render the complete 30-second timeline to frames and encode/mux a 720p 9:16 MP4 on-device.
5. Save the finished MP4 through Android's Storage Access Framework.
6. Test rendering performance, memory use, thermal limits and export reliability on real Android devices.

**Important:** Offline Generate Scene and interactive GLB preview are implemented. Generate Video is not complete yet: the app does not currently render the full timed scene plan or export an MP4. A compatible rigged GLB with embedded animation clips is recommended for character animation.

## Build

The GitHub Actions workflow runs:

```bash
gradle --no-daemon :app:assembleDebug
```

For local development, open the project in Android Studio with JDK 17 and Android SDK 35.
