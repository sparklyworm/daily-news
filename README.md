# Daily News

A minimalist Android app that, once a day at a time you choose, scrapes the headlines
from your chosen news sites, sends them to an LLM (Claude, ChatGPT, or Copilot) with a
fixed prompt, and shows you the **top 5 summarised headlines of the day**.

## Project layout

```
mockup/                     Standalone HTML/CSS UI mockup (open in a browser)
app/                        The Android app (Kotlin + Jetpack Compose)
  src/main/java/com/dailynews/
    MainActivity.kt         UI: theme, fonts, Home screen + Settings screen
    Data.kt                 Settings + cached headlines (DataStore)
    News.kt                 Scraping + LLM gateway + daily WorkManager job
  src/main/res/             Theme, colours, launcher icon, bundled PT fonts
```

## The mockup

Open `mockup/index.html` directly in any browser, or serve it:

```bash
cd mockup && python3 -m http.server 8765   # then visit http://localhost:8765
```

## Building the Android app

Requires **JDK 17** and the **Android SDK** (API 35). Easiest path: open the project
folder in **Android Studio** (Koala or newer) and press Run. From the command line:

```bash
./gradlew assembleDebug        # build the APK
./gradlew installDebug         # build + install on a connected device/emulator
```

The app targets `minSdk 26` (Android 8.0+).

## How it works

1. **Settings** — you enter one or more news URLs (one per line), pick an AI provider,
   paste its API key, optionally override the model, and set the daily update time.
2. **Scraping** — `News.kt` fetches each URL with Jsoup and pulls headline text from
   `<h1>/<h2>/<h3>` tags (a generic heuristic that works across most news sites).
3. **LLM gateway** — the combined headline list is inserted into the prompt (at the
   `{headlines}` placeholder) and sent to the selected provider:
   | Provider | Endpoint | Default model |
   |----------|----------|---------------|
   | Claude   | `api.anthropic.com/v1/messages` | `claude-sonnet-4-6` |
   | ChatGPT  | `api.openai.com/v1/chat/completions` | `gpt-4o-mini` |
   | Copilot  | `models.github.ai/inference/chat/completions` (GitHub Models, OpenAI-compatible) | `openai/gpt-4o-mini` |
4. **Caching** — the 5 returned lines are stored in DataStore and shown instantly when
   you open the app. A `WorkManager` job re-runs this every day at your chosen time,
   and "Save & update now" triggers an immediate run.

### Fonts
The UI uses **PT Serif** and **PT Sans** bundled as OFL-licensed `.ttf` files in
`app/src/main/res/font/`. They're embedded in the APK, so the type renders correctly on
first launch, offline, on any device — no Google Play Services or network dependency.
(An earlier downloadable-fonts approach was dropped: the async fetch could exceed Compose's
font-load timeout on a cold first launch and silently fall back to the system font.)

## Notes / assumptions
- **Copilot**: GitHub's consumer Copilot has no simple public chat API, so "Copilot" is
  wired to **GitHub Models** (OpenAI-compatible, uses a GitHub token as the key). If your
  endpoint differs, switch to ChatGPT or adjust `endpoint()` in `News.kt`.
- The scraping heuristic favours breadth over precision; the LLM does the work of picking
  and summarising the 5 most important stories.
- API keys are stored locally in the app's private DataStore.
