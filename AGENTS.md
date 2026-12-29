# Prompt Final: Aplikasi Android Pengujian Model HAR 1D CNN

Buatkan aplikasi Android untuk pengujian lapangan model klasifikasi
aktivitas 1D CNN, termasuk model yang belum dikuantisasi dan model yang
sudah dikuantisasi. Kerjakan sampai aplikasi berhasil di-build menjadi
APK debug dan siap diinstal di HP Android. Jangan hanya memberi contoh
potongan kode.

## Konteks

Empat model sudah dilatih dari dataset UCI HAR. Tugasmu hanya membuat
aplikasi pengujiannya, bukan melatih ulang dan bukan mengubah model.

Aplikasi harus memuat keempat model agar bisa dibandingkan. Namun saat
satu sesi pengujian berjalan, hanya SATU model yang aktif. Pengujian
dilakukan satu per satu per model: selesai satu sesi, pengguna
menghentikan sesi, mengganti model, lalu mengulangi aktivitas yang sama.

Berkas model ada di folder `models/` bersama prompt ini. Salin keempatnya
ke `app/src/main/assets/` dengan nama persis seperti ini, lalu periksa
ukuran dan SHA-256 setiap berkas:

### 1. Conv1D float32

- Berkas: `conv1d_float32.tflite`
- Keadaan: model dasar Conv1D, belum dikecilkan, belum dikuantisasi.
- Ukuran: 155.480 byte.
- SHA-256: `7918e3435e9e61235219f08067eb1ece50de91053a7cde7fa5926659372b95ed`
- Input float32 `[1, 128, 6]`, output float32 `[1, 6]`.

### 2. SeparableConv1D float32

- Berkas: `ucihar_separable_float32.tflite`
- Keadaan: arsitektur sudah dikecilkan dengan depthwise separable
  convolution, belum dikuantisasi.
- Ukuran: 55.144 byte.
- SHA-256: `8157911067643d1c03c943288e0b6cb201645ae70861c5cca4edd94bfeaec048`
- Input float32 `[1, 128, 6]`, output float32 `[1, 6]`.

### 3. SeparableConv1D 8x8

- Berkas: `ucihar_separable_int8x8.tflite`
- Keadaan: kuantisasi 8x8, aktivasi INT8 dan bobot INT8.
- Ukuran: 29.552 byte.
- SHA-256: `6de9a16327175795761a7319f8a508306fb51fedc12501f247607fd7cdf78155`
- Input INT8 `[1, 128, 6]`, skala `0.07784896343946457`, zero point `-23`.
- Output INT8 `[1, 6]`, skala `0.00390625`, zero point `-128`.

### 4. SeparableConv1D 16x8

- Berkas: `ucihar_separable_int16x8.tflite`
- Keadaan: kuantisasi 16x8, aktivasi INT16 dan bobot INT8.
- Ukuran: 34.120 byte.
- SHA-256: `acebfede4ac7c8fdbb557d7974a41ddd8bf823bc6b61cf8e8996be128488651a`
- Input INT16 `[1, 128, 6]`, skala `0.0003052770043723285`, zero point `0`.
- Output INT16 `[1, 6]`, skala `0.000030517578125`, zero point `0`.

Jika salah satu berkas model belum ada, berhenti dan minta berkasnya
kepada saya. Jangan membuat model pengganti dan jangan mengunduh model
lain.

## Spesifikasi sinyal, ini tidak boleh diubah

Preprocessing sama persis untuk keempat model. Yang berbeda hanya cara
memasukkan nilai normal ke interpreter sesuai tipe data model.

- Sensor: `Sensor.TYPE_ACCELEROMETER` dan `Sensor.TYPE_GYROSCOPE`.
  Gunakan akselerometer total termasuk gravitasi. Jangan memakai
  `TYPE_LINEAR_ACCELERATION` dan jangan menghilangkan gravitasi, karena
  model dilatih dengan `total_acc`.
- Frekuensi target: 50 Hz. Daftarkan sensor dengan jeda 20.000
  mikrodetik, simpan timestamp `event.timestamp` (nanodetik), lalu
  resample kedua sensor dengan interpolasi linear ke kisi waktu seragam
  50 Hz. Jangan mengasumsikan callback sensor selalu tepat 50 Hz dan
  jangan memasangkan akselerometer dan giroskop hanya berdasarkan urutan
  callback.
- Jendela: 128 sampel (2,56 detik), geser 64 sampel. Inferensi pertama
  setelah 128 sampel terkumpul, berikutnya setiap 64 sampel baru.
- Urutan 6 kanal setiap sampel:
  `[acc_x, acc_y, acc_z, gyro_x, gyro_y, gyro_z]`
- Satuan: akselerometer Android dalam m/s^2, bagi dengan 9.80665 menjadi
  g. Giroskop Android sudah dalam rad/s, jangan diubah ke derajat.
