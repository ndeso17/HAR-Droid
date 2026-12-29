# HAR Field Test

Aplikasi Android untuk pengujian lapangan empat model klasifikasi aktivitas
UCI HAR (1D CNN) dari data akselerometer + giroskop. Satu sesi pengujian
memakai tepat satu model.

Model yang ikut di paket aplikasi:

| Nama di UI | Berkas | Ukuran | Input | Output |
|---|---|---|---|---|
| Conv1D float32 | `conv1d_float32.tflite` | 155.480 B | float32 `[1,128,6]` | float32 `[1,6]` |
| Separable float32 | `ucihar_separable_float32.tflite` | 55.144 B | float32 `[1,128,6]` | float32 `[1,6]` |
| Separable 8x8 | `ucihar_separable_int8x8.tflite` | 29.552 B | INT8 `[1,128,6]`, skala `0.07784896343946457`, zp `-23` | INT8 `[1,6]`, skala `0.00390625`, zp `-128` |
| Separable 16x8 | `ucihar_separable_int16x8.tflite` | 34.120 B | INT16 `[1,128,6]`, skala `0.0003052770043723285`, zp `0` | INT16 `[1,6]`, skala `0.000030517578125`, zp `0` |

Urutan label (tidak boleh ditukar): `0 Berjalan, 1 Naik tangga, 2 Turun
tangga, 3 Duduk, 4 Berdiri, 5 Berbaring`.

## Struktur proyek

```text
.
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── assets/                  # 4 berkas .tflite (ikut repo)
│       │   ├── java/com/example/hartest/
│       │   │   ├── MainActivity.kt       # activity, share CSV, keep-screen-on
│       │   │   ├── AppUi.kt              # layar Compose
│       │   │   ├── HarController.kt      # sesi, sensor, threading, state
│       │   │   ├── Preprocess.kt         # 50 Hz, normalisasi, label
│       │   │   ├── SensorResampler.kt    # interpolasi berbasis timestamp
│       │   │   ├── WindowBuffer.kt       # jendela 128, geser 64
│       │   │   ├── Quant.kt              # kuantisasi/dekuantisasi
│       │   │   ├── ModelSpec.kt          # metadata + ekspektasi tiap model
│       │   │   ├── Orientation.kt        # ambang status orientasi HP
│       │   │   ├── ModelRunner.kt        # runner float32/INT8/INT16
│       │   │   └── Session.kt            # penghalusan, hitungan sesi, CSV
│       │   └── res/                      # tema, string, file_paths
│       └── test/java/com/example/hartest/ # 34 unit test JVM
├── models/                               # berkas model sumber + SHA256SUMS.txt
├── gradle/ + gradlew                     # wrapper Gradle 8.14.5
└── README.md
```

## Dependensi

- Kotlin 2.4.0 (wajib: metadata `litert-api:2.4.1` dibuat dengan Kotlin 2.4;
  Kotlin 2.2 gagal compile dengan pesan "incompatible version of Kotlin").
- AGP 8.13.2, Gradle 8.14.5, compileSdk/targetSdk 36, minSdk 24.
- Jetpack Compose (BOM 2025.12.01), `activity-compose`, `core-ktx`.
- `com.google.ai.edge.litert:litert:2.4.1` saja (tanpa `org.tensorflow:tensorflow-lite`,
  tanpa GPU delegate, tanpa NNAPI). API `org.tensorflow.lite.Interpreter` dipakai.
- Tidak ada izin runtime. Izin bawaan LiteRT (`FOREGROUND_SERVICE`,
  `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`) dibuang lewat
  `tools:node="remove"` di manifest karena aplikasi memuat model dari assets.

## Build

Prasyarat: JDK 17+ (diuji JDK 21) dan Android SDK 36 + build-tools 36.
Arahkan SDK lewat `ANDROID_HOME` atau `local.properties` (`sdk.dir=...`).

```bash
./gradlew testDebugUnitTest assembleDebug
```

Hasil:

