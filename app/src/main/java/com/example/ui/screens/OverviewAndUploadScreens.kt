package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.db.CompetitionEntity
import com.example.data.db.ExtractedOddsEntity
import com.example.data.db.FixtureEntity
import com.example.data.db.PredictionEntity
import com.example.data.db.RecommendedSelectionEntity
import com.example.data.db.ResearchEvidenceEntity
import com.example.data.db.SettledResultEntity
import com.example.data.db.UploadedScreenshotEntity
import com.example.data.ocr.StagedScreenshot
import com.example.ui.components.GlassPanel
import com.example.ui.components.StatusBadge
import com.example.ui.components.TeamCrestBadge
import com.example.ui.components.TerminalKpiCard
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CharcoalPanel
import com.example.ui.theme.CrimsonNegative
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedGlass
import com.example.ui.theme.EmeraldPositive
import com.example.ui.theme.GoldAccent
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
fun OverviewScreen(
    competitions: List<CompetitionEntity>,
    screenshots: List<UploadedScreenshotEntity>,
    fixtures: List<FixtureEntity>,
    predictions: List<PredictionEntity>,
    selections: List<RecommendedSelectionEntity>,
    evidence: List<ResearchEvidenceEntity>,
    settledResults: List<SettledResultEntity>,
    onGoToUpload: () -> Unit,
    onGoToValueFinder: () -> Unit,
    onInspectFixture: (Long) -> Unit
) {
    val enabledComps = competitions.count { it.enabled }
    val strongOrValue = selections.filter {
        it.statusClassification == "STRONG CANDIDATE" || it.statusClassification == "VALUE CANDIDATE"
    }.sortedByDescending { it.compositeRankScore }

    val settledBets = settledResults.filter { it.outcomeStatus != "NO_BET_SKIPPED" && it.outcomeStatus != "VOID" }
    val winsCount = settledBets.count { it.outcomeStatus == "WON" || it.outcomeStatus == "HALF_WON" }
    val accuracyText = if (settledBets.isNotEmpty()) {
        "${"%.1f".format(Locale.US, (winsCount.toDouble() / settledBets.size) * 100)}%"
    } else "0 settled"

    val utcStamp = remember {
        SimpleDateFormat("EEE, dd MMM yyyy • HH:mm 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Welcome Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Welcome Back!", style = MaterialTheme.typography.displaySmall, color = TextPrimary)
                    Text("Smarter Analysis. Better Decisions.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(utcStamp, style = MaterialTheme.typography.labelSmall, color = CyanAccent)
                    Text("${screenshots.size} slips • ${evidence.count { it.verificationStatus == "FAILED" }} alerts", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
        }

        // 4 Terminal KPI Cards (matching screenshot layout: 2x2 on phones, 4-across on wide tablets)
        item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth >= 680.dp) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TerminalKpiCard(Icons.Default.EmojiEvents, GoldAccent, "$enabledComps", "Competitions", modifier = Modifier.weight(1f))
                        TerminalKpiCard(Icons.Default.CalendarMonth, CyanAccent, "${fixtures.size}", "Fixtures Loaded", modifier = Modifier.weight(1f))
                        TerminalKpiCard(Icons.Default.BarChart, ElectricBlue, "${predictions.size}", "Predictions", modifier = Modifier.weight(1f))
                        TerminalKpiCard(Icons.Default.TrendingUp, EmeraldPositive, accuracyText, "Accuracy", modifier = Modifier.weight(1f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TerminalKpiCard(Icons.Default.EmojiEvents, GoldAccent, "$enabledComps", "Competitions", modifier = Modifier.weight(1f))
                            TerminalKpiCard(Icons.Default.CalendarMonth, CyanAccent, "${fixtures.size}", "Fixtures", modifier = Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TerminalKpiCard(Icons.Default.BarChart, ElectricBlue, "${predictions.size}", "Predictions", modifier = Modifier.weight(1f))
                            TerminalKpiCard(Icons.Default.TrendingUp, EmeraldPositive, accuracyText, "Accuracy", modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Split Hero Banner ("Analyse. Predict. Win." + Upload Screenshots CTA) & Top Opportunities
        item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 680.dp
                if (wide) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        HeroPitchCard(onGoToUpload = onGoToUpload, modifier = Modifier.weight(1f))
                        TopOpportunitiesCard(
                            strongOrValue = strongOrValue,
                            onGoToValueFinder = onGoToValueFinder,
                            onInspectFixture = onInspectFixture,
                            modifier = Modifier.weight(1.15f)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        HeroPitchCard(onGoToUpload = onGoToUpload, modifier = Modifier.fillMaxWidth())
                        TopOpportunitiesCard(
                            strongOrValue = strongOrValue,
                            onGoToValueFinder = onGoToValueFinder,
                            onInspectFixture = onInspectFixture,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroPitchCard(
    onGoToUpload: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.height(230.dp),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Brush.linearGradient(listOf(CyanAccent.copy(alpha = 0.65f), ElectricBlue.copy(alpha = 0.4f))))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(id = R.drawable.img_pitch_hero_1796926524539),
                contentDescription = "Stadium analytics hero",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(GraphiteBg.copy(alpha = 0.45f), GraphiteBg.copy(alpha = 0.92f))
                        )
                    )
                    .padding(18.dp)
            ) {
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Analyse. Predict. Win.",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Your ultimate football match predictor",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onGoToUpload,
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanAccent,
                            contentColor = GraphiteBg
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("overview_upload_cta")
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Upload Screenshots", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun TopOpportunitiesCard(
    strongOrValue: List<RecommendedSelectionEntity>,
    onGoToValueFinder: () -> Unit,
    onInspectFixture: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    GlassPanel(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Top Opportunities", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            TextButton(onClick = onGoToValueFinder, modifier = Modifier.testTag("overview_value_link")) {
                Text("View All →", color = CyanAccent)
            }
        }
        Spacer(Modifier.height(6.dp))
        if (strongOrValue.isEmpty()) {
            Text(
                "No verified value picks yet. Upload bookmaker screenshots, confirm fixtures, and run Live Research to identify positive-EV opportunities.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
        } else {
            strongOrValue.take(3).forEach { sel ->
                val parts = sel.fixtureLabel.split(" vs ")
                val home = parts.getOrElse(0) { sel.fixtureLabel }
                val away = parts.getOrElse(1) { "" }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onInspectFixture(sel.fixtureId) },
                    color = ObsidianSurface.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, SubtleBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TeamCrestBadge(home, size = 32.dp)
                        if (away.isNotBlank()) {
                            Spacer(Modifier.width(4.dp))
                            TeamCrestBadge(away, size = 32.dp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sel.fixtureLabel, style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${sel.competitionName} • ${sel.matchDateText.ifBlank { "Upcoming" }}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            Text(
                                "${sel.marketCategory}: ${sel.selectionName} ${"%.1f".format(Locale.US, sel.modelProbability * 100)}%   Odds: ${sel.bookmakerOdds ?: "-"}   EV: ${sel.expectedValue?.let { "+${"%.1f".format(Locale.US, it * 100)}%" } ?: "-"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldPositive,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        StatusBadge(sel.statusClassification)
                    }
                }
            }
        }
    }
}

@Composable
fun UploadMatchesScreen(
    stagedScreenshots: List<StagedScreenshot>,
    fixtures: List<FixtureEntity>,
    allOdds: List<ExtractedOddsEntity>,
    competitions: List<CompetitionEntity>,
    isIngesting: Boolean,
    onStageScreenshots: (List<android.net.Uri>) -> Unit,
    onRemoveStagedScreenshot: (android.net.Uri) -> Unit,
    onProcessStagedScreenshots: () -> Unit,
    onIngestTextSlip: (String) -> Unit,
    onAddManualFixture: (String, String, String, String?, String, String, String, String) -> Unit,
    onUpdateFixture: (FixtureEntity, String, String, String, String?, String) -> Unit,
    onUpdateOdd: (ExtractedOddsEntity, String) -> Unit,
    onAddFixtureOdd: (Long, String, String, String, String) -> Unit,
    onConfirmFixtures: (List<Long>) -> Unit,
    onDeleteFixture: (Long) -> Unit,
    onStartResearch: () -> Unit
) {
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 12)
    ) { uris ->
        if (uris.isNotEmpty()) onStageScreenshots(uris)
    }

    var showTextSlipDialog by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var editingFixture by remember { mutableStateOf<FixtureEntity?>(null) }
    var addOddFixtureId by remember { mutableStateOf<Long?>(null) }

    val pendingIds = fixtures.filter { !it.isConfirmed }.map { it.id }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassPanel {
                Text("Upload Matches", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Upload one or multiple screenshots containing fixtures and odds",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(14.dp))

                // Dashed glowing dropzone matching screenshot
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianSurface.copy(alpha = 0.85f))
                        .clickable(enabled = !isIngesting) {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        .testTag("upload_screenshots_button"),
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRoundRect(
                            color = CyanAccent.copy(alpha = 0.65f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                            style = Stroke(
                                width = 2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)
                            )
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(12.dp)) {
                        Icon(Icons.Default.CloudUpload, contentDescription = "Pick multiple screenshots", tint = CyanAccent, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(6.dp))
                        Text("Tap to select multiple screenshots", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text("Supports PNG, JPG, WEBP • Batch OCR enabled", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                }

                // Staged Multi-Screenshot Thumbnail Queue
                if (stagedScreenshots.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Text("Staged Screenshots (${stagedScreenshots.size})", style = MaterialTheme.typography.labelLarge, color = CyanAccent)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(stagedScreenshots, key = { it.uri.toString() }) { item ->
                            Box(
                                modifier = Modifier
                                    .width(126.dp)
                                    .height(104.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(
                                        1.5.dp,
                                        when (item.status) {
                                            "DONE" -> EmeraldPositive
                                            "ERROR" -> CrimsonNegative
                                            "PROCESSING" -> CyanAccent
                                            else -> SubtleBorder
                                        },
                                        RoundedCornerShape(12.dp)
                                    )
                            ) {
                                AsyncImage(
                                    model = item.uri,
                                    contentDescription = item.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(GraphiteBg.copy(alpha = 0.35f))
                                )
                                IconButton(
                                    onClick = { onRemoveStagedScreenshot(item.uri) },
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .size(28.dp)
                                        .padding(2.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove screenshot", tint = TextPrimary, modifier = Modifier.size(16.dp))
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when (item.status) {
                                                "DONE" -> EmeraldPositive
                                                "ERROR" -> CrimsonNegative
                                                else -> CharcoalPanel
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    when (item.status) {
                                        "PROCESSING" -> CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = CyanAccent)
                                        "DONE" -> Icon(Icons.Default.CheckCircle, contentDescription = "Done", tint = GraphiteBg, modifier = Modifier.size(16.dp))
                                        else -> Text("${item.extractedCount}", style = MaterialTheme.typography.labelSmall, color = CyanAccent)
                                    }
                                }
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .background(GraphiteBg.copy(alpha = 0.80f))
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onProcessStagedScreenshots,
                    enabled = !isIngesting && stagedScreenshots.isNotEmpty(),
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = GraphiteBg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("process_screenshots_button")
                ) {
                    if (isIngesting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = GraphiteBg)
                        Spacer(Modifier.width(8.dp))
                        Text("Processing Batch OCR...", fontWeight = FontWeight.Bold)
                    } else {
                        Text("Process Screenshots (${stagedScreenshots.size})", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showTextSlipDialog = true },
                        modifier = Modifier.weight(1f).testTag("paste_slip_button")
                    ) {
                        Icon(Icons.Outlined.TextSnippet, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Paste Slip")
                    }
                    OutlinedButton(
                        onClick = { showManualDialog = true },
                        modifier = Modifier.weight(1f).testTag("add_manual_fixture_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Manual")
                    }
                }
                if (pendingIds.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onConfirmFixtures(pendingIds) },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPositive, contentColor = GraphiteBg),
                        modifier = Modifier.fillMaxWidth().testTag("confirm_fixtures_button")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("CONFIRM FIXTURES (${pendingIds.size})", fontWeight = FontWeight.Bold)
                    }
                }
                if (fixtures.any { it.isConfirmed }) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onStartResearch,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = TextPrimary),
                        modifier = Modifier.fillMaxWidth().testTag("upload_start_research_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Run Live Research (${fixtures.count { it.isConfirmed }} Confirmed)")
                    }
                }
            }
        }

        items(fixtures, key = { it.id }) { fixture ->
            val fixtureOdds = allOdds.filter { it.fixtureId == fixture.id }
            GlassPanel(
                highlightBorder = if (fixture.needsConfirmation) AmberWarning else null
            ) {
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
                            Text("${fixture.competitionName} • ${fixture.matchDateText.ifBlank { "Date unparsed" }}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusBadge(if (fixture.isConfirmed) "CONFIRMED" else "REVIEW OCR")
                        IconButton(onClick = { editingFixture = fixture }, modifier = Modifier.testTag("edit_fixture_${fixture.id}")) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit fixture", tint = CyanAccent)
                        }
                        IconButton(onClick = { onDeleteFixture(fixture.id) }, modifier = Modifier.testTag("delete_fixture_${fixture.id}")) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove fixture", tint = CrimsonNegative)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "OCR Confidence: ${(fixture.ocrConfidence * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (fixture.ocrConfidence < 0.78) AmberWarning else EmeraldPositive
                )
                Spacer(Modifier.height(6.dp))
                if (fixtureOdds.isEmpty()) {
                    Text("No extracted odds attached.", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                } else {
                    fixtureOdds.forEach { odd ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${odd.marketCategory} • ${odd.selectionName}", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                            Text(odd.rawOddsText, style = MaterialTheme.typography.labelMedium, color = CyanAccent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { addOddFixtureId = fixture.id }) { Text("+ Edit Odds") }
                    if (!fixture.isConfirmed) {
                        TextButton(onClick = { onConfirmFixtures(listOf(fixture.id)) }) { Text("Confirm", color = EmeraldPositive) }
                    }
                }
            }
        }
    }

    if (showTextSlipDialog) {
        var slipText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTextSlipDialog = false },
            title = { Text("Paste Fixture & Odds Slip") },
            text = {
                OutlinedTextField(
                    value = slipText,
                    onValueChange = { slipText = it },
                    label = { Text("e.g. Premier League\nArsenal vs Chelsea 1.85 3.60 4.20") },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("slip_text_input")
                )
            },
            confirmButton = {
                Button(onClick = {
                    onIngestTextSlip(slipText)
                    showTextSlipDialog = false
                }, modifier = Modifier.testTag("parse_slip_confirm")) { Text("Parse Slip") }
            },
            dismissButton = { TextButton(onClick = { showTextSlipDialog = false }) { Text("Cancel") } }
        )
    }

    if (showManualDialog) {
        ManualFixtureDialog(
            competitions = competitions,
            onDismiss = { showManualDialog = false },
            onSave = { h, a, cName, cCode, d, o1, ox, o2 ->
                onAddManualFixture(h, a, cName, cCode, d, o1, ox, o2)
                showManualDialog = false
            }
        )
    }

    editingFixture?.let { fx ->
        EditFixtureDialog(
            fixture = fx,
            competitions = competitions,
            onDismiss = { editingFixture = null },
            onSave = { h, a, cName, cCode, d ->
                onUpdateFixture(fx, h, a, cName, cCode, d)
                editingFixture = null
            }
        )
    }

    addOddFixtureId?.let { fxId ->
        AddOrEditOddDialog(
            existingOdds = allOdds.filter { it.fixtureId == fxId },
            onDismiss = { addOddFixtureId = null },
            onUpdateExisting = onUpdateOdd,
            onAddNew = { market, sel, line, price ->
                onAddFixtureOdd(fxId, market, sel, line, price)
                addOddFixtureId = null
            }
        )
    }
}

@Composable
private fun ManualFixtureDialog(
    competitions: List<CompetitionEntity>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String?, String, String, String, String) -> Unit
) {
    var home by remember { mutableStateOf("") }
    var away by remember { mutableStateOf("") }
    var selectedComp by remember { mutableStateOf(competitions.firstOrNull()) }
    var dateText by remember { mutableStateOf("2026-12-12 15:00") }
    var oddH by remember { mutableStateOf("") }
    var oddD by remember { mutableStateOf("") }
    var oddA by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Fixture Manually") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = home, onValueChange = { home = it }, label = { Text("Home Team") }, modifier = Modifier.fillMaxWidth().testTag("manual_home_input"))
                OutlinedTextField(value = away, onValueChange = { away = it }, label = { Text("Away Team") }, modifier = Modifier.fillMaxWidth().testTag("manual_away_input"))
                OutlinedTextField(value = dateText, onValueChange = { dateText = it }, label = { Text("Date / Time") }, modifier = Modifier.fillMaxWidth())
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(competitions.filter { it.enabled }) { c ->
                        androidx.compose.material3.FilterChip(
                            selected = selectedComp?.code == c.code,
                            onClick = { selectedComp = c },
                            label = { Text(c.code) }
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = oddH, onValueChange = { oddH = it }, label = { Text("1") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = oddD, onValueChange = { oddD = it }, label = { Text("X") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = oddA, onValueChange = { oddA = it }, label = { Text("2") }, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(home, away, selectedComp?.name ?: "English Premier League", selectedComp?.code, dateText, oddH, oddD, oddA)
            }, modifier = Modifier.testTag("manual_save_button")) { Text("Add Fixture") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun EditFixtureDialog(
    fixture: FixtureEntity,
    competitions: List<CompetitionEntity>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String?, String) -> Unit
) {
    var home by remember { mutableStateOf(fixture.homeTeam) }
    var away by remember { mutableStateOf(fixture.awayTeam) }
    var compName by remember { mutableStateOf(fixture.competitionName) }
    var compCode by remember { mutableStateOf(fixture.competitionCode) }
    var dateText by remember { mutableStateOf(fixture.matchDateText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Correct OCR Fixture") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = home, onValueChange = { home = it }, label = { Text("Home Team") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = away, onValueChange = { away = it }, label = { Text("Away Team") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = dateText, onValueChange = { dateText = it }, label = { Text("Date / Time") }, modifier = Modifier.fillMaxWidth())
                LazyColumn(modifier = Modifier.height(140.dp)) {
                    items(competitions) { c ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { compName = c.name; compCode = c.code }.padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(c.name, color = if (compCode == c.code) CyanAccent else TextPrimary)
                            if (compCode == c.code) Text("✓", color = CyanAccent)
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(home, away, compName, compCode, dateText) }) { Text("Confirm") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddOrEditOddDialog(
    existingOdds: List<ExtractedOddsEntity>,
    onDismiss: () -> Unit,
    onUpdateExisting: (ExtractedOddsEntity, String) -> Unit,
    onAddNew: (String, String, String, String) -> Unit
) {
    var market by remember { mutableStateOf("OVER_UNDER") }
    var selection by remember { mutableStateOf("OVER_2.5") }
    var line by remember { mutableStateOf("2.5") }
    var price by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bookmaker Odds Editor") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (existingOdds.isNotEmpty()) {
                    existingOdds.take(3).forEach { odd ->
                        var editVal by remember(odd.id) { mutableStateOf(odd.rawOddsText) }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${odd.selectionName}:", modifier = Modifier.width(84.dp), style = MaterialTheme.typography.labelSmall)
                            OutlinedTextField(value = editVal, onValueChange = { editVal = it }, modifier = Modifier.weight(1f))
                            TextButton(onClick = { onUpdateExisting(odd, editVal) }) { Text("Save") }
                        }
                    }
                }
                OutlinedTextField(value = market, onValueChange = { market = it }, label = { Text("Market") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = selection, onValueChange = { selection = it }, label = { Text("Selection") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = line, onValueChange = { line = it }, label = { Text("Line") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = price, onValueChange = { price = it }, label = { Text("Decimal Odds") }, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(onClick = { onAddNew(market.trim().uppercase(), selection.trim().uppercase(), line.trim(), price.trim()) }) { Text("Save Odd") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
