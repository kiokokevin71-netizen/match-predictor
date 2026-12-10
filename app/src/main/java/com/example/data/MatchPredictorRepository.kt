package com.example.data

import android.net.Uri
import com.example.data.backup.DatabaseBackupManager
import com.example.data.db.ApplicationSettingsEntity
import com.example.data.db.ExtractedOddsEntity
import com.example.data.db.FixtureEntity
import com.example.data.db.MatchPredictorDatabase
import com.example.data.db.PredictionEntity
import com.example.data.db.SettledResultEntity
import com.example.data.db.UploadedScreenshotEntity
import com.example.data.network.PublicFootballResearcher
import com.example.data.network.ResearchQueueState
import com.example.data.ocr.MlKitOcrService
import com.example.data.ocr.ParsedFixtureCandidate
import com.example.data.ocr.ScreenshotOcrParser
import com.example.domain.stats.CalibrationAndBacktester
import com.example.domain.stats.MarketCalculators
import com.example.domain.stats.NarrativeExplainer
import com.example.domain.stats.OddsIntelligence
import com.example.domain.stats.PoissonDixonColesEngine
import com.example.domain.stats.SelectionRankingEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

data class BatchIngestSummary(
    val screenshotsProcessed: Int,
    val fixturesAdded: Int,
    val duplicatesSkipped: Int,
    val errors: List<String>
)