- Normalisasi per kanal dengan statistik data latih berikut:

  ```text
  mean = [0.8035113215446472, 0.033922240138053894, 0.0872843936085701,
          -0.0019747333135455847, -0.0003344642755109817,
          0.0009364664438180625]
  std  = [0.41742372512817383, 0.3993922173976898, 0.3473542630672455,
          0.41259369254112244, 0.38717854022979736, 0.2598133683204651]

  nilai_normal = (nilai - mean) / std
  ```

- Cara memasukkan nilai normal ke interpreter:
  - Model float32: masukkan nilai normal sebagai float32. ByteBuffer
    input direct berurutan native, ukuran 128 x 6 x 4 = 3.072 byte.
    Output 6 float32, langsung dipakai sebagai probabilitas.
  - Model 8x8: kuantisasi nilai normal ke INT8 dengan rumus
    `q = clamp(round(nilai_normal / skala_input) + zero_point_input, -128, 127)`.
    ByteBuffer input 768 byte. Output 6 byte INT8, didekuantisasi dengan
    `probabilitas = (q_output - zero_point_output) * skala_output`.
  - Model 16x8: kuantisasi nilai normal ke INT16 dengan rumus
    `q = clamp(round(nilai_normal / skala_input) + zero_point_input, -32768, 32767)`.
    ByteBuffer input direct berurutan native, ukuran 128 x 6 x 2 =
    1.536 byte. Output 6 nilai INT16 (12 byte), didekuantisasi dengan
    rumus yang sama seperti 8x8.
- Ambil skala dan zero point dari tensor interpreter saat runtime, jangan
  hanya mengandalkan angka hardcode. Catat di log nilai yang terbaca agar
  bisa dicocokkan dengan spesifikasi di atas. Jangan mengasumsikan semua
  model memakai tipe data yang sama.
- Buat satu abstraksi runner model yang menangani tipe input dan output
  float32, INT8, dan INT16, supaya logika sensor dan UI tidak
  diduplikasi empat kali.
- Urutan label output, tidak boleh ditukar:

  ```text
  0 Berjalan
  1 Naik tangga
  2 Turun tangga
  3 Duduk
  4 Berdiri
  5 Berbaring
  ```

## Cara aplikasi menangani empat model

1. Sediakan pemilih model di layar dengan empat pilihan: "Conv1D
   float32", "Separable float32", "Separable 8x8", dan "Separable
   16x8". Tampilkan ukuran berkas setiap model di pemilih atau di
   bawahnya.
2. Hanya model terpilih yang dimuat ke interpreter dan dijalankan.
   Pemilih model dinonaktifkan selama sesi pengujian berjalan. Untuk
   mengganti model, pengguna harus menghentikan sesi dulu.
3. Saat model diganti: tutup interpreter lama, muat model baru, kosongkan
   buffer sensor dan riwayat penghalusan probabilitas, dan mulai
   hitungan sesi baru. Jangan mencampur jendela atau hasil dari model
   sebelumnya ke sesi model berikutnya.
4. Hasil sesi model sebelumnya tidak boleh hilang hanya karena pengguna
   mengganti model. Sediakan tombol reset ringkasan yang terpisah dan
   meminta konfirmasi.

## Teknologi

- Kotlin, satu modul aplikasi, Jetpack Compose untuk UI.
- minSdk 24.
- Runtime model CPU saja, tanpa GPU delegate dan tanpa NNAPI. Gunakan
  dependensi LiteRT:

  ```kotlin
  implementation("com.google.ai.edge.litert:litert:2.4.1")
  ```

  API `org.tensorflow.lite.Interpreter` tetap dipakai. Jangan
  menambahkan dependensi `org.tensorflow:tensorflow-lite` lama bersamaan
  dengan LiteRT.
- Pastikan berkas `.tflite` tidak dikompresi saat packaging, misalnya
  dengan `noCompress` untuk ekstensi `tflite`, dan muat model dari assets
  dengan memory mapping.
- Inferensi dan pemrosesan sensor jangan memblokir UI thread.
- Aplikasi tidak butuh izin runtime. Jangan meminta izin lokasi,
  `BODY_SENSORS`, `ACTIVITY_RECOGNITION`, internet, atau penyimpanan.
  Akselerometer dan giroskop biasa tidak memerlukan izin tersebut.
- Lepaskan listener sensor saat pengujian dihentikan atau aplikasi masuk
  background, dan tutup interpreter saat tidak dipakai lagi. Layar boleh
  dijaga tetap menyala selama pengujian berjalan.

## Tampilan dan fitur pengujian

Satu layar sederhana, teks besar dan terbaca saat HP di pinggang lalu
dilihat sekilas:

1. Pemilih model seperti dijelaskan di atas.
2. Tombol Mulai dan Berhenti, serta tombol Reset sesi.
3. Status pengumpulan, misalnya "Mengumpulkan 64/128 sampel", lalu
   "Berjalan, jendela ke-N".
