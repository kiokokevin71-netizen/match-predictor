package com.example.domain.stats

import com.example.data.db.TeamMatchHistoryEntity
import com.example.data.db.TeamStatisticsEntity
import com.example.data.ocr.ScreenshotOcrParser
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

data class ExpectedGoalsEstimate(
    val homeXg: Double,
    val awayXg: Double,
    val totalXg: Double,
    val dixonColesRho: Double,
    val homeAttackParam: Double,
    val homeDefenseParam: Double,
    val awayAttackParam: Double,
    val awayDefenseParam: Double,
    val dataConfidence: Double,
    val uncertainty: Double
)

data class ScorelineMatrixResult(
    val maxGoals: Int,
    val matrix: Array<DoubleArray>, // [homeGoals][awayGoals], sums to 1.0
    val tailProbabilityCaptured: Double
)

data class FittedLeagueStrengths(
    val attack: Map<String, Double>,
    val defense: Map<String, Double>,
    val homeAdvantage: Double,
    val rho: Double,
    val leagueAvgGoalsPerTeam: Double
)

object PoissonDixonColesEngine {

    /**
     * Fits time-decayed multiplicative Poisson attack/defense team strength parameters
     * and Dixon-Coles low-score correlation parameter (rho) from historical match results.
     */
    fun fitLeagueStrengthParameters(
        matches: List<TeamMatchHistoryEntity>,
        halfLifeDays: Double = 60.0,
        nowUtc: Long = System.currentTimeMillis()
    ): FittedLeagueStrengths? {
        if (matches.size < 16) return null
        val decayLambda = ln(2.0) / halfLifeDays

        data class WeightedMatch(
            val hKey: String,
            val aKey: String,
            val hg: Int,
            val ag: Int,
            val w: Double
        )

        val weighted = matches.map { m ->
            val daysAgo = ((nowUtc - m.matchTimestampUtc).coerceAtLeast(0L) / 86_400_000.0).coerceAtMost(365.0)
            WeightedMatch(
                hKey = ScreenshotOcrParser.normalizeTeamName(m.homeTeam),
                aKey = ScreenshotOcrParser.normalizeTeamName(m.awayTeam),
                hg = m.homeGoals,
                ag = m.awayGoals,
                w = exp(-decayLambda * daysAgo).coerceAtLeast(0.05)
            )
        }

        val teams = (weighted.map { it.hKey } + weighted.map { it.aKey }).distinct()
        if (teams.size < 4) return null

        val totalW = weighted.sumOf { it.w }.coerceAtLeast(1e-6)
        val avgHomeGoals = weighted.sumOf { it.w * it.hg } / totalW
        val avgAwayGoals = weighted.sumOf { it.w * it.ag } / totalW
        val baseRate = ((avgHomeGoals + avgAwayGoals) / 2.0).coerceIn(0.65, 2.2)
        var homeAdv = (avgHomeGoals / avgAwayGoals.coerceAtLeast(0.4)).coerceIn(1.02, 1.38)

        val attack = teams.associateWith { 1.0 }.toMutableMap()
        val defense = teams.associateWith { 1.0 }.toMutableMap()
        val priorWeight = 2.5 // Bayesian shrinkage prior toward 1.0

        // Iterative Poisson MLE (15 coordinate-ascent sweeps)
        repeat(15) {
            for (t in teams) {
                var numAtt = priorWeight * baseRate
                var denAtt = priorWeight * baseRate
                var numDef = priorWeight * baseRate
                var denDef = priorWeight * baseRate

                for (m in weighted) {
                    if (m.hKey == t) {
                        numAtt += m.w * m.hg
                        denAtt += m.w * baseRate * homeAdv * (defense[m.aKey] ?: 1.0)
                        numDef += m.w * m.ag
                        denDef += m.w * baseRate * (attack[m.aKey] ?: 1.0)
                    } else if (m.aKey == t) {
                        numAtt += m.w * m.ag
                        denAtt += m.w * baseRate * (defense[m.hKey] ?: 1.0)
                        numDef += m.w * m.hg
                        denDef += m.w * baseRate * homeAdv * (attack[m.hKey] ?: 1.0)
                    }
                }
                attack[t] = (numAtt / denAtt.coerceAtLeast(1e-6)).coerceIn(0.40, 2.40)
                defense[t] = (numDef / denDef.coerceAtLeast(1e-6)).coerceIn(0.40, 2.40)
            }

            // Re-center mean attack/defense to 1.0 for identifiability
            val meanAtt = attack.values.average().coerceAtLeast(1e-6)
            val meanDef = defense.values.average().coerceAtLeast(1e-6)
            teams.forEach { t ->
                attack[t] = (attack[t]!! / meanAtt).coerceIn(0.40, 2.40)
                defense[t] = (defense[t]!! / meanDef).coerceIn(0.40, 2.40)
            }

            // Update home advantage multiplier
            var hGoals = 0.0
            var hExpectedBase = 0.0
            for (m in weighted) {
                hGoals += m.w * m.hg
                hExpectedBase += m.w * baseRate * (attack[m.hKey] ?: 1.0) * (defense[m.aKey] ?: 1.0)
            }
            homeAdv = (hGoals / hExpectedBase.coerceAtLeast(1e-6)).coerceIn(1.02, 1.38)
        }

        // Grid search Dixon-Coles low-score correlation rho in [-0.15, 0.05]
        var bestRho = -0.06
        var bestLogLik = Double.NEGATIVE_INFINITY
        var rhoCandidate = -0.15
        while (rhoCandidate <= 0.051) {
            var ll = 0.0
            for (m in weighted) {
                val lamH = (baseRate * homeAdv * (attack[m.hKey] ?: 1.0) * (defense[m.aKey] ?: 1.0)).coerceIn(0.2, 4.5)
                val lamA = (baseRate * (attack[m.aKey] ?: 1.0) * (defense[m.hKey] ?: 1.0)).coerceIn(0.2, 4.5)
                val tau = dixonColesTau(m.hg, m.ag, lamH, lamA, rhoCandidate)
                val p = (poissonPmf(m.hg, lamH) * poissonPmf(m.ag, lamA) * tau).coerceAtLeast(1e-9)
                ll += m.w * ln(p)
            }
            if (ll > bestLogLik) {
                bestLogLik = ll
                bestRho = rhoCandidate
            }
            rhoCandidate += 0.015
        }

        return FittedLeagueStrengths(
            attack = attack,
            defense = defense,
            homeAdvantage = homeAdv,
            rho = bestRho,
            leagueAvgGoalsPerTeam = baseRate
        )
    }

