# %% [markdown]
# # UAS Kecerdasan Buatan: 1D CNN, Depthwise Separable Convolution, dan Kuantisasi 8x8 vs 16x8
#
# Dataset pilihan C: **UCI Human Activity Recognition Using Smartphones (UCI HAR)**.
# Alasan utama: sinyalnya berasal dari akselerometer dan giroskop HP, sehingga
# pengujian lapangan dapat dilakukan dengan HP yang sudah dimiliki, tanpa
# membeli mikrokontroler atau sensor tambahan.
#
# Kanal yang dipakai adalah `total_acc` (x, y, z) dan `body_gyro` (x, y, z),
# bentuk masukan `(128, 6)` pada 50 Hz. `total_acc` dipilih, bukan
# `body_acc`, karena keluaran akselerometer HP adalah akselerasi total
# termasuk gravitasi. Dengan begitu data HP dan data latih berada dalam
# representasi yang sama.
#
# Aturan anti-kebocoran yang dijaga notebook ini:
# 1. Split resmi UCI HAR per subjek: subjek latih dan uji tidak beririsan.
# 2. Validasi diambil dari subjek latih yang disisihkan, bukan dari data uji.
# 3. Statistik normalisasi hanya dari data fit.
# 4. `representative_dataset` kuantisasi hanya dari data fit.
# 5. Data uji resmi hanya untuk evaluasi akhir. Data HP adalah uji lapangan
#    terpisah dan tidak dicampur ke data uji resmi.
#
# Jalankan dari atas sampai bawah di Google Colab atau Python lokal yang
# memiliki TensorFlow. Semua angka laporan harus berasal dari eksekusi
# kelompok sendiri.

# %%
import json
import os
import platform
import random
import time
import urllib.request
import zipfile
from pathlib import Path

import matplotlib.pyplot as plt
import numpy as np
import pandas as pd
import tensorflow as tf
from sklearn.metrics import ConfusionMatrixDisplay, confusion_matrix, f1_score, recall_score
from sklearn.utils.class_weight import compute_class_weight

try:
    display
except NameError:  # Dijalankan sebagai skrip .py, bukan notebook.
    def display(obj):
        print(obj.to_string(index=False) if hasattr(obj, "to_string") else obj)

SEED = 42
random.seed(SEED)
np.random.seed(SEED)
tf.random.set_seed(SEED)

print("Python:", platform.python_version())
print("TensorFlow:", tf.__version__)
print("NumPy:", np.__version__)
print("pandas:", pd.__version__)
print("Seed:", SEED)

# Struktur repo: training/notebooks/, models/, figures/, results/ di akar repo.
_cwd = Path.cwd()
if _cwd.name == "notebooks":
    ROOT = _cwd.parent.parent
elif _cwd.name == "training":
    ROOT = _cwd.parent
else:
    ROOT = _cwd
DATA_DIR = ROOT / "training" / "data"
MODEL_DIR = ROOT / "models"
FIGURE_DIR = ROOT / "figures"
RESULT_DIR = ROOT / "results"
for folder in (DATA_DIR, MODEL_DIR, FIGURE_DIR, RESULT_DIR):
    folder.mkdir(parents=True, exist_ok=True)

# %% [markdown]
# ## Soal 1: Persiapan data
#
# Sumber: UCI Machine Learning Repository, dataset 240.
# Tautan: https://archive.ics.uci.edu/dataset/240
# Lisensi pada halaman UCI: CC BY 4.0. Sitasi asal: Anguita et al.,
# "A Public Domain Dataset for Human Activity Recognition Using
# Smartphones", ESANN 2013.
#
# Pemenuhan syarat dataset C:
# 1. Publik dan gratis dari UCI, lisensi jelas untuk akademik.
# 2. Sinyal 1D sensor IMU HP: akselerometer dan giroskop.
# 3. Enam kelas aktivitas, lebih dari 1.000 jendela, semua kelas ada di uji.
# 4. Split resmi per subjek, bukan acak per jendela.
# 5. Sumber, lisensi, dan sitasi dicantumkan di atas.
# 6. Bukan data sintetis dan bukan olahan MIT-BIH atau MAFAULDA.

# %%
DATASET_URL = (
    "https://archive.ics.uci.edu/static/public/240/"
    "human+activity+recognition+using+smartphones.zip"
)
ZIP_PATH = DATA_DIR / "uci_har.zip"

if not ZIP_PATH.exists():
    print("Mengunduh UCI HAR dari UCI...")
    urllib.request.urlretrieve(DATASET_URL, ZIP_PATH)

