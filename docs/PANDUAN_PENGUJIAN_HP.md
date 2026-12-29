# Panduan pengujian di HP

Panduan ini menetapkan cara memasang HP, target orientasi, protokol uji tetap
dengan jumlah jendela yang sama untuk setiap model, dan cara mengekspor hasil.
Tujuannya agar angka dari empat model benar-benar bisa dibandingkan.

## 1. Memasang HP

1. Pasang HP di pinggang (sabuk atau kantong pinggang), posisi tegak.
2. Bagian atas HP (panah/earpiece) menghadap **kiri** badan.
3. Layar menghadap **keluar**, menjauhi badan.
4. Ikat atau masukkan HP sehingga tidak bergeser selama sesi.
5. Tekan **Mulai**. Aplikasi menghitung mundur 5 detik; gunakan waktu itu untuk
   memasang HP dan berhenti bergerak. Perekaman dimulai dari buffer kosong,
   jadi gerakan transisi tidak ikut tercatat.

Jangan memakai `TYPE_LINEAR_ACCELERATION`: model dilatih dengan akselerometer
total (termasuk gravitasi).

## 2. Target nilai akselerasi

Data latih untuk aktivitas Berdiri memiliki rata-rata:

```text
acc_x = +1,00 g
acc_y = -0,16 g
acc_z = -0,03 g
```

Indikator di tab Uji menampilkan status warna berdasarkan rata-rata jendela
terakhir (atau 50 sampel terakhir saat hitung mundur):

| Warna | Syarat | Teks |
|---|---|---|
| Hijau | `acc_x >= 0,80 g` dan `|acc_z| <= 0,35 g` | Orientasi siap |
| Kuning | `acc_x` 0,60 sampai 0,80 g, atau `|acc_z|` 0,35 sampai 0,60 g | Orientasi kurang tegak |
| Merah | `acc_x < 0,60 g` (termasuk negatif) | Putar HP, bagian atas menghadap kiri dan layar menghadap keluar |

Syarat memakai `acc_x` bertanda, bukan nilai mutlaknya: HP yang berbaring di
meja memberi `acc_x` sekitar -0,65 sampai -0,79 g dan memang harus merah untuk
aktivitas tegak. Aktivitas Duduk dan Berbaring tidak diwarnai merah karena
`acc_x` kecil adalah hal normal untuk posisi itu.

**Jangan memulai penilaian bila indikator kuning atau merah.** Hasil prediksi
pada orientasi salah tidak sah, sekalipun modelnya benar.

## 3. Protokol uji tetap (jumlah jendela sama)

Jumlah jendela per sesi diatur di tab Uji:

- Chip cepat: 10, 20, 30, 50 jendela.
- Kolom custom: angka bebas 1 sampai 500, dengan tombol kurang dan tambah.
- Nilai bawaan 20 jendela; nilai terakhir diingat untuk sesi berikutnya.
- Perkiraan durasi: `2,56 + (target - 1) x 1,28` detik. Untuk 20 jendela
  hasilnya 26,88 detik.

Sesi berhenti otomatis tepat pada jendela ke-target. Tidak ada jendela
tambahan yang masuk ringkasan atau CSV. Tombol **Berhenti** hanya untuk
membatalkan; sesi yang dibatalkan ditandai `tidak_lengkap` dan tidak ikut
perbandingan.

Aturan pembandingan:

1. Pilih satu target jendela, misalnya 20, dan pakai untuk semua sesi.
2. Satu sesi = satu model + satu aktivitas sebenarnya.
3. Untuk satu aktivitas, uji keempat model berurutan tanpa mengubah posisi
   atau orientasi HP.
4. Berhenti di antara sesi, ganti model, ulangi aktivitas yang sama.
5. Ringkasan hanya menggabungkan sesi **lengkap** dengan target yang sama.
   Sesi 10 jendela tidak pernah dicampur dengan sesi 50 jendela.

Urutan yang dianjurkan (4 model x 6 aktivitas = 24 sesi):

| Putaran | Aktivitas | Model |
|---|---|---|
| 1 | Berdiri | Conv1D float32, Separable float32, Separable 8x8, Separable 16x8 |
| 2 | Berjalan | keempat model |
| 3 | Duduk | keempat model |
| 4 | Berbaring | keempat model |
| 5 | Naik tangga | keempat model |
| 6 | Turun tangga | keempat model |

Daftar periksa pada tab Ringkasan menandai setiap pasangan model+aktivitas
sebagai **lengkap**, **tidak lengkap (n jendela)**, atau **belum** untuk target
yang sedang dipilih. Semua 24 sel harus hijau sebelum angka dipakai di laporan.

## 4. Membaca layar saat sesi

- Prediksi terhaluskan = aktivitas dengan rata-rata probabilitas tertinggi dari
  5 jendela terakhir; prediksi mentah = jendela terakhir saja.
- Enam batang probabilitas menampilkan persentase terhaluskan.
- Kartu sesi menampilkan "Jendela 7 dari 20", batang progres, sisa waktu
  perkiraan, benar mentah, benar terhaluskan, latensi terakhir, dan laju
  sampling (target 50 Hz).
- Status sesi: `lengkap` bila jumlah jendela sama dengan target.

## 5. Mengekspor CSV

1. Buka tab Ringkasan, lalu tekan **Ekspor CSV**.
2. Pilih aplikasi tujuan (Drive, email, chat). Berkas ditulis ke cache
   aplikasi lalu dibagikan; tidak perlu izin penyimpanan.
3. Kolom CSV (26 kolom):
   `waktu, id_sesi, model, berkas_model, aktivitas_sebenarnya, target_jendela,
   nomor_jendela, status_sesi, prediksi_mentah, prediksi_terhaluskan,
   p_mentah_* (6), p_terhaluskan_* (6), latensi_ms, acc_x_g, acc_y_g, acc_z_g`.

`status_sesi` bernilai `lengkap` bila jumlah baris sesi sama dengan
`target_jendela`, selain itu `tidak_lengkap`.

## 6. Etika dan pelaporan

- Angka laporan harus berasal dari eksekusi kelompok sendiri; jangan menyalin
  angka contoh dari `docs/HASIL_TRAINING_DAN_KUANTISASI.md` tanpa menjalankan
  ulang pipeline training.
- Nyatakan penggunaan bantuan AI pada laporan sesuai ketentuan kampus.
- Jangan mengklaim akurasi lapangan dari sesi HP diam di meja; sesi seperti itu
  hanya menguji jalur teknis sensor, model, lalu CSV.

## 7. Batasan yang sudah diketahui

- Diuji pada satu perangkat (moto g57 power, Android 16, arm64-v8a). Belum
  diuji pada Android 7 sampai 15 maupun arsitektur lain.
- Latensi diukur hanya di sekitar `interpreter.run`, belum termasuk praproses.
- Celah data sensor lebih dari ±0,5 detik tetap diinterpolasi linear; bagian itu
  bukan data nyata.
- Ringkasan disimpan di memori proses; ekspor CSV sebelum menutup aplikasi.
