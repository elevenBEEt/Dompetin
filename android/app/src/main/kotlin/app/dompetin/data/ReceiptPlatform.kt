package app.dompetin.data

import app.dompetin.designsystem.tr
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import app.dompetin.bridge.OcrLine
import app.dompetin.bridge.OcrReadings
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
    /** The stored bytes, or null if missing. Backup and restore only (ADR 0012). */
    fun read(fileName: String): ByteArray?
    fun size(fileName: String): Long?
    /** Puts a photo from a backup back under its own name. Throws IOException when the phone is nearly full. */
    fun put(fileName: String, bytes: ByteArray)
    fun delete(fileName: String)
    /** Removes files no receipt refers to (after a restore, or a crash between saving and recording). */
    fun keepOnly(fileNames: Set<String>)
}

/** On-device text recognition. Throws [OcrFailed] if nothing could be read. */
interface ReceiptOcr {
    suspend fun read(path: String): OcrReadings
}

class OcrFailed(val reason: String, cause: Throwable? = null) : Exception(reason, cause)

class AndroidReceiptFiles(context: Context) : ReceiptFiles {
    private val dir = File(context.filesDir, "receipts")

    override suspend fun store(id: String, bytes: ByteArray): StoredImage = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) throw ImageRejected(tr("That file is empty.", "File itu kosong."))
        if (bytes.size > MAX_BYTES) throw ImageRejected(tr("That image is larger than 20 MB. Try a smaller photo or a screenshot.", "Gambar itu lebih dari 20 MB. Coba foto yang lebih kecil atau tangkapan layar."))
        val ext = extension(bytes) ?: throw ImageRejected(tr("That file isn't a photo Dompetin can read. Use JPEG, PNG or WebP.", "File itu bukan foto yang bisa dibaca Dompetin. Pakai JPEG, PNG, atau WebP."))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw ImageRejected(tr("That image couldn't be opened.", "Gambar itu tidak bisa dibuka."))
        dir.mkdirs()
        // Warn before receipt storage becomes unavailable (PRD §27.13).
        if (dir.usableSpace < bytes.size + MIN_FREE) throw ImageRejected(tr("Your phone is almost out of space. Free some up, then try again.", "Ruang HP kamu hampir habis. Kosongkan sedikit, lalu coba lagi."))
        val name = "$id.$ext"
        write(name, bytes)
        StoredImage(name, MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
    }

    override fun path(fileName: String): String? = File(dir, fileName).takeIf { it.isFile && it.parentFile == dir }?.absolutePath

    private fun write(name: String, bytes: ByteArray) {
        val tmp = File(dir, "$name.tmp")
        try {
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(File(dir, name))) throw IOException("could not store receipt")
        } finally { tmp.delete() }
    }

    override fun read(fileName: String): ByteArray? = path(fileName)?.let { File(it).readBytes() }

    override fun size(fileName: String): Long? = path(fileName)?.let { File(it).length() }

    override fun put(fileName: String, bytes: ByteArray) {
        if (File(dir, fileName).parentFile != dir) throw IOException("bad name")
        dir.mkdirs()
        if (dir.usableSpace < bytes.size + MIN_FREE) throw IOException("low storage")
        write(fileName, bytes)
    }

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
 * Scanner-style clean-up (ADR 0011): removes shadows and lifts faded print. Runs our own small native library, built on
 * the parts of OpenCV it needs; nothing leaves the phone. Reading works without it, just less well.
 */
object PhotoCleaner {
    private val loaded = runCatching { System.loadLibrary("dompetin_photo") }.isSuccess

    /** Cleans [bitmap] (ARGB_8888, mutable) in place. False if it couldn't; the bitmap is then unchanged. */
    fun tryClean(bitmap: Bitmap): Boolean = loaded && runCatching { clean(bitmap) }.getOrDefault(false)

    private external fun clean(bitmap: Bitmap): Boolean
}

/** Size to decode a photo at: the smallest halving that is still at least [max] px, then the exact size to scale to. */
internal data class DecodeSize(val sample: Int, val width: Int, val height: Int)

/** Halving alone lost detail: a 5,200 px photo came out at 1,300 px instead of [max]. [sample] is a power of two. */
internal fun decodeSize(width: Int, height: Int, max: Int): DecodeSize {
    val long = maxOf(width, height)
    if (long <= max) return DecodeSize(1, width, height)
    var sample = 1
    while (long / (sample * 2) >= max) sample *= 2
    fun scaled(side: Int) = (side.toLong() * max / long).toInt().coerceAtLeast(1)
    return DecodeSize(sample, scaled(width), scaled(height))
}

/**
 * ML Kit Text Recognition v2, Latin model bundled in the APK (ADR 0009): works offline from first launch, sends
 * nothing (the app has no network permission and its usage-logging backend is removed from the manifest).
 * Reads every photo twice, as it is and cleaned up; the engine compares the two (ADR 0011).
 * Images are at most [MAX_SIDE] px on the long side so memory stays bounded.
 */
class MlKitReceiptOcr : ReceiptOcr {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override suspend fun read(path: String): OcrReadings {
        val (bitmap, rotation) = withContext(Dispatchers.IO) { decode(path) }
        try {
            val original = lines(bitmap, rotation)
            // Same pixels, cleaned in place: no second full-size bitmap in memory. If this reading fails, the first stands.
            val cleaned = if (withContext(Dispatchers.Default) { PhotoCleaner.tryClean(bitmap) }) {
                try { lines(bitmap, rotation) } catch (_: OcrFailed) { emptyList() }
            } else {
                emptyList()
            }
            if (original.isEmpty() && cleaned.isEmpty()) throw OcrFailed("no-text")
            return OcrReadings(original, cleaned)
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun lines(bitmap: Bitmap, rotation: Int): List<OcrLine> {
        val text = suspendCancellableCoroutine { cont ->
            recognizer.process(InputImage.fromBitmap(bitmap, rotation))
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(OcrFailed("ocr", it)) }
        }
        return text.textBlocks.flatMap { block ->
            block.lines.mapNotNull { line ->
                val box = line.boundingBox ?: return@mapNotNull null
                OcrLine(line.text, box.left, box.top, box.right, box.bottom)
            }
        }
    }

    private fun decode(path: String): Pair<Bitmap, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0) throw OcrFailed("unreadable")
        val size = decodeSize(bounds.outWidth, bounds.outHeight, MAX_SIDE)
        val decoded = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply {
            inSampleSize = size.sample
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: throw OcrFailed("unreadable")
        val bitmap = if (maxOf(decoded.width, decoded.height) <= MAX_SIDE) decoded else {
            Bitmap.createScaledBitmap(decoded, size.width, size.height, true).also { if (it !== decoded) decoded.recycle() }
        }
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
