package com.example.domain.stats

import com.example.data.db.TeamStatisticsEntity
import kotlin.math.abs

data class MarketOutcomeProb(
    val marketCategory: String,
    val selectionName: String,
    val lineValue: String = "",
    val isAvailable: Boolean = true,
    val unavailableReason: String? = null,
    val probability: Double = 0.0,
    val halfWinProb: Double = 0.0,
    val pushProb: Double = 0.0,
    val halfLossProb: Double = 0.0,
    val lossProb: Double = 0.0
)

data class CorrectScoreEntry(
    val scoreText: String,
    val homeGoals: Int,
    val awayGoals: Int,
    val probability: Double
)

data class EightMarketsBundle(
    val oneXTwo: List<MarketOutcomeProb>,
    val overUnder: List<MarketOutcomeProb>,
    val btts: List<MarketOutcomeProb>,
    val doubleChance: List<MarketOutcomeProb>,
    val topCorrectScores: List<CorrectScoreEntry>,
    val topFiveCombinedProb: Double,
    val asianHandicap: List<MarketOutcomeProb>,
    val cards: List<MarketOutcomeProb>,
    val expectedTotalCards: Double?,
    val expectedHomeCards: Double?,
    val expectedAwayCards: Double?,
    val corners: List<MarketOutcomeProb>,
    val expectedTotalCorners: Double?,
    val expectedHomeCorners: Double?,
    val expectedAwayCorners: Double?
)

object MarketCalculators {

    private const val MIN_CARD_OR_CORNER_SAMPLES = 5

