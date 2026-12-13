package org.giacngo.palikey

import android.content.Intent
import android.content.SharedPreferences
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo

/**
 * Android InputMethodService implementation for PaliKey.
 *
 * Hosts a NativeEngine instance per session, translates keystrokes via
 * the Rust engine's state machine, and applies ProcessResults through InputConnection.
 * Supports the 3-mode input model: Vietnamese → English → Pāḷi.
 */
class PaliKeyService : InputMethodService(), KeyboardActionListener {

    private lateinit var preferences: AppPreferences
    private var engine: NativeEngine? = null
    private var keyboardView: KeyboardView? = null
    private var isPasswordInput: Boolean = false

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            AppPreferences.KEY_INPUT_MODE, AppPreferences.KEY_PALI_VARIANT -> {
                syncEngineScheme()
                keyboardView?.refresh()
            }
            AppPreferences.KEY_NIGGAHITA, AppPreferences.KEY_EXTENDED_SET -> {
                initializeEngine()
                keyboardView?.refresh()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        preferences.registerListener(prefsListener)
        initializeEngine()
    }

    private fun initializeEngine() {
        engine?.close()
        val scheme = preferences.activeEngineScheme ?: preferences.paliVariant
        engine = NativeEngine(
            schemeId = scheme,
            niggahita = preferences.niggahitaVariant,
            extendedSet = preferences.isExtendedSetEnabled
        )
    }

    private fun syncEngineScheme() {
        val scheme = preferences.activeEngineScheme
        if (scheme != null) {
            engine?.setScheme(scheme)
        }
        engine?.reset()
    }

    override fun onCreateInputView(): View {
        keyboardView = KeyboardView(this, preferences, this)
        return keyboardView!!
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        isPasswordInput = isPasswordField(attribute)
        engine?.reset()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)

        isPasswordInput = isPasswordField(info)

        // Ensure engine is alive and sync latest scheme
        if (engine == null || !engine!!.isValid) {
            initializeEngine()
        } else {
            syncEngineScheme()
        }

        if (isPasswordInput) {
            engine?.reset()
        }

        keyboardView?.refresh()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        isPasswordInput = false
        engine?.reset()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        isPasswordInput = false
        engine?.reset()
    }

    private fun isPasswordField(info: EditorInfo?): Boolean {
        val inputType = info?.inputType ?: return false
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputClass) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        preferences.unregisterListener(prefsListener)
        engine?.close()
        engine = null
    }

    /* ========================================================================= */
    /* KeyboardActionListener Implementation                                     */
    /* ========================================================================= */

    override fun onChar(c: Char) {
        val ic = currentInputConnection ?: return

        if (isPasswordInput) {
            ic.commitText(c.toString(), 1)
            return
        }

        when (preferences.inputMode) {
            InputMode.VIETNAMESE, InputMode.PALI -> {
                val safeEngine = engine ?: return ic.commitText(c.toString(), 1).let { }
                val result = safeEngine.process(c)
                applyProcessResult(result)
            }
            InputMode.ENGLISH -> {
                ic.commitText(c.toString(), 1)
            }
        }
    }

    override fun onPaliChar(c: Char) {
        val ic = currentInputConnection ?: return
        // Tapping a dedicated Pāḷi row key immediately commits the character
        // and flushes/resets composition state
        engine?.reset()
        ic.commitText(c.toString(), 1)
    }

    override fun onBackspace() {
        val ic = currentInputConnection ?: return

        if (isPasswordInput) {
            ic.deleteSurroundingText(1, 0)
            return
        }

        when (preferences.inputMode) {
            InputMode.VIETNAMESE, InputMode.PALI -> {
                val safeEngine = engine
                if (safeEngine != null) {
                    val result = safeEngine.processBackspace()
                    // If the engine handled undo (e.g. reverted composed character)
                    if (result.backspaces > 0 || result.commit.isNotEmpty()) {
                        applyProcessResult(result)
                        return
                    }
                }
            }
            InputMode.ENGLISH -> {
                // Passthrough mode: fallback to standard delete
            }
        }

        // Standard backspace fallback: delete 1 character before cursor
        ic.deleteSurroundingText(1, 0)
    }

    override fun onSpace() {
        val ic = currentInputConnection ?: return

        if (isPasswordInput) {
            ic.commitText(" ", 1)
            return
        }

        when (preferences.inputMode) {
            InputMode.VIETNAMESE, InputMode.PALI -> {
                val safeEngine = engine
                if (safeEngine != null) {
                    val result = safeEngine.process(' ')
                    applyProcessResult(result)
                    return
                }
            }
            InputMode.ENGLISH -> {
                // Passthrough mode
            }
        }

        ic.commitText(" ", 1)
    }

    override fun onEnter() {
        val ic = currentInputConnection ?: return
        val editorInfo = currentInputEditorInfo
        val imeAction = editorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
            ?: EditorInfo.IME_ACTION_NONE

        if (imeAction != EditorInfo.IME_ACTION_NONE && imeAction != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(imeAction)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    override fun onModeChanged(newMode: InputMode) {
        syncEngineScheme()
    }

    override fun onOpenSettings() {
        val intent = Intent(this, SettingsActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    private fun applyProcessResult(result: ProcessResult) {
        val ic = currentInputConnection ?: return

        if (result.backspaces > 0) {
            ic.deleteSurroundingText(result.backspaces, 0)
        }
        if (result.commit.isNotEmpty()) {
            ic.commitText(result.commit, 1)
        }
    }
}
