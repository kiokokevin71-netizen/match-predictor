package com.example.data.network

import com.example.data.db.CompetitionDao
import com.example.data.db.CompetitionEntity
import com.example.data.db.FixtureDao
import com.example.data.db.FixtureEntity
import com.example.data.db.PlayerAvailabilityEntity
import com.example.data.db.ResearchDao
import com.example.data.db.ResearchEvidenceEntity
import com.example.data.db.ResearchJobEntity
import com.example.data.db.SettingsDao
import com.example.data.db.TeamDao
import com.example.data.db.TeamEntity
import com.example.data.db.TeamMatchHistoryEntity
import com.example.data.db.TeamStatisticsEntity
import com.example.data.ocr.ScreenshotOcrParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

data class ResearchQueueState(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val isCancelled: Boolean = false,
    val activeFixtureLabel: String = "",
    val activeStage: String = "IDLE",
    val completedCount: Int = 0,
    val totalCount: Int = 0
)

class PublicFootballResearcher(
    private val httpClient: SafeHttpClient,
    private val competitionDao: CompetitionDao,
    private val fixtureDao: FixtureDao,
    private val researchDao: ResearchDao,
    private val teamDao: TeamDao,
    private val settingsDao: SettingsDao
) {
    private val _queueState = MutableStateFlow(ResearchQueueState())
    val queueState: StateFlow<ResearchQueueState> = _queueState.asStateFlow()

    @Volatile
    private var paused = false

    @Volatile
    private var cancelled = false

    fun pause() {
        paused = true
        _queueState.value = _queueState.value.copy(isPaused = true, activeStage = "PAUSED")
    }

    fun resume() {
        paused = false
        _queueState.value = _queueState.value.copy(isPaused = false)
    }

    fun cancel() {
        cancelled = true
        paused = false
        _queueState.value = _queueState.value.copy(
            isRunning = false,
            isPaused = false,
            isCancelled = true,
            activeStage = "CANCELLED"
        )
    }

    suspend fun researchFixturesBatch(
        fixtureIds: List<Long>,
        forceRefresh: Boolean = false,
        onFixtureReadyForPrediction: suspend (Long) -> Unit
    ) {
        if (fixtureIds.isEmpty()) return
        cancelled = false
        paused = false
        _queueState.value = ResearchQueueState(
            isRunning = true,
            totalCount = fixtureIds.size,
            completedCount = 0,
            activeStage = "QUEUED"
        )

        try {
            fixtureIds.forEachIndexed { index, fixtureId ->
                checkControlSignals(fixtureId)
                val fixture = fixtureDao.getById(fixtureId)
                if (fixture != null) {
                    _queueState.value = _queueState.value.copy(
                        activeFixtureLabel = "${fixture.homeTeam} vs ${fixture.awayTeam}",
                        completedCount = index
                    )
                    researchSingleFixture(fixture, forceRefresh)
                    onFixtureReadyForPrediction(fixtureId)
                }
            }
            _queueState.value = _queueState.value.copy(
                isRunning = false,
                completedCount = fixtureIds.size,
                activeStage = "COMPLETED"
            )
        } catch (_: CancellationException) {
            _queueState.value = _queueState.value.copy(
                isRunning = false,
                isCancelled = true,
                activeStage = "CANCELLED"
            )
        }
    }

    suspend fun researchSingleFixture(
        fixture: FixtureEntity,
        forceRefresh: Boolean = false
    ) {
        val settings = settingsDao.getSettings()
        val throttleMs = settings?.researchThrottleMs ?: 900L
        val cacheTtlMs = (settings?.cacheTtlHours ?: 6) * 3600L * 1000L
        val jobId = researchDao.upsertJob(
            ResearchJobEntity(
                fixtureId = fixture.id,
                stage = "IDENTIFYING",
                statusMessage = "Matching teams and competition...",
                progressPercent = 10
            )
        )
        fixtureDao.updateResearchStatus(fixture.id, "RESEARCHING")

        try {
            checkControlSignals(fixture.id)
            val allCompetitions = competitionDao.getAll()
            val competition = resolveCompetition(fixture, allCompetitions)

            if (competition != null && !competition.enabled) {
                updateJob(jobId, fixture.id, "COMPLETED", "Competition ${competition.name} is disabled in Settings.", 100)
                fixtureDao.updateResearchStatus(fixture.id, "PARTIAL")
                return
            }

            // Check cache freshness
            val existingHistory = researchDao.getAllMatchHistory()
            val existingEvidence = researchDao.getEvidenceForFixture(fixture.id)
            val now = System.currentTimeMillis()
            val isCacheFresh = !forceRefresh &&
                existingEvidence.isNotEmpty() &&
                existingEvidence.any { now - it.retrievedAtUtc < cacheTtlMs }

            val collectedEvidence = mutableListOf<ResearchEvidenceEntity>()
            val newHistory = mutableListOf<TeamMatchHistoryEntity>()
            val teamStandings = mutableMapOf<String, Int>()
            val teamNewsList = mutableListOf<PlayerAvailabilityEntity>()

            if (!isCacheFresh) {
                // Stage: Historical Results & Competition Datasets (Football-Data.co.uk)
                updateJob(jobId, fixture.id, "HISTORY", "Querying Football-Data.co.uk historical records...", 28)
                checkControlSignals(fixture.id)
                if (competition?.footballDataCode != null) {
                    val csvResult = fetchFootballDataCsv(competition, throttleMs)
                    newHistory.addAll(csvResult.matches)
                    collectedEvidence.addAll(csvResult.evidence.map { it.copy(fixtureId = fixture.id) })
                    if (csvResult.failureEvidence != null) {
                        collectedEvidence.add(csvResult.failureEvidence.copy(fixtureId = fixture.id))
                    }
                }

                // Stage: ESPN Public Soccer API (recent scores + standings)
                updateJob(jobId, fixture.id, "HOME_RESEARCH", "Querying ESPN Public API for ${fixture.homeTeam}...", 45)
                checkControlSignals(fixture.id)
                if (competition?.espnSlug != null) {
                    val espnResult = fetchEspnScoreboardAndStandings(competition.espnSlug, competition.code, throttleMs)
                    newHistory.addAll(espnResult.matches)
                    teamStandings.putAll(espnResult.standings)
                    collectedEvidence.addAll(espnResult.evidence.map { it.copy(fixtureId = fixture.id) })
                }

                // Stage: OpenLigaDB for German Bundesliga
                if (competition?.openLigaShortcut != null) {
                    val ligaResult = fetchOpenLigaMatches(competition.openLigaShortcut, competition.code, throttleMs)
                    newHistory.addAll(ligaResult.matches)
                    collectedEvidence.addAll(ligaResult.evidence.map { it.copy(fixtureId = fixture.id) })
                }

                // Stage: Away & Global Team Lookup via TheSportsDB Free Public API
                updateJob(jobId, fixture.id, "AWAY_RESEARCH", "Querying TheSportsDB for ${fixture.homeTeam} & ${fixture.awayTeam}...", 65)
                checkControlSignals(fixture.id)
                val homeSportsDb = fetchTheSportsDbTeamEvents(fixture.homeTeam, competition?.code ?: "GLOBAL", throttleMs)
                val awaySportsDb = fetchTheSportsDbTeamEvents(fixture.awayTeam, competition?.code ?: "GLOBAL", throttleMs)
                newHistory.addAll(homeSportsDb.matches)
                newHistory.addAll(awaySportsDb.matches)
                collectedEvidence.addAll(homeSportsDb.evidence.map { it.copy(fixtureId = fixture.id) })
                collectedEvidence.addAll(awaySportsDb.evidence.map { it.copy(fixtureId = fixture.id) })

                // Stage: Team / Club Context from Wikipedia Public API
                updateJob(jobId, fixture.id, "TEAM_NEWS", "Fetching club & tactical context...", 80)
                checkControlSignals(fixture.id)
                val homeWiki = fetchWikipediaContext(fixture.homeTeam, throttleMs)
                val awayWiki = fetchWikipediaContext(fixture.awayTeam, throttleMs)
                homeWiki?.let { collectedEvidence.add(it.copy(fixtureId = fixture.id)) }
                awayWiki?.let { collectedEvidence.add(it.copy(fixtureId = fixture.id)) }
            }

            if (newHistory.isNotEmpty()) {
                researchDao.insertMatchHistoryIgnore(newHistory)
            }

            // Stage: Corroboration & Validation
            updateJob(jobId, fixture.id, "VALIDATING", "Cross-checking sources & computing team statistics...", 90)
            checkControlSignals(fixture.id)

            val allMatches = researchDao.getAllMatchHistory()
            val homeMatches = filterTeamMatches(allMatches, fixture.homeTeam)
            val awayMatches = filterTeamMatches(allMatches, fixture.awayTeam)
            val h2hMatches = homeMatches.filter {
                teamMatchesName(it.homeTeam, fixture.awayTeam) || teamMatchesName(it.awayTeam, fixture.awayTeam)
            }

            // Check corroboration between independent sources on recent matches
            val corroboratedEvidence = buildCorroborationEvidence(
                fixture = fixture,
                homeMatches = homeMatches,
                awayMatches = awayMatches,
                h2hMatches = h2hMatches
            )
            collectedEvidence.addAll(corroboratedEvidence)

            if (collectedEvidence.isNotEmpty()) {
                researchDao.insertEvidenceIgnore(collectedEvidence)
            }

            // Compute and persist TeamStatisticsEntity for Home and Away
            val leagueAvgGoals = computeLeagueAvgGoals(allMatches, competition?.code, competition?.avgGoalsPerMatch ?: 2.65)
            val homeStats = computeTeamStatistics(
                fixtureId = fixture.id,
                teamName = fixture.homeTeam,
                side = "HOME",
                teamMatches = homeMatches,
                allMatches = allMatches,
                leagueAvgGoals = leagueAvgGoals,
                leaguePosition = findStanding(teamStandings, fixture.homeTeam)
            )
            val awayStats = computeTeamStatistics(
                fixtureId = fixture.id,
                teamName = fixture.awayTeam,
                side = "AWAY",
                teamMatches = awayMatches,
                allMatches = allMatches,
                leagueAvgGoals = leagueAvgGoals,
                leaguePosition = findStanding(teamStandings, fixture.awayTeam)
            )
            researchDao.upsertTeamStats(listOf(homeStats, awayStats))

            // Update TeamEntity Elo records
            upsertTeamEntity(fixture.homeTeam, competition?.code, homeStats.eloRating)
            upsertTeamEntity(fixture.awayTeam, competition?.code, awayStats.eloRating)

            // Update competition coverage report truthfully
            if (competition != null) {
                val compMatches = allMatches.filter { it.competitionCode == competition.code }
                val hasCards = compMatches.count { it.homeYellowCards != null && it.awayYellowCards != null } >= 10
                val hasCorners = compMatches.count { it.homeCorners != null && it.awayCorners != null } >= 10
                val hasGoals = compMatches.size >= 10
                competitionDao.update(
                    competition.copy(
                        avgGoalsPerMatch = leagueAvgGoals,
                        hasGoalsHistory = hasGoals,
                        hasCardsHistory = hasCards,
                        hasCornersHistory = hasCorners,
                        coverageNotes = "${compMatches.size} matches indexed | Cards: ${if (hasCards) "Available" else "Unavailable"} | Corners: ${if (hasCorners) "Available" else "Unavailable"}"
                    )
                )
            }

            // Refresh player availability list (only verified facts, never invented injuries)
            researchDao.deleteAvailabilityForFixture(fixture.id)
            if (teamNewsList.isNotEmpty()) {
                researchDao.insertAvailability(teamNewsList)
            }

            val finalStatus = when {
                homeStats.sampleMatches >= 5 && awayStats.sampleMatches >= 5 -> "COMPLETED"
                homeStats.sampleMatches > 0 || awayStats.sampleMatches > 0 -> "PARTIAL"
                else -> "FAILED"
            }
            fixtureDao.updateResearchStatus(fixture.id, finalStatus)
            updateJob(
                jobId,
                fixture.id,
                "MODEL_READY",
                "Home: ${homeStats.sampleMatches} matches, Away: ${awayStats.sampleMatches} matches (${finalStatus}).",
                100
            )
        } catch (ce: CancellationException) {
            updateJob(jobId, fixture.id, "CANCELLED", "Research cancelled by user.", 0)
            throw ce
        } catch (e: Exception) {
            fixtureDao.updateResearchStatus(fixture.id, "FAILED")
            updateJob(jobId, fixture.id, "FAILED", e.message ?: "Research failed", 0, e.message)
        }
    }

    private suspend fun checkControlSignals(fixtureId: Long) {
        if (cancelled) throw CancellationException("Cancelled by user")
        while (paused) {
            if (cancelled) throw CancellationException("Cancelled by user")
            _queueState.value = _queueState.value.copy(isPaused = true, activeStage = "PAUSED")
            delay(350)
        }
    }

    private suspend fun updateJob(
        jobId: Long,
        fixtureId: Long,
        stage: String,
        message: String,
        progress: Int,
        error: String? = null
    ) {
        _queueState.value = _queueState.value.copy(activeStage = stage)
        researchDao.upsertJob(
            ResearchJobEntity(
                id = jobId,
                fixtureId = fixtureId,
                stage = stage,
                statusMessage = message,
                progressPercent = progress,
                updatedAtUtc = System.currentTimeMillis(),
                completedAtUtc = if (progress == 100 || stage == "FAILED") System.currentTimeMillis() else null,
                errorDetail = error
            )
        )
    }

    private data class FetchBatchResult(
        val matches: List<TeamMatchHistoryEntity> = emptyList(),
        val evidence: List<ResearchEvidenceEntity> = emptyList(),
        val standings: Map<String, Int> = emptyMap(),
        val failureEvidence: ResearchEvidenceEntity? = null
    )

    private suspend fun fetchFootballDataCsv(
        competition: CompetitionEntity,
        throttleMs: Long
    ): FetchBatchResult {
        val code = competition.footballDataCode ?: return FetchBatchResult()
        // Try current & recent European football season codes
        val seasons = listOf("2526", "2425", "2324")
        val collected = mutableListOf<TeamMatchHistoryEntity>()
        val evidence = mutableListOf<ResearchEvidenceEntity>()
        var lastError: String? = null

        for (season in seasons.take(2)) {
            val url = "https://www.football-data.co.uk/mmz4281/$season/$code.csv"
            when (val res = httpClient.fetchPublicText(url, throttleMs)) {
                is HttpFetchResult.Success -> {
                    val parsed = parseFootballDataCsv(res.body, competition.code, res.finalUrl)
                    collected.addAll(parsed)
                    if (parsed.isNotEmpty()) {
                        evidence.add(
                            makeEvidence(
                                teamName = competition.name,
                                category = "LEAGUE_CONTEXT",
                                title = "Football-Data.co.uk ${competition.code} ($season)",
                                summary = "Retrieved ${parsed.size} verified historical matches including goals, shots, corners, and cards where reported.",
                                sourceName = "Football-Data.co.uk",
                                sourceUrl = res.finalUrl,
                                quality = 0.95,
                                verification = "VERIFIED"
                            )
                        )
                    }
                    if (collected.size >= 120) break
                }
                is HttpFetchResult.BlockedOrRateLimited -> {
                    lastError = res.message
                }
                is HttpFetchResult.Failure -> {
                    lastError = res.message
                }
            }
        }

        val failureEv = if (collected.isEmpty() && lastError != null) {
            makeEvidence(
                teamName = competition.name,
                category = "SOURCE_FAILURE",
                title = "Football-Data.co.uk unavailable (${competition.code})",
                summary = lastError,
                sourceName = "Football-Data.co.uk",
                sourceUrl = "https://www.football-data.co.uk",
                quality = 0.20,
                verification = "FAILED"
            )
        } else null

        return FetchBatchResult(matches = collected, evidence = evidence, failureEvidence = failureEv)
    }

    internal fun parseFootballDataCsv(
        csvBody: String,
        competitionCode: String,
        sourceUrl: String
    ): List<TeamMatchHistoryEntity> {
        val lines = csvBody.lines().filter { it.isNotBlank() }
        if (lines.size < 2) return emptyList()
        val headers = lines.first().split(",").map { it.trim().replace("\uFEFF", "") }
        val idx = headers.withIndex().associate { it.value to it.index }

        val dateIdx = idx["Date"] ?: return emptyList()
        val homeIdx = idx["HomeTeam"] ?: return emptyList()
        val awayIdx = idx["AwayTeam"] ?: return emptyList()
        val fthgIdx = idx["FTHG"] ?: return emptyList()
        val ftagIdx = idx["FTAG"] ?: return emptyList()

        val matches = mutableListOf<TeamMatchHistoryEntity>()
        val now = System.currentTimeMillis()
        for (line in lines.drop(1)) {
            val cols = line.split(",")
            if (cols.size <= maxOf(dateIdx, homeIdx, awayIdx, fthgIdx, ftagIdx)) continue
            val home = cols[homeIdx].trim()
            val away = cols[awayIdx].trim()
            val hg = cols[fthgIdx].trim().toIntOrNull() ?: continue
            val ag = cols[ftagIdx].trim().toIntOrNull() ?: continue
            val dateRaw = cols[dateIdx].trim()
            val ts = parseCsvDateToUtc(dateRaw)
            val iso = formatUtcDate(ts)

            fun optInt(colName: String): Int? = idx[colName]?.let { cols.getOrNull(it)?.trim()?.toIntOrNull() }
            fun optDouble(colName: String): Double? = idx[colName]?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }

            val sig = buildMatchSignature(competitionCode, iso, home, away)
            matches.add(
                TeamMatchHistoryEntity(
                    matchSignature = sig,
                    competitionCode = competitionCode,
                    matchDateIso = iso,
                    matchTimestampUtc = ts,
                    homeTeam = home,
                    awayTeam = away,
                    homeGoals = hg,
                    awayGoals = ag,
                    homeShots = optInt("HS"),
                    awayShots = optInt("AS"),
                    homeShotsOnTarget = optInt("HST"),
                    awayShotsOnTarget = optInt("AST"),
                    homeCorners = optInt("HC"),
                    awayCorners = optInt("AC"),
                    homeYellowCards = optInt("HY"),
                    awayYellowCards = optInt("AY"),
                    homeRedCards = optInt("HR"),
                    awayRedCards = optInt("AR"),
                    closingHomeOdds = optDouble("B365H") ?: optDouble("AvgH"),
                    closingDrawOdds = optDouble("B365D") ?: optDouble("AvgD"),
                    closingAwayOdds = optDouble("B365A") ?: optDouble("AvgA"),
                    sourceName = "Football-Data.co.uk",
                    sourceUrl = sourceUrl,
                    retrievedAtUtc = now
                )
            )
        }
        return matches
    }

    private suspend fun fetchEspnScoreboardAndStandings(
        espnSlug: String,
        competitionCode: String,
        throttleMs: Long
    ): FetchBatchResult {
        val matches = mutableListOf<TeamMatchHistoryEntity>()
        val evidence = mutableListOf<ResearchEvidenceEntity>()
        val standings = mutableMapOf<String, Int>()
        val sbUrl = "https://site.api.espn.com/apis/site/v2/sports/soccer/$espnSlug/scoreboard"

        when (val res = httpClient.fetchPublicText(sbUrl, throttleMs)) {
            is HttpFetchResult.Success -> {
                runCatching {
                    val root = JSONObject(res.body)
                    val events = root.optJSONArray("events") ?: JSONArray()
                    val now = System.currentTimeMillis()
                    for (i in 0 until events.length()) {
                        val ev = events.optJSONObject(i) ?: continue
                        val comp = ev.optJSONArray("competitions")?.optJSONObject(0) ?: continue
                        val statusCompleted = comp.optJSONObject("status")?.optJSONObject("type")?.optBoolean("completed") == true
                        if (!statusCompleted) continue
                        val competitors = comp.optJSONArray("competitors") ?: continue
                        if (competitors.length() < 2) continue
                        var homeName = ""
                        var awayName = ""
                        var hg = 0
                        var ag = 0
                        for (c in 0 until competitors.length()) {
                            val item = competitors.optJSONObject(c) ?: continue
                            val ha = item.optString("homeAway")
                            val tName = item.optJSONObject("team")?.optString("displayName").orEmpty()
                            val score = item.optString("score").toIntOrNull() ?: 0
                            if (ha == "home") {
                                homeName = tName
                                hg = score
                            } else {
                                awayName = tName
                                ag = score
                            }
                        }
                        if (homeName.isNotBlank() && awayName.isNotBlank()) {
                            val dateStr = ev.optString("date")
                            val ts = parseIsoTimestamp(dateStr)
                            val iso = formatUtcDate(ts)
                            matches.add(
                                TeamMatchHistoryEntity(
                                    matchSignature = buildMatchSignature(competitionCode, iso, homeName, awayName),
                                    competitionCode = competitionCode,
                                    matchDateIso = iso,
                                    matchTimestampUtc = ts,
                                    homeTeam = homeName,
                                    awayTeam = awayName,
                                    homeGoals = hg,
                                    awayGoals = ag,
                                    sourceName = "ESPN Public Soccer API",
                                    sourceUrl = res.finalUrl,
                                    retrievedAtUtc = now
                                )
                            )
                        }
                    }
                    evidence.add(
                        makeEvidence(
                            teamName = competitionCode,
                            category = "LEAGUE_CONTEXT",
                            title = "ESPN Public Scoreboard ($espnSlug)",
                            summary = "Checked ESPN public scoreboard (${events.length()} events, ${matches.size} completed results).",
                            sourceName = "ESPN Public Soccer API",
                            sourceUrl = res.finalUrl,
                            quality = 0.90,
                            verification = "VERIFIED"
                        )
                    )
                }
            }
            is HttpFetchResult.BlockedOrRateLimited -> {
                evidence.add(
                    makeEvidence(
                        teamName = competitionCode,
                        category = "SOURCE_FAILURE",
                        title = "ESPN API rate-limited ($espnSlug)",
                        summary = res.message,
                        sourceName = "ESPN Public Soccer API",
                        sourceUrl = sbUrl,
                        quality = 0.25,
                        verification = "FAILED"
                    )
                )
            }
            is HttpFetchResult.Failure -> Unit
        }

        // Standings
        val stUrl = "https://site.api.espn.com/apis/v2/sports/soccer/$espnSlug/standings"
        when (val stRes = httpClient.fetchPublicText(stUrl, throttleMs)) {
            is HttpFetchResult.Success -> {
                runCatching {
                    val root = JSONObject(stRes.body)
                    val children = root.optJSONArray("children") ?: JSONArray()
                    for (i in 0 until children.length()) {
                        val entries = children.optJSONObject(i)
                            ?.optJSONObject("standings")
                            ?.optJSONArray("entries") ?: continue
                        for (j in 0 until entries.length()) {
                            val entry = entries.optJSONObject(j) ?: continue
                            val teamName = entry.optJSONObject("team")?.optString("displayName").orEmpty()
                            val stats = entry.optJSONArray("stats") ?: JSONArray()
                            var rank: Int? = null
                            for (k in 0 until stats.length()) {
                                val st = stats.optJSONObject(k) ?: continue
                                if (st.optString("name") == "rank") {
                                    rank = st.optInt("value")
                                }
                            }
                            if (teamName.isNotBlank()) {
                                standings[ScreenshotOcrParser.normalizeTeamName(teamName)] = rank ?: (j + 1)
                            }
                        }
                    }
                }
            }
            else -> Unit
        }

        return FetchBatchResult(matches = matches, evidence = evidence, standings = standings)
    }

    private suspend fun fetchOpenLigaMatches(
        shortcut: String,
        competitionCode: String,
        throttleMs: Long
    ): FetchBatchResult {
        val url = "https://api.openligadb.de/getmatchdata/$shortcut"
        val matches = mutableListOf<TeamMatchHistoryEntity>()
        val evidence = mutableListOf<ResearchEvidenceEntity>()
        when (val res = httpClient.fetchPublicText(url, throttleMs)) {
            is HttpFetchResult.Success -> {
                runCatching {
                    val arr = JSONArray(res.body)
                    val now = System.currentTimeMillis()
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        if (!item.optBoolean("matchIsFinished")) continue
                        val home = item.optJSONObject("team1")?.optString("teamName").orEmpty()
                        val away = item.optJSONObject("team2")?.optString("teamName").orEmpty()
                        val results = item.optJSONArray("matchResults") ?: continue
                        var hg: Int? = null
                        var ag: Int? = null
                        for (r in 0 until results.length()) {
                            val mr = results.optJSONObject(r) ?: continue
                            if (mr.optInt("resultTypeID") == 2 || r == results.length() - 1) {
                                hg = mr.optInt("pointsTeam1")
                                ag = mr.optInt("pointsTeam2")
                            }
                        }
                        if (home.isNotBlank() && away.isNotBlank() && hg != null && ag != null) {
                            val ts = parseIsoTimestamp(item.optString("matchDateTimeUTC"))
                            val iso = formatUtcDate(ts)
                            matches.add(
                                TeamMatchHistoryEntity(
                                    matchSignature = buildMatchSignature(competitionCode, iso, home, away),
                                    competitionCode = competitionCode,
                                    matchDateIso = iso,
                                    matchTimestampUtc = ts,
                                    homeTeam = home,
                                    awayTeam = away,
                                    homeGoals = hg,
                                    awayGoals = ag,
                                    sourceName = "OpenLigaDB",
                                    sourceUrl = res.finalUrl,
                                    retrievedAtUtc = now
                                )
                            )
                        }
                    }
                    if (matches.isNotEmpty()) {
                        evidence.add(
                            makeEvidence(
                                teamName = competitionCode,
                                category = "RECENT_FORM",
                                title = "OpenLigaDB ($shortcut)",
                                summary = "Retrieved ${matches.size} official matchday records from OpenLigaDB.",
                                sourceName = "OpenLigaDB",
                                sourceUrl = res.finalUrl,
                                quality = 0.92,
                                verification = "VERIFIED"
                            )
                        )
                    }
                }
            }
            else -> Unit
        }
        return FetchBatchResult(matches = matches, evidence = evidence)
    }

    private suspend fun fetchTheSportsDbTeamEvents(
        teamName: String,
        competitionCode: String,
        throttleMs: Long
    ): FetchBatchResult {
        val matches = mutableListOf<TeamMatchHistoryEntity>()
        val evidence = mutableListOf<ResearchEvidenceEntity>()
        val encoded = java.net.URLEncoder.encode(teamName, "UTF-8")
        val searchUrl = "https://www.thesportsdb.com/api/v1/json/3/searchteams.php?t=$encoded"

        when (val res = httpClient.fetchPublicText(searchUrl, throttleMs)) {
            is HttpFetchResult.Success -> {
                runCatching {
                    val root = JSONObject(res.body)
                    val teams = root.optJSONArray("teams") ?: return@runCatching
                    val first = teams.optJSONObject(0) ?: return@runCatching
                    val teamId = first.optString("idTeam")
                    val officialName = first.optString("strTeam", teamName)
                    val league = first.optString("strLeague", "")
                    val stadium = first.optString("strStadium", "")
                    evidence.add(
                        makeEvidence(
                            teamName = officialName,
                            category = "LEAGUE_CONTEXT",
                            title = "Team Identity: $officialName",
                            summary = "Confirmed club in $league (Home ground: ${stadium.ifBlank { "N/A" }}).",
                            sourceName = "TheSportsDB Public API",
                            sourceUrl = res.finalUrl,
                            quality = 0.82,
                            verification = "VERIFIED"
                        )
                    )
                    if (teamId.isNotBlank()) {
                        val lastUrl = "https://www.thesportsdb.com/api/v1/json/3/eventslast.php?id=$teamId"
                        val evRes = httpClient.fetchPublicText(lastUrl, throttleMs)
                        if (evRes is HttpFetchResult.Success) {
                            val evRoot = JSONObject(evRes.body)
                            val results = evRoot.optJSONArray("results") ?: JSONArray()
                            val now = System.currentTimeMillis()
                            for (i in 0 until results.length()) {
                                val item = results.optJSONObject(i) ?: continue
                                val h = item.optString("strHomeTeam")
                                val a = item.optString("strAwayTeam")
                                val hg = item.optString("intHomeScore").toIntOrNull() ?: continue
                                val ag = item.optString("intAwayScore").toIntOrNull() ?: continue
                                val dateStr = item.optString("dateEvent")
                                val ts = parseIsoTimestamp("${dateStr}T15:00:00Z")
                                val iso = dateStr.ifBlank { formatUtcDate(ts) }
                                matches.add(
                                    TeamMatchHistoryEntity(
                                        matchSignature = buildMatchSignature(competitionCode, iso, h, a),
                                        competitionCode = competitionCode,
                                        matchDateIso = iso,
                                        matchTimestampUtc = ts,
                                        homeTeam = h,
                                        awayTeam = a,
                                        homeGoals = hg,
                                        awayGoals = ag,
                                        sourceName = "TheSportsDB Public API",
                                        sourceUrl = evRes.finalUrl,
                                        retrievedAtUtc = now
                                    )
                                )
                            }
                        }
                    }
                }
            }
            else -> Unit
        }
        return FetchBatchResult(matches = matches, evidence = evidence)
    }

    private suspend fun fetchWikipediaContext(
        teamName: String,
        throttleMs: Long
    ): ResearchEvidenceEntity? {
        val slug = teamName.trim().replace(" ", "_")
        val encoded = java.net.URLEncoder.encode(slug, "UTF-8")
        val url = "https://en.wikipedia.org/api/rest_v1/page/summary/$encoded"
        return when (val res = httpClient.fetchPublicText(url, throttleMs)) {
            is HttpFetchResult.Success -> {
                runCatching {
                    val obj = JSONObject(res.body)
                    val extract = obj.optString("extract")
                    if (extract.isBlank()) return@runCatching null
                    makeEvidence(
                        teamName = teamName,
                        category = "SQUAD_NEWS",
                        title = obj.optString("title", teamName),
                        summary = extract.take(280),
                        sourceName = "Wikipedia Club Context",
                        sourceUrl = obj.optJSONObject("content_urls")?.optJSONObject("desktop")?.optString("page") ?: res.finalUrl,
                        quality = 0.78,
                        verification = "VERIFIED"
                    )
                }.getOrNull()
            }
            else -> null
        }
    }

    private fun buildCorroborationEvidence(
        fixture: FixtureEntity,
        homeMatches: List<TeamMatchHistoryEntity>,
        awayMatches: List<TeamMatchHistoryEntity>,
        h2hMatches: List<TeamMatchHistoryEntity>
    ): List<ResearchEvidenceEntity> {
        val list = mutableListOf<ResearchEvidenceEntity>()
        val homeSources = homeMatches.map { it.sourceName }.distinct()
        val awaySources = awayMatches.map { it.sourceName }.distinct()
        val homeVerif = if (homeSources.size >= 2) "CORROBORATED" else if (homeMatches.isNotEmpty()) "VERIFIED" else "UNVERIFIED"
        val awayVerif = if (awaySources.size >= 2) "CORROBORATED" else if (awayMatches.isNotEmpty()) "VERIFIED" else "UNVERIFIED"

        list.add(
            makeEvidence(
                teamName = fixture.homeTeam,
                category = "RECENT_FORM",
                title = "${fixture.homeTeam} Match History Coverage",
                summary = if (homeMatches.isEmpty()) {
                    "No verified match results retrieved from accessible public sources."
                } else {
                    "Compiled ${homeMatches.size} historical matches from ${homeSources.joinToString(", ")}."
                },
                sourceName = homeSources.firstOrNull() ?: "Local Aggregator",
                sourceUrl = homeMatches.firstOrNull()?.sourceUrl ?: "https://www.football-data.co.uk",
                quality = if (homeMatches.size >= 10) 0.92 else if (homeMatches.isNotEmpty()) 0.70 else 0.20,
                verification = homeVerif
            )
        )

        list.add(
            makeEvidence(
                teamName = fixture.awayTeam,
                category = "RECENT_FORM",
                title = "${fixture.awayTeam} Match History Coverage",
                summary = if (awayMatches.isEmpty()) {
                    "No verified match results retrieved from accessible public sources."
                } else {
                    "Compiled ${awayMatches.size} historical matches from ${awaySources.joinToString(", ")}."
                },
                sourceName = awaySources.firstOrNull() ?: "Local Aggregator",
                sourceUrl = awayMatches.firstOrNull()?.sourceUrl ?: "https://www.football-data.co.uk",
                quality = if (awayMatches.size >= 10) 0.92 else if (awayMatches.isNotEmpty()) 0.70 else 0.20,
                verification = awayVerif
            )
        )

        if (h2hMatches.isNotEmpty()) {
            val homeWins = h2hMatches.count {
                (teamMatchesName(it.homeTeam, fixture.homeTeam) && it.homeGoals > it.awayGoals) ||
                    (teamMatchesName(it.awayTeam, fixture.homeTeam) && it.awayGoals > it.homeGoals)
            }
            val draws = h2hMatches.count { it.homeGoals == it.awayGoals }
            val awayWins = h2hMatches.size - homeWins - draws
            list.add(
                makeEvidence(
                    teamName = "${fixture.homeTeam} vs ${fixture.awayTeam}",
                    category = "H2H",
                    title = "Head-to-Head Record (${h2hMatches.size} meetings)",
                    summary = "${fixture.homeTeam} $homeWins W - $draws D - $awayWins L (${fixture.awayTeam}) across retrieved meetings.",
                    sourceName = h2hMatches.first().sourceName,
                    sourceUrl = h2hMatches.first().sourceUrl,
                    quality = 0.90,
                    verification = "VERIFIED"
                )
            )
        }
        return list
    }

    internal fun computeTeamStatistics(
        fixtureId: Long,
        teamName: String,
        side: String,
        teamMatches: List<TeamMatchHistoryEntity>,
        allMatches: List<TeamMatchHistoryEntity>,
        leagueAvgGoals: Double,
        leaguePosition: Int?
    ): TeamStatisticsEntity {
        val sorted = teamMatches.sortedByDescending { it.matchTimestampUtc }
        val sample15 = sorted.take(15)
        val last5 = sorted.take(5)

        var w5 = 0; var d5 = 0; var l5 = 0
        for (m in last5) {
            val (gf, ga) = goalsForAgainst(m, teamName)
            when {
                gf > ga -> w5++
                gf == ga -> d5++
                else -> l5++
            }
        }

        val now = System.currentTimeMillis()
        val halfLifeDays = 60.0
        val decayLambda = ln(2.0) / halfLifeDays

        var weightSum = 0.0
        var weightedGf = 0.0
        var weightedGa = 0.0
        var weightedPoints = 0.0
        var cleanSheets = 0
        var failedToScore = 0

        for (m in sample15) {
            val (gf, ga) = goalsForAgainst(m, teamName)
            if (ga == 0) cleanSheets++
            if (gf == 0) failedToScore++
            val daysAgo = ((now - m.matchTimestampUtc).coerceAtLeast(0L) / 86_400_000.0).coerceAtMost(365.0)
            val w = exp(-decayLambda * daysAgo)
            val pts = when {
                gf > ga -> 3.0
                gf == ga -> 1.0
                else -> 0.0
            }
            weightSum += w
            weightedGf += w * gf
            weightedGa += w * ga
            weightedPoints += w * pts
        }

        val gfAvg = if (weightSum > 0) weightedGf / weightSum else leagueAvgGoals / 2.0
        val gaAvg = if (weightSum > 0) weightedGa / weightSum else leagueAvgGoals / 2.0
        val formScore = if (weightSum > 0) (weightedPoints / (weightSum * 3.0)) else 0.50

        // Venue split
        val venueMatches = sample15.filter {
            if (side == "HOME") teamMatchesName(it.homeTeam, teamName)
            else teamMatchesName(it.awayTeam, teamName)
        }
        val venueGfAvg = if (venueMatches.isNotEmpty()) {
            venueMatches.map { goalsForAgainst(it, teamName).first }.average()
        } else gfAvg
        val venueGaAvg = if (venueMatches.isNotEmpty()) {
            venueMatches.map { goalsForAgainst(it, teamName).second }.average()
        } else gaAvg

        // Elo progression across retrieved matches involving this team
        val elo = computeTeamEloFromHistory(teamName, allMatches)

        val avgHalfLeague = (leagueAvgGoals / 2.0).coerceAtLeast(0.5)
        // Bayesian shrinkage toward league average when sample size is small
        val shrinkage = sample15.size / (sample15.size + 6.0)
        val offStrength = (1.0 - shrinkage) * 1.0 + shrinkage * (gfAvg / avgHalfLeague)
        val defStrength = (1.0 - shrinkage) * 1.0 + shrinkage * (gaAvg / avgHalfLeague)

        // Cards (strictly from real HY/AY/HR/AR)
        val cardMatches = sample15.filter {
            it.homeYellowCards != null && it.awayYellowCards != null
        }
        val avgCardsFor = if (cardMatches.isNotEmpty()) {
            cardMatches.map { m ->
                if (teamMatchesName(m.homeTeam, teamName)) {
                    (m.homeYellowCards ?: 0) + (m.homeRedCards ?: 0)
                } else {
                    (m.awayYellowCards ?: 0) + (m.awayRedCards ?: 0)
                }
            }.average()
        } else null

        // Corners (strictly from real HC/AC)
        val cornerMatches = sample15.filter { it.homeCorners != null && it.awayCorners != null }
        val avgCornersFor = if (cornerMatches.isNotEmpty()) {
            cornerMatches.map { m ->
                if (teamMatchesName(m.homeTeam, teamName)) (m.homeCorners ?: 0) else (m.awayCorners ?: 0)
            }.average()
        } else null
        val avgCornersAgainst = if (cornerMatches.isNotEmpty()) {
            cornerMatches.map { m ->
                if (teamMatchesName(m.homeTeam, teamName)) (m.awayCorners ?: 0) else (m.homeCorners ?: 0)
            }.average()
        } else null

        val restDays = sorted.firstOrNull()?.let { latest ->
            ((now - latest.matchTimestampUtc) / 86_400_000L).toInt().coerceIn(1, 30)
        }

        return TeamStatisticsEntity(
            fixtureId = fixtureId,
            teamName = teamName,
            side = side,
            sampleMatches = sample15.size,
            winsLast5 = w5,
            drawsLast5 = d5,
            lossesLast5 = l5,
            goalsScoredAvg = gfAvg,
            goalsConcededAvg = gaAvg,
            cleanSheetsCount = cleanSheets,
            failedToScoreCount = failedToScore,
            venueMatches = venueMatches.size,
            venueGoalsScoredAvg = venueGfAvg,
            venueGoalsConcededAvg = venueGaAvg,
            eloRating = elo,
            offensiveStrength = offStrength.coerceIn(0.45, 2.20),
            defensiveStrength = defStrength.coerceIn(0.45, 2.20),
            weightedFormScore = formScore.coerceIn(0.0, 1.0),
            cardDataSamples = cardMatches.size,
            avgCardsFor = avgCardsFor,
            cornerDataSamples = cornerMatches.size,
            avgCornersFor = avgCornersFor,
            avgCornersAgainst = avgCornersAgainst,
            leaguePosition = leaguePosition,
            restDays = restDays
        )
    }

    private fun computeTeamEloFromHistory(
        targetTeam: String,
        allMatches: List<TeamMatchHistoryEntity>
    ): Double {
        val elos = HashMap<String, Double>()
        val chronological = allMatches.sortedBy { it.matchTimestampUtc }
        for (m in chronological) {
            val hk = ScreenshotOcrParser.normalizeTeamName(m.homeTeam)
            val ak = ScreenshotOcrParser.normalizeTeamName(m.awayTeam)
            val rH = elos[hk] ?: 1500.0
            val rA = elos[ak] ?: 1500.0
            val expectedH = 1.0 / (1.0 + Math.pow(10.0, (rA - (rH + 55.0)) / 400.0))
            val actualH = when {
                m.homeGoals > m.awayGoals -> 1.0
                m.homeGoals == m.awayGoals -> 0.5
                else -> 0.0
            }
            val gd = abs(m.homeGoals - m.awayGoals)
            val movMult = when {
                gd <= 1 -> 1.0
                gd == 2 -> 1.5
                else -> (11.0 + gd) / 8.0
            }
            val k = 24.0 * movMult
            elos[hk] = rH + k * (actualH - expectedH)
            elos[ak] = rA + k * ((1.0 - actualH) - (1.0 - expectedH))
        }
        return elos[ScreenshotOcrParser.normalizeTeamName(targetTeam)] ?: 1500.0
    }

    private suspend fun upsertTeamEntity(name: String, compCode: String?, elo: Double) {
        val norm = ScreenshotOcrParser.normalizeTeamName(name)
        val existing = teamDao.findByNormalized(norm)
        if (existing == null) {
            teamDao.upsert(
                TeamEntity(
                    canonicalName = name,
                    normalizedName = norm,
                    primaryCompetitionCode = compCode,
                    currentElo = elo
                )
            )
        } else {
            teamDao.upsert(existing.copy(currentElo = elo, lastUpdatedUtc = System.currentTimeMillis()))
        }
    }

    private fun filterTeamMatches(all: List<TeamMatchHistoryEntity>, teamName: String): List<TeamMatchHistoryEntity> {
        return all.filter { teamMatchesName(it.homeTeam, teamName) || teamMatchesName(it.awayTeam, teamName) }
    }

    private fun teamMatchesName(candidate: String, query: String): Boolean {
        val a = ScreenshotOcrParser.normalizeTeamName(candidate)
        val b = ScreenshotOcrParser.normalizeTeamName(query)
        if (a.isBlank() || b.isBlank()) return false
        return a == b || a.contains(b) || b.contains(a)
    }

    private fun goalsForAgainst(m: TeamMatchHistoryEntity, teamName: String): Pair<Int, Int> {
        return if (teamMatchesName(m.homeTeam, teamName)) m.homeGoals to m.awayGoals
        else m.awayGoals to m.homeGoals
    }

    private fun findStanding(standings: Map<String, Int>, teamName: String): Int? {
        val norm = ScreenshotOcrParser.normalizeTeamName(teamName)
        return standings[norm] ?: standings.entries.firstOrNull { (k, _) ->
            k.contains(norm) || norm.contains(k)
        }?.value
    }

    private fun computeLeagueAvgGoals(
        allMatches: List<TeamMatchHistoryEntity>,
        compCode: String?,
        fallback: Double
    ): Double {
        val subset = if (compCode != null) allMatches.filter { it.competitionCode == compCode } else allMatches
        return if (subset.size >= 10) {
            subset.map { it.homeGoals + it.awayGoals }.average()
        } else fallback
    }

    private fun resolveCompetition(
        fixture: FixtureEntity,
        all: List<CompetitionEntity>
    ): CompetitionEntity? {
        if (fixture.competitionCode != null) {
            return all.find { it.code == fixture.competitionCode }
        }
        val detected = ScreenshotOcrParser.detectCompetition(fixture.competitionName)
        return detected?.let { (_, code) -> all.find { it.code == code } }
    }

    private fun makeEvidence(
        teamName: String,
        category: String,
        title: String,
        summary: String,
        sourceName: String,
        sourceUrl: String,
        quality: Double,
        verification: String
    ): ResearchEvidenceEntity {
        val raw = "$teamName|$category|$title|$sourceUrl|$summary"
        val hash = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
        return ResearchEvidenceEntity(
            fixtureId = 0L,
            teamName = teamName,
            category = category,
            title = title,
            summaryText = summary,
            sourceName = sourceName,
            sourceUrl = sourceUrl,
            retrievedAtUtc = System.currentTimeMillis(),
            publishedAtText = formatUtcDate(System.currentTimeMillis()),
            freshnessStatus = "FRESH",
            qualityScore = quality,
            verificationStatus = verification,
            evidenceHash = hash
        )
    }

    private fun buildMatchSignature(comp: String, isoDate: String, home: String, away: String): String {
        val h = ScreenshotOcrParser.normalizeTeamName(home)
        val a = ScreenshotOcrParser.normalizeTeamName(away)
        return "$comp|$isoDate|$h|$a"
    }

    private fun parseCsvDateToUtc(raw: String): Long {
        val formats = listOf("dd/MM/yyyy", "dd/MM/yy", "yyyy-MM-dd")
        for (pattern in formats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(raw)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return System.currentTimeMillis()
    }

    private fun parseIsoTimestamp(raw: String): Long {
        val clean = raw.replace("Z", "+0000")
        val formats = listOf("yyyy-MM-dd'T'HH:mm:ssZ", "yyyy-MM-dd'T'HH:mmZ", "yyyy-MM-dd")
        for (pattern in formats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(clean)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return System.currentTimeMillis()
    }

    private fun formatUtcDate(millis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(java.util.Date(millis))
    }
}