with zipfile.ZipFile(ZIP_PATH) as archive:
    archive.extractall(DATA_DIR)

# Arsip UCI berisi zip di dalam zip pada beberapa versi unduhan.
for inner_zip in DATA_DIR.rglob("*.zip"):
    if inner_zip.resolve() != ZIP_PATH.resolve():
        with zipfile.ZipFile(inner_zip) as archive:
            archive.extractall(inner_zip.parent)

candidates = list(DATA_DIR.rglob("subject_train.txt"))
if not candidates:
    raise FileNotFoundError("subject_train.txt tidak ditemukan setelah ekstraksi.")
TRAIN_DIR = candidates[0].parent
DATASET_DIR = TRAIN_DIR.parent
TEST_DIR = DATASET_DIR / "test"
print("Folder dataset:", DATASET_DIR)

LABELS = [
    "Berjalan",
    "Naik tangga",
    "Turun tangga",
    "Duduk",
    "Berdiri",
    "Berbaring",
]
SIGNALS = [
    "total_acc_x",
    "total_acc_y",
    "total_acc_z",
    "body_gyro_x",
    "body_gyro_y",
    "body_gyro_z",
]
FS_HZ = 50
WINDOW = 128


def load_split(split):
    folder = DATASET_DIR / split
    channels = []
    for signal in SIGNALS:
        path = folder / "Inertial Signals" / f"{signal}_{split}.txt"
        channels.append(np.loadtxt(path, dtype=np.float32))
    x = np.stack(channels, axis=-1)
    y = np.loadtxt(folder / f"y_{split}.txt", dtype=int) - 1
    subject = np.loadtxt(folder / f"subject_{split}.txt", dtype=int)
    return x, y, subject


X_train_all, y_train_all, subject_train = load_split("train")
X_test_raw, y_test, subject_test = load_split("test")

print("X latih:", X_train_all.shape, "X uji:", X_test_raw.shape)
print("Subjek latih:", sorted(np.unique(subject_train).tolist()))
print("Subjek uji:", sorted(np.unique(subject_test).tolist()))
assert X_train_all.shape[1:] == (WINDOW, len(SIGNALS))
assert set(np.unique(subject_train)).isdisjoint(set(np.unique(subject_test))), (
    "Subjek latih dan uji beririsan: kebocoran data."
)

count_table = pd.DataFrame(
    {
        "Kelas": LABELS,
        "Jumlah latih": [int(np.sum(y_train_all == i)) for i in range(len(LABELS))],
        "Jumlah uji": [int(np.sum(y_test == i)) for i in range(len(LABELS))],
        "fs (Hz)": FS_HZ,
        "Panjang jendela": WINDOW,
    }
)
display(count_table)
count_table.to_csv(RESULT_DIR / "jumlah_per_kelas.csv", index=False)

# %% [markdown]
# ### Validasi per subjek dan normalisasi
#
# Empat subjek dari data latih disisihkan sebagai validasi untuk
# *early stopping*. Statistik normalisasi dihitung hanya dari sisa data
# latih yang benar-benar dipakai melatih (`X_fit_raw`).

# %%
rng = np.random.default_rng(SEED)
train_subjects = np.unique(subject_train)
val_subjects = np.sort(rng.choice(train_subjects, size=4, replace=False))
fit_mask = ~np.isin(subject_train, val_subjects)
val_mask = np.isin(subject_train, val_subjects)

X_fit_raw, y_fit = X_train_all[fit_mask], y_train_all[fit_mask]
X_val_raw, y_val = X_train_all[val_mask], y_train_all[val_mask]
print("Subjek validasi:", val_subjects.tolist())
print("Fit:", X_fit_raw.shape, "Validasi:", X_val_raw.shape)

mean = X_fit_raw.mean(axis=(0, 1))
std = X_fit_raw.std(axis=(0, 1))
std = np.where(std == 0, 1.0, std)
print("Mean per kanal (data fit saja):", mean)
print("Std per kanal (data fit saja):", std)


def normalize(x):
    return ((x - mean) / std).astype(np.float32)


X_fit = normalize(X_fit_raw)
X_val = normalize(X_val_raw)
X_test = normalize(X_test_raw)

