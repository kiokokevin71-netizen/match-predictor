package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.example.data.db.CompetitionEntity
import com.example.data.db.FixtureEntity
import com.example.data.db.PredictionEntity
import com.example.data.db.PredictionMarketEntity
import com.example.data.db.RecommendedSelectionEntity
import com.example.domain.stats.PoissonDixonColesEngine
import com.example.ui.components.CircularProbabilityGauge
import com.example.ui.components.GlassPanel
import com.example.ui.components.ScorelineHeatmapChart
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
import java.util.Locale

@Composable
fun PredictionsScreen(
    fixtures: List<FixtureEntity>,
    selectedFixtureId: Long?,
    prediction: PredictionEntity?,
    markets: List<PredictionMarketEntity>,
    onSelectFixture: (Long) -> Unit
) {
    val activeFixture = fixtures.find { it.id == selectedFixtureId } ?: fixtures.firstOrNull()
    val marketTabs = listOf(
        "ONE_X_TWO" to "1X2",
        "OVER_UNDER" to "Over/Under",
        "BTTS" to "BTTS",
        "DOUBLE_CHANCE" to "Double Chance",
        "CORRECT_SCORE" to "Correct Score",
        "ASIAN_HANDICAP" to "Asian Handicap",
        "CARDS" to "Cards",
        "CORNERS" to "Corners"
    )
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val activeCategory = marketTabs[selectedTabIndex].first
    val filteredMarkets = markets.filter { it.marketCategory == activeCategory }
    val topScores = markets.filter { it.marketCategory == "CORRECT_SCORE" }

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

        if (activeFixture == null || prediction == null) {
            item {
                GlassPanel {
                    Text("Predictions", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Confirm a fixture and run Live Research to generate Dixon-Coles probabilities across all eight betting markets.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
            return@LazyColumn
        }

        item {
            ScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = ObsidianSurface,
                contentColor = CyanAccent,
                edgePadding = 4.dp,
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
            ) {
                marketTabs.forEachIndexed { idx, (_, title) ->
                    Tab(
                        selected = selectedTabIndex == idx,
                        onClick = { selectedTabIndex = idx },
                        text = { Text(title) },
                        modifier = Modifier.testTag("market_tab_$idx")
                    )
                }
            }
        }

        // Signature 1X2 Circular Gauges + Bookmaker vs Fair Odds Card + Top Scorelines bar strip
        if (activeCategory == "ONE_X_TWO" && filteredMarkets.size == 3) {
            item {
                val homeM = filteredMarkets[0]
                val drawM = filteredMarkets[1]
                val awayM = filteredMarkets[2]
                val bestEvM = filteredMarkets.filter { it.expectedValue != null }.maxByOrNull { it.expectedValue ?: -9.0 }

                GlassPanel {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        CircularProbabilityGauge("Home Win", homeM.modelProbability, EmeraldPositive)
                        CircularProbabilityGauge("Draw", drawM.modelProbability, CyanAccent)
                        CircularProbabilityGauge("Away Win", awayM.modelProbability, ElectricBlue)
                    }
                    Spacer(Modifier.height(14.dp))

                    // Bookmaker Odds vs Fair Odds Comparison Table
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianSurface,
                        border = BorderStroke(1.dp, SubtleBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Outcome", style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.weight(0.8f))
                                Text("Bookmaker", style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.weight(1f))
                                Text("Fair Odds", style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.weight(1f))
                                Text("EV%", style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.weight(0.8f))
                            }
                            Spacer(Modifier.height(6.dp))
                            listOf("1 (Home)" to homeM, "X (Draw)" to drawM, "2 (Away)" to awayM).forEach { (lbl, m) ->
                                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(lbl, style = MaterialTheme.typography.labelMedium, color = TextPrimary, modifier = Modifier.weight(0.8f))
                                    Text(m.bookmakerOdds?.let { "%.2f".format(Locale.US, it) } ?: "N/A", style = MaterialTheme.typography.labelMedium, color = CyanAccent, modifier = Modifier.weight(1f))
                                    Text(m.fairOdds?.let { "%.2f".format(Locale.US, it) } ?: "-", style = MaterialTheme.typography.labelMedium, color = TextSecondary, modifier = Modifier.weight(1f))
                                    val ev = m.expectedValue
                                    Text(
                                        text = ev?.let { "${if (it >= 0) "+" else ""}${"%.1f".format(Locale.US, it * 100)}%" } ?: "-",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = when {
                                            ev == null -> TextMuted
                                            ev >= 0 -> EmeraldPositive
                                            else -> CrimsonNegative
                                        },
                                        modifier = Modifier.weight(0.8f)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    if (bestEvM != null && (bestEvM.expectedValue ?: -1.0) > 0.0) {
                        Text(
                            "✓ Value Analysis: ${bestEvM.selectionName} @ ${bestEvM.bookmakerOdds} → +${"%.1f".format(Locale.US, (bestEvM.expectedValue ?: 0.0) * 100)}% Expected Value",
                            style = MaterialTheme.typography.labelLarge,
                            color = EmeraldPositive
                        )
                    } else {
                        Text(
                            "Value Analysis: NO BET — no 1X2 selection clears positive expected value.",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberWarning
                        )
                    }

                    if (topScores.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("Scoreline Probability (Top 5)", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        Spacer(Modifier.height(8.dp))
                        val maxP = topScores.maxOf { it.modelProbability }.coerceAtLeast(0.01)
                        Row(
                            modifier = Modifier.fillMaxWidth().height(92.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            topScores.forEach { cs ->
                                val frac = (cs.modelProbability / maxP).toFloat().coerceIn(0.15f, 1f)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("${"%.1f".format(Locale.US, cs.modelProbability * 100)}%", style = MaterialTheme.typography.labelSmall, color = CyanAccent)
                                    Spacer(Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.65f)
                                            .height((52 * frac).dp)
                                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                            .background(ElectricBlue)
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(cs.selectionName, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (activeCategory == "CORRECT_SCORE") {
            item {
                GlassPanel {
                    val matrix = PoissonDixonColesEngine.deserializeMatrix(prediction.scoreMatrixJson)
                    ScorelineHeatmapChart(
                        matrix = matrix,
                        homeTeam = activeFixture.homeTeam,
                        awayTeam = activeFixture.awayTeam
                    )
                    Spacer(Modifier.height(8.dp))
                    val top5Sum = filteredMarkets.sumOf { it.modelProbability }
                    Text(
                        "Top 5 Scorelines Combined Probability: ${"%.1f".format(Locale.US, top5Sum * 100)}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanAccent
                    )
                }
            }
        }

        items(filteredMarkets) { m ->
            GlassPanel {
                if (!m.isAvailable) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(m.marketCategory, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        StatusBadge("UNAVAILABLE")
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(m.unavailableReason ?: "Insufficient historical data for this market.", style = MaterialTheme.typography.bodyMedium, color = CrimsonNegative)
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(m.selectionName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text(
                                "Model: ${"%.1f".format(Locale.US, m.modelProbability * 100)}% • Fair Odds: ${m.fairOdds?.let { "%.2f".format(Locale.US, it) } ?: "-"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CyanAccent
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Bookie: ${m.bookmakerOdds?.let { "%.2f".format(Locale.US, it) } ?: "N/A"}", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                            val ev = m.expectedValue
                            if (ev != null) {
                                Text(
                                    "EV ${if (ev >= 0) "+" else ""}${"%.1f".format(Locale.US, ev * 100)}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (ev >= 0) EmeraldPositive else CrimsonNegative
                                )
                            }
                        }
                    }
                    if (m.marketCategory == "ASIAN_HANDICAP") {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Half-Win: ${"%.1f".format(Locale.US, m.halfWinProb * 100)}% • Push: ${"%.1f".format(Locale.US, m.pushProb * 100)}% • Half-Loss: ${"%.1f".format(Locale.US, m.halfLossProb * 100)}% • Loss: ${"%.1f".format(Locale.US, m.lossProb * 100)}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    } else if (m.rawImpliedProb != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Raw Implied: ${"%.1f".format(Locale.US, m.rawImpliedProb * 100)}% • Margin-Adj: ${m.marginAdjustedProb?.let { "%.1f".format(Locale.US, it * 100) + "%" } ?: "-"} • Edge: ${m.probabilityEdge?.let { "${if (it >= 0) "+" else ""}${"%.1f".format(Locale.US, it * 100)}%" } ?: "-"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ValueFinderScreen(
    selections: List<RecommendedSelectionEntity>,
    competitions: List<CompetitionEntity>,
    onScanMarket: () -> Unit,
    onInspectFixture: (Long) -> Unit
) {
    var selectedComp by remember { mutableStateOf("ALL") }
    var selectedMarket by remember { mutableStateOf("ALL") }
    var minProbPct by remember { mutableStateOf(0f) }
    var minEvPct by remember { mutableStateOf(-5f) }
    var minConfPct by remember { mutableStateOf(0f) }
    var dateQuery by remember { mutableStateOf("") }

    val filtered = selections.filter { s ->
        (selectedComp == "ALL" || s.competitionName == selectedComp) &&
            (selectedMarket == "ALL" || s.marketCategory == selectedMarket) &&
            (s.modelProbability * 100.0 >= minProbPct) &&
            ((s.expectedValue ?: -1.0) * 100.0 >= minEvPct || s.statusClassification == "NO BET" || s.statusClassification == "INSUFFICIENT DATA") &&
            (s.dataConfidence * 100.0 >= minConfPct) &&
            (dateQuery.isBlank() || s.matchDateText.contains(dateQuery, ignoreCase = true))
    }.sortedByDescending { it.compositeRankScore }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassPanel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Value Finder", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Button(
                        onClick = onScanMarket,
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = GraphiteBg),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("scan_market_button")
                    ) {
                        Text("Scan Market", fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Ranks opportunities by EV, probability, and uncertainty. Returns NO BET when edge or data coverage fails.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(selected = selectedMarket == "ALL", onClick = { selectedMarket = "ALL" }, label = { Text("All Markets") })
                    }
                    items(listOf("ONE_X_TWO", "OVER_UNDER", "BTTS", "DOUBLE_CHANCE", "ASIAN_HANDICAP", "CARDS", "CORNERS")) { mk ->
                        FilterChip(selected = selectedMarket == mk, onClick = { selectedMarket = mk }, label = { Text(mk) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(selected = selectedComp == "ALL", onClick = { selectedComp = "ALL" }, label = { Text("All Leagues") })
                    }
                    items(competitions.filter { it.enabled }) { c ->
                        FilterChip(selected = selectedComp == c.name, onClick = { selectedComp = c.name }, label = { Text(c.code) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = dateQuery,
                    onValueChange = { dateQuery = it },
                    label = { Text("Match Date Filter") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text("Min Prob: ${minProbPct.toInt()}% • Min EV: ${minEvPct.toInt()}% • Min Conf: ${minConfPct.toInt()}%", style = MaterialTheme.typography.labelSmall, color = CyanAccent)
                Slider(value = minProbPct, onValueChange = { minProbPct = it }, valueRange = 0f..85f)
                Slider(value = minEvPct, onValueChange = { minEvPct = it }, valueRange = -10f..25f)
                Slider(value = minConfPct, onValueChange = { minConfPct = it }, valueRange = 0f..90f)
            }
        }

        itemsIndexed(filtered, key = { _, item -> item.id }) { _, sel ->
            val home = sel.fixtureLabel.substringBefore(" vs ")
            GlassPanel(
                modifier = Modifier.clickable { onInspectFixture(sel.fixtureId) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        TeamCrestBadge(home, size = 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sel.fixtureLabel, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text("${sel.marketCategory}: ${sel.selectionName}", style = MaterialTheme.typography.bodyMedium, color = CyanAccent)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${"%.1f".format(Locale.US, sel.modelProbability * 100)}%", style = MaterialTheme.typography.labelLarge, color = EmeraldPositive)
                            Text("${sel.bookmakerOdds ?: "-"}", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            val ev = sel.expectedValue
                            Text(
                                ev?.let { "${if (it >= 0) "+" else ""}${"%.1f".format(Locale.US, it * 100)}%" } ?: "-",
                                style = MaterialTheme.typography.labelLarge,
                                color = if ((ev ?: -1.0) >= 0) EmeraldPositive else CrimsonNegative
                            )
                            StatusBadge(sel.statusClassification)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(sel.supportingEvidence, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                if (sel.riskWarnings != "None") {
                    Text("Risk: ${sel.riskWarnings}", style = MaterialTheme.typography.labelSmall, color = AmberWarning)
                }
            }
        }
    }
}
