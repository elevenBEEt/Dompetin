package app.dompetin.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.UUID

/** One-shot capture files for the system camera app. Old leftovers are cleared each time a new one is made. */
object ReceiptCamera {
    private const val MIN_FREE_BYTES = 30L * 1024 * 1024

    fun newFile(context: Context): File {
        val dir = File(context.cacheDir, "camera")
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("no camera dir")
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        if (dir.usableSpace < MIN_FREE_BYTES) throw IOException("low storage")
        return File(dir, "capture-${UUID.randomUUID()}.jpg").also { it.createNewFile() }
    }

    fun uriFor(context: Context, file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    /**
     * Upload: the file browser opens in the Screenshots folder (Pixel/Xiaomi: Pictures/Screenshots, Samsung:
     * DCIM/Screenshots), not wherever the app last browsed (the backup folder). The other places stay one tap away.
     */
    class PickImage : ActivityResultContracts.OpenDocument() {
        override fun createIntent(context: Context, input: Array<String>): Intent =
            super.createIntent(context, input).putExtra(DocumentsContract.EXTRA_INITIAL_URI, startFolder())
    }

    @Suppress("DEPRECATION")
    private fun startFolder(): Uri {
        val root = Environment.getExternalStorageDirectory()
        val folder = listOf("Pictures/Screenshots", "DCIM/Screenshots", "Screenshots", "Pictures", "DCIM")
            .firstOrNull { runCatching { File(root, it).isDirectory }.getOrDefault(false) } ?: "Pictures/Screenshots"
        return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$folder")
    }
}
