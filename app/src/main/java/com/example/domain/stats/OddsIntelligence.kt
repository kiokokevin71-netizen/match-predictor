package com.example.domain.stats

import com.example.data.db.ExtractedOddsEntity
import com.example.data.db.PredictionMarketEntity
import kotlin.math.abs
import kotlin.math.pow

data class MarginRemovalResult(
    val overround: Double,
    val fairProbsBySelection: Map<String, Double>
)

object OddsIntelligence {

    fun impliedProbability(decimalOdds: Double): Double {
        if (decimalOdds <= 1.0) return 1.0
        return (1.0 / decimalOdds).coerceIn(0.0, 1.0)
    }

    fun fairOdds(probability: Double): Double? {
        if (probability <= 0.0001) return null
        return (1.0 / probability).coerceAtMost(999.0)
    }

    fun binaryExpectedValue(modelProbability: Double, decimalOdds: Double): Double {
        return (modelProbability * decimalOdds) - 1.0
    }

    fun asianHandicapExpectedValue(
        winProb: Double,
        halfWinProb: Double,
        pushProb: Double,
        halfLossProb: Double,
        lossProb: Double,
        decimalOdds: Double
    ): Double {
        val netProfit = decimalOdds - 1.0
        // Push returns stake (0 net profit).
        return (winProb * netProfit) +
            (halfWinProb * (netProfit * 0.5)) -
            (halfLossProb * 0.5) -
            (lossProb * 1.0)
    }

    fun removeMargin(
        oddsBySelection: Map<String, Double>,
        method: String = "PROPORTIONAL"
    ): MarginRemovalResult {
        val valid = oddsBySelection.filterValues { it > 1.0 }
        if (valid.isEmpty()) return MarginRemovalResult(0.0, emptyMap())

        val rawImplied = valid.mapValues { impliedProbability(it.value) }
        val sumRaw = rawImplied.values.sum()
        val overround = sumRaw - 1.0

        if (valid.size == 1 || sumRaw <= 0.0) {
            return MarginRemovalResult(overround, rawImplied)
        }

        val fairProbs = when (method.uppercase()) {
            "POWER" -> removeMarginPower(rawImplied)
            else -> rawImplied.mapValues { (_, p) -> (p / sumRaw).coerceIn(0.0, 1.0) }
        }
        return MarginRemovalResult(overround = overround, fairProbsBySelection = fairProbs)
    }

    private fun removeMarginPower(rawImplied: Map<String, Double>): Map<String, Double> {
        // Find exponent k >= 1 such that sum(p_i^k) = 1.0
        var low = 0.5
        var high = 5.0
        repeat(40) {
            val mid = (low + high) / 2.0
            val sum = rawImplied.values.sumOf { it.pow(mid) }
            if (sum > 1.0) low = mid else high = mid
        }
        val k = (low + high) / 2.0
        val powered = rawImplied.mapValues { (_, p) -> p.pow(k) }
        val norm = powered.values.sum().coerceAtLeast(1e-9)
        return powered.mapValues { (_, p) -> p / norm }
    }

