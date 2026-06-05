# Architecture

Daily News is a single-screen Android app that, once a day, scrapes headlines from
user-supplied news URLs, asks an LLM to pick and summarize the five most important
stories, caches the result, and shows it on a newspaper-styled home screen. All
configuration (links, AI provider, API key, model, prompt, update time) lives in an
in-app Settings screen.

There is no backend. The phone does the scraping, calls the LLM provider's API
directly, and stores everything locally. The work runs on a daily background schedule
so the headlines are already waiting when the user opens the app.

## Tech stack

| Concern            | Choice                                            |
|--------------------|---------------------------------------------------|
| Language           | Kotlin                                            |
| UI                 | Jetbrains Compose + Material 3                    |
| Persistence        | Jetpack DataStore (Preferences)                   |
| Background work    | WorkManager (`PeriodicWorkRequest`)               |
| HTML scraping      | jsoup                                             |
| HTTP / LLM calls   | OkHttp + `org.json`                               |
| Min / target SDK   | 26 / 35                                            |

Dependencies are declared in `app/build.gradle.kts`.

## Source layout

All production code is three Kotlin files in one flat package, `com.dailynews`. The
package is split by *layer*, not by feature — each file owns one tier of the app:

```
app/src/main/java/com/dailynews/
├── MainActivity.kt   UI layer        — Compose screens, theme, fonts
├── Data.kt           persistence     — DataStore schema, settings + cached headlines
└── News.kt           domain/IO       — scraping, LLM gateway, orchestration, scheduling

app/src/main/
├── AndroidManifest.xml               — single activity, INTERNET + network-state perms
└── res/
    ├── font/                         — bundled PT Serif + PT Sans TTFs (OFL)
    ├── drawable/                     — launcher + settings-gear icons
    └── values/                       — colors, strings, themes

app/src/test/java/com/dailynews/
└── EndpointLiveTest.kt               — provider endpoint mapping + optional live checks
```

### `MainActivity.kt` — UI layer

The entire UI is Compose; there is one `Activity` and no fragments or navigation
library.

- **`MainActivity`** (`MainActivity.kt:77`) — the only Android entry point. `onCreate`
  just calls `setContent { App() }`.
- **`App()`** (`MainActivity.kt:85`) — installs the Material 3 `lightColorScheme` (a
  warm-paper palette that matches `mockup/index.html`) and does the screen switching.
  Navigation is a single `showSettings` boolean held in `remember`/`mutableStateOf` —
  no nav graph.
- **`HomeScreen`** (`MainActivity.kt:106`) — reads the cached headlines reactively via
  `context.headlinesFlow().collectAsState(...)` and renders the masthead (today's day +
  date) and the numbered list. When the cache is empty it shows an onboarding hint.
- **`SettingsScreen`** (`MainActivity.kt:171`) — a form bound to local Compose state.
  `LaunchedEffect(Unit)` loads current settings on entry; the **Save** button writes
  them back, reschedules the daily job, and kicks off an immediate refresh (see the
  flow below).
- Private helpers `FieldLabel`, `Field`, `ProviderChip` keep the form declarations
  terse. Theme constants (palette + the two `FontFamily` definitions) live at the top
  of the file.

The fonts are deliberately **bundled** as `res/font` TTFs rather than fetched via
downloadable Google Fonts, because the async fetch fails on first launch.

### `Data.kt` — persistence layer

Owns the on-device storage schema. One `DataStore<Preferences>` named `"settings"`
holds both the user config and the cached headlines.

- **`SettingsData`** (`Data.kt:31`) — the immutable settings model: `links`, `provider`,
  `apiKey`, `model`, `prompt`, `hour`, `minute`. Defaults bake in `provider = "claude"`,
  a 07:00 update time, and `DEFAULT_PROMPT`.
- **`DEFAULT_PROMPT`** (`Data.kt:26`) — the instruction sent to the LLM. It contains a
  `{headlines}` placeholder that the orchestrator substitutes at run time and asks for
  exactly five unadorned one-line summaries.
- **`Keys`** (`Data.kt:15`) — the typed preference keys, private to the file.
- Public extension functions on `Context` form the persistence API used by the rest of
  the app:
  - `loadSettings()` / `saveSettings()` — read/write the whole `SettingsData`.
  - `saveHeadlines()` — write the cached top-5.
  - `headlinesFlow()` — a `Flow<List<String>>` the UI observes for live updates.

Headlines and links are stored as newline-joined strings and split back with the
private `String.toLines()` helper (trim + drop blanks).

### `News.kt` — domain & I/O layer

The heart of the app: scraping, the multi-provider LLM gateway, the orchestration
pipeline, and the WorkManager scheduling. Grouped into four sections by comment banners.

