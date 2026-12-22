# MixMetronome (Android Native — Mix dengan YouTube & Background Ready)

Aplikasi metronome native Android (Java 17 + `AudioTrack` + `ForegroundService`) yang dirancang khusus agar:
- **Berjalan mulus di latar belakang** (saat buka YouTube, swipe dari recents, maupun layar mati).
- **Tidak mem-pause atau mengecilkan suara YouTube** (tidak pernah memanggil `requestAudioFocus()`).
- **Volume independen (0% – 100% + Boost)** terpisah dari volume media HP, bisa diatur di dalam aplikasi maupun langsung lewat 4 tombol notifikasi (**`Vol -`**, **`Jeda/Lanjut`**, **`Vol +`**, **`Stop`**) saat YouTube sedang terbuka.
- **Akurasi tempo sample-accurate (44.1 kHz PCM streaming)** tanpa jitter maupun delay browser.
- **Zero external dependencies** (APK ringan, build cepat di GitHub Actions).

## Cara Build APK di GitHub Actions (Tanpa Android Studio)

1. Ekstrak folder `MixMetronome/`, lalu upload **seluruh isinya** ke repository GitHub baru (pastikan `.github/workflows/build-apk.yml` berada di root repository).
2. Push ke branch `main` (atau buka tab **Actions** → pilih **Build MixMetronome APK** → **Run workflow**).
3. Tunggu ±1–2 menit sampai build selesai hijau.
4. Buka run tersebut → bagian **Artifacts** → download **`MixMetronome-Pixel7a-APK`** → ekstrak dan install `app-debug.apk` di HP Android (Pixel 7a).

## Tips Penggunaan dengan YouTube (Android 13–17 / Pixel 7a)

1. Saat pertama kali dibuka, tekan tombol kuning **Izinkan Notifikasi Kontrol** agar panel notifikasi dengan tombol `Vol -`, `Jeda/Lanjut`, `Vol +`, dan `Stop` selalu tampil.
2. Jika metronome pernah dihentikan sistem saat layar mati lama, tekan **Atur Baterai: Tanpa Batas** → pilih **App battery usage** → aktifkan **Unrestricted** (Tanpa Batas).
3. Tekan **MULAI**, lalu langsung buka **YouTube** — keduanya jalan bersamaan!
4. Tombol volume fisik HP mengatur volume gabungan (YouTube + Metronome), sedangkan slider **Volume Metronome** atau tombol **`Vol -`/`Vol +`** di notifikasi mengatur keseimbangan metronome secara terpisah.
5. Jika suara YouTube keras, aktifkan switch **Boost di Atas YouTube** dan pilih suara **Click** atau **Wood**.