    fun estimateExpectedGoals(
        homeStats: TeamStatisticsEntity,
        awayStats: TeamStatisticsEntity,
        leagueAvgGoals: Double,
        homeAdvantageFactor: Double = 1.12,
        competitionStrength: Double = 1.0,
        fittedLeague: FittedLeagueStrengths? = null
    ): ExpectedGoalsEstimate {
        val hNorm = ScreenshotOcrParser.normalizeTeamName(homeStats.teamName)
        val aNorm = ScreenshotOcrParser.normalizeTeamName(awayStats.teamName)

        val fittedHomeAtt = fittedLeague?.attack?.get(hNorm)
        val fittedHomeDef = fittedLeague?.defense?.get(hNorm)
        val fittedAwayAtt = fittedLeague?.attack?.get(aNorm)
        val fittedAwayDef = fittedLeague?.defense?.get(aNorm)

        val baseTeamRate = fittedLeague?.leagueAvgGoalsPerTeam ?: (leagueAvgGoals / 2.0).coerceIn(0.65, 2.0)
        val effHomeAdv = fittedLeague?.homeAdvantage ?: homeAdvantageFactor
        val rho = fittedLeague?.rho ?: -0.06

        val homeVenueBlend = if (homeStats.venueMatches >= 4) {
            0.65 * homeStats.offensiveStrength + 0.35 * (homeStats.venueGoalsScoredAvg / baseTeamRate)
        } else {
            homeStats.offensiveStrength
        }
        val awayDefBlend = if (awayStats.venueMatches >= 4) {
            0.65 * awayStats.defensiveStrength + 0.35 * (awayStats.venueGoalsConcededAvg / baseTeamRate)
        } else {
            awayStats.defensiveStrength
        }

        val awayVenueBlend = if (awayStats.venueMatches >= 4) {
            0.65 * awayStats.offensiveStrength + 0.35 * (awayStats.venueGoalsScoredAvg / baseTeamRate)
        } else {
            awayStats.offensiveStrength
        }
        val homeDefBlend = if (homeStats.venueMatches >= 4) {
            0.65 * homeStats.defensiveStrength + 0.35 * (homeStats.venueGoalsConcededAvg / baseTeamRate)
        } else {
            homeStats.defensiveStrength
        }

        // Blend MLE league parameters (if available) with empirical venue-adjusted strengths
        val finalHomeAtt = if (fittedHomeAtt != null) 0.55 * fittedHomeAtt + 0.45 * homeVenueBlend else homeVenueBlend
        val finalHomeDef = if (fittedHomeDef != null) 0.55 * fittedHomeDef + 0.45 * homeDefBlend else homeDefBlend
        val finalAwayAtt = if (fittedAwayAtt != null) 0.55 * fittedAwayAtt + 0.45 * awayVenueBlend else awayVenueBlend
        val finalAwayDef = if (fittedAwayDef != null) 0.55 * fittedAwayDef + 0.45 * awayDefBlend else awayDefBlend

        val eloDiff = (homeStats.eloRating + 45.0) - awayStats.eloRating
        val eloAdjHome = exp((eloDiff / 1600.0).coerceIn(-0.22, 0.22))
        val eloAdjAway = exp((-eloDiff / 1600.0).coerceIn(-0.22, 0.22))

        val formAdjHome = (0.92 + 0.16 * homeStats.weightedFormScore).coerceIn(0.88, 1.10)
        val formAdjAway = (0.92 + 0.16 * awayStats.weightedFormScore).coerceIn(0.88, 1.10)

        val rawHomeXg = baseTeamRate * finalHomeAtt * finalAwayDef * effHomeAdv * eloAdjHome * formAdjHome
        val rawAwayXg = baseTeamRate * finalAwayAtt * finalHomeDef * (if (fittedLeague != null) 1.0 else (2.0 - effHomeAdv).coerceIn(0.78, 1.0)) * eloAdjAway * formAdjAway

        val homeXg = rawHomeXg.coerceIn(0.25, 4.20)
        val awayXg = rawAwayXg.coerceIn(0.20, 3.80)

        val effN = min(homeStats.sampleMatches, awayStats.sampleMatches).toDouble()
        val avgN = (homeStats.sampleMatches + awayStats.sampleMatches) / 2.0
        val sampleConfidence = if (avgN <= 0.0) 0.12 else (effN / (effN + 5.0)) * 0.7 + (avgN / (avgN + 6.0)) * 0.3
        val venueBonus = if (homeStats.venueMatches >= 3 && awayStats.venueMatches >= 3) 0.08 else 0.0
        val mleBonus = if (fittedHomeAtt != null && fittedAwayAtt != null) 0.04 else 0.0
        val compScale = competitionStrength.coerceIn(0.85, 1.15)
        val dataConfidence = (sampleConfidence * compScale + venueBonus + mleBonus).coerceIn(0.10, 0.96)
        val uncertainty = (1.0 - dataConfidence).coerceIn(0.04, 0.90)

        return ExpectedGoalsEstimate(
            homeXg = homeXg,
            awayXg = awayXg,
            totalXg = homeXg + awayXg,
            dixonColesRho = rho,
            homeAttackParam = finalHomeAtt,
            homeDefenseParam = finalHomeDef,
            awayAttackParam = finalAwayAtt,
            awayDefenseParam = finalAwayDef,
            dataConfidence = dataConfidence,
            uncertainty = uncertainty
        )
    }

