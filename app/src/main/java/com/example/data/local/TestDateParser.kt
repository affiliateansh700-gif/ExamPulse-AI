package com.example.data.local

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Lightweight, allocation-minimal parser and formatter for test dates across
 * PDF filenames, uploaded JSON metadata, and diagnostic summaries.
 */
object TestDateParser {

    private val ISO_DATE_REGEX = Regex("""(?:^|[^0-9])((?:19|20)\d{2})[-/.](\d{1,2})[-/.](\d{1,2})(?:$|[^0-9])""")
    private val DMY_DATE_REGEX = Regex("""(?:^|[^0-9])(\d{1,2})[-/.](\d{1,2})[-/.]((?:19|20)\d{2})(?:$|[^0-9])""")
    private val DMY_SHORT_YEAR_PREFIX_REGEX = Regex(
        """(?:dated|date|exam|test|held\s+on|conducted\s+on|on)\s*[:\-]?\s*(\d{1,2})[-/.](\d{1,2})[-/.](\d{2})(?:$|[^0-9])""",
        RegexOption.IGNORE_CASE
    )
    private val DMY_SHORT_YEAR_GENERAL_REGEX = Regex(
        """(?:^|[^0-9])(\d{1,2})[-/.](\d{1,2})[-/.](\d{2})(?:$|[^0-9])"""
    )
    private val DM_NAMED_REGEX = Regex(
        """\b(\d{1,2})(?:st|nd|rd|th)?[\s,.-]+(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)[\s,.-]+((?:19|20)?\d{2})\b""",
        RegexOption.IGNORE_CASE
    )
    private val MD_NAMED_REGEX = Regex(
        """\b(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\s+(\d{1,2})(?:st|nd|rd|th)?[\s,.-]+((?:19|20)\d{2})\b""",
        RegexOption.IGNORE_CASE
    )
    private val COMPACT_YMD_REGEX = Regex("""(?:^|[^0-9])((?:19|20)\d{2})(0[1-9]|1[0-2])(0[1-9]|[12]\d|3[01])(?:$|[^0-9])""")

    private val MONTH_MAP = mapOf(
        "jan" to 1, "january" to 1,
        "feb" to 2, "february" to 2,
        "mar" to 3, "march" to 3,
        "apr" to 4, "april" to 4,
        "may" to 5,
        "jun" to 6, "june" to 6,
        "jul" to 7, "july" to 7,
        "aug" to 8, "august" to 8,
        "sep" to 9, "sept" to 9, "september" to 9,
        "oct" to 10, "october" to 10,
        "nov" to 11, "november" to 11,
        "dec" to 12, "december" to 12
    )

    private val UTC_TZ: TimeZone = TimeZone.getTimeZone("UTC")

