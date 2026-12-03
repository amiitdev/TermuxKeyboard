package com.amiitdev.termuxkeyboard

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridView
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import android.util.Log
import android.util.SparseArray
import android.view.ContextThemeWrapper
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Native, dependency-free IME. One inflated XML view, instant startup.
 * The microphone is never gated on EditorInfo.inputType / imeOptions, so it keeps
 * working inside Termux (TYPE_NULL editors).
 */
class CustomKeyboardService : InputMethodService(), RecognitionListener {

    private var root: View? = null
    private var micButton: ImageButton? = null
    private var voiceStatus: TextView? = null

    // Word suggestions: optional strip above the keys, driven by SuggestionEngine.
    private lateinit var suggestionEngine: SuggestionEngine
    private var suggestionStrip: View? = null
    private val suggestionButtons = arrayOfNulls<Button>(3)
    private var suggestionWords = emptyList<String>()

    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    private var ctrlOn = false
    private var altOn = false
    private var shiftOn = false
    private var capsLock = false
    private var lastShiftTap = 0L

    private enum class Panel { NONE, EMOJI, TRANSLATE, AI }

    private var numericMode = false
    private var panel = Panel.NONE
    /** true = the translator is showing a result; false = its text field is being typed into. */
    private var translateResultShown = false

    private lateinit var haptics: HapticEngine
    private lateinit var keySounds: KeySoundEngine

    /** All key views are looked up once; no findViewById on the typing path. */
    private val viewCache = SparseArray<View>()

    /** Suggestion/learning work runs here so it can never block character insertion. */
    private val backgroundWork: ExecutorService =
        Executors.newSingleThreadExecutor { Thread(it, "kb-background") }
    private var suggestionSeq = 0
    /** Set by separator keys; consumed by the worker that already has the text snapshot. */
    private var pendingSeparatorLearn = false

    /** Ignore post-destroy tasks instead of crashing on a rejected execution. */
    private fun runInBackground(task: Runnable) {
        try {
            backgroundWork.execute(task)
        } catch (_: Exception) {
        }
    }

    // On-device translation state
    private val translators = mutableMapOf<String, Translator>()
    private val languageCodes by lazy { resources.getStringArray(R.array.translation_codes) }
    private lateinit var translateInput: EditText
    private lateinit var translateResultView: TextView
    private lateinit var translateStatus: TextView
    private lateinit var sourceSpinner: android.widget.Spinner
    private lateinit var targetSpinner: android.widget.Spinner
    private var translatedResult = ""

    // UNIVERSAL AI REPLY state
    private lateinit var aiContextInput: EditText
    private lateinit var aiStatus: TextView
    private var aiRequestId = 0
    private var aiConnection: InputConnection? = null
    private var aiPackage: String? = null
    private var aiFieldId = 0
    private var aiInputType = 0
    private var pendingAiReply = ""

    /**
     * Identity of the input field that started the current translation. ML Kit
     * callbacks are asynchronous, so a result must be checked against these before
     * it is allowed to touch an InputConnection.
     */
    private var translationRequestId = 0
    private var translationIc: InputConnection? = null
    private var translationPackage: String? = null
    private var translationFieldId = 0
    private var translationInputType = 0
    private var translationAutoInserted = false

    /** Cancel anything in flight; call when the field, panel or app changes. */
    private fun invalidatePendingTranslation() {
        translationRequestId++
        translationIc = null
        translationAutoInserted = false
    }

    /** True only while the AI request's original field is still active. */
    private fun aiTargetStillValid(ic: InputConnection?, requestId: Int): Boolean {
        if (requestId != aiRequestId || ic == null) return false
        val current = currentInputConnection ?: return false
        if (current !== ic) return false
        val info = currentInputEditorInfo ?: return false
        return info.packageName == aiPackage &&
            info.fieldId == aiFieldId &&
            info.inputType == aiInputType
    }

    private fun setAiStatus(text: String) {
        aiStatus.text = text
        aiStatus.visibility =
            if (text.isEmpty() || compactPanels) View.GONE else View.VISIBLE
    }

    /** True only while the original field is still the active input target. */
    private fun translationTargetStillValid(ic: InputConnection?, requestId: Int): Boolean {
        if (requestId != translationRequestId || translationAutoInserted) return false
        if (ic == null) return false
        val current = currentInputConnection ?: return false
        if (current !== ic) return false
        val info = currentInputEditorInfo ?: return false
        return info.packageName == translationPackage &&
            info.fieldId == translationFieldId &&
            info.inputType == translationInputType
    }

    private val themePrefs by lazy { getSharedPreferences("keyboard_theme", Context.MODE_PRIVATE) }
    private var appliedTheme = -1
    private var appliedHeight = -1
    private var appliedWidth = -1
    private fun themeRes(): Int = when (themePrefs.getInt("theme", 0).coerceIn(0, 5)) {
        1 -> R.style.KeyboardTheme_Midnight
        2 -> R.style.KeyboardTheme_Sunset
        3 -> R.style.KeyboardTheme_Emerald
        4 -> R.style.KeyboardTheme_Sapphire
        5 -> R.style.KeyboardTheme_Ember
        else -> R.style.KeyboardTheme_Amoled
    }
    private val languageNames by lazy { resources.getStringArray(R.array.translation_languages) }
    private lateinit var translationLanguages: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var deleteRepeater: Runnable? = null

    private val letterKeys = listOf(
        R.id.keyQ to "q", R.id.keyW to "w", R.id.keyE to "e", R.id.keyR to "r",
        R.id.keyT to "t", R.id.keyY to "y", R.id.keyU to "u", R.id.keyI to "i",
        R.id.keyO to "o", R.id.keyP to "p", R.id.keyA to "a", R.id.keyS to "s",
        R.id.keyD to "d", R.id.keyF to "f", R.id.keyG to "g", R.id.keyH to "h",
        R.id.keyJ to "j", R.id.keyK to "k", R.id.keyL to "l", R.id.keyZ to "z",
        R.id.keyX to "x", R.id.keyC to "c", R.id.keyV to "v", R.id.keyB to "b",
        R.id.keyN to "n", R.id.keyM to "m"
    )

    private val symbolKeys = listOf(
        R.id.keyComma to ",", R.id.keyPeriod to "."
    )

    private val numericKeys = listOf(
        R.id.keyN1 to "1", R.id.keyN2 to "2", R.id.keyN3 to "3", R.id.keyN4 to "4",
        R.id.keyN5 to "5", R.id.keyN6 to "6", R.id.keyN7 to "7", R.id.keyN8 to "8",
        R.id.keyN9 to "9", R.id.keyN0 to "0", R.id.keyNTilde to "~", R.id.keyNGrave to "`",
        R.id.keyNPipe to "|", R.id.keyNBraceL to "{", R.id.keyNBraceR to "}",
        R.id.keyNBracketL to "[", R.id.keyNBracketR to "]", R.id.keyNParenL to "(",
        R.id.keyNParenR to ")", R.id.keyNDollar to "$", R.id.keyNAt to "@",
        R.id.keyNHash to "#", R.id.keyNPercent to "%", R.id.keyNCaret to "^",
        R.id.keyNAmp to "&", R.id.keyNStar to "*", R.id.keyNMinus to "-",
        R.id.keyNUnder to "_", R.id.keyNPlus to "+", R.id.keyNEquals to "=",
        R.id.keyNBang to "!", R.id.keyNQuestion to "?", R.id.keyNColon to ":",
        R.id.keyNSemicolon to ";", R.id.keyNApos to "'", R.id.keyNQuote to "\"",
        R.id.keyNSlash to "/", R.id.keyNBackslash to "\\", R.id.keyNLess to "<",
        R.id.keyNGreater to ">"
    )

    private val emojiValues: List<String> by lazy { resources.getStringArray(R.array.emojis).toList() }
    private var emojiGrid: GridView? = null

