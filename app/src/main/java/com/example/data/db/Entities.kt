package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "competitions",
    indices = [Index(value = ["code"], unique = true)]
)
data class CompetitionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val code: String,
    val name: String,
    val country: String,
    val footballDataCode: String?, // e.g., E0, E1, SP1, I1, D1, F1, P1, N1, T1
    val espnSlug: String?,         // e.g., eng.1, uefa.champions
    val openLigaShortcut: String?, // e.g., bl1
    val enabled: Boolean = true,
    val strengthIndex: Double = 1.0,
    val avgGoalsPerMatch: Double = 2.65,
    val hasGoalsHistory: Boolean = false,
    val hasCardsHistory: Boolean = false,
    val hasCornersHistory: Boolean = false,
    val coverageNotes: String = "Pending initial research"
)

@Entity(
    tableName = "teams",
    indices = [Index(value = ["normalizedName"], unique = true)]
)
data class TeamEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val canonicalName: String,
    val normalizedName: String,
    val aliasesCsv: String = "",
    val primaryCompetitionCode: String? = null,
    val currentElo: Double = 1500.0,
    val homeEloAdj: Double = 45.0,
    val awayEloAdj: Double = -45.0,
    val lastUpdatedUtc: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "uploaded_screenshots"
)
data class UploadedScreenshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val sha256Hash: String,
    val rawOcrText: String,
    val overallOcrConfidence: Double,
    val uploadedAtUtc: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "fixtures",
    indices = [Index(value = ["dedupKey"], unique = true)]
)
data class FixtureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dedupKey: String,
    val screenshotId: Long? = null,
    val homeTeam: String,
    val awayTeam: String,
    val competitionName: String,
    val competitionCode: String? = null,
    val matchDateText: String = "",
    val matchTimestampUtc: Long? = null,
    val ocrConfidence: Double = 1.0,
    val needsConfirmation: Boolean = false,
    val isConfirmed: Boolean = false,
    val researchStatus: String = "PENDING", // PENDING, RESEARCHING, COMPLETED, PARTIAL, FAILED
    val createdAtUtc: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "extracted_odds",
    indices = [Index(value = ["fixtureId", "marketCategory", "selectionName", "lineValue"], unique = true)]
)
data class ExtractedOddsEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fixtureId: Long,
    val screenshotId: Long? = null,
    val marketCategory: String, // ONE_X_TWO, OVER_UNDER, BTTS, DOUBLE_CHANCE, ASIAN_HANDICAP, CARDS, CORNERS, CORRECT_SCORE
    val selectionName: String,  // e.g., HOME, DRAW, AWAY, OVER_2_5, BTTS_YES, AH_HOME_-0.25
    val lineValue: String = "", // e.g., "2.5", "-0.25", ""
    val rawOddsText: String,    // Preserved verbatim bookmaker price string
    val decimalOdds: Double,
    val ocrConfidence: Double = 1.0,
    val manuallyEdited: Boolean = false,
    val extractedAtUtc: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "source_registry",
    indices = [Index(value = ["domain"], unique = true)]
)
data class SourceRegistryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val domain: String,
    val baseUrl: String,
    val sourceType: String, // RESULTS_CSV, OFFICIAL_API, KNOWLEDGE_BASE, NEWS
    val baseQualityScore: Double, // 0.0 - 1.0
    val minIntervalMs: Long = 1000L,
    val lastSuccessUtc: Long? = null,
    val lastFailureUtc: Long? = null,
    val consecutiveFailures: Int = 0
)

@Entity(tableName = "research_jobs")
data class ResearchJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fixtureId: Long,
    val stage: String, // QUEUED, IDENTIFYING, HOME_RESEARCH, AWAY_RESEARCH, HISTORY, TEAM_NEWS, VALIDATING, MODEL_READY, PAUSED, CANCELLED, COMPLETED, FAILED
    val statusMessage: String = "",
    val progressPercent: Int = 0,
    val startedAtUtc: Long = System.currentTimeMillis(),
    val updatedAtUtc: Long = System.currentTimeMillis(),
    val completedAtUtc: Long? = null,
    val errorDetail: String? = null
)

