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

    private fun json(code: Int) =
        """{"versionCode":$code,"versionName":"9.1","notes":"New","file":{"name":"a.apk","size":5,"sha256":"ab"}}"""

    @Test fun readsTheFeed() =
        assertEquals(Update(3, "9.1", "New", "a.apk", 5, "ab"), Update.parse(json(3)))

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