    fun poissonPmf(k: Int, lambda: Double): Double {
        if (k < 0 || lambda <= 0.0) return if (k == 0) 1.0 else 0.0
        var logFact = 0.0
        for (i in 2..k) logFact += ln(i.toDouble())
        return exp(-lambda + k * ln(lambda) - logFact)
    }

    fun dixonColesTau(x: Int, y: Int, lambdaHome: Double, lambdaAway: Double, rho: Double): Double {
        return when {
            x == 0 && y == 0 -> max(0.01, 1.0 - lambdaHome * lambdaAway * rho)
            x == 1 && y == 0 -> max(0.01, 1.0 + lambdaAway * rho)
            x == 0 && y == 1 -> max(0.01, 1.0 + lambdaHome * rho)
            x == 1 && y == 1 -> max(0.01, 1.0 - rho)
            else -> 1.0
        }
    }

    fun buildScorelineMatrix(
        lambdaHome: Double,
        lambdaAway: Double,
        rho: Double = -0.06,
        maxGoals: Int = 7
    ): ScorelineMatrixResult {
        val size = maxGoals + 1
        val matrix = Array(size) { DoubleArray(size) }
        var sum = 0.0

        for (h in 0..maxGoals) {
            val ph = poissonPmf(h, lambdaHome)
            for (a in 0..maxGoals) {
                val pa = poissonPmf(a, lambdaAway)
                val tau = dixonColesTau(h, a, lambdaHome, lambdaAway, rho)
                val p = (ph * pa * tau).coerceAtLeast(0.0)
                matrix[h][a] = p
                sum += p
            }
        }

        val tailCaptured = (1.0 - sum).coerceAtLeast(0.0)
        if (sum > 0.0) {
            for (h in 0..maxGoals) {
                for (a in 0..maxGoals) {
                    matrix[h][a] /= sum
                }
            }
        } else {
            matrix[0][0] = 1.0
        }

        return ScorelineMatrixResult(
            maxGoals = maxGoals,
            matrix = matrix,
            tailProbabilityCaptured = tailCaptured
        )
    }

    fun serializeMatrix(matrix: Array<DoubleArray>): String {
        return matrix.joinToString(";") { row ->
            row.joinToString(",") { "%.6f".format(java.util.Locale.US, it) }
        }
    }

    fun deserializeMatrix(serialized: String): Array<DoubleArray> {
        if (serialized.isBlank()) return Array(8) { DoubleArray(8) }
        val rows = serialized.split(";")
        return Array(rows.size) { r ->
            rows[r].split(",").map { it.toDoubleOrNull() ?: 0.0 }.toDoubleArray()
        }
    }
}