- APK debug: `app/build/outputs/apk/debug/app-debug.apk`
- Laporan test: `app/build/reports/tests/testDebugUnitTest/index.html`

Memasang di HP:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Berkas `.tflite` di assets sudah ada di repo dan dijamin tidak dikompresi
(`androidResources { noCompress += "tflite" }`), lalu dimuat dengan memory
mapping (`AssetFileDescriptor` + `FileChannel.map`). Untuk mengganti model,
salin berkas baru ke `app/src/main/assets/` dengan nama yang sama.

## Spesifikasi sinyal (sama untuk keempat model)

- `Sensor.TYPE_ACCELEROMETER` (total, termasuk gravitasi) dan
  `Sensor.TYPE_GYROSCOPE`, didaftarkan dengan jeda 20.000 mikrodetik.
  Tidak memakai `TYPE_LINEAR_ACCELERATION`.
- Timestamp `event.timestamp` (nanodetik) tiap sensor diinterpolasi linear ke
  kisi seragam 50 Hz. Pemasangan acc–giro memakai waktu, bukan urutan callback.
- Jendela 128 sampel (2,56 s), geser 64 sampel.
- Kanal per sampel: `[acc_x, acc_y, acc_z, gyro_x, gyro_y, gyro_z]`,
  acc dalam g (`m/s^2 / 9.80665`), giro dalam rad/s apa adanya.
- Normalisasi per kanal `(x - mean) / std` dengan statistik data latih.
- Model float32: nilai normal masuk sebagai float32 (3.072 byte).
- Model 8x8: `q = clamp(round(v / skala) + zp, -128, 127)` (768 byte), output
  didekuantisasi `(q - zp) * skala`.
- Model 16x8: `q = clamp(round(v / skala) + zp, -32768, 32767)` (1.536 byte),
  output didekuantisasi sama.
- Skala dan zero point dibaca dari tensor interpreter saat runtime, dicatat di
  logcat tag `ModelRunner`, lalu dicocokkan dengan spesifikasi. Bila bentuk,
  tipe, skala, atau zero point meleset, model ditolak dan pesan galat tampil di
  layar.

## Tampilan

Satu layar Compose Material 3 dengan `Scaffold`: `TopAppBar` "HAR Field Test" di
atas (konten tidak masuk area status bar) dan bar aksi tetap di bawah (tidak
masuk area navigation bar). Isi layar, dari atas ke bawah:

1. **Model** — grid 2×2 berisi nama model dan ukuran satu desimal
   (`151,8 KB`, `53,9 KB`, `28,9 KB`, `33,3 KB`). Kartu terpilih diberi border
   dan label "Aktif"; kartu terkunci (redup) selama sesi berjalan.
2. **Aktivitas sebenarnya** — chip 6 label, terkunci selama sesi berjalan.
3. **Prediksi** — kartu menonjol: prediksi terhaluskan 40 sp, prediksi mentah
   jendela terakhir, dan status pengumpulan/berjalan.
4. **Probabilitas terhaluskan** — 6 batang dengan kolom persen lebar tetap rata
   kanan, jadi nilai `100%` tidak terpotong.
5. **Orientasi HP** — status berwarna (hijau/kuning/merah/netral), nilai `acc`
   rata-rata, target Berdiri dari data latih, dan petunjuk pemasangan.
6. **Sesi berjalan** — model + aktivitas, jumlah jendela, benar mentah, benar
   terhaluskan, latensi terakhir, laju sampling, jumlah baris catatan.
7. **Ringkasan perbandingan** — satu kartu per model, tiap aktivitas satu baris
   (jendela, benar mentah, benar terhaluskan, latensi rata-rata), urut sesuai
   urutan model pada spesifikasi.

