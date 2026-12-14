# BlenderAiVideo Hybrid Render Server

This folder contains the **real Blender render worker**. Android continues to create and preview scene plans offline; when the user chooses Online Blender Render, the app uploads the JSON plan to this service and downloads the finished MP4.

## What the first server release renders

- Blender in background mode (no desktop UI).
- 720 × 1280, 30 fps, exactly 30 seconds.
- Automatically generated stylized human/animal character, scene-specific environment geometry and keyword-matched props.
- Scene-timed camera framing, lighting changes and basic walk/run/talk/idle motion.
- H.264 MP4 output.

The first release creates procedural assets with Blender primitives. It does **not** download third-party character packs, mocap animation libraries or photorealistic CC0 models yet. This keeps the worker self-contained and license-safe while the asset-catalog integration is developed.

## Run locally

Install Docker, then from this directory:

```bash
docker build -t blenderaivideo-render .
docker run --rm -p 8080:8080 -v blender-video-jobs:/data/jobs \
  -e BLENDER_API_KEY='choose-a-long-random-secret' blenderaivideo-render
```

Health check: `https://YOUR_HOST/health` (use a TLS reverse proxy for public hosting). API docs are at `/docs`.

For a quick local development run, install Blender and Python requirements, set `BLENDER_BIN` if needed, then run:

```bash
pip install -r requirements.txt
JOBS_DIR=./jobs BLENDER_BIN=blender uvicorn app:app --host 0.0.0.0 --port 8080
```

## API

- `GET /health`
- `POST /api/v1/jobs` with JSON: `{"plan": <ScenePlan JSON>, "width":720, "height":1280, "fps":30, "duration_seconds":30}`
- `GET /api/v1/jobs/{job_id}`
- `GET /api/v1/jobs/{job_id}/video`

When `BLENDER_API_KEY` is configured, send it as `X-API-Key` on every API request. Put the service behind HTTPS before using it over the public internet. The server currently runs one render at a time and stores jobs in `JOBS_DIR`; use persistent storage.

## Android

In the app, set the HTTPS Render Server URL and optional API key, generate the scene plan offline, then tap **Render with Online Blender**. Offline Filament preview and on-device MP4 export remain available independently.


## Oracle Cloud Always Free (recommended)

For a no-render-fee personal cloud worker, use an Oracle OCI Ampere A1 Always Free Ubuntu ARM64 VM. Follow [ORACLE_FREE_TIER.md](ORACLE_FREE_TIER.md) for the current free quota, VM setup, network rules, automatic HTTPS, Docker deployment and Android connection. The deployment uses Caddy for TLS and a randomly generated API key.

The deployment script does not create an Oracle account, provision cloud resources, or upgrade billing. The account owner must create the VM and confirm the Always Free eligibility in the OCI Console. A1 is CPU-only: 720p/900-frame rendering can take hours and is not guaranteed to finish within a particular time. Never select paid resources to work around free-tier capacity shortages.
