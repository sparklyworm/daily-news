# Daily News — Progress Summary

_Last updated: 2026-06-04_

A minimalist Android app that, once a day at a chosen time, scrapes headlines from
user-specified news sites, sends them to an LLM (Claude / ChatGPT / Copilot) with a fixed
prompt, and shows the **top 5 summarised headlines of the day**.

---

## Status at a glance

| Area | State |
|------|-------|
| HTML UI mockup | ✅ Done |
| Android app — UI (Home + Settings) | ✅ Done, verified on emulator |
| Android app — backend (scrape → LLM → cache → daily job) | ✅ Implemented, ⚠️ not yet end-to-end tested with a real API key |
| Build toolchain (this machine) | ✅ Installed & working |
| Debug APK build | ✅ `BUILD SUCCESSFUL` |
| Fonts (PT Serif / PT Sans) | ✅ Bundled & rendering correctly |
| Git commit | ⬜ Pending |

---

## What was done

### 1. Frontend mockup
- `mockup/index.html` — self-contained phone-UI mockup (open in a browser, or
  `cd mockup && python3 -m http.server 8765`).
- Warm-white background, **PT Serif** + **PT Sans** (paired ParaType superfamily).
- Iterated per feedback: removed the phone status bar; swapped positions so
  "HEADLINES OF THE DAY" is the small gold sans-serif eyebrow and the **date** is the
  large serif hero.

### 2. Native Android app (Kotlin + Jetpack Compose)
Single-module app, ~500 lines of Kotlin. Key files:

```
app/src/main/java/com/dailynews/
  MainActivity.kt   UI: theme, bundled fonts, Home screen + Settings screen
  Data.kt           Settings + cached headlines (DataStore Preferences)
  News.kt           Jsoup scraping + LLM gateway + daily WorkManager job
app/src/main/res/font/   PT Serif + PT Sans .ttf (OFL, bundled)
```

- **Home screen** — pixel-faithful to the mockup: gold eyebrow, serif date hero
  (auto-updating), settings gear, and the 5 summaries with gold serif numerals + hairline
  dividers. Empty-state copy until the first update runs.
- **Settings screen** — news links (one per line), AI-provider chips
  (Claude / ChatGPT / Copilot), API key (masked), optional model override, daily update
  time picker, and the editable prompt with a `{headlines}` placeholder. "Save & update now"
  persists, schedules the daily job, and triggers an immediate run.
- **Scraping** — `Jsoup` pulls `<h1>/<h2>/<h3>` text from each link (generic heuristic).
- **LLM gateway** —
  | Provider | Endpoint | Default model |
  |----------|----------|---------------|
  | Claude | `api.anthropic.com/v1/messages` | `claude-sonnet-4-6` |
  | ChatGPT | `api.openai.com/v1/chat/completions` | `gpt-4o-mini` |
  | Copilot | `models.github.ai/inference/chat/completions` (GitHub Models, OpenAI-compatible) | `openai/gpt-4o-mini` |
- **Daily job** — `WorkManager` periodic (1 day) with an initial delay to the chosen time;
  result cached in DataStore for instant display.
- **Tech**: AGP 8.6.1, Kotlin 2.0.21, Compose BOM 2024.10.01, `minSdk 26`, `target/compileSdk 35`.

### 3. Build toolchain (installed on this machine, no sudo, under `~/.local/android`)
- Portable **JDK 17** (Temurin 17.0.19)
- **Android SDK 35** — cmdline-tools, platform `android-35`, build-tools `35.0.0`, platform-tools
- **Gradle wrapper** pinned to 8.9 (`./gradlew` works)
- **Emulator** + `android-35;google_apis;x86_64` system image, plus the system libs it needs
  (`libpulse0`, `libnss3`, `libnspr4`, `libice6`, `libsm6`, `libxkbfile1`) and KVM access.

### 4. Verification on emulator (Pixel 6, Android 15)
Built, installed, and screenshotted three states — all match the mockup:
- Home (empty state), Settings, and a populated 5-headline list.
- **Font fix**: the original Compose *downloadable* Google Fonts reported `SUCCESS` but
  rendered the Roboto fallback — the async fetch exceeds Compose's font-load timeout on a
  cold first launch. Switched to **bundled OFL TTFs**, which load synchronously and offline.
- Tinted the selected provider chip from Material's default lavender to the warm palette.

---

## How to build & run (this machine)

```bash
cd /home/ht5/dev/project/daily-news
export JAVA_HOME="$(ls -d ~/.local/android/jdk-17* | head -1)"
export ANDROID_SDK_ROOT="$HOME/.local/android/sdk"
./gradlew assembleDebug                 # -> app/build/outputs/apk/debug/app-debug.apk
```
Emulator (headless): `~/.local/android/sdk/emulator/emulator -avd dailynews -no-window -gpu swiftshader_indirect`
then `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

---

## Next steps

**Functional (highest value first)**
- [ ] **Real end-to-end test** — enter a live news URL + a valid API key in Settings →
      "Save & update now" → confirm scrape → LLM call → 5 summaries populate. (Blocked only
      on having an API key.)
- [ ] **In-app feedback states** — loading spinner while refreshing, and a clear error
      message when scraping or the LLM call fails (currently failures are silent; the worker
      just retries).
- [ ] **Scraping robustness** — `<h1>/<h2>/<h3>` is broad; consider per-site selectors or
      RSS detection for cleaner headlines, and de-duplication tuning.

**Hardening / polish**
- [ ] **Secure the API key** — currently plain DataStore; move to EncryptedSharedPreferences
      or an encrypted DataStore.
- [ ] **Scheduling precision** — WorkManager isn't exact; it may drift by minutes and is
      subject to Doze. If exact timing matters, use `AlarmManager` exact alarms.
- [ ] **Launcher icon** — replace the placeholder vector with a proper adaptive icon.
- [ ] **Release build** — signing config + `assembleRelease`; decide on R8/minify.
- [ ] **Tests** — unit-test the headline parsing/`{headlines}` substitution and the 5-line
      LLM-output cleanup.

**Repo**
- [ ] Commit the work (mockup + Android app). `local.properties`, `build/`, and IDE files are
      already git-ignored. The Gradle wrapper jar and the bundled `.ttf`s should be committed.

---

## Assumptions & notes
- **"Copilot"** maps to **GitHub Models** (OpenAI-compatible, uses a GitHub token), since
  consumer Copilot has no simple public chat API. Change `endpoint()` in `News.kt` if you
  meant Azure OpenAI or similar.
- The fixed prompt lives in `DEFAULT_PROMPT` (`Data.kt`) and is editable in Settings.
- Emulator and mockup web server from the verification session were shut down.
