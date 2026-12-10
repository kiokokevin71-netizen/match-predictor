package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        CompetitionEntity::class,
        TeamEntity::class,
        UploadedScreenshotEntity::class,
        FixtureEntity::class,
        ExtractedOddsEntity::class,
        SourceRegistryEntity::class,
        ResearchJobEntity::class,
        ResearchEvidenceEntity::class,
        TeamMatchHistoryEntity::class,
        TeamStatisticsEntity::class,
        PlayerAvailabilityEntity::class,
        ModelVersionEntity::class,
        PredictionEntity::class,
        PredictionMarketEntity::class,
        RecommendedSelectionEntity::class,
        SettledResultEntity::class,
        BacktestRunEntity::class,
        ApplicationSettingsEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MatchPredictorDatabase : RoomDatabase() {
    abstract fun competitionDao(): CompetitionDao
    abstract fun teamDao(): TeamDao
    abstract fun screenshotDao(): ScreenshotDao
    abstract fun fixtureDao(): FixtureDao
    abstract fun extractedOddsDao(): ExtractedOddsDao
    abstract fun researchDao(): ResearchDao
    abstract fun predictionDao(): PredictionDao
    abstract fun settingsDao(): SettingsDao

    companion object {
        @Volatile
        private var INSTANCE: MatchPredictorDatabase? = null

        fun getInstance(context: Context): MatchPredictorDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(appContext: Context): MatchPredictorDatabase {
            return Room.databaseBuilder(
                appContext,
                MatchPredictorDatabase::class.java,
                "match_predictor.db"
            )
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        CoroutineScope(Dispatchers.IO).launch {
                            seedDefaults(getInstance(appContext))
                        }
                    }
                })
                .build()
        }

        suspend fun seedDefaults(db: MatchPredictorDatabase) {
            db.competitionDao().insertAll(defaultCompetitions())
            db.researchDao().insertSources(defaultSources())
            db.predictionDao().insertModelVersion(
                ModelVersionEntity(
                    versionTag = "v1.0.0-dixon-coles-elo",
                    description = "Time-decayed Elo + iterative opponent-adjusted Poisson with Dixon-Coles low-score correlation.",
                    dixonColesRho = -0.06,
                    halfLifeDays = 60.0,
                    homeAdvantageFactor = 1.12
                )
            )
            if (db.settingsDao().getSettings() == null) {
                db.settingsDao().upsertSettings(ApplicationSettingsEntity())
            }
        }

        fun defaultCompetitions(): List<CompetitionEntity> = listOf(
            CompetitionEntity(1, "EPL", "English Premier League", "England", "E0", "eng.1", null, true, 1.18, 2.82),
            CompetitionEntity(2, "EFL_CH", "English Championship", "England", "E1", "eng.2", null, true, 0.96, 2.58),
            CompetitionEntity(3, "LA_LIGA", "Spanish La Liga", "Spain", "SP1", "esp.1", null, true, 1.14, 2.55),
            CompetitionEntity(4, "SERIE_A", "Italian Serie A", "Italy", "I1", "ita.1", null, true, 1.12, 2.61),
            CompetitionEntity(5, "BUNDESLIGA", "German Bundesliga", "Germany", "D1", "ger.1", "bl1", true, 1.13, 3.05),
            CompetitionEntity(6, "LIGUE_1", "French Ligue 1", "France", "F1", "fra.1", null, true, 1.08, 2.74),
            CompetitionEntity(7, "UCL", "UEFA Champions League", "Europe", null, "uefa.champions", null, true, 1.25, 2.95),
            CompetitionEntity(8, "UEL", "UEFA Europa League", "Europe", null, "uefa.europa", null, true, 1.10, 2.80),
            CompetitionEntity(9, "PRIMEIRA", "Portuguese Primeira Liga", "Portugal", "P1", "por.1", null, true, 1.00, 2.60),
            CompetitionEntity(10, "KPL", "Kenyan Premier League", "Kenya", null, null, null, true, 0.80, 2.15),
            CompetitionEntity(11, "BRASILEIRAO", "Brazilian Serie A", "Brazil", null, "bra.1", null, true, 1.02, 2.42),
            CompetitionEntity(12, "EREDIVISIE", "Dutch Eredivisie", "Netherlands", "N1", "ned.1", null, true, 1.01, 3.08),
            CompetitionEntity(13, "SUPER_LIG", "Turkish Super Lig", "Turkey", "T1", "tur.1", null, true, 0.97, 2.78),
            CompetitionEntity(14, "SAUDI_PRO", "Saudi Pro League", "Saudi Arabia", null, "ksa.1", null, true, 0.95, 2.85)
        )

        fun defaultSources(): List<SourceRegistryEntity> = listOf(
            SourceRegistryEntity(1, "Football-Data.co.uk", "www.football-data.co.uk", "https://www.football-data.co.uk", "RESULTS_CSV", 0.95, 800L),
            SourceRegistryEntity(2, "ESPN Public Soccer API", "site.api.espn.com", "https://site.api.espn.com", "OFFICIAL_API", 0.90, 700L),
            SourceRegistryEntity(3, "OpenLigaDB", "api.openligadb.de", "https://api.openligadb.de", "OFFICIAL_API", 0.92, 600L),
            SourceRegistryEntity(4, "TheSportsDB Public API", "www.thesportsdb.com", "https://www.thesportsdb.com", "OFFICIAL_API", 0.82, 1000L),
            SourceRegistryEntity(5, "Wikipedia Club Context", "en.wikipedia.org", "https://en.wikipedia.org", "KNOWLEDGE_BASE", 0.78, 600L)
        )
    }
}
