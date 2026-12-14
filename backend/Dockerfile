FROM ubuntu:22.04
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update && apt-get install -y --no-install-recommends blender ffmpeg python3 python3-pip ca-certificates && rm -rf /var/lib/apt/lists/*
WORKDIR /srv/blender-video
COPY requirements.txt .
RUN pip3 install --no-cache-dir -r requirements.txt
COPY app.py render_scene.py ./
ENV BLENDER_BIN=/usr/bin/blender JOBS_DIR=/data/jobs HOST=0.0.0.0 PORT=8080
VOLUME ["/data/jobs"]
EXPOSE 8080
CMD ["sh", "-c", "uvicorn app:app --host ${HOST} --port ${PORT}"]
