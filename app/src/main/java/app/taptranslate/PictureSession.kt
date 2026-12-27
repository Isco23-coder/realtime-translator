package app.taptranslate

import android.annotation.TargetApi
import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.util.Log

/** Android starts a session for each picture, from the button or the phone's assistant shortcut. */
class PictureSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?) = PictureSession(this)
}

/** Has no screen of its own. It passes on what Android read from the screen, and ends. */
class PictureSession(context: Context) : VoiceInteractionSession(context) {
    private val main = Handler(Looper.getMainLooper())
    private val giveUp = Runnable { finishRead() }
    private var reading = false
    private var pictureCame = false
    private var texts: List<ScreenText>? = null

    override fun onPrepareShow(args: Bundle?, showFlags: Int) = setUiEnabled(false)

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        start()
        main.removeCallbacks(giveUp)
        main.postDelayed(giveUp, WAIT_MS)
    }

    /** The picture and text can come in any order, and even before [onShow]. */
    private fun start() {
        if (reading) return
        reading = true
        pictureCame = false
        texts = null
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        start()
        pictureCame = true
        if (screenshot != null) finishRead(screenshot) else if (texts != null) finishRead()
    }

    @TargetApi(29) // Android 9 and earlier call the other one.
    override fun onHandleAssist(state: AssistState) = onStructure(state.assistStructure)

    @Deprecated("Android 9 and earlier call this one.")
    override fun onHandleAssist(data: Bundle?, structure: AssistStructure?, content: AssistContent?) =
        onStructure(structure)

    private fun onStructure(structure: AssistStructure?) {
        start()
        val found = try {
            structure?.let(StructureReader::read).orEmpty()
        } catch (e: RuntimeException) {
            Log.w("TapTranslate", "Couldn't read the text: ${e.javaClass.name}")
            emptyList()
        }
        texts = texts.orEmpty() + found
        if (pictureCame) finishRead()
    }

    private fun finishRead(picture: Bitmap? = null) {
        if (!reading) return
        reading = false
        main.removeCallbacks(giveUp)
        val found = texts
        val problem = "S${if (pictureCame) "E" else "0"}-T${found?.size ?: "0"}".let {
            if (found != null && found.isEmpty()) it.dropLast(1) + "E" else it
        }
        AssistantService.instance?.onScreen(ScreenContent(picture, found.orEmpty(), problem))
        hide()
    }

    private companion object {
        const val WAIT_MS = 3000L
    }
}

/** Android only accepts an assistant that names a speech service, so this one always says no. */
class NoSpeechService : RecognitionService() {
    override fun onStartListening(intent: Intent?, callback: Callback) =
        callback.error(SpeechRecognizer.ERROR_CLIENT)

    override fun onCancel(callback: Callback) = Unit

    override fun onStopListening(callback: Callback) = Unit
}
