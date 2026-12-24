# Deploy pembaruan NadaTube ke server Oracle

Aplikasi NadaTube (mulai 1.3.0) mengecek pembaruan dari:

- Manifest: `https://168.110.216.189.sslip.io/unduh/nadatube-version.json` → file server `/var/www/unduh/nadatube-version.json`
- APK: `https://168.110.216.189.sslip.io/unduh/NadaTube.apk` → file server `/var/www/unduh/NadaTube.apk`

Aplikasi hanya menampilkan dialog "Pembaruan tersedia" bila `versionCode` di manifest **lebih besar** dari
`versionCode` aplikasi yang terpasang. Mulai 1.6.1, tombol "Unduh & pasang" mengunduh APK di dalam aplikasi
(ke cache internal, bukan folder Download), memeriksa bahwa file itu paket NadaTube dengan `versionCode` sama
dengan manifest, lalu membuka pemasang Android. Browser hanya dipakai bila pengguna memilih "Unduh lewat browser".

## ⚠️ Urutan itu penting

**Upload APK dulu, manifest JSON paling terakhir.**

Begitu manifest baru terpasang, setiap pengguna yang membuka aplikasi langsung diarahkan ke URL APK.
Kalau manifest diunggah lebih dulu, pengguna bisa mengunduh APK lama (lalu gagal "memperbarui" karena
versinya sama) atau mendapat 404 / file setengah jadi selama APK masih diunggah.

## Langkah

1. **Naikkan versi** di `app/build.gradle.kts` (`versionCode` wajib naik, `versionName` menyesuaikan).
2. **Ambil APK dari CI** (artifact `nadatube-debug-apk` atau lampiran GitHub Release tag `v*`). CI selalu
   menandatanganinya dengan **kunci rilis tetap** dari secret `NADATUBE_KEYSTORE_*`, dan langkah
   "Verify APK signing certificate" mencetak SHA-256 sertifikatnya. Jangan upload APK hasil build lokal:
   tanpa secret itu Gradle memakai kunci debug, dan Android menolak memasangnya di atas versi resmi
   ("Aplikasi tidak terpasang" / paket bentrok). Cek sertifikat sebelum upload:

   ```bash
   apksigner verify --print-certs NadaTube.apk | grep 'SHA-256'
   ```
3. **Cek versi APK** sebelum upload (harus sama dengan yang akan ditulis di manifest):

   ```bash
   aapt dump badging NadaTube.apk | grep versionCode
   ```

4. **Upload APK** (ke nama sementara, lalu `mv` supaya pengguna tidak pernah mengunduh file setengah jadi):

   ```bash
   scp NadaTube.apk <user>@168.110.216.189:/tmp/NadaTube.apk
   ssh <user>@168.110.216.189 'sudo mv /tmp/NadaTube.apk /var/www/unduh/NadaTube.apk && sudo chmod 644 /var/www/unduh/NadaTube.apk'
   ```

5. **Pastikan APK sudah bisa diunduh** (HTTP 200, ukuran sesuai):

   ```bash
   curl -sI https://168.110.216.189.sslip.io/unduh/NadaTube.apk | grep -iE '^(HTTP|content-length)'
   ```

6. **Edit `server/nadatube-version.json`**: samakan `versionCode`/`versionName` dengan APK, tulis `notes`
   (ringkasan satu-dua kalimat) dan `changelog` (satu butir singkat per perubahan **nyata** di versi itu,
   Bahasa Indonesia). Validasi JSON-nya:

   ```bash
   python3 -m json.tool server/nadatube-version.json
   ```

7. **Upload manifest — paling terakhir**:

   ```bash
   scp server/nadatube-version.json <user>@168.110.216.189:/tmp/nadatube-version.json
   ssh <user>@168.110.216.189 'sudo mv /tmp/nadatube-version.json /var/www/unduh/nadatube-version.json && sudo chmod 644 /var/www/unduh/nadatube-version.json'
   ```

8. **Verifikasi**:

   ```bash
   curl -s https://168.110.216.189.sslip.io/unduh/nadatube-version.json
   ```

   Di HP dengan versi lama: buka NadaTube → dialog "Pembaruan tersedia" muncul, atau buka
   Pengaturan (ikon ⚙ di Beranda) → **Cek pembaruan**.

## Format manifest

```json
{
  "versionCode": 11,
  "versionName": "1.6.1",
  "url": "https://168.110.216.189.sslip.io/unduh/NadaTube.apk",
  "notes": "Ringkasan rilis satu-dua kalimat",
  "changelog": ["Perubahan pertama", "Perubahan kedua"]
}
```

- `versionCode` (wajib, bilangan bulat > 0) dan `url` (wajib, `https://`) — manifest tanpa keduanya diabaikan.
- `changelog` (opsional) tampil sebagai daftar butir di dialog. Manifest tanpa `changelog` tetap jalan; dialog
  hanya menampilkan `notes`.
- Field lain yang tidak dikenal diabaikan aplikasi.
- Jika manifest tidak ada, tidak valid, atau server mati, aplikasi diam saja saat dibuka (cek manual akan
  menampilkan pesan gagal).

## Membatalkan rilis

Kembalikan manifest ke `versionCode` yang lama (atau hapus file manifest). Pengguna yang sudah memasang versi
baru tidak terpengaruh; pengguna lain tidak lagi ditawari pembaruan.
