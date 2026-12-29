package com.example.hartest

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private val Green = Color(0xFF2E7D32)
private val Amber = Color(0xFFB26A00)

private fun dec(value: Float, digits: Int): String =
    String.format(Locale.US, "%.${digits}f", value).replace('.', ',')

private fun sizeText(bytes: Int): String = dec(bytes / 1024f, 1) + " KB"

private fun pct(value: Float): String = dec(value, 1) + "%"

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HarApp(
    ui: UiState,
    onSelectModel: (ModelSpec) -> Unit,
    onSelectTruth: (Int) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onResetSession: () -> Unit,
    onResetSummary: () -> Unit,
    onExport: () -> Unit,
) {
    var confirmReset by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("HAR Field Test", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        bottomBar = {
            ActionBar(
                ui = ui,
                onStart = onStart,
                onStop = onStop,
                onResetSession = onResetSession,
                onExport = onExport,
                onResetSummary = { confirmReset = true },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ui.error?.let {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Text(
                        "Galat: $it",
                        modifier = Modifier.padding(12.dp),
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }

            ModelSection(ui, onSelectModel)
            TruthSection(ui, onSelectTruth)
            PredictionCard(ui)
            ProbabilityCard(ui)
            OrientationCard(ui)
            SessionCard(ui)
            SummarySection(ui)
            Spacer(Modifier.height(4.dp))
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Hapus ringkasan?") },
            text = {
                Text(
                    "Semua catatan sesi yang sudah dijalankan (${ui.rows} baris) akan dihapus. " +
                        "Ekspor CSV dulu bila masih dibutuhkan.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    onResetSummary()
                }) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("Batal") }
            },
        )
    }
}

