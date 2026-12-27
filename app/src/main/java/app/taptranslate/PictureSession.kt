package app.taptranslate

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/** Android starts a session for each picture, from the button or the phone's assistant shortcut. */
class PictureSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?) = PictureSession(this)
}

/** Has no screen of its own. It passes on the picture that Android took and ends. */
class PictureSession(context: Context) : VoiceInteractionSession(context) {
    override fun onPrepareShow(args: Bundle?, showFlags: Int) = setUiEnabled(false)

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        // Android removes the flag if the user has turned off screenshots for the assistant.
        if (showFlags and SHOW_WITH_SCREENSHOT == 0) deliver(null)
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) = deliver(screenshot)

    private fun deliver(picture: Bitmap?) {
        AssistantService.instance?.onPicture(picture)
        hide()
    }
}

/** Android only accepts an assistant that names a speech service, so this one always says no. */
class NoSpeechService : RecognitionService() {
    override fun onStartListening(intent: Intent?, callback: Callback) =
        callback.error(SpeechRecognizer.ERROR_CLIENT)

    override fun onCancel(callback: Callback) = Unit

    override fun onStopListening(callback: Callback) = Unit
}
