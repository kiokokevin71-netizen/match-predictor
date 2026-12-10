package com.example.data.ocr

import java.security.MessageDigest
import java.util.Locale

data class ParsedOdd(
    val marketCategory: String, // ONE_X_TWO, OVER_UNDER, BTTS, DOUBLE_CHANCE, ASIAN_HANDICAP, CARDS, CORNERS
    val selectionName: String,
    val lineValue: String,
    val rawOddsText: String,
    val decimalOdds: Double,
    val confidence: Double
)

data class ParsedFixtureCandidate(
    val dedupKey: String,
    val homeTeam: String,
    val awayTeam: String,
    val competitionName: String,
    val competitionCode: String?,
    val matchDateText: String,
    val odds: List<ParsedOdd>,
    val ocrConfidence: Double,
    val needsConfirmation: Boolean,
    val warnings: List<String>
)

data class OcrLineElement(
    val text: String,
    val centerY: Float,
    val leftX: Float,
    val height: Float,
    val confidence: Double?
)

object ScreenshotOcrParser {

    private val oddRegex = Regex("""(?<!\d)(\d{1,3}\.\d{2})(?!\d)""")
    private val timeRegex = Regex("""\b([01]?\d|2[0-3]):[0-5]\d\b""")
    private val dateRegex = Regex("""\b(\d{1,2}[./-]\d{1,2}(?:[./-]\d{2,4})?|\d{4}-\d{2}-\d{2}|Today|Tomorrow)\b""", RegexOption.IGNORE_CASE)
    private val vsRegex = Regex("""^(.+?)\s+(?:vs?\.?|v\.?|-|–|—)\s+(.+)$""", RegexOption.IGNORE_CASE)

    private val competitionAliases = listOf(
        Triple(listOf("english premier league", "premier league", "epl"), "English Premier League", "EPL"),
        Triple(listOf("english championship", "championship", "efl championship"), "English Championship", "EFL_CH"),
        Triple(listOf("spanish la liga", "la liga", "laliga"), "Spanish La Liga", "LA_LIGA"),
        Triple(listOf("italian serie a", "serie a"), "Italian Serie A", "SERIE_A"),
        Triple(listOf("german bundesliga", "bundesliga"), "German Bundesliga", "BUNDESLIGA"),
        Triple(listOf("french ligue 1", "ligue 1"), "French Ligue 1", "LIGUE_1"),
        Triple(listOf("uefa champions league", "champions league", "ucl"), "UEFA Champions League", "UCL"),
        Triple(listOf("uefa europa league", "europa league", "uel"), "UEFA Europa League", "UEL"),
        Triple(listOf("portuguese primeira liga", "primeira liga", "liga portugal"), "Portuguese Primeira Liga", "PRIMEIRA"),
        Triple(listOf("kenyan premier league", "fkf premier league", "kpl"), "Kenyan Premier League", "KPL"),
        Triple(listOf("brazilian serie a", "brasileirao", "serie a betano"), "Brazilian Serie A", "BRASILEIRAO"),
        Triple(listOf("dutch eredivisie", "eredivisie"), "Dutch Eredivisie", "EREDIVISIE"),
        Triple(listOf("turkish super lig", "super lig", "süper lig"), "Turkish Super Lig", "SUPER_LIG"),
        Triple(listOf("saudi pro league", "roshn saudi league", "spl"), "Saudi Pro League", "SAUDI_PRO")
    )

    fun groupSpatialLines(elements: List<OcrLineElement>): List<String> {
        if (elements.isEmpty()) return emptyList()
        val sorted = elements.sortedWith(compareBy({ it.centerY }, { it.leftX }))
        val rows = mutableListOf<MutableList<OcrLineElement>>()
        for (el in sorted) {
            val tolerance = (el.height * 0.55f).coerceIn(10f, 36f)
            val targetRow = rows.lastOrNull { row ->
                val avgY = row.map { it.centerY }.average().toFloat()
                kotlin.math.abs(el.centerY - avgY) <= tolerance
            }
            if (targetRow != null) {
                targetRow.add(el)
            } else {
                rows.add(mutableListOf(el))
            }
        }
        return rows.map { row ->
            row.sortedBy { it.leftX }.joinToString(" | ") { it.text.trim() }
        }
    }

