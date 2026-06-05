# Developing Daily News — edit → build → reinstall → verify

This is the day-to-day loop for changing the app, getting it onto the running emulator
(or a phone), and manually confirming the behaviour.

**Setup recap (how this machine is wired):**
- You **edit and build in WSL** (Ubuntu-24.04).
- The **emulator runs natively on Windows** (Android Studio), for smooth GPU rendering.
- WSL's `adb` drives the Windows emulator over the **shared `localhost`** (WSL mirrored
  networking + matching adb versions). No USB passthrough, no `adb connect` needed.

---

## 0. One-time per terminal — set the environment

`java` / `gradle` aren't on `PATH` by default, so set these once per shell session:

```bash
cd /home/ht5/dev/project/daily-news
export JAVA_HOME="$(ls -d ~/.local/android/jdk-17* | head -1)"
export ANDROID_SDK_ROOT="$HOME/.local/android/sdk"
export ADB="$ANDROID_SDK_ROOT/platform-tools/adb"     # convenience alias used below
```

> Tip: append the three `export` lines to `~/.bashrc` so every new shell has them.

**Make sure the emulator is running first.** Start it from Android Studio
(**Device Manager → ▶**), then confirm WSL can see it:

```bash
"$ADB" devices
# Expect a line like:  emulator-5554   device
```

If the list is empty, the Windows emulator isn't running (or finished booting) yet.

---

## 1. Make your change

Edit the Kotlin/resources. The app is small — the files you'll touch most:

| File | What lives there |
|------|------------------|
| `app/src/main/java/com/dailynews/MainActivity.kt` | UI: theme, fonts, **Home** screen + **Settings** screen |
| `app/src/main/java/com/dailynews/Data.kt` | Settings model + cached headlines (DataStore), `DEFAULT_PROMPT` |
| `app/src/main/java/com/dailynews/News.kt` | Scraping (Jsoup) + LLM gateway + daily WorkManager job |
| `app/src/main/res/font/` | Bundled PT Serif / PT Sans `.ttf` |
| `app/src/main/res/values/` | `colors.xml`, `strings.xml`, `themes.xml` |

---

## 2. Build, reinstall, relaunch

The whole loop in one block (run from the project root, env from step 0 set):

```bash
./gradlew assembleDebug \
  && "$ADB" install -r app/build/outputs/apk/debug/app-debug.apk \
  && "$ADB" shell am force-stop com.dailynews \
  && "$ADB" shell am start -n com.dailynews/.MainActivity
```

What each step does:
1. `./gradlew assembleDebug` — compiles → `app/build/outputs/apk/debug/app-debug.apk`.
   Incremental, so after the first build it's usually just a few seconds.
2. `adb install -r …` — reinstalls **keeping** existing app data (`-r` = replace).
3. `adb shell am force-stop …` — kills the old process so the new code is used.
4. `adb shell am start -n …` — launches the app fresh.

> **Reusable function** — paste into `~/.bashrc`, then just type `redeploy` after any edit:
> ```bash
> redeploy() {
>   ( cd /home/ht5/dev/project/daily-news || return 1
>     export JAVA_HOME="$(ls -d ~/.local/android/jdk-17* | head -1)"
>     export ANDROID_SDK_ROOT="$HOME/.local/android/sdk"
>     local ADB="$ANDROID_SDK_ROOT/platform-tools/adb"
>     ./gradlew assembleDebug \
>       && "$ADB" install -r app/build/outputs/apk/debug/app-debug.apk \
>       && "$ADB" shell am force-stop com.dailynews \
>       && "$ADB" shell am start -n com.dailynews/.MainActivity )
> }
> ```

---

## 3. Verify the change manually

**Interact directly in the emulator window on your Windows desktop** — tap, type, scroll
with your mouse/keyboard. That's the real, smooth UI.

Things worth exercising for this app:
- **Home screen** — date hero auto-updates; empty-state copy shows until the first update runs.
- **Settings** (tap the gear, top-right) — enter news links (one per line), pick an AI provider
  chip (Claude / ChatGPT / Copilot), enter API key + optional model, set the daily time, edit the
  prompt (keep the `{headlines}` placeholder).
- **"Save & update now"** — persists settings, schedules the daily job, **and triggers an
  immediate run**. This is the button that exercises the scrape → LLM → cache → display path.
- Back on Home, confirm the **5 summaries** populate (needs a reachable news URL + valid API key).

**Grab a screenshot from WSL** (handy for diffs, or to share):
```bash
"$ADB" exec-out screencap -p > /tmp/dailynews.png
```

**Watch the logs while you interact** (errors, network, crashes):
```bash
# Everything from the app's process:
"$ADB" logcat --pid=$("$ADB" shell pidof com.dailynews | tr -d '\r')
# Or just warnings/errors across the system:
"$ADB" logcat *:W
```

---

## 4. Handy resets

```bash
# Wipe app data (clears saved settings + cached headlines — back to first-launch state):
"$ADB" shell pm clear com.dailynews

# Fully uninstall (e.g. after a signing/schema change that blocks -r reinstall):
"$ADB" uninstall com.dailynews

# Then reinstall fresh:
"$ADB" install app/build/outputs/apk/debug/app-debug.apk
```

---

## Troubleshooting

| Symptom | Fix |
|---|---|
| `adb devices` is empty | Emulator not running/booted on Windows — start it in Android Studio, wait for the home screen. |
| `adb server version doesn't match this client` | WSL and Windows `adb` versions drifted. Update Platform-Tools on the older side so both match (currently `1.0.41 / 37.0.0`). |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` / signature mismatch | `adb uninstall com.dailynews`, then install fresh (see step 4). |
| App installs but shows old behaviour | You skipped the `force-stop` — the old process was still alive. Re-run step 2. |
| Build fails: `JAVA_HOME` / SDK not found | Re-run the exports in step 0 (they don't persist between shells unless in `~/.bashrc`). |
| Want to confirm what's installed | `"$ADB" shell pm list packages | grep dailynews` |

---

## Fallback: no Windows emulator (display the emulator inside WSL via WSLg)

If you ever can't use the Windows emulator, you can run the bundled WSL AVD and let WSLg show its
window — slower (software GL), but works. Requires `/dev/kvm` access (resets on WSL restart):

```bash
# grant KVM for this session (needs sudo password); persists if you're in the kvm group
sudo chmod 666 /dev/kvm

export ANDROID_AVD_HOME="$HOME/.android/avd"
"$ANDROID_SDK_ROOT/emulator/emulator" -avd dailynews -gpu swiftshader_indirect -no-snapshot -no-boot-anim &
```
Then use the same step 2 / step 3 commands (it shows up as `emulator-5554` too).

---

_Reference: package `com.dailynews`, launch activity `com.dailynews/.MainActivity`,
debug APK `app/build/outputs/apk/debug/app-debug.apk`._
