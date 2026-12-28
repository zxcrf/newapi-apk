package com.newapi.admin.data

import com.newapi.admin.data.model.SystemStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Display helpers shared by every screen. Quota is stored in "tokens" where `quota_per_unit` tokens = 1 USD. */
object Format {
    @Volatile var quotaPerUnit: Double = 500000.0
    @Volatile var displayInCurrency: Boolean = true
    @Volatile var quotaDisplayType: String = "USD"
    @Volatile var usdExchangeRate: Double = 7.0
    @Volatile var customCurrencySymbol: String = ""
    @Volatile var customCurrencyExchangeRate: Double = 1.0

    fun applyStatus(status: SystemStatus) {
        if (status.quota_per_unit > 0) quotaPerUnit = status.quota_per_unit
        displayInCurrency = status.display_in_currency
        quotaDisplayType = status.quota_display_type.ifBlank { "USD" }
        if (status.usd_exchange_rate > 0) usdExchangeRate = status.usd_exchange_rate
        customCurrencySymbol = status.custom_currency_symbol
        if (status.custom_currency_exchange_rate > 0) customCurrencyExchangeRate = status.custom_currency_exchange_rate
    }

    fun quotaToUsd(quota: Long): Double = quota / quotaPerUnit
    fun usdToQuota(usd: Double): Long = (usd * quotaPerUnit).toLong()

    private fun symbol(): String = when (quotaDisplayType.uppercase()) {
        "CNY" -> "¥"
        "CUSTOM" -> customCurrencySymbol.ifBlank { "¤" }
        else -> "$"
    }

    private fun rate(): Double = when (quotaDisplayType.uppercase()) {
        "CNY" -> usdExchangeRate
        "CUSTOM" -> customCurrencyExchangeRate
        else -> 1.0
    }

    /** Formats a raw quota value using the site's configured display currency (or tokens). */
    fun quota(quota: Long, digits: Int = 2): String {
        if (!displayInCurrency) return "${number(quota)} tokens"
        val usd = quotaToUsd(quota) * rate()
        return symbol() + money(usd, digits)
    }

    /** Formats a USD amount (e.g. a channel balance). */
    fun usd(value: Double, digits: Int = 2): String = "$" + money(value, digits)

    /** Supplier credits in USD, always to the cent; [signed] marks differences. */
    fun credit(value: Double?, signed: Boolean = false): String {
        if (value == null) return "—"
        val digits = String.format(Locale.US, if (abs(value) >= 10_000) "%,.0f" else "%.2f", abs(value))
        val sign = when {
            digits == "0.00" -> ""
            value < 0 -> "-"
            signed -> "+"
            else -> ""
        }
        return "$sign$$digits"
    }

    /** A length of time in its largest fitting unit, e.g. "14 小时". */
    fun span(seconds: Long): String = when {
        seconds < 3600 -> "${seconds / 60} 分钟"
        seconds <= 48 * 3600 -> "${seconds / 3600} 小时"
        else -> "${seconds / 86400} 天"
    }

    fun money(v: Double, digits: Int = 2): String {
        val a = abs(v)
        return when {
            a == 0.0 -> "0"
            a < 0.01 -> String.format(Locale.US, "%.4f", v)
            a < 1 -> String.format(Locale.US, "%.${maxOf(digits, 3)}f", v)
            a >= 1_000_000 -> String.format(Locale.US, "%.2fM", v / 1_000_000)
            a >= 10_000 -> String.format(Locale.US, "%,.0f", v)
            else -> String.format(Locale.US, "%.${digits}f", v)
        }
    }

    fun number(n: Long): String = when {
        abs(n) >= 1_000_000_000 -> String.format(Locale.US, "%.2fB", n / 1_000_000_000.0)
        abs(n) >= 1_000_000 -> String.format(Locale.US, "%.2fM", n / 1_000_000.0)
        abs(n) >= 10_000 -> String.format(Locale.US, "%.1fK", n / 1_000.0)
        else -> n.toString()
    }

    fun percent(part: Long, total: Long): String = if (total <= 0) "0%" else String.format(Locale.US, "%.1f%%", part * 100.0 / total)

    private val dateTime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    private val dateShort = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private val dateOnly = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    private val minutes = SimpleDateFormat("HH:mm", Locale.getDefault())

    fun time(epochSeconds: Long): String = if (epochSeconds <= 0) "—" else dateTime.format(Date(epochSeconds * 1000))
    fun timeShort(epochSeconds: Long): String = if (epochSeconds <= 0) "—" else dateShort.format(Date(epochSeconds * 1000))

    /** Clock time with seconds for today, date and time for anything older. */
    fun logTime(epochSeconds: Long): String = when {
        epochSeconds <= 0 -> "—"
        date(epochSeconds) == dateOnly.format(Date()) -> clock.format(Date(epochSeconds * 1000))
        else -> timeShort(epochSeconds)
    }

    /** Hour and minute of a moment that is known to be close to now. */
    fun hourMinute(epochSeconds: Long): String = if (epochSeconds <= 0) "—" else minutes.format(Date(epochSeconds * 1000))

    fun date(epochSeconds: Long): String = if (epochSeconds <= 0) "—" else dateOnly.format(Date(epochSeconds * 1000))

    fun relative(epochSeconds: Long): String {
        if (epochSeconds <= 0) return "从未"
        val diff = System.currentTimeMillis() / 1000 - epochSeconds
        return when {
            diff < 60 -> "刚刚"
            diff < 3600 -> "${diff / 60} 分钟前"
            diff < 86400 -> "${diff / 3600} 小时前"
            diff < 86400 * 30 -> "${diff / 86400} 天前"
            else -> date(epochSeconds)
        }
    }

    fun duration(seconds: Long): String = when {
        seconds <= 0 -> "-"
        seconds < 60 -> "${seconds}s"
        seconds < 3600 -> "${seconds / 60}m${seconds % 60}s"
        else -> "${seconds / 3600}h${(seconds % 3600) / 60}m"
    }

    fun millis(ms: Long): String = when {
        ms <= 0 -> "-"
        ms < 1000 -> "${ms}ms"
        else -> String.format(Locale.US, "%.2fs", ms / 1000.0)
    }
}
