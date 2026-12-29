# Panduan Mengaktifkan Render Video AI Penuh (Veo)

Flow Studio menggunakan arsitektur aman: **API key Gemini/Veo hanya disimpan di server (Firebase Cloud Functions)** dan **tidak pernah dimasukkan ke APK Android**.

## 1. Prasyarat
- Project Firebase **`gen-lang-client-0589240108`** sudah di-upgrade ke paket **Blaze (Pay-as-you-go)**.
- **Firebase Cloud Storage** sudah diaktifkan di Console.
- Anda punya **Gemini API Key** dari Google AI Studio (dengan billing aktif untuk Veo).

## 2. Pasang Secret & Deploy Backend (`functions/`)
Jalankan di komputer Anda (setelah `npm install -g firebase-tools` dan `firebase login`):

```bash
cd functions
npm install
cd ..

# Simpan API key secara aman di Firebase Secret Manager (bukan di kode / APK)
firebase functions:secrets:set GEMINI_API_KEY

# Deploy endpoint generateVeoVideo & veoJobStatus
firebase deploy --only functions
```

Setelah deploy selesai, terminal akan menampilkan URL endpoint seperti:
`https://asia-southeast1-gen-lang-client-0589240108.cloudfunctions.net/generateVeoVideo`

Ambil URL dasarnya (tanpa nama fungsi):
`https://asia-southeast1-gen-lang-client-0589240108.cloudfunctions.net`

## 3. Hubungkan ke Build APK GitHub Actions
Di repository GitHub **`aditiya0111/Floww-v2`**:
1. Buka **Settings → Secrets and variables → Actions → Variables** (atau Secrets).
2. Tambahkan variabel bernama **`VEO_BACKEND_URL`** dengan nilai URL dasar Cloud Functions tadi (wajib diawali `https://`).
3. Push commit atau jalankan ulang workflow **Build & Publish Android APK**.
4. Unduh dan pasang APK terbaru dari rilis `latest-apk`.

## 4. Keamanan & Kontrol Biaya
- Endpoint memverifikasi token **Google Sign-In (Firebase Auth)** di server.
- Hanya akun **Admin** atau pengguna dengan paket **`PREMIUM Veo`** (1 video/hari, 20 video/bulan) yang diizinkan memicu Veo.
- Pengguna **GRATIS / Tamu** tetap dapat menggunakan **Video Demo (.mp4) on-device** secara gratis tanpa memicu biaya server.
- Default model memakai **`veo-3.1-fast-generate-preview`** agar biaya per detik lebih hemat.
