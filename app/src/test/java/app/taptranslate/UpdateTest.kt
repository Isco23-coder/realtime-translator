package app.taptranslate

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class UpdateTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun json(code: Int, abi: String = android.os.Build.SUPPORTED_ABIS[0]) =
        """{"versionCode":$code,"versionName":"9.1","notes":"New","files":{"$abi":{"name":"a.apk","size":5,"sha256":"ab"}}}"""

    @Test fun picksThePhonesPreferredProcessorType() {
        val update = Update.parse(json(3, "armeabi-v7a"), listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals(Update(3, "9.1", "New", "a.apk", 5, "ab"), update)
        assertNull(Update.parse(json(3, "x86"), listOf("arm64-v8a")))
    }

    @Test fun offersOnlyNewerVersions() {
        Settings.setUpdateJson(context, json(BuildConfig.VERSION_CODE), 1)
        assertNull(Updater.available(context))
        Settings.setUpdateJson(context, json(BuildConfig.VERSION_CODE + 1), 1)
        assertEquals("9.1", Updater.available(context)?.versionName)
    }

    @Test fun ignoresABrokenFeed() {
        Settings.setUpdateJson(context, "<html>", 1)
        assertNull(Updater.available(context))
    }
}
