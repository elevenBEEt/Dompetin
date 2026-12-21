package app.dompetin

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Screenshot → Share → Dompetin: the merged manifest offers the app for images only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShareTargetTest {
    private val pm = RuntimeEnvironment.getApplication().packageManager
    private fun targets(action: String, type: String) =
        pm.queryIntentActivities(Intent(action).setType(type).addCategory(Intent.CATEGORY_DEFAULT), 0).map { it.activityInfo.name }

    @Test
    fun imagesCanBeSharedIntoTheApp() {
        assertEquals(listOf(MainActivity::class.java.name), targets(Intent.ACTION_SEND, "image/png"))
        assertEquals(listOf(MainActivity::class.java.name), targets(Intent.ACTION_SEND_MULTIPLE, "image/jpeg"))
    }

    @Test
    fun otherFilesAreNotOffered() {
        assertTrue(targets(Intent.ACTION_SEND, "text/plain").isEmpty())
        assertTrue(targets(Intent.ACTION_SEND, "application/pdf").isEmpty())
    }
}