# Berkas ini dipakai aplikasi atau skrip HP agar normalisasinya sama persis.
phone_config = {
    "labels": LABELS,
    "signals": SIGNALS,
    "fs_hz": FS_HZ,
    "window": WINDOW,
    "mean": mean.tolist(),
    "std": std.tolist(),
    "catatan_hp": (
        "Akselerometer Android dalam m/s^2 dibagi 9.80665 menjadi g. "
        "Giroskop Android sudah dalam rad/s. Urutan kanal: "
        "acc_x, acc_y, acc_z, gyro_x, gyro_y, gyro_z."
    ),
}
with open(MODEL_DIR / "normalisasi_hp.json", "w", encoding="utf-8") as file:
    json.dump(phone_config, file, indent=2, ensure_ascii=False)

# %% [markdown]
# ### Gambar 1: Contoh sinyal per kelas
#
# Satu contoh dari data latih untuk setiap kelas, hanya kanal akselerasi
# total agar gambar terbaca. Sumbu x dalam detik.

# %%
time_axis = np.arange(WINDOW) / FS_HZ
fig, axes = plt.subplots(3, 2, figsize=(10, 7), sharex=True, sharey=True)
for class_id, ax in enumerate(axes.ravel()):
    example = X_train_all[np.argmax(y_train_all == class_id)]
    for channel, style in zip(range(3), ["-", "--", ":"]):
        ax.plot(time_axis, example[:, channel], style, label=f"acc {'xyz'[channel]}")
    ax.set_title(LABELS[class_id])
    ax.set_xlabel("Waktu (detik)")
    ax.set_ylabel("Akselerasi total (g)")
    ax.grid(alpha=0.3)
axes[0, 0].legend(ncol=3, fontsize=8)
fig.suptitle("Gambar 1. Contoh sinyal akselerasi total per kelas")
fig.tight_layout()
fig.savefig(FIGURE_DIR / "gambar1_sinyal_per_kelas.png", dpi=200)
plt.show()

# %% [markdown]
# ## Soal 2 dan 3: Model dasar Conv1D dan model SeparableConv1D
#
# Arsitektur kedua model sama dalam jumlah filter dan ukuran kernel.
# Bedanya hanya jenis konvolusinya, supaya perbandingan adil.

# %%
ARCHITECTURE = [
    # (filter, kernel)
    (32, 7),
    (64, 5),
    (128, 3),
]


def build_model(separable=False):
    layers = [tf.keras.layers.Input(shape=(WINDOW, len(SIGNALS)))]
    for index, (filters, kernel) in enumerate(ARCHITECTURE):
        if separable:
            layers.append(
                tf.keras.layers.SeparableConv1D(
                    filters, kernel, padding="same", use_bias=True,
                    name=f"separable_{index + 1}",
                )
            )
        else:
            layers.append(
                tf.keras.layers.Conv1D(
                    filters, kernel, padding="same", use_bias=True,
                    name=f"conv_{index + 1}",
                )
            )
        layers.append(tf.keras.layers.BatchNormalization())
        layers.append(tf.keras.layers.ReLU())
        if index < 2:
            layers.append(tf.keras.layers.MaxPooling1D(pool_size=2))
    layers.extend(
        [
            tf.keras.layers.GlobalAveragePooling1D(),
            tf.keras.layers.Dropout(0.30),
            tf.keras.layers.Dense(len(LABELS), activation="softmax", name="keluaran"),
        ]
    )
    model = tf.keras.Sequential(
        layers, name="separable" if separable else "conv1d"
    )
    model.compile(
        optimizer=tf.keras.optimizers.Adam(learning_rate=1e-3),
        loss=tf.keras.losses.SparseCategoricalCrossentropy(),
        metrics=["accuracy"],
    )
    return model


# Bobot kelas dari data fit saja, untuk menangani ketidakseimbangan kelas.
class_weights = compute_class_weight(
    class_weight="balanced", classes=np.arange(len(LABELS)), y=y_fit
)
class_weight_dict = {int(i): float(w) for i, w in enumerate(class_weights)}
print("Bobot kelas:", class_weight_dict)


def train_model(separable=False):
    tf.keras.backend.clear_session()
    random.seed(SEED)
    np.random.seed(SEED)
    tf.random.set_seed(SEED)
    model = build_model(separable=separable)
    model.summary()
    history = model.fit(
        X_fit,
        y_fit,
        validation_data=(X_val, y_val),
        epochs=60,
        batch_size=64,
        class_weight=class_weight_dict,
        callbacks=[
            tf.keras.callbacks.EarlyStopping(
                monitor="val_loss", patience=8, restore_best_weights=True
            )
        ],
        verbose=2,
    )
    return model, history


