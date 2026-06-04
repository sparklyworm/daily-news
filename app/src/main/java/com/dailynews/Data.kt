package com.dailynews

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore("settings")

private object Keys {
    val LINKS = stringPreferencesKey("links")
    val PROVIDER = stringPreferencesKey("provider")
    val API_KEY = stringPreferencesKey("api_key")
    val MODEL = stringPreferencesKey("model")
    val PROMPT = stringPreferencesKey("prompt")
    val HOUR = intPreferencesKey("hour")
    val MINUTE = intPreferencesKey("minute")
    val HEADLINES = stringPreferencesKey("headlines")
}

const val DEFAULT_PROMPT =
    "Here are today's news headlines:\n\n{headlines}\n\n" +
        "Pick the 5 most important stories and write a concise one-sentence summary of each. " +
        "Return exactly 5 summaries, one per line, with no numbering, bullets, labels, or extra text."

data class SettingsData(
    val links: List<String> = emptyList(),
    val provider: String = "claude",
    val apiKey: String = "",
    val model: String = "",
    val prompt: String = DEFAULT_PROMPT,
    val hour: Int = 7,
    val minute: Int = 0,
)

private fun String.toLines() = lines().map { it.trim() }.filter { it.isNotEmpty() }

private fun Preferences.toSettings() = SettingsData(
    links = this[Keys.LINKS]?.toLines() ?: emptyList(),
    provider = this[Keys.PROVIDER] ?: "claude",
    apiKey = this[Keys.API_KEY] ?: "",
    model = this[Keys.MODEL] ?: "",
    prompt = this[Keys.PROMPT] ?: DEFAULT_PROMPT,
    hour = this[Keys.HOUR] ?: 7,
    minute = this[Keys.MINUTE] ?: 0,
)

suspend fun Context.loadSettings(): SettingsData = dataStore.data.first().toSettings()

suspend fun Context.saveSettings(s: SettingsData) {
    dataStore.edit { p ->
        p[Keys.LINKS] = s.links.joinToString("\n")
        p[Keys.PROVIDER] = s.provider
        p[Keys.API_KEY] = s.apiKey
        p[Keys.MODEL] = s.model
        p[Keys.PROMPT] = s.prompt
        p[Keys.HOUR] = s.hour
        p[Keys.MINUTE] = s.minute
    }
}

suspend fun Context.saveHeadlines(items: List<String>) {
    dataStore.edit { it[Keys.HEADLINES] = items.joinToString("\n") }
}

fun Context.headlinesFlow() = dataStore.data.map { it[Keys.HEADLINES]?.toLines() ?: emptyList() }
