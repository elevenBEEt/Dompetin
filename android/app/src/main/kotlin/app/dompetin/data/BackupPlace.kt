package app.dompetin.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A backup file in the chosen folder. [id] is opaque to callers. */
data class BackupFile(val id: String, val name: String, val modified: Long, val size: Long)

/** A sealed receipt photo in the backup folder. [size] null = the folder's app doesn't say. */
data class PhotoFile(val id: String, val size: Long?)

/**
 * Where backups go on this phone (ADR 0008): the folder the user chose once, the automatic-backup switch and the
 * backup password. All of it is device-local and is never part of a backup itself (a folder permission or a
 * hardware-bound key would mean nothing on another phone).
 */
interface BackupPlace {
    val folderName: String?
    val hasFolder: Boolean get() = folderName != null
    var auto: Boolean
    val password: String?
    fun setPassword(password: String?)
    /** Fingerprint of the data in the last successful backup (see `BackupStore.fingerprint`). */
    var lastFingerprint: String?
    /** Set when an automatic backup failed, so Settings can say so; cleared by the next successful backup. */
    var autoFailed: Boolean

    /** Takes over [folder] (a document-tree URI from the system picker); returns its display name. */
    fun chooseFolder(folder: String): String

    fun write(name: String, bytes: ByteArray)
    fun list(): List<BackupFile>
    fun read(id: String): ByteArray
    fun delete(id: String)

    /** Sealed receipt photos in the [PHOTOS] folder inside the backup folder, by file name (ADR 0012). */
    fun photos(): Map<String, PhotoFile>
    /** Call [photos] first in every run. */
    fun writePhoto(name: String, bytes: ByteArray)
    fun readPhoto(id: String): ByteArray = read(id)
    fun deletePhoto(id: String) = delete(id)

    companion object {
        const val PHOTOS = "dompetin-photos"
        const val PREFIX = "dompetin-backup-"
        /** Dompetin keeps this many of its own backups in the folder and deletes older ones (never other files). */
        const val KEEP = 7
    }
}

/** [BackupPlace] on Android: Storage Access Framework folder, SharedPreferences, password sealed by AndroidKeyStore. */
class AndroidBackupPlace(context: Context) : BackupPlace {
    private val app = context.applicationContext
    private val resolver = app.contentResolver
    private val prefs = app.getSharedPreferences("backup_place", Context.MODE_PRIVATE)

    private val tree: Uri? get() = prefs.getString(KEY_FOLDER, null)?.let(Uri::parse)

    override val folderName: String? get() = tree?.let { prefs.getString(KEY_FOLDER_NAME, null) ?: "Backup folder" }

    override var auto: Boolean
        get() = prefs.getBoolean(KEY_AUTO, false)
        set(v) { prefs.edit().putBoolean(KEY_AUTO, v).apply() }

    override var lastFingerprint: String?
        get() = prefs.getString(KEY_FINGERPRINT, null)
        set(v) { prefs.edit().putString(KEY_FINGERPRINT, v).apply() }

    override var autoFailed: Boolean
        get() = prefs.getBoolean(KEY_AUTO_FAILED, false)
        set(v) { prefs.edit().putBoolean(KEY_AUTO_FAILED, v).apply() }

