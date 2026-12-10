package com.example.data.backup

import android.content.Context
import android.net.Uri
import com.example.data.db.ApplicationSettingsEntity
import com.example.data.db.FixtureEntity
import com.example.data.db.MatchPredictorDatabase
import com.example.data.db.PredictionEntity
import com.example.data.db.SettledResultEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class DatabaseBackupManager(
    private val context: Context,
    private val db: MatchPredictorDatabase
) {
    suspend fun exportBackupToUri(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val fixtures = db.fixtureDao().getConfirmed()
            val predictions = db.predictionDao().getAllSettledResults()
            val settings = db.settingsDao().getSettings() ?: ApplicationSettingsEntity()
            val competitions = db.competitionDao().getAll()

            val root = JSONObject().apply {
                put("backupVersion", 1)
                put("exportedAtUtc", System.currentTimeMillis())
                put("settings", JSONObject().apply {
                    put("marginRemovalMethod", settings.marginRemovalMethod)
                    put("minEvThreshold", settings.minEvThreshold)
                    put("minDataConfidence", settings.minDataConfidence)
                    put("researchThrottleMs", settings.researchThrottleMs)
                    put("cacheTtlHours", settings.cacheTtlHours)
                    put("optionalLocalLlmUrl", settings.optionalLocalLlmUrl)
                    put("optionalLocalLlmModel", settings.optionalLocalLlmModel)
                    put("autoPredictAfterResearch", settings.autoPredictAfterResearch)
                })
                put("competitions", JSONArray().apply {
                    competitions.forEach { c ->
                        put(JSONObject().apply {
                            put("code", c.code)
                            put("enabled", c.enabled)
                        })
                    }
                })
                put("fixtures", JSONArray().apply {
                    fixtures.forEach { f ->
                        put(JSONObject().apply {
                            put("dedupKey", f.dedupKey)
                            put("homeTeam", f.homeTeam)
                            put("awayTeam", f.awayTeam)
                            put("competitionName", f.competitionName)
                            put("competitionCode", f.competitionCode ?: "")
                            put("matchDateText", f.matchDateText)
                            put("ocrConfidence", f.ocrConfidence)
                            put("isConfirmed", f.isConfirmed)
                        })
                    }
                })
                put("settledResultsCount", predictions.size)
            }

            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(root.toString(2).toByteArray(Charsets.UTF_8))
            } ?: error("Cannot open output stream for backup URI.")
            fixtures.size
        }
    }

    suspend fun restoreBackupFromUri(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val text = context.contentResolver.openInputStream(uri)?.use {
                it.bufferedReader(Charsets.UTF_8).readText()
            } ?: error("Cannot read backup file.")

            val root = JSONObject(text)
            val settingsObj = root.optJSONObject("settings")
            if (settingsObj != null) {
                db.settingsDao().upsertSettings(
                    ApplicationSettingsEntity(
                        id = 1,
                        marginRemovalMethod = settingsObj.optString("marginRemovalMethod", "PROPORTIONAL"),
                        minEvThreshold = settingsObj.optDouble("minEvThreshold", 0.03),
                        minDataConfidence = settingsObj.optDouble("minDataConfidence", 0.55),
                        researchThrottleMs = settingsObj.optLong("researchThrottleMs", 1000L),
                        cacheTtlHours = settingsObj.optInt("cacheTtlHours", 6),
                        optionalLocalLlmUrl = settingsObj.optString("optionalLocalLlmUrl", ""),
                        optionalLocalLlmModel = settingsObj.optString("optionalLocalLlmModel", ""),
                        autoPredictAfterResearch = settingsObj.optBoolean("autoPredictAfterResearch", true)
                    )
                )
            }

            val compArr = root.optJSONArray("competitions")
            if (compArr != null) {
                val existing = db.competitionDao().getAll().associateBy { it.code }
                for (i in 0 until compArr.length()) {
                    val obj = compArr.optJSONObject(i) ?: continue
                    val comp = existing[obj.optString("code")] ?: continue
                    db.competitionDao().setEnabled(comp.id, obj.optBoolean("enabled", true))
                }
            }

            var restored = 0
            val fixArr = root.optJSONArray("fixtures")
            if (fixArr != null) {
                for (i in 0 until fixArr.length()) {
                    val f = fixArr.optJSONObject(i) ?: continue
                    val dedup = f.optString("dedupKey")
                    if (dedup.isBlank()) continue
                    val inserted = db.fixtureDao().insertIgnore(
                        FixtureEntity(
                            dedupKey = dedup,
                            homeTeam = f.optString("homeTeam"),
                            awayTeam = f.optString("awayTeam"),
                            competitionName = f.optString("competitionName"),
                            competitionCode = f.optString("competitionCode").takeIf { it.isNotBlank() },
                            matchDateText = f.optString("matchDateText"),
                            ocrConfidence = f.optDouble("ocrConfidence", 0.9),
                            isConfirmed = f.optBoolean("isConfirmed", true),
                            needsConfirmation = false
                        )
                    )
                    if (inserted > 0) restored++
                }
            }
            restored
        }
    }
}
