# Panduan Mengaktifkan Render Video AI Penuh (Veo) — Siap 100 User

Flow Studio menggunakan arsitektur aman: **API key Gemini/Veo hanya disimpan di server (Firebase Cloud Functions)** dan **tidak pernah dimasukkan ke APK Android atau repository GitHub**.

## 1. Prasyarat & Tier API (Google AI Studio)
- Project Firebase **`gen-lang-client-0589240108`** sudah di-upgrade ke paket **Blaze (Pay-as-you-go)**.
- **Firebase Cloud Storage** sudah diaktifkan di Firebase Console.
- Buat **1 API key khusus produksi** di [Google AI Studio](https://aistudio.google.com/apikey) pada akun **Paid Tier** (Veo tidak tersedia di Free Tier):
  - **Tier 1** (billing aktif / prepay $5): cocok untuk awal peluncuran (`MAX_GLOBAL_DAILY_VEO_JOBS=10`, batas belanja $10 per 10 menit, cap $250/bulan).
  - **Tier 2** (akumulasi pembayaran/spend $100): disarankan jika banyak dari 100 user rutin merender Veo (`MAX_GLOBAL_DAILY_VEO_JOBS` bisa dinaikkan di `functions/.env`).
- **Batasi API key** di Google Cloud Console (*APIs & Services → Credentials → pilih key → API restrictions*) hanya ke **Generative Language API**.
- **Pasang Budget Alert** di Google Cloud Billing (misalnya notifikasi di `$10`, `$25`, dan `$50`).

## 2. Setup Otomatis (Disarankan)
Jalankan satu perintah berikut dari folder root project di komputer Anda:

```bash
bash scripts/setup-veo.sh
```

Script ini akan:
1. Memastikan Anda login ke Firebase CLI.
2. Membuat `functions/.env` dari `functions/.env.example` (jika belum ada) dan membangun TypeScript Cloud Functions.
3. Meminta `GEMINI_API_KEY` langsung ke **Firebase Secret Manager** (tidak tersimpan di kode).
4. Men-deploy fungsi **`generateVeoVideo`** & **`veoJobStatus`** di region `asia-southeast1`.

## 3. Setup Manual (Alternatif)
```bash
cd functions
cp -n .env.example .env
npm install
cd ..

firebase functions:secrets:set GEMINI_API_KEY --project gen-lang-client-0589240108
firebase deploy --only functions --project gen-lang-client-0589240108
```

## 4. Hubungkan ke Build APK GitHub Actions
Di repository GitHub **`aditiya0111/Floww-v2`**:
1. Buka **Settings → Secrets and variables → Actions → Variables** (atau Secrets).
2. Tambahkan variabel bernama **`VEO_BACKEND_URL`** dengan nilai:
   ```
   https://asia-southeast1-gen-lang-client-0589240108.cloudfunctions.net
   ```
3. Push commit atau jalankan ulang workflow **Build & Publish Android APK**.
4. Unduh dan pasang APK terbaru dari rilis `latest-apk`.

## 5. Perlindungan Biaya & Rate Limit untuk 100 User
- **APK bebas API key**: fitur analisa produk, chat AI, dan storyboard berjalan lewat Firebase AI Logic + App Check.
- **Kunci 1 job aktif per user**: mencegah klik ganda yang memicu limit `$10 / 10 menit`.
- **Batas aman harian global** (`MAX_GLOBAL_DAILY_VEO_JOBS`, default `10`/hari untuk Tier 1) agar tagihan tidak melonjak mendadak.
- **Penanganan `429` & refund otomatis**: jika API Veo sedang penuh atau gagal memulai render, kuota user dan counter global otomatis dikembalikan.
- **GRATIS / Tamu tetap gratis**: tetap memakai **Video Demo (.mp4)** di perangkat tanpa biaya server.