    fun calculateAllMarkets(
        matrixResult: ScorelineMatrixResult,
        homeStats: TeamStatisticsEntity,
        awayStats: TeamStatisticsEntity
    ): EightMarketsBundle {
        val m = matrixResult.matrix
        val n = m.size

        // 1. 1X2
        var pHome = 0.0
        var pDraw = 0.0
        var pAway = 0.0
        var pBttsYes = 0.0
        val scoreEntries = mutableListOf<CorrectScoreEntry>()

        for (h in 0 until n) {
            for (a in 0 until n) {
                val p = m[h][a]
                when {
                    h > a -> pHome += p
                    h == a -> pDraw += p
                    else -> pAway += p
                }
                if (h >= 1 && a >= 1) pBttsYes += p
                scoreEntries.add(CorrectScoreEntry("$h-$a", h, a, p))
            }
        }
        val sum1x2 = (pHome + pDraw + pAway).coerceAtLeast(1e-9)
        pHome /= sum1x2
        pDraw /= sum1x2
        pAway /= sum1x2

        val oneXTwo = listOf(
            MarketOutcomeProb("ONE_X_TWO", "HOME", probability = pHome),
            MarketOutcomeProb("ONE_X_TWO", "DRAW", probability = pDraw),
            MarketOutcomeProb("ONE_X_TWO", "AWAY", probability = pAway)
        )

        // 2. Over/Under Goals (0.5, 1.5, 2.5, 3.5, 4.5)
        val overUnder = listOf(0.5, 1.5, 2.5, 3.5, 4.5).flatMap { line ->
            var pOver = 0.0
            for (h in 0 until n) {
                for (a in 0 until n) {
                    if ((h + a).toDouble() > line) pOver += m[h][a]
                }
            }
            pOver = pOver.coerceIn(0.0, 1.0)
            val pUnder = (1.0 - pOver).coerceIn(0.0, 1.0)
            val lineStr = line.toString()
            listOf(
                MarketOutcomeProb("OVER_UNDER", "OVER_$lineStr", lineValue = lineStr, probability = pOver),
                MarketOutcomeProb("OVER_UNDER", "UNDER_$lineStr", lineValue = lineStr, probability = pUnder)
            )
        }

        // 3. BTTS
        val pBttsNo = (1.0 - pBttsYes).coerceIn(0.0, 1.0)
        val btts = listOf(
            MarketOutcomeProb("BTTS", "YES", probability = pBttsYes.coerceIn(0.0, 1.0)),
            MarketOutcomeProb("BTTS", "NO", probability = pBttsNo)
        )

        // 4. Double Chance
        val doubleChance = listOf(
            MarketOutcomeProb("DOUBLE_CHANCE", "1X", probability = (pHome + pDraw).coerceIn(0.0, 1.0)),
            MarketOutcomeProb("DOUBLE_CHANCE", "X2", probability = (pDraw + pAway).coerceIn(0.0, 1.0)),
            MarketOutcomeProb("DOUBLE_CHANCE", "12", probability = (pHome + pAway).coerceIn(0.0, 1.0))
        )

        // 5. Correct Score (Top 5)
        val topScores = scoreEntries.sortedByDescending { it.probability }.take(5)
        val topFiveSum = topScores.sumOf { it.probability }

        // 6. Asian Handicap (half-goal, whole-goal, quarter-goal lines)
        val ahLines = listOf(-1.5, -1.25, -1.0, -0.75, -0.5, -0.25, 0.0, 0.25, 0.5, 0.75, 1.0, 1.25, 1.5)
        val asianHandicap = ahLines.flatMap { line ->
            val lineStr = formatHandicapLine(line)
            val invLineStr = formatHandicapLine(-line)
            listOf(
                computeAsianHandicapOutcome(m, line, isHome = true, lineStr = lineStr),
                computeAsianHandicapOutcome(m, -line, isHome = false, lineStr = invLineStr)
            )
        }

        // 7. Cards (STRICTLY independent of goals — UNAVAILABLE if sample size < 5)
        val cardsAvailable = homeStats.cardDataSamples >= MIN_CARD_OR_CORNER_SAMPLES &&
            awayStats.cardDataSamples >= MIN_CARD_OR_CORNER_SAMPLES &&
            homeStats.avgCardsFor != null && awayStats.avgCardsFor != null

        val expectedHomeCards: Double?
        val expectedAwayCards: Double?
        val expectedTotalCards: Double?
        val cardsMarkets: List<MarketOutcomeProb>

        if (cardsAvailable) {
            val hc = (homeStats.avgCardsFor ?: 1.8).coerceIn(0.4, 5.0)
            val ac = (awayStats.avgCardsFor ?: 1.9).coerceIn(0.4, 5.0)
            expectedHomeCards = hc
            expectedAwayCards = ac
            expectedTotalCards = hc + ac
            cardsMarkets = listOf(2.5, 3.5, 4.5, 5.5).flatMap { line ->
                val pOver = poissonOver(expectedTotalCards, line)
                val lineStr = line.toString()
                listOf(
                    MarketOutcomeProb("CARDS", "OVER_$lineStr", lineValue = lineStr, isAvailable = true, probability = pOver),
                    MarketOutcomeProb("CARDS", "UNDER_$lineStr", lineValue = lineStr, isAvailable = true, probability = 1.0 - pOver)
                )
            }
        } else {
            expectedHomeCards = null
            expectedAwayCards = null
            expectedTotalCards = null
            cardsMarkets = listOf(
                MarketOutcomeProb(
                    marketCategory = "CARDS",
                    selectionName = "UNAVAILABLE",
                    lineValue = "3.5",
                    isAvailable = false,
                    unavailableReason = "UNAVAILABLE — need >= $MIN_CARD_OR_CORNER_SAMPLES matches with verified card data per team (Home: ${homeStats.cardDataSamples}, Away: ${awayStats.cardDataSamples})."
                )
            )
        }

        // 8. Corners (STRICTLY independent of goals — UNAVAILABLE if sample size < 5)
        val cornersAvailable = homeStats.cornerDataSamples >= MIN_CARD_OR_CORNER_SAMPLES &&
            awayStats.cornerDataSamples >= MIN_CARD_OR_CORNER_SAMPLES &&
            homeStats.avgCornersFor != null && awayStats.avgCornersFor != null

        val expectedHomeCorners: Double?
        val expectedAwayCorners: Double?
        val expectedTotalCorners: Double?
        val cornersMarkets: List<MarketOutcomeProb>

        if (cornersAvailable) {
            val hFor = homeStats.avgCornersFor ?: 5.0
            val aAgainst = awayStats.avgCornersAgainst ?: 5.0
            val aFor = awayStats.avgCornersFor ?: 4.5
            val hAgainst = homeStats.avgCornersAgainst ?: 4.5
            val hc = (0.60 * hFor + 0.40 * aAgainst).coerceIn(1.5, 11.0)
            val ac = (0.60 * aFor + 0.40 * hAgainst).coerceIn(1.5, 11.0)
            expectedHomeCorners = hc
            expectedAwayCorners = ac
            expectedTotalCorners = hc + ac
            cornersMarkets = listOf(7.5, 8.5, 9.5, 10.5, 11.5).flatMap { line ->
                val pOver = poissonOver(expectedTotalCorners, line)
                val lineStr = line.toString()
                listOf(
                    MarketOutcomeProb("CORNERS", "OVER_$lineStr", lineValue = lineStr, isAvailable = true, probability = pOver),
                    MarketOutcomeProb("CORNERS", "UNDER_$lineStr", lineValue = lineStr, isAvailable = true, probability = 1.0 - pOver)
                )
            }
        } else {
            expectedHomeCorners = null
            expectedAwayCorners = null
            expectedTotalCorners = null
            cornersMarkets = listOf(
                MarketOutcomeProb(
                    marketCategory = "CORNERS",
                    selectionName = "UNAVAILABLE",
                    lineValue = "9.5",
                    isAvailable = false,
                    unavailableReason = "UNAVAILABLE — need >= $MIN_CARD_OR_CORNER_SAMPLES matches with verified corner data per team (Home: ${homeStats.cornerDataSamples}, Away: ${awayStats.cornerDataSamples})."
                )
            )
        }

        return EightMarketsBundle(
            oneXTwo = oneXTwo,
            overUnder = overUnder,
            btts = btts,
            doubleChance = doubleChance,
            topCorrectScores = topScores,
            topFiveCombinedProb = topFiveSum,
            asianHandicap = asianHandicap,
            cards = cardsMarkets,
            expectedTotalCards = expectedTotalCards,
            expectedHomeCards = expectedHomeCards,
            expectedAwayCards = expectedAwayCards,
            corners = cornersMarkets,
            expectedTotalCorners = expectedTotalCorners,
            expectedHomeCorners = expectedHomeCorners,
            expectedAwayCorners = expectedAwayCorners
        )
    }

