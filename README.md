# HAR-Droid: pengujian lapangan 1D CNN pada UCI HAR

Repo ini berisi kode pelatihan, empat model hasil kuantisasi, gambar dan tabel
keluaran, serta aplikasi Android untuk tugas klasifikasi aktivitas manusia
(Human Activity Recognition) dengan 1D CNN pada dataset UCI HAR.

- `training/`: kode pelatihan dan kuantisasi (notebook dan skrip Python).
- `models/`: empat model `.tflite` hasil training, dipakai sebagai sumber tunggal.
- `figures/` dan `results/`: gambar dan tabel keluaran training.
- `docs/`: hasil training/kuantisasi dan panduan pengujian di HP.
- `android/`: aplikasi Android pengujian lapangan (Kotlin, Jetpack Compose).

Aplikasi memuat keempat model, menjalankan satu model per sesi, memakai
protokol uji tetap (jumlah jendela per sesi sama untuk semua model), mencatat
akurasi mentah dan terhaluskan, lalu mengekspor CSV. Kalimat kunci: **angka di
laporan tugas harus berasal dari eksekusi kelompok sendiri**, dan penggunaan
bantuan AI wajib dinyatakan pada laporan.

## Struktur repo

```text
.
├── README.md                      # pintu masuk (berkas ini)
├── SHA256SUMS.txt                 # checksum empat model
├── android/                       # proyek Android (Gradle)
│   ├── app/src/main/assets/       # salinan 4 model untuk APK
│   ├── app/src/main/java/dev/s1tiuhn/hartest/
│   ├── app/src/test/java/dev/s1tiuhn/hartest/
│   ├── build.gradle.kts
│   ├── settings.gradle.kts
│   ├── gradle.properties
│   ├── gradle/, gradlew, gradlew.bat
│   └── .gitignore
├── training/
│   ├── README.md
│   ├── requirements.txt
│   └── notebooks/
│       ├── uas_1dcnn_uci_har.ipynb
│       └── uas_1dcnn_uci_har.py
├── models/
│   ├── conv1d_float32.tflite
│   ├── ucihar_separable_float32.tflite
│   ├── ucihar_separable_int8x8.tflite
│   ├── ucihar_separable_int16x8.tflite
│   └── normalisasi_hp.json
├── figures/                       # gambar1..gambar7 untuk laporan
├── results/                       # tabel CSV + catatan konversi
├── docs/
│   ├── HASIL_TRAINING_DAN_KUANTISASI.md
│   └── PANDUAN_PENGUJIAN_HP.md
├── laporan/                       # tempat laporan akhir (kosong)
└── presentasi/                    # tempat bahan presentasi (kosong)
```

`models/` di akar adalah sumber model; `android/app/src/main/assets/` hanya
salinan untuk APK dan isinya identik (SHA-256 sama untuk keempat berkas,
diperiksa oleh `ModelAssetTest`).

## Empat model

| Nama di UI | Berkas | Ukuran | Input | Output |
|---|---|---|---|---|
| Conv1D float32 | `conv1d_float32.tflite` | 151,8 KB | float32 `[1,128,6]` | float32 `[1,6]` |
| Separable float32 | `ucihar_separable_float32.tflite` | 53,9 KB | float32 `[1,128,6]` | float32 `[1,6]` |
| Separable 8x8 | `ucihar_separable_int8x8.tflite` | 28,9 KB | INT8 `[1,128,6]`, skala `0,07784896`, zp `-23` | INT8 `[1,6]`, skala `0,00390625`, zp `-128` |
| Separable 16x8 | `ucihar_separable_int16x8.tflite` | 33,3 KB | INT16 `[1,128,6]`, skala `0,00030528`, zp `0` | INT16 `[1,6]`, skala `3,0517578e-05`, zp `0` |

Urutan label: `0 Berjalan, 1 Naik tangga, 2 Turun tangga, 3 Duduk, 4 Berdiri,
5 Berbaring`.

## Menjalankan training (opsional)

Training tidak perlu diulang untuk memakai aplikasi; model sudah tersedia di
`models/`. Bila ingin mereproduksi:

```bash
cd training
python -m venv .venv && . .venv/bin/activate
pip install -r requirements.txt
jupyter notebook notebooks/uas_1dcnn_uci_har.ipynb     # atau:
python notebooks/uas_1dcnn_uci_har.py
```

Notebook mengunduh dataset UCI HAR sendiri ke `training/data/` (tidak ikut
Git), lalu menulis model ke `models/`, gambar ke `figures/`, dan tabel ke
`results/`. Rincian: [`training/README.md`](training/README.md).

## Build APK

```bash
cd android
./gradlew testDebugUnitTest assembleDebug
```

Hasil: `android/app/build/outputs/apk/debug/app-debug.apk`.

Untuk APK rilis bertanda tangan, buat `android/keystore.properties` (tidak ikut
Git) berisi `storeFile`, `storePassword`, `keyAlias`, `keyPassword`, lalu:

```bash
cd android
./gradlew assembleRelease
# android/app/build/outputs/apk/release/app-release.apk
```

Pasang di HP (USB debugging aktif):

```bash
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

Kebutuhan: JDK 17, Android SDK 36, Gradle wrapper 8.14.5 (sudah disertakan).
Dependensi utama: Kotlin 2.4.0, AGP 8.13.2, Jetpack Compose (BOM 2025.12.01),
Material 3, `com.google.ai.edge.litert:litert:2.4.1` (CPU saja, tanpa GPU
delegate/NNAPI), JUnit 4.13.2 untuk unit test JVM. minSdk 24, targetSdk 36.
Aplikasi tidak meminta izin runtime.

## Protokol uji singkat

1. Pasang HP di pinggang, bagian atas HP menghadap kiri, layar menghadap keluar.
2. Pilih model, aktivitas sebenarnya, dan target jendela (chip 10/20/30/50 atau
   angka custom 1 sampai 500; bawaan 20 = ±26,88 detik).
3. Tekan **Mulai**; ada hitung mundur 5 detik, lalu perekaman berjalan dan
   **berhenti otomatis tepat pada target**.
4. Ulangi untuk keempat model dengan target yang sama, lalu cek daftar periksa
   4 model x 6 aktivitas di tab Ringkasan.
5. Ekspor CSV dari tab Ringkasan.

Panduan lengkap (orientasi, target `acc`, urutan uji adil, kolom CSV):
[`docs/PANDUAN_PENGUJIAN_HP.md`](docs/PANDUAN_PENGUJIAN_HP.md).

## Dokumen

- [`training/README.md`](training/README.md): metode, dataset, keluaran.
- [`docs/HASIL_TRAINING_DAN_KUANTISASI.md`](docs/HASIL_TRAINING_DAN_KUANTISASI.md):
  tabel empat model, temuan kuantisasi, keterbatasan.
- [`docs/PANDUAN_PENGUJIAN_HP.md`](docs/PANDUAN_PENGUJIAN_HP.md): protokol uji
  tetap dan cara ekspor CSV.

## Catatan integritas

- Model dan praproses tidak boleh diubah: 50 Hz, jendela 128, geser 64, kanal
  `acc_x, acc_y, acc_z, gyro_x, gyro_y, gyro_z`, normalisasi mean/std data
  latih, serta skala/zero point dari interpreter.
- Angka pada laporan harus berasal dari eksekusi kelompok sendiri.
- Penggunaan bantuan AI dinyatakan pada laporan.
- Jangan mengklaim akurasi lapangan dari sesi HP diam di meja.
