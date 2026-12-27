package app.taptranslate

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle

/** An invisible screen that shows Android's own question about capturing the screen. */
class CaptureActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val manager = getSystemService(MediaProjectionManager::class.java)
        val ask = if (Build.VERSION.SDK_INT >= 34) {
            // Skips the choice of sharing one app, which would stop working in the next app.
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
        @Suppress("DEPRECATION")
        startActivityForResult(ask, 1)
    }

    @Deprecated("The replacement needs AndroidX.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode == RESULT_OK && data != null) CaptureService.start(this, resultCode, data)
        else AssistantService.instance?.onCaptureRefused()
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
