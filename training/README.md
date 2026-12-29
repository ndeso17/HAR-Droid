# Training dan Kuantisasi Model HAR

Folder ini berisi kode untuk melatih model klasifikasi aktivitas 1D CNN
dari dataset UCI HAR, mengubahnya menjadi depthwise separable
convolution, lalu mengkuantisasinya ke 8x8 dan 16x8.

## Isi

- `notebooks/uas_1dcnn_uci_har.ipynb`: notebook utama, jalankan dari atas
  sampai bawah di Google Colab atau Python lokal.
- `notebooks/uas_1dcnn_uci_har.py`: versi skrip Python dari notebook yang
  sama.
- `requirements.txt`: pustaka Python yang dibutuhkan.
- `data/`: dataset UCI HAR hasil unduhan otomatis. Folder ini tidak ikut
  Git.

## Keluaran

Menjalankan notebook dari folder `training/notebooks/` akan menulis:

- `../../models/`: empat berkas `.tflite` dan `normalisasi_hp.json`.
- `../../figures/`: Gambar 1 sampai 7 untuk laporan.
- `../../results/`: tabel hasil empat model, recall per kelas, galat
  kuantisasi, jumlah per kelas, teori parameter dan MAC, serta catatan
  konversi.

## Ringkasan metode

- Dataset pilihan C: UCI Human Activity Recognition Using Smartphones,
  https://archive.ics.uci.edu/dataset/240, lisensi CC BY 4.0 pada halaman
  UCI. Sitasi: Anguita et al., "A Public Domain Dataset for Human
  Activity Recognition Using Smartphones", ESANN 2013.
- Kanal: total_acc x, y, z dan body_gyro x, y, z. Masukan 128 x 6 pada
  50 Hz. total_acc dipilih agar sama dengan keluaran akselerometer HP.
- Split resmi per subjek: 7.352 jendela latih dan 2.947 jendela uji,
  subjek latih dan uji tidak beririsan.
- Validasi diambil dari 4 subjek latih yang disisihkan. Statistik
  normalisasi dan representative dataset kuantisasi hanya dari data fit.
- Arsitektur: tiga blok konvolusi 32, 64, dan 128 filter dengan kernel
  7, 5, dan 3, BatchNormalization, ReLU, MaxPooling, GlobalAveragePooling,
  Dropout, dan Dense 6 kelas.
- Model dasar memakai Conv1D. Model efisien memakai SeparableConv1D
  dengan filter dan kernel yang sama.
- Kuantisasi dari model separable: float32, 8x8 (aktivasi INT8, bobot
  INT8), dan 16x8 (aktivasi INT16, bobot INT8). Kalibrasi memakai 300
  jendela seimbang kelas dari data fit.
- Ketidakseimbangan kelas ditangani dengan bobot kelas dari data fit.
- Seed 42. Versi Python dan TensorFlow tercetak di sel pertama notebook.

## Menjalankan di Colab

1. Unggah notebook ke Google Colab.
2. Jalankan semua sel dari atas sampai bawah.
3. Unduh folder keluaran model, figures, dan results.

## Menjalankan lokal

```bash
cd training
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
cd notebooks
../.venv/bin/python uas_1dcnn_uci_har.py
```

Angka pada `results/` dan gambar pada `figures/` harus berasal dari
eksekusi kelompok sendiri untuk laporan. Nyatakan penggunaan alat bantu
AI pada laporan sesuai ketentuan soal.
