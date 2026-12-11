# KZEO DTRZ Studio — Android Asset Bundle Manager

Aplikasi Android native (Kotlin + Jetpack Compose) untuk **membuka, melihat (preview), mengekstrak, mengedit, dan mengganti isi file asset bundle format `DTRZ` (`.dz`)** milik Marmalade SDK / *Shadow Fight 2*.

## Fitur Utama
1. **Parser Biner `DTRZ` Lengkap**:
   - Membaca header `DTRZ` (File Count, Directory Count, Version).
   - Merekonstruksi pohon direktori (`assets/1536/...`, `assets/768/...`, `assets/models/...`, `assets/sounds/...`, dll.).
   - Mendekompresi chunk **Zlib (`0x78 0xDA` / `0x78 0x9C`)**, **Gzip (`0x1F 0x8B`)**, maupun **Raw Store**.
2. **Preview Multi-Format Langsung di Android**:
   - **Gambar (`.png`, `.jpg`)**: Preview resolusi penuh + detail dimensi piksel.
   - **XML & Plist (`.xml`, `.plist`)**: Editor teks langsung di dalam aplikasi (bisa edit statistik/konfigurasi lalu simpan tanpa keluar aplikasi).
   - **Audio (`.mp3`, `.wav`)**: Pemutar audio bawaan untuk cek BGM & SFX.
   - **Model & Binary (`.atf`, dll.)**: Hex & ASCII inspector.
3. **Replace & Repack Otomatis (`.dz` Builder)**:
   - Ganti file apa saja dengan file dari penyimpanan HP.
   - Otomatis melakukan kompresi ulang **Zlib (`0x78 0xDA`)** dan menghitung ulang seluruh `offset` dan `size` pada tabel chunk.

## Cara Build APK Tanpa PC (via GitHub Actions)
1. Buat repository baru di GitHub dan import/upload seluruh isi ZIP ini.
2. Buka tab **Actions** di repository GitHub Anda.
3. Jalankan workflow **Build Android APK (KZEO DTRZ Manager)** (atau otomatis berjalan saat `push`).
4. Setelah selesai (sekitar 2–3 menit), unduh file **`KZEO-DTRZ-Manager-debug`** di bagian **Artifacts**, ekstrak `.apk`-nya, dan instal di HP Android Anda.

## Cara Build Lokal di Termux (Android)
```bash
pkg install openjdk-17 gradle
gradle assembleDebug --no-daemon
```
Hasil APK berada di: `app/build/outputs/apk/debug/app-debug.apk`.