conv_model, conv_history = train_model(separable=False)
separable_model, separable_history = train_model(separable=True)

# %%
# Gambar 2: Kurva pelatihan model dasar.
fig, axes = plt.subplots(1, 2, figsize=(10, 4))
for history, label, style in [
    (conv_history, "Conv1D", "-"),
    (separable_history, "SeparableConv1D", "--"),
]:
    axes[0].plot(history.history["loss"], style, label=f"{label} latih")
    axes[0].plot(history.history["val_loss"], style, marker="o", markersize=3,
                 label=f"{label} validasi")
    axes[1].plot(history.history["accuracy"], style, label=f"{label} latih")
    axes[1].plot(history.history["val_accuracy"], style, marker="o", markersize=3,
                 label=f"{label} validasi")
axes[0].set_xlabel("Epoch")
axes[0].set_ylabel("Loss")
axes[1].set_xlabel("Epoch")
axes[1].set_ylabel("Akurasi")
for ax in axes:
    ax.grid(alpha=0.3)
    ax.legend(fontsize=8)
fig.suptitle("Gambar 2. Kurva loss dan akurasi latih-validasi")
fig.tight_layout()
fig.savefig(FIGURE_DIR / "gambar2_kurva_pelatihan.png", dpi=200)
plt.show()

# %% [markdown]
# ### Perhitungan teori parameter dan MAC per lapisan konvolusi
#
# Conv1D: parameter `K x Cin x Cout + Cout`,
# MAC `Lout x K x Cin x Cout`.
#
# SeparableConv1D: parameter `K x Cin + Cin x Cout + Cout`,
# MAC `Lout x (K x Cin + Cin x Cout)`.
#
# Rasio penghematan MAC kira-kira `1/Cout + 1/K`.

# %%
def theory_table():
    rows = []
    length = WINDOW
    channels_in = len(SIGNALS)
    for index, (filters, kernel) in enumerate(ARCHITECTURE):
        conv_params = kernel * channels_in * filters + filters
        sep_params = kernel * channels_in + channels_in * filters + filters
        conv_mac = length * kernel * channels_in * filters
        sep_mac = length * (kernel * channels_in + channels_in * filters)
        rows.append(
            {
                "Lapisan": index + 1,
                "Lout": length,
                "Cin": channels_in,
                "Cout": filters,
                "Kernel": kernel,
                "Parameter Conv1D": conv_params,
                "Parameter Separable": sep_params,
                "MAC Conv1D": conv_mac,
                "MAC Separable": sep_mac,
            }
        )
        if index < 2:
            length //= 2
        channels_in = filters
    return pd.DataFrame(rows)


theory = theory_table()
display(theory)
theory.to_csv(RESULT_DIR / "teori_parameter_mac.csv", index=False)
print("Total MAC konvolusi Conv1D:", int(theory["MAC Conv1D"].sum()))
print("Total MAC konvolusi Separable:", int(theory["MAC Separable"].sum()))
print("Parameter total Conv1D (Keras):", conv_model.count_params())
print("Parameter total Separable (Keras):", separable_model.count_params())

# Gambar 3: Parameter dan MAC, Conv1D vs SeparableConv1D.
fig, axes = plt.subplots(1, 2, figsize=(10, 4))
x_pos = np.arange(len(theory))
width = 0.38
axes[0].bar(x_pos - width / 2, theory["Parameter Conv1D"], width, label="Conv1D")
axes[0].bar(x_pos + width / 2, theory["Parameter Separable"], width,
            label="SeparableConv1D", hatch="//")
axes[0].set_ylabel("Parameter konvolusi")
axes[1].bar(x_pos - width / 2, theory["MAC Conv1D"], width, label="Conv1D")
axes[1].bar(x_pos + width / 2, theory["MAC Separable"], width,
            label="SeparableConv1D", hatch="//")
axes[1].set_ylabel("MAC konvolusi")
for ax in axes:
    ax.set_xticks(x_pos)
    ax.set_xticklabels([f"Lapisan {i}" for i in theory["Lapisan"]])
    ax.grid(axis="y", alpha=0.3)
    ax.legend()
fig.suptitle("Gambar 3. Parameter dan MAC per lapisan")
fig.tight_layout()
fig.savefig(FIGURE_DIR / "gambar3_parameter_mac.png", dpi=200)
plt.show()

