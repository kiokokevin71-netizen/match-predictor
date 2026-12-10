package com.example.domain.stats

import com.example.data.db.ApplicationSettingsEntity
import com.example.data.db.BacktestRunEntity
import com.example.data.db.FixtureEntity
import com.example.data.db.PredictionMarketEntity
import com.example.data.db.RecommendedSelectionEntity
import com.example.data.db.ResearchEvidenceEntity
import com.example.data.db.TeamMatchHistoryEntity
import com.example.data.db.TeamStatisticsEntity
import java.util.Locale
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow

object SelectionRankingEngine {

    fun rankSelectionsForFixture(
        predictionId: Long,
        fixture: FixtureEntity,
        markets: List<PredictionMarketEntity>,
        homeStats: TeamStatisticsEntity,
        awayStats: TeamStatisticsEntity,
        evidence: List<ResearchEvidenceEntity>,
        dataConfidence: Double,
        uncertainty: Double,
        settings: ApplicationSettingsEntity
    ): List<RecommendedSelectionEntity> {
        val fixtureLabel = "${fixture.homeTeam} vs ${fixture.awayTeam}"
        val availableMarkets = markets.filter { it.isAvailable && it.marketCategory != "CORRECT_SCORE" }
        val minSamples = minOf(homeStats.sampleMatches, awayStats.sampleMatches)

        val avgSourceQuality = if (evidence.isNotEmpty()) {
            evidence.filter { it.verificationStatus != "FAILED" }.map { it.qualityScore }.average()
                .takeIf { !it.isNaN() } ?: 0.35
        } else 0.20

        // Insufficient data hard guard — never force a betting pick
        if (minSamples < 4 || dataConfidence < 0.38) {
            val bestProbMarket = availableMarkets.maxByOrNull { it.modelProbability }
            return listOf(
                RecommendedSelectionEntity(
                    predictionId = predictionId,
                    fixtureId = fixture.id,
                    fixtureLabel = fixtureLabel,
                    competitionName = fixture.competitionName,
                    matchDateText = fixture.matchDateText,
                    marketCategory = bestProbMarket?.marketCategory ?: "NONE",
                    selectionName = "NO BET",
                    modelProbability = bestProbMarket?.modelProbability ?: 0.0,
                    bookmakerOdds = bestProbMarket?.bookmakerOdds,
                    fairOdds = bestProbMarket?.fairOdds,
                    expectedValue = null,
                    probabilityEdge = null,
                    dataConfidence = dataConfidence,
                    uncertaintyScore = uncertainty,
                    compositeRankScore = 0.0,
                    statusClassification = "INSUFFICIENT DATA",
                    rankingDimension = "BEST_SUPPORTED",
                    supportingEvidence = "Sample size too small (Home: ${homeStats.sampleMatches}, Away: ${awayStats.sampleMatches}).",
                    riskWarnings = "Missing verified historical matches; prediction held as NO BET."
                )
            )
        }

        val candidatesWithOdds = availableMarkets.filter { it.bookmakerOdds != null && it.expectedValue != null }
        val sourceFailures = evidence.count { it.verificationStatus == "FAILED" }
        val warningsBase = buildList {
            if (minSamples < 8) add("Moderate sample size (min $minSamples matches).")
            if (sourceFailures > 0) add("$sourceFailures source(s) failed or rate-limited during research.")
            if (fixture.needsConfirmation) add("OCR extraction flagged low confidence — verify screenshot odds.")
        }

        // If no bookmaker odds were supplied/matched, or no positive EV meets threshold -> NO BET
        val positiveEvCandidates = candidatesWithOdds.filter {
            (it.expectedValue ?: -1.0) >= settings.minEvThreshold &&
                it.modelProbability >= 0.22 &&
                (it.bookmakerOdds ?: 0.0) in 1.10..15.0
        }

        if (candidatesWithOdds.isEmpty() || positiveEvCandidates.isEmpty()) {
            val topProb = availableMarkets.maxByOrNull { it.modelProbability }
            val reason = if (candidatesWithOdds.isEmpty()) {
                "No bookmaker odds attached to compare value against."
            } else {
                "No market clears minimum EV threshold (+${"%.1f".format(Locale.US, settings.minEvThreshold * 100)}%)."
            }
            return listOf(
                RecommendedSelectionEntity(
                    predictionId = predictionId,
                    fixtureId = fixture.id,
                    fixtureLabel = fixtureLabel,
                    competitionName = fixture.competitionName,
                    matchDateText = fixture.matchDateText,
                    marketCategory = topProb?.marketCategory ?: "ONE_X_TWO",
                    selectionName = "NO BET",
                    modelProbability = topProb?.modelProbability ?: 0.0,
                    bookmakerOdds = topProb?.bookmakerOdds,
                    fairOdds = topProb?.fairOdds,
                    expectedValue = candidatesWithOdds.maxOfOrNull { it.expectedValue ?: -1.0 },
                    probabilityEdge = candidatesWithOdds.maxOfOrNull { it.probabilityEdge ?: -1.0 },
                    dataConfidence = dataConfidence,
                    uncertaintyScore = uncertainty,
                    compositeRankScore = 0.05,
                    statusClassification = "NO BET",
                    rankingDimension = "BEST_SUPPORTED",
                    supportingEvidence = "Highest probability model outcome: ${topProb?.selectionName ?: "N/A"} (${"%.1f".format(Locale.US, (topProb?.modelProbability ?: 0.0) * 100)}%).",
                    riskWarnings = (warningsBase + reason).joinToString(" ")
                )
            )
        }

        // Build ranked selections separating EV, Probability, Uncertainty, and Composite Support
        val scored = positiveEvCandidates.map { m ->
            val ev = m.expectedValue ?: 0.0
            val edge = m.probabilityEdge ?: 0.0
            val overroundPenalty = ((m.bookmakerOverround ?: 0.05) * 0.5).coerceIn(0.0, 0.15)
            val composite = (ev.coerceAtMost(0.40) * 2.2) +
                (edge.coerceAtMost(0.20) * 1.5) +
                (m.modelProbability * 0.35) +
                (dataConfidence * 0.30) +
                (avgSourceQuality * 0.15) -
                overroundPenalty -
                (uncertainty * 0.25)

            val status = when {
                dataConfidence < settings.minDataConfidence -> "LOW CONFIDENCE"
                ev >= 0.07 && edge >= 0.04 && dataConfidence >= 0.68 -> "STRONG CANDIDATE"
                ev >= settings.minEvThreshold -> "VALUE CANDIDATE"
                else -> "LOW CONFIDENCE"
            }

            val dim = when {
                m == positiveEvCandidates.maxByOrNull { it.expectedValue ?: -9.0 } -> "HIGHEST_EV"
                m == positiveEvCandidates.maxByOrNull { it.modelProbability } -> "HIGHEST_PROB"
                else -> "BEST_SUPPORTED"
            }

            val evPct = "%.1f".format(Locale.US, ev * 100)
            val probPct = "%.1f".format(Locale.US, m.modelProbability * 100)
            val evidenceText = "${m.marketCategory} ${m.selectionName}: Model $probPct% vs Bookie ${m.bookmakerOdds} " +
                "(Fair ${m.fairOdds?.let { "%.2f".format(Locale.US, it) } ?: "N/A"}), EV +$evPct%. " +
                "Elo ${"%.0f".format(Locale.US, homeStats.eloRating)} vs ${"%.0f".format(Locale.US, awayStats.eloRating)}."

            val warnings = (warningsBase + buildList {
                if (ev > 0.28) add("Large model-bookmaker divergence (+$evPct% EV) — verify team news before staking.")
                if (dataConfidence < settings.minDataConfidence) add("Below configured confidence threshold.")
            }).joinToString(" ").ifBlank { "None" }

            RecommendedSelectionEntity(
                predictionId = predictionId,
                fixtureId = fixture.id,
                fixtureLabel = fixtureLabel,
                competitionName = fixture.competitionName,
                matchDateText = fixture.matchDateText,
                marketCategory = m.marketCategory,
                selectionName = m.selectionName,
                modelProbability = m.modelProbability,
                bookmakerOdds = m.bookmakerOdds,
                fairOdds = m.fairOdds,
                expectedValue = ev,
                probabilityEdge = edge,
                dataConfidence = dataConfidence,
                uncertaintyScore = uncertainty,
                compositeRankScore = composite.coerceAtLeast(0.0),
                statusClassification = status,
                rankingDimension = dim,
                supportingEvidence = evidenceText,
                riskWarnings = warnings
            )
        }

        return scored.sortedByDescending { it.compositeRankScore }.take(3)
    }
}

