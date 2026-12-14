import json
import os
import shutil
import subprocess
import threading
import uuid
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from fastapi import BackgroundTasks, FastAPI, Header, HTTPException
from fastapi.responses import FileResponse
from pydantic import BaseModel, Field

APP_DIR = Path(__file__).resolve().parent
JOBS_DIR = Path(os.getenv("JOBS_DIR", "/data/jobs"))
BLENDER_BIN = os.getenv("BLENDER_BIN", "blender")
API_KEY = os.getenv("BLENDER_API_KEY", "").strip()
JOBS_DIR.mkdir(parents=True, exist_ok=True)

app = FastAPI(title="BlenderAiVideo Render API", version="1.0.0")
render_lock = threading.Lock()


class RenderRequest(BaseModel):
    plan: dict[str, Any]
    width: int = Field(default=720)
    height: int = Field(default=1280)
    fps: int = Field(default=30)
    duration_seconds: int = Field(default=30)


def now() -> str:
    return datetime.now(timezone.utc).isoformat()


def check_auth(provided: str | None) -> None:
    if API_KEY and provided != API_KEY:
        raise HTTPException(status_code=401, detail="Invalid render server API key.")


def validate_plan(plan: dict[str, Any]) -> None:
    scenes = plan.get("scenes")
    if not isinstance(scenes, list) or not 1 <= len(scenes) <= 12:
        raise HTTPException(status_code=422, detail="Plan must contain 1 to 12 scenes.")
    total = 0
    for index, scene in enumerate(scenes):
        if not isinstance(scene, dict):
            raise HTTPException(status_code=422, detail=f"Scene {index + 1} must be an object.")
        duration = scene.get("duration_seconds")
        if not isinstance(duration, int) or duration < 1 or duration > 30:
            raise HTTPException(status_code=422, detail=f"Scene {index + 1} has invalid duration.")
        total += duration
        for key in ("environment", "action", "camera", "lighting"):
            if not isinstance(scene.get(key), str) or not scene[key].strip():
                raise HTTPException(status_code=422, detail=f"Scene {index + 1} is missing {key}.")
    if total != 30:
        raise HTTPException(status_code=422, detail=f"Scene duration must total 30 seconds, got {total}.")


def metadata_path(job_dir: Path) -> Path:
    return job_dir / "job.json"


def save_job(job: dict[str, Any]) -> None:
    path = metadata_path(JOBS_DIR / job["id"])
    path.write_text(json.dumps(job, ensure_ascii=False, indent=2), encoding="utf-8")


def load_job(job_id: str) -> dict[str, Any]:
    if not job_id.replace("-", "").isalnum() or len(job_id) != 36:
        raise HTTPException(status_code=404, detail="Render job not found.")
    path = metadata_path(JOBS_DIR / job_id)
    if not path.exists():
        raise HTTPException(status_code=404, detail="Render job not found.")
    return json.loads(path.read_text(encoding="utf-8"))


def run_render(job_id: str) -> None:
    job_dir = JOBS_DIR / job_id
    job = load_job(job_id)
    job.update(status="rendering", progress=5, message="Preparing Blender scene", updated_at=now())
    save_job(job)
    output_file = job_dir / "final_720x1280.mp4"
    log_file = job_dir / "blender.log"
    script = APP_DIR / "render_scene.py"

    try:
        with render_lock:
            job.update(progress=12, message="Blender is building characters, environments and props", updated_at=now())
            save_job(job)
            command = [
                BLENDER_BIN, "--background", "--factory-startup",
                "--python-exit-code", "1", "--python", str(script),
                "--", str(job_dir / "scene_plan.json"), str(output_file),
            ]
            with log_file.open("w", encoding="utf-8") as log:
                completed = subprocess.run(
                    command, stdout=log, stderr=subprocess.STDOUT,
                    timeout=int(os.getenv("RENDER_TIMEOUT_SECONDS", "21600")),
                    check=False,
                )
            if completed.returncode != 0:
                tail = log_file.read_text(encoding="utf-8", errors="replace")[-5000:]
                raise RuntimeError("Blender render failed. " + tail[-1800:])
        if not output_file.exists() or output_file.stat().st_size < 1024:
            raise RuntimeError("Blender finished without producing a valid MP4.")
        job.update(
            status="completed", progress=100, message="720p MP4 render completed",
            output_file=output_file.name, output_bytes=output_file.stat().st_size,
            updated_at=now(), completed_at=now(),
        )
        save_job(job)
    except Exception as exc:
        job.update(status="failed", progress=0, message="Render failed", error=str(exc)[-4000:], updated_at=now())
        save_job(job)


@app.get("/health")
def health():
    blender = shutil.which(BLENDER_BIN) if not Path(BLENDER_BIN).is_file() else BLENDER_BIN
    return {"ok": True, "service": "BlenderAiVideo Render API", "blender_available": bool(blender),
            "output": {"width": 720, "height": 1280, "fps": 30, "duration_seconds": 30}}


@app.post("/api/v1/jobs", status_code=202)
def create_job(request: RenderRequest, background_tasks: BackgroundTasks,
               x_api_key: str | None = Header(default=None)):
    check_auth(x_api_key)
    validate_plan(request.plan)
    if (request.width, request.height, request.fps, request.duration_seconds) != (720, 1280, 30, 30):
        raise HTTPException(status_code=422, detail="This build supports exactly 720x1280, 30 fps, 30 seconds.")
    job_id = str(uuid.uuid4())
    job_dir = JOBS_DIR / job_id
    job_dir.mkdir(parents=True, exist_ok=False)
    (job_dir / "scene_plan.json").write_text(
        json.dumps(request.plan, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    job = {
        "id": job_id, "status": "queued", "progress": 0,
        "message": "Waiting for Blender worker", "created_at": now(),
        "updated_at": now(), "output": {"width": 720, "height": 1280, "fps": 30, "duration_seconds": 30},
    }
    save_job(job)
    background_tasks.add_task(run_render, job_id)
    return job


@app.get("/api/v1/jobs/{job_id}")
def get_job(job_id: str, x_api_key: str | None = Header(default=None)):
    check_auth(x_api_key)
    return load_job(job_id)


@app.get("/api/v1/jobs/{job_id}/video")
def get_video(job_id: str, x_api_key: str | None = Header(default=None)):
    check_auth(x_api_key)
    job = load_job(job_id)
    if job.get("status") != "completed":
        raise HTTPException(status_code=409, detail="Render is not completed.")
    video = JOBS_DIR / job_id / "final_720x1280.mp4"
    if not video.exists():
        raise HTTPException(status_code=404, detail="Rendered video file is missing.")
    return FileResponse(video, media_type="video/mp4", filename="blender_ai_video.mp4")
