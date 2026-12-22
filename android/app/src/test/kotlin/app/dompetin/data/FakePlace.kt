package app.dompetin.data

import java.io.IOException

/** The chosen folder, in memory. */
class FakePlace : BackupPlace {
    val files = linkedMapOf<String, ByteArray>()
    var failWrites = false
    /** Sealed photos, and how many writes to allow before the folder "disappears". */
    val photos = linkedMapOf<String, ByteArray>()
    var photoWritesLeft = Int.MAX_VALUE
    var photoWrites = 0
    private var folder: String? = null
    private var pw: String? = null
    override val folderName get() = folder
    override var auto = false
    override val password get() = pw
    override fun setPassword(password: String?) { pw = password }
    override var lastFingerprint: String? = null
    override var autoFailed = false
    override fun chooseFolder(folder: String): String { this.folder = "Backups"; return "Backups" }
    override fun write(name: String, bytes: ByteArray) { if (failWrites) throw IOException("full"); files[name] = bytes }
    override fun list() = files.keys.filter(::isOurs).sortedDescending().map { BackupFile(it, it, 0, files[it]!!.size.toLong()) }
    override fun read(id: String) = files[id] ?: throw IOException("gone")
    override fun delete(id: String) { files.remove(id) }
    override fun photos() = photos.mapValues { (k, v) -> PhotoFile("photo:$k", v.size.toLong()) }
    override fun writePhoto(name: String, bytes: ByteArray) {
        if (photoWritesLeft-- <= 0) throw IOException("gone")
        photoWrites++; photos[name] = bytes
    }
    override fun readPhoto(id: String) = photos[id.removePrefix("photo:")] ?: throw IOException("gone")
    override fun deletePhoto(id: String) { photos.remove(id.removePrefix("photo:")) }
}
