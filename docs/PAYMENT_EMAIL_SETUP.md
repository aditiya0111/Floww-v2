# Panduan Notifikasi Gmail & Verifikasi Upgrade Otomatis

Saat pengguna mengirim **Konfirmasi Pembayaran** di aplikasi Flow Studio, sistem akan:
1. Menyimpan permintaan berstatus **`PENDING`** ke Firestore (`/payment_requests/{id}`).
2. Otomatis mengirim email ke **Gmail Admin (`bca167430@gmail.com`)** berisi detail transfer dan tombol **Setujui & Upgrade Otomatis** / **Tolak**.
3. Begitu Admin mengklik setuju (dari Gmail atau dari Panel Admin di aplikasi), **`planStatus` pengguna langsung ter-upgrade otomatis secara real-time** dan email konfirmasi dikirim balik ke Gmail pembeli.

## 1. Buat Gmail App Password
1. Buka **Akun Google (`bca167430@gmail.com`) → Keamanan**.
2. Pastikan **Verifikasi 2 Langkah** aktif.
3. Cari **Sandi aplikasi (App passwords)** → buat password baru bernama `Flow Studio`.
4. Simpan 16 karakter sandi aplikasi tersebut (jangan ditaruh di kode / GitHub / APK).

## 2. Simpan Secret ke Firebase Secret Manager
Jalankan dari folder root project:

```bash
cd functions
npm install
cd ..

firebase functions:secrets:set GMAIL_USER --project gen-lang-client-0589240108
firebase functions:secrets:set GMAIL_APP_PASSWORD --project gen-lang-client-0589240108
firebase functions:secrets:set PAYMENT_WEBHOOK_SECRET --project gen-lang-client-0589240108
```
- `GMAIL_USER`: isi `bca167430@gmail.com`
- `GMAIL_APP_PASSWORD`: isi 16 karakter sandi aplikasi Gmail tadi
- `PAYMENT_WEBHOOK_SECRET`: isi string acak panjang (misalnya hasil `openssl rand -hex 32`)

## 3. Deploy Rules & Cloud Functions
```bash
firebase deploy --only firestore:rules,functions --project gen-lang-client-0589240108
```

## 4. Keamanan
- Pengguna **tidak pernah** bisa meng-upgrade paketnya sendiri dari APK (`firestore.rules` memblokir perubahan `planStatus` oleh non-admin).
- Tautan persetujuan di Gmail ditandatangani **HMAC-SHA256**, kedaluwarsa **7 hari**, dan memiliki halaman konfirmasi kedua agar pemindai link email otomatis tidak bisa menyetujui pembayaran secara tidak sengaja.
- Persetujuan dari **Panel Admin** maupun dari **Gmail** memakai transaksi atomik agar tidak bisa terproses ganda.
