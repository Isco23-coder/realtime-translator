package app.taptranslate

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

data class Update(
    val versionCode: Int,
    val versionName: String,
    val notes: String,
    val file: String,
    val size: Long,
    val sha256: String,
) {
    companion object {
        /** Reads update.json, which the release workflow writes. Null if there's no APK for [abis]. */
        fun parse(json: String, abis: List<String>): Update? {
            val root = JSONObject(json)
            val files = root.getJSONObject("files")
            val file = files.getJSONObject(abis.firstOrNull(files::has) ?: return null)
            return Update(
                root.getInt("versionCode"), root.getString("versionName"), root.optString("notes"),
                file.getString("name"), file.getLong("size"), file.getString("sha256"),
            )
        }
    }
}

/**
 * Updates the app from the latest GitHub release.
 *
 * It never runs on a timer: it checks when the setup screen opens, and at most daily after a
 * translation. Android itself refuses an APK that isn't signed with this app's key.
 *
 * All state is confined to the main thread.
 */
object Updater {
    enum class State { IDLE, CHECKING, CHECK_FAILED, DOWNLOADING, INSTALLING, INSTALL_FAILED }

    private const val TAG = "TapTranslate"
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private val main = Handler(Looper.getMainLooper())

    var state = State.IDLE
        private set
    var percent = 0
        private set
    var onChange: (() -> Unit)? = null

    /** A newer version found by an earlier check. */
    fun available(context: Context): Update? = Settings.updateJson(context)
        ?.let { runCatching { Update.parse(it, abis()) }.getOrNull() }
        ?.takeIf { it.versionCode > BuildConfig.VERSION_CODE }

    fun checkDaily(context: Context) {
        val age = System.currentTimeMillis() - Settings.lastUpdateCheck(context)
        if (age !in 0..DAY_MS) check(context)
    }

    fun check(context: Context) {
        if (isBusy()) return
        val app = context.applicationContext
        set(State.CHECKING)
        thread(name = "update-check") {
            val json = attempt {
                open("update.json").use { it.readBytes().decodeToString() }
                    .also { Update.parse(it, abis()) }
            }
            main.post {
                if (json != null) Settings.setUpdateJson(app, json, System.currentTimeMillis())
                set(if (json != null) State.IDLE else State.CHECK_FAILED)
            }
        }
    }

    fun install(context: Context) {
        val update = available(context) ?: return
        if (isBusy()) return
        val app = context.applicationContext
        percent = 0
        set(State.DOWNLOADING)
        thread(name = "update-install") {
            val apk = File(app.cacheDir, "update.apk")
            val done = attempt {
                download(update, apk)
                main.post { set(State.INSTALLING) }
                commit(app, apk)
            }
            apk.delete()
            if (done == null) main.post { set(State.INSTALL_FAILED) }
        }
    }

    internal fun installFinished(status: Int) = set(
        when (status) {
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> State.IDLE
            else -> State.INSTALL_FAILED
        }
    )

    private fun isBusy() =
        state == State.CHECKING || state == State.DOWNLOADING || state == State.INSTALLING

    private fun set(new: State) {
        state = new
        onChange?.invoke()
    }

    private fun abis() = Build.SUPPORTED_ABIS.toList()

    private fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (e: Exception) {
        Log.w(TAG, "Update failed", e)
        null
    }

    private fun open(file: String): InputStream {
        val connection = URL(BuildConfig.UPDATE_URL + file).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        if (connection.responseCode != 200) {
            connection.disconnect()
            throw IOException("HTTP ${connection.responseCode} for $file")
        }
        return connection.inputStream
    }

    private fun download(update: Update, to: File) {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        open(update.file).use { input ->
            to.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > update.size) throw IOException("Larger than expected")
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                    val now = (total * 100 / update.size).toInt()
                    main.post { if (now != percent) { percent = now; onChange?.invoke() } }
                }
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (actual != update.sha256) throw IOException("Checksum doesn't match")
    }

    private fun commit(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= 31) {
            // Once the app has updated itself one time, Android can skip its confirmation.
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("app", 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                // The system adds the result to this intent, so it has to be mutable.
                val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val result = PendingIntent.getBroadcast(
                    context, id, Intent(context, InstallReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or mutable
                )
                session.commit(result.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }
}

/** Hears from Android how the installation is going. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE
        )
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION") // The typed getter is unreliable on API 33.
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            Log.i("TapTranslate", "Install status $status " +
                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty())
            Updater.installFinished(status)
        }
    }
}
