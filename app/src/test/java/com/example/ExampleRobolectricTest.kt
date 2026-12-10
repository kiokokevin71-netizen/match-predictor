package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.MatchPredictorRepository
import com.example.data.backup.DatabaseBackupManager
import com.example.data.db.FixtureEntity
import com.example.data.db.MatchPredictorDatabase
import com.example.data.network.PublicFootballResearcher
import com.example.data.network.SafeHttpClient
import com.example.data.ocr.MlKitOcrService
import com.example.domain.stats.NarrativeExplainer
import com.example.ui.MatchPredictorRoot
import com.example.ui.MatchPredictorViewModel
import com.example.ui.theme.MatchPredictorTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: MatchPredictorDatabase
    private lateinit var repository: MatchPredictorRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, MatchPredictorDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking {
            MatchPredictorDatabase.seedDefaults(db)
        }
        val httpClient = SafeHttpClient()
        val researcher = PublicFootballResearcher(
            httpClient = httpClient,
            competitionDao = db.competitionDao(),
            fixtureDao = db.fixtureDao(),
            researchDao = db.researchDao(),
            teamDao = db.teamDao(),
            settingsDao = db.settingsDao()
        )
        repository = MatchPredictorRepository(
            db = db,
            ocrService = MlKitOcrService(context),
            researcher = researcher,
            explainer = NarrativeExplainer(httpClient),
            backupManager = DatabaseBackupManager(context, db)
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun appName_matchesMatchPredictor() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Match Predictor", context.getString(R.string.app_name))
    }

    @Test
    fun database_persistsFixturesPreventsDuplicatesAndTracksSettlement() = runBlocking {
        val added1 = repository.addManualFixture("Arsenal", "Chelsea", "English Premier League", "EPL", "2026-12-12", "1.85", "3.60", "4.20")
        val addedDup = repository.addManualFixture("Arsenal", "Chelsea", "English Premier League", "EPL", "2026-12-12", "1.85", "3.60", "4.20")
        assertTrue(added1)
        assertTrue(!addedDup)

        val fixtures = db.fixtureDao().getConfirmed()
        assertEquals(1, fixtures.size)
        val fx = fixtures.first()
        val odds = db.extractedOddsDao().getForFixture(fx.id)
        assertEquals(3, odds.size)
        assertEquals("1.85", odds.first { it.selectionName == "HOME" }.rawOddsText)

        // Seed minimal match history so prediction engine can run offline in test
        val history = (1..12).map { i ->
            com.example.data.db.TeamMatchHistoryEntity(
                matchSignature = "EPL|2026-11-$i|Arsenal|Chelsea$i",
                competitionCode = "EPL",
                matchDateIso = "2026-11-$i",
                matchTimestampUtc = System.currentTimeMillis() - i * 86_400_000L,
                homeTeam = if (i % 2 == 0) "Arsenal" else "Chelsea",
                awayTeam = if (i % 2 == 0) "Chelsea" else "Arsenal",
                homeGoals = 2,
                awayGoals = 1,
                sourceName = "UnitTest",
                sourceUrl = "https://www.football-data.co.uk"
            )
        }
        db.researchDao().insertMatchHistoryIgnore(history)

        // Compute stats + prediction
        val statsHome = com.example.data.db.TeamStatisticsEntity(
            fixtureId = fx.id, teamName = "Arsenal", side = "HOME", sampleMatches = 12,
            winsLast5 = 4, drawsLast5 = 1, lossesLast5 = 0, goalsScoredAvg = 2.0, goalsConcededAvg = 0.8,
            cleanSheetsCount = 5, failedToScoreCount = 0, venueMatches = 6, venueGoalsScoredAvg = 2.1,
            venueGoalsConcededAvg = 0.7, eloRating = 1710.0, offensiveStrength = 1.35, defensiveStrength = 0.75,
            weightedFormScore = 0.82, cardDataSamples = 0, avgCardsFor = null, cornerDataSamples = 0,
            avgCornersFor = null, avgCornersAgainst = null
        )
        val statsAway = statsHome.copy(teamName = "Chelsea", side = "AWAY", eloRating = 1580.0, offensiveStrength = 1.0, defensiveStrength = 1.1)
        db.researchDao().upsertTeamStats(listOf(statsHome, statsAway))

        repository.generatePredictionForFixture(fx.id)
        val pred = db.predictionDao().getLatestPredictionForFixture(fx.id)
        assertTrue(pred != null && pred.homeWinProb > pred.awayWinProb)

        repository.settleMatchOutcome(fx.id, 2, 0, closingOddsForSelection = 1.80)
        val settled = db.predictionDao().getAllSettledResults()
        assertEquals(1, settled.size)
        assertTrue(settled.first().brierScore1x2 >= 0.0)
    }

    @Test
    fun dashboardUi_loadsOverviewAndNavigatesToUploadAndSettings() {
        val vm = MatchPredictorViewModel(repository)
        composeRule.setContent {
            MatchPredictorTheme {
                MatchPredictorRoot(viewModel = vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Welcome Back!").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_upload").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("upload_screenshots_button").assertIsDisplayed()
        composeRule.onNodeWithTag("process_screenshots_button").assertIsDisplayed()

        composeRule.onNodeWithTag("topbar_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Selected Competitions (14)").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_value_finder").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scan_market_button").assertIsDisplayed()
    }
}
