package com.example.data.network

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object UrlSecurityValidator {

    private val allowedPublicHosts = setOf(
        "www.football-data.co.uk",
        "football-data.co.uk",
        "site.api.espn.com",
        "api.openligadb.de",
        "www.thesportsdb.com",
        "en.wikipedia.org"
    )

    fun validatePublicResearchUrl(url: String): Result<URI> = runCatching {
        val uri = URI(url.trim())
        require(uri.scheme?.lowercase() == "https") {
            "Only HTTPS URLs are permitted for public research."
        }
        val host = uri.host?.lowercase() ?: error("URL missing host.")
        require(!isPrivateOrMetadataHost(host)) {
            "Blocked private or link-local host: $host"
        }
        require(host in allowedPublicHosts) {
            "Host $host is not in the allowlisted public football sources."
        }
        uri
    }

    fun validateOptionalLocalLlmUrl(url: String): Result<URI> = runCatching {
        val uri = URI(url.trim())
        val scheme = uri.scheme?.lowercase()
        require(scheme == "http" || scheme == "https") {
            "Local LLM endpoint must use http or https."
        }
        val host = uri.host?.lowercase() ?: error("URL missing host.")
        require(host != "169.254.169.254" && !host.startsWith("169.254.")) {
            "Cloud metadata endpoint is blocked."
        }
        uri
    }

    fun isPrivateOrMetadataHost(host: String): Boolean {
        val lower = host.lowercase()
        if (lower == "localhost" || lower == "127.0.0.1" || lower == "::1" || lower == "0.0.0.0") {
            return true
        }
        if (lower.startsWith("169.254.") || lower.startsWith("10.") || lower.startsWith("192.168.")) {
            return true
        }
        if (lower.startsWith("172.")) {
            val second = lower.removePrefix("172.").substringBefore(".").toIntOrNull()
            if (second != null && second in 16..31) return true
        }
        return try {
            val addr = InetAddress.getByName(lower)
            addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress || addr.isAnyLocalAddress
        } catch (_: Exception) {
            false
        }
    }
}

class HostRateLimiter {
    private val hostMutexes = ConcurrentHashMap<String, Mutex>()
    private val lastRequestUtc = ConcurrentHashMap<String, Long>()

    suspend fun throttle(host: String, minIntervalMs: Long) {
        val mutex = hostMutexes.getOrPut(host.lowercase()) { Mutex() }
        mutex.withLock {
            val now = System.currentTimeMillis()
            val last = lastRequestUtc[host.lowercase()] ?: 0L
            val elapsed = now - last
            if (elapsed < minIntervalMs) {
                delay(minIntervalMs - elapsed)
            }
            lastRequestUtc[host.lowercase()] = System.currentTimeMillis()
        }
    }
}

sealed class HttpFetchResult {
    data class Success(val body: String, val finalUrl: String, val statusCode: Int) : HttpFetchResult()
    data class BlockedOrRateLimited(val statusCode: Int, val message: String) : HttpFetchResult()
    data class Failure(val message: String) : HttpFetchResult()
}

class SafeHttpClient(
    private val rateLimiter: HostRateLimiter = HostRateLimiter()
) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetchPublicText(
        url: String,
        minIntervalMs: Long = 900L,
        maxRetries: Int = 2
    ): HttpFetchResult {
        val validUri = UrlSecurityValidator.validatePublicResearchUrl(url).getOrElse { err ->
            return HttpFetchResult.Failure(err.message ?: "Invalid URL")
        }
        val host = validUri.host.lowercase()

        var attempt = 0
        var backoffMs = 800L
        while (attempt <= maxRetries) {
            rateLimiter.throttle(host, minIntervalMs)
            val request = Request.Builder()
                .url(validUri.toString())
                .header("User-Agent", "MatchPredictorResearchBot/1.0 (+Android Public Football Analytics)")
                .header("Accept", "application/json, text/csv, text/plain;q=0.9")
                .build()
            try {
                client.newCall(request).execute().use { response ->
                    val code = response.code
                    if (response.isSuccessful) {
                        val body = response.body?.string().orEmpty()
                        return HttpFetchResult.Success(
                            body = body,
                            finalUrl = response.request.url.toString(),
                            statusCode = code
                        )
                    }
                    if (code == 403 || code == 401 || code == 451) {
                        return HttpFetchResult.BlockedOrRateLimited(
                            code,
                            "Source denied access (HTTP $code) — respected without bypass."
                        )
                    }
                    if (code == 429 || code in 500..599) {
                        if (attempt == maxRetries) {
                            return HttpFetchResult.BlockedOrRateLimited(
                                code,
                                "Source returned HTTP $code after retries."
                            )
                        }
                    } else {
                        return HttpFetchResult.Failure("HTTP $code from $host")
                    }
                }
            } catch (e: IOException) {
                if (attempt == maxRetries) {
                    return HttpFetchResult.Failure("Network error: ${e.message ?: "timeout"}")
                }
            }
            attempt++
            delay(backoffMs)
            backoffMs *= 2
        }
        return HttpFetchResult.Failure("Exhausted retries for $host")
    }

    suspend fun postLocalJson(
        endpointUrl: String,
        jsonBody: String
    ): Result<String> = runCatching {
        val uri = UrlSecurityValidator.validateOptionalLocalLlmUrl(endpointUrl).getOrThrow()
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val body = jsonBody.toRequestBody(mediaType)
        val request = Request.Builder()
            .url(uri.toString())
            .post(body)
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) error("Local LLM HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
    }
}
