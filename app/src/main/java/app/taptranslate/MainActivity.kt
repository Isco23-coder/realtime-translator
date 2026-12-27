package app.taptranslate

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import kotlin.concurrent.thread
import android.provider.Settings as SystemSettings

class MainActivity : Activity() {
    private var keyMessage = 0
    private var checkingKey = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)
        padForSystemBars()

        find<Button>(R.id.key_get).setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        }
        find<Button>(R.id.key_save).setOnClickListener { saveKey() }
        find<Button>(R.id.key_change).setOnClickListener {
            SecretStore.clear(this)
            keyMessage = 0
            showKey()
        }
        find<Button>(R.id.overlay_button).setOnClickListener {
            startActivity(
                Intent(
                    SystemSettings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.fromParts("package", packageName, null)
                )
            )
        }
        find<Button>(R.id.assistant_button).setOnClickListener { openAssistantSettings() }
        find<Switch>(R.id.bubble_switch).setOnClickListener {
            Settings.setShowBubble(this, find<Switch>(R.id.bubble_switch).isChecked)
            AssistantService.instance?.sync()
        }
        find<Button>(R.id.update_button).setOnClickListener { Updater.install(this) }
        find<Button>(R.id.check_button).setOnClickListener { Updater.check(this) }
        if (savedInstanceState == null) Updater.check(this)
    }

    override fun onResume() {
        super.onResume()
        AssistantService.onChange = ::showButton
        Updater.onChange = ::showUpdate
        AssistantService.instance?.sync()
        showKey()
        showButton()
        showUpdate()
    }

    override fun onPause() {
        AssistantService.onChange = null
        Updater.onChange = null
        super.onPause()
    }

    private fun saveKey() {
        val input = find<EditText>(R.id.key_input)
        val key = input.text.toString().trim()
        if (key.isEmpty() || checkingKey) return
        checkingKey = true
        keyMessage = R.string.key_checking
        showKey()
        thread(name = "check-key") {
            val problem = try {
                Gemini(key).checkKey()
                0
            } catch (e: Gemini.Failure) {
                // A key that's only over its limit is still a good key.
                when (e.problem) {
                    Gemini.Problem.LIMIT -> 0
                    Gemini.Problem.BUSY -> R.string.gemini_busy
                    else -> R.string.key_wrong
                }
            } catch (e: Exception) {
                R.string.no_internet
            }
            runOnUiThread {
                checkingKey = false
                keyMessage = problem
                if (problem == 0) {
                    SecretStore.setKey(this, key)
                    input.text.clear()
                    getSystemService(InputMethodManager::class.java)
                        .hideSoftInputFromWindow(input.windowToken, 0)
                }
                showKey()
            }
        }
    }

    private fun showKey() {
        val saved = SecretStore.key(this) != null
        find<View>(R.id.key_entry).visible(!saved)
        find<View>(R.id.key_change).visible(saved)
        find<TextView>(R.id.key_body).setText(
            when {
                saved -> R.string.key_saved
                keyMessage != 0 -> keyMessage
                else -> R.string.key_missing
            }
        )
    }

    /** Apps can't ask to be the assistant, so this opens the setting where the user chooses it. */
    private fun openAssistantSettings() {
        for (action in listOf(
            SystemSettings.ACTION_VOICE_INPUT_SETTINGS,
            SystemSettings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS,
            SystemSettings.ACTION_SETTINGS,
        )) {
            try {
                return startActivity(Intent(action))
            } catch (_: ActivityNotFoundException) {
            }
        }
    }

    private fun showButton() {
        val allowed = SystemSettings.canDrawOverlays(this)
        find<TextView>(R.id.overlay_body)
            .setText(if (allowed) R.string.overlay_on else R.string.overlay_off)
        find<View>(R.id.overlay_button).visible(!allowed)
        find<View>(R.id.overlay_state).visible(allowed)
        val chosen = AssistantService.isChosen(this)
        find<TextView>(R.id.assistant_body)
            .setText(if (chosen) R.string.assistant_on else R.string.assistant_off)
        find<View>(R.id.assistant_button).visible(!chosen)
        find<View>(R.id.assistant_state).visible(chosen)
        find<Switch>(R.id.bubble_switch).apply {
            isEnabled = allowed && chosen
            isChecked = isEnabled && Settings.showBubble(context)
        }
        AssistantService.instance?.showUpdateDot()
    }

    private fun showUpdate() {
        val update = Updater.available(this)
        val state = Updater.state
        val working = state == Updater.State.DOWNLOADING || state == Updater.State.INSTALLING
        find<View>(R.id.update_row).visible(update != null)
        if (update != null) {
            find<TextView>(R.id.update_title).text = getString(R.string.update_title, update.versionName)
            find<TextView>(R.id.update_body).text = when (state) {
                Updater.State.DOWNLOADING -> getString(R.string.update_downloading, Updater.percent)
                Updater.State.INSTALLING -> getString(R.string.update_installing)
                Updater.State.INSTALL_FAILED -> getString(R.string.update_failed)
                else -> update.notes.ifBlank { getString(R.string.update_default_notes) }
            }
            find<View>(R.id.update_button).visible(!working)
        }
        find<TextView>(R.id.version).text = getString(
            when {
                state == Updater.State.CHECKING -> R.string.version_checking
                state == Updater.State.CHECK_FAILED -> R.string.version_check_failed
                update == null && Settings.lastUpdateCheck(this) > 0 -> R.string.version_latest
                else -> R.string.version_plain
            },
            BuildConfig.VERSION_NAME
        )
        AssistantService.instance?.showUpdateDot()
    }

    /** Android 15 and later always draw apps behind the status and navigation bars. */
    private fun padForSystemBars() {
        if (Build.VERSION.SDK_INT < 35) return
        val header = find<View>(R.id.header)
        val content = find<View>(R.id.content)
        val top = header.paddingTop
        val bottom = content.paddingBottom
        find<View>(R.id.root).setOnApplyWindowInsetsListener { root, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
            )
            root.setPadding(bars.left, 0, bars.right, 0)
            header.setPadding(header.paddingLeft, top + bars.top, header.paddingRight, header.paddingBottom)
            content.setPadding(content.paddingLeft, content.paddingTop, content.paddingRight, bottom + bars.bottom)
            insets
        }
    }

    private fun <T : View> find(id: Int): T = findViewById(id)

    private fun View.visible(visible: Boolean) {
        visibility = if (visible) View.VISIBLE else View.GONE
    }
}
