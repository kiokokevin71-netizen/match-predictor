package com.example.domain.stats

import com.example.data.db.ApplicationSettingsEntity
import com.example.data.db.FixtureEntity
import com.example.data.db.PlayerAvailabilityEntity
import com.example.data.db.RecommendedSelectionEntity
import com.example.data.db.ResearchEvidenceEntity
import com.example.data.db.TeamStatisticsEntity
import com.example.data.network.SafeHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class NarrativeExplainer(private val httpClient: SafeHttpClient) {

    suspend fun generateReport(
        fixture: FixtureEntity,
        homeStats: TeamStatisticsEntity,
        awayStats: TeamStatisticsEntity,
        xg: ExpectedGoalsEstimate,
        bundle: EightMarketsBundle,
        evidence: List<ResearchEvidenceEntity>,
        availability: List<PlayerAvailabilityEntity>,
        recommendations: List<RecommendedSelectionEntity>,
        settings: ApplicationSettingsEntity
    ): String {
        val deterministic = buildDeterministicReport(
            fixture = fixture,
            homeStats = homeStats,
            awayStats = awayStats,
            xg = xg,
            bundle = bundle,
            evidence = evidence,
            availability = availability,
            recommendations = recommendations
        )

        val llmUrl = settings.optionalLocalLlmUrl.trim()
        val llmModel = settings.optionalLocalLlmModel.trim()
        if (llmUrl.isBlank() || llmModel.isBlank()) {
            return deterministic
        }

        // Optional local LLM summarization layer (strictly grounded, never overrides numbers)
        val prompt = """
            You are a football quantitative analyst summarizing verified match evidence.
            Do NOT invent any match scores, statistics, odds, or injuries.
            Keep the summary concise (4 bullet points) based ONLY on these verified facts:
            $deterministic
        """.trimIndent()

        val payload = JSONObject().apply {
            put("model", llmModel)
            put("stream", false)
            put("messages", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("content", prompt)
            }))
        }.toString()

        val response = httpClient.postLocalJson(llmUrl, payload).getOrNull() ?: return deterministic
        val parsed = runCatching {
            val obj = JSONObject(response)
            obj.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.takeIf { it.isNotBlank() }
                ?: obj.optJSONObject("message")?.optString("content")
                ?: obj.optString("response")
        }.getOrNull()

        return if (!parsed.isNullOrBlank()) {
            "$deterministic\n\nLocal Analyst Summary:\n$parsed"
        } else {
            deterministic
        }
    }

    fun buildDeterministicReport(
        fixture: FixtureEntity,
        homeStats: TeamStatisticsEntity,
        awayStats: TeamStatisticsEntity,
        xg: ExpectedGoalsEstimate,
        bundle: EightMarketsBundle,
        evidence: List<ResearchEvidenceEntity>,
        availability: List<PlayerAvailabilityEntity>,
        recommendations: List<RecommendedSelectionEntity>
    ): String {
        val pH = "%.1f".format(Locale.US, bundle.oneXTwo[0].probability * 100)
        val pD = "%.1f".format(Locale.US, bundle.oneXTwo[1].probability * 100)
        val pA = "%.1f".format(Locale.US, bundle.oneXTwo[2].probability * 100)
        val topScore = bundle.topCorrectScores.firstOrNull()
        val conflicts = evidence.filter { it.verificationStatus == "CONFLICTING" }
        val failures = evidence.filter { it.verificationStatus == "FAILED" }
        val topRec = recommendations.firstOrNull()

        return buildString {
            appendLine("Form & Strength: ${fixture.homeTeam} (${homeStats.winsLast5}W-${homeStats.drawsLast5}D-${homeStats.lossesLast5}L last 5, Elo ${"%.0f".format(Locale.US, homeStats.eloRating)}, ${homeStats.sampleMatches} verified matches) hosts ${fixture.awayTeam} (${awayStats.winsLast5}W-${awayStats.drawsLast5}D-${awayStats.lossesLast5}L last 5, Elo ${"%.0f".format(Locale.US, awayStats.eloRating)}, ${awayStats.sampleMatches} verified matches).")
            appendLine("Model Projection: Expected goals ${"%.2f".format(Locale.US, xg.homeXg)} vs ${"%.2f".format(Locale.US, xg.awayXg)} (Total ${"%.2f".format(Locale.US, xg.totalXg)}). 1X2 probabilities: Home $pH% | Draw $pD% | Away $pA%. Most likely scoreline: ${topScore?.scoreText ?: "N/A"} (${"%.1f".format(Locale.US, (topScore?.probability ?: 0.0) * 100)}%).")
            if (availability.isNotEmpty()) {
                appendLine("Squad Availability: ${availability.joinToString("; ") { "${it.playerName} (${it.status})" }}.")
            } else {
                appendLine("Squad Availability: No confirmed absence records retrieved from public APIs.")
            }
            if (conflicts.isNotEmpty() || failures.isNotEmpty()) {
                appendLine("Source Warnings: ${conflicts.size} conflicting record(s), ${failures.size} unavailable/throttled source(s).")
            }
            append("Decision: ${topRec?.statusClassification ?: "NO BET"} — ${topRec?.selectionName ?: "NO BET"} (${topRec?.supportingEvidence ?: "Insufficient edge"}). Confidence ${(xg.dataConfidence * 100).toInt()}%.")
        }
    }
}
