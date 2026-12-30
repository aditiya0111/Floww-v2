#!/usr/bin/env bash
set -euo pipefail

PROJECT_ID="gen-lang-client-0589240108"
REGION="asia-southeast1"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

echo "=== Flow Studio Veo Backend Setup (100-User Ready) ==="
echo "Project Firebase: ${PROJECT_ID}"
echo

if ! command -v firebase >/dev/null 2>&1; then
  echo "Firebase CLI belum terpasang."
  echo "Pasang dulu dengan: npm install -g firebase-tools"
  exit 1
fi

if ! command -v npm >/dev/null 2>&1; then
  echo "Node.js / npm belum terpasang. Pasang Node.js LTS terlebih dahulu."
  exit 1
fi

cd "${ROOT_DIR}"

echo "[1/4] Memastikan login Firebase..."
firebase login --reauth || firebase login

echo "[2/4] Menyiapkan dependensi & build Cloud Functions..."
if [ ! -f "functions/.env" ] && [ -f "functions/.env.example" ]; then
  cp functions/.env.example functions/.env
  echo "Dibuat functions/.env dari functions/.env.example (default MAX_GLOBAL_DAILY_VEO_JOBS=10)."
fi
npm --prefix functions install
npm --prefix functions run build

echo
echo "[3/4] Menyimpan GEMINI_API_KEY ke Firebase Secret Manager..."
echo "Ambil API key Paid Tier Anda di: https://aistudio.google.com/apikey"
echo "Pastikan API key dibatasi hanya ke Generative Language API di Google Cloud Console."
firebase functions:secrets:set GEMINI_API_KEY --project "${PROJECT_ID}"

echo
echo "[4/4] Deploy Cloud Functions (generateVeoVideo & veoJobStatus)..."
firebase deploy --only functions --project "${PROJECT_ID}"

echo
echo "=== Selesai! ==="
echo "Salin nilai berikut ke GitHub repository -> Settings -> Secrets and variables -> Actions -> Variables:"
echo "  Nama variabel : VEO_BACKEND_URL"
echo "  Nilai         : https://${REGION}-${PROJECT_ID}.cloudfunctions.net"
echo
echo "Setelah itu, push commit atau jalankan ulang workflow 'Build & Publish Android APK'."