    /** Keycodes used when CTRL/ALT/SHIFT require a real KeyEvent instead of commitText. */
    private val keyCodes = mapOf(
        "q" to KeyEvent.KEYCODE_Q, "w" to KeyEvent.KEYCODE_W, "e" to KeyEvent.KEYCODE_E,
        "r" to KeyEvent.KEYCODE_R, "t" to KeyEvent.KEYCODE_T, "y" to KeyEvent.KEYCODE_Y,
        "u" to KeyEvent.KEYCODE_U, "i" to KeyEvent.KEYCODE_I, "o" to KeyEvent.KEYCODE_O,
        "p" to KeyEvent.KEYCODE_P, "a" to KeyEvent.KEYCODE_A, "s" to KeyEvent.KEYCODE_S,
        "d" to KeyEvent.KEYCODE_D, "f" to KeyEvent.KEYCODE_F, "g" to KeyEvent.KEYCODE_G,
        "h" to KeyEvent.KEYCODE_H, "j" to KeyEvent.KEYCODE_J, "k" to KeyEvent.KEYCODE_K,
        "l" to KeyEvent.KEYCODE_L, "z" to KeyEvent.KEYCODE_Z, "x" to KeyEvent.KEYCODE_X,
        "c" to KeyEvent.KEYCODE_C, "v" to KeyEvent.KEYCODE_V, "b" to KeyEvent.KEYCODE_B,
        "n" to KeyEvent.KEYCODE_N, "m" to KeyEvent.KEYCODE_M,
        "1" to KeyEvent.KEYCODE_1, "2" to KeyEvent.KEYCODE_2, "3" to KeyEvent.KEYCODE_3,
        "4" to KeyEvent.KEYCODE_4, "5" to KeyEvent.KEYCODE_5, "6" to KeyEvent.KEYCODE_6,
        "7" to KeyEvent.KEYCODE_7, "8" to KeyEvent.KEYCODE_8, "9" to KeyEvent.KEYCODE_9,
        "0" to KeyEvent.KEYCODE_0,
        "," to KeyEvent.KEYCODE_COMMA, "." to KeyEvent.KEYCODE_PERIOD,
        "/" to KeyEvent.KEYCODE_SLASH, "\\" to KeyEvent.KEYCODE_BACKSLASH,
        "-" to KeyEvent.KEYCODE_MINUS, "@" to KeyEvent.KEYCODE_AT,
        ";" to KeyEvent.KEYCODE_SEMICOLON, "'" to KeyEvent.KEYCODE_APOSTROPHE,
        "=" to KeyEvent.KEYCODE_EQUALS, "*" to KeyEvent.KEYCODE_STAR,
        "+" to KeyEvent.KEYCODE_PLUS, "(" to KeyEvent.KEYCODE_LEFT_BRACKET,
        ")" to KeyEvent.KEYCODE_RIGHT_BRACKET, "{" to KeyEvent.KEYCODE_LEFT_BRACKET,
        "}" to KeyEvent.KEYCODE_RIGHT_BRACKET, "[" to KeyEvent.KEYCODE_LEFT_BRACKET,
        "]" to KeyEvent.KEYCODE_RIGHT_BRACKET, "~" to KeyEvent.KEYCODE_GRAVE,
        "`" to KeyEvent.KEYCODE_GRAVE, "#" to KeyEvent.KEYCODE_POUND
    )

