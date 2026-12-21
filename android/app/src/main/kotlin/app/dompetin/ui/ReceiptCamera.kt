package app.dompetin.ui

import android.content.Context
import android.net.Uri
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
}
