package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.db.FixtureEntity
import com.example.data.db.PlayerAvailabilityEntity
import com.example.data.db.PredictionEntity
import com.example.data.db.ResearchEvidenceEntity
import com.example.data.db.ResearchJobEntity
import com.example.data.db.TeamMatchHistoryEntity
import com.example.data.db.TeamStatisticsEntity
import com.example.data.network.ResearchQueueState
import com.example.data.ocr.ScreenshotOcrParser
import com.example.ui.components.FormBadgePill
import com.example.ui.components.GlassPanel
import com.example.ui.components.StatusBadge
import com.example.ui.components.TeamCrestBadge
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CrimsonNegative
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldPositive
import com.example.ui.theme.GraphiteBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun LiveResearchScreen(
    queueState: ResearchQueueState,
    fixtures: List<FixtureEntity>,
    jobs: List<ResearchJobEntity>,
    evidence: List<ResearchEvidenceEntity>,
    onStartBatch: (Boolean) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onResearchSingle: (Long) -> Unit,
    onSelectFixtureForAnalysis: (Long) -> Unit
) {
    val confirmed = fixtures.filter { it.isConfirmed }
    val failures = evidence.filter { it.verificationStatus == "FAILED" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassPanel {
                Text("Live Research", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Throttled, SSRF-guarded public research via Football-Data.co.uk, ESPN Public API, OpenLigaDB, TheSportsDB, and Wikipedia.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                if (queueState.isRunning || queueState.isPaused) {
                    val progress = if (queueState.totalCount > 0) {
                        queueState.completedCount.toFloat() / queueState.totalCount.toFloat()
                    } else 0f
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        color = CyanAccent
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Stage: ${queueState.activeStage} • ${queueState.activeFixtureLabel} (${queueState.completedCount}/${queueState.totalCount})",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanAccent
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (queueState.isPaused) {
                            Button(onClick = onResume, modifier = Modifier.weight(1f).testTag("resume_research_button")) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Resume")
                            }
                        } else {
                            OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f).testTag("pause_research_button")) {
                                Icon(Icons.Default.Pause, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Pause")
                            }
                        }
                        OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f).testTag("cancel_research_button")) {
                            Icon(Icons.Default.Cancel, contentDescription = null, tint = CrimsonNegative)
                            Spacer(Modifier.width(4.dp))
                            Text("Cancel", color = CrimsonNegative)
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onStartBatch(false) },
                            enabled = confirmed.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = GraphiteBg),
                            modifier = Modifier.weight(1f).testTag("start_batch_research_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Research Confirmed (${confirmed.size})", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { onStartBatch(true) },
                            enabled = confirmed.isNotEmpty(),
                            modifier = Modifier.testTag("force_refresh_research_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Force refresh")
                        }
                    }
                }
            }
        }

        if (failures.isNotEmpty()) {
            item {
                GlassPanel(highlightBorder = CrimsonNegative) {
                    Text("Source Failures & Rate-Limit Alerts (${failures.size})", style = MaterialTheme.typography.titleMedium, color = CrimsonNegative)
                    Spacer(Modifier.height(6.dp))
                    failures.take(4).forEach { f ->
                        Text("• ${f.sourceName}: ${f.summaryText}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                }
            }
        }

        items(confirmed, key = { it.id }) { fixture ->
            val job = jobs.firstOrNull { it.fixtureId == fixture.id }
            val fxEvidence = evidence.filter { it.fixtureId == fixture.id }
            GlassPanel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        TeamCrestBadge(fixture.homeTeam, size = 30.dp)
                        Spacer(Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${fixture.homeTeam} vs ${fixture.awayTeam}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text("${fixture.competitionName} • Stage: ${job?.stage ?: fixture.researchStatus}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                    StatusBadge(fixture.researchStatus)
                }
                if (job != null && job.statusMessage.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(job.statusMessage, style = MaterialTheme.typography.labelSmall, color = CyanAccent)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onResearchSingle(fixture.id) },
                        modifier = Modifier.testTag("research_single_${fixture.id}")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Research Match")
                    }
                    TextButton(onClick = { onSelectFixtureForAnalysis(fixture.id) }) {
                        Text("Match Analysis →", color = CyanAccent)
                    }
                }
                if (fxEvidence.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Retrieved Evidence (${fxEvidence.size}):", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    fxEvidence.take(5).forEach { ev ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${ev.sourceName} • ${ev.title}", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                Text("${ev.sourceUrl} (${formatUtcShort(ev.retrievedAtUtc)} • ${ev.freshnessStatus})", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            StatusBadge(ev.verificationStatus)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MatchAnalysisScreen(
    fixtures: List<FixtureEntity>,
    selectedFixtureId: Long?,
    stats: List<TeamStatisticsEntity>,
    evidence: List<ResearchEvidenceEntity>,
    availability: List<PlayerAvailabilityEntity>,
    matchHistory: List<TeamMatchHistoryEntity>,
    prediction: PredictionEntity?,
    onSelectFixture: (Long) -> Unit,
    onResearchSingle: (Long) -> Unit,
    onGoToMarkets: () -> Unit
) {
    val activeFixture = fixtures.find { it.id == selectedFixtureId } ?: fixtures.firstOrNull()
    val homeStats = stats.firstOrNull { it.side == "HOME" }
    val awayStats = stats.firstOrNull { it.side == "AWAY" }

    var subTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Form", "Stats", "H2H", "News", "Analysis")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FixtureSelectorBar(
                fixtures = fixtures,
                selectedId = activeFixture?.id,
                onSelect = onSelectFixture
            )
        }

        if (activeFixture == null) {
            item {
                GlassPanel {
                    Text("No Fixture Selected", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    Text("Upload or add fixtures first to inspect side-by-side team intelligence.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
            }
            return@LazyColumn
        }

        // Matchup Header & Win Probability Box matching mockup
        item {
            GlassPanel {
                Text(
                    "${activeFixture.competitionName} • ${activeFixture.matchDateText.ifBlank { "Date TBD" }}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        TeamCrestBadge(activeFixture.homeTeam, size = 48.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(activeFixture.homeTeam, style = MaterialTheme.typography.titleMedium, color = TextPrimary, textAlign = TextAlign.Center)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text("VS", style = MaterialTheme.typography.titleLarge, color = CyanAccent, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        StatusBadge(activeFixture.researchStatus)
                    }
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        TeamCrestBadge(activeFixture.awayTeam, size = 48.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(activeFixture.awayTeam, style = MaterialTheme.typography.titleMedium, color = TextPrimary, textAlign = TextAlign.Center)
                    }
                }

                if (prediction != null) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianSurface,
                        border = BorderStroke(1.dp, EmeraldPositive.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Win Probability", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                            Spacer(Modifier.height(6.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Home", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                    Text("${"%.1f".format(Locale.US, prediction.homeWinProb * 100)}%", style = MaterialTheme.typography.titleLarge, color = EmeraldPositive, fontWeight = FontWeight.Bold)
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Draw", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                    Text("${"%.1f".format(Locale.US, prediction.drawProb * 100)}%", style = MaterialTheme.typography.titleLarge, color = CyanAccent, fontWeight = FontWeight.Bold)
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Away", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                    Text("${"%.1f".format(Locale.US, prediction.awayWinProb * 100)}%", style = MaterialTheme.typography.titleLarge, color = ElectricBlue, fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "xG ${"%.2f".format(Locale.US, prediction.homeExpectedGoals)} – ${"%.2f".format(Locale.US, prediction.awayExpectedGoals)} • Confidence ${(prediction.dataConfidenceScore * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onResearchSingle(activeFixture.id) },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = GraphiteBg),
                        modifier = Modifier.weight(1f).testTag("analysis_refresh_button")
                    ) {
                        Text("Refresh & Predict", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = onGoToMarkets, modifier = Modifier.weight(1f).testTag("analysis_markets_button")) {
                        Text("8-Market Odds")
                    }
                }
            }
        }

        // 5 Sub-Tabs: Form | Stats | H2H | News | Analysis
        item {
            TabRow(
                selectedTabIndex = subTab,
                containerColor = ObsidianSurface,
                contentColor = CyanAccent,
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = subTab == idx,
                        onClick = { subTab = idx },
                        text = { Text(title, maxLines = 1) },
                        modifier = Modifier.testTag("analysis_tab_$idx")
                    )
                }
            }
        }

        when (subTab) {
            0 -> { // FORM
                item {
                    val homeResults = extractRecentResultsChars(matchHistory, activeFixture.homeTeam)
                    val awayResults = extractRecentResultsChars(matchHistory, activeFixture.awayTeam)
                    GlassPanel {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${activeFixture.homeTeam} - Last 5", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (homeResults.isEmpty()) {
                                        Text("No matches", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                                    } else {
                                        homeResults.forEach { FormBadgePill(it) }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                if (homeStats != null) {
                                    Text("GF avg: ${"%.2f".format(Locale.US, homeStats.goalsScoredAvg)} | GA avg: ${"%.2f".format(Locale.US, homeStats.goalsConcededAvg)}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${activeFixture.awayTeam} - Last 5", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (awayResults.isEmpty()) {
                                        Text("No matches", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                                    } else {
                                        awayResults.forEach { FormBadgePill(it) }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                if (awayStats != null) {
                                    Text("GF avg: ${"%.2f".format(Locale.US, awayStats.goalsScoredAvg)} | GA avg: ${"%.2f".format(Locale.US, awayStats.goalsConcededAvg)}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                }
                            }
                        }
                        if (prediction != null && prediction.narrativeReport.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(prediction.narrativeReport.lines().firstOrNull().orEmpty(), style = MaterialTheme.typography.bodyMedium, color = CyanAccent)
                        }
                    }
                }
            }
            1 -> { // STATS
                item {
                    if (homeStats != null && awayStats != null) {
                        GlassPanel {
                            Text("Quantitative Team Comparison", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Spacer(Modifier.height(8.dp))
                            ComparisonRow("Sample Matches", "${homeStats.sampleMatches}", "${awayStats.sampleMatches}")
                            ComparisonRow("Elo Rating", "%.0f".format(Locale.US, homeStats.eloRating), "%.0f".format(Locale.US, awayStats.eloRating))
                            ComparisonRow("Venue GF / GA", "${"%.2f".format(Locale.US, homeStats.venueGoalsScoredAvg)} / ${"%.2f".format(Locale.US, homeStats.venueGoalsConcededAvg)}", "${"%.2f".format(Locale.US, awayStats.venueGoalsScoredAvg)} / ${"%.2f".format(Locale.US, awayStats.venueGoalsConcededAvg)}")
                            ComparisonRow("Off / Def Strength", "${"%.2f".format(Locale.US, homeStats.offensiveStrength)} / ${"%.2f".format(Locale.US, homeStats.defensiveStrength)}", "${"%.2f".format(Locale.US, awayStats.offensiveStrength)} / ${"%.2f".format(Locale.US, awayStats.defensiveStrength)}")
                            ComparisonRow("Clean Sheets / FTS", "${homeStats.cleanSheetsCount} / ${homeStats.failedToScoreCount}", "${awayStats.cleanSheetsCount} / ${awayStats.failedToScoreCount}")
                            ComparisonRow("League Pos / Rest", "${homeStats.leaguePosition ?: "-"} / ${homeStats.restDays ?: "-"}d", "${awayStats.leaguePosition ?: "-"} / ${awayStats.restDays ?: "-"}d")
                            ComparisonRow("Cards / Corners Samples", "${homeStats.cardDataSamples} / ${homeStats.cornerDataSamples}", "${awayStats.cardDataSamples} / ${awayStats.cornerDataSamples}")
                        }
                    } else {
                        GlassPanel { Text("Run Live Research to populate team statistics.", style = MaterialTheme.typography.bodyMedium, color = TextMuted) }
                    }
                }
            }
            2 -> { // H2H
                item {
                    val h2h = matchHistory.filter { m ->
                        (sameTeam(m.homeTeam, activeFixture.homeTeam) && sameTeam(m.awayTeam, activeFixture.awayTeam)) ||
                            (sameTeam(m.homeTeam, activeFixture.awayTeam) && sameTeam(m.awayTeam, activeFixture.homeTeam))
                    }.sortedByDescending { it.matchTimestampUtc }
                    GlassPanel {
                        Text("Head-to-Head History (${h2h.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.height(8.dp))
                        if (h2h.isEmpty()) {
                            Text("No retrieved H2H meetings in current league cache.", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                        } else {
                            h2h.take(8).forEach { m ->
                                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${m.matchDateIso}  ${m.homeTeam} vs ${m.awayTeam}", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                    Text("${m.homeGoals} - ${m.awayGoals}", style = MaterialTheme.typography.labelLarge, color = CyanAccent)
                                }
                            }
                        }
                    }
                }
            }
            3 -> { // TEAM NEWS
                item {
                    GlassPanel {
                        Text("Squad & Availability Notes", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.height(6.dp))
                        if (availability.isEmpty()) {
                            Text("No verified player absence records retrieved from accessible public sources.", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                        } else {
                            availability.forEach { p ->
                                Text("• ${p.teamName}: ${p.playerName} (${p.status}) — ${p.details}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            }
                        }
                    }
                }
            }
            4 -> { // ANALYSIS & EVIDENCE
                item {
                    GlassPanel {
                        Text("Evidence-Grounded Report", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.height(6.dp))
                        Text(prediction?.narrativeReport?.ifBlank { "Run prediction first." } ?: "Run prediction first.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                }
                items(evidence) { ev ->
                    GlassPanel {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(ev.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
                            StatusBadge(ev.verificationStatus)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(ev.summaryText, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Text("${ev.sourceName} • ${ev.sourceUrl}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                }
            }
        }
    }
}

@Composable
fun FixtureSelectorBar(
    fixtures: List<FixtureEntity>,
    selectedId: Long?,
    onSelect: (Long) -> Unit
) {
    if (fixtures.isEmpty()) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(fixtures, key = { it.id }) { fx ->
            FilterChip(
                selected = fx.id == selectedId,
                onClick = { onSelect(fx.id) },
                label = { Text("${fx.homeTeam} v ${fx.awayTeam}") }
            )
        }
    }
}

private fun extractRecentResultsChars(history: List<TeamMatchHistoryEntity>, teamName: String): List<Char> {
    return history.filter { sameTeam(it.homeTeam, teamName) || sameTeam(it.awayTeam, teamName) }
        .sortedByDescending { it.matchTimestampUtc }
        .take(5)
        .map { m ->
            val isHome = sameTeam(m.homeTeam, teamName)
            val gf = if (isHome) m.homeGoals else m.awayGoals
            val ga = if (isHome) m.awayGoals else m.homeGoals
            when {
                gf > ga -> 'W'
                gf == ga -> 'D'
                else -> 'L'
            }
        }
}

private fun sameTeam(a: String, b: String): Boolean {
    val na = ScreenshotOcrParser.normalizeTeamName(a)
    val nb = ScreenshotOcrParser.normalizeTeamName(b)
    return na.isNotBlank() && nb.isNotBlank() && (na == nb || na.contains(nb) || nb.contains(na))
}

@Composable
private fun ComparisonRow(label: String, homeVal: String, awayVal: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(homeVal, style = MaterialTheme.typography.labelMedium, color = CyanAccent, modifier = Modifier.weight(1f))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary, modifier = Modifier.weight(1.3f))
        Text(awayVal, style = MaterialTheme.typography.labelMedium, color = ElectricBlue, modifier = Modifier.weight(0.8f))
    }
}

private fun formatUtcShort(millis: Long): String {
    val sdf = SimpleDateFormat("MM-dd HH:mm 'UTC'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    return sdf.format(Date(millis))
}
