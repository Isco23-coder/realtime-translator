package app.taptranslate

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {
    private enum class Model { MISSING, DOWNLOADING, READY, FAILED }

    private var model = Model.MISSING

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)
        padForSystemBars()

        find<Button>(R.id.model_button).setOnClickListener { download() }
        find<Button>(R.id.service_button).setOnClickListener {
            startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        find<Button>(R.id.app_info).setOnClickListener {
            startActivity(
                Intent(
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)
                )
            )
        }
        find<Switch>(R.id.bubble_switch).apply {
            isChecked = Settings.showBubble(this@MainActivity)
            setOnCheckedChangeListener { _, on ->
                Settings.setShowBubble(this@MainActivity, on)
                TranslatorService.instance?.applyBubbleSetting()
            }
        }
        find<Button>(R.id.update_button).setOnClickListener { Updater.install(this) }
        find<Button>(R.id.check_button).setOnClickListener { Updater.check(this) }
        if (savedInstanceState == null) Updater.check(this)
        find<Button>(R.id.turn_off).setOnClickListener {
            TranslatorService.instance?.disableSelf()
            showService(false)
        }
    }

    override fun onResume() {
        super.onResume()
        TranslatorService.onChange = ::refresh
        Updater.onChange = ::showUpdate
        refresh()
    }

    override fun onPause() {
        TranslatorService.onChange = null
        Updater.onChange = null
        super.onPause()
    }

    private fun refresh() {
        showService(TranslatorService.instance != null)
        showUpdate()
        showModel()
        if (model == Model.DOWNLOADING) return
        ThaiModel.isReady().addOnSuccessListener(this) { ready ->
            if (ready) model = Model.READY
            showModel()
        }
    }

    private fun download() {
        model = Model.DOWNLOADING
        showModel()
        ThaiModel.download().addOnCompleteListener(this) {
            model = if (it.isSuccessful) Model.READY else Model.FAILED
            showModel()
        }
    }

    private fun showModel() {
        find<TextView>(R.id.model_body).setText(
            when (model) {
                Model.MISSING -> R.string.model_missing
                Model.DOWNLOADING -> R.string.model_downloading
                Model.READY -> R.string.model_ready
                Model.FAILED -> R.string.model_failed
            }
        )
        find<Button>(R.id.model_button).visible(model == Model.MISSING || model == Model.FAILED)
        find<View>(R.id.model_state).visible(model == Model.READY)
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
                update != null -> R.string.version_old
                Settings.lastUpdateCheck(this) > 0 -> R.string.version_latest
                else -> R.string.version_old
            },
            BuildConfig.VERSION_NAME
        )
        TranslatorService.instance?.showUpdateDot()
    }

    private fun showService(on: Boolean) {
        find<TextView>(R.id.service_body).setText(if (on) R.string.service_on else R.string.service_off)
        find<View>(R.id.service_button).visible(!on)
        find<View>(R.id.service_state).visible(on)
        find<View>(R.id.restricted).visible(!on && Build.VERSION.SDK_INT >= 33)
        find<View>(R.id.turn_off).isEnabled = on
        find<View>(R.id.turn_off).alpha = if (on) 1f else 0.4f
    }

    /** Android 15 and later always draw apps behind the status and navigation bars. */
    private fun padForSystemBars() {
        if (Build.VERSION.SDK_INT < 35) return
        val header = find<View>(R.id.header)
        val content = find<View>(R.id.content)
        val top = header.paddingTop
        val bottom = content.paddingBottom
        find<View>(R.id.root).setOnApplyWindowInsetsListener { root, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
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