    fun parseRawText(rawText: String, baseConfidence: Double = 0.85): List<ParsedFixtureCandidate> {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()

        val candidates = mutableListOf<ParsedFixtureCandidate>()
        var currentCompName = "Unassigned Competition"
        var currentCompCode: String? = null
        var currentDate = ""
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val detectedComp = detectCompetition(line)
            if (detectedComp != null && !containsOdds(line)) {
                currentCompName = detectedComp.first
                currentCompCode = detectedComp.second
                i++
                continue
            }

            if (isDateOnlyLine(line)) {
                currentDate = line
                i++
                continue
            }

            // Case 1: Single row containing "Team A vs Team B" (or "Team A - Team B") + optional odds
            val cleanForTeams = stripOddsAndDates(line)
            val vsMatch = vsRegex.find(cleanForTeams)
            if (vsMatch != null) {
                val home = cleanTeamName(vsMatch.groupValues[1])
                val away = cleanTeamName(vsMatch.groupValues[2])
                if (isPlausibleTeamName(home) && isPlausibleTeamName(away)) {
                    val windowLines = mutableListOf(line)
                    var j = i + 1
                    while (j < lines.size && j <= i + 3) {
                        val next = lines[j]
                        if (detectCompetition(next) != null && !containsOdds(next)) break
                        val nextTeamClean = stripOddsAndDates(next)
                        if (vsRegex.containsMatchIn(nextTeamClean) && isPlausibleTeamName(nextTeamClean)) break
                        if (looksLikeStandaloneTeamBlock(lines, j)) break
                        windowLines.add(next)
                        j++
                    }
                    val parsed = buildCandidate(
                        home = home,
                        away = away,
                        compName = currentCompName,
                        compCode = currentCompCode,
                        dateText = extractDateOrTime(windowLines.joinToString(" "), currentDate),
                        textBlock = windowLines.joinToString("\n"),
                        baseConfidence = baseConfidence
                    )
                    candidates.add(parsed)
                    i = j
                    continue
                }
            }

            // Case 2: Two stacked team lines followed by odds line (common in mobile sportsbook screenshots)
            if (i + 1 < lines.size && looksLikeTeamLine(line) && looksLikeTeamLine(lines[i + 1])) {
                val home = cleanTeamName(stripOddsAndDates(line))
                val away = cleanTeamName(stripOddsAndDates(lines[i + 1]))
                if (isPlausibleTeamName(home) && isPlausibleTeamName(away)) {
                    val block = mutableListOf(line, lines[i + 1])
                    var j = i + 2
                    while (j < lines.size && j <= i + 4) {
                        val next = lines[j]
                        if (detectCompetition(next) != null && !containsOdds(next)) break
                        if (looksLikeTeamLine(next) && !containsOdds(next)) break
                        block.add(next)
                        j++
                    }
                    val blockText = block.joinToString("\n")
                    if (containsOdds(blockText)) {
                        candidates.add(
                            buildCandidate(
                                home = home,
                                away = away,
                                compName = currentCompName,
                                compCode = currentCompCode,
                                dateText = extractDateOrTime(blockText, currentDate),
                                textBlock = blockText,
                                baseConfidence = baseConfidence * 0.94
                            )
                        )
                        i = j
                        continue
                    }
                }
            }

            i++
        }