# %% [markdown]
# ## Soal 4: Kuantisasi 8x8 dan 16x8
#
# Model separable dikonversi menjadi float32, 8x8 (aktivasi INT8, bobot
# INT8), dan 16x8 (aktivasi INT16, bobot INT8). Kalibrasi memakai 300
# jendela seimbang kelas dari data fit saja.
#
# Kalibrasi tidak boleh memakai data uji karena rentang aktivasi akan
# disesuaikan dengan data yang seharusnya belum pernah dilihat model.
# Terlalu sedikit jendela kalibrasi membuat rentang aktivasi tidak
# mewakili distribusi sebenarnya, sehingga nilai terpotong atau resolusi
# kuantisasi terbuang dan macro-F1 dapat jatuh.

# %%
def representative_dataset():
    per_class = 50
    indices = []
    for class_id in range(len(LABELS)):
        class_indices = np.flatnonzero(y_fit == class_id)
        chosen = rng.choice(class_indices, size=per_class, replace=False)
        indices.extend(chosen.tolist())
    rng.shuffle(indices)
    for index in indices:
        yield [X_fit[index:index + 1].astype(np.float32)]


def convert_model(model, mode, output_path):
    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    note = "berhasil"
    if mode == "float32":
        pass
    elif mode == "int8x8":
        converter.optimizations = [tf.lite.Optimize.DEFAULT]
        converter.representative_dataset = representative_dataset
        converter.target_spec.supported_ops = [tf.lite.OpsSet.TFLITE_BUILTINS_INT8]
        converter.inference_input_type = tf.int8
        converter.inference_output_type = tf.int8
    elif mode == "int16x8":
        converter.optimizations = [tf.lite.Optimize.DEFAULT]
        converter.representative_dataset = representative_dataset
        converter.target_spec.supported_ops = [
            tf.lite.OpsSet.EXPERIMENTAL_TFLITE_BUILTINS_ACTIVATIONS_INT16_WEIGHTS_INT8
        ]
        converter.inference_input_type = tf.int16
        converter.inference_output_type = tf.int16
        try:
            tflite_model = converter.convert()
            output_path.write_bytes(tflite_model)
            return note + ", input-output INT16"
        except Exception as error:
            # Catat untuk Soal 4b, lalu coba input-output float. Bagian
            # dalamnya tetap aktivasi INT16 dan bobot INT8.
            note = f"input-output INT16 gagal ({type(error).__name__}: {error}); " \
                   "dipakai input-output float"
            print("Catatan konversi 16x8:", note)
            converter = tf.lite.TFLiteConverter.from_keras_model(model)
            converter.optimizations = [tf.lite.Optimize.DEFAULT]
            converter.representative_dataset = representative_dataset
            converter.target_spec.supported_ops = [
                tf.lite.OpsSet.EXPERIMENTAL_TFLITE_BUILTINS_ACTIVATIONS_INT16_WEIGHTS_INT8
            ]
    else:
        raise ValueError(mode)
    tflite_model = converter.convert()
    output_path.write_bytes(tflite_model)
    return note


model_paths = {
    "Conv1D float32": MODEL_DIR / "conv1d_float32.tflite",
    "SeparableConv1D float32": MODEL_DIR / "ucihar_separable_float32.tflite",
    "SeparableConv1D 8x8": MODEL_DIR / "ucihar_separable_int8x8.tflite",
    "SeparableConv1D 16x8": MODEL_DIR / "ucihar_separable_int16x8.tflite",
}
conversion_notes = {}
conversion_notes["Conv1D float32"] = convert_model(
    conv_model, "float32", model_paths["Conv1D float32"]
)
conversion_notes["SeparableConv1D float32"] = convert_model(
    separable_model, "float32", model_paths["SeparableConv1D float32"]
)
conversion_notes["SeparableConv1D 8x8"] = convert_model(
    separable_model, "int8x8", model_paths["SeparableConv1D 8x8"]
)
conversion_notes["SeparableConv1D 16x8"] = convert_model(
    separable_model, "int16x8", model_paths["SeparableConv1D 16x8"]
)
print(json.dumps(conversion_notes, indent=2, ensure_ascii=False))
with open(RESULT_DIR / "catatan_konversi.json", "w", encoding="utf-8") as file:
    json.dump(conversion_notes, file, indent=2, ensure_ascii=False)

