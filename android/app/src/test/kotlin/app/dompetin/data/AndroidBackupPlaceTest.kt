package app.dompetin.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** The real folder code against a real DocumentsProvider backed by a directory (not a phone's own provider). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AndroidBackupPlaceTest {
    /** Document ids are paths relative to [root]. */
    class DirProvider : DocumentsProvider() {
        private fun file(id: String) = if (id == "root") root else File(root, id)
        private fun id(f: File) = if (f == root) "root" else f.relativeTo(root).path
        private fun MatrixCursor.put(f: File) {
            newRow().add(Document.COLUMN_DOCUMENT_ID, id(f)).add(Document.COLUMN_DISPLAY_NAME, f.name)
                .add(Document.COLUMN_LAST_MODIFIED, f.lastModified()).add(Document.COLUMN_SIZE, if (f.isDirectory) null else f.length())
                .add(Document.COLUMN_MIME_TYPE, if (f.isDirectory) Document.MIME_TYPE_DIR else "application/octet-stream")
        }
        private val cols = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE, Document.COLUMN_MIME_TYPE)
        override fun onCreate() = true
        override fun queryRoots(projection: Array<String>?): Cursor = MatrixCursor(arrayOf("root_id"))
        override fun isChildDocument(parent: String, child: String) = true
        override fun queryDocument(id: String, projection: Array<String>?): Cursor = MatrixCursor(projection ?: cols).apply { put(file(id)) }
        override fun queryChildDocuments(parent: String, projection: Array<String>?, sort: String?): Cursor =
            MatrixCursor(projection ?: cols).apply { (file(parent).listFiles() ?: throw FileNotFoundException(parent)).forEach { put(it) } }
        override fun createDocument(parent: String, mime: String, name: String): String =
            File(file(parent), name).also { if (mime == Document.MIME_TYPE_DIR) it.mkdir() else it.createNewFile() }.let(::id)
        override fun deleteDocument(id: String) { file(id).deleteRecursively() }
        override fun openDocument(id: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
            ParcelFileDescriptor.open(file(id), ParcelFileDescriptor.parseMode(mode))
    }

    /** Robolectric's resolver only makes the pre-Android 8 query call, which DocumentsProvider refuses; this passes it on. */
    class Bridge : ContentProvider() {
        private val real = DirProvider()
        override fun attachInfo(context: Context, info: ProviderInfo) { super.attachInfo(context, info); real.attachInfo(context, info) }
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor? = real.query(uri, projection, Bundle(), null)
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = real.call(method, arg, extras)
        override fun openFile(uri: Uri, mode: String) = real.openFile(uri, mode)
        override fun getType(uri: Uri): String? = real.getType(uri)
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var place: AndroidBackupPlace

    @Before
    fun setUp() {
        root = File(context.cacheDir, "tree").also { it.deleteRecursively(); it.mkdirs() }
        Robolectric.buildContentProvider(Bridge::class.java).create(ProviderInfo().apply {
            authority = AUTHORITY; exported = true; grantUriPermissions = true
            readPermission = android.Manifest.permission.MANAGE_DOCUMENTS; writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
        })
        place = AndroidBackupPlace(context)
        place.chooseFolder(DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root").toString())
    }

    @Test
    fun backupsAndPhotosAreWrittenListedReadAndDeleted() {
        assertTrue(place.photos().isEmpty())
        place.writePhoto("photo-1.dompetin", ByteArray(300) { 1 })
        place.writePhoto("photo-2.dompetin", ByteArray(10) { 2 })
        assertEquals("one photos folder", listOf(BackupPlace.PHOTOS), root.list()!!.toList())
        val again = AndroidBackupPlace(context) // a new process finds the same folder
        val photos = again.photos()
        assertEquals(mapOf("photo-1.dompetin" to 300L, "photo-2.dompetin" to 10L), photos.mapValues { it.value.size })
        assertArrayEquals(ByteArray(300) { 1 }, again.readPhoto(photos.getValue("photo-1.dompetin").id))
        again.writePhoto("photo-3.dompetin", ByteArray(1))
        assertEquals(1, root.list()!!.size)
        again.deletePhoto(photos.getValue("photo-2.dompetin").id)
        assertEquals(setOf("photo-1.dompetin", "photo-3.dompetin"), again.photos().keys)

        File(root, "holiday.jpg").writeText("x")
        place.write("dompetin-backup-2024-01-01-000000.dompetin", ByteArray(5))
        place.write("dompetin-backup-2024-01-02-000000.dompetin", ByteArray(6))
        assertEquals("newest first, only its own", listOf(6L, 5L), place.list().map { it.size })
        assertArrayEquals(ByteArray(6), place.read(place.list().first().id))
        place.delete(place.list().last().id)
        assertEquals(1, place.list().size)
    }

    @Test
    fun aDeletedFolderFailsInAWayTheAppHandles() {
        root.deleteRecursively()
        val e = runCatching { place.photos(); place.writePhoto("photo-1.dompetin", ByteArray(1)) }.exceptionOrNull()
        assertTrue("$e", e is IOException || e is IllegalArgumentException || e is SecurityException)
    }

    companion object {
        private const val AUTHORITY = "app.dompetin.test.documents"
        lateinit var root: File
    }
}