        // Deduplicate within batch preserving highest-detail candidate
        return deduplicateCandidates(candidates)
    }

    private fun buildCandidate(
        home: String,
        away: String,
        compName: String,
        compCode: String?,
        dateText: String,
        textBlock: String,
        baseConfidence: Double
    ): ParsedFixtureCandidate {
        val odds = extractOddsFromBlock(textBlock, baseConfidence)
        val warnings = mutableListOf<String>()
        var confidence = baseConfidence

        if (odds.isEmpty()) {
            warnings.add("No decimal bookmaker odds detected — enter or verify prices.")
            confidence *= 0.65
        }
        val oneXTwo = odds.filter { it.marketCategory == "ONE_X_TWO" }
        if (oneXTwo.size in 1..2) {
            warnings.add("Incomplete 1X2 odds set (${oneXTwo.size}/3 detected).")
            confidence *= 0.85
        }
        if (oneXTwo.size == 3) {
            val invSum = oneXTwo.sumOf { 1.0 / it.decimalOdds }
            if (invSum < 0.90 || invSum > 1.45) {
                warnings.add("Unusual 1X2 implied sum (${"%.2f".format(Locale.US, invSum * 100)}%) — verify OCR digits.")
                confidence *= 0.72
            }
        }
        if (compCode == null) {
            warnings.add("Competition unconfirmed — confirm league before research.")
            confidence *= 0.90
        }

        val clampedConf = confidence.coerceIn(0.10, 0.99)
        val needsConfirm = clampedConf < 0.80 || warnings.isNotEmpty() || odds.isEmpty()

        return ParsedFixtureCandidate(
            dedupKey = buildDedupKey(home, away, dateText),
            homeTeam = home,
            awayTeam = away,
            competitionName = compName,
            competitionCode = compCode,
            matchDateText = dateText,
            odds = odds,
            ocrConfidence = clampedConf,
            needsConfirmation = needsConfirm,
            warnings = warnings
        )
    }

    fun extractOddsFromBlock(textBlock: String, baseConfidence: Double): List<ParsedOdd> {
        val result = mutableListOf<ParsedOdd>()
        val lines = textBlock.lines()

        for (line in lines) {
            val lower = line.lowercase(Locale.US)
            val numbers = oddRegex.findAll(line)
                .mapNotNull { match ->
                    val raw = match.groupValues[1]
                    val value = raw.toDoubleOrNull()
                    if (value != null && value in 1.01..150.0) raw to value else null
                }
                .toList()

            if (numbers.isEmpty()) continue

            when {
                // Over / Under Goals
                Regex("""\b(o/u|over|under|[ou]\s*[0-4]\.5)\b""").containsMatchIn(lower) &&
                    !lower.contains("card") && !lower.contains("corner") -> {
                    val lineVal = Regex("""([0-4]\.5)""").find(lower)?.groupValues?.get(1) ?: "2.5"
                    if (numbers.size >= 2 && (lower.contains("over") || lower.contains("o ") || lower.contains("o/u") || lower.contains("under"))) {
                        result.add(ParsedOdd("OVER_UNDER", "OVER_$lineVal", lineVal, numbers[0].first, numbers[0].second, baseConfidence))
                        result.add(ParsedOdd("OVER_UNDER", "UNDER_$lineVal", lineVal, numbers[1].first, numbers[1].second, baseConfidence))
                    } else if (lower.contains("over") || lower.startsWith("o ")) {
                        result.add(ParsedOdd("OVER_UNDER", "OVER_$lineVal", lineVal, numbers[0].first, numbers[0].second, baseConfidence))
                    } else if (lower.contains("under") || lower.startsWith("u ")) {
                        result.add(ParsedOdd("OVER_UNDER", "UNDER_$lineVal", lineVal, numbers[0].first, numbers[0].second, baseConfidence))
                    }
                }

                // BTTS / GG-NG
                lower.contains("btts") || lower.contains("both teams") || lower.contains("gg") -> {
                    if (numbers.size >= 2) {
                        result.add(ParsedOdd("BTTS", "YES", "", numbers[0].first, numbers[0].second, baseConfidence))
                        result.add(ParsedOdd("BTTS", "NO", "", numbers[1].first, numbers[1].second, baseConfidence))
                    } else {
                        val sel = if (lower.contains("no") || lower.contains("ng")) "NO" else "YES"
                        result.add(ParsedOdd("BTTS", sel, "", numbers[0].first, numbers[0].second, baseConfidence))
                    }
                }

                // Double Chance
                lower.contains("1x") || lower.contains("x2") || lower.contains("12") || lower.contains("double chance") -> {
                    if (numbers.size >= 3) {
                        result.add(ParsedOdd("DOUBLE_CHANCE", "1X", "", numbers[0].first, numbers[0].second, baseConfidence))
                        result.add(ParsedOdd("DOUBLE_CHANCE", "12", "", numbers[1].first, numbers[1].second, baseConfidence))
                        result.add(ParsedOdd("DOUBLE_CHANCE", "X2", "", numbers[2].first, numbers[2].second, baseConfidence))
                    } else if (lower.contains("1x")) {
                        result.add(ParsedOdd("DOUBLE_CHANCE", "1X", "", numbers[0].first, numbers[0].second, baseConfidence))
                    } else if (lower.contains("x2")) {
                        result.add(ParsedOdd("DOUBLE_CHANCE", "X2", "", numbers[0].first, numbers[0].second, baseConfidence))
                    } else if (lower.contains("12")) {
                        result.add(ParsedOdd("DOUBLE_CHANCE", "12", "", numbers[0].first, numbers[0].second, baseConfidence))
                    }
                }

                // Asian Handicap
                lower.contains("ah") || lower.contains("handicap") || lower.contains("hcap") -> {
                    val lineVal = Regex("""([+-]?\d+(?:\.(?:0|25|5|75))?)""").find(lower)?.groupValues?.get(1) ?: "-0.5"
                    if (numbers.size >= 2) {
                        result.add(ParsedOdd("ASIAN_HANDICAP", "HOME_$lineVal", lineVal, numbers[0].first, numbers[0].second, baseConfidence))
                        val oppLine = invertHandicapLine(lineVal)
                        result.add(ParsedOdd("ASIAN_HANDICAP", "AWAY_$oppLine", oppLine, numbers[1].first, numbers[1].second, baseConfidence))
                    } else {
                        result.add(ParsedOdd("ASIAN_HANDICAP", "HOME_$lineVal", lineVal, numbers[0].first, numbers[0].second, baseConfidence))
                    }
                }

                // Cards
                lower.contains("card") -> {
                    val lineVal = Regex("""(\d+\.5)""").find(lower)?.groupValues?.get(1) ?: "3.5"
                    if (numbers.size >= 2) {
                        result.add(ParsedOdd("CARDS", "OVER_$lineVal", lineVal, numbers[0].first, numbers[0].second, baseConfidence))
                        result.add(ParsedOdd("CARDS", "UNDER_$lineVal", lineVal, numbers[1].first, numbers[1].second, baseConfidence))
                    } else {
                        result.add(ParsedOdd("CARDS", "OVER_$lineVal", lineVal, numbers[0].first, numbers[0].second, baseConfidence))
                    }
                }

                // Corners
                lower.contains("corner") -> {
                    val lineVal = Regex("""(\d+\.5)""").find(lower)?.groupValues?.get(1) ?: "9.5"
                    if (numbers.size >= 2) {
                        result.add(ParsedOdd("CORNERS", "OVER_$lineVal", lineVal, numbers[0].first, numbers[0].second, baseConfidence))
                        result.add(ParsedOdd("CORNERS", "UNDER_$lineVal", lineVal, numbers[1].first, numbers[1].second, baseConfidence))
                    } else {
                        result.add(ParsedOdd("CORNERS", "OVER_$lineVal", lineVal, numbers[0].first, numbers[0].second, baseConfidence))
                    }
                }

                // 1X2 standard 3-column odds
                numbers.size >= 3 -> {
                    result.add(ParsedOdd("ONE_X_TWO", "HOME", "", numbers[0].first, numbers[0].second, baseConfidence))
                    result.add(ParsedOdd("ONE_X_TWO", "DRAW", "", numbers[1].first, numbers[1].second, baseConfidence))
                    result.add(ParsedOdd("ONE_X_TWO", "AWAY", "", numbers[2].first, numbers[2].second, baseConfidence))
                    // Some dense slips put O2.5 / U2.5 right after 1X2 on the same row
                    if (numbers.size >= 5) {
                        result.add(ParsedOdd("OVER_UNDER", "OVER_2.5", "2.5", numbers[3].first, numbers[3].second, baseConfidence * 0.90))
                        result.add(ParsedOdd("OVER_UNDER", "UNDER_2.5", "2.5", numbers[4].first, numbers[4].second, baseConfidence * 0.90))
                    }
                }
            }
        }

        // Preserve first extracted price per (market, selection, line)
        return result.distinctBy { Triple(it.marketCategory, it.selectionName, it.lineValue) }
    }

    fun buildDedupKey(homeTeam: String, awayTeam: String, matchDateText: String): String {
        val h = normalizeTeamName(homeTeam)
        val a = normalizeTeamName(awayTeam)
        val d = matchDateText.trim().lowercase(Locale.US).replace(Regex("""[^a-z0-9]"""), "")
        return "$h|$a|${d.ifBlank { "undated" }}"
    }

    fun normalizeTeamName(name: String): String {
        return name.lowercase(Locale.US)
            .replace(Regex("""\b(fc|cf|sc|afc|ac|as|fk|sk|cd|ca|ud|rc|sv|vfl|tsg|rb)\b"""), "")
            .replace(Regex("""[^a-z0-9]"""), "")
            .trim()
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun detectCompetition(line: String): Pair<String, String>? {
        val lower = line.lowercase(Locale.US)
        for ((aliases, name, code) in competitionAliases) {
            if (aliases.any { lower.contains(it) }) {
                return name to code
            }
        }
        return null
    }

    private fun invertHandicapLine(line: String): String {
        val d = line.toDoubleOrNull() ?: return line
        val inv = -d
        return if (inv == 0.0) "0.0" else if (inv > 0) "+${trimTrailingZero(inv)}" else trimTrailingZero(inv)
    }

    private fun trimTrailingZero(value: Double): String {
        val s = value.toString()
        return if (s.endsWith(".0")) s.dropLast(2) else s
    }

    private fun deduplicateCandidates(list: List<ParsedFixtureCandidate>): List<ParsedFixtureCandidate> {
        val map = LinkedHashMap<String, ParsedFixtureCandidate>()
        for (c in list) {
            val existing = map[c.dedupKey]
            if (existing == null || c.odds.size > existing.odds.size) {
                map[c.dedupKey] = c
            }
        }
        return map.values.toList()
    }

    private fun containsOdds(text: String): Boolean = oddRegex.containsMatchIn(text)

    private fun isDateOnlyLine(line: String): Boolean {
        val stripped = line.replace(dateRegex, "").replace(timeRegex, "").replace("|", "").trim()
        return stripped.length <= 3 && (dateRegex.containsMatchIn(line) || timeRegex.containsMatchIn(line))
    }

    private fun stripOddsAndDates(line: String): String {
        return line
            .replace(oddRegex, " ")
            .replace(dateRegex, " ")
            .replace(timeRegex, " ")
            .replace("|", " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun cleanTeamName(raw: String): String {
        return raw.replace(Regex("""^[0-9.:/|\s]+"""), "")
            .replace(Regex("""[|]+$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun isPlausibleTeamName(name: String): Boolean {
        if (name.length !in 3..42) return false
        val letters = name.count { it.isLetter() }
        if (letters < 3) return false
        val lower = name.lowercase(Locale.US)
        val banned = listOf("1x2", "over", "under", "btts", "double chance", "handicap", "odds", "total", "goals", "cards", "corners")
        return banned.none { lower == it }
    }

    private fun looksLikeTeamLine(line: String): Boolean {
        val cleaned = cleanTeamName(stripOddsAndDates(line))
        return isPlausibleTeamName(cleaned) && !vsRegex.containsMatchIn(cleaned)
    }

    private fun looksLikeStandaloneTeamBlock(lines: List<String>, index: Int): Boolean {
        if (index + 1 >= lines.size) return false
        return looksLikeTeamLine(lines[index]) && looksLikeTeamLine(lines[index + 1]) && !containsOdds(lines[index])
    }

    private fun extractDateOrTime(text: String, fallbackDate: String): String {
        val d = dateRegex.find(text)?.value ?: fallbackDate
        val t = timeRegex.find(text)?.value ?: ""
        return listOf(d, t).filter { it.isNotBlank() }.joinToString(" ").trim()
    }
}
