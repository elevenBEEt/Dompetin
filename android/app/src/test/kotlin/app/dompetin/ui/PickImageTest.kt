package app.dompetin.ui

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Upload opens images only, starting in a photo folder on the phone's storage (never the backup folder). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PickImageTest {
    @Test
    fun startsInAPhotoFolder() {
        @Suppress("DEPRECATION")
        val intent = ReceiptCamera.PickImage().createIntent(RuntimeEnvironment.getApplication(), arrayOf("image/*"))
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
        assertEquals(listOf("image/*"), intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)!!.toList())
        @Suppress("DEPRECATION")
        val start = intent.getParcelableExtra<Uri>(DocumentsContract.EXTRA_INITIAL_URI)!!
        assertEquals("com.android.externalstorage.documents", start.authority)
        val id = DocumentsContract.getDocumentId(start)
        assertTrue(id, id.startsWith("primary:") && (id.contains("Screenshots") || id.endsWith("Pictures") || id.endsWith("DCIM")))
    }
}