@Composable
private fun ActionBar(
    ui: UiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onResetSession: () -> Unit,
    onExport: () -> Unit,
    onResetSummary: () -> Unit,
) {
    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onStart,
                    enabled = !ui.running,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                ) { Text("Mulai", fontSize = 17.sp) }
                Button(
                    onClick = onStop,
                    enabled = ui.running,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                ) { Text("Berhenti", fontSize = 17.sp) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onResetSession, modifier = Modifier.weight(1f)) {
                    Text("Reset sesi", fontSize = 13.sp, maxLines = 2)
                }
                TextButton(onClick = onExport, enabled = ui.rows > 0, modifier = Modifier.weight(1f)) {
                    Text("Ekspor CSV", fontSize = 13.sp, maxLines = 2)
                }
                TextButton(onClick = onResetSummary, enabled = ui.rows > 0, modifier = Modifier.weight(1f)) {
                    Text("Reset ringkasan", fontSize = 13.sp, maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, hint: String? = null) {
    Column {
        Text(
            title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
        if (hint != null) {
            Text(hint, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ModelSection(ui: UiState, onSelectModel: (ModelSpec) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader("Model", if (ui.running) "Terkunci selama sesi berjalan" else "Pilih satu model per sesi")
        Models.all.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                pair.forEach { spec ->
                    ModelTile(
                        spec = spec,
                        selected = ui.model == spec,
                        enabled = !ui.running,
                        onClick = { onSelectModel(spec) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ModelTile(
    spec: ModelSpec,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .heightIn(min = 78.dp)
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.primaryContainer else colors.surfaceVariant.copy(alpha = 0.35f),
        border = if (selected) {
            BorderStroke(2.dp, colors.primary)
        } else {
            BorderStroke(1.dp, colors.outlineVariant)
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                spec.name,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            )
            Text(
                sizeText(spec.sizeBytes),
                fontSize = 13.sp,
                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            )
            if (selected) {
                Text(
                    "Aktif",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) colors.primary else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TruthSection(ui: UiState, onSelectTruth: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            "Aktivitas sebenarnya",
            if (ui.running) "Terkunci selama sesi berjalan" else "Ground truth untuk sesi ini",
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Preprocess.LABELS.forEachIndexed { index, label ->
                FilterChip(
                    selected = ui.truth == index,
                    onClick = { onSelectTruth(index) },
                    enabled = !ui.running,
                    label = { Text(label, fontSize = 14.sp) },
                )
            }
        }
    }
}

@Composable
private fun PredictionCard(ui: UiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Prediksi terhaluskan (rata-rata 5 jendela)", fontSize = 13.sp)
            Text(
                text = if (ui.smoothed >= 0) Preprocess.LABELS[ui.smoothed] else "Belum ada prediksi",
                fontSize = if (ui.smoothed >= 0) 40.sp else 22.sp,
                lineHeight = if (ui.smoothed >= 0) 46.sp else 28.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "Mentah jendela terakhir: " + (if (ui.raw >= 0) Preprocess.LABELS[ui.raw] else "—"),
                fontSize = 16.sp,
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(ui.status, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ProbabilityCard(ui: UiState) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Probabilitas terhaluskan", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Preprocess.LABELS.forEachIndexed { index, label ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        label,
                        modifier = Modifier.width(104.dp),
                        fontSize = 13.sp,
                        maxLines = 2,
                        lineHeight = 16.sp,
                    )
                    LinearProgressIndicator(
                        progress = { ui.probs[index].coerceIn(0f, 1f) },
                        modifier = Modifier
                            .weight(1f)
                            .height(12.dp),
                    )
                    Text(
                        pct(ui.probs[index] * 100f),
                        modifier = Modifier.width(64.dp),
                        fontSize = 13.sp,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun OrientationCard(ui: UiState) {
    val level = Orientation.evaluate(ui.truth, ui.acc[0], ui.acc[2], ui.hasReading)
    val upright = ui.truth in Preprocess.UPRIGHT
    val (color, message) = when {
        !ui.hasReading -> MaterialTheme.colorScheme.onSurfaceVariant to "Menunggu data — mulai sesi untuk membaca orientasi"
        !upright -> MaterialTheme.colorScheme.onSurfaceVariant to "Orientasi tidak dicek untuk aktivitas ini"
        level == Orientation.Level.READY -> Green to "Orientasi siap (acc_x ≥ 0,80 g, |acc_z| ≤ 0,35 g)"
        level == Orientation.Level.WRONG -> MaterialTheme.colorScheme.error to
            "Putar HP, bagian atas menghadap kiri dan layar menghadap keluar"
        else -> Amber to "Orientasi kurang tegak (acc_x 0,60–0,80 g atau |acc_z| > 0,35 g)"
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Orientasi HP", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Surface(
                color = color.copy(alpha = 0.12f),
                contentColor = color,
                shape = RoundedCornerShape(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier
                            .width(10.dp)
                            .height(10.dp)
                            .background(color, CircleShape),
                    )
                    Text(message, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Text(
                "acc rata-rata: x ${dec(ui.acc[0], 2)} g · y ${dec(ui.acc[1], 2)} g · z ${dec(ui.acc[2], 2)} g",
                fontSize = 14.sp,
            )
            Text(
                "Target Berdiri (data latih): x +1,00 g · y -0,16 g · z -0,03 g",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            Text("Cara memasang", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "1. HP di pinggang (sabuk), tegak.\n" +
                    "2. Panah atas HP → menghadap KIRI.\n" +
                    "3. Layar HP → menghadap KELUAR (menjauhi badan).",
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            if (upright && level == Orientation.Level.WRONG && ui.hasReading) {
                Text(
                    "Untuk aktivitas tegak, acc_x harus mendekati +1 g. Nilai sekarang " +
                        "${dec(ui.acc[0], 2)} g, jadi prediksi kemungkinan tidak valid.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun SessionCard(ui: UiState) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Sesi berjalan", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Text(
                "${ui.model.name} + ${Preprocess.LABELS[ui.truth]}",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
            HorizontalDivider(Modifier.padding(vertical = 2.dp))
            InfoRow("Jendela", "${ui.sessionWindows}")
            InfoRow(
                "Benar (mentah)",
                "${ui.sessionRawCorrect}/${ui.sessionWindows} (${pctOf(ui.sessionRawCorrect, ui.sessionWindows)})",
            )
            InfoRow(
                "Benar (terhaluskan)",
                "${ui.sessionSmoothCorrect}/${ui.sessionWindows} (${pctOf(ui.sessionSmoothCorrect, ui.sessionWindows)})",
            )
            InfoRow("Latensi terakhir", "${dec(ui.latencyMs, 1)} ms")
            InfoRow("Sampling", "acc ${dec(ui.accelHz, 1)} Hz · giro ${dec(ui.gyroHz, 1)} Hz")
            InfoRow("Baris catatan", "${ui.rows}")
        }
    }
}

private fun pctOf(correct: Int, total: Int): String =
    if (total == 0) "—" else dec(100f * correct / total, 1) + "%"

@Composable
private fun InfoRow(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun SummarySection(ui: UiState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader("Ringkasan perbandingan", "Urut sesuai urutan model pada spesifikasi")
        if (ui.summary.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Belum ada sesi yang tercatat.",
                    modifier = Modifier.padding(14.dp),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            ui.summary.groupBy { it.modelFile }.forEach { (_, rows) ->
                val first = rows.first()
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "${first.modelName} · ${sizeText(first.sizeBytes)}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        rows.forEach { row ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    Preprocess.LABELS[row.truth],
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "${row.windows} jendela · benar mentah ${row.rawCorrect}/${row.windows} " +
                                        "(${dec(row.rawPct(), 1)}%) · benar terhaluskan ${row.smoothCorrect}/${row.windows} " +
                                        "(${dec(row.smoothPct(), 1)}%) · latensi rata-rata ${dec(row.avgLatencyMs, 1)} ms",
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ---------- Preview tanpa sensor ---------- */

private fun previewProbs(vararg values: Float) = FloatArray(Preprocess.LABELS.size) { values[it] }

private fun previewSummary() = listOf(
    SummaryRow("Conv1D float32", "conv1d_float32.tflite", 155_480, 4, 35, 2, 8, 0.9f),
    SummaryRow("Separable float32", "ucihar_separable_float32.tflite", 55_144, 4, 18, 1, 5, 0.8f),
    SummaryRow("Separable 8x8", "ucihar_separable_int8x8.tflite", 29_552, 4, 67, 4, 21, 0.6f),
    SummaryRow("Separable 16x8", "ucihar_separable_int16x8.tflite", 34_120, 4, 33, 3, 12, 3.3f),
)

@Composable
private fun PreviewShell(state: UiState) {
    MaterialTheme {
        HarApp(
            ui = state,
            onSelectModel = {},
            onSelectTruth = {},
            onStart = {},
            onStop = {},
            onResetSession = {},
            onResetSummary = {},
            onExport = {},
        )
    }
}

@Preview(name = "Belum mulai", showBackground = true, widthDp = 380, heightDp = 900)
@Composable
private fun PreviewIdle() = PreviewShell(UiState())

@Preview(name = "Berjalan dengan prediksi", showBackground = true, widthDp = 380, heightDp = 900)
@Composable
private fun PreviewRunning() = PreviewShell(
    UiState(
        model = Models.all[2],
        truth = 4,
        running = true,
        status = "Berjalan, jendela ke-42",
        buffers = 37,
        windows = 42,
        raw = 4,
        smoothed = 4,
        probs = previewProbs(0.01f, 0.02f, 0.01f, 0.03f, 0.88f, 0.05f),
        latencyMs = 0.6f,
        accelHz = 50.1f,
        gyroHz = 50.0f,
        acc = floatArrayOf(0.97f, -0.14f, -0.02f),
        sessionWindows = 42,
        sessionRawCorrect = 33,
        sessionSmoothCorrect = 38,
        rows = 42,
    ),
)

@Preview(name = "Ringkasan terisi", showBackground = true, widthDp = 380, heightDp = 900)
@Composable
private fun PreviewSummary() = PreviewShell(
    UiState(
        model = Models.all[1],
        truth = 4,
        status = "Dihentikan setelah 35 jendela",
        windows = 35,
        raw = 4,
        smoothed = 4,
        probs = previewProbs(0.02f, 0.03f, 0.02f, 0.05f, 0.83f, 0.05f),
        latencyMs = 0.8f,
        accelHz = 50.1f,
        gyroHz = 49.9f,
        acc = floatArrayOf(0.94f, -0.18f, -0.04f),
        sessionWindows = 35,
        sessionRawCorrect = 24,
        sessionSmoothCorrect = 29,
        rows = 153,
        summary = previewSummary(),
    ),
)
