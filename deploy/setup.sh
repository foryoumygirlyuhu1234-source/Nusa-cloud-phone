#!/bin/bash
set -e
apt-get update && apt-get install -y docker.io docker-compose-v2 linux-modules-extra-$(uname -r) nodejs npm adb
modprobe binder_linux devices="binder,hwbinder,vndbinder" || echo "Perlu kernel dgn binder"
docker pull redroid/redroid:13.0.0-latest
docker compose up -d
cd ../server && npm install
echo "Isi server/.env (salin dari .env.example), lalu: set -a; . ./.env; set +a; npm start"
