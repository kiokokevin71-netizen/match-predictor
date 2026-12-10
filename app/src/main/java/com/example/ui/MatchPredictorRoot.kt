package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.db.ApplicationSettingsEntity
import com.example.ui.screens.LiveResearchScreen
import com.example.ui.screens.MatchAnalysisScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.PerformanceCentreScreen
import com.example.ui.screens.PredictionHistoryScreen
import com.example.ui.screens.PredictionsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.UploadMatchesScreen
import com.example.ui.screens.ValueFinderScreen
import com.example.ui.theme.CharcoalPanel
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldPositive
import com.example.ui.theme.GraphiteBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

enum class AppDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    OVERVIEW("overview", "Overview", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    UPLOAD("upload", "Upload Matches", Icons.Filled.PhotoCamera, Icons.Outlined.PhotoCamera),
    RESEARCH("research", "Live Research", Icons.Filled.CloudSync, Icons.Outlined.CloudSync),
    ANALYSIS("analysis", "Match Analysis", Icons.Filled.Analytics, Icons.Outlined.Analytics),
    PREDICTIONS("predictions", "Predictions", Icons.Filled.Assessment, Icons.Outlined.Assessment),
    VALUE_FINDER("value_finder", "Value Finder", Icons.Filled.TrendingUp, Icons.Outlined.TrendingUp),
    PERFORMANCE("performance", "Performance Centre", Icons.Filled.Assessment, Icons.Outlined.Assessment),
    HISTORY("history", "Prediction History", Icons.Filled.History, Icons.Outlined.History),
    SETTINGS("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchPredictorRoot(viewModel: MatchPredictorViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppDestination.OVERVIEW.route
    val currentDest = AppDestination.entries.find { it.route == currentRoute } ?: AppDestination.OVERVIEW

    val competitions by viewModel.competitions.collectAsStateWithLifecycle()
    val fixtures by viewModel.fixtures.collectAsStateWithLifecycle()
    val screenshots by viewModel.screenshots.collectAsStateWithLifecycle()
    val stagedScreenshots by viewModel.stagedScreenshots.collectAsStateWithLifecycle()
    val allOdds by viewModel.allOdds.collectAsStateWithLifecycle()
    val researchJobs by viewModel.researchJobs.collectAsStateWithLifecycle()
    val allEvidence by viewModel.allEvidence.collectAsStateWithLifecycle()
    val matchHistory by viewModel.matchHistory.collectAsStateWithLifecycle()
    val predictions by viewModel.predictions.collectAsStateWithLifecycle()
    val selections by viewModel.selections.collectAsStateWithLifecycle()
    val settledResults by viewModel.settledResults.collectAsStateWithLifecycle()
    val backtests by viewModel.backtests.collectAsStateWithLifecycle()
    val settingsState by viewModel.settings.collectAsStateWithLifecycle()
    val queueState by viewModel.researchQueueState.collectAsStateWithLifecycle()
    val selectedFixtureId by viewModel.selectedFixtureId.collectAsStateWithLifecycle()
    val selectedEvidence by viewModel.selectedFixtureEvidence.collectAsStateWithLifecycle()
    val selectedStats by viewModel.selectedFixtureStats.collectAsStateWithLifecycle()
    val selectedAvailability by viewModel.selectedFixtureAvailability.collectAsStateWithLifecycle()
    val selectedPrediction by viewModel.selectedPrediction.collectAsStateWithLifecycle()
    val selectedMarkets by viewModel.selectedPredictionMarkets.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val isIngesting by viewModel.isIngesting.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showHubSheet by remember { mutableStateOf(false) }

    LaunchedEffect(statusBanner) {
        statusBanner?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    fun navigateTo(dest: AppDestination) {
        navController.navigate(dest.route) {
            popUpTo(AppDestination.OVERVIEW.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val primaryBottomDestinations = listOf(
        AppDestination.OVERVIEW,
        AppDestination.UPLOAD,
        AppDestination.RESEARCH,
        AppDestination.VALUE_FINDER
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(GraphiteBg)
    ) {
        val isWideScreen = maxWidth >= 700.dp

        Scaffold(
            containerColor = GraphiteBg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                if (!isWideScreen) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = ObsidianSurface,
                            titleContentColor = TextPrimary
                        ),
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_launcher_art_1796926523803),
                                    contentDescription = "Match Predictor emblem",
                                    modifier = Modifier.size(30.dp).clip(CircleShape)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(currentDest.label, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                    Text("Football Intelligence Terminal", style = MaterialTheme.typography.labelSmall, color = CyanAccent)
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { navigateTo(AppDestination.SETTINGS) },
                                modifier = Modifier.testTag("topbar_settings_button")
                            ) {
                                Icon(Icons.Outlined.Settings, contentDescription = "Settings", tint = TextSecondary)
                            }
                        }
                    )
                }
            },
            bottomBar = {
                if (!isWideScreen) {
                    NavigationBar(
                        containerColor = ObsidianSurface,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        primaryBottomDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val shortLbl = when (dest) {
                                AppDestination.UPLOAD -> "Upload"
                                AppDestination.RESEARCH -> "Research"
                                AppDestination.VALUE_FINDER -> "Value"
                                else -> dest.label
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(shortLbl, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                        NavigationBarItem(
                            selected = currentDest !in primaryBottomDestinations,
                            onClick = { showHubSheet = true },
                            icon = {
                                Icon(
                                    imageVector = if (currentDest !in primaryBottomDestinations) Icons.Filled.Apps else Icons.Outlined.Apps,
                                    contentDescription = "All Sections"
                                )
                            },
                            label = { Text("More", maxLines = 1) },
                            modifier = Modifier.testTag("nav_more_hub")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // Tablet/Wide Left Sidebar matching the attached mockup
                if (isWideScreen) {
                    TerminalSidebar(
                        currentRoute = currentRoute,
                        onNavigate = ::navigateTo
                    )
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = AppDestination.OVERVIEW.route,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 980.dp)
                    ) {
                        composable(AppDestination.OVERVIEW.route) {
                            OverviewScreen(
                                competitions = competitions,
                                screenshots = screenshots,
                                fixtures = fixtures,
                                predictions = predictions,
                                selections = selections,
                                evidence = allEvidence,
                                settledResults = settledResults,
                                onGoToUpload = { navigateTo(AppDestination.UPLOAD) },
                                onGoToValueFinder = { navigateTo(AppDestination.VALUE_FINDER) },
                                onInspectFixture = { id ->
                                    viewModel.selectFixture(id)
                                    navigateTo(AppDestination.ANALYSIS)
                                }
                            )
                        }
                        composable(AppDestination.UPLOAD.route) {
                            UploadMatchesScreen(
                                stagedScreenshots = stagedScreenshots,
                                fixtures = fixtures,
                                allOdds = allOdds,
                                competitions = competitions,
                                isIngesting = isIngesting,
                                onStageScreenshots = viewModel::stageScreenshots,
                                onRemoveStagedScreenshot = viewModel::removeStagedScreenshot,
                                onProcessStagedScreenshots = viewModel::processStagedScreenshots,
                                onIngestTextSlip = viewModel::ingestRawSlipText,
                                onAddManualFixture = viewModel::addManualFixture,
                                onUpdateFixture = viewModel::updateFixture,
                                onUpdateOdd = viewModel::updateOdd,
                                onAddFixtureOdd = viewModel::addFixtureOdd,
                                onConfirmFixtures = viewModel::confirmAllPending,
                                onDeleteFixture = viewModel::deleteFixture,
                                onStartResearch = {
                                    viewModel.startBatchResearch(false)
                                    navigateTo(AppDestination.RESEARCH)
                                }
                            )
                        }
                        composable(AppDestination.RESEARCH.route) {
                            LiveResearchScreen(
                                queueState = queueState,
                                fixtures = fixtures,
                                jobs = researchJobs,
                                evidence = allEvidence,
                                onStartBatch = viewModel::startBatchResearch,
                                onPause = viewModel::pauseResearch,
                                onResume = viewModel::resumeResearch,
                                onCancel = viewModel::cancelResearch,
                                onResearchSingle = viewModel::researchSingle,
                                onSelectFixtureForAnalysis = { id ->
                                    viewModel.selectFixture(id)
                                    navigateTo(AppDestination.ANALYSIS)
                                }
                            )
                        }
                        composable(AppDestination.ANALYSIS.route) {
                            MatchAnalysisScreen(
                                fixtures = fixtures,
                                selectedFixtureId = selectedFixtureId,
                                stats = selectedStats,
                                evidence = selectedEvidence,
                                availability = selectedAvailability,
                                matchHistory = matchHistory,
                                prediction = selectedPrediction,
                                onSelectFixture = viewModel::selectFixture,
                                onResearchSingle = viewModel::researchSingle,
                                onGoToMarkets = { navigateTo(AppDestination.PREDICTIONS) }
                            )
                        }
                        composable(AppDestination.PREDICTIONS.route) {
                            PredictionsScreen(
                                fixtures = fixtures,
                                selectedFixtureId = selectedFixtureId,
                                prediction = selectedPrediction,
                                markets = selectedMarkets,
                                onSelectFixture = viewModel::selectFixture
                            )
                        }
                        composable(AppDestination.VALUE_FINDER.route) {
                            ValueFinderScreen(
                                selections = selections,
                                competitions = competitions,
                                onScanMarket = { viewModel.startBatchResearch(false) },
                                onInspectFixture = { id ->
                                    viewModel.selectFixture(id)
                                    navigateTo(AppDestination.PREDICTIONS)
                                }
                            )
                        }
                        composable(AppDestination.PERFORMANCE.route) {
                            PerformanceCentreScreen(
                                predictions = predictions,
                                settledResults = settledResults,
                                fixtures = fixtures,
                                selections = selections,
                                competitions = competitions,
                                backtests = backtests,
                                onRunBacktest = viewModel::runBacktest
                            )
                        }
                        composable(AppDestination.HISTORY.route) {
                            PredictionHistoryScreen(
                                predictions = predictions,
                                fixtures = fixtures,
                                selections = selections,
                                settledResults = settledResults,
                                onSettleMatch = viewModel::settleMatch,
                                onInspectFixture = { id ->
                                    viewModel.selectFixture(id)
                                    navigateTo(AppDestination.PREDICTIONS)
                                }
                            )
                        }
                        composable(AppDestination.SETTINGS.route) {
                            SettingsScreen(
                                competitions = competitions,
                                settings = settingsState ?: ApplicationSettingsEntity(),
                                onToggleCompetition = viewModel::toggleCompetition,
                                onSaveSettings = viewModel::saveSettings,
                                onExportBackup = viewModel::exportBackup,
                                onRestoreBackup = viewModel::restoreBackup
                            )
                        }
                    }
                }
            }
        }
    }

    if (showHubSheet) {
        ModalBottomSheet(
            onDismissRequest = { showHubSheet = false },
            containerColor = CharcoalPanel
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Match Predictor Terminal", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Spacer(Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AppDestination.entries) { dest ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    showHubSheet = false
                                    navigateTo(dest)
                                }
                                .testTag("hub_${dest.route}"),
                            color = if (currentRoute == dest.route) CyanAccent.copy(alpha = 0.14f) else ObsidianSurface
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(dest.selectedIcon, contentDescription = null, tint = CyanAccent)
                                Spacer(Modifier.width(12.dp))
                                Text(dest.label, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun TerminalSidebar(
    currentRoute: String,
    onNavigate: (AppDestination) -> Unit
) {
    Column(
        modifier = Modifier
            .width(220.dp)
            .fillMaxHeight()
            .background(ObsidianSurface)
            .border(0.5.dp, SubtleBorder)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_art_1796926523803),
                    contentDescription = "Match Predictor Logo",
                    modifier = Modifier.size(52.dp).clip(CircleShape)
                )
                Spacer(Modifier.height(8.dp))
                Text("MATCH PREDICTOR", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                Text("Football Intelligence Terminal", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = SubtleBorder)
            Spacer(Modifier.height(10.dp))
            AppDestination.entries.forEach { dest ->
                val selected = currentRoute == dest.route
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) Brush.horizontalGradient(listOf(ElectricBlue.copy(alpha = 0.35f), CyanAccent.copy(alpha = 0.16f)))
                            else Brush.horizontalGradient(listOf(ObsidianSurface, ObsidianSurface))
                        )
                        .clickable { onNavigate(dest) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("sidebar_${dest.route}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                        contentDescription = dest.label,
                        tint = if (selected) CyanAccent else TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = dest.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selected) TextPrimary else TextSecondary,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }
        Text("Online • v1.0.0", style = MaterialTheme.typography.labelSmall, color = EmeraldPositive)
    }
}