@Entity(
    tableName = "research_evidence",
    indices = [Index(value = ["fixtureId", "evidenceHash"], unique = true)]
)
data class ResearchEvidenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fixtureId: Long,
    val teamName: String,
    val category: String, // RECENT_FORM, HOME_AWAY, H2H, SQUAD_NEWS, LEAGUE_CONTEXT, SOURCE_FAILURE
    val title: String,
    val summaryText: String,
    val sourceName: String,
    val sourceUrl: String,
    val retrievedAtUtc: Long,
    val publishedAtText: String? = null,
    val freshnessStatus: String, // FRESH, AGING, STALE, UNKNOWN
    val qualityScore: Double,
    val verificationStatus: String, // VERIFIED, CORROBORATED, UNVERIFIED, CONFLICTING, FAILED
    val evidenceHash: String
)

@Entity(
    tableName = "team_match_history",
    indices = [Index(value = ["matchSignature"], unique = true)]
)
data class TeamMatchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val matchSignature: String,
    val competitionCode: String,
    val matchDateIso: String,
    val matchTimestampUtc: Long,
    val homeTeam: String,
    val awayTeam: String,
    val homeGoals: Int,
    val awayGoals: Int,
    val homeShots: Int? = null,
    val awayShots: Int? = null,
    val homeShotsOnTarget: Int? = null,
    val awayShotsOnTarget: Int? = null,
    val homeCorners: Int? = null,
    val awayCorners: Int? = null,
    val homeYellowCards: Int? = null,
    val awayYellowCards: Int? = null,
    val homeRedCards: Int? = null,
    val awayRedCards: Int? = null,
    val closingHomeOdds: Double? = null,
    val closingDrawOdds: Double? = null,
    val closingAwayOdds: Double? = null,
    val sourceName: String,
    val sourceUrl: String,
    val retrievedAtUtc: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "team_statistics",
    indices = [Index(value = ["fixtureId", "teamName", "side"], unique = true)]
)
data class TeamStatisticsEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fixtureId: Long,
    val teamName: String,
    val side: String, // HOME or AWAY
    val sampleMatches: Int,
    val winsLast5: Int,
    val drawsLast5: Int,
    val lossesLast5: Int,
    val goalsScoredAvg: Double,
    val goalsConcededAvg: Double,
    val cleanSheetsCount: Int,
    val failedToScoreCount: Int,
    val venueMatches: Int,
    val venueGoalsScoredAvg: Double,
    val venueGoalsConcededAvg: Double,
    val eloRating: Double,
    val offensiveStrength: Double,
    val defensiveStrength: Double,
    val weightedFormScore: Double,
    val cardDataSamples: Int,
    val avgCardsFor: Double?,
    val cornerDataSamples: Int,
    val avgCornersFor: Double?,
    val avgCornersAgainst: Double?,
    val leaguePosition: Int? = null,
    val restDays: Int? = null,
    val computedAtUtc: Long = System.currentTimeMillis()
)

@Entity(tableName = "player_availability")
data class PlayerAvailabilityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fixtureId: Long,
    val teamName: String,
    val playerName: String,
    val roleOrPosition: String,
    val status: String, // INJURED, SUSPENDED, DOUBTFUL, CONFIRMED_OUT, MANAGER_CHANGE
    val details: String,
    val sourceName: String,
    val sourceUrl: String,
    val retrievedAtUtc: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "model_versions",
    indices = [Index(value = ["versionTag"], unique = true)]
)
data class ModelVersionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val versionTag: String,
    val description: String,
    val dixonColesRho: Double,
    val halfLifeDays: Double,
    val homeAdvantageFactor: Double,
    val createdAtUtc: Long = System.currentTimeMillis()
)