# %%
def tflite_predict(model_path, x):
    interpreter = tf.lite.Interpreter(model_path=str(model_path))
    interpreter.allocate_tensors()
    input_detail = interpreter.get_input_details()[0]
    output_detail = interpreter.get_output_details()[0]
    probabilities = []
    for sample in x:
        batch = sample[None].astype(np.float32)
        if input_detail["dtype"] != np.float32:
            scale, zero_point = input_detail["quantization"]
            info = np.iinfo(input_detail["dtype"])
            batch = np.clip(
                np.round(batch / scale + zero_point), info.min, info.max
            ).astype(input_detail["dtype"])
        interpreter.set_tensor(input_detail["index"], batch)
        interpreter.invoke()
        output = interpreter.get_tensor(output_detail["index"]).astype(np.float32)
        if output_detail["dtype"] != np.float32:
            scale, zero_point = output_detail["quantization"]
            output = (output - zero_point) * scale
        probabilities.append(output[0])
    return np.asarray(probabilities)


def tflite_latency_ms(model_path, sample, repeats=200, warmup=20):
    interpreter = tf.lite.Interpreter(model_path=str(model_path))
    interpreter.allocate_tensors()
    input_detail = interpreter.get_input_details()[0]
    batch = sample[None].astype(np.float32)
    if input_detail["dtype"] != np.float32:
        scale, zero_point = input_detail["quantization"]
        info = np.iinfo(input_detail["dtype"])
        batch = np.clip(
            np.round(batch / scale + zero_point), info.min, info.max
        ).astype(input_detail["dtype"])
    times = []
    for i in range(warmup + repeats):
        start = time.perf_counter()
        interpreter.set_tensor(input_detail["index"], batch)
        interpreter.invoke()
        elapsed = (time.perf_counter() - start) * 1000
        if i >= warmup:
            times.append(elapsed)
    return float(np.median(times))


# Perkiraan tensor aktivasi terbesar: keluaran konvolusi pertama 128 x 32.
largest_activation_elements = WINDOW * ARCHITECTURE[0][0]
sram_estimate_kb = {
    "Conv1D float32": largest_activation_elements * 4 / 1024,
    "SeparableConv1D float32": largest_activation_elements * 4 / 1024,
    "SeparableConv1D 8x8": largest_activation_elements * 1 / 1024,
    "SeparableConv1D 16x8": largest_activation_elements * 2 / 1024,
}

rows = []
recall_rows = {}
probabilities_by_model = {}
parameter_counts = {
    "Conv1D float32": conv_model.count_params(),
    "SeparableConv1D float32": separable_model.count_params(),
    "SeparableConv1D 8x8": separable_model.count_params(),
    "SeparableConv1D 16x8": separable_model.count_params(),
}
mac_counts = {
    "Conv1D float32": int(theory["MAC Conv1D"].sum()),
    "SeparableConv1D float32": int(theory["MAC Separable"].sum()),
    "SeparableConv1D 8x8": int(theory["MAC Separable"].sum()),
    "SeparableConv1D 16x8": int(theory["MAC Separable"].sum()),
}

for name, path in model_paths.items():
    probabilities = tflite_predict(path, X_test)
    probabilities_by_model[name] = probabilities
    prediction = np.argmax(probabilities, axis=1)
    rows.append(
        {
            "Model": name,
            "Parameter": parameter_counts[name],
            "MAC konvolusi": mac_counts[name],
            "Ukuran berkas (KB)": path.stat().st_size / 1024,
            "macro-F1": f1_score(y_test, prediction, average="macro", zero_division=0),
            "Latensi median PC (ms/sampel)": tflite_latency_ms(path, X_test[0]),
            "Perkiraan SRAM aktivasi terbesar (KB)": sram_estimate_kb[name],
        }
    )
    recall_rows[name] = recall_score(
        y_test, prediction, average=None, labels=np.arange(len(LABELS)),
        zero_division=0,
    )

results = pd.DataFrame(rows)
display(results.round(4))
results.to_csv(RESULT_DIR / "tabel_hasil_empat_model.csv", index=False)

recall_table = pd.DataFrame(recall_rows, index=LABELS)
recall_table.index.name = "Kelas"
display(recall_table.round(4))
recall_table.to_csv(RESULT_DIR / "recall_per_kelas.csv")

# %%
# Gambar 4: Confusion matrix model dasar pada data uji.
conv_prediction = np.argmax(probabilities_by_model["Conv1D float32"], axis=1)
fig, ax = plt.subplots(figsize=(7, 6))
ConfusionMatrixDisplay(
    confusion_matrix(y_test, conv_prediction), display_labels=LABELS
).plot(ax=ax, cmap="Blues", colorbar=True, xticks_rotation=30)
ax.set_title("Gambar 4. Confusion matrix Conv1D float32")
fig.tight_layout()
fig.savefig(FIGURE_DIR / "gambar4_confusion_matrix.png", dpi=200)
plt.show()