Bar bawah memuat **Mulai**/**Berhenti** (target sentuh 52 dp) serta **Reset
sesi**, **Ekspor CSV**, **Reset ringkasan**. Tiga `@Preview` Compose
(`PreviewIdle`, `PreviewRunning`, `PreviewSummary`) memungkinkan pemeriksaan
tampilan di Android Studio tanpa sensor.

## Orientasi HP

HP di pinggang, bagian atas HP menghadap kiri, layar menghadap keluar. Untuk
aktivitas tegak, `acc_x` harus mendekati **+1 g**.

Kartu "Orientasi HP" menampilkan `acc_x/acc_y/acc_z` rata-rata jendela terakhir,
target Berdiri dari data latih (`x +1,00 g, y -0,16 g, z -0,03 g`), dan status
berwarna. Pemeriksaan hanya berlaku untuk aktivitas tegak (Berjalan, Naik
tangga, Turun tangga, Berdiri) — untuk Duduk dan Berbaring statusnya netral
"Orientasi tidak dicek untuk aktivitas ini":

| Status | Syarat | Teks |
|---|---|---|
| Hijau | `acc_x >= 0,80 g` dan `|acc_z| <= 0,35 g` | Orientasi siap |
| Kuning | `acc_x` 0,60–0,80 g, atau `|acc_z|` 0,35–0,60 g | Orientasi kurang tegak |
| Merah | `acc_x < 0,60 g` (termasuk negatif) | Putar HP, bagian atas menghadap kiri dan layar menghadap keluar |

Syarat memakai `acc_x` bertanda, bukan nilai mutlaknya: HP di meja memberi
`acc_x` = -0,65…-0,79 g dan memang harus berstatus merah untuk aktivitas tegak.
Ambang dan perilaku ini dikunci oleh `OrientationTest`.

## Cara melakukan sesi pengujian

1. Pilih model (4 pilihan, ukuran berkas ditampilkan).
2. Pilih aktivitas sebenarnya.
3. Tekan **Mulai**. Status berubah "Mengumpulkan n/128 sampel", lalu
   "Berjalan, jendela ke-N".
4. Tekan **Berhenti**. Pemilih model dan aktivitas terkunci selama sesi
   berjalan; mengganti model/aktivitas hanya bisa setelah berhenti.
5. Ganti model, ulangi aktivitas yang sama. Catatan sesi model sebelumnya tetap
   tersimpan; ringkasan perbandingan bertambah.
6. **Reset sesi** mengosongkan hitungan sesi berjalan (buffer sensor, riwayat
   penghalusan, jumlah jendela) tanpa menghapus ringkasan. Bisa ditekan saat sesi
   berjalan: resampler dibuat baru, listener sensor tetap terdaftar, jadi sesi
   lanjut dari 0/128 dan tetap menghasilkan jendela (`PipelineStateTest`).
7. **Reset ringkasan** meminta konfirmasi lalu menghapus seluruh catatan sesi.

Mengganti model menutup interpreter lama, mengosongkan buffer sensor, riwayat
penghalusan, dan hitungan sesi, lalu memuat model baru saat Mulai ditekan.

## Ekspor CSV

Tombol **Ekspor CSV** menulis berkas ke cache aplikasi
(`cacheDir/exports/har_<waktu>.csv`) lalu membuka pemilih aplikasi berbagi
(`FileProvider`, tanpa izin penyimpanan). Kolom:

```text
waktu, model, berkas_model, aktivitas_sebenarnya, prediksi_mentah,
prediksi_terhaluskan, p_mentah_berjalan..p_mentah_berbaring (6 kolom),
p_terhaluskan_berjalan..p_terhaluskan_berbaring (6 kolom), latensi_ms,
acc_x_g, acc_y_g, acc_z_g      → total 22 kolom
```

Probabilitas mentah (keluaran interpreter untuk jendela terakhir) dan
probabilitas terhaluskan (rata-rata 5 jendela) disimpan terpisah, jadi hasil per
jendela bisa dianalisis ulang tanpa perlu menjalankan ulang sesi.

Simpan/unggah berkas lewat aplikasi tujuan (Drive, email, chat) karena direktori
cache bisa dibersihkan sistem.

## Urutan pengujian yang adil

Aktivitas, posisi HP, orientasi HP, dan durasi harus sama untuk semua model;
hanya model yang diganti. Contoh untuk durasi 30 detik:

| Putaran | Aktivitas | Model |
|---|---|---|
| 1 | Berdiri | Conv1D float32, Separable float32, Separable 8x8, Separable 16x8 |
| 2 | Berjalan | keempat model |
| 3 | Duduk | keempat model |
| 4 | Berbaring | keempat model |
| 5 | Naik tangga | keempat model |
| 6 | Turun tangga | keempat model |

Lakukan satu sesi per pasangan model+aktivitas, berhenti di antara sesi, dan
jangan mengganti posisi/orientasi HP di tengah rangkaian. Ringkasan
perbandingan berisi jumlah jendela, jendela benar mentah, jendela benar
terhaluskan, persentase keduanya, rata-rata latensi, dan ukuran berkas per
pasangan model+aktivitas, diurutkan mengikuti urutan model pada spesifikasi
(Conv1D float32, Separable float32, Separable 8x8, Separable 16x8).

## Pengujian yang sudah dilakukan

1. `./gradlew testDebugUnitTest assembleDebug` → **BUILD SUCCESSFUL**, 34 unit
   test lulus:
   - `PreprocessTest` (5): konversi m/s²→g, normalisasi per kanal, validasi
     ukuran, argmax.
   - `QuantTest` (8): pembulatan, kuantisasi INT8/INT16 termasuk clamp,
     dekuantisasi output, bolak-balik dalam satu langkah kuantisasi.
   - `WindowBufferTest` (4): jendela pertama di 128 sampel, berikutnya tiap 64,
     isi jendela, reset.
   - `SensorResamplerTest` (2): kisi 50 Hz dengan interpolasi linear, pemasangan
     acc–giro berdasarkan timestamp walau callback tidak berurutan.
   - `SessionTest` (5): penghalusan rata-rata 5 jendela, hitungan benar/salah,
     ringkasan per model+aktivitas, CSV lengkap, dan state sesi baru yang bersih
     setelah ganti model (tanpa kehilangan catatan lama).
   - `ModelAssetTest` (3): keempat berkas ada, ukuran + SHA-256 persis seperti
     spesifikasi, label/parameter jendela, dan tabel skala/zero point.
2. Pemeriksaan tensor keempat model dengan `ai-edge-litert` (Python, di luar
   aplikasi) mengonfirmasi tipe, bentuk, skala, dan zero point:
   `float32 [1,128,6]→[1,6]`, `float32 [1,128,6]→[1,6]`,
   `int8 [1,128,6] (0.07784896343946457, -23) → int8 [1,6] (0.00390625, -128)`,
   `int16 [1,128,6] (0.0003052770043723285, 0) → int16 [1,6] (3.0517578125e-05, 0)`.
   Di perangkat, pemeriksaan yang sama dilakukan `ModelRunner` saat model dimuat
   dan dicetak ke logcat tag `ModelRunner`.
3. APK debug diperiksa: `assets/*.tflite` tersimpan `Stored` (tidak
   terkompresi), library `libLiteRt.so` + `liblitert_jni.so` ada untuk
   arm64-v8a/armeabi-v7a/x86/x86_64, dan hanya ada satu `uses-permission`
   (izin internal `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`).

### Hasil uji di perangkat fisik

Perangkat: **motorola moto g57 power** (`mumba`), Android 16, arm64-v8a.
APK dipasang dengan `adb install -r` (sukses). Emulator tidak dipakai.

- Keempat model dimuat dari assets dengan mmap dan lolos verifikasi tensor
  (logcat tag `ModelRunner`):
  - `Conv1D float32`: FLOAT32 `[1,128,6]` 3072 B → FLOAT32 `[1,6]` 24 B
  - `Separable float32`: FLOAT32 `[1,128,6]` 3072 B → FLOAT32 `[1,6]` 24 B
  - `Separable 8x8`: INT8 `[1,128,6]` 768 B skala `0.07784896` zp `-23` →
    INT8 `[1,6]` 6 B skala `0.00390625` zp `-128`
  - `Separable 16x8`: INT16 `[1,128,6]` 1536 B skala `3.05277E-4` zp `0` →
    INT16 `[1,6]` 12 B skala `3.0517578E-5` zp `0`
- Sesi nyata berjalan: laju sampling terbaca **acc 50,1 Hz / giro 50,1 Hz**,
  hitungan jendela terus bertambah (satu sesi 67 jendela), probabilitas 6 kelas
  dan prediksi mentah vs terhaluskan tampil.
- Latensi rata-rata per model dari ringkasan aplikasi: Conv1D float32 0,9 ms,
  Separable float32 0,8 ms, Separable 8x8 0,6 ms, Separable 16x8 3,3 ms.
- Indikator orientasi diuji dengan HP sungguhan dalam dua keadaan:
  - HP berbaring (acc `x -0,65 g, y 0,01 g, z 0,76 g`) + ground truth **Berdiri**
    → status **merah** "Putar HP, bagian atas menghadap kiri dan layar
    menghadap keluar", plus catatan bahwa prediksi kemungkinan tidak valid.
  - HP berbaring + ground truth **Berbaring** → status netral "Orientasi tidak
    dicek untuk aktivitas ini" (tidak merah, sesuai syarat).
- **Reset sesi saat sesi berjalan** ditekan: hitungan turun ke 0 jendela lalu
  naik lagi (5 → 35 → 69 jendela pada sesi yang sama), artinya listener sensor
  tetap terpasang dan sesi tidak macet. Baris ringkasan sesi sebelumnya tetap
  utuh.
- Pemilih model/aktivitas terkunci saat sesi berjalan (tombol Mulai nonaktif).
- CSV 204 baris berhasil ditulis ke `cacheDir/exports/` dan tombol Ekspor
  membuka chooser berbagi Android; header **22 kolom** diverifikasi dari berkas
  (`p_mentah_*` dan `p_terhaluskan_*`).
- Dialog konfirmasi "Hapus ringkasan?" muncul dan bisa dibatalkan.

Catatan penting: semua sesi di atas dilakukan dengan HP **diam di meja**, jadi
predominan "Berbaring" dan benar 0/67 untuk ground truth "Berdiri". Angka itu
menguji jalur teknis (sensor → resampling → jendela → inferensi → CSV), **bukan
akurasi lapangan**. Akurasi harus diukur dengan HP dipakai sesuai orientasi
pada tabel urutan pengujian di atas.

## Keterbatasan

- **Akurasi lapangan belum diukur.** Uji di perangkat baru membuktikan jalur
  teknis (model termuat, sensor 50 Hz, inferensi jalan, CSV keluar). Belum ada
  pengujian dengan HP dipakai sesuai orientasi untuk menilai akurasi keempat
  model.
- Hanya diuji pada satu perangkat (moto g57 power, Android 16, arm64-v8a).
  Belum diuji di Android 7–15 (minSdk 24) maupun arsitektur lain.
- Akurasi sesi dihitung dua kali: **benar mentah** (prediksi jendela terakhir)
  dan **benar terhaluskan** (rata-rata 5 jendela). Keduanya tampil di kartu sesi
  dan ringkasan, tidak ada angka "benar" tanpa keterangan dasarnya.
- Celah data sensor lebih dari ±0,5 detik tetap diinterpolasi linear; bagian itu
  bukan data nyata.
- Nilai ternormalisasi yang melebihi rentang kuantisasi di-clamp, sehingga
  sampel ekstrem pada model 8x8/16x8 bisa kehilangan sebagian informasi.
- CSV menyimpan 6 probabilitas mentah dan 6 probabilitas terhaluskan per baris
  (22 kolom total).
- Layar dikunci portrait agar orientasi HP konsisten dengan data latih.
- Latensi diukur hanya di sekitar `interpreter.run`, bukan termasuk praproses.
- Ringkasan hanya ada di memori proses; hilang bila aplikasi dimatikan kecuali
  CSV sudah diekspor.