    override fun onCreate() {
        super.onCreate()
        haptics = HapticEngine(this)
        keySounds = KeySoundEngine(this)
        suggestionEngine = SuggestionEngine(this)
        // Load the tiny n-gram model off the main thread so typing stays responsive.
        Thread { suggestionEngine.warmUp() }.start()
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).also {
                it.setRecognitionListener(this)
            }
        }
    }

    override fun onCreateInputView(): View {
        Log.i("KBTRACE", "createInputView")
        appliedTheme = themeRes()
        val themedContext = ContextThemeWrapper(this, appliedTheme)
        val view = LayoutInflater.from(themedContext).inflate(R.layout.keyboard_view, null)
        root = view
        cacheViews(view)
        micButton = view.findViewById<ImageButton>(R.id.keyMic)
        voiceStatus = view.findViewById(R.id.voiceStatus)
        bindKeys()
        setupEmojiGrid()
        setupTranslationViews()
        setupSuggestionStrip()
        setupAiViews()
        applyResponsiveLayout(view, 0)
        watchWindowInsets(view)
        applyMode()
        setMicTint()
        return view
    }

    /** Applies the settings sliders to the keypad keys only; toolbar and action row stay fixed. */
    private fun applyKeyboardSize(view: View) {
        val prefs = getSharedPreferences("keyboard_size", Context.MODE_PRIVATE)
        val heightDp = prefs.getInt("key_height_dp", DEFAULT_KEY_HEIGHT_DP)
            .coerceIn(MIN_KEY_HEIGHT_DP, MAX_KEY_HEIGHT_DP)
        val widthPct = prefs.getInt("keyboard_width_pct", 100).coerceIn(70, 100)
        appliedHeight = heightDp
        appliedWidth = widthPct

        val density = resources.displayMetrics.density
        val heightPx = (heightDp * density).toInt()
        fun resizeAll(v: View) {
            if (v is Button) v.layoutParams.height = heightPx
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) resizeAll(v.getChildAt(i))
            }
        }
        val keypad = view.findViewById<View>(R.id.keypadArea)
        resizeAll(keypad)

        // Narrow only the keypad. The toolbar and the bottom action row stay full width.
        val side = (resources.displayMetrics.widthPixels * (100 - widthPct) / 200f).toInt()
        keypad.setPadding(side, keypad.paddingTop, side, keypad.paddingBottom)
    }

    // -------------------------------------------------- responsive geometry
    //
    // Nothing here uses a fixed dp height. Key width comes from the width the IME
    // actually has (a ten-column row always fills it), key height is derived from
    // that width and then capped by a height budget, so the board can never clip
    // on a short window (landscape, small screens, split screen). Toolbar height,
    // suggestion strip, row gaps and the navigation-bar inset are sized
    // independently, because they are what made the old board so tall.

    private data class KbMetrics(
        val keyPx: Int,
        val numericKeyPx: Int,
        val toolbarPx: Int,
        val suggestionPx: Int,
        val gapPx: Int,
        val emojiGridPx: Int,
        val showSuggestions: Boolean,
        val widthPct: Int
    )

    private var metrics: KbMetrics? = null
    private var appliedBottomInset = -1
    /** True while the short landscape layout is in use for the big panels. */
    private var compactPanels = false

    private fun dp(value: Float): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    /** Display size in dp; rotation, split screen and density changes are honoured. */
    @Suppress("DEPRECATION")
    private fun windowSizeDp(): Pair<Float, Float> {
        val dm = resources.displayMetrics
        val density = if (dm.density > 0f) dm.density else 1f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                val bounds = wm.currentWindowMetrics.bounds
                if (bounds.width() > 0 && bounds.height() > 0) {
                    return bounds.width() / density to bounds.height() / density
                }
            } catch (_: Exception) {
            }
        }
        return dm.widthPixels / density to dm.heightPixels / density
    }

    private fun computeMetrics(bottomInsetPx: Int): KbMetrics {
        val density = resources.displayMetrics.density.let { if (it > 0f) it else 1f }
        val (winWidthDp, winHeightDp) = windowSizeDp()
        val portrait = winHeightDp >= winWidthDp

        val prefs = getSharedPreferences("keyboard_size", Context.MODE_PRIVATE)
        val prefKeyDp = prefs.getInt("key_height_dp", DEFAULT_KEY_HEIGHT_DP)
            .coerceIn(MIN_KEY_HEIGHT_DP, MAX_KEY_HEIGHT_DP)
        val widthPct = prefs.getInt("keyboard_width_pct", 100).coerceIn(70, 100)

        val gapDp = if (portrait) 4f else 3f
        val toolbarDp = if (portrait) 44f else 40f
        val suggestionDp = if (portrait) 32f else 28f
        val paddingDp = 2f + 3f              // root top + bottom padding
        val insetDp = bottomInsetPx / density

        // Four key rows means four gaps (toolbar->q, q->a, a->z, z->action); a
        // visible suggestion strip adds its own height and one more gap.
        fun chromeDp(withSuggestions: Boolean): Float =
            paddingDp + insetDp + toolbarDp + 4 * gapDp +
                (if (withSuggestions) suggestionDp + gapDp else 0f)

        // Height that keeps a 30dp-wide key from looking like a rail, and the
        // share of the window the whole board is allowed to occupy.
        val byWidthDp = winWidthDp * widthPct / 100f / 10f * 1.35f
        val budgetDp = if (portrait) {
            minOf(winHeightDp * 0.40f, 300f)
        } else {
            minOf(winHeightDp * 0.66f, 240f)
        }
        val floorDp = if (portrait) 38f else 30f

        var showSuggestions = true
        var keyDp = minOf(prefKeyDp.toFloat(), byWidthDp, (budgetDp - chromeDp(true)) / 4f)
        if (keyDp < floorDp) {
            // The strip is the first thing to give up space on a short window.
            showSuggestions = false
            keyDp = minOf(prefKeyDp.toFloat(), byWidthDp, (budgetDp - chromeDp(false)) / 4f)
        }
        // Landscape panels (translator, AI) share the window with the keys.
        if (!portrait && panel != Panel.NONE) keyDp = minOf(keyDp, 24f)
        keyDp = keyDp.coerceIn(floorDp, MAX_KEY_HEIGHT_DP.toFloat())

        // Symbol mode has four rows plus the action row; shrink each row so the
        // total matches QWERTY and the board never jumps taller.
        val numericKeyDp = ((3f * keyDp - gapDp) / 4f).coerceAtLeast(24f)
        // The emoji tray replaces the keys, so it is sized to exactly the same
        // height as the key block: switching to emoji never makes the board jump.
        val emojiGridDp = (4f * keyDp + 4f * gapDp - 57f).coerceIn(110f, 240f)

        return KbMetrics(
            keyPx = dp(keyDp),
            numericKeyPx = dp(numericKeyDp),
            toolbarPx = dp(toolbarDp),
            suggestionPx = dp(suggestionDp),
            gapPx = dp(gapDp),
            emojiGridPx = dp(emojiGridDp),
            showSuggestions = showSuggestions,
            widthPct = widthPct
        )
    }

    /**
     * Re-measures the whole board from the current window. Safe to call as often
     * as needed (rotation, density change, inset change, panel change): it only
     * touches layout parameters, so panel state and suggestions survive.
     */
    private fun applyResponsiveLayout(view: View, bottomInsetPx: Int) {
        appliedBottomInset = bottomInsetPx
        val m = computeMetrics(bottomInsetPx)
        Log.i("KBTRACE", "layout win=${windowSizeDp()} inset=$bottomInsetPx key=${m.keyPx} width=${m.widthPct}")
        metrics = m
        val prefs = getSharedPreferences("keyboard_size", Context.MODE_PRIVATE)
        appliedHeight = prefs.getInt("key_height_dp", DEFAULT_KEY_HEIGHT_DP)
            .coerceIn(MIN_KEY_HEIGHT_DP, MAX_KEY_HEIGHT_DP)
        appliedWidth = m.widthPct

        view.setPadding(dp(3f), dp(2f), dp(3f), dp(3f) + bottomInsetPx)

        // Only the key grid is narrowed by the width setting; the toolbar stays
        // full width. Applying it here keeps every key row aligned with the
        // bottom action row.
        val side = (resources.displayMetrics.widthPixels * (100 - m.widthPct) / 200)
        view.findViewById<View>(R.id.keyboardContent).setPadding(side, 0, side, 0)

        val toolbar = view.findViewById<ViewGroup>(R.id.toolbarRow)
        toolbar.layoutParams.height = m.toolbarPx
        fillChildren(toolbar)

        val strip = view.findViewById<ViewGroup>(R.id.suggestionStrip)
        strip.layoutParams.height = m.suggestionPx
        (strip.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin = m.gapPx
        fillChildren(strip)

        setRow(view, R.id.rowQ, m.keyPx, m.gapPx)
        setRow(view, R.id.rowA, m.keyPx, m.gapPx)
        setRow(view, R.id.rowZ, m.keyPx, m.gapPx)
        setRow(view, R.id.rowAction, m.keyPx, m.gapPx)
        setRow(view, R.id.numRow1, m.numericKeyPx, m.gapPx)
        setRow(view, R.id.numRow2, m.numericKeyPx, m.gapPx)
        setRow(view, R.id.numRow3, m.numericKeyPx, m.gapPx)
        setRow(view, R.id.numRow4, m.numericKeyPx, m.gapPx)

        // The emoji tray replaces the keys, so it gets the same height budget.
        view.findViewById<View>(R.id.emojiGrid).layoutParams.height = m.emojiGridPx

        val (winW, winH) = windowSizeDp()
        applyPanelMetrics(view, winH >= winW)

        view.requestLayout()
    }

    /**
     * Landscape cannot fit the full-height translator / AI panels plus four key
     * rows, so those panels get compact rows on a short window. Nothing is
     * hidden: every control keeps its touch target.
     */
    private fun applyPanelMetrics(view: View, portrait: Boolean) {
        compactPanels = !portrait
        Log.i("KBTRACE", "panelMetrics portrait=$portrait status=${view.findViewById<View>(R.id.translateStatus)?.visibility}")
        val rowPx = dp(if (portrait) 44f else 30f)
        val inputPx = dp(if (portrait) 48f else 34f)
        val gapPx = dp(if (portrait) 6f else 3f)
        val panels = intArrayOf(R.id.translationPanel, R.id.aiPanel)
        panels.forEach { panelId ->
            val panel = view.findViewById<ViewGroup>(panelId) ?: return@forEach
            val stack = ArrayDeque<View>()
            for (i in 0 until panel.childCount) stack.add(panel.getChildAt(i))
            while (stack.isNotEmpty()) {
                val node = stack.removeLast()
                if (node is EditText) {
                    if (node.layoutParams.height != inputPx) node.layoutParams.height = inputPx
                } else if (node is Button || node is android.widget.Spinner) {
                    if (node.layoutParams.height != rowPx) node.layoutParams.height = rowPx
                }
                if (node.id == R.id.translateStatus || node.id == R.id.aiStatus) {
                    node.visibility = if (portrait) View.VISIBLE else View.GONE
                }
                val lp = node.layoutParams
                if (lp is ViewGroup.MarginLayoutParams &&
                    lp.topMargin in dp(3f)..dp(6f) && lp.topMargin != gapPx
                ) {
                    lp.topMargin = gapPx
                    node.layoutParams = lp
                }
                if (node is ViewGroup) {
                    for (i in 0 until node.childCount) stack.add(node.getChildAt(i))
                }
            }
        }
    }

    /** Buttons fill their row exactly; non-button children (dividers) keep their size. */
    private fun fillChildren(group: ViewGroup) {
        val fill = ViewGroup.LayoutParams.MATCH_PARENT
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child is Button || child is ImageButton) {
                if (child.layoutParams.height != fill) child.layoutParams.height = fill
            }
        }
    }

    private fun setRow(view: View, id: Int, heightPx: Int, gapPx: Int) {
        val row = view.findViewById<ViewGroup>(id) ?: return
        val params = row.layoutParams as ViewGroup.MarginLayoutParams
        if (params.height != heightPx || params.topMargin != gapPx) {
            params.height = heightPx
            params.topMargin = gapPx
            row.layoutParams = params
        }
        fillChildren(row)
    }

    /**
     * The IME window is drawn edge to edge, so the navigation / gesture area has
     * to be reserved by the keyboard itself. The inset is only applied when the
     * window really reaches the bottom of the display; when the platform already
     * placed the IME above the navigation bar nothing is added (no double padding).
     */
    private fun displayBottomInsetPx(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0
        return try {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm.currentWindowMetrics.windowInsets.getInsets(
                WindowInsets.Type.navigationBars() or
                    WindowInsets.Type.mandatorySystemGestures()
            ).bottom
        } catch (_: Exception) {
            0
        }
    }

    private fun currentBottomInset(view: View): Int {
        if (view.height == 0) return 0
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val displayBottom = resources.displayMetrics.heightPixels
        // Not touching the bottom of the display: the platform already reserved
        // the navigation bar, nothing to add.
        if (loc[1] + view.height < displayBottom - 2) return 0
        val reported = displayBottomInsetPx()
        if (reported > 0) return reported
        // Gesture navigation does not expose its handle as a window inset on every
        // device (it reports zero here), so keep a thin strip free for it. In
        // landscape the handle sits on a side edge, not under the keyboard.
        val (winW, winH) = windowSizeDp()
        return if (winH >= winW) dp(GESTURE_STRIP_DP) else 0
    }

    /**
     * Watches the laid-out window and re-measures whenever the reserved bottom
     * inset changes (navigation mode switch, rotation, multi-window resize).
     */
    private fun watchWindowInsets(view: View) {
        view.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v.height == 0) return@addOnLayoutChangeListener
            val inset = currentBottomInset(v)
            if (inset != appliedBottomInset) applyResponsiveLayout(v, inset)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Log.i("KBTRACE", "configChanged win=${windowSizeDp()}")
        // Rotation / display-size change: re-measure in place instead of rebuilding,
        // so the open panel and the suggestion state are kept.
        root?.let { applyResponsiveLayout(it, currentBottomInset(it)) }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        Log.i("KBTRACE", "startInputView restarting=$restarting panel=$panel win=${windowSizeDp()}")
        invalidatePendingTranslation()
        aiRequestId++
        pendingAiReply = ""
        haptics.refreshSystemSetting()
        val sizePrefs = getSharedPreferences("keyboard_size", Context.MODE_PRIVATE)
        val height = sizePrefs.getInt("key_height_dp", DEFAULT_KEY_HEIGHT_DP)
            .coerceIn(MIN_KEY_HEIGHT_DP, MAX_KEY_HEIGHT_DP)
        val width = sizePrefs.getInt("keyboard_width_pct", 100).coerceIn(70, 100)
        if (themeRes() != appliedTheme || height != appliedHeight || width != appliedWidth) {
            setInputView(onCreateInputView())
        }
        // TYPE_NULL (Termux) and imeOptions are deliberately ignored.
        micButton?.isEnabled = true
        micButton?.visibility = View.VISIBLE
        micButton?.isSelected = listening
        setMicTint()
        voiceStatus?.visibility = if (listening) View.VISIBLE else View.GONE
        scheduleSuggestionRefresh()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        stopDeleteRepeat()
        invalidatePendingTranslation()
        aiRequestId++
        pendingAiReply = ""
        if (listening) {
            listening = false
            try {
                recognizer?.stopListening()
            } catch (_: Exception) {
            }
        }
        resetVoiceUi()
        suggestionSeq++
        suggestionWords = emptyList()
        updateSuggestionUi()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        stopDeleteRepeat()
        invalidatePendingTranslation()
        aiRequestId++
        pendingAiReply = ""
        handler.removeCallbacksAndMessages(null)
        backgroundWork.shutdownNow()
        keySounds.release()
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------ keys

    /** Index every view with an ID once, so key handling is a single map lookup. */
    private fun cacheViews(v: View) {
        if (v.id != View.NO_ID) viewCache.put(v.id, v)
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) cacheViews(v.getChildAt(i))
        }
    }

    private fun btn(id: Int): Button = viewCache.get(id) as Button

    private fun view(id: Int): View = viewCache.get(id)

    /**
     * Commit on ACTION_DOWN: the character is inserted the instant the finger lands,
     * not when it lifts. Feedback runs *after* the commit so it can never add latency.
     * ACTION_UP / CANCEL only clear the pressed state — the action is never repeated.
     */
    private fun installKey(
        v: View,
        kind: HapticEngine.Kind = HapticEngine.Kind.NORMAL,
        action: (View) -> Unit
    ) {
        // Accessibility (TalkBack) activation path. Touch never reaches this listener:
        // the OnTouchListener below consumes ACTION_UP, so there is no duplicate input.
        v.setOnClickListener { action(v) }
        v.setOnTouchListener { target, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    target.isPressed = true
                    action(target)
                    haptics.tap(kind)
                    keySounds.play()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    target.isPressed = false
                    true
                }
                else -> true // ACTION_MOVE / secondary pointers: keep the gesture, no new input
            }
        }
    }

    private fun bindKeys() {
        (letterKeys + symbolKeys + numericKeys).forEach { (id, ch) ->
            installKey(btn(id)) { typeText(ch) }
        }
        installKey(btn(R.id.keySpace)) { typeText(" ") }
        installKey(btn(R.id.keyShift), HapticEngine.Kind.SPECIAL) { onShiftTap() }

        // Termux executes a command on a raw ENTER key event. While the translator's
        // field is being edited, the same key inserts a line break in that field.
        installKey(btn(R.id.keyEnter), HapticEngine.Kind.STRONG) {
            if (typingInTranslator()) insertIntoTranslator("\n")
            else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
        setupBackspace()

        // Utility toolbar.
        micButton?.let { installKey(it, HapticEngine.Kind.SPECIAL) { toggleListening() } }
        installKey(btn(R.id.toolGrid), HapticEngine.Kind.SPECIAL) { showMoreMenu(it) }
        installKey(btn(R.id.toolMore), HapticEngine.Kind.SPECIAL) { showMoreMenu(it) }
        installKey(btn(R.id.toolClipboard), HapticEngine.Kind.SPECIAL) { pasteClipboard() }
        installKey(btn(R.id.toolEmoji), HapticEngine.Kind.SPECIAL) {
            panel = if (panel == Panel.EMOJI) Panel.NONE else Panel.EMOJI
            applyMode()
        }
        installKey(btn(R.id.emojiClose), HapticEngine.Kind.SPECIAL) {
            panel = Panel.NONE
            applyMode()
        }
        installKey(btn(R.id.toolGif), HapticEngine.Kind.SPECIAL) {
            openUrl("https://giphy.com")
        }
        installKey(btn(R.id.toolTranslate), HapticEngine.Kind.SPECIAL) {
            if (panel == Panel.TRANSLATE) {
                panel = Panel.NONE
            } else {
                panel = Panel.TRANSLATE
                translateResultShown = false
            }
            applyMode()
            if (panel == Panel.TRANSLATE) prefillTranslationInput()
        }
        installKey(btn(R.id.toolAiReply), HapticEngine.Kind.SPECIAL) { aiReply() }
        installKey(btn(R.id.toolSettings), HapticEngine.Kind.SPECIAL) { openSettings() }
        installKey(btn(R.id.keyNumeric), HapticEngine.Kind.SPECIAL) {
            numericMode = !numericMode
            applyMode()
        }
        installKey(btn(R.id.keyDismiss), HapticEngine.Kind.SPECIAL) { hideKeyboard() }

        bindTranslationButtons()
        bindAiButtons()
    }

    /** Scrollable emoji tray: selecting an emoji inserts it and keeps the tray open. */
    private fun setupEmojiGrid() {
        val grid = root!!.findViewById<GridView>(R.id.emojiGrid)
        emojiGrid = grid
        grid.adapter = object : BaseAdapter() {
            override fun getCount(): Int = emojiValues.size
            override fun getItem(position: Int): String = emojiValues[position]
            override fun getItemId(position: Int): Long = position.toLong()

            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val cell = (convertView as? TextView) ?: TextView(this@CustomKeyboardService).apply {
                    gravity = Gravity.CENTER
                    textSize = 26f
                    setTextColor(Color.WHITE)
                    setBackgroundResource(R.drawable.key_bg)
                }
                cell.text = emojiValues[position]
                return cell
            }
        }
        grid.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
            currentInputConnection?.commitText(emojiValues[position], 1)
            haptics.tap(HapticEngine.Kind.NORMAL)
            keySounds.play()
        }
    }

    /** Three tappable word completions above the keys. No effect on other panels. */
    private fun setupSuggestionStrip() {
        suggestionStrip = root!!.findViewById(R.id.suggestionStrip)
        suggestionButtons[0] = root!!.findViewById(R.id.suggestion1)
        suggestionButtons[1] = root!!.findViewById(R.id.suggestion2)
        suggestionButtons[2] = root!!.findViewById(R.id.suggestion3)
        suggestionButtons.forEachIndexed { index, button ->
            button?.let { b ->
                installKey(b) { suggestionWords.getOrNull(index)?.let(::applySuggestion) }
            }
        }
    }

    private fun setupAiViews() {
        aiContextInput = root!!.findViewById(R.id.aiContextInput)
        aiStatus = root!!.findViewById(R.id.aiStatus)
    }

    private fun bindAiButtons() {
        btn(R.id.aiClose).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            panel = Panel.NONE
            applyMode()
        }
        btn(R.id.aiAsk).setOnClickListener {
            haptics.tap(HapticEngine.Kind.STRONG)
            val text = aiContextInput.text.toString().trim()
            if (text.isEmpty()) {
                setAiStatus("Type or paste a message first")
            } else {
                startAiGeneration("[USER selected context]\n$text", "manual-context")
            }
        }
    }

    // ------------------------------------------------------- on-device translate

    private fun setupTranslationViews() {
        translateInput = root!!.findViewById(R.id.translateInput)
        translateResultView = root!!.findViewById(R.id.translateResult)
        translateStatus = root!!.findViewById(R.id.translateStatus)
        sourceSpinner = root!!.findViewById(R.id.spinnerSource)
        targetSpinner = root!!.findViewById(R.id.spinnerTarget)
        translationLanguages = root!!.findViewById(R.id.translationLanguages)

        val adapter = ArrayAdapter(
            ContextThemeWrapper(this, themeRes()),
            R.layout.spinner_item, languageNames
        )
        adapter.setDropDownViewResource(R.layout.spinner_dropdown_item)
        sourceSpinner.adapter = adapter
        targetSpinner.adapter = adapter
        sourceSpinner.setSelection(0) // English
        targetSpinner.setSelection(1) // Hindi
        updateLanguageLabel()

        val clearResult = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, p: Int, id: Long) {
                invalidatePendingTranslation()
                translatedResult = ""
                translateResultView.text = ""
                updateLanguageLabel()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        sourceSpinner.onItemSelectedListener = clearResult
        targetSpinner.onItemSelectedListener = clearResult
    }

    private fun updateLanguageLabel() {
        val from = languageNames.getOrNull(sourceSpinner.selectedItemPosition).orEmpty()
        val to = languageNames.getOrNull(targetSpinner.selectedItemPosition).orEmpty()
        translationLanguages.text = "$from  \u2192  $to"
    }

    private fun bindTranslationButtons() {
        btn(R.id.translateClose).setOnClickListener { closeTranslator() }
        btn(R.id.translateCloseResult).setOnClickListener { closeTranslator() }
        btn(R.id.translateSwap).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            val from = sourceSpinner.selectedItemPosition
            sourceSpinner.setSelection(targetSpinner.selectedItemPosition)
            targetSpinner.setSelection(from)
        }
        btn(R.id.translatePaste).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .primaryClip?.getItemAt(0)?.text?.toString()
            if (clip.isNullOrEmpty()) {
                setTranslateStatus("Clipboard is empty")
            } else {
                translateInput.setText(clip)
                translateInput.setSelection(translateInput.text.length)
            }
        }
        btn(R.id.translateFromSelection).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            val selected = currentInputConnection?.getSelectedText(0)?.toString().orEmpty()
            if (selected.isEmpty()) {
                setTranslateStatus("No text selected in the app")
            } else {
                translateInput.setText(selected)
                translateInput.setSelection(translateInput.text.length)
            }
        }
        // The field is edited with the normal keys, so it needs its own delete key.
        btn(R.id.translateBackspace).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            deleteInTranslator()
        }
        btn(R.id.translateEdit).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            invalidatePendingTranslation()
            translateResultShown = false
            applyMode()
            translateInput.requestFocus()
            translateInput.setSelection(translateInput.text.length)
        }
        btn(R.id.translateGo).setOnClickListener {
            haptics.tap(HapticEngine.Kind.STRONG)
            translateNow()
        }
        btn(R.id.translateCopy).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            copyTranslation()
        }
        btn(R.id.translateInsert).setOnClickListener {
            haptics.tap(HapticEngine.Kind.STRONG)
            insertTranslation()
        }
    }

    private fun closeTranslator() {
        haptics.tap(HapticEngine.Kind.SPECIAL)
        invalidatePendingTranslation()
        panel = Panel.NONE
        translateResultShown = false
        applyMode()
    }

    private fun prefillTranslationInput() {
        translateResultShown = false
        val selected = currentInputConnection?.getSelectedText(0)?.toString().orEmpty()
        if (selected.isNotEmpty()) {
            translateInput.setText(selected)
        } else {
            val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .primaryClip?.getItemAt(0)?.text?.toString()
            if (!clip.isNullOrEmpty()) translateInput.setText(clip)
        }
        translateInput.setSelection(translateInput.text.length)
        translateInput.requestFocus()
        setTranslateStatus("Type below, or paste / dictate, then tap TRANSLATE")
    }

    private fun setTranslateStatus(text: String) {
        Log.i("KBTRACE", "setStatus '$text' compact=$compactPanels")
        translateStatus.text = text
        translateStatus.visibility =
            if (text.isEmpty() || compactPanels) View.GONE else View.VISIBLE
    }

    @Suppress("DEPRECATION")
    private fun translateNow() {
        val text = translateInput.text.toString().trim()
        if (text.isEmpty()) {
            setTranslateStatus("Enter some text first")
            return
        }
        val source = languageCodes.getOrNull(sourceSpinner.selectedItemPosition) ?: "en"
        val target = languageCodes.getOrNull(targetSpinner.selectedItemPosition) ?: "hi"
        if (source == target) {
            setTranslateStatus("Pick two different languages")
            return
        }

        // Invalidate any earlier request and capture the exact field that initiated
        // this one. Every asynchronous callback is checked against this identity.
        val requestId = ++translationRequestId
        translationAutoInserted = false
        val targetIc = currentInputConnection
        translationIc = targetIc
        val info = currentInputEditorInfo
        translationPackage = info?.packageName
        translationFieldId = info?.fieldId ?: 0
        translationInputType = info?.inputType ?: 0
        val autoInsert = getSharedPreferences(TranslationSettings.PREFS, Context.MODE_PRIVATE)
            .getBoolean(
                TranslationSettings.KEY_AUTO_INSERT,
                TranslationSettings.DEFAULT_AUTO_INSERT
            )

        translatedResult = ""
        translateResultView.text = ""
        val key = "$source-$target"
        val translator = translators.getOrPut(key) {
            Translation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(source)
                    .setTargetLanguage(target)
                    .build()
            )
        }
        setTranslateStatus("Preparing on-device model\u2026")
        translator.downloadModelIfNeeded()
            .addOnSuccessListener {
                if (requestId != translationRequestId) return@addOnSuccessListener
                setTranslateStatus("Translating on device\u2026")
                translator.translate(text)
                    .addOnSuccessListener { result ->
                        if (requestId != translationRequestId) return@addOnSuccessListener
                        onTranslationResult(requestId, autoInsert, targetIc, result)
                    }
                    .addOnFailureListener { e ->
                        if (requestId != translationRequestId) return@addOnFailureListener
                        setTranslateStatus("Translation failed: ${e.message}")
                    }
            }
            .addOnFailureListener { e ->
                if (requestId != translationRequestId) return@addOnFailureListener
                setTranslateStatus("Model download failed: ${e.message}")
            }
    }

    /**
     * Handles a completed, non-stale result: insert into the field that initiated the
     * request (Auto Insert) or keep the result visible for COPY / INSERT / EDIT.
     */
    private fun onTranslationResult(
        requestId: Int,
        autoInsert: Boolean,
        targetIc: InputConnection?,
        result: String
    ) {
        if (requestId != translationRequestId || translationAutoInserted) return
        if (result.isBlank()) {
            translatedResult = ""
            translateResultView.text = ""
            setTranslateStatus("Translation returned no text")
            return
        }
        // Keep the full result even when auto-insert is not possible, so it can
        // still be copied or inserted manually.
        translatedResult = result
        translateResultView.text = result
        translateResultShown = true

        if (!autoInsert) {
            applyMode()
            setTranslateStatus("Done \u2014 copy, insert or edit the text")
            return
        }
        if (targetIc == null) {
            applyMode()
            setTranslateStatus("No input field focused \u2014 translation kept for copying")
            return
        }
        if (!translationTargetStillValid(targetIc, requestId)) {
            applyMode()
            setTranslateStatus("Input field changed \u2014 translation kept for copying")
            return
        }
        try {
            val selected = targetIc.getSelectedText(0)?.toString().orEmpty()
            // Insert at the cursor; only an explicit selection is replaced. Text
            // before and after the cursor is never cleared or overwritten.
            targetIc.commitText(result, if (selected.isEmpty()) 1 else selected.length)
            translationAutoInserted = true
            panel = Panel.NONE
            translateResultShown = false
            applyMode()
            setTranslateStatus("")
        } catch (e: Exception) {
            applyMode()
            setTranslateStatus("Could not insert translation: ${e.message}")
        }
    }

    private fun copyTranslation() {
        if (translatedResult.isEmpty()) {
            setTranslateStatus("Nothing to copy yet")
            return
        }
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("translation", translatedResult))
        setTranslateStatus("Copied to clipboard")
    }

    private fun insertTranslation() {
        if (translatedResult.isEmpty()) {
            setTranslateStatus("Nothing to insert yet")
            return
        }
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        // Replace the current selection when there is one, otherwise insert at cursor.
        ic.commitText(translatedResult, if (selected.isEmpty()) 1 else selected.length)
        setTranslateStatus("Inserted into the app")
    }

    // ------------------------------------------------------ universal AI reply

    private fun aiPrefs() = getSharedPreferences(AiReplySettings.PREFS, Context.MODE_PRIVATE)

    /** One tap: extract context, generate through the existing bridge, insert. */
    private fun aiReply() {
        if (pendingAiReply.isNotEmpty()) {
            insertAiReply(pendingAiReply, aiRequestId, aiConnection)
            return
        }
        if (!aiPrefs().getBoolean(AiReplySettings.KEY_ENABLED, AiReplySettings.DEFAULT_ENABLED)) {
            Toast.makeText(this, "OpenCode Bridge is off — enable it in keyboard settings",
                Toast.LENGTH_SHORT).show()
            return
        }

        val service = UniversalAiReplyService.instance
        val extracted = try {
            service?.extractConversation()
        } catch (_: Exception) {
            null
        }
        val incoming = extracted?.lastIncoming
        if (incoming != null) {
            val sb = StringBuilder()
            extracted.messages.forEach { m ->
                val who = if (m.incoming) m.sender?.let { "$it: " }.orEmpty() else "You: "
                sb.append(if (m.incoming) "[INCOMING] " else "[OUTGOING] ")
                    .append(who).append(m.text).append('\n')
            }
            startAiGeneration(sb.toString(), "conversation in ${extracted.packageName}")
            return
        }

        // Fallback 1: text the user selected in the current app.
        val selected = try {
            currentInputConnection?.getSelectedText(0)?.toString()?.trim().orEmpty()
        } catch (_: Exception) {
            ""
        }
        if (!selected.isNullOrEmpty()) {
            startAiGeneration("[SELECTED TEXT]\n$selected", "selected text in the focused app")
            return
        }

        // Fallback 2: explicit manual context. Never invent message content.
        panel = Panel.AI
        applyMode()
        aiContextInput.requestFocus()
        setAiStatus(if (service == null)
            "Enable the UNIVERSAL AI REPLY reader in keyboard Settings"
        else
            "No accessible conversation found — paste the message below")
    }

    private fun startAiGeneration(contextText: String, source: String) {
        val prefs = aiPrefs()
        if (!prefs.getBoolean(AiReplySettings.KEY_ENABLED, AiReplySettings.DEFAULT_ENABLED)) {
            Toast.makeText(this, "OpenCode Bridge is off", Toast.LENGTH_SHORT).show()
            return
        }
        val requestId = ++aiRequestId
        aiConnection = currentInputConnection
        val info = currentInputEditorInfo
        aiPackage = info?.packageName
        aiFieldId = info?.fieldId ?: 0
        aiInputType = info?.inputType ?: 0

        if (aiConnection == null) {
            setAiStatus("No input field is focused")
            Toast.makeText(this, "No input field is focused", Toast.LENGTH_SHORT).show()
            return
        }
        setAiStatus("Generating reply with OpenCode Bridge\u2026")
        Toast.makeText(this, "Generating AI reply\u2026", Toast.LENGTH_SHORT).show()

        val url = prefs.getString(AiReplySettings.KEY_BRIDGE_URL, AiReplySettings.DEFAULT_URL)
            .orEmpty()
        val token = prefs.getString(AiReplySettings.KEY_BRIDGE_TOKEN, "").orEmpty()
        val model = prefs.getString(AiReplySettings.KEY_MODEL, AiReplySettings.DEFAULT_MODEL)
            .orEmpty()
        val style = when (prefs.getInt(AiReplySettings.KEY_STYLE, AiReplySettings.DEFAULT_STYLE)) {
            1 -> "professional and concise"
            2 -> "friendly and warm"
            3 -> "very short (1-2 sentences)"
            4 -> "detailed and helpful"
            else -> "casual and natural"
        }
        val custom = prefs.getString(AiReplySettings.KEY_CUSTOM, AiReplySettings.DEFAULT_CUSTOM)
            .orEmpty()
        val system = "You are UNIVERSAL AI REPLY, a writing assistant inside an Android " +
            "keyboard. Write the message the user should send next. Match the language " +
            "and tone of the incoming message. Be $style. " +
            "Never claim to know anything outside the supplied context. " +
            "Output only the reply text — no quotes, no labels, no explanation." +
            if (custom.isBlank()) "" else " Extra instructions: $custom"
        val user = "Source: $source\nConversation context (may be partial):\n$contextText\n\nReply now:"
        val conversationId = "ai-reply:$aiPackage:$aiFieldId"

        runInBackground {
            try {
                val reply = OpenCodeBridgeClient.generate(
                    url, token, model, system, user, conversationId
                )
                handler.post { onAiGenerated(requestId, reply) }
            } catch (e: Exception) {
                handler.post {
                    if (requestId == aiRequestId) {
                        setAiStatus("AI failed: ${e.message}")
                        Toast.makeText(this, "AI failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun onAiGenerated(requestId: Int, reply: String) {
        if (requestId != aiRequestId || reply.isBlank()) return
        UniversalAiReplyService.rememberReply(reply) // don't treat our reply as a new message
        if (aiTargetStillValid(aiConnection, requestId)) {
            insertAiReply(reply, requestId, aiConnection)
        } else {
            pendingAiReply = reply
            panel = Panel.NONE
            applyMode()
            Toast.makeText(this, "Reply ready — tap AI again to insert", Toast.LENGTH_LONG).show()
        }
    }

    private fun insertAiReply(reply: String, requestId: Int, ic: InputConnection?) {
        if (!aiTargetStillValid(ic, requestId)) {
            pendingAiReply = reply
            Toast.makeText(this, "Original field changed — reply kept for manual insert",
                Toast.LENGTH_LONG).show()
            return
        }
        try {
            val selected = ic!!.getSelectedText(0)?.toString().orEmpty()
            // Insert at cursor / replace only an explicit selection. Draft text is preserved.
            ic.commitText(reply, if (selected.isEmpty()) 1 else selected.length)
            pendingAiReply = ""
            panel = Panel.NONE
            applyMode()
            setAiStatus("")
        } catch (e: Exception) {
            pendingAiReply = reply
            Toast.makeText(this, "Could not insert reply: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun typeText(base: String) {
        val text = if (shiftOn && base.length == 1 && base[0].isLetter()) {
            base.uppercase(Locale.ROOT)
        } else {
            base
        }
        // While a keyboard-owned field is open the same keys edit that field instead.
        if (typingInTranslator()) {
            insertIntoTranslator(text)
            if (shiftOn && !capsLock) setShift(false)
            return
        }
        if (typingInAi()) {
            insertIntoAi(text)
            if (shiftOn && !capsLock) setShift(false)
            return
        }
        val ic = currentInputConnection ?: return

        // The commit happens FIRST. Everything below is optional and can never
        // hold up the character the user is typing.
        val meta = metaState()
        val code = keyCodes[base]
        // SHIFT is applied by uppercasing the text above. Sending a shifted KeyEvent
        // for a symbol would transform it (e.g. "(" into "{"), so only CTRL/ALT
        // shortcuts need a real key event.
        if ((ctrlOn || altOn) && code != null) {
            sendMetaKey(ic, code, meta)
        } else {
            ic.commitText(text, 1)
        }

        // One-shot SHIFT releases after a letter; caps lock (double tap) stays on.
        if (shiftOn && !capsLock) setShift(false)
        // A word ending on a separator is the one worth remembering. The worker
        // reuses its snapshot for this, so no extra binder call happens here.
        if (base.length == 1 && !base[0].isLetter()) pendingSeparatorLearn = true
        scheduleSuggestionRefresh()
    }

    /** True while the translator's text field is the thing being typed into. */
    private fun typingInTranslator(): Boolean =
        panel == Panel.TRANSLATE && !translateResultShown

    /** True while the AI Reply manual-context field is being typed into. */
    private fun typingInAi(): Boolean = panel == Panel.AI

    private fun insertIntoAi(text: String) {
        val et = aiContextInput
        val start = minOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
        val end = maxOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
        et.text.replace(start, end, text)
        et.setSelection((start + text.length).coerceAtMost(et.text.length))
    }

    private fun deleteInAi() {
        val et = aiContextInput
        val start = minOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
        val end = maxOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
        if (start != end) {
            et.text.delete(start, end)
            et.setSelection(start.coerceAtMost(et.text.length))
        } else if (start > 0) {
            et.text.delete(start - 1, start)
            et.setSelection(start - 1)
        }
    }

    private fun insertIntoTranslator(text: String) {
        val et = translateInput
        val start = minOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
        val end = maxOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
        et.text.replace(start, end, text)
        et.setSelection((start + text.length).coerceAtMost(et.text.length))
    }

    private fun deleteInTranslator() {
        val et = translateInput
        val start = minOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
        val end = maxOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
        if (start != end) {
            et.text.delete(start, end)
            et.setSelection(start.coerceAtMost(et.text.length))
        } else if (start > 0) {
            et.text.delete(start - 1, start)
            et.setSelection(start - 1)
        }
    }

    /** Single tap = one-shot SHIFT, double tap = caps lock for continuous capitals. */
    private fun onShiftTap() {
        val now = SystemClock.uptimeMillis()
        if (now - lastShiftTap <= 350L) {
            capsLock = !capsLock
            shiftOn = capsLock
            lastShiftTap = 0L
            Toast.makeText(this,
                if (capsLock) "Caps lock on" else "Caps lock off", Toast.LENGTH_SHORT).show()
        } else {
            lastShiftTap = now
            if (capsLock) {
                capsLock = false
                shiftOn = false
            } else {
                shiftOn = !shiftOn
            }
        }
        updateShiftUi()
    }

    private fun setShift(on: Boolean) {
        shiftOn = on
        updateShiftUi()
    }

    private fun updateShiftUi() {
        btn(R.id.keyShift).isSelected = shiftOn || capsLock
        letterKeys.forEach { (id, ch) ->
            val b = btn(id)
            val label = if (shiftOn) ch.uppercase(Locale.ROOT) else ch
            if (b.text.toString() != label) b.text = label
        }
    }

    private fun applyMode() {
        val typing = typingInTranslator()
        view(R.id.qwertySection).visibility = if (numericMode) View.GONE else View.VISIBLE
        view(R.id.numericSection).visibility = if (numericMode) View.VISIBLE else View.GONE
        // The keyboard stays on screen while the translator field is being typed into,
        // so the same keys (and DEL) work there. Result view / emoji tray replace it.
        view(R.id.keyboardContent).visibility =
            if (panel == Panel.NONE || typing || panel == Panel.AI) View.VISIBLE else View.GONE
        view(R.id.emojiPanel).visibility = if (panel == Panel.EMOJI) View.VISIBLE else View.GONE
        view(R.id.translationPanel).visibility =
            if (panel == Panel.TRANSLATE) View.VISIBLE else View.GONE
        view(R.id.aiPanel).visibility = if (panel == Panel.AI) View.VISIBLE else View.GONE
        view(R.id.translateTypingBlock).visibility = if (typing) View.VISIBLE else View.GONE
        view(R.id.translateResultBlock).visibility =
            if (panel == Panel.TRANSLATE && translateResultShown) View.VISIBLE else View.GONE

        btn(R.id.toolEmoji).isSelected = panel == Panel.EMOJI
        btn(R.id.toolTranslate).isSelected = panel == Panel.TRANSLATE
        btn(R.id.toolAiReply).isSelected = panel == Panel.AI
        btn(R.id.keyNumeric).apply {
            text = if (numericMode) "ABC" else "?123"
            isSelected = numericMode
        }
        suggestionSeq++ // discard results computed for the previous mode
        updateSuggestionUi()
        // A panel changes how much height the keys may use in landscape.
        root?.let { applyResponsiveLayout(it, appliedBottomInset.coerceAtLeast(0)) }
    }

    // ------------------------------------------------------------- suggestions

    private val suggestionRefresh = Runnable { startSuggestionRefresh() }

    /** Debounced because backspace repeats fire many times per second. */
    private fun scheduleSuggestionRefresh() {
        handler.removeCallbacks(suggestionRefresh)
        handler.postDelayed(suggestionRefresh, 24L)
    }

    /** Invalidate in-flight results and hide the strip after a panel/mode change. */
    private fun cancelSuggestions() {
        suggestionSeq++
        if (suggestionWords.isNotEmpty()) {
            suggestionWords = emptyList()
            updateSuggestionUi()
        }
    }

    /**
     * Only the InputConnection snapshot is taken on the main thread. Dictionary
     * scan, n-gram ranking and sorting run on the background worker, and only the
     * three resulting strings are posted back to the UI.
     */
    private fun startSuggestionRefresh() {
        if (!suggestionEngine.enabled || panel != Panel.NONE || numericMode ||
            typingInTranslator()
        ) {
            pendingSeparatorLearn = false
            cancelSuggestions()
            return
        }
        val ic = currentInputConnection ?: return
        val before = suggestionEngine.snapshot(ic)
        val seq = ++suggestionSeq
        val learnSeparator = pendingSeparatorLearn
        pendingSeparatorLearn = false
        runInBackground {
            val prefix = suggestionEngine.currentWord(before)
            val contextWords = suggestionEngine.recentWords(before)
            if (learnSeparator && prefix.isEmpty() && contextWords.isNotEmpty()) {
                suggestionEngine.learn(contextWords.last(), contextWords.dropLast(1))
            }
            val words = suggestionEngine.suggestions(prefix, suggestionButtons.size, contextWords)
            handler.post {
                if (seq != suggestionSeq) return@post // stale result during fast typing
                if (words != suggestionWords) {
                    suggestionWords = words
                    suggestionButtons.forEachIndexed { index, button ->
                        val word = words.getOrNull(index).orEmpty()
                        button?.text = word
                        button?.visibility = if (word.isEmpty()) View.GONE else View.VISIBLE
                    }
                    updateSuggestionUi()
                }
            }
        }
    }

    private fun updateSuggestionUi() {
        val show = suggestionEngine.enabled && suggestionWords.isNotEmpty() &&
            panel == Panel.NONE && !numericMode && !typingInTranslator() &&
            metrics?.showSuggestions != false
        suggestionStrip?.visibility = if (show) View.VISIBLE else View.GONE
    }

    /** Learning includes SharedPreferences writes, so it runs off the UI thread. */
    private fun learnInBackground(word: String, context: List<String>) {
        runInBackground { suggestionEngine.learn(word, context) }
    }

    /** Replaces the half-typed word with the picked completion, plus a space. */
    private fun applySuggestion(word: String) {
        val ic = currentInputConnection ?: return
        val before = suggestionEngine.snapshot(ic)
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        val partial = suggestionEngine.currentWord(before)
        // Commit first; learning is deferred so it cannot delay the replacement.
        if (selected.isEmpty()) {
            if (partial.isNotEmpty()) ic.deleteSurroundingText(partial.length, 0)
            ic.commitText("$word ", 1)
        } else {
            ic.commitText(word, 1)
        }
        suggestionSeq++ // discard any refresh computed before the replacement
        learnInBackground(word, suggestionEngine.recentWords(before))
        suggestionWords = emptyList()
        suggestionButtons.forEach {
            it?.text = ""
            it?.visibility = View.GONE
        }
        updateSuggestionUi()
    }

    private fun metaState(): Int {
        var meta = 0
        if (ctrlOn) meta = meta or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        if (altOn) meta = meta or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        if (shiftOn) meta = meta or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        return meta
    }

    private fun sendMetaKey(ic: InputConnection, code: Int, meta: Int) {
        val now = SystemClock.uptimeMillis()
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        val device = KeyCharacterMap.VIRTUAL_KEYBOARD
        ic.sendKeyEvent(
            KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta, device, 0, flags,
                InputDevice.SOURCE_KEYBOARD)
        )
        ic.sendKeyEvent(
            KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta, device, 0, flags,
                InputDevice.SOURCE_KEYBOARD)
        )
    }

    private fun setupBackspace() {
        // QWERTY hides its backspace in numeric mode, so the numeric panel has its own.
        // Both use the same tap-and-hold repeat logic.
        listOf(R.id.keyBackspace, R.id.keyNBackspace).forEach { id ->
            val key = btn(id)
            key.setOnClickListener { deleteOnce() } // TalkBack path; touch consumes ACTION_UP
            key.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.isPressed = true
                        deleteOnce() // one deletion immediately, on touch-down
                        haptics.tap(HapticEngine.Kind.SPECIAL)
                        keySounds.play()
                        scheduleDeleteRepeat()
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        stopDeleteRepeat()
                        v.isPressed = false
                        true
                    }
                    else -> true // keep receiving UP; secondary pointers add no input
                }
            }
        }
    }

    private fun deleteOnce() {
        if (typingInTranslator()) {
            deleteInTranslator()
            return
        }
        if (typingInAi()) {
            deleteInAi()
            return
        }
        val ic = currentInputConnection ?: return
        if (ctrlOn || altOn) {
            sendMetaKey(ic, KeyEvent.KEYCODE_DEL, metaState())
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
        scheduleSuggestionRefresh()
    }

    private fun scheduleDeleteRepeat() {
        stopDeleteRepeat()
        val repeater = object : Runnable {
            override fun run() {
                deleteOnce()
                handler.postDelayed(this, 65L)
            }
        }
        deleteRepeater = repeater
        handler.postDelayed(repeater, 380L)
    }

    private fun stopDeleteRepeat() {
        deleteRepeater?.let { handler.removeCallbacks(it) }
        deleteRepeater = null
    }

    // ------------------------------------------------------------- utilities

    private fun pasteClipboard() {
        val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
        val text = clip?.getItemAt(0)?.text?.toString()
        if (text.isNullOrEmpty()) {
            Toast.makeText(this, R.string.clipboard_empty, Toast.LENGTH_SHORT).show()
        } else {
            currentInputConnection?.commitText(text, 1)
            Toast.makeText(this, R.string.clipboard_pasted, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot open: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSettings() {
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @SuppressLint("RestrictedApi")
    private fun showMoreMenu(anchor: View) {
        try {
            val ctx = ContextThemeWrapper(this, R.style.AppTheme)
            val popup = PopupMenu(ctx, anchor)
            popup.menu.add("Switch input method").setOnMenuItemClickListener {
                switchToNextIme()
                true
            }
            popup.menu.add("Keyboard settings").setOnMenuItemClickListener {
                openSettings()
                true
            }
            popup.menu.add(
                if (suggestionEngine.enabled) "Suggestions: On" else "Suggestions: Off"
            ).setOnMenuItemClickListener {
                suggestionEngine.setEnabled(!suggestionEngine.enabled)
                scheduleSuggestionRefresh()
                true
            }
            popup.menu.add(
                if (suggestionEngine.nextWordEnabled) "AI predictions: On" else "AI predictions: Off"
            ).setOnMenuItemClickListener {
                suggestionEngine.nextWordEnabled = !suggestionEngine.nextWordEnabled
                scheduleSuggestionRefresh()
                true
            }
            popup.show()
        } catch (e: Exception) {
            Toast.makeText(this, "Options unavailable: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun hideKeyboard() {
        try {
            val token = window?.window?.attributes?.token
            if (token != null) {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .hideSoftInputFromWindow(token, 0)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot hide keyboard: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    @Suppress("DEPRECATION")
    private fun switchToNextIme() {
        try {
            val token = window?.window?.attributes?.token
            if (token == null) {
                Toast.makeText(this, "No input window token available", Toast.LENGTH_SHORT).show()
                return
            }
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            if (!imm.switchToNextInputMethod(token, false)) {
                Toast.makeText(this, "No other input method available", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot switch IME: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    // ------------------------------------------------------------------ voice

    private fun toggleListening() {
        if (listening) stopListening() else startListening()
    }

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(this, R.string.mic_permission_needed, Toast.LENGTH_LONG).show()
            openSettings()
            return
        }
        val rec = recognizer
        if (rec == null || !SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, R.string.speech_unavailable, Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.speech_prompt))
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        listening = true
        micButton?.isSelected = true // red recording background
        setMicTint()               // red icon
        voiceStatus?.visibility = View.VISIBLE
        voiceStatus?.text = getString(R.string.listening)
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            resetVoiceUi()
            Toast.makeText(this, "Speech start failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopListening() {
        if (!listening) return
        listening = false
        try {
            recognizer?.stopListening()
        } catch (_: Exception) {
        }
        resetVoiceUi()
    }

    private fun setVoiceStatus(text: String) {
        voiceStatus?.visibility = View.VISIBLE
        voiceStatus?.text = text
    }

    private fun resetVoiceUi() {
        listening = false
        micButton?.isSelected = false
        setMicTint()
        voiceStatus?.text = ""
        voiceStatus?.visibility = View.GONE
    }

    private fun setMicTint() {
        val color = if (listening) Color.parseColor("#EF4444") else Color.WHITE
        micButton?.imageTintList = ColorStateList.valueOf(color)
    }

    // ----------------------------------------------------- RecognitionListener

    override fun onReadyForSpeech(params: Bundle?) {
        setVoiceStatus(getString(R.string.listening))
    }

    override fun onBeginningOfSpeech() {
        // MIC stays highlighted.
    }

    override fun onRmsChanged(rmsdB: Float) {
    }

    override fun onBufferReceived(buffer: ByteArray?) {
    }

    override fun onEndOfSpeech() {
        setVoiceStatus(getString(R.string.processing))
    }

    override fun onError(error: Int) {
        resetVoiceUi()
        Toast.makeText(this, speechError(error), Toast.LENGTH_SHORT).show()
    }

    override fun onResults(results: Bundle?) {
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val text = matches?.firstOrNull()?.trim().orEmpty()
        resetVoiceUi()
        if (text.isEmpty()) return
        if (panel == Panel.TRANSLATE) {
            // Voice dictation goes into the translator's own text field.
            val existing = translateInput.text.toString()
            translateInput.setText(if (existing.isEmpty()) text else "$existing $text")
        } else {
            currentInputConnection?.commitText(text, 1)
        }
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        matches?.firstOrNull()?.let { setVoiceStatus(it) }
    }

    override fun onEvent(eventType: Int, params: Bundle?) {
    }

    private fun speechError(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
        SpeechRecognizer.ERROR_CLIENT -> "Speech client error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "RECORD_AUDIO permission missing"
        SpeechRecognizer.ERROR_NETWORK -> "Speech network error"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network timeout"
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy"
        SpeechRecognizer.ERROR_SERVER -> "Speech server error"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
        else -> "Speech error $error"
    }

    private companion object {
        /** Preferred key height on a 360dp-wide phone; the real height is fitted. */
        const val DEFAULT_KEY_HEIGHT_DP = 44
        const val MIN_KEY_HEIGHT_DP = 36
        const val MAX_KEY_HEIGHT_DP = 60
        /** Height kept free above the display edge for the gesture handle. */
        const val GESTURE_STRIP_DP = 14f
    }
}
