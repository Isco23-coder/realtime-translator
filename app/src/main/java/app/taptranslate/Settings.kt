package app.taptranslate

import android.content.Context

object Settings {
    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun showBubble(context: Context) = prefs(context).getBoolean("bubble", true)

    fun setShowBubble(context: Context, show: Boolean) =
        prefs(context).edit().putBoolean("bubble", show).apply()

    fun encryptedKey(context: Context): String? = prefs(context).getString("geminiKey", null)

    fun setEncryptedKey(context: Context, value: String?) =
        prefs(context).edit().putString("geminiKey", value).apply()

    fun updateJson(context: Context): String? = prefs(context).getString("update", null)

    fun lastUpdateCheck(context: Context) = prefs(context).getLong("updateChecked", 0)

    fun setUpdateJson(context: Context, json: String, time: Long) =
        prefs(context).edit().putString("update", json).putLong("updateChecked", time).apply()

    /** Whether the button is on the right, and its top as a fraction of the screen height. */
    fun bubblePosition(context: Context): Pair<Boolean, Float> =
        prefs(context).run { getBoolean("right", true) to getFloat("y", 0.7f) }

    fun setBubblePosition(context: Context, right: Boolean, y: Float) =
        prefs(context).edit().putBoolean("right", right).putFloat("y", y).apply()
}