    fun computeAsianHandicapOutcome(
        matrix: Array<DoubleArray>,
        handicapForSide: Double,
        isHome: Boolean,
        lineStr: String
    ): MarketOutcomeProb {
        val n = matrix.size
        var winP = 0.0
        var halfWinP = 0.0
        var pushP = 0.0
        var halfLossP = 0.0
        var lossP = 0.0

        val isQuarter = abs((handicapForSide * 4.0) - kotlin.math.round(handicapForSide * 4.0)) < 1e-6 &&
            abs((handicapForSide * 2.0) - kotlin.math.round(handicapForSide * 2.0)) > 0.1

        for (h in 0 until n) {
            for (a in 0 until n) {
                val p = matrix[h][a]
                val goalDiff = if (isHome) (h - a).toDouble() else (a - h).toDouble()
                if (isQuarter) {
                    // Split stake equally between (handicap - 0.25) and (handicap + 0.25)
                    val h1 = handicapForSide - 0.25
                    val h2 = handicapForSide + 0.25
                    val r1 = goalDiff + h1
                    val r2 = goalDiff + h2
                    val score1 = when { r1 > 0.0 -> 1.0; r1 == 0.0 -> 0.5; else -> 0.0 }
                    val score2 = when { r2 > 0.0 -> 1.0; r2 == 0.0 -> 0.5; else -> 0.0 }
                    val avg = (score1 + score2) / 2.0
                    when {
                        avg == 1.0 -> winP += p
                        avg == 0.75 -> halfWinP += p
                        avg == 0.5 -> pushP += p
                        avg == 0.25 -> halfLossP += p
                        else -> lossP += p
                    }
                } else {
                    val margin = goalDiff + handicapForSide
                    when {
                        margin > 0.0 -> winP += p
                        margin == 0.0 -> pushP += p
                        else -> lossP += p
                    }
                }
            }
        }

        val sidePrefix = if (isHome) "HOME" else "AWAY"
        val effectiveWinProb = winP + 0.5 * halfWinP
        return MarketOutcomeProb(
            marketCategory = "ASIAN_HANDICAP",
            selectionName = "${sidePrefix}_$lineStr",
            lineValue = lineStr,
            isAvailable = true,
            probability = effectiveWinProb.coerceIn(0.0, 1.0),
            halfWinProb = halfWinP,
            pushProb = pushP,
            halfLossProb = halfLossP,
            lossProb = lossP
        )
    }

    private fun poissonOver(lambda: Double, line: Double): Double {
        val maxUnder = kotlin.math.floor(line).toInt()
        var pUnderOrEqual = 0.0
        for (k in 0..maxUnder) {
            pUnderOrEqual += PoissonDixonColesEngine.poissonPmf(k, lambda)
        }
        return (1.0 - pUnderOrEqual).coerceIn(0.0, 1.0)
    }

    private fun formatHandicapLine(line: Double): String {
        val cleaned = if (abs(line) < 1e-6) 0.0 else line
        val s = if (cleaned == kotlin.math.floor(cleaned) && abs(cleaned - kotlin.math.round(cleaned)) < 1e-6) {
            "${cleaned.toInt()}.0"
        } else {
            cleaned.toString()
        }
        return if (cleaned > 0.0 && !s.startsWith("+")) "+$s" else s
    }
}
