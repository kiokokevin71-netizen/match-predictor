package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.ApplicationSettingsEntity
import com.example.data.db.BacktestRunEntity
import com.example.data.db.CompetitionEntity
import com.example.data.db.FixtureEntity
import com.example.data.db.PredictionEntity
import com.example.data.db.RecommendedSelectionEntity
import com.example.data.db.SettledResultEntity
import com.example.domain.stats.CalibrationAndBacktester
import com.example.ui.components.CalibrationCurveChart
import com.example.ui.components.DualPerformanceLineChart
import com.example.ui.components.GlassPanel
import com.example.ui.components.MetricTile
import com.example.ui.components.StatusBadge
import com.example.ui.theme.CrimsonNegative
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldPositive
import com.example.ui.theme.GraphiteBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun PerformanceCentreScreen(
    predictions: List<PredictionEntity>,
    settledResults: List<SettledResultEntity>,
    fixtures: List<FixtureEntity>,
    selections: List<RecommendedSelectionEntity>,
    competitions: List<CompetitionEntity>,
    backtests: List<BacktestRunEntity>,
    onRunBacktest: (String) -> Unit
) {
    val activeBets = settledResults
        .filter { it.outcomeStatus != "NO_BET_SKIPPED" && it.outcomeStatus != "VOID" }
        .sortedBy { it.settledAtUtc }
    val wonCount = activeBets.count { it.outcomeStatus == "WON" || it.outcomeStatus == "HALF_WON" }
    val accuracy = if (activeBets.isNotEmpty()) wonCount.toDouble() / activeBets.size else 0.0
    val totalProfit = activeBets.sumOf { it.profitUnits }
    val roi = if (activeBets.isNotEmpty()) (totalProfit / activeBets.size) * 100.0 else 0.0
    val avgBrier = if (settledResults.isNotEmpty()) settledResults.map { it.brierScore1x2 }.average() else 0.0
    val avgLogLoss = if (settledResults.isNotEmpty()) settledResults.map { it.logLoss1x2 }.average() else 0.0
    val clvValues = activeBets.mapNotNull { it.clvPercent }

    // Cumulative series for Accuracy & ROI dual-line chart
    val accSeries = mutableListOf<Double>()
    val roiSeries = mutableListOf<Double>()
    val labels = mutableListOf<String>()
    var cumWins = 0
    var cumProfit = 0.0
    activeBets.forEachIndexed { idx, res ->
        if (res.outcomeStatus == "WON" || res.outcomeStatus == "HALF_WON") cumWins++
        cumProfit += res.profitUnits
        val n = idx + 1
        accSeries.add((cumWins.toDouble() / n).coerceIn(0.0, 1.0))
        val curRoiNormalized = (((cumProfit / n) + 0.5) / 1.5).coerceIn(0.0, 1.0)
        roiSeries.add(curRoiNormalized)
        labels.add("#$n")
    }

    var selectedBacktestComp by remember { mutableStateOf(competitions.firstOrNull()?.code ?: "EPL") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassPanel {
                Text("Performance Centre", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Tracks settled predictions only (${predictions.size - settledResults.size} unsettled excluded from metrics).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }

        // 4 KPI Cards matching mockup: Total Predictions, Correct Predictions, Accuracy, Profit / Loss
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Total Predictions", "${predictions.size}", "${settledResults.size} settled", modifier = Modifier.weight(1f))
                MetricTile("Correct Picks", "$wonCount", "of ${activeBets.size} staked", accentColor = ElectricBlue, modifier = Modifier.weight(1f))
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Accuracy", if (activeBets.isEmpty()) "-" else "${"%.1f".format(Locale.US, accuracy * 100)}%", "Brier ${if (settledResults.isEmpty()) "-" else "%.3f".format(Locale.US, avgBrier)}", accentColor = CyanAccent, modifier = Modifier.weight(1f))
                MetricTile("Profit / Loss", "${if (totalProfit >= 0) "+" else ""}${"%.2f".format(Locale.US, totalProfit)}u", "ROI ${"%.1f".format(Locale.US, roi)}% • CLV ${if (clvValues.isEmpty()) "N/A" else "${"%.1f".format(Locale.US, clvValues.average())}%"}", accentColor = if (totalProfit >= 0) EmeraldPositive else CrimsonNegative, modifier = Modifier.weight(1f))
            }
        }

        if (accSeries.isNotEmpty()) {
            item {
                GlassPanel {
                    Text("Cumulative Accuracy & ROI Curve", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(Modifier.height(8.dp))
                    DualPerformanceLineChart(
                        accuracySeries = accSeries,
                        roiSeries = roiSeries,
                        labels = labels
                    )
                }
            }
        }

        if (activeBets.isNotEmpty()) {
            item {
                val fixtureMap = fixtures.associateBy { it.id }
                val byComp = activeBets.groupBy { fixtureMap[it.fixtureId]?.competitionName ?: "Unknown" }
                val selectionMap = selections.associateBy { it.id }
                val byMarket = activeBets.groupBy { selectionMap[it.selectionId]?.marketCategory ?: "UNKNOWN" }

                GlassPanel {
                    Text("Breakdown by Competition & Market", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    byComp.forEach { (comp, list) ->
                        val p = list.sumOf { it.profitUnits }
                        Text("• $comp: ${list.size} settled, ${"%.2f".format(Locale.US, p)}u", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                    Spacer(Modifier.height(6.dp))
                    byMarket.forEach { (mk, list) ->
                        val p = list.sumOf { it.profitUnits }
                        Text("• $mk: ${list.size} settled, ${"%.2f".format(Locale.US, p)}u (LogLoss ${"%.3f".format(Locale.US, avgLogLoss)})", style = MaterialTheme.typography.bodyMedium, color = CyanAccent)
                    }
                }
            }
        }

        // Walk-Forward Backtest & Calibration
        item {
            GlassPanel {
                Text("Walk-Forward Backtest & Calibration", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Evaluates out-of-sample 1X2 Brier score, Log Loss, and reliability calibration on retrieved historical league results.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(competitions.filter { it.enabled }) { c ->
                        FilterChip(
                            selected = selectedBacktestComp == c.code,
                            onClick = { selectedBacktestComp = c.code },
                            label = { Text(c.code) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { onRunBacktest(selectedBacktestComp) },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = GraphiteBg),
                    modifier = Modifier.fillMaxWidth().testTag("run_backtest_button")
                ) {
                    Text("Run Walk-Forward Backtest ($selectedBacktestComp)", fontWeight = FontWeight.Bold)
                }
            }
        }

        items(backtests, key = { it.id }) { run ->
            GlassPanel {
                Text("${run.competitionCode} • ${run.modelVersionTag}", style = MaterialTheme.typography.titleMedium, color = CyanAccent)
                Text(
                    "Evaluated ${run.totalMatchesEvaluated} OOS matches • Acc ${"%.1f".format(Locale.US, run.accuracy1x2 * 100)}% • Brier ${"%.3f".format(Locale.US, run.brierScore)} • LogLoss ${"%.3f".format(Locale.US, run.logLoss)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary
                )
                Spacer(Modifier.height(10.dp))
                val bins = CalibrationAndBacktester.parseCalibrationBins(run.calibrationBinsJson)
                CalibrationCurveChart(bins = bins)
            }
        }
    }
}

@Composable
fun PredictionHistoryScreen(
    predictions: List<PredictionEntity>,
    fixtures: List<FixtureEntity>,
    selections: List<RecommendedSelectionEntity>,
    settledResults: List<SettledResultEntity>,
    onSettleMatch: (Long, Int, Int, Double?) -> Unit,
    onInspectFixture: (Long) -> Unit
) {
    val fixtureMap = fixtures.associateBy { it.id }
    val settledMap = settledResults.associateBy { it.fixtureId }
    var settlingFixture by remember { mutableStateOf<FixtureEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (predictions.isEmpty()) {
            item {
                GlassPanel {
                    Text("Prediction History", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text("Generated prediction snapshots are stored immutably with model version, expected goals, and settled outcomes.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
            }
        }

        items(predictions, key = { it.id }) { pred ->
            val fx = fixtureMap[pred.fixtureId]
            val topSel = selections.firstOrNull { it.predictionId == pred.id }
            val settled = settledMap[pred.fixtureId]

            GlassPanel {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(fx?.let { "${it.homeTeam} vs ${it.awayTeam}" } ?: "Fixture #${pred.fixtureId}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text("${pred.modelVersionTag} • xG ${"%.2f".format(Locale.US, pred.homeExpectedGoals)}-${"%.2f".format(Locale.US, pred.awayExpectedGoals)}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                    StatusBadge(settled?.outcomeStatus ?: (topSel?.statusClassification ?: "UNSETTLED"))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Pick: ${topSel?.selectionName ?: "NO BET"} (${topSel?.marketCategory ?: "-"}) @ ${topSel?.bookmakerOdds ?: "-"} • Conf ${(pred.dataConfidenceScore * 100).toInt()}%",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CyanAccent
                )
                if (settled != null) {
                    Text(
                        "Final: ${settled.actualHomeGoals}-${settled.actualAwayGoals} • Profit: ${"%.2f".format(Locale.US, settled.profitUnits)}u • Brier ${"%.3f".format(Locale.US, settled.brierScore1x2)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (settled.profitUnits >= 0) EmeraldPositive else CrimsonNegative
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (fx != null) {
                        OutlinedButton(onClick = { settlingFixture = fx }, modifier = Modifier.testTag("settle_btn_${fx.id}")) {
                            Text(if (settled == null) "Settle Match" else "Update Score")
                        }
                        TextButton(onClick = { onInspectFixture(fx.id) }) {
                            Text("View Markets →", color = CyanAccent)
                        }
                    }
                }
            }
        }
    }

    settlingFixture?.let { fx ->
        var hg by remember { mutableStateOf("") }
        var ag by remember { mutableStateOf("") }
        var closingOdds by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { settlingFixture = null },
            title = { Text("Settle ${fx.homeTeam} vs ${fx.awayTeam}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = hg, onValueChange = { hg = it }, label = { Text("Home Goals") }, modifier = Modifier.weight(1f).testTag("settle_home_goals"))
                        OutlinedTextField(value = ag, onValueChange = { ag = it }, label = { Text("Away Goals") }, modifier = Modifier.weight(1f).testTag("settle_away_goals"))
                    }
                    OutlinedTextField(value = closingOdds, onValueChange = { closingOdds = it }, label = { Text("Closing Odds (optional for CLV)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    val h = hg.toIntOrNull()
                    val a = ag.toIntOrNull()
                    if (h != null && a != null) {
                        onSettleMatch(fx.id, h, a, closingOdds.toDoubleOrNull())
                        settlingFixture = null
                    }
                }, modifier = Modifier.testTag("settle_confirm_button")) { Text("Save Outcome") }
            },
            dismissButton = { TextButton(onClick = { settlingFixture = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun SettingsScreen(
    competitions: List<CompetitionEntity>,
    settings: ApplicationSettingsEntity,
    onToggleCompetition: (Long, Boolean) -> Unit,
    onSaveSettings: (ApplicationSettingsEntity) -> Unit,
    onExportBackup: (android.net.Uri) -> Unit,
    onRestoreBackup: (android.net.Uri) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Competitions", "Preferences", "Data", "Coverage")

    var marginMethod by remember(settings.marginRemovalMethod) { mutableStateOf(settings.marginRemovalMethod) }
    var minEv by remember(settings.minEvThreshold) { mutableStateOf((settings.minEvThreshold * 100).toString()) }
    var minConf by remember(settings.minDataConfidence) { mutableStateOf((settings.minDataConfidence * 100).toString()) }
    var throttleMs by remember(settings.researchThrottleMs) { mutableStateOf(settings.researchThrottleMs.toString()) }
    var autoPredict by remember(settings.autoPredictAfterResearch) { mutableStateOf(settings.autoPredictAfterResearch) }
    var llmUrl by remember(settings.optionalLocalLlmUrl) { mutableStateOf(settings.optionalLocalLlmUrl) }
    var llmModel by remember(settings.optionalLocalLlmModel) { mutableStateOf(settings.optionalLocalLlmModel) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(onExportBackup)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onRestoreBackup)
    }

    val allSelected = competitions.isNotEmpty() && competitions.all { it.enabled }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
            Spacer(Modifier.height(8.dp))
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = ObsidianSurface,
                contentColor = CyanAccent,
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("settings_tab_$idx")
                    )
                }
            }
        }

        when (selectedTab) {
            0 -> { // COMPETITIONS (2-column checklist matching mockup)
                item {
                    GlassPanel {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Selected Competitions (${competitions.count { it.enabled }})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            TextButton(onClick = {
                                val target = !allSelected
                                competitions.forEach { onToggleCompetition(it.id, target) }
                            }) {
                                Text(if (allSelected) "Deselect All" else "Select All", color = CyanAccent)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        val rows = competitions.chunked(2)
                        rows.forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { comp ->
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { onToggleCompetition(comp.id, !comp.enabled) }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = comp.enabled,
                                            onCheckedChange = { onToggleCompetition(comp.id, it) },
                                            colors = CheckboxDefaults.colors(checkedColor = ElectricBlue, checkmarkColor = TextPrimary),
                                            modifier = Modifier.testTag("comp_toggle_${comp.code}")
                                        )
                                        Text(
                                            comp.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            1 -> { // PREFERENCES
                item {
                    GlassPanel {
                        Text("Quantitative & Research Settings", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = marginMethod == "PROPORTIONAL", onClick = { marginMethod = "PROPORTIONAL" }, label = { Text("Proportional Margin") })
                            FilterChip(selected = marginMethod == "POWER", onClick = { marginMethod = "POWER" }, label = { Text("Power Margin") })
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = minEv, onValueChange = { minEv = it }, label = { Text("Min EV %") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = minConf, onValueChange = { minConf = it }, label = { Text("Min Conf %") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = throttleMs, onValueChange = { throttleMs = it }, label = { Text("Throttle ms") }, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Auto-Generate Predictions After Research", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                            Switch(checked = autoPredict, onCheckedChange = { autoPredict = it })
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = llmUrl, onValueChange = { llmUrl = it }, label = { Text("Optional Local LLM Endpoint") }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(value = llmModel, onValueChange = { llmModel = it }, label = { Text("Optional Local LLM Model") }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                onSaveSettings(
                                    settings.copy(
                                        marginRemovalMethod = marginMethod,
                                        minEvThreshold = ((minEv.toDoubleOrNull() ?: 3.0) / 100.0).coerceIn(0.0, 0.3),
                                        minDataConfidence = ((minConf.toDoubleOrNull() ?: 55.0) / 100.0).coerceIn(0.2, 0.95),
                                        researchThrottleMs = (throttleMs.toLongOrNull() ?: 1000L).coerceIn(400L, 5000L),
                                        autoPredictAfterResearch = autoPredict,
                                        optionalLocalLlmUrl = llmUrl.trim(),
                                        optionalLocalLlmModel = llmModel.trim(),
                                        updatedAtUtc = System.currentTimeMillis()
                                    )
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = GraphiteBg),
                            modifier = Modifier.fillMaxWidth().testTag("save_settings_button")
                        ) {
                            Text("Save Settings", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            2 -> { // DATA / BACKUP
                item {
                    GlassPanel {
                        Text("Database Backup & Restoration", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.height(6.dp))
                        Text("Export or restore confirmed fixtures, competition toggles, and model settings as JSON.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { exportLauncher.launch("match_predictor_backup.json") },
                                modifier = Modifier.weight(1f).testTag("export_backup_button")
                            ) { Text("Export JSON") }
                            OutlinedButton(
                                onClick = { importLauncher.launch(arrayOf("application/json")) },
                                modifier = Modifier.weight(1f).testTag("restore_backup_button")
                            ) { Text("Restore JSON") }
                        }
                    }
                }
            }
            3 -> { // SOURCE COVERAGE REPORT
                items(competitions, key = { it.id }) { comp ->
                    GlassPanel {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${comp.name} (${comp.country})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text(comp.coverageNotes, style = MaterialTheme.typography.labelSmall, color = CyanAccent)
                            }
                            StatusBadge(if (comp.hasGoalsHistory) "COVERED" else "PENDING")
                        }
                    }
                }
            }
        }
    }
}
