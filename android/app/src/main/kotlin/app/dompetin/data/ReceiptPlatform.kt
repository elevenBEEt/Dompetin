package app.dompetin.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import app.dompetin.bridge.OcrLine
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A stored original: its file name in the private receipts folder and the SHA-256 of its bytes. */
data class StoredImage(val fileName: String, val fingerprint: String)

/** Why an image can't be taken in (shown as one sentence). */
class ImageRejected(message: String) : Exception(message)

/** Receipt originals, kept as imported in app-private storage (PRD §7.2 step 2, §20.2 step 1). */
interface ReceiptFiles {
    /** Validates and stores [bytes]. Throws [ImageRejected] for something that isn't a usable image. */
    suspend fun store(id: String, bytes: ByteArray): StoredImage
    /** Absolute path of a stored file, or null if it's missing (e.g. restored from a backup without images). */
    fun path(fileName: String): String?
    fun delete(fileName: String)
    /** Removes files no receipt refers to (after a restore, or a crash between saving and recording). */
    fun keepOnly(fileNames: Set<String>)
}

/** On-device text recognition. Throws [OcrFailed] if nothing could be read. */
interface ReceiptOcr {
    suspend fun read(path: String): List<OcrLine>
}

class OcrFailed(val reason: String, cause: Throwable? = null) : Exception(reason, cause)

class AndroidReceiptFiles(context: Context) : ReceiptFiles {
    private val dir = File(context.filesDir, "receipts")

    override suspend fun store(id: String, bytes: ByteArray): StoredImage = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) throw ImageRejected("That file is empty.")
        if (bytes.size > MAX_BYTES) throw ImageRejected("That image is larger than 20 MB. Try a smaller photo or a screenshot.")
        val ext = extension(bytes) ?: throw ImageRejected("That file isn't a photo Dompetin can read. Use JPEG, PNG or WebP.")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw ImageRejected("That image couldn't be opened.")
        dir.mkdirs()
        // Warn before receipt storage becomes unavailable (PRD §27.13).
        if (dir.usableSpace < bytes.size + MIN_FREE) throw ImageRejected("Your phone is almost out of space. Free some up, then try again.")
        val name = "$id.$ext"
        val tmp = File(dir, "$name.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(File(dir, name))) { tmp.delete(); throw IOException("could not store receipt") }
        StoredImage(name, MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
    }

    override fun path(fileName: String): String? = File(dir, fileName).takeIf { it.isFile && it.parentFile == dir }?.absolutePath

    override fun delete(fileName: String) { File(dir, fileName).takeIf { it.parentFile == dir }?.delete() }

    override fun keepOnly(fileNames: Set<String>) {
        dir.listFiles()?.forEach { f -> if (f.name !in fileNames) f.delete() }
    }

    private fun extension(b: ByteArray): String? = when {
        b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "jpg"
        b.size > 8 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() && b[2] == 'N'.code.toByte() -> "png"
        b.size > 12 && String(b, 0, 4, Charsets.US_ASCII) == "RIFF" && String(b, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp"
        b.size > 12 && String(b, 4, 4, Charsets.US_ASCII) == "ftyp" && String(b, 8, 4, Charsets.US_ASCII).let { it.startsWith("hei") || it == "mif1" } -> "heic"
        else -> null
    }

    companion object {
        const val MAX_BYTES = 20 * 1024 * 1024
        private const val MIN_FREE = 50L * 1024 * 1024
    }
}

/**
 * ML Kit Text Recognition v2, Latin model bundled in the APK (ADR 0009): works offline from first launch, sends
 * nothing (the app has no network permission and its usage-logging backend is removed from the manifest).
 * Images are decoded at most [MAX_SIDE] px on the long side so memory stays bounded.
 */
class MlKitReceiptOcr : ReceiptOcr {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override suspend fun read(path: String): List<OcrLine> {
        val (bitmap, rotation) = withContext(Dispatchers.IO) { decode(path) }
        try {
            val text = suspendCancellableCoroutine { cont ->
                recognizer.process(InputImage.fromBitmap(bitmap, rotation))
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(OcrFailed("ocr", it)) }
            }
            val lines = text.textBlocks.flatMap { block ->
                block.lines.mapNotNull { line ->
                    val box = line.boundingBox ?: return@mapNotNull null
                    OcrLine(line.text, box.left, box.top, box.right, box.bottom)
                }
            }
            if (lines.isEmpty()) throw OcrFailed("no-text")
            return lines
        } finally {
            bitmap.recycle()
        }
    }

    private fun decode(path: String): Pair<Bitmap, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0) throw OcrFailed("unreadable")
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
        val bitmap = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw OcrFailed("unreadable")
        val rotation = runCatching {
            when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        }.getOrDefault(0)
        return bitmap to rotation
    }

    companion object {
        const val MAX_SIDE = 2560
    }
}
