# NadaTube

Pemutar YouTube **audio-only**, bebas iklan, kualitas tinggi — untuk Android 8.0+ (API 26–34).

## Fitur

- **Audio stream extractor** — klien InnerTube minimal (`ANDROID_VR` untuk stream, `WEB_REMIX`/YouTube Music untuk metadata). Hanya stream audio yang diambil (Opus 160 kbps/48 kHz atau AAC), sehingga tidak ada byte video maupun iklan video yang diunduh (~94% lebih hemat dibanding 720p).
- **SponsorBlock** — otomatis melewati sponsor, intro, outro, promosi diri, ajakan subscribe, dan bagian non-musik; segmen ditandai pada seekbar.
- **Pencarian** lagu, artis, album, dan playlist publik; tempel/bagikan link YouTube untuk langsung memutar.
- **Pemutaran latar** dengan Media3 `MediaLibraryService`: notifikasi MediaStyle, kontrol lockscreen, tombol headset/Bluetooth.
- **Android Auto** — telusuri Baru Diputar, Playlist Kamu, dan Koleksi dari layar mobil, atau cari lagu (teks/suara). Pemutaran memakai jalur stream yang sama dengan aplikasi (SponsorBlock, kualitas audio, cache, unduhan). Karena APK dipasang dari luar Play Store, aktifkan Android Auto → Pengaturan pengembang → **Sumber tidak dikenal**.
- **Equalizer 10-band** (DynamicsProcessing + limiter, fallback Equalizer di API 26–27), bass boost, **normalisasi volume** berbasis data loudness YouTube.
- Shuffle, repeat, kecepatan 0.5×–2.0×, **sleep timer** dengan fade-out, lirik tersinkron (LRCLIB), visualizer dari PCM asli (tanpa izin mikrofon).
- **Offline** — cache audio otomatis terenkripsi AES (chunked, LRU 512 MB); unduhan `.m4a` dengan tag iTunes/MP4 (judul, artis, album, cover art) atau `.webm` (Opus).
- **Riwayat "Baru Diputar"** — setiap lagu yang diputar tercatat otomatis (satu entri per lagu, naik ke atas saat diputar ulang), bisa dihapus dengan konfirmasi.
- **Playlist** — buat, ganti nama, hapus; tambah lagu dari menu lagu (tekan lama atau ⋮) di Cari, Baru Diputar, maupun pemutar; putar semua / acak; cover kolase.
- **Room DB** — playlist lokal, favorit, riwayat, status unduhan (skema v2 dengan migrasi dari v1).
- **Pembaruan otomatis** — saat aplikasi dibuka, NadaTube mengecek `nadatube-version.json` di server pemilik; bila ada versi lebih baru muncul dialog "Pembaruan tersedia" (sekali per sesi) yang membuka APK di browser. Cek manual lewat ⚙ Pengaturan → **Cek pembaruan**. Langkah rilis: [`server/README-DEPLOY.md`](server/README-DEPLOY.md).

## Arsitektur

```
extractor/    InnerTubeClient, InnerTubeParser (murni, teruji), AudioStreamSelector, StreamResolver, YouTubeUrlParser
sponsorblock/ SponsorBlockClient, SponsorSkipLogic
lyrics/       LyricsClient (LRCLIB), LrcParser, TitleCleaner
playback/     PlaybackService (ExoPlayer + MediaLibrarySession), AutoBrowseTree (Android Auto), ArtworkProvider,
              PlayerConnection (MediaController),
              AudioEffectsController, EqualizerPresets/LoudnessNormalizer, VisualizerSink, SleepTimer
data/         Room (tracks, history, playlists, downloads), LibraryRepository, SettingsStore
download/     DownloadWorker (WorkManager, unduhan chunked), Mp4TagWriter, OfflineModels
ui/           Compose Material 3: Beranda, Cari, Koleksi Kamu, Baru Diputar, Pemutar, detail Playlist/Album
```

## Build & test

```bash
./gradlew testDebugUnitTest      # unit test (fixture respons InnerTube asli)
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
NADATUBE_LIVE=1 ./gradlew testDebugUnitTest --tests '*LiveSmokeTest*'   # uji ke layanan asli
```

Catatan: YouTube kadang meminta verifikasi "bukan bot" untuk sebagian lagu bila diakses dari IP datacenter (CI/server). Di jaringan seluler/rumah hal ini jarang terjadi.

## Tampilan

Gaya **Spotify** secara default: latar `#121212`, kartu `#181818`/`#232323`, aksen hijau `#1DB954`. Navigasi bawah **Beranda · Cari · Koleksi Kamu** dengan mini player melayang di atasnya. Tema **Terang** dan **Ikuti Sistem** tetap tersedia lewat ikon di header Beranda; pilihan tersimpan.

| Beranda | Cari | Hasil cari | Pemutar | Tambah ke playlist |
|---|---|---|---|---|
| ![](docs/screenshots/1_home.png) | ![](docs/screenshots/2_search_browse.png) | ![](docs/screenshots/2_search.png) | ![](docs/screenshots/3_player.png) | ![](docs/screenshots/3_add_to_playlist.png) |

| Koleksi Kamu | Detail playlist | Baru Diputar | Hapus riwayat | Tema |
|---|---|---|---|---|
| ![](docs/screenshots/5_library.png) | ![](docs/screenshots/6_playlist.png) | ![](docs/screenshots/7_history.png) | ![](docs/screenshots/7_history_clear_confirm.png) | ![](docs/screenshots/8_theme_picker_light.png) |

| Pengaturan | Pembaruan tersedia |
|---|---|
| ![](docs/screenshots/9_settings.png) | ![](docs/screenshots/10_update_dialog.png) |

Dirender dari layar asli dengan data YouTube live via Robolectric: `NADATUBE_SCREENSHOTS=1 ./gradlew testDebugUnitTest --tests '*ScreenRenderTest*'`
