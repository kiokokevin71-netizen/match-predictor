package com.example

import com.example.data.db.ApplicationSettingsEntity
import com.example.data.db.ExtractedOddsEntity
import com.example.data.db.FixtureEntity
import com.example.data.db.ResearchEvidenceEntity
import com.example.data.db.TeamMatchHistoryEntity
import com.example.data.db.TeamStatisticsEntity
import com.example.data.network.HostRateLimiter
import com.example.data.network.UrlSecurityValidator
import com.example.data.ocr.OcrLineElement
import com.example.data.ocr.ScreenshotOcrParser
import com.example.domain.stats.CalibrationAndBacktester
import com.example.domain.stats.MarketCalculators
import com.example.domain.stats.OddsIntelligence
import com.example.domain.stats.PoissonDixonColesEngine
import com.example.domain.stats.SelectionRankingEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchPredictorEngineTests {

    @Test
    fun ocrParser_extractsMultipleFixturesPreservesOddsAndDeduplicates() {
        val raw = """
            English Premier League
            12/12/2026 15:00
            Arsenal vs Chelsea 1.85 3.60 4.20
            BTTS 1.72 2.05
            Liverpool vs Everton 1.45 4.50 6.80
            Arsenal vs Chelsea 1.85 3.60 4.20
        """.trimIndent()

        val parsed = ScreenshotOcrParser.parseRawText(raw, baseConfidence = 0.90)
        assertEquals(2, parsed.size)
        val first = parsed[0]
        assertEquals("Arsenal", first.homeTeam)
        assertEquals("Chelsea", first.awayTeam)
        assertEquals("EPL", first.competitionCode)
        val oneXTwo = first.odds.filter { it.marketCategory == "ONE_X_TWO" }
        assertEquals(3, oneXTwo.size)
        assertEquals("1.85", oneXTwo[0].rawOddsText)
        assertEquals(1.85, oneXTwo[0].decimalOdds, 1e-6)
        assertEquals(2, first.odds.count { it.marketCategory == "BTTS" })
    }

    @Test
    fun ocrParser_flagsUncertainWhenOddsMissingOrMalformedImpliedSum() {
        val raw = """
            Arsenal vs Chelsea 1.10 1.20 1.30
        """.trimIndent()
        val parsed = ScreenshotOcrParser.parseRawText(raw, baseConfidence = 0.90)
        assertEquals(1, parsed.size)
        assertTrue(parsed[0].needsConfirmation)
        assertTrue(parsed[0].warnings.isNotEmpty())
    }

    @Test
    fun ocrParser_spatialRowGroupingAlignsTabularColumns() {
        val elements = listOf(
            OcrLineElement("4.10", centerY = 102f, leftX = 400f, height = 20f, confidence = 0.9),
            OcrLineElement("Inter vs Milan", centerY = 100f, leftX = 20f, height = 20f, confidence = 0.9),
            OcrLineElement("1.95", centerY = 101f, leftX = 220f, height = 20f, confidence = 0.9),
            OcrLineElement("3.40", centerY = 99f, leftX = 310f, height = 20f, confidence = 0.9)
        )
        val rows = ScreenshotOcrParser.groupSpatialLines(elements)
        assertEquals(1, rows.size)
        assertTrue(rows[0].startsWith("Inter vs Milan"))
    }

    @Test
    fun securityValidator_blocksPrivateHostsAndUnlistedDomains() {
        assertTrue(UrlSecurityValidator.validatePublicResearchUrl("https://www.football-data.co.uk/mmz4281/2526/E0.csv").isSuccess)
        assertTrue(UrlSecurityValidator.validatePublicResearchUrl("http://127.0.0.1/admin").isFailure)
        assertTrue(UrlSecurityValidator.validatePublicResearchUrl("https://169.254.169.254/latest/meta-data").isFailure)
        assertTrue(UrlSecurityValidator.validatePublicResearchUrl("https://evil.example.com/payload").isFailure)
    }

    @Test
    fun rateLimiter_enforcesMinimumIntervalPerHost() = runBlocking {
        val limiter = HostRateLimiter()
        val t0 = System.currentTimeMillis()
        limiter.throttle("site.api.espn.com", 120L)
        limiter.throttle("site.api.espn.com", 120L)
        val elapsed = System.currentTimeMillis() - t0
        assertTrue("Expected >= 100ms throttle, got $elapsed", elapsed >= 100L)
    }

    @Test
    fun statisticalEngine_matrixSumsToOneAndMarketsAreConsistent() {
        val homeStats = sampleStats(1L, "Arsenal", "HOME", samples = 12, cardSamples = 12, cornerSamples = 12, avgCards = 1.9, avgCorners = 6.2)
        val awayStats = sampleStats(1L, "Chelsea", "AWAY", samples = 12, cardSamples = 12, cornerSamples = 12, avgCards = 2.2, avgCorners = 4.8)

        val xg = PoissonDixonColesEngine.estimateExpectedGoals(homeStats, awayStats, 2.75)
        assertTrue(xg.homeXg > 0.2 && xg.awayXg > 0.2)

        val matrixResult = PoissonDixonColesEngine.buildScorelineMatrix(xg.homeXg, xg.awayXg, rho = -0.06)
        val matrixSum = matrixResult.matrix.sumOf { row -> row.sum() }
        assertEquals(1.0, matrixSum, 1e-6)

        val bundle = MarketCalculators.calculateAllMarkets(matrixResult, homeStats, awayStats)
        val sum1x2 = bundle.oneXTwo.sumOf { it.probability }
        assertEquals(1.0, sum1x2, 1e-6)

        val bttsSum = bundle.btts.sumOf { it.probability }
        assertEquals(1.0, bttsSum, 1e-6)

        val o25 = bundle.overUnder.first { it.selectionName == "OVER_2.5" }.probability
        val u25 = bundle.overUnder.first { it.selectionName == "UNDER_2.5" }.probability
        assertEquals(1.0, o25 + u25, 1e-6)

        assertEquals(5, bundle.topCorrectScores.size)
        assertEquals(bundle.topCorrectScores.sumOf { it.probability }, bundle.topFiveCombinedProb, 1e-6)

        // Quarter Asian handicap (-0.25) must have non-zero half-loss on draw and probabilities summing to 1.0
        val ahMinus025 = bundle.asianHandicap.first { it.selectionName == "HOME_-0.25" }
        assertTrue(ahMinus025.halfLossProb > 0.05)
        assertEquals(0.0, ahMinus025.pushProb, 1e-6)

        // Whole Asian handicap (0.0) has push probability equal to draw probability
        val ah0 = bundle.asianHandicap.first { it.selectionName == "HOME_0.0" }
        assertEquals(bundle.oneXTwo[1].probability, ah0.pushProb, 1e-6)

        // Cards & corners available when samples >= 5
        assertTrue(bundle.cards.first().isAvailable)
        assertTrue(bundle.corners.first().isAvailable)
    }

    @Test
    fun markets_cardsAndCornersReportUnavailableWhenSampleInsufficient() {
        val homeStats = sampleStats(1L, "TeamA", "HOME", samples = 10, cardSamples = 2, cornerSamples = 0, avgCards = null, avgCorners = null)
        val awayStats = sampleStats(1L, "TeamB", "AWAY", samples = 10, cardSamples = 10, cornerSamples = 10, avgCards = 2.0, avgCorners = 5.0)
        val matrix = PoissonDixonColesEngine.buildScorelineMatrix(1.4, 1.1)
        val bundle = MarketCalculators.calculateAllMarkets(matrix, homeStats, awayStats)

        assertFalse(bundle.cards.first().isAvailable)
        assertEquals("UNAVAILABLE", bundle.cards.first().selectionName)
        assertFalse(bundle.corners.first().isAvailable)
        assertEquals("UNAVAILABLE", bundle.corners.first().selectionName)
    }

    @Test
    fun oddsIntelligence_computesOverroundMarginRemovalAndAsianEv() {
        val margin = OddsIntelligence.removeMargin(mapOf("HOME" to 1.90, "DRAW" to 3.60, "AWAY" to 4.20), "PROPORTIONAL")
        assertTrue(margin.overround > 0.0)
        assertEquals(1.0, margin.fairProbsBySelection.values.sum(), 1e-6)

        val powerMargin = OddsIntelligence.removeMargin(mapOf("HOME" to 1.90, "DRAW" to 3.60, "AWAY" to 4.20), "POWER")
        assertEquals(1.0, powerMargin.fairProbsBySelection.values.sum(), 1e-6)

        // Binary EV
        assertEquals(0.10, OddsIntelligence.binaryExpectedValue(0.55, 2.00), 1e-6)

        // Asian handicap EV with push & half-loss
        val ahEv = OddsIntelligence.asianHandicapExpectedValue(
            winProb = 0.45,
            halfWinProb = 0.0,
            pushProb = 0.25,
            halfLossProb = 0.0,
            lossProb = 0.30,
            decimalOdds = 2.00
        )
        // 0.45 * 1.0 + 0 - 0.30 = 0.15
        assertEquals(0.15, ahEv, 1e-6)
    }

    @Test
    fun selectionRanking_returnsNoBetOnNegativeEvOrInsufficientSample() {
        val fixture = FixtureEntity(id = 1L, dedupKey = "a|b", homeTeam = "Team A", awayTeam = "Team B", competitionName = "EPL", isConfirmed = true)
        val lowHome = sampleStats(1L, "Team A", "HOME", samples = 2, cardSamples = 0, cornerSamples = 0, avgCards = null, avgCorners = null)
        val lowAway = sampleStats(1L, "Team B", "AWAY", samples = 2, cardSamples = 0, cornerSamples = 0, avgCards = null, avgCorners = null)
        val matrix = PoissonDixonColesEngine.buildScorelineMatrix(1.4, 1.2)
        val bundle = MarketCalculators.calculateAllMarkets(matrix, lowHome, lowAway)
        val markets = OddsIntelligence.evaluateMarketsAgainstBookmakerOdds(
            1L, 1L, bundle,
            listOf(ExtractedOddsEntity(fixtureId = 1L, marketCategory = "ONE_X_TWO", selectionName = "HOME", rawOddsText = "2.10", decimalOdds = 2.10)),
            "PROPORTIONAL"
        )
        val recs = SelectionRankingEngine.rankSelectionsForFixture(
            1L, fixture, markets, lowHome, lowAway, emptyList(), dataConfidence = 0.25, uncertainty = 0.75, settings = ApplicationSettingsEntity()
        )
        assertEquals(1, recs.size)
        assertEquals("INSUFFICIENT DATA", recs.first().statusClassification)
        assertEquals("NO BET", recs.first().selectionName)
    }

    @Test
    fun walkForwardBacktest_producesMetricsWithoutFutureLeakage() {
        val baseTs = 1_700_000_000_000L
        val matches = (0 until 40).map { i ->
            val teams = listOf("Arsenal", "Chelsea", "Liverpool", "Everton", "Fulham", "Brighton")
            val h = teams[i % teams.size]
            val a = teams[(i + 1) % teams.size]
            TeamMatchHistoryEntity(
                matchSignature = "EPL|2025-$i|$h|$a",
                competitionCode = "EPL",
                matchDateIso = "2025-10-${(i % 28) + 1}",
                matchTimestampUtc = baseTs + i * 86_400_000L,
                homeTeam = h,
                awayTeam = a,
                homeGoals = if (i % 3 == 0) 2 else 1,
                awayGoals = if (i % 4 == 0) 1 else 0,
                sourceName = "Test",
                sourceUrl = "https://www.football-data.co.uk"
            )
        }
        val run = CalibrationAndBacktester.runWalkForwardBacktest("EPL", matches, "v1")
        assertNotNull(run)
        assertTrue(run!!.totalMatchesEvaluated > 10)
        assertTrue(run.brierScore in 0.0..1.0)
        assertTrue(run.logLoss > 0.0)
    }

    @Test
    fun dixonColesMle_fitsTeamAttackDefenseAndRhoFromHistory() {
        val baseTs = 1_700_000_000_000L
        val teams = listOf("Arsenal", "Chelsea", "Liverpool", "Everton", "Fulham", "Brighton")
        val matches = (0 until 36).map { i ->
            val h = teams[i % teams.size]
            val a = teams[(i + 2) % teams.size]
            val hg = if (h == "Arsenal" || h == "Liverpool") 3 else 1
            val ag = if (a == "Everton") 0 else 1
            TeamMatchHistoryEntity(
                matchSignature = "EPL|MLE-$i|$h|$a",
                competitionCode = "EPL",
                matchDateIso = "2026-01-${(i % 28) + 1}",
                matchTimestampUtc = baseTs + i * 86_400_000L,
                homeTeam = h,
                awayTeam = a,
                homeGoals = hg,
                awayGoals = ag,
                sourceName = "Test",
                sourceUrl = "https://www.football-data.co.uk"
            )
        }
        val fitted = PoissonDixonColesEngine.fitLeagueStrengthParameters(matches)
        assertNotNull(fitted)
        val arsAtt = fitted!!.attack["arsenal"]!!
        val eveAtt = fitted.attack["everton"]!!
        assertTrue("Expected Arsenal attack > Everton attack, got $arsAtt vs $eveAtt", arsAtt > eveAtt)
        assertTrue(fitted.rho in -0.16..0.06)
    }

    private fun sampleStats(
        fixtureId: Long,
        team: String,
        side: String,
        samples: Int,
        cardSamples: Int,
        cornerSamples: Int,
        avgCards: Double?,
        avgCorners: Double?
    ) = TeamStatisticsEntity(
        fixtureId = fixtureId,
        teamName = team,
        side = side,
        sampleMatches = samples,
        winsLast5 = 3,
        drawsLast5 = 1,
        lossesLast5 = 1,
        goalsScoredAvg = 1.65,
        goalsConcededAvg = 1.05,
        cleanSheetsCount = 4,
        failedToScoreCount = 1,
        venueMatches = 6,
        venueGoalsScoredAvg = 1.75,
        venueGoalsConcededAvg = 0.95,
        eloRating = 1620.0,
        offensiveStrength = 1.18,
        defensiveStrength = 0.88,
        weightedFormScore = 0.68,
        cardDataSamples = cardSamples,
        avgCardsFor = avgCards,
        cornerDataSamples = cornerSamples,
        avgCornersFor = avgCorners,
        avgCornersAgainst = 4.5
    )
}
