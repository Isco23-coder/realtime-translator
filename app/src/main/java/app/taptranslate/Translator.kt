package app.taptranslate

import android.util.LruCache
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.concurrent.TimeUnit
import com.google.mlkit.nl.translate.Translator as MlKitTranslator

/** The downloaded Thai model. */
object ThaiModel {
    private val model = TranslateRemoteModel.Builder(TranslateLanguage.THAI).build()

    fun isReady(): Task<Boolean> = RemoteModelManager.getInstance().isModelDownloaded(model)

    fun download(): Task<Void> =
        RemoteModelManager.getInstance().download(model, DownloadConditions.Builder().build())
}

/** Thai to English on the phone. Not thread-safe: use it from one worker thread. */
class Translator {
    private var engine: MlKitTranslator? = null
    private val cache = LruCache<String, String>(500)

    fun translate(texts: List<String>): List<String> {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        return texts.map { text -> text.lines().joinToString("\n") { line(it, deadline) } }
    }

    /** Frees the model's memory. The next translate() loads it again. */
    fun release() {
        engine?.close()
        engine = null
    }

    private fun line(line: String, deadline: Long): String {
        if (!ThaiText.isIn(line)) return line
        cache.get(line)?.let { return it }
        val engine = engine ?: Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.THAI)
                .setTargetLanguage(TranslateLanguage.ENGLISH)
                .build()
        ).also { engine = it }
        val left = (deadline - System.nanoTime()).coerceAtLeast(1)
        return Tasks.await(engine.translate(line), left, TimeUnit.NANOSECONDS).also { cache.put(line, it) }
    }
}