4. Prediksi utama dengan huruf besar. Tampilkan hasil penghalusan dari
   rata-rata probabilitas 5 jendela terakhir, dan tampilkan juga
   prediksi mentah jendela terakhir agar perbedaan keduanya terlihat.
5. Enam batang probabilitas dengan nama aktivitas dan persennya.
6. Latensi inferensi terakhir dalam ms dan laju sampling aktual sensor.
7. Rata-rata akselerasi jendela terakhir dalam g untuk acc_x, acc_y, dan
   acc_z. Ini untuk memeriksa orientasi HP.
8. Pilihan aktivitas sebenarnya (ground truth) dari 6 label, untuk sesi
   pengujian. Setiap sesi terikat pada satu pasangan model dan aktivitas
   sebenarnya, misalnya "Separable 8x8 + Berdiri", lalu sesi terpisah
   "Separable 16x8 + Berdiri". Hitung dan tampilkan jumlah jendela benar
   dari total jendela pada sesi itu. Ganti pilihan aktivitas harus
   memulai hitungan sesi baru atau memisahkan hitungan per aktivitas
   dengan jelas.
9. Catatan sesi yang bisa diekspor atau dibagikan sebagai CSV berisi:
   waktu, nama model, nama berkas model, aktivitas sebenarnya, prediksi
   mentah, prediksi terhaluskan, 6 probabilitas, latensi ms, dan
   rata-rata acc_x/acc_y/acc_z dalam g. Gunakan mekanisme berbagi atau
   penyimpanan dokumen Android yang tidak memerlukan izin penyimpanan
   luas.
10. Layar atau bagian ringkasan perbandingan yang mengelompokkan hasil
    per model dan per aktivitas: jumlah jendela, jendela benar,
    persentase benar, rata-rata latensi inferensi, dan ukuran berkas
    model. Ringkasan ini dari sesi yang sudah dijalankan di aplikasi,
    bukan angka yang ditulis hardcode.
11. Petunjuk orientasi singkat di layar: "HP di pinggang, bagian atas HP
    menghadap kiri, layar menghadap keluar. Untuk aktivitas tegak,
    acc_x harus mendekati +1 g." Tampilkan peringatan bila aktivitas
    sebenarnya tegak tetapi nilai mutlak rata-rata acc_x di bawah 0,6 g,
    karena orientasi HP kemungkinan tidak sama dengan data latih.

## Pengujian yang wajib kamu lakukan

1. Build APK debug sampai berhasil. Laporkan perintah build, hasilnya,
   dan lokasi APK.
2. Unit test untuk normalisasi, konversi input dan output float32, INT8,
   dan INT16, dekuantisasi output, serta logika jendela 128 dan geser 64.
3. Periksa saat runtime atau lewat test bahwa bentuk, tipe tensor, skala,
   dan zero point keempat model sesuai spesifikasi di atas.
4. Pastikan mengganti model tidak membocorkan buffer, riwayat
   penghalusan, atau hitungan sesi dari model sebelumnya.
5. Tulis README berisi cara build, cara memasang model, orientasi HP,
   urutan pengujian yang adil untuk empat model, cara mengekspor CSV,
   dan keterbatasan aplikasi. Urutan pengujian yang adil: aktivitas,
   posisi HP, orientasi HP, dan durasi sesi dibuat sama untuk setiap
   model, lalu model diganti satu per satu. Contohnya Berdiri 30 detik
   untuk empat model, kemudian Berjalan 30 detik untuk empat model, dan
   seterusnya.
6. Buat `.gitignore` yang benar. Jangan commit APK, keystore, data
   rekaman, atau berkas build. Model `.tflite` di assets boleh ikut repo
   karena memang bagian dari aplikasi pengujian.
7. Buat commit lokal bertahap per bagian yang masuk akal, misalnya
   kerangka aplikasi, pembacaan sensor, inferensi empat model, UI, lalu
   pengujian dan README. Jangan push ke GitHub, saya yang akan push.

## Kriteria selesai

- APK debug berhasil dibuat dan siap diinstal.
- Keempat model termuat dari assets, bisa dipilih, dan inferensi model
  terpilih berjalan di CPU.
- Hanya satu model aktif dalam satu sesi, dan pemilih model terkunci
  selama sesi berjalan.
- Sensor terbaca pada target 50 Hz dengan resampling berdasarkan
  timestamp.
- Prediksi berubah setiap jendela baru dan probabilitas 6 kelas tampil.
- Orientasi HP bisa diperiksa dari rata-rata acc_x, acc_y, dan acc_z.
- Sesi pengujian per model dan per aktivitas tercatat, ringkasan
  perbandingan tersedia, dan CSV bisa diekspor.
- README dan hasil pengujian tersedia.

Di akhir, laporkan: struktur proyek, berkas yang dibuat atau diubah,
dependensi yang dipakai, hasil build dan test, lokasi APK, cara
menjalankan pengujian di HP, serta keterbatasan atau hal yang belum
terverifikasi di perangkat fisik. Jangan mengklaim akurasi lapangan
sebelum benar-benar diuji di HP.