**1. LLM gateway.** `askLlm()` (`News.kt:42`) is a single function that targets three
providers through two request shapes:
  - `endpoint(provider)` and `defaultModel(provider)` (`News.kt:27`/`33`) map the
    provider string (`"claude"`, `"openai"`, `"copilot"`) to its URL and fallback model.
  - Claude uses the Anthropic Messages API (`x-api-key` + `anthropic-version` headers,
    `max_tokens`); OpenAI and GitHub Copilot Models share the OpenAI `chat/completions`
    shape (`Authorization: Bearer`).
  - Response parsing branches the same way: Claude reads `content[0].text`; the others
    read `choices[0].message.content`.
  - A single shared `OkHttpClient` with a 60s call timeout is reused for every request.

**2. Scraping.** `scrape(url)` (`News.kt:73`) fetches a page with jsoup, pulls
`h1/h2/h3` text, keeps strings 25–160 chars long, de-dupes, and caps at 15 per site.
It swallows exceptions and returns an empty list so one bad URL can't break the run.

**3. Orchestration.** `refreshHeadlines(context)` (`News.kt:84`) is the core pipeline,
run on `Dispatchers.IO`:
  1. Load settings; bail early if there are no links or no API key.
  2. Scrape every link, flatten, de-dupe, cap at 80 headlines.
  3. Substitute them into the prompt and call `askLlm`.
  4. Strip any leading numbering/bullets the model added, take the first 5 lines, and
     `saveHeadlines()` — which the UI's flow picks up automatically.

**4. Scheduling.** `DailyWorker` (`News.kt:99`) is a `CoroutineWorker` that calls
`refreshHeadlines` and returns `Result.retry()` on failure.
  - `scheduleDaily(context, hour, minute)` (`News.kt:112`) computes the delay to the
    next occurrence of the chosen time and enqueues a unique daily `PeriodicWorkRequest`
    (`ExistingPeriodicWorkPolicy.UPDATE`), gated on a network-connected constraint.
  - `refreshNow(context)` (`News.kt:124`) enqueues a one-time `DailyWorker` for the
    "update now" action.

## Data flow

The app has two triggers — a daily timer and the user pressing **Save & update now** —
that converge on the same pipeline, and one reactive read path to the UI.

```
                 ┌─────────────── Settings screen (Save) ───────────────┐
                 │  saveSettings() → scheduleDaily() → refreshNow()      │
                 └───────────────────────────────────────────────────────┘
                                          │
  WorkManager daily timer ────────────────┤
                                          ▼
                                     DailyWorker
                                          │  (Dispatchers.IO)
                                          ▼
                                  refreshHeadlines()
        loadSettings ─► scrape(links) ─► askLlm(prompt+headlines) ─► take top 5
                                          │
                                          ▼
                                   saveHeadlines()  ──► DataStore
                                          │
                                          ▼
                              headlinesFlow() (collectAsState)
                                          │
                                          ▼
                                      HomeScreen
```

Because the UI subscribes to `headlinesFlow()`, the home screen updates itself the
moment a background run writes new headlines — no manual refresh or event bus.

## Build, manifest & permissions

- `AndroidManifest.xml` declares one exported `MainActivity` (the launcher) and two
  permissions: `INTERNET` and `ACCESS_NETWORK_STATE` (the latter for WorkManager's
  network constraint).
- `app/build.gradle.kts` enables Compose, targets JDK 17, and pulls in the libraries
  above. Release builds currently leave `isMinifyEnabled = false`.
- The app theme (`res/values/themes.xml`) is an edge-to-edge, no-action-bar light theme
  with a warm-white window/status bar to match the Compose palette.

## Testing

`EndpointLiveTest.kt` is a local JVM unit test with two layers:

1. **Mapping tests** (always run, no network/keys) — assert `endpoint()` and
   `defaultModel()` still point at the expected URLs and model ids.
2. **Live tests** (opt-in) — call the real provider APIs through the app's own
   `askLlm()`, exercising URL + headers + body + response parsing end to end. Each runs
   only if its API key is present in the environment (`ANTHROPIC_API_KEY`,
   `OPENAI_API_KEY`, `GITHUB_MODELS_TOKEN`); otherwise JUnit's `assumeTrue` marks it
   *skipped*, never failed.

`build.gradle.kts` adds a real `org.json` test dependency because Android's bundled
`org.json` is a stub that throws on the JVM, which would break `askLlm`'s parsing under
test.

## Notable design decisions

- **No backend, no auth.** The device holds the API key in DataStore and talks to the
  provider directly. Simple, but the key is stored in plaintext app preferences.
- **One DataStore, two concerns.** Settings and the cached headlines share the
  `"settings"` store; the headlines key is just another preference, observed as a flow.
