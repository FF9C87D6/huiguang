package com.huiguang.mindmap.util

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * N21 (本地使用数据): the days the app was opened, keyed by the **local** date
 * `yyyy-MM-dd`. Only "did it open that day" is stored —— no counts, no duration
 * (2026-12-09 01:31 拍板). Persisted as `usage.json` in the app-private files.
 */
@Serializable
data class UsageData(val days: Set<String> = emptySet())

/** One calendar month, enough for the heatmap header and its cell count. */
data class MonthInfo(val year: Int, val month: Int, val dayCount: Int)

object UsageStats {
    private const val FILE = "usage.json"
    private val json = Json { ignoreUnknownKeys = true }

    /** The recorded days (empty for a fresh install / unreadable file). */
    fun load(): UsageData {
        val text = AppPlatform.current.readText(FILE) ?: return UsageData()
        return runCatching { json.decodeFromString(UsageData.serializer(), text) }
            .getOrDefault(UsageData())
    }

    /**
     * Marks today (local date) as opened. First open of a day wins; reopening the
     * same day is a no-op so the day count never double-counts. Returns the updated
     * data (the UI can ignore the return value).
     */
    fun recordToday(): UsageData {
        val data = load()
        val today = dayKey(System.currentTimeMillis())
        if (today in data.days) return data
        val next = data.copy(days = data.days + today)
        AppPlatform.current.writeText(FILE, json.encodeToString(next))
        return next
    }

    /** Local `yyyy-MM-dd` for an epoch-millis instant. */
    fun dayKey(epochMillis: Long): String {
        val d = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate()
        return dayKey(d.year, d.monthValue, d.dayOfMonth)
    }

    /** `yyyy-MM-dd` from explicit parts (used by the heatmap). */
    fun dayKey(year: Int, month: Int, day: Int): String =
        LocalDate.of(year, month, day).toString()

    /** The calendar month of an epoch-millis instant, plus its day count. */
    fun monthInfo(epochMillis: Long): MonthInfo {
        val d = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate()
        return MonthInfo(d.year, d.monthValue, d.lengthOfMonth())
    }
}
