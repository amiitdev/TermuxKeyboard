<div align="center">

# ⌨️ Termux Voice Keyboard

**A fast, dependency-light Android IME — voice typing, on-device translation, haptics, emoji and word suggestions — built from scratch in native Kotlin.**

![Kotlin](https://img.shields.io/badge/Kotlin-2.1.20-7F52FF?logo=kotlin&logoColor=white)
![Android Gradle Plugin](https://img.shields.io/badge/AGP-8.10.1-3DDC84?logo=android&logoColor=white)
![minSdk](https://img.shields.io/badge/minSdk-26-3DDC84?logo=android&logoColor=white)
![targetSdk](https://img.shields.io/badge/targetSdk-35-3DDC84)
![Build](https://img.shields.io/badge/build-passing-2EA44F)
![Device tested](https://img.shields.io/badge/tested%20on-iQOO%20I2305%20%2F%20Android%2016-6C5CE7)
[![Download APK](https://img.shields.io/badge/Download-APK-2EA44F?logo=github)](https://github.com/amiitdev/TermuxKeyboard/releases/latest)

</div>

<br>

<p align="center">
  <img src="docs/screenshots/keyboard-with-suggestions.png" alt="English word suggestions" width="360">
  <img src="docs/screenshots/hinglish-to-hindi-suggestions.png" alt="Hinglish to Hindi suggestions" width="360">
</p>

<p align="center"><i>Left: <code>hel</code> → <b>hello</b> / <b>help</b>. Right: <code>namaste</code> → <b>नमस्ते</b> — tap the Hindi word to insert it.</i></p>

---

## 📑 Contents

- [Download](#-download)
- [Why another keyboard?](#-why-another-keyboard)
- [Features](#-features)
- [Quick start](#-quick-start)
- [How it was built — step by step](#-how-it-was-built--step-by-step)
  - [Phase 1 — Project skeleton](#phase-1--project-skeleton)
  - [Phase 2 — Manifest and IME declaration](#phase-2--manifest-and-ime-declaration)
  - [Phase 3 — One XML layout, six themes](#phase-3--one-xml-layout-six-themes)
  - [Phase 4 — The InputMethodService lifecycle](#phase-4--the-inputmethodservice-lifecycle)
  - [Phase 5 — Binding the keys](#phase-5--binding-the-keys)
  - [Phase 6 — Shift, caps lock and repeating delete](#phase-6--shift-caps-lock-and-repeating-delete)
  - [Phase 7 — Voice typing that works in Termux](#phase-7--voice-typing-that-works-in-termux)
  - [Phase 8 — Haptics](#phase-8--haptics)
  - [Phase 9 — Utility toolbar: clipboard, emoji, GIF, settings](#phase-9--utility-toolbar-clipboard-emoji-gif-settings)
  - [Phase 10 — On-device translation](#phase-10--on-device-translation)
  - [Phase 11 — Settings screen](#phase-11--settings-screen)
  - [Phase 12 — Auto-suggestions](#phase-12--auto-suggestions)
    - [Step 12.6 — Hindi and Hinglish](#step-126--hindi-and-hinglish)
  - [Phase 13 — Build, install and device verification](#phase-13--build-install-and-device-verification)
  - [Phase 14 — On-device AI: next words and autocorrect](#phase-14--on-device-ai-next-words-and-autocorrect)
  - [Phase 15 — Universal AI Reply (OpenCode Bridge)](#phase-15--universal-ai-reply-opencode-bridge)
- [Architecture](#-architecture)
- [Controls](#-controls)
- [Project structure](#-project-structure)
- [Design decisions and gotchas](#-design-decisions-and-gotchas)
- [Troubleshooting](#-troubleshooting)

---

## ⬇️ Download

**Pre-built APK (ready to sideload):**

<a href="https://github.com/amiitdev/TermuxKeyboard/releases/latest/download/TermuxKeyboard-debug.apk"><b>📦 Download TermuxKeyboard-debug.apk</b></a>

- Release page with notes: [latest release](https://github.com/amiitdev/TermuxKeyboard/releases/latest)
- Committed copy in the repo: [`apk/TermuxKeyboard-debug.apk`](apk/TermuxKeyboard-debug.apk)
- Direct raw URL: `https://raw.githubusercontent.com/amiitdev/TermuxKeyboard/main/apk/TermuxKeyboard-debug.apk`
- SHA-256: `7e185d4d4b162de3b4b925886f83954a8c900d6c7e88897f271cd5f0cd33b3bd`
- Size: ~65 MB · `versionName 1.3.0` (`versionCode 4`) · `minSdk 26` (Android 8+) · debug-signed

> It is a **debug-signed** APK, so Android will ask you to allow installation from unknown sources. It includes the English/हिंदी/Hinglish suggestion engine, voice typing, on-device translation, on-device word prediction/autocorrect and the optional **UNIVERSAL AI REPLY** bridge. To build your own signed release instead, follow [Quick start](#-quick-start).

### New in v1.1.0 — colorful launcher icon

<p align="center">
  <img src="docs/screenshots/new-launcher-icon.png" alt="New colorful launcher icon on the phone">
</p>

The old white-on-blue microphone icon was replaced with a keyboard glyph scraped from
[Material Symbols (Apache-2.0)](https://iconsdb.app/icon/material-symbols/keyboard), recolored
white on an indigo → violet → pink gradient with three tiny "suggestion" dots. It ships as a full
adaptive icon (foreground + background at all five densities) plus legacy square/round PNGs.
Attribution and the upstream license are in [`docs/assets/`](docs/assets/).

---

## 🤔 Why another keyboard?

Most custom keyboards are built on `android.inputmethodservice.Keyboard`, which brings XML key grids, a `KeyboardView`, and Android's own rules about *when* input is allowed. That breaks down in terminal apps: Termux reports its editor as `TYPE_NULL`, and ordinary keyboards either hide their microphone or refuse to show at all.

This keyboard takes a different route:

> **One inflated XML view + `InputMethodService` + direct `InputConnection` calls.**

No AndroidX, no Compose, no `KeyboardView`, no system restrictions. The microphone stays visible even when the editor says "there is no text field" — because the code deliberately ignores `EditorInfo.inputType` and `EditorInfo.imeOptions`.

---

## ✨ Features

| Feature | Notes |
|---|---|
| 🎙 **Voice typing** | Built-in `SpeechRecognizer`, partial results in a status strip; works in `TYPE_NULL` editors like Termux |
| 🌐 **On-device translation** | ML Kit Translate, 11 languages, **auto-insert into the focused field** (default) or manual COPY / INSERT / EDIT |
| 💡 **Word suggestions** | English, हिंदी (Devanagari) and Hinglish; 3 completions, learned words ranked higher, on/off toggle |
| 🤖 **On-device AI** | ~1.2 MB next-word n-gram model, tappable autocorrect, per-feature toggles in Settings — no internet |
| 💬 **UNIVERSAL AI REPLY** | One-tap replies from the visible conversation (opt-in reader) or selected text, through your own phone-local OpenCode Bridge — no provider key in the app |
| 😊 **Emoji tray** | Scrollable grid, 176 emoji, tapping inserts without closing the tray |
| 📋 **Clipboard** | One-tap paste into the focused app |
| 🎞 **GIF button** | Opens GIPHY in the browser |
| ⌨️ **QWERTY + numeric** | `?123` toggle, full ASCII punctuation, real `KeyEvent` support for Ctrl/Alt shortcuts |
| 🔤 **Shift / caps lock** | One-tap shift, double-tap caps lock, key labels update live |
| 📳 **Haptics + sound** | Crisp two-pulse haptics (three strengths, default Medium) and an independent key-click sound toggle |
| 🎨 **6 themes** | AMOLED, Midnight, Sunset, Emerald, Sapphire, Ember — all driven by theme attributes |
| 📐 **Size controls** | Key height 36–60 dp, keyboard width 70–100%, applied only to the keypad — always fitted to the current window |
| ⚡ **Instant startup** | A single layout is inflated once; no dependency injection, no Compose, no AndroidX |
| ⌨️ **Low-latency keys** | Input is committed on `ACTION_DOWN`; haptics, sound, suggestions and learning all run *after* the commit |

> **Typing performance first.** Keys commit text as soon as the finger touches them (no wait for lift, no duplicate on release). View references are cached once, and suggestion ranking, n-gram lookups and SharedPreferences writes run on a single background worker; only the text snapshot is taken on the main thread. Stale suggestion results are discarded, so fast typing never blocks on AI features. The press animation is cosmetic only.

---

## 🚀 Quick start

```bash
cd /home/amit/Desktop/TermuxKeyboard

# Build the debug APK
./gradlew assembleDebug

# Install on a connected phone (ADB)
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then, on the phone:

1. Open the app and tap **1. Grant microphone permission**.
2. Tap **2. Open Input Method Settings** and enable **Termux Voice Keyboard**.
3. Tap **3. Open Input Method Picker** and select it. In Termux, long-press the terminal → *Input method* → pick it there too.

> `local.properties` must contain `sdk.dir=<path to Android SDK>`. It is git-ignored, so the repo stays machine-independent.

---

## 🛠 How it was built — step by step

This section is the full build log: what was created, in what order, and why each decision was made.

### Phase 1 — Project skeleton

The project was started as a plain **Android Kotlin** app with Gradle Kotlin DSL — deliberately *without* AndroidX or Jetpack Compose, to keep startup instant and the APK small.

`settings.gradle.kts` pins the repositories and the module name:

```kotlin
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "TermuxKeyboard"
include(":app")
```

`build.gradle.kts` (root) declares the plugin versions:

```kotlin
plugins {
    id("com.android.application") version "8.10.1" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
}
```

`app/build.gradle.kts` sets the SDK range and JVM target:

```kotlin
android {
    namespace = "com.amiitdev.termuxkeyboard"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.amiitdev.termuxkeyboard"
        minSdk = 26
        targetSdk = 35
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("com.google.mlkit:translate:17.0.3")   // only external dependency
}
```

**Why:** `minSdk 26` buys modern `VibrationEffect` APIs; `targetSdk 35` keeps the app installable on current Android; ML Kit Translate is the one feature that genuinely benefits from a library — everything else uses platform APIs.

---

### Phase 2 — Manifest and IME declaration

`AndroidManifest.xml` declares two permissions and the input method service:

```xml
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<uses-permission android:name="android.permission.VIBRATE" />

<service
    android:name=".CustomKeyboardService"
    android:exported="true"
    android:permission="android.permission.BIND_INPUT_METHOD">
    <intent-filter>
        <action android:name="android.view.InputMethod" />
    </intent-filter>
    <meta-data android:name="android.view.im" android:resource="@xml/method" />
</service>
```

A `<queries>` block makes speech-recognition services visible on Android 11+:

```xml
<queries>
    <intent><action android:name="android.speech.action.RECOGNIZE_SPEECH" /></intent>
    <intent><action android:name="android.speech.RecognitionService" /></intent>
</queries>
```

`res/xml/method.xml` declares one ASCII-capable `en_US` subtype and points `settingsActivity` at `MainActivity`.

**Why:** `BIND_INPUT_METHOD` is mandatory — without it Android refuses to bind the service. Package visibility is the Android 11+ change that silently breaks `SpeechRecognizer.isRecognitionAvailable()` if omitted.

---

### Phase 3 — One XML layout, six themes

`res/layout/keyboard_view.xml` is the entire IME UI: toolbar → suggestion strip → translation/emoji panels → keypad → bottom action row.

Everything is a plain `LinearLayout`/`Button`, inflated once:

```kotlin
val themedContext = ContextThemeWrapper(this, appliedTheme)
val view = LayoutInflater.from(themedContext).inflate(R.layout.keyboard_view, null)
```

Colours are never hard-coded in the layout. They come from custom attributes in `res/values/attrs.xml` (`?attr/kbdAccent`, `?attr/kbdText`, `?attr/kbdPanel`, …), and `res/values/styles.xml` supplies six theme sets:

| Index | Theme | Accent |
|---|---|---|
| 0 | AMOLED | violet `#A855F7` |
| 1 | Midnight | cyan `#22D3EE` |
| 2 | Sunset | rose `#FB7185` |
| 3 | Emerald | green `#34D399` |
| 4 | Sapphire | blue `#60A5FA` |
| 5 | Ember | amber `#FBBF24` |

Key backgrounds are drawable gradients (`key_bg_inset.xml`, `key_accent_bg_inset.xml`, …) and press feedback uses `animator/key_press.xml`.

**Why:** switching theme is a single `setInputView(onCreateInputView())` call, because the whole view is re-inflated with a new `ContextThemeWrapper`. No `findViewById` recolouring loops are needed.

---

### Phase 4 — The InputMethodService lifecycle

`CustomKeyboardService : InputMethodService(), RecognitionListener` owns the keyboard.

| Callback | Responsibility |
|---|---|
| `onCreate()` | Create `HapticEngine`, `SuggestionEngine`, and (if available) the `SpeechRecognizer` |
| `onCreateInputView()` | Inflate layout, find views, bind keys, set up emoji/translation/suggestions, apply saved size/theme |
| `onStartInputView()` | Re-inflate only if theme/size changed; force MIC visible; refresh suggestions |
| `onFinishInputView()` | Stop delete repeat and listening, hide suggestions |
| `onDestroy()` | Cancel handler callbacks, destroy the recognizer |

The important Termux-specific choice:

```kotlin
// TYPE_NULL (Termux) and imeOptions are deliberately ignored.
micButton?.isEnabled = true
micButton?.visibility = View.VISIBLE
```

**Why:** platforms normally hide voice input for `TYPE_NULL`. Here the button is unconditional, which is the whole point of the project.

---

### Phase 5 — Binding the keys

Letters, symbols and numeric keys are declared as `id → character` lists and wired in one loop:

```kotlin
private val letterKeys = listOf(R.id.keyQ to "q", R.id.keyW to "w", /* … */)
private val numericKeys = listOf(R.id.keyN1 to "1", /* … */)

(letterKeys + symbolKeys + numericKeys).forEach { (id, ch) ->
    btn(id).setOnClickListener { typeText(ch) }
}
```

`typeText()` decides how a character reaches the app:

```kotlin
val text = if (shiftOn && base.length == 1 && base[0].isLetter())
    base.uppercase(Locale.ROOT) else base

if ((ctrlOn || altOn) && code != null) {
    sendMetaKey(ic, code, meta)      // real KeyEvent with META_CTRL/META_ALT
} else {
    ic.commitText(text, 1)           // normal character
}
```

ENTER is a raw key event so terminal commands actually execute:

```kotlin
sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
```

**Why:** `commitText()` is fast and works everywhere, but terminal apps need real key codes for shortcuts. Sending a *shifted* `KeyEvent` for a symbol would transform it (`(` → `{`), so uppercasing is done in text and only Ctrl/Alt use key events.

---

### Phase 6 — Shift, caps lock and repeating delete

A single tap toggles one-shot shift; a second tap within 350 ms turns caps lock on:

```kotlin
if (now - lastShiftTap <= 350L) {
    capsLock = !capsLock
    shiftOn = capsLock
} else {
    shiftOn = !shiftOn
}
updateShiftUi()   // letter labels become uppercase
```

Backspace uses a touch listener with a `Handler` repeater — one delete on `ACTION_DOWN`, then after 380 ms every 65 ms until release:

```kotlin
MotionEvent.ACTION_DOWN -> { deleteOnce(); scheduleDeleteRepeat(); true }
MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { stopDeleteRepeat(); true }
```

**Why:** a plain `OnClickListener` cannot do press-and-hold delete, and posting to the main `Handler` keeps the repeat in sync with UI updates.

---

### Phase 7 — Voice typing that works in Termux

`startListening()` checks `RECORD_AUDIO`, verifies a recognizer exists, then starts with:

```kotlin
Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, LANGUAGE_MODEL_FREE_FORM)
    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
}
```

`RecognitionListener` callbacks drive the UI:

- `onReadyForSpeech` → "Listening… tap MIC again to stop"
- `onPartialResults` → live partial text in the status strip
- `onEndOfSpeech` → "Processing speech…"
- `onResults` → `commitText(text, 1)`, or into the translator field if that panel is open
- `onError` → toast with a human-readable `speechError(error)` string

The MIC turns red and the icon is tinted red while listening; tapping again calls `stopListening()`.

**Why:** `isRecognitionAvailable()` + `<queries>` is the reliable Android 11+ path. Keeping partial results in a one-line strip gives feedback without stealing keyboard height.

---

### Phase 8 — Haptics

`HapticEngine.kt` caches the `Vibrator` once (via `VibratorManager` on API 31+) and reads preferences on every tap, so changes apply instantly.

```kotlin
enum class Kind { NORMAL, SPECIAL, STRONG }
// 42 ms / 235 amplitude, 48 / 245, 60 / 255 — scaled by Light / Medium / Strong
```

`STRONG` uses a two-pulse waveform on API 26+. If the user has globally disabled vibration (`Settings.System.VIBRATE_ON == 0`), taps are skipped.

---

### Phase 9 — Utility toolbar: clipboard, emoji, GIF, settings

The top row holds: grid, clipboard, emoji, GIF, translate, settings, ⋮, MIC.

- **Clipboard** → `ClipboardManager.primaryClip`, `commitText` with an empty/toast fallback.
- **Emoji** → a `GridView` with a `BaseAdapter` over `res/values/arrays.xml`; picking an emoji commits it and keeps the tray open.
- **GIF** → `Intent.ACTION_VIEW` to GIPHY with `FLAG_ACTIVITY_NEW_TASK`.
- **⋮ menu** → `PopupMenu` with *Switch input method*, *Keyboard settings*, and *Suggestions: On/Off*.
- **Hide** → `InputMethodManager.hideSoftInputFromWindow()` using the IME window token.

**Why:** all utility actions are ordinary `Intent`/`ClipboardManager` calls — no extra permissions beyond microphone and vibration.

---

### Phase 10 — On-device translation

The translate panel is fully inside the keyboard. It has source/target spinners, a text field, and result actions.

```kotlin
val translator = translators.getOrPut("$source-$target") {
    Translation.getClient(TranslatorOptions.Builder()
        .setSourceLanguage(source).setTargetLanguage(target).build())
}
translator.downloadModelIfNeeded()
    .addOnSuccessListener { translator.translate(text).addOnSuccessListener { … } }
```

Languages come from `arrays.xml` (English, Hindi, Spanish, French, German, Japanese, Arabic, Italian, Portuguese, Russian, Hungarian) with matching ISO codes.

The panel has two modes driven by `translateResultShown`:

- **Typing mode** — normal keys and DEL edit `translateInput` instead of the focused app (`typingInTranslator()`).
- **Result mode** — shows the translation with **COPY**, **INSERT**, **EDIT**, and language label (Manual Insert), or auto-inserts it and returns to the normal keypad (default).

**Auto Insert (default on):** each request captures the initiating `InputConnection` and `EditorInfo` (package, field id, input type). When ML Kit finishes, a stale/incomplete/failed result is rejected; a valid result is committed at the cursor of the *original* field (only an explicit selection is replaced), the result panel closes, and the keyboard stays open. If the app/field changed while translating, the result is kept for manual copying instead of being inserted elsewhere. **Settings → TRANSLATION** switches this off to keep the manual COPY / INSERT / EDIT flow.

**Why:** keeping the keypad visible while the translator field is edited means the same keys work in both places, without a second keyboard. Models are cached per language pair in a `MutableMap<String, Translator>`.

---

### Phase 11 — Settings screen

`MainActivity.kt` is a themed setup/preferences Activity:

- Three setup buttons (permission, IME settings, picker) and a live status pill.
- Haptic on/off switch and intensity seek bar.
- Six theme cards, each with a checkmark.
- Key height (36–60 dp) and width (70–100%) sliders with a live preview row.
- Edge-to-edge handling: `setOnApplyWindowInsetsListener` pads the root by system bars, so content never touches the status bar.

Settings live in four `SharedPreferences` files: `keyboard_haptics`, `keyboard_sound`, `keyboard_theme`, `keyboard_size` (plus `keyboard_suggestions` for the suggestion feature).

**Why:** simple preferences avoid a database or DataStore dependency, and the IME reads them directly on view creation.

---

### Phase 12 — Auto-suggestions

This feature was added **additively** — no existing key behaviour was changed. It started English-only and was later extended to Hindi and Hinglish (see Step 12.6).

#### Step 12.1 — A tiny engine (`SuggestionEngine.kt`)

A new file holds all suggestion logic. It has no dependencies beyond `android.content.Context`:

```kotlin
class SuggestionEngine(context: Context) {
    private val prefs = context.getSharedPreferences("keyboard_suggestions", MODE_PRIVATE)
    private val learned = mutableMapOf<String, Int>()   // word → times completed
    private val commonWords = parseWords(COMMON_WORDS)  // English
    private val hindiWords = parseWords(HINDI_WORDS)    // Devanagari
    private val hinglish = HINGLISH_PAIRS               // roman → देवनागरी
}
```

Three operations:

```kotlin
fun currentWord(textBeforeCursor: String): String   // trailing word, lowercased
fun learn(rawWord: String)                          // remember a completed word
fun suggestions(prefix: String, limit: Int = 3)     // ranked prefix matches
```

Scoring: built-in words are ranked by their position in the frequency-ordered list; learned words get a `10_000` bonus so personal vocabulary wins; an exact match gets `+20_000`; closer completions get a small bonus. The enabled flag is stored under `keyboard_suggestions.enabled`.

#### Step 12.2 — The strip in the layout

A hidden-by-default row is inserted above the toolbar:

```xml
<LinearLayout android:id="@+id/suggestionStrip"
    android:layout_width="match_parent" android:layout_height="36dp"
    android:orientation="horizontal" android:visibility="gone">

    <Button android:id="@+id/suggestion1" style="@style/KeyButton.Compact" … />
    <Button android:id="@+id/suggestion2" … />
    <Button android:id="@+id/suggestion3" … />
</LinearLayout>
```

Slots with no word are set to `View.GONE`, so two matches become two half-width buttons instead of a blank third cell.

#### Step 12.3 — Hooks in the service

Only a handful of lines were added to `CustomKeyboardService.kt`:

```kotlin
// onCreate
suggestionEngine = SuggestionEngine(this)

// onCreateInputView
setupSuggestionStrip()

// typeText — before committing a separator, learn the word just finished
if (base.length == 1 && !base[0].isLetter()) learnCurrentWord(ic)
scheduleSuggestionRefresh()

// deleteOnce
scheduleSuggestionRefresh()

// applyMode
updateSuggestionUi()
```

Refreshing is debounced through the existing main `Handler` (40 ms), so backspace auto-repeat doesn't recompute 15 times a second:

```kotlin
private fun refreshSuggestions() {
    val prefix = suggestionEngine.currentWord(currentInputConnection)
    val words = if (prefix.isEmpty()) emptyList()
                else suggestionEngine.suggestions(prefix, suggestionButtons.size)
    suggestionButtons.forEachIndexed { i, b ->
        b?.text = words.getOrNull(i).orEmpty()
        b?.visibility = if (words.getOrNull(i) == null) View.GONE else View.VISIBLE
    }
}
```

Tapping a suggestion replaces only the unfinished word:

```kotlin
val partial = suggestionEngine.currentWord(ic)
if (partial.isNotEmpty()) ic.deleteSurroundingText(partial.length, 0)
ic.commitText("$word ", 1)
suggestionEngine.learn(word)
```

The strip is shown **only** in normal QWERTY mode: it is hidden in numeric mode, while translating, while the emoji tray is open, and while voice dictation is active.

#### Step 12.4 — User control

The ⋮ menu toggles *Suggestions: On / Off*; the preference persists across restarts.

#### Step 12.5 — Verification

1. Typed `hel` with the physical keys through ADB → **hello** and **help** appeared.
2. Tapped **help** → the field became `help ` and the strip hid itself.
3. Toggled off via ⋮ → strip disappeared; toggled back on → strip returned.
4. `./gradlew assembleDebug` → BUILD SUCCESSFUL; `adb install -r` → Success; no crashes in logcat.

**Why this design:** no network call, no ML model download, no new dependency, and no change to the existing `commitText` path. In Termux's terminal editor Android often does not expose text before the cursor, so the strip simply stays hidden there — typing is unaffected.

#### Step 12.6 — Hindi and Hinglish

The engine was then extended from English-only to three dictionaries, still with no new dependency:

| Dictionary | Contents | Used when |
|---|---|---|
| `COMMON_WORDS` | 1,191 distinct frequency-ordered English words | Latin prefix |
| `HINDI_WORDS` | 328 Devanagari words | prefix contains Devanagari |
| `HINGLISH_PAIRS` | 279 `roman=देवनागरी` pairs | Latin prefix |

**Script detection.** `hasDevanagari(prefix)` switches to the Hindi dictionary. A Latin prefix checks both the English and Hinglish lists.

**Devanagari is not just letters.** Matras (`ा ि ी ु ू ो ौ`) and the virama (`्`) are Unicode *marks*, not letters. `Char.isLetter()` would cut `नमस्ते` down to `नमस्` and `learn()` would reject it. A small helper accepts letters plus combining marks:

```kotlin
private fun isWordChar(c: Char): Boolean {
    if (c.isLetter()) return true
    val type = Character.getType(c)
    return type == Character.NON_SPACING_MARK.toInt() ||
        type == Character.COMBINING_SPACING_MARK.toInt() ||
        type == Character.ENCLOSING_MARK.toInt()
}
```

**Roman → Hindi.** For each Hinglish pair whose roman form matches the prefix, two candidates are produced: the roman completion and its Devanagari equivalent. The Devanagari candidate is only offered once the romanization is recognizable (exact match or 4+ letters), so a short prefix such as `ha` still shows ordinary English completions. Devanagari gets a `9_000` score bonus — above English/Hinglish, below personal learned words. Aliases mapping to the same Hindi word (`thik` and `theek` → `ठीक`) are de-duplicated by keeping the best score.

**No new UI work.** The strip simply renders whatever strings the engine returns — Latin or Devanagari — so `CustomKeyboardService` needed **no changes** for this step. Tapping `नमस्ते` runs the same `deleteSurroundingText` + `commitText` path as any English suggestion.

**Verified on device:**

1. Typed `namaste` → suggestions **namaste** and **नमस्ते**; tapped the Hindi one → the field became `नमस्ते `.
2. Deleted back to `नमस` → **नमस्ते** reappeared, proving Devanagari prefixes (with virama/matras) are parsed correctly.
3. `hel` still gives **hello** / **help** — English behaviour is unchanged.

---

### Phase 13 — Build, install and device verification

```bash
./gradlew assembleDebug --no-daemon
adb devices                       # 10BE871N6F0007Z device
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The built APK is at `app/build/outputs/apk/debug/app-debug.apk`.

The code was exercised on an **iQOO I2305 (Android 16)** using ADB tap injection into the Android Settings search field — a normal `EditText`, unlike Termux's `TYPE_NULL`. Screenshots were captured with `adb exec-out screencap -p`.

---

### Phase 14 — On-device AI: next words and autocorrect

Shipped in **v1.2.0**. Still no network calls, no large model download, and no new Gradle dependency.

#### Step 14.1 — Build a tiny next-word model

Generation runs offline on the laptop, not in the app:

1. Corpus: NLTK **Brown** + **Gutenberg** (~3.1 M usable tokens).
2. Filter to *exactly* the words the keyboard already knows (the English, Hindi and Hinglish lists in `SuggestionEngine`) so predictions stay everyday-useful instead of Shakespearean.
3. Add hand-seeded Hinglish/Devanagari phrase pairs (`kaise ho`, `namaste dost`, `ठीक है`, …) with high weight.
4. Count word bigrams and trigrams; keep the top 12 completions per context (8 for trigrams).
5. Write `app/src/main/assets/next_word_model.txt` — **1.2 MB**, 70,652 lines of `B|T <TAB> context <TAB> word <TAB> count`.

#### Step 14.2 — `NextWordPredictor.kt`

- Loads the asset once, on a background thread started from the IME's `onCreate`.
- Tokenizes text before the cursor; context is the last one or two **complete** words.
- Trigram context wins, bigram is the fallback; personal sequences learned from your typing are weighted above the corpus.
- Scores are normalized to 0–200 and added as a **bounded bonus**, so exact matches, completions and learned words still outrank predictions.
- After a space (empty prefix) the strip shows predicted next words: `kaise` → **ho / hai**, `namaste` → **dost / bhai**, `thank` → **you**.

#### Step 14.3 — Autocorrect without silent rewrites

- `CorrectionEngine.kt` builds a SymSpell-style delete index (edit distance ≤ 2) over the existing frequency lists — about 1–3 MB in memory, no extra asset.
- Only unknown words of length 3–12 are considered, and only if the candidate is frequent enough; `i` → `I` is a special case.
- The correction is placed in the **same suggestion strip** with a score of 8,000 — the user must tap it. Nothing is ever rewritten behind their back, which matters in terminal/password fields.

#### Step 14.4 — Toggles exactly where you asked

- **Settings → AI SUGGESTIONS** has two switches: *Next-word predictions* and *Autocorrect*, persisted in the `keyboard_ai` SharedPreferences.
- The keyboard's ⋮ menu also gained **AI predictions: On/Off** for quick access.
- Both default to **on**; switching them off restores the exact v1.1.0 behaviour.

#### Step 14.5 — Verification

- `./gradlew assembleDebug` → BUILD SUCCESSFUL; installed via `adb install -r` as `versionName 1.2.0`.
- APK grew from **64 MB → 65 MB** (the 1.2 MB model is bundled).
- Verified on the iQOO I2305: the two **AI SUGGESTIONS** switches appear in Settings and default to on; typing `kaise` shows **kaise / कैसे**; pressing space shows predicted next words **hai / ho** in the strip.

<p align="center">
  <img src="docs/screenshots/ai-settings-toggles.png" alt="AI suggestion toggles in Settings" width="330">
  <img src="docs/screenshots/next-word-predictions.png" alt="Next-word predictions after a space" width="330">
</p>

---

### Phase 15 — Universal AI Reply (OpenCode Bridge)

Shipped in **v1.3.0**. One tap on the toolbar's **AI** button writes the next message for the conversation currently on screen. No provider key lives in the app and no new Gradle dependency was added: it reuses the phone-local **OpenCode Bridge** (`http://127.0.0.1:8130/v1`, `Authorization: Bearer <BRIDGE_TOKEN>`) that AmiAI already runs.

#### Step 15.1 — Context without monitoring chats

`UniversalAiReplyService.kt` is an **opt-in accessibility service** whose `onAccessibilityEvent()` is deliberately empty — it never watches the screen continuously. Only when you tap **AI** does it take one bounded snapshot of the visible tree (≤24 levels, ≤1,200 nodes), choose the scrollable container with the most text leaves, and label messages incoming/outgoing from content descriptions or horizontal position. Replies we generate are remembered by prefix so our own answer is never mistaken for a new incoming message.

The button uses three sources, in order:

1. the last accessible conversation, when the reader is enabled and one is found;
2. text selected in the focused field;
3. the manual **AI context** panel (`aiPanel`), where you paste the message yourself.

Nothing is invented — there is no fake transcript.

#### Step 15.2 — Generation and insertion

`OpenCodeBridgeClient.kt` posts an OpenAI-compatible `/chat/completions` request (system + user messages, `conversation_id` for continuity, 90 s read timeout), using only platform `HttpURLConnection` and `org.json`. **Settings → UNIVERSAL AI REPLY** holds the bridge URL, token, model, reply style (Casual / Professional / Friendly / Short / Detailed) and extra instructions; **Test connection** calls `/models` without spending a model request. The manifest sets `usesCleartextTraffic="true"` because Android 9+ blocks plain HTTP to a phone-local bridge by default.

The target `InputConnection`, package, field id and input type are captured when the request starts. When the reply arrives it is inserted at the *original* cursor only if that field is still focused; otherwise it is kept as **pending** — tap **AI** again to insert it. Generation runs on a background executor, so typing is never blocked.

#### Step 15.3 — Other changes in this release

- **Key click sound** has its own toggle (`KeySoundEngine.kt`, `res/raw/key_click.wav`); the sample loads off the main thread and plays only after the character is committed.
- **Settings → TRANSLATION → Auto-insert** can be switched off to restore the manual COPY / INSERT / EDIT flow (`TranslationSettings.kt`).
- **Responsive layout:** key height, panel rows and the emoji grid are recomputed from current window metrics on every configuration change (portrait/landscape, split-screen). View references are cached in a `SparseArray`, all background work shares one executor, and `KBTRACE` log lines make layout debugging possible with `adb logcat -s KBTRACE`.

#### Step 15.4 — Verification

- `./gradlew assembleDebug` → BUILD SUCCESSFUL; APK built as `versionName 1.3.0` (`versionCode 4`).
- APK stays ~65 MB — the bridge client adds no dependency.

---

## 🏗 Architecture

```mermaid
flowchart TD
    A[User taps a key] --> B{CustomKeyboardService}
    B --> C[commitText / KeyEvent<br/>InputConnection]
    B --> D[HapticEngine.tap]
    B --> E[SuggestionEngine<br/>English + हिंदी + Hinglish]
    E --> F[Suggestion strip<br/>up to 3 words]
    F -->|tap| G[deleteSurroundingText<br/>+ commitText + learn]
    B --> H{Panel}
    H -->|None| I[QWERTY / numeric keypad]
    H -->|Emoji| J[Emoji GridView]
    H -->|Translate| K[ML Kit Translate<br/>+ typing field]
    H -->|AI| N[UniversalAiReplyService<br/>on-demand context reader]
    N --> O[OpenCodeBridgeClient<br/>phone-local OpenCode bridge]
    O -->|reply at original cursor| C
    B --> L[SpeechRecognizer<br/>voice → commitText]
    M[MainActivity<br/>settings] -->|SharedPreferences| B
```

Data flow in one sentence: **one service reads preferences, one inflated view renders everything, and all text reaches the app through `InputConnection`.**

---

## 🎛 Controls

| Area | Control | Behaviour |
|---|---|---|
| Suggestions | word strip | Tap a completion → replaces the partial word and adds a space; after a space it shows predicted next words; autocorrect fixes are also tapped here |
| Toolbar | MIC | Tap to start/stop voice typing; red while listening |
| Toolbar | 📋 | Paste clipboard into the focused field |
| Toolbar | ☺ | Open/close the emoji tray |
| Toolbar | GIF | Open GIPHY in the browser |
| Toolbar | 文A | Open/close the translation panel |
| Toolbar | AI | Generate a reply from the visible conversation or selected text; tap again to insert a pending reply |
| Toolbar | ⚙ | Open keyboard settings |
| Toolbar | ⋮ | Switch IME · settings · suggestions on/off |
| Keypad | letters | Tap to type; `SHIFT` capitalizes; double-tap `SHIFT` = caps lock |
| Keypad | `?123` | Toggle the full numeric/symbol panel |
| Keypad | ⌫ | Delete; hold for auto-repeat |
| Keypad | SPACE | Insert a space |
| Keypad | ↵ | Send a real ENTER key event (executes terminal commands) |
| Keypad | ⌨▾ | Hide the keyboard |

---

## 📁 Project structure

```text
TermuxKeyboard/
├── apk/TermuxKeyboard-debug.apk          # ready-to-download sideload build
├── app/
│   ├── build.gradle.kts                 # SDK config, ML Kit Translate, version 1.3.0
│   ├── src/main/assets/
│   │   └── next_word_model.txt          # 1.2 MB bundled next-word n-grams
│   └── src/main/
│       ├── AndroidManifest.xml          # permissions, IME service, <queries>
│       ├── mipmap-*/                    # colorful adaptive + legacy launcher icon
│       ├── java/com/amiitdev/termuxkeyboard/
│       │   ├── CustomKeyboardService.kt # the IME: keys, panels, voice, suggestions
│       │   ├── SuggestionEngine.kt      # prefix + multilingual + AI merge
│       │   ├── NextWordPredictor.kt     # tiny on-device n-gram predictor
│       │   ├── CorrectionEngine.kt      # SymSpell-style tappable autocorrect
│       │   ├── AiSettings.kt            # shared preference keys for the toggles
│       │   ├── HapticEngine.kt          # cached Vibrator, 3 strengths
│       │   ├── KeySoundEngine.kt        # off-main-thread key click sample
│       │   ├── AiReplySettings.kt       # bridge URL / token / model / style prefs
│       │   ├── OpenCodeBridgeClient.kt  # HTTP /v1 chat client (no dependency)
│       │   ├── UniversalAiReplyService.kt # opt-in, on-demand chat reader
│       │   ├── TranslationSettings.kt   # auto-insert preference
│       │   └── MainActivity.kt          # setup + preferences screen
│       └── res/
│           ├── layout/
│           │   ├── keyboard_view.xml    # the entire keyboard UI
│           │   └── activity_main.xml    # settings screen
│           ├── values/                  # attrs, colors, styles, strings, arrays
│           ├── drawable/                # key backgrounds, mic, toggles, cards
│           ├── animator/key_press.xml   # press feedback
│           ├── raw/key_click.wav        # short key-click sample
│           └── xml/                     # method.xml + ai_reply_accessibility.xml
├── build.gradle.kts                     # plugin versions
├── settings.gradle.kts                  # repositories + module
├── gradle/wrapper/                      # Gradle 8.14.3 wrapper
├── docs/screenshots/                    # device screenshots used in this README
├── docs/assets/                         # scraped SVG + Apache-2.0 license for the icon
└── README.md                            # this file
```

---

## 🧠 Design decisions and gotchas

| Decision | Reason |
|---|---|
| No AndroidX / Compose | Instant IME startup; the keyboard view is inflated once |
| Ignore `EditorInfo.inputType` | Keeps MIC available in Termux's `TYPE_NULL` editor |
| `commitText` for characters, `KeyEvent` for Ctrl/Alt/Enter/DEL | Terminal apps need real key codes for shortcuts and command execution |
| Uppercase in text, not via shifted `KeyEvent` | Prevents symbols being transformed (`(` → `{`) |
| One XML view | Theme/size changes are one re-inflate; no manual recolouring |
| Suggestions are prefix + learned words, in three dictionaries | Deterministic, offline, zero added dependencies |
| Devanagari marks count as word characters | Otherwise Hindi words with matras/viramas would be truncated and rejected |
| Next-word model is a 1.2 MB n-gram table, not an LLM | Instant inference, no download, no network, no battery drain |
| Autocorrect is only a suggestion | Terminal/password fields must never be silently rewritten |
| AI features have their own toggles | Users can return to the exact v1.1.0 behaviour in one tap |
| AI Reply reader is opt-in and event-silent | It reads the visible tree only when you tap AI — no background chat monitoring |
| Bridge URL and token are user settings, not baked into the APK | You supply your own phone-local OpenCode Bridge; the app ships no provider key |
| `usesCleartextTraffic="true"` | Android 9+ otherwise blocks plain HTTP to `127.0.0.1:8130` |
| AI replies target the original field only | A late result can never be inserted into the wrong app |
| Suggestions hidden for `TYPE_NULL`-style editors with no cursor text | No guessing — typing stays untouched |
| `handler.postDelayed` refresh | Debounces backspace repeat and avoids UI jank |
| `<queries>` for speech intents | Without it, Android 11+ hides recognition services |
| `local.properties` git-ignored | SDK path is machine-specific |

---

## 🛠 Troubleshooting

| Symptom | Fix |
|---|---|
| Keyboard not listed | Enable it in *Settings → Input methods*, then select it in the input picker |
| MIC does nothing | Grant `RECORD_AUDIO` from the app; some services also need internet |
| "No speech recognition service" | Install/enable Google (or another) speech service; check `<queries>` |
| Translation fails | First run downloads an on-device model — keep internet on for that download |
| Suggestions never appear | Check ⋮ → *Suggestions: On*; they only show in normal QWERTY mode with a word prefix before the cursor |
| Hindi suggestions missing | Type the romanization (`namaste`, `theek`, `kya`) and look for the Devanagari variant, or start a Devanagari prefix if another IME/paste produced one |
| Theme/size changes not applied | They take effect the next time the keyboard opens (`setInputView` re-inflate) |
| AI Reply says the bridge is off | Settings → UNIVERSAL AI REPLY → enable it, paste `BRIDGE_TOKEN`, then tap **Test connection** |
| "Cleartext HTTP traffic not permitted" | Keep `usesCleartextTraffic="true"`; the default bridge URL is `http://127.0.0.1:8130/v1` |
| AI Reply finds no conversation | Enable the **UNIVERSAL AI REPLY reader** in Android accessibility settings, or paste the message into the AI panel yourself |
| Reply ready but not inserted | Tap the AI button again — a pending reply is kept when the original field lost focus |
| Key clicks unwanted | Settings → **KEY SOUND** toggle |
| Build fails | Ensure `local.properties` points `sdk.dir` at your Android SDK, Java 17 is installed |

---

<div align="center">

**Built with native Kotlin, Android SDK platform APIs, and a lot of attention to detail.**

⭐ If this helped you, star the repository.

</div>