    override val password: String?
        get() = prefs.getString(KEY_PASSWORD, null)?.let { sealed ->
            runCatching {
                val raw = Base64.decode(sealed, Base64.NO_WRAP)
                val cipher = Cipher.getInstance(TRANSFORM)
                cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
                String(cipher.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
            }.getOrNull() // key gone (e.g. lock screen reset): behave as if no password was saved
        }

    override fun setPassword(password: String?) {
        if (password.isNullOrEmpty()) { prefs.edit().remove(KEY_PASSWORD).apply(); return }
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val sealed = cipher.iv + cipher.doFinal(password.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(KEY_PASSWORD, Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
    }

    override fun chooseFolder(folder: String): String {
        val uri = Uri.parse(folder)
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        resolver.takePersistableUriPermission(uri, flags)
        tree?.takeIf { it != uri }?.let { old -> runCatching { resolver.releasePersistableUriPermission(old, flags) } }
        val name = runCatching {
            resolver.query(folderDoc(uri), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: "Backup folder"
        prefs.edit().putString(KEY_FOLDER, folder).putString(KEY_FOLDER_NAME, name).apply()
        return name
    }

    override fun write(name: String, bytes: ByteArray) = writeInto(folderDoc(tree ?: throw IOException("no folder")), name, bytes)

    /** The photos folder found (or made) in this run. */
    private var photoDir: Uri? = null

    override fun photos(): Map<String, PhotoFile> {
        photoDir = null
        val t = tree ?: return emptyMap()
        val dir = children(t, DocumentsContract.getTreeDocumentId(t))
            .firstOrNull { it.name == BackupPlace.PHOTOS && it.mime == DocumentsContract.Document.MIME_TYPE_DIR } ?: return emptyMap()
        photoDir = DocumentsContract.buildDocumentUriUsingTree(t, dir.id)
        return children(t, dir.id).associate { it.name to PhotoFile(it.id, it.size) }
    }

    override fun writePhoto(name: String, bytes: ByteArray) {
        val t = tree ?: throw IOException("no folder")
        val dir = photoDir ?: DocumentsContract.createDocument(resolver, folderDoc(t), DocumentsContract.Document.MIME_TYPE_DIR, BackupPlace.PHOTOS)
            ?.also { photoDir = it } ?: throw IOException("could not create")
        writeInto(dir, name, bytes)
    }

    private fun writeInto(dir: Uri, name: String, bytes: ByteArray) {
        val doc = DocumentsContract.createDocument(resolver, dir, "application/octet-stream", name)
            ?: throw IOException("could not create")
        try {
            (resolver.openOutputStream(doc, "wt") ?: throw IOException("no stream")).use { it.write(bytes) }
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, doc) } // never leave a half-written backup
            throw e
        }
    }

    override fun list(): List<BackupFile> {
        val t = tree ?: return emptyList()
        return children(t, DocumentsContract.getTreeDocumentId(t)).filter { isOurs(it.name) }
            .map { BackupFile(it.id, it.name, it.modified ?: 0, it.size ?: 0) }.sortedByDescending { it.name }
    }

    private class Child(val id: String, val name: String, val modified: Long?, val size: Long?, val mime: String?)

    private fun children(t: Uri, parentId: String): List<Child> {
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val out = mutableListOf<Child>()
        resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(t, parentId), cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                out += Child(c.getString(0), c.getString(1) ?: continue, if (c.isNull(2)) null else c.getLong(2), if (c.isNull(3)) null else c.getLong(3), c.getString(4))
            }
        } ?: throw IOException("folder not readable")
        return out
    }

    override fun read(id: String): ByteArray {
        val t = tree ?: throw IOException("no folder")
        val doc = DocumentsContract.buildDocumentUriUsingTree(t, id)
        return (resolver.openInputStream(doc) ?: throw IOException("no stream")).use { it.readBytes() }
    }

    override fun delete(id: String) {
        val t = tree ?: return
        DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(t, id))
    }

    private fun folderDoc(t: Uri) = DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t))

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private companion object {
        const val KEY_FOLDER = "folder"
        const val KEY_FOLDER_NAME = "folder_name"
        const val KEY_AUTO = "auto"
        const val KEY_FINGERPRINT = "fingerprint"
        const val KEY_AUTO_FAILED = "auto_failed"
        const val KEY_PASSWORD = "password_sealed"
        const val KEY_ALIAS = "dompetin_backup_password"
        const val TRANSFORM = "AES/GCM/NoPadding"
    }
}

/** True for files Dompetin itself made, the only ones it ever lists or deletes. */
fun isOurs(name: String) = name.startsWith(BackupPlace.PREFIX) && name.endsWith(".dompetin")
