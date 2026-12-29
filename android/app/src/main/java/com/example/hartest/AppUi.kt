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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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

private fun decD(value: Double, digits: Int): String =
    String.format(Locale.US, "%.${digits}f", value).replace('.', ',')

private fun sizeText(bytes: Int): String = dec(bytes / 1024f, 1) + " KB"

private fun pct(value: Float): String = dec(value, 1) + "%"

enum class HarTab { UJI, RINGKASAN, PANDUAN }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HarApp(
    ui: UiState,
    onSelectModel: (ModelSpec) -> Unit,
    onSelectTruth: (Int) -> Unit,
    onTargetChange: (String) -> Unit,
    onTargetStep: (Int) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onResetSession: () -> Unit,
    onResetSummary: () -> Unit,
    onExport: () -> Unit,
    initialTab: HarTab = HarTab.UJI,
) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    var confirmReset by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("HAR Field Test", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text(
                            "${ui.model.name} · target ${ui.target?.toString() ?: "-"} jendela",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        bottomBar = {
            Column {
                if (tab == HarTab.UJI) {
                    RunBar(ui = ui, onStart = onStart, onStop = onStop, onResetSession = onResetSession)
                }
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == HarTab.UJI,
                        onClick = { tab = HarTab.UJI },
                        icon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                        label = { Text("Uji") },
                    )
                    NavigationBarItem(
                        selected = tab == HarTab.RINGKASAN,
                        onClick = { tab = HarTab.RINGKASAN },
                        icon = { Icon(Icons.Filled.List, contentDescription = null) },
                        label = { Text("Ringkasan") },
                    )
                    NavigationBarItem(
                        selected = tab == HarTab.PANDUAN,
                        onClick = { tab = HarTab.PANDUAN },
                        icon = { Icon(Icons.Filled.Info, contentDescription = null) },
                        label = { Text("Panduan") },
                    )
                }
            }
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
            when (tab) {
                HarTab.UJI -> TestTab(ui, onSelectModel, onSelectTruth, onTargetChange, onTargetStep)
                HarTab.RINGKASAN -> SummaryTab(ui, onExport = onExport, onResetSummary = { confirmReset = true })
                HarTab.PANDUAN -> GuideTab()
            }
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
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Batal") } },
        )
    }
}

@Composable
private fun RunBar(ui: UiState, onStart: () -> Unit, onStop: () -> Unit, onResetSession: () -> Unit) {
    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onStart,
                enabled = ui.canStart,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp),
            ) { Text("Mulai", fontSize = 17.sp) }
            OutlinedButton(
                onClick = onStop,
                enabled = ui.busy,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp),
            ) { Text("Berhenti", fontSize = 17.sp) }
            TextButton(
                onClick = onResetSession,
                modifier = Modifier.widthIn(min = 48.dp),
                enabled = !ui.running,
            ) { Text("Reset", fontSize = 13.sp, maxLines = 2) }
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

/* ---------------- Tab Uji ---------------- */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TestTab(
    ui: UiState,
    onSelectModel: (ModelSpec) -> Unit,
    onSelectTruth: (Int) -> Unit,
    onTargetChange: (String) -> Unit,
    onTargetStep: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ModelSection(ui, onSelectModel)
        TruthSection(ui, onSelectTruth)
        TargetSection(ui, onTargetChange, onTargetStep)
        if (ui.phase == Phase.COUNTDOWN) CountdownCard(ui) else PredictionCard(ui)
        ProbabilityCard(ui)
        OrientationCard(ui)
        ProgressCard(ui)
    }
}

