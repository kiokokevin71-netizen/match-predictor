package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CompetitionDao {
    @Query("SELECT * FROM competitions ORDER BY id ASC")
    fun observeAll(): Flow<List<CompetitionEntity>>

    @Query("SELECT * FROM competitions ORDER BY id ASC")
    suspend fun getAll(): List<CompetitionEntity>

    @Query("SELECT * FROM competitions WHERE enabled = 1 ORDER BY id ASC")
    suspend fun getEnabled(): List<CompetitionEntity>

    @Query("UPDATE competitions SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<CompetitionEntity>)

    @Update
    suspend fun update(item: CompetitionEntity)
}

@Dao
interface TeamDao {
    @Query("SELECT * FROM teams ORDER BY currentElo DESC")
    fun observeAll(): Flow<List<TeamEntity>>

    @Query("SELECT * FROM teams WHERE normalizedName = :norm LIMIT 1")
    suspend fun findByNormalized(norm: String): TeamEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(team: TeamEntity): Long
}

@Dao
interface ScreenshotDao {
    @Query("SELECT * FROM uploaded_screenshots ORDER BY uploadedAtUtc DESC")
    fun observeAll(): Flow<List<UploadedScreenshotEntity>>

    @Query("SELECT * FROM uploaded_screenshots")
    suspend fun getAll(): List<UploadedScreenshotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: UploadedScreenshotEntity): Long
}

@Dao
interface FixtureDao {
    @Query("SELECT * FROM fixtures ORDER BY createdAtUtc DESC")
    fun observeAll(): Flow<List<FixtureEntity>>

