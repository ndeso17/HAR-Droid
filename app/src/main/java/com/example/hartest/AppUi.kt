package com.example.hartest

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private fun f1(value: Float) = String.format(Locale.US, "%.1f", value)
private fun f2(value: Float) = String.format(Locale.US, "%.2f", value)
private fun pct(value: Float) = "${(value * 100).roundToInt()}%"
private fun kB(bytes: Int) = "${bytes / 1024} KB"

@OptIn(ExperimentalLayoutApi::class)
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("HAR Field Test", fontSize = 22.sp, fontWeight = FontWeight.Bold)

        ui.error?.let {
            Text("Galat: $it", fontSize = 16.sp, color = MaterialTheme.colorScheme.error)
        }

        SectionTitle("Model")
        Models.all.forEach { spec ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !ui.running) { onSelectModel(spec) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = ui.model == spec,
                    onClick = { onSelectModel(spec) },
                    enabled = !ui.running,
                )
                Text(spec.name, fontSize = 17.sp)
                Spacer(Modifier.width(8.dp))
                Text(
                    kB(spec.sizeBytes),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionTitle("Aktivitas sebenarnya")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Preprocess.LABELS.forEachIndexed { index, label ->
                FilterChip(
                    selected = ui.truth == index,
                    onClick = { onSelectTruth(index) },
                    enabled = !ui.running,
                    label = { Text(label, fontSize = 15.sp) },
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onStart, enabled = !ui.running, modifier = Modifier.weight(1f)) {
                Text("Mulai", fontSize = 18.sp)
            }
            Button(onClick = onStop, enabled = ui.running, modifier = Modifier.weight(1f)) {
                Text("Berhenti", fontSize = 18.sp)
            }
        }
        OutlinedButton(onClick = onResetSession, modifier = Modifier.fillMaxWidth()) {
            Text("Reset sesi")
        }

        Text(ui.status, fontSize = 18.sp, fontWeight = FontWeight.Medium)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Prediksi terhaluskan (rata-rata 5 jendela)", fontSize = 13.sp)
                Text(
                    text = if (ui.smoothed >= 0) Preprocess.LABELS[ui.smoothed] else "—",
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Mentah jendela terakhir: " + (if (ui.raw >= 0) Preprocess.LABELS[ui.raw] else "—"),
                    fontSize = 17.sp,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Preprocess.LABELS.forEachIndexed { index, label ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, fontSize = 15.sp, modifier = Modifier.width(104.dp))
                    LinearProgressIndicator(
                        progress = { ui.probs[index].coerceIn(0f, 1f) },
                        modifier = Modifier
                            .weight(1f)
                            .height(14.dp),
                    )
                    Text(pct(ui.probs[index]), fontSize = 15.sp, modifier = Modifier.width(52.dp))
                }
            }
        }

        Text(
            "Latensi ${f1(ui.latencyMs)} ms • sampling acc ${f1(ui.accelHz)} Hz, giro ${f1(ui.gyroHz)} Hz",
            fontSize = 15.sp,
        )
        Text(
            "acc rata-rata: x ${f2(ui.acc[0])} g, y ${f2(ui.acc[1])} g, z ${f2(ui.acc[2])} g",
            fontSize = 15.sp,
        )

        Text(
            "HP di pinggang, bagian atas HP menghadap kiri, layar menghadap keluar. " +
                "Untuk aktivitas tegak, acc_x harus mendekati +1 g.",
            fontSize = 14.sp,
        )
        if (ui.smoothed >= 0 && ui.truth in Preprocess.UPRIGHT && abs(ui.acc[0]) < 0.6f) {
            Text(
                "Peringatan: |acc_x| < 0,6 g pada aktivitas tegak. Orientasi HP kemungkinan tidak sama dengan data latih.",
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Medium,
            )
        }

        HorizontalDivider()
        SectionTitle("Sesi berjalan")
        Text("${ui.model.name} + ${Preprocess.LABELS[ui.truth]}", fontSize = 17.sp, fontWeight = FontWeight.Medium)
        Text("Jendela: ${ui.windows} • total sampel: ${ui.windows * Preprocess.HOP_SAMPLES + ui.buffered}", fontSize = 15.sp)
        Text(
            "Jendela benar: ${ui.sessionCorrect} / ${ui.sessionWindows} " +
                "(${if (ui.sessionWindows == 0) "—" else pct(ui.sessionCorrect.toFloat() / ui.sessionWindows)})",
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
        )
        Text("Baris catatan siap ekspor: ${ui.rows}", fontSize = 14.sp)

        HorizontalDivider()
        SectionTitle("Ringkasan perbandingan")
        if (ui.summary.isEmpty()) {
            Text("Belum ada sesi yang tercatat.", fontSize = 15.sp)
        } else {
            ui.summary.forEach { row ->
                Text(
                    "${row.modelName} (${kB(row.sizeBytes)}) + ${Preprocess.LABELS[row.truth]}\n" +
                        "  ${row.correct}/${row.windows} benar = ${pct(row.accuracyPct / 100f)} • " +
                        "latensi rata-rata ${f1(row.avgLatencyMs)} ms",
                    fontSize = 15.sp,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onExport, enabled = ui.rows > 0, modifier = Modifier.weight(1f)) {
                Text("Ekspor CSV", fontSize = 16.sp)
            }
            OutlinedButton(onClick = { confirmReset = true }, enabled = ui.rows > 0, modifier = Modifier.weight(1f)) {
                Text("Reset ringkasan", fontSize = 16.sp)
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Hapus ringkasan?") },
            text = { Text("Semua catatan sesi yang sudah dijalankan (${ui.rows} baris) akan dihapus. Ekspor CSV dulu bila masih dibutuhkan.") },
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
private fun SectionTitle(text: String) {
    Text(
        text,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
    )
}
