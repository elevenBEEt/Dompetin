package app.dompetin.data

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.dompetin.bridge.NativeDompetinEngine
import app.dompetin.bridge.OcrLine
import app.dompetin.bridge.OcrReadings
import app.dompetin.database.BackupStore
import app.dompetin.database.DompetinDatabase
import app.dompetin.database.LedgerRepository
import app.dompetin.database.PhotoVault
import app.dompetin.database.ReceiptRepository
import app.dompetin.ui.AccountKindUi
import app.dompetin.ui.AppUi
import app.dompetin.ui.BackupSource
import app.dompetin.ui.ReceiptState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZoneOffset

/**
 * Receipt photos through backup and restore, phone to phone (PRD §22, §37.3): two complete apps, each with its own
 * database and its own real photo folder on disk, sharing one backup folder. Images are tiny generated PNGs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhotoBackupTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val folder = FakePlace()
    private val phones = mutableListOf<Phone>()
    private var now = 19_742L * 86_400_000L + 10 * 3_600_000L

    /** The real file store, in a folder of its own per phone. */
    private class DirContext(base: Context, private val dir: File) : android.content.ContextWrapper(base) { override fun getFilesDir() = dir }

    private inner class Phone(name: String, val place: FakePlace) {
        val dbName = "photos-$name.db"
        val dir = File(context.cacheDir, "phone-$name").also { it.deleteRecursively(); it.mkdirs() }
        val photoDir = File(dir, "receipts")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val db: DompetinDatabase
        val c: AppController
        val ui: AppUi get() = c.state.value!!

        init {
            context.deleteDatabase(dbName)
            db = Room.databaseBuilder<DompetinDatabase>(context, dbName).setDriver(AndroidSQLiteDriver()).build()
            val engine = NativeDompetinEngine()
            val repo = LedgerRepository(db, engine, clock = { now }, zone = { ZoneOffset.UTC })
            val receipts = ReceiptRepository(db, repo, clock = { now }, zone = { ZoneOffset.UTC })
            val ocr = object : ReceiptOcr { override suspend fun read(path: String) = OcrReadings(listOf(OcrLine("TOTAL 25.000", 10, 20, 400, 40))) }
            c = AppController(repo, engine, scope, clock = { now }, zone = { ZoneOffset.UTC }, backups = BackupStore(db, repo, File(dir, "backups"), clock = { now }),
                place = place, receipts = receipts, receiptFiles = AndroidReceiptFiles(DirContext(context, dir)), ocr = ocr)
            runBlocking { c.start().join() }
            phones += this
        }

        fun act(block: ((String?) -> Unit) -> Unit): String? = runBlocking {
            val d = CompletableDeferred<String?>(); block { d.complete(it) }; withTimeout(20_000) { d.await() }
        }
        fun waitFor(what: String, cond: () -> Boolean) = runBlocking {
            try { withTimeout(20_000) { while (!cond()) delay(20) } } catch (e: kotlinx.coroutines.TimeoutCancellationException) { throw AssertionError("never happened: $what", e) }
        }
        fun add(bytes: ByteArray): String {
            val before = ui.receipts!!.map { it.id }.toSet()
            assertNull(act { c.importReceipt({ bytes }, it) })
            val id = ui.receipts!!.map { it.id }.single { it !in before }
            waitFor("read") { ui.receipts!!.first { it.id == id }.state == ReceiptState.Review }
            return id
        }
        /** Finished photos only: one still being written has a ".tmp" name, and can be renamed away while it's read. */
        fun photos(): Map<String, ByteArray> = photoDir.listFiles().orEmpty().filterNot { it.name.endsWith(".tmp") }.associate { it.name to it.readBytes() }
        fun auto() = runBlocking { c.autoBackupIfDue().join() }
        fun close() { scope.cancel(); db.close(); context.deleteDatabase(dbName); dir.deleteRecursively() }
    }

    /** A real PNG that decodes, different for every [seed]. */
    private fun png(seed: Int): ByteArray {
        val bmp = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(0xFF000000.toInt() or (seed * 7919))
        return java.io.ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() + seed.toByte()
    }

    private lateinit var a: Phone

    @Before
    fun setUp() {
        a = Phone("a", folder)
        assertNull(a.act { a.c.addAccount("Cash", AccountKindUi.Cash, "1000000", true, it) })
    }

    @After fun tearDown() { phones.forEach { it.close() } }

    private fun backupFrom(p: Phone) {
        if (!folder.hasFolder) assertNull(p.act { p.c.chooseBackupFolder("content://tree", it) })
        assertNull(p.act { p.c.backupNow(it) })
    }

    private fun newest() = BackupSource.InFolder(folder.list().first().id)

    private fun same(x: Map<String, ByteArray>, y: Map<String, ByteArray>) {
        assertEquals(x.keys, y.keys)
        x.forEach { (k, v) -> assertArrayEquals(k, v, y[k]) }
    }

    @Test
    fun photosComeBackByteForByteOnANewPhone() {
        a.add(png(1)); val accepted = a.add(png(2))
        assertNull(a.act { a.c.acceptReceipt(accepted, app.dompetin.ui.ReceiptDraft("Warung", "25000", "", null, a.ui.form!!.defaultAccountId), it) })
        assertNull(a.act { a.c.setBackupPassword("pin 1234", it) })
        backupFrom(a)
        assertEquals("one file per photo, accepted receipts too", 2, folder.photos.size)
        folder.photos.values.forEach { assertFalse(String(it, Charsets.ISO_8859_1).contains("PNG")) }

        val b = Phone("b", folder)
        assertNull(b.act { b.c.restoreBackup(newest(), "pin 1234", it) })
        b.waitFor("photos back") { b.photos().size == 2 }
        same(a.photos(), b.photos())
        assertEquals("Rp 975.000", b.ui.home.safeToSpend)
        b.waitFor("shown") { b.ui.receipts!!.all { it.imagePath != null } && b.ui.settings!!.photosMissing == null }
        assertEquals("nothing half-written is left behind", 2, b.photoDir.listFiles()!!.size)
    }

    @Test
    fun onlyNewPhotosAreCopiedAndAPasswordChangeKeepsOldOnesReadable() {
        a.add(png(1)); backupFrom(a)
        assertEquals(1, folder.photoWrites)
        now += 1_000; backupFrom(a)
        assertEquals("already there", 1, folder.photoWrites)
        a.add(png(2)); assertNull(a.act { a.c.setBackupPassword("new one", it) })
        now += 1_000; backupFrom(a)
        assertEquals(2, folder.photoWrites)

        val b = Phone("b", folder)
        assertNull(b.act { b.c.restoreBackup(newest(), "new one", it) })
        b.waitFor("photos back") { b.photos().size == 2 }
        same(a.photos(), b.photos())
    }

    @Test
    fun anInterruptedCopyContinuesAndAHalfWrittenPhotoIsReplaced() {
        repeat(3) { a.add(png(it + 1)) }
        assertNull(a.act { a.c.chooseBackupFolder("content://tree", it) })
        folder.photoWritesLeft = 1
        assertEquals("Couldn't save to the backup folder. Choose the folder again.", a.act { a.c.backupNow(it) })
        assertTrue("no backup claims photos it doesn't have", folder.list().isEmpty())
        val (name, bytes) = folder.photos.entries.single().toPair()
        folder.photos[name] = bytes.copyOf(bytes.size / 2)
        folder.photoWritesLeft = Int.MAX_VALUE
        assertNull(a.act { a.c.backupNow(it) })
        assertEquals(3, folder.photos.size)

        val b = Phone("b", folder)
        assertNull(b.act { b.c.restoreBackup(newest(), null, it) })
        b.waitFor("photos back") { b.photos().size == 3 }
        same(a.photos(), b.photos())
    }

    @Test
    fun aBackupOpenedByHandSaysWhatIsMissingUntilTheFolderIsChosen() {
        a.add(png(1)); a.add(png(2)); backupFrom(a)
        val file = folder.files.values.single()
        // The folder app no longer has one of the photos, and the other phone has no folder chosen yet.
        folder.photos.remove(folder.photos.keys.first())
        val other = FakePlace().also { it.files.putAll(folder.files); it.photos.putAll(folder.photos) }
        val b = Phone("b", other)
        assertNull(b.act { b.c.restoreBackup(BackupSource.Picked { file }, null, it) })
        assertEquals("2 receipt photos aren't on this phone. Choose the backup folder to bring them back.", b.ui.settings!!.photosMissing)
        assertNull(b.act { b.c.chooseBackupFolder("content://tree", it) })
        b.waitFor("one is back") { b.ui.settings!!.photosMissing == "1 receipt photo isn't on this phone or in the backup folder." }
        assertEquals(1, b.photos().size)
    }

    @Test
    fun aDamagedPhotoIsNeverPutOnThePhone() {
        a.add(png(1)); backupFrom(a)
        val (name, bytes) = folder.photos.entries.single().toPair()
        folder.photos[name] = bytes.copyOf().also { it[bytes.size - 5] = (it[bytes.size - 5].toInt() xor 1).toByte() }
        val b = Phone("b", folder)
        assertNull(b.act { b.c.restoreBackup(newest(), null, it) })
        b.waitFor("said so") { b.ui.settings!!.photosMissing != null }
        runBlocking { b.c.refreshAsync().join() }
        assertTrue(b.photos().isEmpty())
        assertEquals(1, b.ui.receipts!!.size) // the receipt itself is there
    }

    @Test
    fun restoringKeepsThePhotosOfTheSafetyCopy() {
        backupFrom(a) // before any receipt
        a.add(png(1))
        assertNull(a.act { a.c.restoreBackup(newest(), null, it) })
        assertTrue(a.ui.receipts!!.isEmpty())
        assertEquals("the safety copy still needs it", 1, a.photos().size)
    }

    @Test
    fun aDiscardedPhotoLeavesTheFolderOnlyWhenNoKeptBackupHasIt() {
        val id = a.add(png(1)); val twin = a.add(png(1)); a.add(png(2)); backupFrom(a)
        assertEquals("the same photo twice is one file", 2, folder.photos.size)
        now += 86_400_000L
        assertNull(a.act { a.c.discardReceipt(id, it) })
        fun daily(times: Int) = repeat(times) { now += 86_400_000L; assertNull(a.act { a.c.backupNow(it) }) }
        daily(BackupPlace.KEEP + 1)
        assertEquals("its twin still uses it", 2, folder.photos.size)
        now += 1_000
        assertNull(a.act { a.c.discardReceipt(twin, it) })
        daily(BackupPlace.KEEP - 1)
        assertEquals("the oldest kept backup still has it", 2, folder.photos.size)
        daily(1)
        assertEquals(1, folder.photos.size)
    }

    @Test
    fun theFirstDailyBackupAfterUpdatingCopiesPhotosEvenIfNothingElseChanged() {
        a.add(png(1)); backupFrom(a)
        // As 0.4.9 left it: a backup of this very data, but no photos and no photo key.
        folder.photos.clear()
        runBlocking {
            val db = a.db
            val rest = db.backup().settings().filter { it.key != PhotoVault.KEY_SETTING }
            db.backup().clearSettings(); db.backup().insertSettings(rest)
            folder.lastFingerprint = BackupStore(db, LedgerRepository(db, NativeDompetinEngine()), File(a.dir, "x")).fingerprint()
        }
        now += 86_400_000L
        a.auto()
        assertEquals(1, folder.photos.size)
    }
}