data class CalibrationBin(
    val binLabel: String,
    val avgPredicted: Double,
    val actualRate: Double,
    val count: Int
)

object CalibrationAndBacktester {

    fun brierScore1x2(pHome: Double, pDraw: Double, pAway: Double, homeGoals: Int, awayGoals: Int): Double {
        val yH = if (homeGoals > awayGoals) 1.0 else 0.0
        val yD = if (homeGoals == awayGoals) 1.0 else 0.0
        val yA = if (homeGoals < awayGoals) 1.0 else 0.0
        return ((pHome - yH).pow(2) + (pDraw - yD).pow(2) + (pAway - yA).pow(2)) / 3.0
    }

    fun logLoss1x2(pHome: Double, pDraw: Double, pAway: Double, homeGoals: Int, awayGoals: Int): Double {
        val eps = 1e-6
        val pTrue = when {
            homeGoals > awayGoals -> pHome
            homeGoals == awayGoals -> pDraw
            else -> pAway
        }.coerceIn(eps, 1.0 - eps)
        return -ln(pTrue)
    }

    fun runWalkForwardBacktest(
        competitionCode: String,
        matches: List<TeamMatchHistoryEntity>,
        modelVersionTag: String
    ): BacktestRunEntity? {
        val sorted = matches.sortedBy { it.matchTimestampUtc }
        if (sorted.size < 25) return null

        val elos = HashMap<String, Double>()
        val gfHist = HashMap<String, MutableList<Int>>()
        val gaHist = HashMap<String, MutableList<Int>>()

        val warmup = (sorted.size / 3).coerceAtLeast(15)
        var evaluated = 0
        var correct1x2 = 0
        var brierSum = 0.0
        var logLossSum = 0.0

        val binPred = Array(5) { mutableListOf<Double>() }
        val binActual = Array(5) { mutableListOf<Double>() }

        sorted.forEachIndexed { idx, m ->
            val hk = m.homeTeam.lowercase(Locale.US)
            val ak = m.awayTeam.lowercase(Locale.US)
            val rH = elos[hk] ?: 1500.0
            val rA = elos[ak] ?: 1500.0

            if (idx >= warmup) {
                val hGf = gfHist[hk]?.takeLast(10)?.average() ?: 1.35
                val hGa = gaHist[hk]?.takeLast(10)?.average() ?: 1.20
                val aGf = gfHist[ak]?.takeLast(10)?.average() ?: 1.15
                val aGa = gaHist[ak]?.takeLast(10)?.average() ?: 1.35

                val eloAdjH = kotlin.math.exp(((rH + 45.0 - rA) / 1600.0).coerceIn(-0.22, 0.22))
                val eloAdjA = kotlin.math.exp((-(rH + 45.0 - rA) / 1600.0).coerceIn(-0.22, 0.22))

                val lamH = ((hGf + aGa) / 2.0 * 1.10 * eloAdjH).coerceIn(0.3, 3.8)
                val lamA = ((aGf + hGa) / 2.0 * 0.92 * eloAdjA).coerceIn(0.25, 3.5)

                val matrix = PoissonDixonColesEngine.buildScorelineMatrix(lamH, lamA, rho = -0.06).matrix
                var pH = 0.0; var pD = 0.0; var pA = 0.0
                for (h in matrix.indices) {
                    for (a in matrix[h].indices) {
                        when {
                            h > a -> pH += matrix[h][a]
                            h == a -> pD += matrix[h][a]
                            else -> pA += matrix[h][a]
                        }
                    }
                }
                val norm = (pH + pD + pA).coerceAtLeast(1e-9)
                pH /= norm; pD /= norm; pA /= norm

                val predOutcome = max(pH, max(pD, pA))
                val isCorrect = when {
                    predOutcome == pH && m.homeGoals > m.awayGoals -> true
                    predOutcome == pD && m.homeGoals == m.awayGoals -> true
                    predOutcome == pA && m.homeGoals < m.awayGoals -> true
                    else -> false
                }
                if (isCorrect) correct1x2++
                brierSum += brierScore1x2(pH, pD, pA, m.homeGoals, m.awayGoals)
                logLossSum += logLoss1x2(pH, pD, pA, m.homeGoals, m.awayGoals)
                evaluated++

                // Calibration bin for Home Win probability
                val bIdx = ((pH * 5.0).toInt()).coerceIn(0, 4)
                binPred[bIdx].add(pH)
                binActual[bIdx].add(if (m.homeGoals > m.awayGoals) 1.0 else 0.0)
            }

            // Update Elo & rolling history strictly AFTER prediction (walk-forward!)
            val expectedH = 1.0 / (1.0 + 10.0.pow((rA - (rH + 55.0)) / 400.0))
            val actualH = when {
                m.homeGoals > m.awayGoals -> 1.0
                m.homeGoals == m.awayGoals -> 0.5
                else -> 0.0
            }
            elos[hk] = rH + 22.0 * (actualH - expectedH)
            elos[ak] = rA + 22.0 * ((1.0 - actualH) - (1.0 - expectedH))
            gfHist.getOrPut(hk) { mutableListOf() }.add(m.homeGoals)
            gaHist.getOrPut(hk) { mutableListOf() }.add(m.awayGoals)
            gfHist.getOrPut(ak) { mutableListOf() }.add(m.awayGoals)
            gaHist.getOrPut(ak) { mutableListOf() }.add(m.homeGoals)
        }

        if (evaluated == 0) return null
        val binsJson = (0 until 5).joinToString(";") { idx ->
            val avgP = if (binPred[idx].isNotEmpty()) binPred[idx].average() else (idx * 0.2 + 0.1)
            val actR = if (binActual[idx].isNotEmpty()) binActual[idx].average() else 0.0
            val label = "${idx * 20}-${(idx + 1) * 20}%"
            "$label,${"%.3f".format(Locale.US, avgP)},${"%.3f".format(Locale.US, actR)},${binPred[idx].size}"
        }

        return BacktestRunEntity(
            competitionCode = competitionCode,
            modelVersionTag = modelVersionTag,
            totalMatchesEvaluated = evaluated,
            accuracy1x2 = correct1x2.toDouble() / evaluated,
            brierScore = brierSum / evaluated,
            logLoss = logLossSum / evaluated,
            calibrationBinsJson = binsJson
        )
    }

    fun parseCalibrationBins(json: String): List<CalibrationBin> {
        if (json.isBlank()) return emptyList()
        return json.split(";").mapNotNull { row ->
            val parts = row.split(",")
            if (parts.size < 4) return@mapNotNull null
            CalibrationBin(
                binLabel = parts[0],
                avgPredicted = parts[1].toDoubleOrNull() ?: 0.0,
                actualRate = parts[2].toDoubleOrNull() ?: 0.0,
                count = parts[3].toIntOrNull() ?: 0
            )
        }
    }
}