- **Provider abstraction is intentionally thin.** Three providers, two request shapes,
  a couple of `when` expressions — no per-provider classes or interfaces. Adding a
  provider means extending `endpoint`/`defaultModel` and (if it's not OpenAI-shaped) the
  request/parse branches in `askLlm`.
- **Resilient scraping.** `scrape` never throws; a failing or junk site simply
  contributes zero headlines, and the run continues with whatever the other links yield.
- **Idempotent scheduling.** `enqueueUniquePeriodicWork(..., UPDATE)` means re-saving
  settings reschedules cleanly without stacking duplicate daily jobs.

## Further improvements

### Encrypted storage for the API key

Today the API key is written to the `"settings"` DataStore as plaintext
(`Keys.API_KEY` in `Data.kt:18`). Anyone with filesystem access — a rooted device, an
ADB backup, or a forensic image — can read it. Only the key is sensitive; the links,
prompt, and schedule don't need protecting. So the goal is narrow: **encrypt the one
`apiKey` field at rest, leave the rest of the schema as-is.**

**Recommended approach — Android Keystore, encrypt-the-value.** Generate an AES-GCM key
inside the `AndroidKeyStore` (hardware-backed / StrongBox where available), use it to
encrypt the API key before it goes into DataStore, and decrypt on read. The key
material never leaves the Keystore; only ciphertext touches disk. This avoids depending
on the Jetpack Security `EncryptedSharedPreferences`/`EncryptedFile` APIs, which have
been deprecated.

A small helper would own the crypto, and `Data.kt` would call it only on the `apiKey`
field:

```kotlin
// Crypto.kt — Keystore-backed AES/GCM, no external deps
private const val ALIAS = "dailynews.apikey"
private const val TRANSFORM = "AES/GCM/NoPadding"

private fun secretKey(): SecretKey {
    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
    val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    gen.init(
        KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build(),
    )
    return gen.generateKey()
}

// Store IV + ciphertext together, Base64-encoded, so one string round-trips through DataStore.
fun encrypt(plain: String): String {
    if (plain.isEmpty()) return ""
    val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
    val out = c.iv + c.doFinal(plain.toByteArray())
    return Base64.encodeToString(out, Base64.NO_WRAP)
}

fun decrypt(stored: String): String = try {
    if (stored.isEmpty()) "" else {
        val raw = Base64.decode(stored, Base64.NO_WRAP)
        val spec = GCMParameterSpec(128, raw, 0, 12)        // first 12 bytes are the IV
        val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, secretKey(), spec) }
        String(c.doFinal(raw, 12, raw.size - 12))
    }
} catch (e: Exception) {
    ""   // key rotated/unrestorable → treat as "no key", prompt the user to re-enter
}
```

Integration is two lines in the existing persistence layer:

- In `saveSettings()` (`Data.kt:55`): `p[Keys.API_KEY] = encrypt(s.apiKey)`.
- In `Preferences.toSettings()` (`Data.kt:43`): `apiKey = decrypt(this[Keys.API_KEY] ?: "")`.

Nothing else changes — `SettingsData`, the flow, and the UI keep seeing a plain string.

**Things to get right:**

- **Per-encryption IV.** GCM requires a unique IV per encryption; the sketch generates
  a fresh one each `encrypt` and prepends it. Never reuse an IV with the same key.
- **Keystore keys are device-bound and non-exportable.** They are not included in
  backups. With `android:allowBackup="true"` in `AndroidManifest.xml:8`, the *ciphertext*
  can be backed up and restored to a new device where the key no longer exists — decrypt
  then fails. The `catch → ""` above degrades gracefully (user re-enters the key); for a
  cleaner story, exclude the API-key preference from backup via `dataExtractionRules` /
  `fullBackupContent`.
- **One-time migration.** On first run after the change, an existing plaintext key won't
  decrypt. Either wrap the read so a decrypt failure falls back to the raw value and
  immediately re-saves it encrypted, or accept the one-time re-entry.

**Optional hardening — require user presence.** `setUserAuthenticationRequired(true)`
on the key spec gates decryption behind device lock (biometric/PIN). That's strong, but
it breaks the headless `DailyWorker` path, which decrypts with no user present. Given
the app's whole point is unattended daily refresh, plain Keystore encryption (no
auth-required) is the right default; reserve user-presence for a future "lock the app"
feature.

**Lighter alternative.** If pulling in a dependency is acceptable and the deprecation is
tolerable, `androidx.security:security-crypto`'s `EncryptedSharedPreferences` gives
transparent encryption with far less code — but it stores into SharedPreferences, so the
key would move out of DataStore and the persistence layer would gain a second storage
mechanism. The Keystore-encrypt-the-value approach keeps everything in the existing
single DataStore, which fits the current architecture better.
```