    @Query("SELECT * FROM fixtures WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<FixtureEntity?>

    @Query("SELECT * FROM fixtures WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): FixtureEntity?

    @Query("SELECT * FROM fixtures WHERE dedupKey = :dedupKey LIMIT 1")
    suspend fun findByDedupKey(dedupKey: String): FixtureEntity?

    @Query("SELECT * FROM fixtures WHERE isConfirmed = 1 ORDER BY createdAtUtc DESC")
    suspend fun getConfirmed(): List<FixtureEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(fixture: FixtureEntity): Long

    @Update
    suspend fun update(fixture: FixtureEntity)

    @Query("UPDATE fixtures SET isConfirmed = 1, needsConfirmation = 0 WHERE id IN (:ids)")
    suspend fun confirmFixtures(ids: List<Long>)

    @Query("UPDATE fixtures SET researchStatus = :status WHERE id = :id")
    suspend fun updateResearchStatus(id: Long, status: String)

    @Query("DELETE FROM fixtures WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ExtractedOddsDao {
    @Query("SELECT * FROM extracted_odds ORDER BY fixtureId ASC, marketCategory ASC")
    fun observeAll(): Flow<List<ExtractedOddsEntity>>

    @Query("SELECT * FROM extracted_odds WHERE fixtureId = :fixtureId ORDER BY marketCategory ASC")
    fun observeForFixture(fixtureId: Long): Flow<List<ExtractedOddsEntity>>

    @Query("SELECT * FROM extracted_odds WHERE fixtureId = :fixtureId")
    suspend fun getForFixture(fixtureId: Long): List<ExtractedOddsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ExtractedOddsEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ExtractedOddsEntity)

    @Query("DELETE FROM extracted_odds WHERE fixtureId = :fixtureId")
    suspend fun deleteForFixture(fixtureId: Long)
}

@Dao
interface ResearchDao {
    @Query("SELECT * FROM source_registry ORDER BY baseQualityScore DESC")
    fun observeSources(): Flow<List<SourceRegistryEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSources(sources: List<SourceRegistryEntity>)

    @Update
    suspend fun updateSource(source: SourceRegistryEntity)

    @Query("SELECT * FROM source_registry WHERE domain = :domain LIMIT 1")
    suspend fun findSource(domain: String): SourceRegistryEntity?

    @Query("SELECT * FROM research_jobs ORDER BY updatedAtUtc DESC")
    fun observeJobs(): Flow<List<ResearchJobEntity>>

    @Query("SELECT * FROM research_jobs WHERE fixtureId = :fixtureId ORDER BY id DESC LIMIT 1")
    suspend fun getLatestJobForFixture(fixtureId: Long): ResearchJobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJob(job: ResearchJobEntity): Long

    @Query("SELECT * FROM research_evidence ORDER BY retrievedAtUtc DESC")
    fun observeAllEvidence(): Flow<List<ResearchEvidenceEntity>>

    @Query("SELECT * FROM research_evidence WHERE fixtureId = :fixtureId ORDER BY qualityScore DESC, retrievedAtUtc DESC")
    fun observeEvidenceForFixture(fixtureId: Long): Flow<List<ResearchEvidenceEntity>>

    @Query("SELECT * FROM research_evidence WHERE fixtureId = :fixtureId")
    suspend fun getEvidenceForFixture(fixtureId: Long): List<ResearchEvidenceEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEvidenceIgnore(items: List<ResearchEvidenceEntity>)

    @Query("SELECT * FROM team_match_history ORDER BY matchTimestampUtc DESC")
    fun observeMatchHistory(): Flow<List<TeamMatchHistoryEntity>>

    @Query("SELECT * FROM team_match_history WHERE competitionCode = :compCode ORDER BY matchTimestampUtc ASC")
    suspend fun getHistoryForCompetition(compCode: String): List<TeamMatchHistoryEntity>

    @Query("SELECT * FROM team_match_history ORDER BY matchTimestampUtc DESC")
    suspend fun getAllMatchHistory(): List<TeamMatchHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMatchHistoryIgnore(items: List<TeamMatchHistoryEntity>)

    @Query("SELECT * FROM team_statistics WHERE fixtureId = :fixtureId")
    fun observeStatsForFixture(fixtureId: Long): Flow<List<TeamStatisticsEntity>>

    @Query("SELECT * FROM team_statistics WHERE fixtureId = :fixtureId")
    suspend fun getStatsForFixture(fixtureId: Long): List<TeamStatisticsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTeamStats(items: List<TeamStatisticsEntity>)

    @Query("SELECT * FROM player_availability WHERE fixtureId = :fixtureId")
    fun observeAvailabilityForFixture(fixtureId: Long): Flow<List<PlayerAvailabilityEntity>>

    @Query("SELECT * FROM player_availability WHERE fixtureId = :fixtureId")
    suspend fun getAvailabilityForFixture(fixtureId: Long): List<PlayerAvailabilityEntity>

    @Query("DELETE FROM player_availability WHERE fixtureId = :fixtureId")
    suspend fun deleteAvailabilityForFixture(fixtureId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAvailability(items: List<PlayerAvailabilityEntity>)
}

@Dao
interface PredictionDao {
    @Query("SELECT * FROM model_versions ORDER BY id DESC")
    fun observeModelVersions(): Flow<List<ModelVersionEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertModelVersion(version: ModelVersionEntity)

    @Query("SELECT * FROM predictions ORDER BY createdAtUtc DESC")
    fun observeAllPredictions(): Flow<List<PredictionEntity>>

    @Query("SELECT * FROM predictions WHERE fixtureId = :fixtureId ORDER BY createdAtUtc DESC LIMIT 1")
    fun observeLatestPredictionForFixture(fixtureId: Long): Flow<PredictionEntity?>

    @Query("SELECT * FROM predictions WHERE fixtureId = :fixtureId ORDER BY createdAtUtc DESC LIMIT 1")
    suspend fun getLatestPredictionForFixture(fixtureId: Long): PredictionEntity?

    @Insert
    suspend fun insertPrediction(prediction: PredictionEntity): Long

    @Update
    suspend fun updatePrediction(prediction: PredictionEntity)

    @Query("SELECT * FROM prediction_markets WHERE predictionId = :predictionId ORDER BY id ASC")
    fun observeMarketsForPrediction(predictionId: Long): Flow<List<PredictionMarketEntity>>

    @Query("SELECT * FROM prediction_markets WHERE predictionId = :predictionId ORDER BY id ASC")
    suspend fun getMarketsForPrediction(predictionId: Long): List<PredictionMarketEntity>

    @Insert
    suspend fun insertMarkets(markets: List<PredictionMarketEntity>)

    @Query("SELECT * FROM recommended_selections ORDER BY compositeRankScore DESC")
    fun observeAllSelections(): Flow<List<RecommendedSelectionEntity>>

    @Query("SELECT * FROM recommended_selections WHERE predictionId = :predictionId ORDER BY compositeRankScore DESC")
    suspend fun getSelectionsForPrediction(predictionId: Long): List<RecommendedSelectionEntity>

    @Insert
    suspend fun insertSelections(selections: List<RecommendedSelectionEntity>)

    @Query("SELECT * FROM settled_results ORDER BY settledAtUtc DESC")
    fun observeSettledResults(): Flow<List<SettledResultEntity>>

    @Query("SELECT * FROM settled_results")
    suspend fun getAllSettledResults(): List<SettledResultEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettledResult(result: SettledResultEntity)

    @Query("SELECT * FROM backtest_runs ORDER BY executedAtUtc DESC")
    fun observeBacktests(): Flow<List<BacktestRunEntity>>

    @Insert
    suspend fun insertBacktest(run: BacktestRunEntity)
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM application_settings WHERE id = 1 LIMIT 1")
    fun observeSettings(): Flow<ApplicationSettingsEntity?>

    @Query("SELECT * FROM application_settings WHERE id = 1 LIMIT 1")
    suspend fun getSettings(): ApplicationSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: ApplicationSettingsEntity)
}
