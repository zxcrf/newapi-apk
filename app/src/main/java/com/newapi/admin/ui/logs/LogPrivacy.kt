package com.newapi.admin.ui.logs

import android.content.Context
import com.newapi.admin.data.AppJson
import com.newapi.admin.data.model.LogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Stands in for everything the log page hides. */
const val MASK = "••••"

/**
 * Whether the log page hides who and where: users, tokens, groups, channel names, IPs and the total spending.
 * Remembered on the device, so restarting the app in front of others does not reveal the names again.
 */
class LogPrivacy(context: Context) {
    private val prefs = context.getSharedPreferences("newapi_logs", Context.MODE_PRIVATE)
    private val _hidden = MutableStateFlow(prefs.getBoolean(KEY, false))
    val hidden: StateFlow<Boolean> = _hidden

    fun toggle() {
        _hidden.value = !_hidden.value
        prefs.edit().putBoolean(KEY, _hidden.value).apply()
    }

    private companion object { const val KEY = "hide_sensitive" }
}

/**
 * The row as it may be shown while names are hidden. Channel ids stay, so problems can still be told apart by channel.
 * Names that the free text repeats are masked there too.
 */
fun LogEntry.masked(): LogEntry {
    fun mask(value: String) = if (value.isBlank()) value else MASK
    val names = (listOf(username, token_name, group, channel_name.orEmpty(), ip) + namesIn(other))
        .filter { it.length > 1 }.distinct().sortedByDescending { it.length }
    return copy(
        username = mask(username),
        user_id = 0,
        token_name = mask(token_name),
        token_id = 0,
        group = mask(group),
        channel_name = mask(channel_name.orEmpty()),
        ip = mask(ip),
        content = names.fold(content) { text, name -> text.replace(name, MASK) },
    )
}

/** Names of users, tokens, channels and the like that an event carries in its `other` JSON, at any depth. */
private fun namesIn(other: String): List<String> {
    val out = mutableListOf<String>()
    fun walk(key: String, value: JsonElement) {
        when (value) {
            is JsonObject -> value.forEach { (k, v) -> walk(k, v) }
            is JsonArray -> value.forEach { walk(key, it) }
            is JsonPrimitive -> if (value.isString && (key.endsWith("name") || key.endsWith("group")) && "model" !in key) out += value.content
        }
    }
    runCatching { AppJson.parseToJsonElement(other) }.getOrNull()?.let { walk("", it) }
    return out
}

/** How long the first token took: up to 10 s is fine, up to 30 s is slow, beyond that is bad. */
enum class FirstTokenPace {
    UNKNOWN, FINE, SLOW, BAD;

    companion object {
        fun of(seconds: Double): FirstTokenPace = when {
            seconds <= 0 -> UNKNOWN
            seconds <= 10 -> FINE
            seconds <= 30 -> SLOW
            else -> BAD
        }
    }
}