class MatchPredictorRepository(
    private val db: MatchPredictorDatabase,
    private val ocrService: MlKitOcrService,
    private val researcher: PublicFootballResearcher,
    private val explainer: NarrativeExplainer,
    private val backupManager: DatabaseBackupManager
) {
    val competitions = db.competitionDao().observeAll()
    val fixtures = db.fixtureDao().observeAll()
    val screenshots = db.screenshotDao().observeAll()
    val allOdds = db.extractedOddsDao().observeAll()
    val sources = db.researchDao().observeSources()
    val researchJobs = db.researchDao().observeJobs()
    val allEvidence = db.researchDao().observeAllEvidence()
    val matchHistory = db.researchDao().observeMatchHistory()
    val predictions = db.predictionDao().observeAllPredictions()
    val selections = db.predictionDao().observeAllSelections()
    val settledResults = db.predictionDao().observeSettledResults()
    val backtests = db.predictionDao().observeBacktests()
    val settings = db.settingsDao().observeSettings()
    val researchQueueState: StateFlow<ResearchQueueState> = researcher.queueState

    fun observeEvidenceForFixture(fixtureId: Long) = db.researchDao().observeEvidenceForFixture(fixtureId)
    fun observeStatsForFixture(fixtureId: Long) = db.researchDao().observeStatsForFixture(fixtureId)
    fun observeAvailabilityForFixture(fixtureId: Long) = db.researchDao().observeAvailabilityForFixture(fixtureId)
    fun observeOddsForFixture(fixtureId: Long) = db.extractedOddsDao().observeForFixture(fixtureId)
    fun observeLatestPrediction(fixtureId: Long) = db.predictionDao().observeLatestPredictionForFixture(fixtureId)
    fun observeMarketsForPrediction(predictionId: Long) = db.predictionDao().observeMarketsForPrediction(predictionId)

    fun inspectScreenshots(uris: List<Uri>) = uris.map { ocrService.inspectUri(it) }

    suspend fun ingestScreenshots(
        uris: List<Uri>,
        onItemProgress: (Uri, String, Int, Double?, String?) -> Unit = { _, _, _, _, _ -> }
    ): BatchIngestSummary {
        var added = 0
        var dupes = 0
        var processed = 0
        val errors = mutableListOf<String>()

        val results = ocrService.processScreenshotsBatch(uris) { uri, status, res, errMsg ->
            onItemProgress(uri, status, res?.candidates?.size ?: 0, res?.overallConfidence, errMsg)
        }

        for (res in results) {
            res.onSuccess { ocr ->
                processed++
                val screenshotId = db.screenshotDao().insert(
                    UploadedScreenshotEntity(
                        uriString = ocr.uriString,
                        displayName = ocr.displayName,
                        mimeType = ocr.mimeType,
                        fileSizeBytes = ocr.fileSizeBytes,
                        sha256Hash = ocr.sha256Hash,
                        rawOcrText = ocr.rawText,
                        overallOcrConfidence = ocr.overallConfidence
                    )
                )
                val (a, d) = persistCandidates(ocr.candidates, screenshotId)
                added += a
                dupes += d
                if (ocr.candidates.isEmpty()) {
                    errors.add("${ocr.displayName}: No fixture rows detected — check OCR text or add manually.")
                }
            }.onFailure { err ->
                errors.add(err.message ?: "Failed to process screenshot")
            }
        }
        return BatchIngestSummary(processed, added, dupes, errors)
    }

    suspend fun ingestRawTextSlip(rawText: String): BatchIngestSummary {
        val candidates = ScreenshotOcrParser.parseRawText(rawText, baseConfidence = 0.90)
        val (a, d) = persistCandidates(candidates, null)
        return BatchIngestSummary(
            screenshotsProcessed = 0,
            fixturesAdded = a,
            duplicatesSkipped = d,
            errors = if (candidates.isEmpty()) listOf("Could not parse a fixture row. Format: 'Arsenal vs Chelsea 1.85 3.60 4.20'") else emptyList()
        )
    }

    suspend fun addManualFixture(
        homeTeam: String,
        awayTeam: String,
        competitionName: String,
        competitionCode: String?,
        matchDateText: String,
        oddHome: String,
        oddDraw: String,
        oddAway: String
    ): Boolean {
        val dedup = ScreenshotOcrParser.buildDedupKey(homeTeam, awayTeam, matchDateText)
        if (db.fixtureDao().findByDedupKey(dedup) != null) return false

        val id = db.fixtureDao().insertIgnore(
            FixtureEntity(
                dedupKey = dedup,
                homeTeam = homeTeam.trim(),
                awayTeam = awayTeam.trim(),
                competitionName = competitionName.ifBlank { "Unassigned Competition" },
                competitionCode = competitionCode,
                matchDateText = matchDateText.trim(),
                ocrConfidence = 1.0,
                needsConfirmation = false,
                isConfirmed = true
            )
        )
        if (id <= 0L) return false
        val odds = buildList {
            oddHome.trim().toDoubleOrNull()?.takeIf { it > 1.0 }?.let {
                add(ExtractedOddsEntity(fixtureId = id, marketCategory = "ONE_X_TWO", selectionName = "HOME", rawOddsText = oddHome.trim(), decimalOdds = it, ocrConfidence = 1.0, manuallyEdited = true))
            }
            oddDraw.trim().toDoubleOrNull()?.takeIf { it > 1.0 }?.let {
                add(ExtractedOddsEntity(fixtureId = id, marketCategory = "ONE_X_TWO", selectionName = "DRAW", rawOddsText = oddDraw.trim(), decimalOdds = it, ocrConfidence = 1.0, manuallyEdited = true))
            }
            oddAway.trim().toDoubleOrNull()?.takeIf { it > 1.0 }?.let {
                add(ExtractedOddsEntity(fixtureId = id, marketCategory = "ONE_X_TWO", selectionName = "AWAY", rawOddsText = oddAway.trim(), decimalOdds = it, ocrConfidence = 1.0, manuallyEdited = true))
            }
        }
        if (odds.isNotEmpty()) db.extractedOddsDao().upsertAll(odds)
        return true
    }

    private suspend fun persistCandidates(
        candidates: List<ParsedFixtureCandidate>,
        screenshotId: Long?
    ): Pair<Int, Int> {
        var added = 0
        var dupes = 0
        for (c in candidates) {
            if (db.fixtureDao().findByDedupKey(c.dedupKey) != null) {
                dupes++
                continue
            }
            val fixtureId = db.fixtureDao().insertIgnore(
                FixtureEntity(
                    dedupKey = c.dedupKey,
                    screenshotId = screenshotId,
                    homeTeam = c.homeTeam,
                    awayTeam = c.awayTeam,
                    competitionName = c.competitionName,
                    competitionCode = c.competitionCode,
                    matchDateText = c.matchDateText,
                    ocrConfidence = c.ocrConfidence,
                    needsConfirmation = c.needsConfirmation,
                    isConfirmed = !c.needsConfirmation
                )
            )
            if (fixtureId > 0L) {
                added++
                val oddsEntities = c.odds.map { o ->
                    ExtractedOddsEntity(
                        fixtureId = fixtureId,
                        screenshotId = screenshotId,
                        marketCategory = o.marketCategory,
                        selectionName = o.selectionName,
                        lineValue = o.lineValue,
                        rawOddsText = o.rawOddsText,
                        decimalOdds = o.decimalOdds,
                        ocrConfidence = o.confidence
                    )
                }
                if (oddsEntities.isNotEmpty()) {
                    db.extractedOddsDao().upsertAll(oddsEntities)
                }
            } else {
                dupes++
            }
        }
        return added to dupes
    }

    suspend fun updateFixtureDetails(
        fixture: FixtureEntity,
        newHome: String,
        newAway: String,
        newCompName: String,
        newCompCode: String?,
        newDateText: String
    ) {
        db.fixtureDao().update(
            fixture.copy(
                homeTeam = newHome.trim(),
                awayTeam = newAway.trim(),
                competitionName = newCompName.trim(),
                competitionCode = newCompCode,
                matchDateText = newDateText.trim(),
                needsConfirmation = false,
                isConfirmed = true
            )
        )
    }

    suspend fun updateOddPrice(odd: ExtractedOddsEntity, newRawText: String) {
        val parsed = newRawText.trim().toDoubleOrNull() ?: return
        if (parsed <= 1.0) return
        db.extractedOddsDao().upsert(
            odd.copy(
                rawOddsText = newRawText.trim(),
                decimalOdds = parsed,
                manuallyEdited = true,
                ocrConfidence = 1.0
            )
        )
    }

    suspend fun addOrUpdateFixtureOdd(
        fixtureId: Long,
        marketCategory: String,
        selectionName: String,
        lineValue: String,
        rawOddsText: String
    ) {
        val parsed = rawOddsText.trim().toDoubleOrNull() ?: return
        if (parsed <= 1.0) return
        db.extractedOddsDao().upsert(
            ExtractedOddsEntity(
                fixtureId = fixtureId,
                marketCategory = marketCategory,
                selectionName = selectionName,
                lineValue = lineValue,
                rawOddsText = rawOddsText.trim(),
                decimalOdds = parsed,
                ocrConfidence = 1.0,
                manuallyEdited = true
            )
        )
    }

    suspend fun confirmFixtures(ids: List<Long>) {
        if (ids.isNotEmpty()) db.fixtureDao().confirmFixtures(ids)
    }

    suspend fun deleteFixture(fixtureId: Long) {
        db.extractedOddsDao().deleteForFixture(fixtureId)
        db.fixtureDao().deleteById(fixtureId)
    }

    fun pauseResearch() = researcher.pause()
    fun resumeResearch() = researcher.resume()
    fun cancelResearch() = researcher.cancel()

    suspend fun researchConfirmedFixtures(forceRefresh: Boolean = false) {
        val confirmed = db.fixtureDao().getConfirmed()
        val settings = db.settingsDao().getSettings() ?: ApplicationSettingsEntity()
        researcher.researchFixturesBatch(confirmed.map { it.id }, forceRefresh) { fixtureId ->
            if (settings.autoPredictAfterResearch) {
                generatePredictionForFixture(fixtureId)
            }
        }
    }

    suspend fun researchAndPredictSingle(fixtureId: Long, forceRefresh: Boolean = true) {
        val fixture = db.fixtureDao().getById(fixtureId) ?: return
        researcher.researchSingleFixture(fixture, forceRefresh)
        generatePredictionForFixture(fixtureId)
    }

    suspend fun generatePredictionForFixture(fixtureId: Long) {
        val fixture = db.fixtureDao().getById(fixtureId) ?: return
        val stats = db.researchDao().getStatsForFixture(fixtureId)
        val homeStats = stats.firstOrNull { it.side == "HOME" } ?: return
        val awayStats = stats.firstOrNull { it.side == "AWAY" } ?: return

        val competitions = db.competitionDao().getAll()
        val comp = competitions.find { it.code == fixture.competitionCode }
        val settings = db.settingsDao().getSettings() ?: ApplicationSettingsEntity()
        val evidence = db.researchDao().getEvidenceForFixture(fixtureId)
        val availability = db.researchDao().getAvailabilityForFixture(fixtureId)
        val extractedOdds = db.extractedOddsDao().getForFixture(fixtureId)

        val leagueHistory = fixture.competitionCode?.let {
            db.researchDao().getHistoryForCompetition(it)
        }.orEmpty()
        val fittedLeague = PoissonDixonColesEngine.fitLeagueStrengthParameters(leagueHistory)

        val xg = PoissonDixonColesEngine.estimateExpectedGoals(
            homeStats = homeStats,
            awayStats = awayStats,
            leagueAvgGoals = comp?.avgGoalsPerMatch ?: 2.65,
            homeAdvantageFactor = 1.12,
            competitionStrength = comp?.strengthIndex ?: 1.0,
            fittedLeague = fittedLeague
        )

        val matrixResult = PoissonDixonColesEngine.buildScorelineMatrix(
            lambdaHome = xg.homeXg,
            lambdaAway = xg.awayXg,
            rho = xg.dixonColesRho
        )

        val bundle = MarketCalculators.calculateAllMarkets(matrixResult, homeStats, awayStats)
        val modelTag = "v1.0.0-dixon-coles-elo"

        val predictionId = db.predictionDao().insertPrediction(
            PredictionEntity(
                fixtureId = fixtureId,
                modelVersionTag = modelTag,
                homeExpectedGoals = xg.homeXg,
                awayExpectedGoals = xg.awayXg,
                totalExpectedGoals = xg.totalXg,
                homeWinProb = bundle.oneXTwo[0].probability,
                drawProb = bundle.oneXTwo[1].probability,
                awayWinProb = bundle.oneXTwo[2].probability,
                bttsYesProb = bundle.btts[0].probability,
                over25Prob = bundle.overUnder.first { it.selectionName == "OVER_2.5" }.probability,
                dataConfidenceScore = xg.dataConfidence,
                uncertaintyScore = xg.uncertainty,
                sampleSizeHome = homeStats.sampleMatches,
                sampleSizeAway = awayStats.sampleMatches,
                scoreMatrixJson = PoissonDixonColesEngine.serializeMatrix(matrixResult.matrix),
                narrativeReport = ""
            )
        )

        val marketEntities = OddsIntelligence.evaluateMarketsAgainstBookmakerOdds(
            predictionId = predictionId,
            fixtureId = fixtureId,
            bundle = bundle,
            extractedOdds = extractedOdds,
            marginMethod = settings.marginRemovalMethod
        )
        db.predictionDao().insertMarkets(marketEntities)

        val recommendations = SelectionRankingEngine.rankSelectionsForFixture(
            predictionId = predictionId,
            fixture = fixture,
            markets = marketEntities,
            homeStats = homeStats,
            awayStats = awayStats,
            evidence = evidence,
            dataConfidence = xg.dataConfidence,
            uncertainty = xg.uncertainty,
            settings = settings
        )
        db.predictionDao().insertSelections(recommendations)

        val report = explainer.generateReport(
            fixture = fixture,
            homeStats = homeStats,
            awayStats = awayStats,
            xg = xg,
            bundle = bundle,
            evidence = evidence,
            availability = availability,
            recommendations = recommendations,
            settings = settings
        )

        val inserted = db.predictionDao().getLatestPredictionForFixture(fixtureId)
        if (inserted != null && inserted.id == predictionId) {
            db.predictionDao().updatePrediction(inserted.copy(narrativeReport = report))
        }
    }

    suspend fun settleMatchOutcome(
        fixtureId: Long,
        actualHomeGoals: Int,
        actualAwayGoals: Int,
        closingOddsForSelection: Double?
    ) {
        val prediction = db.predictionDao().getLatestPredictionForFixture(fixtureId) ?: return
        val topSelection = db.predictionDao().getSelectionsForPrediction(prediction.id).firstOrNull()

        val brier = CalibrationAndBacktester.brierScore1x2(
            prediction.homeWinProb,
            prediction.drawProb,
            prediction.awayWinProb,
            actualHomeGoals,
            actualAwayGoals
        )
        val logLoss = CalibrationAndBacktester.logLoss1x2(
            prediction.homeWinProb,
            prediction.drawProb,
            prediction.awayWinProb,
            actualHomeGoals,
            actualAwayGoals
        )

        val (status, profit) = evaluateSelectionSettlement(topSelection, actualHomeGoals, actualAwayGoals)
        val clv = if (closingOddsForSelection != null && closingOddsForSelection > 1.0 && topSelection?.bookmakerOdds != null) {
            ((topSelection.bookmakerOdds / closingOddsForSelection) - 1.0) * 100.0
        } else null

        db.predictionDao().upsertSettledResult(
            SettledResultEntity(
                fixtureId = fixtureId,
                predictionId = prediction.id,
                selectionId = topSelection?.id,
                actualHomeGoals = actualHomeGoals,
                actualAwayGoals = actualAwayGoals,
                closingOddsForSelection = closingOddsForSelection,
                outcomeStatus = status,
                profitUnits = profit,
                brierScore1x2 = brier,
                logLoss1x2 = logLoss,
                clvPercent = clv
            )
        )
    }

    internal fun evaluateSelectionSettlement(
        sel: com.example.data.db.RecommendedSelectionEntity?,
        hg: Int,
        ag: Int
    ): Pair<String, Double> {
        if (sel == null || sel.selectionName == "NO BET" || sel.statusClassification == "NO BET" || sel.statusClassification == "INSUFFICIENT DATA") {
            return "NO_BET_SKIPPED" to 0.0
        }
        val odds = sel.bookmakerOdds ?: return "VOID" to 0.0
        val total = hg + ag
        return when (sel.marketCategory) {
            "ONE_X_TWO" -> {
                val won = when (sel.selectionName) {
                    "HOME" -> hg > ag
                    "DRAW" -> hg == ag
                    "AWAY" -> hg < ag
                    else -> false
                }
                if (won) "WON" to (odds - 1.0) else "LOST" to -1.0
            }
            "DOUBLE_CHANCE" -> {
                val won = when (sel.selectionName) {
                    "1X" -> hg >= ag
                    "X2" -> hg <= ag
                    "12" -> hg != ag
                    else -> false
                }
                if (won) "WON" to (odds - 1.0) else "LOST" to -1.0
            }
            "BTTS" -> {
                val bothScored = hg >= 1 && ag >= 1
                val won = (sel.selectionName == "YES" && bothScored) || (sel.selectionName == "NO" && !bothScored)
                if (won) "WON" to (odds - 1.0) else "LOST" to -1.0
            }
            "OVER_UNDER" -> {
                val line = sel.selectionName.substringAfter("_").toDoubleOrNull() ?: 2.5
                val isOver = sel.selectionName.startsWith("OVER")
                val won = if (isOver) total > line else total < line
                if (won) "WON" to (odds - 1.0) else "LOST" to -1.0
            }
            "ASIAN_HANDICAP" -> {
                val isHome = sel.selectionName.startsWith("HOME")
                val line = sel.selectionName.substringAfter("_").toDoubleOrNull() ?: 0.0
                val diff = (if (isHome) (hg - ag) else (ag - hg)).toDouble()
                val isQuarter = abs((line * 4.0) - kotlin.math.round(line * 4.0)) < 1e-6 &&
                    abs((line * 2.0) - kotlin.math.round(line * 2.0)) > 0.1
                if (isQuarter) {
                    val m1 = diff + (line - 0.25)
                    val m2 = diff + (line + 0.25)
                    val s1 = when { m1 > 0 -> 1.0; m1 == 0.0 -> 0.5; else -> 0.0 }
                    val s2 = when { m2 > 0 -> 1.0; m2 == 0.0 -> 0.5; else -> 0.0 }
                    when ((s1 + s2) / 2.0) {
                        1.0 -> "WON" to (odds - 1.0)
                        0.75 -> "HALF_WON" to ((odds - 1.0) * 0.5)
                        0.5 -> "PUSH" to 0.0
                        0.25 -> "HALF_LOST" to -0.5
                        else -> "LOST" to -1.0
                    }
                } else {
                    val margin = diff + line
                    when {
                        margin > 0 -> "WON" to (odds - 1.0)
                        margin == 0.0 -> "PUSH" to 0.0
                        else -> "LOST" to -1.0
                    }
                }
            }
            else -> "VOID" to 0.0
        }
    }

    suspend fun runWalkForwardBacktest(competitionCode: String): Boolean {
        val matches = db.researchDao().getHistoryForCompetition(competitionCode)
        val run = CalibrationAndBacktester.runWalkForwardBacktest(
            competitionCode = competitionCode,
            matches = matches,
            modelVersionTag = "v1.0.0-dixon-coles-elo"
        ) ?: return false
        db.predictionDao().insertBacktest(run)
        return true
    }

    suspend fun setCompetitionEnabled(id: Long, enabled: Boolean) = db.competitionDao().setEnabled(id, enabled)

    suspend fun updateSettings(settings: ApplicationSettingsEntity) = db.settingsDao().upsertSettings(settings)

    suspend fun exportBackup(uri: Uri) = backupManager.exportBackupToUri(uri)
    suspend fun restoreBackup(uri: Uri) = backupManager.restoreBackupFromUri(uri)
}