# Gambar 5: macro-F1 dan ukuran berkas empat model.
fig, axes = plt.subplots(1, 2, figsize=(11, 4))
short_names = ["Conv1D\nfloat32", "Separable\nfloat32", "Separable\n8x8", "Separable\n16x8"]
axes[0].bar(short_names, results["macro-F1"], hatch=["", "//", "\\\\", ".."])
axes[0].set_ylabel("macro-F1")
axes[0].set_ylim(0, 1)
axes[1].bar(short_names, results["Ukuran berkas (KB)"], hatch=["", "//", "\\\\", ".."])
axes[1].set_ylabel("Ukuran berkas (KB)")
for ax in axes:
    ax.grid(axis="y", alpha=0.3)
fig.suptitle("Gambar 5. macro-F1 dan ukuran berkas empat model")
fig.tight_layout()
fig.savefig(FIGURE_DIR / "gambar5_f1_ukuran.png", dpi=200)
plt.show()

# Galat kuantisasi terhadap probabilitas float32 model separable.
float_probabilities = probabilities_by_model["SeparableConv1D float32"]
error_rows = []
fig, ax = plt.subplots(figsize=(8, 4))
for name, style in [("SeparableConv1D 8x8", "-"), ("SeparableConv1D 16x8", "--")]:
    absolute_error = np.abs(probabilities_by_model[name] - float_probabilities)
    error_rows.append(
        {
            "Model": name,
            "MAE probabilitas": float(absolute_error.mean()),
            "Galat maksimum": float(absolute_error.max()),
            "Persentil 95": float(np.percentile(absolute_error, 95)),
        }
    )
    ax.hist(
        absolute_error.ravel(), bins=40, histtype="step", linestyle=style,
        linewidth=2, label=name,
    )
ax.set_xlabel("Galat absolut probabilitas terhadap float32")
ax.set_ylabel("Jumlah keluaran")
ax.grid(alpha=0.3)
ax.legend()
ax.set_title("Gambar 6. Histogram galat kuantisasi")
fig.tight_layout()
fig.savefig(FIGURE_DIR / "gambar6_galat_kuantisasi.png", dpi=200)
plt.show()

quantization_errors = pd.DataFrame(error_rows)
display(quantization_errors.round(6))
quantization_errors.to_csv(RESULT_DIR / "galat_kuantisasi.csv", index=False)

# Gambar 7: Trade-off macro-F1 terhadap ukuran berkas.
fig, ax = plt.subplots(figsize=(7, 5))
markers = ["o", "s", "^", "D"]
for (_, row), marker in zip(results.iterrows(), markers):
    ax.scatter(row["Ukuran berkas (KB)"], row["macro-F1"], s=110, marker=marker,
               label=row["Model"])
    ax.annotate(
        row["Model"], (row["Ukuran berkas (KB)"], row["macro-F1"]),
        textcoords="offset points", xytext=(6, 6), fontsize=8,
    )
ax.set_xlabel("Ukuran berkas (KB)")
ax.set_ylabel("macro-F1")
ax.grid(alpha=0.3)
ax.legend(fontsize=8)
ax.set_title("Gambar 7. Trade-off macro-F1 terhadap ukuran berkas")
fig.tight_layout()
fig.savefig(FIGURE_DIR / "gambar7_tradeoff.png", dpi=200)
plt.show()

# %% [markdown]
# ## Soal 5: Bahan analisis
#
# Isi analisis dari tabel hasil eksekusi kelompok sendiri:
#
# - 5a: Selisih macro-F1 float32 ke 8x8 dan ke 16x8. Nilai apakah
#   kenaikan 16x8 sepadan dengan SRAM aktivasi dua kali 8x8.
# - 5b: Kelas dengan penurunan recall terbesar. Kaitkan dengan kemiripan
#   sinyal, misalnya duduk vs berdiri yang sama-sama hampir diam dan
#   dibedakan terutama oleh orientasi gravitasi.
# - 5c: Tensor aktivasi terbesar adalah keluaran konvolusi pertama,
#   `128 x 32 = 4.096` elemen. Perkiraannya 4 KB pada 8x8 dan 8 KB pada
#   16x8, belum termasuk tensor masukan, keluaran, dan ruang kerja
#   interpreter. Keduanya jauh di bawah 256 KB untuk arsitektur ini.
# - 5d: Bandingkan penghematan teori separable dengan ukuran berkas dan
#   latensi nyata. Latensi PC dapat tidak sebanding karena overhead
#   interpreter dan kernel depthwise pada CPU.
# - 5e: Rekomendasi untuk SRAM 256 KB harus menyebut angka macro-F1,
#   ukuran berkas, dan perkiraan SRAM dari tabel, bukan dugaan umum.