@Composable
private fun ModelSection(ui: UiState, onSelectModel: (ModelSpec) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader("Model", if (ui.busy) "Terkunci selama sesi berjalan" else "Pilih satu model per sesi")
        Models.all.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                pair.forEach { spec ->
                    ModelTile(
                        spec = spec,
                        selected = ui.model == spec,
                        enabled = !ui.busy,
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
            if (ui.busy) "Terkunci selama sesi berjalan" else "Ground truth untuk sesi ini",
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Preprocess.LABELS.forEachIndexed { index, label ->
                FilterChip(
                    selected = ui.truth == index,
                    onClick = { onSelectTruth(index) },
                    enabled = !ui.busy,
                    label = { Text(label, fontSize = 14.sp) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TargetSection(ui: UiState, onTargetChange: (String) -> Unit, onTargetStep: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            "Target jendela per sesi",
            if (ui.busy) "Terkunci selama sesi berjalan" else "Sesi berhenti otomatis tepat pada target",
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SessionTarget.PRESETS.forEach { preset ->
                FilterChip(
                    selected = ui.target == preset,
                    onClick = { onTargetChange(preset.toString()) },
                    enabled = !ui.busy,
                    label = { Text("$preset", fontSize = 14.sp) },
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { onTargetStep(-1) },
                enabled = !ui.busy,
                modifier = Modifier.size(48.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) { Text("−", fontSize = 20.sp) }
            OutlinedTextField(
                value = ui.targetInput,
                onValueChange = onTargetChange,
                enabled = !ui.busy,
                singleLine = true,
                isError = !ui.targetValid,
                label = { Text("Custom") },
                supportingText = {
                    Text(
                        if (ui.targetValid) {
                            "≈ ${decD(ui.durationSeconds ?: 0.0, 2)} detik per sesi"
                        } else {
                            "1 sampai ${SessionTarget.MAX} jendela"
                        },
                        fontSize = 12.sp,
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            )
            OutlinedButton(
                onClick = { onTargetStep(1) },
                enabled = !ui.busy,
                modifier = Modifier.size(48.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) { Text("+", fontSize = 20.sp) }
        }
    }
}

@Composable
private fun CountdownCard(ui: UiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Bersiap. Pasang HP di pinggang", fontSize = 14.sp)
            Text(
                "${ui.countdownLeft}",
                fontSize = 64.sp,
                fontWeight = FontWeight.Bold,
            )
            Text("Perekaman mulai otomatis, buffer dikosongkan dulu.", fontSize = 13.sp, textAlign = TextAlign.Center)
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
                "Mentah jendela terakhir: " + (if (ui.raw >= 0) Preprocess.LABELS[ui.raw] else "-"),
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
        !ui.hasReading -> MaterialTheme.colorScheme.onSurfaceVariant to
            "Menunggu data. Indikator aktif saat hitung mundur dan sesi berjalan"
        !upright -> MaterialTheme.colorScheme.onSurfaceVariant to "Orientasi tidak dicek untuk aktivitas ini"
        level == Orientation.Level.READY -> Green to "Orientasi siap (acc_x ≥ 0,80 g, |acc_z| ≤ 0,35 g)"
        level == Orientation.Level.WRONG -> MaterialTheme.colorScheme.error to
            "Putar HP, bagian atas menghadap kiri dan layar menghadap keluar"
        else -> Amber to "Orientasi kurang tegak (acc_x 0,60 sampai 0,80 g atau |acc_z| > 0,35 g)"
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
                            .size(10.dp)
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
        }
    }
}

@Composable
private fun ProgressCard(ui: UiState) {
    val target = ui.target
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
            if (target != null) {
                Text("Jendela ${ui.windows} dari $target", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(
                    progress = { (ui.windows.toFloat() / target).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp),
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 2.dp))
            InfoRow("Benar (mentah)", "${ui.sessionRawCorrect}/${ui.sessionWindows} (${pctOf(ui.sessionRawCorrect, ui.sessionWindows)})")
            InfoRow(
                "Benar (terhaluskan)",
                "${ui.sessionSmoothCorrect}/${ui.sessionWindows} (${pctOf(ui.sessionSmoothCorrect, ui.sessionWindows)})",
            )
            InfoRow("Sisa waktu perkiraan", if (ui.running) "${decD(ui.remainingSeconds, 1)} detik" else "-")
            InfoRow("Latensi terakhir", "${dec(ui.latencyMs, 1)} ms")
            InfoRow("Sampling", "acc ${dec(ui.accelHz, 1)} Hz · giro ${dec(ui.gyroHz, 1)} Hz")
            InfoRow("Status sesi", if (ui.sessionComplete) "lengkap" else if (ui.sessionWindows > 0) "tidak lengkap" else "-")
            InfoRow("Baris catatan", "${ui.rows}")
        }
    }
}

private fun pctOf(correct: Int, total: Int): String =
    if (total == 0) "-" else dec(100f * correct / total, 1) + "%"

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

/* ---------------- Tab Ringkasan ---------------- */

@Composable
private fun SummaryTab(ui: UiState, onExport: () -> Unit, onResetSummary: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChecklistSection(ui)
        SummarySection(ui)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onExport,
                enabled = ui.rows > 0,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
            ) { Text("Ekspor CSV", fontSize = 15.sp) }
            OutlinedButton(
                onClick = onResetSummary,
                enabled = ui.rows > 0,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
            ) { Text("Reset ringkasan", fontSize = 15.sp, maxLines = 2) }
        }
    }
}

@Composable
private fun ChecklistSection(ui: UiState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            "Daftar periksa protokol 4 model x 6 aktivitas",
            "Target ${ui.target?.toString() ?: "-"} jendela per sesi",
        )
        if (ui.checklist.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Belum ada sesi yang tercatat.",
                    modifier = Modifier.padding(14.dp),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            ui.checklist.groupBy { it.modelFile }.forEach { (_, entries) ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(entries.first().modelName, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        entries.forEach { entry ->
                            val (color, text) = when (entry.status) {
                                ChecklistStatus.LENGKAP -> Green to "lengkap"
                                ChecklistStatus.TIDAK_LENGKAP -> Amber to "tidak lengkap (${entry.windows} jendela)"
                                ChecklistStatus.BELUM -> MaterialTheme.colorScheme.onSurfaceVariant to "belum"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .background(color, CircleShape),
                                )
                                Text(
                                    Preprocess.LABELS[entry.truth],
                                    modifier = Modifier.weight(1f),
                                    fontSize = 14.sp,
                                )
                                Text(text, fontSize = 13.sp, color = color)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummarySection(ui: UiState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            "Perbandingan per model",
            "Hanya sesi lengkap dengan target ${ui.target?.toString() ?: "-"} jendela",
        )
        if (ui.summary.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Belum ada sesi lengkap pada target ini.",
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

/* ---------------- Tab Panduan ---------------- */

@Composable
private fun GuideTab() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GuideCard("Cara memasang HP") {
            Text(
                "1. HP di pinggang (sabuk), tegak.\n" +
                    "2. Panah atas HP menghadap kiri.\n" +
                    "3. Layar HP menghadap keluar, menjauhi badan.\n" +
                    "4. Setelah menekan Mulai, ada hitung mundur 5 detik untuk memasang HP " +
                    "dan membuang gerakan transisi. Perekaman dimulai dari buffer kosong.",
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
        GuideCard("Target nilai akselerasi") {
            Text(
                "Target Berdiri (data latih): x +1,00 g · y -0,16 g · z -0,03 g.\n" +
                    "Hijau: acc_x ≥ 0,80 g dan |acc_z| ≤ 0,35 g.\n" +
                    "Kuning: acc_x 0,60 sampai 0,80 g atau |acc_z| 0,35 sampai 0,60 g.\n" +
                    "Merah: acc_x < 0,60 g (termasuk negatif). HP belum tegak, hasil tidak sah.\n" +
                    "Aktivitas Duduk dan Berbaring tidak diwarnai merah karena acc_x kecil itu normal.",
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
        GuideCard("Urutan pengujian yang adil") {
            Text(
                "Gunakan target jendela yang sama untuk semua model, misalnya 20 jendela " +
                    "(≈26,88 detik per sesi). Lakukan satu aktivitas untuk keempat model " +
                    "berurutan tanpa mengubah posisi HP, lalu lanjut aktivitas berikutnya.\n\n" +
                    "Contoh: Berdiri 20 jendela untuk Conv1D float32, Separable float32, " +
                    "Separable 8x8, Separable 16x8; setelah itu Berjalan untuk keempat model, " +
                    "dan seterusnya sampai 4 x 6 = 24 sesi lengkap. Daftar periksa di tab " +
                    "Ringkasan menandai kombinasi yang belum lengkap.",
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
        GuideCard("Empat model yang dibandingkan") {
            Text(
                "1. Conv1D float32: model dasar, input/output float32, berkas terbesar.\n" +
                    "2. Separable float32: depthwise separable convolution, float32, jauh lebih kecil.\n" +
                    "3. Separable 8x8: bobot dan aktivasi INT8; input dinormalisasi lalu dikuantisasi " +
                    "ke INT8 (skala 0,077849, zero point -23).\n" +
                    "4. Separable 16x8: bobot INT8, aktivasi INT16 (skala input 0,0003053, zero point 0).\n\n" +
                    "Keempatnya memakai sinyal dan praproses yang sama: 50 Hz, jendela 128 sampel, " +
                    "geser 64, kanal acc_x, acc_y, acc_z, gyro_x, gyro_y, gyro_z.",
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
        GuideCard("Ekspor dan etika data") {
            Text(
                "CSV di tab Ringkasan berisi id_sesi, target_jendela, nomor_jendela, dan " +
                    "status_sesi, termasuk probabilitas mentah dan terhaluskan. Sesi yang " +
                    "dibatalkan sebelum target ditandai tidak_lengkap dan tidak ikut " +
                    "perbandingan. Angka laporan harus berasal dari eksekusi kelompok sendiri.",
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
    }
}

@Composable
private fun GuideCard(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

/* ---------------- Preview tanpa sensor ---------------- */

private fun previewProbs(vararg values: Float) = FloatArray(Preprocess.LABELS.size) { values[it] }

private fun previewSummary() = listOf(
    SummaryRow("Conv1D float32", "conv1d_float32.tflite", 155_480, 4, 20, 20, 14, 17, 0.9f),
    SummaryRow("Separable float32", "ucihar_separable_float32.tflite", 55_144, 4, 20, 20, 15, 18, 0.8f),
    SummaryRow("Separable 8x8", "ucihar_separable_int8x8.tflite", 29_552, 4, 20, 20, 15, 18, 0.6f),
    SummaryRow("Separable 16x8", "ucihar_separable_int16x8.tflite", 34_120, 4, 20, 20, 16, 19, 3.3f),
)

private fun previewChecklist(): List<ChecklistEntry> = Models.all.flatMap { spec ->
    Preprocess.LABELS.indices.map { truth ->
        val status = when {
            spec.asset == "conv1d_float32.tflite" && truth == 4 -> ChecklistStatus.LENGKAP
            spec.asset == "conv1d_float32.tflite" && truth == 0 -> ChecklistStatus.TIDAK_LENGKAP
            truth == 4 -> ChecklistStatus.LENGKAP
            else -> ChecklistStatus.BELUM
        }
        ChecklistEntry(
            spec.name,
            spec.asset,
            truth,
            status,
            if (status == ChecklistStatus.LENGKAP) 20 else if (status == ChecklistStatus.TIDAK_LENGKAP) 7 else 0,
        )
    }
}

@Composable
private fun PreviewShell(state: UiState, initialTab: HarTab = HarTab.UJI) {
    HarTheme {
        HarApp(
            ui = state,
            initialTab = initialTab,
            onSelectModel = {},
            onSelectTruth = {},
            onTargetChange = {},
            onTargetStep = {},
            onStart = {},
            onStop = {},
            onResetSession = {},
            onResetSummary = {},
            onExport = {},
        )
    }
}

@Preview(name = "Uji siap", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewReady() = PreviewShell(UiState(targetInput = "20"))

@Preview(name = "Uji hitung mundur", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewCountdown() = PreviewShell(
    UiState(
        model = Models.all[2],
        truth = 4,
        targetInput = "20",
        phase = Phase.COUNTDOWN,
        countdownLeft = 3,
        status = "Mulai merekam dalam 3 detik.",
        acc = floatArrayOf(0.97f, -0.14f, -0.02f),
    ),
)

@Preview(name = "Uji berjalan", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewRunning() = PreviewShell(
    UiState(
        model = Models.all[2],
        truth = 4,
        targetInput = "20",
        phase = Phase.RUNNING,
        status = "Jendela 7 dari 20",
        buffers = 37,
        windows = 7,
        raw = 4,
        smoothed = 4,
        probs = previewProbs(0.01f, 0.02f, 0.01f, 0.03f, 0.88f, 0.05f),
        latencyMs = 0.6f,
        accelHz = 50.1f,
        gyroHz = 50.0f,
        acc = floatArrayOf(0.97f, -0.14f, -0.02f),
        sessionWindows = 7,
        sessionRawCorrect = 5,
        sessionSmoothCorrect = 6,
        rows = 7,
    ),
)

@Preview(name = "Uji selesai", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewFinished() = PreviewShell(
    UiState(
        model = Models.all[1],
        truth = 4,
        targetInput = "20",
        phase = Phase.FINISHED,
        status = "Sesi lengkap: 20 dari 20 jendela. Ganti model untuk sesi berikutnya.",
        windows = 20,
        raw = 4,
        smoothed = 4,
        probs = previewProbs(0.02f, 0.03f, 0.02f, 0.05f, 0.83f, 0.05f),
        latencyMs = 0.8f,
        accelHz = 50.1f,
        gyroHz = 49.9f,
        acc = floatArrayOf(0.94f, -0.18f, -0.04f),
        sessionWindows = 20,
        sessionRawCorrect = 15,
        sessionSmoothCorrect = 18,
        sessionComplete = true,
        rows = 20,
    ),
)

@Preview(name = "Ringkasan terisi", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewSummaryTab() = PreviewShell(
    state = UiState(
        model = Models.all[1],
        truth = 4,
        targetInput = "20",
        phase = Phase.FINISHED,
        status = "Sesi lengkap: 20 dari 20 jendela.",
        windows = 20,
        sessionWindows = 20,
        sessionComplete = true,
        rows = 87,
        summary = previewSummary(),
        checklist = previewChecklist(),
    ),
    initialTab = HarTab.RINGKASAN,
)
