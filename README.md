# BlenderAiVideo

Native Android Kotlin app for preparing 30-second vertical 3D story videos, with offline planning/preview and an optional online Blender render worker.

## Android app

- Native Kotlin + Jetpack Compose UI.
- Paste a story or import a plain-text story file.
- Offline rule-based Hindi/English scene planning with a 30-second duration budget.
- Scene cards include environment, character category, action, camera, lighting and story text.
- Export the generated scene plan as JSON.
- Ten built-in offline stylized low-poly characters generated on-device; each includes simple Idle, Walk and Talk clips.
- Optional custom binary GLB import and Google Filament preview.
- Timed scene timeline preview.
- On-device Filament/MediaCodec H.264 MP4 export at 720 × 1280, 30 fps, 30 seconds.
- Optional AAC/M4A voiceover muxing.
- Offline scene planning and preview do not require an internet connection.

## Oracle Cloud Always Free Blender rendering

The recommended public-cloud path is an Oracle Cloud Infrastructure (OCI) Ampere A1 Always Free VM. Current Always Free limits are 1,500 OCPU-hours and 9,000 GB-hours per month (equivalent to up to 2 OCPUs and 12 GB RAM continuously). It is CPU-only; render speed will be much slower than a GPU cloud. Oracle may have temporary capacity shortages, and idle free VMs can be reclaimed. No paid upgrade is required for resources provisioned within the Always Free limits. Follow [backend/ORACLE_FREE_TIER.md](backend/ORACLE_FREE_TIER.md) for setup, firewall, HTTPS and deployment.

## Hybrid online Blender rendering

The Android app now has a **Hybrid Online Blender Render** panel. Enter your deployed render server HTTPS URL and optional API key, generate scenes offline, then tap **Render with Online Blender**. The app submits the scene plan, polls the render job and downloads the final MP4 into Android's selected save location.

The server implementation is in [backend/](backend/README.md):

- FastAPI job API with optional `X-API-Key` protection.
- Docker image with Blender and FFmpeg.
- Blender background rendering (no desktop UI).
- Fixed 720 × 1280, 30 fps, 30-second H.264 MP4 output.
- Procedurally selects a stylized human/animal character, scene-specific environment geometry, story props, basic action motion, camera framing and lighting from each scene's keywords.
- One render at a time, with persistent job files under `/data/jobs`.

### Current asset-generation scope

The first online renderer creates its own stylized assets from Blender primitives. It does **not yet** download third-party rigged character packs, photorealistic CC0 models, mocap libraries or licensed environment packs. Character animation is basic procedural motion, not high-quality mocap or a deforming production humanoid rig. This keeps the initial render service self-contained; a separately reviewed/licensed asset catalog can be added in a later phase.

### Deploy the render server

See [backend/README.md](backend/README.md). The server must run on a machine with Blender installed. Put public deployments behind HTTPS, configure a long random `BLENDER_API_KEY`, and use persistent storage for `/data/jobs`. No shared public render server is bundled or hosted by this repository.

## Build and verification

- Android debug APK is built by GitHub Actions.
- Backend Python source is syntax-checked by GitHub Actions.
- Cloud rendering requires deploying the backend and testing with a real Blender installation; Android compilation alone does not verify a remote render.
- Physical Android device testing is still required for Filament, MediaCodec, network stability, storage permissions, memory and thermal behavior.

## Android build

Open in Android Studio with JDK 17 and Android SDK 35, or run:

```bash
gradle --no-daemon :app:assembleDebug
```