@Entity(tableName = "predictions")
data class PredictionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fixtureId: Long,
    val modelVersionTag: String,
    val homeExpectedGoals: Double,
    val awayExpectedGoals: Double,
    val totalExpectedGoals: Double,
    val homeWinProb: Double,
    val drawProb: Double,
    val awayWinProb: Double,
    val bttsYesProb: Double,
    val over25Prob: Double,
    val dataConfidenceScore: Double, // 0.0 - 1.0
    val uncertaintyScore: Double,    // 0.0 - 1.0
    val sampleSizeHome: Int,
    val sampleSizeAway: Int,
    val scoreMatrixJson: String,     // 8x8 probabilities serialized
    val narrativeReport: String,
    val createdAtUtc: Long = System.currentTimeMillis()
)

@Entity(tableName = "prediction_markets")
data class PredictionMarketEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val predictionId: Long,
    val fixtureId: Long,
    val marketCategory: String, // ONE_X_TWO, OVER_UNDER, BTTS, DOUBLE_CHANCE, CORRECT_SCORE, ASIAN_HANDICAP, CARDS, CORNERS
    val selectionName: String,
    val lineValue: String = "",
    val isAvailable: Boolean = true,
    val unavailableReason: String? = null,
    val modelProbability: Double = 0.0,
    val halfWinProb: Double = 0.0,
    val pushProb: Double = 0.0,
    val halfLossProb: Double = 0.0,
    val lossProb: Double = 0.0,
    val fairOdds: Double? = null,
    val bookmakerOdds: Double? = null,
    val rawImpliedProb: Double? = null,
    val marginAdjustedProb: Double? = null,
    val bookmakerOverround: Double? = null,
    val expectedValue: Double? = null,
    val probabilityEdge: Double? = null,
    val priceDifference: Double? = null
)

@Entity(tableName = "recommended_selections")
data class RecommendedSelectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val predictionId: Long,
    val fixtureId: Long,
    val fixtureLabel: String,
    val competitionName: String,
    val matchDateText: String,
    val marketCategory: String,
    val selectionName: String,
    val modelProbability: Double,
    val bookmakerOdds: Double?,
    val fairOdds: Double?,
    val expectedValue: Double?,
    val probabilityEdge: Double?,
    val dataConfidence: Double,
    val uncertaintyScore: Double,
    val compositeRankScore: Double,
    val statusClassification: String, // STRONG CANDIDATE, VALUE CANDIDATE, LOW CONFIDENCE, INSUFFICIENT DATA, NO BET
    val rankingDimension: String,     // BEST_SUPPORTED, HIGHEST_EV, HIGHEST_PROB, LOWEST_UNCERTAINTY
    val supportingEvidence: String,
    val riskWarnings: String,
    val createdAtUtc: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "settled_results",
    indices = [Index(value = ["fixtureId"], unique = true)]
)
data class SettledResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fixtureId: Long,
    val predictionId: Long,
    val selectionId: Long?,
    val actualHomeGoals: Int,
    val actualAwayGoals: Int,
    val actualTotalCards: Int? = null,
    val actualTotalCorners: Int? = null,
    val closingOddsForSelection: Double? = null,
    val outcomeStatus: String, // WON, HALF_WON, PUSH, HALF_LOST, LOST, VOID, NO_BET_SKIPPED
    val profitUnits: Double,
    val brierScore1x2: Double,
    val logLoss1x2: Double,
    val clvPercent: Double? = null,
    val settledAtUtc: Long = System.currentTimeMillis()
)

@Entity(tableName = "backtest_runs")
data class BacktestRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val competitionCode: String,
    val modelVersionTag: String,
    val totalMatchesEvaluated: Int,
    val accuracy1x2: Double,
    val brierScore: Double,
    val logLoss: Double,
    val calibrationBinsJson: String,
    val executedAtUtc: Long = System.currentTimeMillis()
)

@Entity(tableName = "application_settings")
data class ApplicationSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val marginRemovalMethod: String = "PROPORTIONAL", // PROPORTIONAL, POWER
    val minEvThreshold: Double = 0.03,
    val minDataConfidence: Double = 0.55,
    val researchThrottleMs: Long = 1000L,
    val cacheTtlHours: Int = 6,
    val optionalLocalLlmUrl: String = "",
    val optionalLocalLlmModel: String = "",
    val autoPredictAfterResearch: Boolean = true,
    val updatedAtUtc: Long = System.currentTimeMillis()
)