    private val localCalThreadLocal = ThreadLocal.withInitial { Calendar.getInstance() }
    private val utcCalThreadLocal = ThreadLocal.withInitial { Calendar.getInstance(UTC_TZ) }
    private val mediumFmtThreadLocal = ThreadLocal<Pair<Locale, SimpleDateFormat>>()
    private val isoFmtThreadLocal = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }
    private val axisFmtYearThreadLocal = ThreadLocal<Pair<Locale, SimpleDateFormat>>()
    private val axisFmtNoYearThreadLocal = ThreadLocal<Pair<Locale, SimpleDateFormat>>()

    private fun localMediumFormat(): SimpleDateFormat {
        val locale = Locale.getDefault()
        val cached = mediumFmtThreadLocal.get()
        if (cached != null && cached.first == locale) return cached.second
        return SimpleDateFormat("MMM d, yyyy", locale).also {
            mediumFmtThreadLocal.set(locale to it)
        }
    }

    private fun localAxisFormat(includeYear: Boolean): SimpleDateFormat {
        val locale = Locale.getDefault()
        val holder = if (includeYear) axisFmtYearThreadLocal else axisFmtNoYearThreadLocal
        val cached = holder.get()
        if (cached != null && cached.first == locale) return cached.second
        val pattern = if (includeYear) "d MMM ''yy" else "d MMM"
        return SimpleDateFormat(pattern, locale).also {
            holder.set(locale to it)
        }
    }

    fun extractDateFromJson(root: JSONObject): Long? {
        val epochKeys = listOf(
            "testDateEpochMs", "test_date_epoch_ms",
            "examDateEpochMs", "exam_date_epoch_ms",
            "dateEpochMs", "date_epoch_ms",
            "testDateMillis", "test_date_millis",
            "conductedDateEpochMs", "heldDateEpochMs"
        )
        for (ek in epochKeys) {
            val epoch = root.optLong(ek, 0L)
            if (epoch > 946_684_800_000L) { // > year 2000
                return normalizeEpochToLocalNoon(epoch)
            } else if (epoch in 946_684_800L..4_102_444_800L) {
                return normalizeEpochToLocalNoon(epoch * 1000L)
            }
        }

        val directKeys = listOf(
            "testDate", "test_date",
            "testDateIso", "test_date_iso",
            "testDateFormatted", "test_date_formatted",
            "examDate", "exam_date",
            "paperDate", "paper_date",
            "conductedOn", "conducted_on",
            "conductedDate", "conducted_date",
            "heldOn", "held_on",
            "heldDate", "held_date",
            "testDay", "test_day",
            "examDay", "exam_day",
            "testHeldOn", "test_held_on",
            "examHeldOn", "exam_held_on",
            "examConductedOn", "exam_conducted_on",
            "dateOfExam", "date_of_exam",
            "dateOfTest", "date_of_test",
            "date", "dated"
        )
        for (key in directKeys) {
            if (!root.has(key) || root.isNull(key)) continue
            val numeric = root.optLong(key, -1L)
            if (numeric > 946_684_800_000L) {
                return normalizeEpochToLocalNoon(numeric)
            } else if (numeric in 946_684_800L..4_102_444_800L) {
                return normalizeEpochToLocalNoon(numeric * 1000L)
            }
            val strVal = root.optString(key)
            parseDateToEpochMillis(strVal)?.let { return it }
        }

        val nestedContainers = listOf(
            "metadata", "meta", "examInfo", "exam_info",
            "header", "paperDetails", "paper_details",
            "info", "testDetails", "test_details",
            "examData", "exam_data"
        )
        for (containerKey in nestedContainers) {
            val nested = root.optJSONObject(containerKey) ?: continue
            extractDateFromJson(nested)?.let { return it }
        }

        return extractBestDateMillis(
            root.optString("title"),
            root.optString("testTitle"),
            root.optString("testName"),
            root.optString("paperName"),
            root.optString("examName"),
            root.optString("name"),
            root.optString("filename"),
            root.optString("fileName"),
            root.optString("summaryInsight"),
            root.optString("summary"),
            root.optString("overview"),
            root.optString("description")
        )
    }

    fun extractBestDateMillis(vararg candidates: String?): Long? {
        for (candidate in candidates) {
            if (candidate.isNullOrBlank()) continue
            parseDateToEpochMillis(candidate)?.let { return it }
        }
        return null
    }

    fun parseDateToEpochMillis(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null

        var digitCount = 0
        var hasDateSeparator = false
        var hasAsciiLetter = false
        for (i in 0 until text.length) {
            val ch = text[i]
            when {
                ch in '0'..'9' -> digitCount++
                ch == '-' || ch == '/' || ch == '.' -> hasDateSeparator = true
                ch in 'a'..'z' || ch in 'A'..'Z' -> hasAsciiLetter = true
            }
        }
        if (digitCount == 0) return null

        if (hasDateSeparator) {
            ISO_DATE_REGEX.find(text)?.let { match ->
                val y = match.groupValues[1].toIntOrNull()
                val m = match.groupValues[2].toIntOrNull()
                val d = match.groupValues[3].toIntOrNull()
                buildValidatedMillis(y, m, d)?.let { return it }
            }
        }

        if (hasAsciiLetter) {
            DM_NAMED_REGEX.find(text)?.let { match ->
                val d = match.groupValues[1].toIntOrNull()
                val m = MONTH_MAP[match.groupValues[2].lowercase(Locale.US)]
                val y = normalizeYear(match.groupValues[3].toIntOrNull())
                buildValidatedMillis(y, m, d)?.let { return it }
            }

            MD_NAMED_REGEX.find(text)?.let { match ->
                val m = MONTH_MAP[match.groupValues[1].lowercase(Locale.US)]
                val d = match.groupValues[2].toIntOrNull()
                val y = normalizeYear(match.groupValues[3].toIntOrNull())
                buildValidatedMillis(y, m, d)?.let { return it }
            }
        }

        if (hasDateSeparator) {
            DMY_DATE_REGEX.find(text)?.let { match ->
                val first = match.groupValues[1].toIntOrNull() ?: return@let
                val second = match.groupValues[2].toIntOrNull() ?: return@let
                val y = match.groupValues[3].toIntOrNull()
                // Prefer DD/MM/YYYY (standard exam paper convention), fallback to MM/DD/YYYY if second > 12
                val (day, month) = if (second > 12 && first in 1..12) {
                    second to first
                } else {
                    first to second
                }
                buildValidatedMillis(y, month, day)?.let { return it }
            }

            if (hasAsciiLetter) {
                DMY_SHORT_YEAR_PREFIX_REGEX.find(text)?.let { match ->
                    val first = match.groupValues[1].toIntOrNull() ?: return@let
                    val second = match.groupValues[2].toIntOrNull() ?: return@let
                    val y = normalizeYear(match.groupValues[3].toIntOrNull())
                    val (day, month) = if (second > 12 && first in 1..12) {
                        second to first
                    } else {
                        first to second
                    }
                    buildValidatedMillis(y, month, day)?.let { return it }
                }
            } else {
                DMY_SHORT_YEAR_GENERAL_REGEX.find(text)?.let { match ->
                    val yRaw = match.groupValues[3].toIntOrNull()
                    if (yRaw != null && yRaw in 15..35) { // 2015 to 2035
                        val y = 2000 + yRaw
                        val first = match.groupValues[1].toIntOrNull() ?: return@let
                        val second = match.groupValues[2].toIntOrNull() ?: return@let
                        val (day, month) = if (second > 12 && first in 1..12) {
                            second to first
                        } else {
                            first to second
                        }
                        buildValidatedMillis(y, month, day)?.let { return it }
                    }
                }
            }
        }

        if (digitCount >= 8) {
            COMPACT_YMD_REGEX.find(text)?.let { match ->
                val y = match.groupValues[1].toIntOrNull()
                val m = match.groupValues[2].toIntOrNull()
                val d = match.groupValues[3].toIntOrNull()
                buildValidatedMillis(y, m, d)?.let { return it }
            }
        }

        return null
    }

    private fun normalizeYear(year: Int?): Int? {
        if (year == null) return null
        return if (year in 0..99) 2000 + year else year
    }

    private fun buildValidatedMillis(year: Int?, month: Int?, day: Int?): Long? {
        if (year == null || month == null || day == null) return null
        if (year !in 1990..2100 || month !in 1..12 || day !in 1..31) return null
        val cal = localCalThreadLocal.get() ?: Calendar.getInstance()
        return try {
            cal.isLenient = false
            cal.clear()
            cal.set(year, month - 1, day, 12, 0, 0)
            cal.timeInMillis
        } catch (_: IllegalArgumentException) {
            null
        } finally {
            cal.isLenient = true
        }
    }

    fun normalizeEpochToLocalNoon(epochMs: Long): Long {
        val cal = localCalThreadLocal.get() ?: Calendar.getInstance()
        cal.isLenient = true
        cal.timeInMillis = epochMs
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH)
        val d = cal.get(Calendar.DAY_OF_MONTH)
        cal.clear()
        cal.set(y, m, d, 12, 0, 0)
        return cal.timeInMillis
    }

    fun utcPickerMillisToLocalNoon(utcMillis: Long): Long {
        val utcCal = utcCalThreadLocal.get() ?: Calendar.getInstance(UTC_TZ)
        utcCal.timeInMillis = utcMillis
        val y = utcCal.get(Calendar.YEAR)
        val m = utcCal.get(Calendar.MONTH)
        val d = utcCal.get(Calendar.DAY_OF_MONTH)

        val localCal = localCalThreadLocal.get() ?: Calendar.getInstance()
        localCal.isLenient = true
        localCal.clear()
        localCal.set(y, m, d, 12, 0, 0)
        return localCal.timeInMillis
    }

    fun localMillisToUtcPickerMillis(localMillis: Long): Long {
        val localCal = localCalThreadLocal.get() ?: Calendar.getInstance()
        localCal.isLenient = true
        localCal.timeInMillis = localMillis
        val y = localCal.get(Calendar.YEAR)
        val m = localCal.get(Calendar.MONTH)
        val d = localCal.get(Calendar.DAY_OF_MONTH)

        val utcCal = utcCalThreadLocal.get() ?: Calendar.getInstance(UTC_TZ)
        utcCal.clear()
        utcCal.set(y, m, d, 0, 0, 0)
        return utcCal.timeInMillis
    }

    fun formatMediumDate(millis: Long): String {
        return localMediumFormat().format(Date(millis))
    }

    fun formatIsoDate(millis: Long): String {
        val fmt = isoFmtThreadLocal.get() ?: SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return fmt.format(Date(millis))
    }

    fun formatGraphAxisDate(millis: Long, includeYear: Boolean): String {
        return localAxisFormat(includeYear).format(Date(millis))
    }

    fun yearOf(millis: Long): Int {
        val cal = localCalThreadLocal.get() ?: Calendar.getInstance()
        cal.timeInMillis = millis
        return cal.get(Calendar.YEAR)
    }
}
