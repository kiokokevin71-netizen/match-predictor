package com.example

import android.app.Application
import com.example.data.MatchPredictorRepository
import com.example.data.backup.DatabaseBackupManager
import com.example.data.db.MatchPredictorDatabase
import com.example.data.network.PublicFootballResearcher
import com.example.data.network.SafeHttpClient
import com.example.data.ocr.MlKitOcrService
import com.example.domain.stats.NarrativeExplainer

class AppContainer(application: Application) {
    val database: MatchPredictorDatabase by lazy {
        MatchPredictorDatabase.getInstance(application)
    }
    private val httpClient: SafeHttpClient by lazy { SafeHttpClient() }
    private val ocrService: MlKitOcrService by lazy { MlKitOcrService(application) }
    private val researcher: PublicFootballResearcher by lazy {
        PublicFootballResearcher(
            httpClient = httpClient,
            competitionDao = database.competitionDao(),
            fixtureDao = database.fixtureDao(),
            researchDao = database.researchDao(),
            teamDao = database.teamDao(),
            settingsDao = database.settingsDao()
        )
    }
    private val explainer: NarrativeExplainer by lazy { NarrativeExplainer(httpClient) }
    private val backupManager: DatabaseBackupManager by lazy { DatabaseBackupManager(application, database) }

    val repository: MatchPredictorRepository by lazy {
        MatchPredictorRepository(
            db = database,
            ocrService = ocrService,
            researcher = researcher,
            explainer = explainer,
            backupManager = backupManager
        )
    }
}

class MatchPredictorApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
