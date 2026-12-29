# Hasil training dan kuantisasi

Dokumen ini merangkum keluaran pipeline training. Angka di bawah berasal
dari eksekusi verifikasi pipeline dan harus diganti atau dikonfirmasi
dengan angka eksekusi kelompok sendiri sebelum masuk laporan.

## Tabel empat model

| Model | Parameter | MAC konvolusi | Ukuran berkas | macro-F1 | Latensi median PC |
|---|---:|---:|---:|---:|---:|
| Conv1D float32 | 38.054 | 1.613.824 | 151,84 KB | 0,8934 | 0,048 ms/sampel |
| SeparableConv1D float32 | 12.720 | 439.552 | 53,85 KB | 0,8924 | 0,021 ms/sampel |
| SeparableConv1D 8x8 | 12.720 | 439.552 | 28,86 KB | 0,8938 | 0,042 ms/sampel |
| SeparableConv1D 16x8 | 12.720 | 439.552 | 33,32 KB | 0,8924 | 0,485 ms/sampel |

Sumber angka: `results/tabel_hasil_empat_model.csv`.

## Temuan utama

- Separable convolution memangkas parameter 66,6% dan MAC 72,8% dari
  Conv1D, dengan macro-F1 hanya turun 0,0010.
- Kuantisasi 8x8 tidak menurunkan macro-F1 pada eksekusi ini, naik
  0,0014 dari separable float32, dengan ukuran berkas turun 46,4% dari
  separable float32 dan 81,0% dari Conv1D awal.
- Dari model besar Conv1D 151,84 KB sampai model 8-bit penuh 28,86 KB,
  ukurannya kira-kira 5,3 kali lebih kecil tanpa kehilangan macro-F1.
- Model 16x8 macro-F1-nya praktis sama dengan float32, tetapi berkasnya
  lebih besar dari 8x8 dan latensi PC-nya jauh lebih lambat. Untuk data
  ini 16x8 tidak sepadan.
- Galat probabilitas terhadap float32: 8x8 MAE 0,00215 dan maksimum
  0,0929; 16x8 MAE 0,00083 dan maksimum 0,0200. Model 16x8 lebih setia
  ke float32, tetapi kesetiaan itu tidak menjadi macro-F1 yang lebih
  baik.
- Kelas tersulit adalah Duduk, recall sekitar 0,71, karena sinyalnya
  mirip Berdiri. Rinciannya ada di `results/recall_per_kelas.csv`.
- Tensor aktivasi terbesar adalah keluaran konvolusi pertama,
  128 x 32 = 4.096 elemen: sekitar 16 KB pada float32, 4 KB pada 8x8,
  dan 8 KB pada 16x8. Ketiganya jauh di bawah SRAM 256 KB.

## Visualisasi

Semua gambar ada di folder `figures/`:

1. `gambar1_sinyal_per_kelas.png`: contoh sinyal per kelas.
2. `gambar2_kurva_pelatihan.png`: kurva loss dan akurasi latih-validasi.
3. `gambar3_parameter_mac.png`: parameter dan MAC per lapisan.
4. `gambar4_confusion_matrix.png`: confusion matrix Conv1D float32.
5. `gambar5_f1_ukuran.png`: macro-F1 dan ukuran berkas empat model.
6. `gambar6_galat_kuantisasi.png`: histogram galat kuantisasi.
7. `gambar7_tradeoff.png`: trade-off macro-F1 terhadap ukuran berkas.

## Berkas model

Empat model ada di folder `models/` dan salinannya untuk aplikasi ada di
`android/app/src/main/assets/`. Pemeriksaan tensor:

- Conv1D float32: input dan output float32.
- Separable float32: input dan output float32.
- Separable 8x8: input dan output INT8, tensor aktivasi dan bobot INT8.
- Separable 16x8: input dan output INT16, aktivasi INT16, bobot INT8.
