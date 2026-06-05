package com.dailynews

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

// ---- LLM gateway (Claude / ChatGPT / Copilot) ----

internal fun defaultModel(provider: String) = when (provider) {
    "openai" -> "gpt-4o-mini"
    "copilot" -> "openai/gpt-4o-mini"
    else -> "claude-sonnet-4-6"
}

internal fun endpoint(provider: String) = when (provider) {
    "openai" -> "https://api.openai.com/v1/chat/completions"
    "copilot" -> "https://models.github.ai/inference/chat/completions"
    else -> "https://api.anthropic.com/v1/messages"
}

private val http = OkHttpClient.Builder().callTimeout(60, TimeUnit.SECONDS).build()
private val JSON_TYPE = "application/json".toMediaType()

internal fun askLlm(s: SettingsData, prompt: String): String {
    val model = s.model.ifBlank { defaultModel(s.provider) }
    val message = JSONArray().put(JSONObject().put("role", "user").put("content", prompt))
    val request = if (s.provider == "claude") {
        val body = JSONObject().put("model", model).put("max_tokens", 1024).put("messages", message)
        Request.Builder().url(endpoint(s.provider))
            .addHeader("x-api-key", s.apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .post(body.toString().toRequestBody(JSON_TYPE))
            .build()
    } else {
        val body = JSONObject().put("model", model).put("messages", message)
        Request.Builder().url(endpoint(s.provider))
            .addHeader("Authorization", "Bearer ${s.apiKey}")
            .post(body.toString().toRequestBody(JSON_TYPE))
            .build()
    }
    http.newCall(request).execute().use { resp ->
        val text = resp.body?.string().orEmpty()
        check(resp.isSuccessful) { "LLM error ${resp.code}: $text" }
        val json = JSONObject(text)
        return if (s.provider == "claude") {
            json.getJSONArray("content").getJSONObject(0).getString("text")
        } else {
            json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        }
    }
}

// ---- headline scraping ----

private fun scrape(url: String): List<String> = try {
    Jsoup.connect(url).userAgent("Mozilla/5.0").timeout(15000).get()
        .select("h1, h2, h3").map { it.text().trim() }
        .filter { it.length in 25..160 }
        .distinct().take(15)
} catch (e: Exception) {
    emptyList()
}

// ---- orchestration: scrape -> LLM -> cache top 5 ----

suspend fun refreshHeadlines(context: Context): Unit = withContext(Dispatchers.IO) {
    val s = context.loadSettings()
    if (s.links.isEmpty() || s.apiKey.isBlank()) return@withContext
    val headlines = s.links.flatMap { scrape(it) }.distinct().take(80)
    if (headlines.isEmpty()) return@withContext
    val output = askLlm(s, s.prompt.replace("{headlines}", headlines.joinToString("\n")))
    val top5 = output.lines()
        .map { it.replace(Regex("^[\\s\\-*\\d.)]+"), "").trim() }
        .filter { it.isNotEmpty() }
        .take(5)
    context.saveHeadlines(top5)
}

// ---- daily background job ----

class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        refreshHeadlines(applicationContext)
        Result.success()
    } catch (e: Exception) {
        Result.retry()
    }
}

private val netConstraints = Constraints.Builder()
    .setRequiredNetworkType(NetworkType.CONNECTED)
    .build()

fun scheduleDaily(context: Context, hour: Int, minute: Int) {
    val now = LocalDateTime.now()
    var next = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
    if (!next.isAfter(now)) next = next.plusDays(1)
    val request = PeriodicWorkRequestBuilder<DailyWorker>(1, TimeUnit.DAYS)
        .setInitialDelay(Duration.between(now, next).toMillis(), TimeUnit.MILLISECONDS)
        .setConstraints(netConstraints)
        .build()
    WorkManager.getInstance(context)
        .enqueueUniquePeriodicWork("daily-news", ExistingPeriodicWorkPolicy.UPDATE, request)
}

fun refreshNow(context: Context) {
    WorkManager.getInstance(context).enqueue(
        OneTimeWorkRequestBuilder<DailyWorker>().setConstraints(netConstraints).build()
    )
}