    fun evaluateMarketsAgainstBookmakerOdds(
        predictionId: Long,
        fixtureId: Long,
        bundle: EightMarketsBundle,
        extractedOdds: List<ExtractedOddsEntity>,
        marginMethod: String = "PROPORTIONAL"
    ): List<PredictionMarketEntity> {
        val oddsByGroup = extractedOdds.groupBy { it.marketCategory to it.lineValue }
        val allComputed = bundle.oneXTwo +
            bundle.overUnder +
            bundle.btts +
            bundle.doubleChance +
            bundle.asianHandicap +
            bundle.cards +
            bundle.corners

        val output = mutableListOf<PredictionMarketEntity>()

        // Pre-compute margin removal per market+line group
        val marginCache = HashMap<Pair<String, String>, MarginRemovalResult>()
        for ((key, items) in oddsByGroup) {
            val map = items.associate { it.selectionName to it.decimalOdds }
            marginCache[key] = removeMargin(map, marginMethod)
        }

        for (outcome in allComputed) {
            if (!outcome.isAvailable) {
                output.add(
                    PredictionMarketEntity(
                        predictionId = predictionId,
                        fixtureId = fixtureId,
                        marketCategory = outcome.marketCategory,
                        selectionName = outcome.selectionName,
                        lineValue = outcome.lineValue,
                        isAvailable = false,
                        unavailableReason = outcome.unavailableReason
                    )
                )
                continue
            }

            val groupKey = outcome.marketCategory to outcome.lineValue
            val matchedOdd = extractedOdds.firstOrNull {
                it.marketCategory == outcome.marketCategory &&
                    it.selectionName.equals(outcome.selectionName, ignoreCase = true) &&
                    (outcome.lineValue.isBlank() || it.lineValue == outcome.lineValue)
            }

            val bookieOdds = matchedOdd?.decimalOdds
            val rawImplied = bookieOdds?.let { impliedProbability(it) }
            val marginInfo = marginCache[groupKey]
            val marginAdj = matchedOdd?.let { marginInfo?.fairProbsBySelection?.get(it.selectionName) }
            val overround = marginInfo?.overround

            val fair = fairOdds(outcome.probability)
            val ev = if (bookieOdds != null) {
                if (outcome.marketCategory == "ASIAN_HANDICAP") {
                    val fullWin = (outcome.probability - 0.5 * outcome.halfWinProb).coerceAtLeast(0.0)
                    asianHandicapExpectedValue(
                        winProb = fullWin,
                        halfWinProb = outcome.halfWinProb,
                        pushProb = outcome.pushProb,
                        halfLossProb = outcome.halfLossProb,
                        lossProb = outcome.lossProb,
                        decimalOdds = bookieOdds
                    )
                } else {
                    binaryExpectedValue(outcome.probability, bookieOdds)
                }
            } else null

            val edge = if (marginAdj != null) {
                outcome.probability - marginAdj
            } else if (rawImplied != null) {
                outcome.probability - rawImplied
            } else null

            val priceDiff = if (bookieOdds != null && fair != null) {
                bookieOdds - fair
            } else null

            output.add(
                PredictionMarketEntity(
                    predictionId = predictionId,
                    fixtureId = fixtureId,
                    marketCategory = outcome.marketCategory,
                    selectionName = outcome.selectionName,
                    lineValue = outcome.lineValue,
                    isAvailable = true,
                    modelProbability = outcome.probability,
                    halfWinProb = outcome.halfWinProb,
                    pushProb = outcome.pushProb,
                    halfLossProb = outcome.halfLossProb,
                    lossProb = outcome.lossProb,
                    fairOdds = fair,
                    bookmakerOdds = bookieOdds,
                    rawImpliedProb = rawImplied,
                    marginAdjustedProb = marginAdj,
                    bookmakerOverround = overround,
                    expectedValue = ev,
                    probabilityEdge = edge,
                    priceDifference = priceDiff
                )
            )
        }

        // Also store Top 5 Correct Score entries as PredictionMarketEntity rows
        for (cs in bundle.topCorrectScores) {
            val matchedOdd = extractedOdds.firstOrNull {
                it.marketCategory == "CORRECT_SCORE" && it.selectionName == cs.scoreText
            }
            val bookieOdds = matchedOdd?.decimalOdds
            output.add(
                PredictionMarketEntity(
                    predictionId = predictionId,
                    fixtureId = fixtureId,
                    marketCategory = "CORRECT_SCORE",
                    selectionName = cs.scoreText,
                    lineValue = "",
                    isAvailable = true,
                    modelProbability = cs.probability,
                    fairOdds = fairOdds(cs.probability),
                    bookmakerOdds = bookieOdds,
                    rawImpliedProb = bookieOdds?.let { impliedProbability(it) },
                    expectedValue = bookieOdds?.let { binaryExpectedValue(cs.probability, it) },
                    probabilityEdge = bookieOdds?.let { cs.probability - impliedProbability(it) }
                )
            )
        }

        return output
    }
}
