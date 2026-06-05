package com.dailynews

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Checks the three LLM provider endpoints used by [askLlm].
 *
 * Two layers:
 *
 *  1. MAPPING tests  — always run. No network, no keys. Confirm endpoint() / defaultModel()
 *                      still point at the expected URLs and model ids.
 *
 *  2. LIVE tests     — actually hit the real APIs through the app's own askLlm() code, so they
 *                      verify the URL, headers, request body, model id AND response parsing all
 *                      work end to end. Each live test runs ONLY if its API key is present in the
 *                      environment; otherwise it is SKIPPED (reported as "assumption failed",
 *                      never as a failure). They make a tiny real request, so they cost a few
 *                      tokens against your account.
 *
 * Provide the key(s) for whichever providers you want to check, then run the test:
 *
 *     export ANTHROPIC_API_KEY=sk-ant-...     # provider "claude"
 *     export OPENAI_API_KEY=sk-...            # provider "openai" (ChatGPT)
 *     export GITHUB_MODELS_TOKEN=ghp_...      # provider "copilot" (GitHub Models)
 *
 *     export JAVA_HOME="$(ls -d ~/.local/android/jdk-17* | head -1)"
 *     export ANDROID_SDK_ROOT="$HOME/.local/android/sdk"
 *     ./gradlew testDebugUnitTest --tests com.dailynews.EndpointLiveTest -i
 *
 * Runs on this machine's JVM (which has internet) — no emulator needed. The `-i` flag surfaces
 * the println lines and the "skipped" reasons.
 */
class EndpointLiveTest {

    // ---- layer 1: mapping (no network, no keys) ----

    @Test
    fun endpoints_are_the_expected_urls() {
        assertEquals("https://api.anthropic.com/v1/messages", endpoint("claude"))
        assertEquals("https://api.openai.com/v1/chat/completions", endpoint("openai"))
        assertEquals("https://models.github.ai/inference/chat/completions", endpoint("copilot"))
    }

    @Test
    fun default_models_are_set() {
        assertEquals("claude-sonnet-4-6", defaultModel("claude"))
        assertEquals("gpt-4o-mini", defaultModel("openai"))
        assertEquals("openai/gpt-4o-mini", defaultModel("copilot"))
    }

    // ---- layer 2: live (need keys) ----

    private fun checkLive(provider: String, key: String?) {
        assumeTrue(
            "No API key in environment for provider \"$provider\" — skipping live check.",
            !key.isNullOrBlank(),
        )
        val settings = SettingsData(provider = provider, apiKey = key!!)
        val reply = askLlm(settings, "Reply with exactly the two characters: OK")
        println("[$provider] ${endpoint(provider)} -> \"${reply.trim().take(80)}\"")
        assertTrue("Empty response from $provider endpoint", reply.isNotBlank())
    }

    @Test
    fun claude_endpoint_responds() =
        checkLive("claude", System.getenv("ANTHROPIC_API_KEY"))

    @Test
    fun openai_endpoint_responds() =
        checkLive("openai", System.getenv("OPENAI_API_KEY"))

    @Test
    fun copilot_endpoint_responds() =
        checkLive("copilot", System.getenv("GITHUB_MODELS_TOKEN"))
}