# %%
print(results.to_string(index=False))
print("\nRecall per kelas:")
print(recall_table.round(4).to_string())
print("\nGalat kuantisasi:")
print(quantization_errors.to_string(index=False))

# %% [markdown]
# ## Uji lapangan dengan HP, cara paling murah
#
# Cara ini tidak membeli alat apa pun:
#
# 1. Pasang aplikasi perekam sensor, misalnya phyphox atau Sensor Logger.
# 2. Rekam akselerometer dan giroskop bersamaan, target 50 Hz.
# 3. HP diletakkan di pinggang dengan posisi dan orientasi yang dicatat,
#    meniru posisi UCI HAR. HP di saku menghasilkan distribusi berbeda.
# 4. Ekspor CSV, lalu samakan nama kolomnya menjadi:
#    `timestamp_s, acc_x_ms2, acc_y_ms2, acc_z_ms2, gyro_x_rads,
#    gyro_y_rads, gyro_z_rads`.
# 5. Jalankan fungsi di bawah. Fungsi menginterpolasi ke 50 Hz, membagi
#    akselerasi dengan 9,80665, memotong jendela 128 sampel dengan geser
#    64, menormalisasi dengan statistik data fit, lalu menjalankan model
#    8x8.
#
# Hasil HP dilaporkan sebagai uji lapangan terpisah, misalnya 5 jendela
# per aktivitas. Jangan dicampur dengan data uji resmi dan jangan dipakai
# untuk kalibrasi atau memilih model.

# %%
def prediksi_csv_hp(csv_path, model_path=model_paths["SeparableConv1D 8x8"]):
    data = pd.read_csv(csv_path)
    required = [
        "timestamp_s", "acc_x_ms2", "acc_y_ms2", "acc_z_ms2",
        "gyro_x_rads", "gyro_y_rads", "gyro_z_rads",
    ]
    missing = [column for column in required if column not in data.columns]
    if missing:
        raise ValueError(f"Kolom CSV belum lengkap: {missing}")

    data = data.sort_values("timestamp_s").dropna(subset=required)
    start = float(data["timestamp_s"].iloc[0])
    end = float(data["timestamp_s"].iloc[-1])
    uniform_time = np.arange(start, end, 1.0 / FS_HZ)
    if len(uniform_time) < WINDOW:
        raise ValueError("Rekaman HP kurang dari 2,56 detik.")

    columns = required[1:]
    resampled = np.column_stack(
        [
            np.interp(uniform_time, data["timestamp_s"].to_numpy(),
                      data[column].to_numpy())
            for column in columns
        ]
    ).astype(np.float32)
    resampled[:, :3] /= 9.80665  # m/s^2 menjadi g, sama seperti UCI HAR.

    windows = np.stack(
        [
            resampled[start:start + WINDOW]
            for start in range(0, len(resampled) - WINDOW + 1, 64)
        ]
    )
    probabilities = tflite_predict(model_path, normalize(windows))
    prediction = np.argmax(probabilities, axis=1)
    summary = pd.Series(prediction).value_counts().sort_index()
    print("Prediksi per jendela:")
    for class_id, count in summary.items():
        print(f"- {LABELS[class_id]}: {count} jendela")
    return windows, probabilities, prediction


# Contoh pemakaian setelah CSV HP tersedia:
# windows_hp, probabilitas_hp, prediksi_hp = prediksi_csv_hp("rekaman_hp.csv")

# %% [markdown]
# ## Soal 6: Keterulangan
#
# - Seed: 42.
# - Versi Python, TensorFlow, NumPy, dan pandas tercetak di sel pertama.
# - Urutan menjalankan: seluruh notebook dari atas sampai bawah.
# - Berkas model wajib berada di `models/` dengan akhiran
#   `_float32.tflite`, `_int8x8.tflite`, dan `_int16x8.tflite`.
# - Data mentah tidak diunggah ke GitHub. Notebook mengunduhnya dari UCI.
# - Nyatakan penggunaan alat bantu AI pada laporan sesuai ketentuan soal.
