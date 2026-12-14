#!/usr/bin/env bash
set -euo pipefail

if [[ "${EUID}" -ne 0 ]]; then
  echo "Run as root: sudo bash backend/deploy_oracle.sh"
  exit 1
fi

REPO_URL="https://github.com/thefactnetwork72/BlenderAiVideo.git"
APP_DIR="/opt/BlenderAiVideo"

read -rp "Domain pointing to this VM public IP (example: render.example.com): " RENDER_DOMAIN
if [[ ! "${RENDER_DOMAIN}" =~ ^[A-Za-z0-9.-]+$ ]]; then
  echo "Invalid domain name."
  exit 1
fi
read -rp "Email for HTTPS certificate expiry notices: " ACME_EMAIL
if [[ -z "${ACME_EMAIL}" || "${ACME_EMAIL}" != *@*.* ]]; then
  echo "A valid email is required for HTTPS certificate setup."
  exit 1
fi

apt-get update
apt-get install -y git curl ca-certificates openssl docker.io docker-compose-v2
systemctl enable --now docker

if [[ -d "${APP_DIR}/.git" ]]; then
  git -C "${APP_DIR}" pull --ff-only
else
  git clone "${REPO_URL}" "${APP_DIR}"
fi

cd "${APP_DIR}/backend"
if [[ ! -f .env ]]; then
  API_KEY="$(openssl rand -hex 32)"
  cat > .env <<EOF
BLENDER_API_KEY=${API_KEY}
RENDER_DOMAIN=${RENDER_DOMAIN}
ACME_EMAIL=${ACME_EMAIL}
EOF
  chmod 600 .env
else
  API_KEY="$(sed -n 's/^BLENDER_API_KEY=//p' .env | head -n1)"
  if [[ -z "${API_KEY}" ]]; then
    echo "Existing .env has no BLENDER_API_KEY; refusing to overwrite it."
    exit 1
  fi
  sed -i "s/^RENDER_DOMAIN=.*/RENDER_DOMAIN=${RENDER_DOMAIN}/" .env
  sed -i "s/^ACME_EMAIL=.*/ACME_EMAIL=${ACME_EMAIL}/" .env
fi

cat > Caddyfile <<'EOF'
{
    email {$ACME_EMAIL}
}

{$RENDER_DOMAIN} {
    encode zstd gzip
    reverse_proxy render-api:8080
}
EOF

ufw allow OpenSSH || true
ufw allow 80/tcp || true
ufw allow 443/tcp || true
ufw --force enable || true

docker compose up -d --build
echo
echo "Deployment started."
echo "API URL: https://${RENDER_DOMAIN}"
echo "Health check: https://${RENDER_DOMAIN}/health"
echo "API key (save it now; do not share it): ${API_KEY}"
echo "Logs: cd ${APP_DIR}/backend && docker compose logs -f render-api"
