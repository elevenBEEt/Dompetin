package app.dompetin

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What Dompetin takes out of a share from another app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SharedImagesTest {
    private val first = Uri.parse("content://other.app/1.png")
    private val second = Uri.parse("content://other.app/2.png")
    private fun one(uri: Uri, type: String = "image/png") = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)

    @Test fun onePictureIsTaken() = assertEquals(listOf(first), takeSharedImages(one(first)))

    @Test fun severalPicturesAreTaken() {
        val share = Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/png").putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(first, second))
        assertEquals(listOf(first, second), takeSharedImages(share))
    }

    @Test fun aShareIsTakenOnlyOnce() {
        val share = one(first)
        takeSharedImages(share)
        assertNull(takeSharedImages(share))
    }

    @Test fun aFileThatIsNotAPictureGivesNothing() = assertEquals(emptyList<Uri>(), takeSharedImages(one(first, "application/pdf")))

    @Test fun aPrivateFilePathIsNeverRead() = assertEquals(emptyList<Uri>(), takeSharedImages(one(Uri.parse("file:///data/data/x.png"))))
}
