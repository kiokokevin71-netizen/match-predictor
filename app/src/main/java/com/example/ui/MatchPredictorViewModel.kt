package com.example.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.BatchIngestSummary
import com.example.data.MatchPredictorRepository
import com.example.data.db.ApplicationSettingsEntity
import com.example.data.db.BacktestRunEntity
import com.example.data.db.CompetitionEntity
import com.example.data.db.ExtractedOddsEntity
import com.example.data.db.FixtureEntity
import com.example.data.db.PlayerAvailabilityEntity
import com.example.data.db.PredictionEntity
import com.example.data.db.PredictionMarketEntity
import com.example.data.db.RecommendedSelectionEntity
import com.example.data.db.ResearchEvidenceEntity
import com.example.data.db.ResearchJobEntity
import com.example.data.db.SettledResultEntity
import com.example.data.db.SourceRegistryEntity
import com.example.data.db.TeamMatchHistoryEntity
import com.example.data.db.TeamStatisticsEntity
import com.example.data.db.UploadedScreenshotEntity
import com.example.data.network.ResearchQueueState
import com.example.data.ocr.StagedScreenshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class MatchPredictorViewModel(
    private val repository: MatchPredictorRepository
) : ViewModel() {

    val competitions: StateFlow<List<CompetitionEntity>> = repository.competitions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val fixtures: StateFlow<List<FixtureEntity>> = repository.fixtures
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val screenshots: StateFlow<List<UploadedScreenshotEntity>> = repository.screenshots
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allOdds: StateFlow<List<ExtractedOddsEntity>> = repository.allOdds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sources: StateFlow<List<SourceRegistryEntity>> = repository.sources
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val researchJobs: StateFlow<List<ResearchJobEntity>> = repository.researchJobs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allEvidence: StateFlow<List<ResearchEvidenceEntity>> = repository.allEvidence
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val matchHistory: StateFlow<List<TeamMatchHistoryEntity>> = repository.matchHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val predictions: StateFlow<List<PredictionEntity>> = repository.predictions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selections: StateFlow<List<RecommendedSelectionEntity>> = repository.selections
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settledResults: StateFlow<List<SettledResultEntity>> = repository.settledResults
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val backtests: StateFlow<List<BacktestRunEntity>> = repository.backtests
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<ApplicationSettingsEntity?> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ApplicationSettingsEntity())

    val researchQueueState: StateFlow<ResearchQueueState> = repository.researchQueueState

    private val _selectedFixtureId = MutableStateFlow<Long?>(null)
    val selectedFixtureId: StateFlow<Long?> = _selectedFixtureId.asStateFlow()

    val selectedFixtureEvidence: StateFlow<List<ResearchEvidenceEntity>> = _selectedFixtureId
        .flatMapLatest { id -> if (id != null) repository.observeEvidenceForFixture(id) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedFixtureStats: StateFlow<List<TeamStatisticsEntity>> = _selectedFixtureId
        .flatMapLatest { id -> if (id != null) repository.observeStatsForFixture(id) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedFixtureAvailability: StateFlow<List<PlayerAvailabilityEntity>> = _selectedFixtureId
        .flatMapLatest { id -> if (id != null) repository.observeAvailabilityForFixture(id) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedFixtureOdds: StateFlow<List<ExtractedOddsEntity>> = _selectedFixtureId
        .flatMapLatest { id -> if (id != null) repository.observeOddsForFixture(id) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedPrediction: StateFlow<PredictionEntity?> = _selectedFixtureId
        .flatMapLatest { id -> if (id != null) repository.observeLatestPrediction(id) else flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val selectedPredictionMarkets: StateFlow<List<PredictionMarketEntity>> = selectedPrediction
        .flatMapLatest { pred -> if (pred != null) repository.observeMarketsForPrediction(pred.id) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _stagedScreenshots = MutableStateFlow<List<StagedScreenshot>>(emptyList())
    val stagedScreenshots: StateFlow<List<StagedScreenshot>> = _stagedScreenshots.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isIngesting = MutableStateFlow(false)
    val isIngesting: StateFlow<Boolean> = _isIngesting.asStateFlow()

    private val _lastIngestSummary = MutableStateFlow<BatchIngestSummary?>(null)
    val lastIngestSummary: StateFlow<BatchIngestSummary?> = _lastIngestSummary.asStateFlow()

    fun selectFixture(fixtureId: Long) {
        _selectedFixtureId.value = fixtureId
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun stageScreenshots(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val inspected = repository.inspectScreenshots(uris)
        val existingUris = _stagedScreenshots.value.map { it.uri.toString() }.toSet()
        val uniqueNew = inspected.filter { it.uri.toString() !in existingUris }
        _stagedScreenshots.value = _stagedScreenshots.value + uniqueNew
    }

    fun removeStagedScreenshot(uri: Uri) {
        _stagedScreenshots.value = _stagedScreenshots.value.filterNot { it.uri == uri }
    }

    fun clearStagedScreenshots() {
        _stagedScreenshots.value = emptyList()
    }

    fun processStagedScreenshots() {
        val readyUris = _stagedScreenshots.value
            .filter { it.status == "READY" || it.status == "DONE" }
            .map { it.uri }
        if (readyUris.isEmpty()) {
            _statusBanner.value = "Select one or more valid PNG/JPEG/WEBP screenshots first."
            return
        }
        viewModelScope.launch {
            _isIngesting.value = true
            val summary = repository.ingestScreenshots(readyUris) { uri, status, count, conf, errMsg ->
                _stagedScreenshots.value = _stagedScreenshots.value.map { item ->
                    if (item.uri == uri) {
                        item.copy(
                            status = status,
                            extractedCount = count,
                            confidence = conf,
                            errorMessage = errMsg
                        )
                    } else item
                }
            }
            _lastIngestSummary.value = summary
            _statusBanner.value = "Batch OCR finished (${summary.screenshotsProcessed} image(s)): +${summary.fixturesAdded} fixture(s), ${summary.duplicatesSkipped} duplicate(s) skipped."
            _isIngesting.value = false
        }
    }

    fun ingestRawSlipText(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val summary = repository.ingestRawTextSlip(text)
            _lastIngestSummary.value = summary
            _statusBanner.value = if (summary.fixturesAdded > 0) {
                "Parsed +${summary.fixturesAdded} fixture(s) (${summary.duplicatesSkipped} duplicates skipped)."
            } else {
                summary.errors.firstOrNull() ?: "No fixtures parsed."
            }
        }
    }

    fun addManualFixture(
        home: String,
        away: String,
        compName: String,
        compCode: String?,
        dateText: String,
        oddH: String,
        oddD: String,
        oddA: String
    ) {
        if (home.isBlank() || away.isBlank()) {
            _statusBanner.value = "Home and Away team names are required."
            return
        }
        viewModelScope.launch {
            val ok = repository.addManualFixture(home, away, compName, compCode, dateText, oddH, oddD, oddA)
            _statusBanner.value = if (ok) "Added $home vs $away." else "Duplicate fixture already exists."
        }
    }

    fun updateFixture(
        fixture: FixtureEntity,
        home: String,
        away: String,
        compName: String,
        compCode: String?,
        dateText: String
    ) {
        viewModelScope.launch {
            repository.updateFixtureDetails(fixture, home, away, compName, compCode, dateText)
            _statusBanner.value = "Updated & confirmed $home vs $away."
        }
    }

    fun updateOdd(odd: ExtractedOddsEntity, newValue: String) {
        viewModelScope.launch {
            repository.updateOddPrice(odd, newValue)
        }
    }

    fun addFixtureOdd(fixtureId: Long, market: String, selection: String, line: String, oddsText: String) {
        viewModelScope.launch {
            repository.addOrUpdateFixtureOdd(fixtureId, market, selection, line, oddsText)
            _statusBanner.value = "Saved $market ($selection) @ $oddsText"
        }
    }

    fun confirmAllPending(ids: List<Long>) {
        viewModelScope.launch {
            repository.confirmFixtures(ids)
            _statusBanner.value = "Confirmed ${ids.size} fixture(s) for research."
        }
    }

    fun deleteFixture(id: Long) {
        viewModelScope.launch {
            repository.deleteFixture(id)
            if (_selectedFixtureId.value == id) _selectedFixtureId.value = null
            _statusBanner.value = "Removed fixture."
        }
    }

    fun startBatchResearch(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            repository.researchConfirmedFixtures(forceRefresh)
        }
    }

    fun researchSingle(fixtureId: Long) {
        viewModelScope.launch {
            _selectedFixtureId.value = fixtureId
            repository.researchAndPredictSingle(fixtureId, forceRefresh = true)
            _statusBanner.value = "Completed research & model prediction."
        }
    }

    fun pauseResearch() = repository.pauseResearch()
    fun resumeResearch() = repository.resumeResearch()
    fun cancelResearch() = repository.cancelResearch()

    fun settleMatch(fixtureId: Long, homeGoals: Int, awayGoals: Int, closingOdds: Double?) {
        viewModelScope.launch {
            repository.settleMatchOutcome(fixtureId, homeGoals, awayGoals, closingOdds)
            _statusBanner.value = "Settled match ($homeGoals-$awayGoals)."
        }
    }

    fun runBacktest(competitionCode: String) {
        viewModelScope.launch {
            val ok = repository.runWalkForwardBacktest(competitionCode)
            _statusBanner.value = if (ok) {
                "Walk-forward backtest completed for $competitionCode."
            } else {
                "Need at least 25 retrieved historical matches in $competitionCode to backtest."
            }
        }
    }

    fun toggleCompetition(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            repository.setCompetitionEnabled(id, enabled)
        }
    }

    fun saveSettings(updated: ApplicationSettingsEntity) {
        viewModelScope.launch {
            repository.updateSettings(updated)
            _statusBanner.value = "Settings saved."
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            repository.exportBackup(uri)
                .onSuccess { count -> _statusBanner.value = "Exported backup ($count fixtures)." }
                .onFailure { err -> _statusBanner.value = "Backup failed: ${err.message}" }
        }
    }

    fun restoreBackup(uri: Uri) {
        viewModelScope.launch {
            repository.restoreBackup(uri)
                .onSuccess { count -> _statusBanner.value = "Restored $count fixture(s) & settings." }
                .onFailure { err -> _statusBanner.value = "Restore failed: ${err.message}" }
        }
    }

    class Factory(private val repository: MatchPredictorRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MatchPredictorViewModel(repository) as T
        }
    }
}
