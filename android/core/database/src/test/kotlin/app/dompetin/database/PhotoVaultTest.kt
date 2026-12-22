package app.dompetin.database

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.MessageDigest

class PhotoVaultTest {
    private val photo = ByteArray(5_000) { (it * 31).toByte() }
    private val print = MessageDigest.getInstance("SHA-256").digest(photo).joinToString("") { "%02x".format(it) }
    private val vault = PhotoVault.create()

    @Test
    fun aPhotoComesBackExactlyAndTheFileShowsNothing() {
        val file = vault.seal(photo, print)
        assertEquals(photo.size + PhotoVault.OVERHEAD, file.size)
        assertArrayEquals(photo, vault.open(file, print))
        assertFalse(String(file, Charsets.ISO_8859_1).contains(String(photo, 0, 64, Charsets.ISO_8859_1)))
        assertFalse(vault.fileName(print).contains(print.take(8)))
        assertNotEquals(file.toList(), vault.seal(photo, print).toList()) // a fresh IV every time
    }

    @Test
    fun theKeySurvivesBeingStored() {
        val again = PhotoVault.decode(vault.encodedKey())!!
        assertEquals(vault.fileName(print), again.fileName(print))
        assertArrayEquals(photo, again.open(vault.seal(photo, print), print))
        assertNull(PhotoVault.decode(null)); assertNull(PhotoVault.decode("not a key")); assertNull(PhotoVault.decode("AAAA"))
    }

    @Test
    fun damagedForeignOrMixedUpFilesAreRefused() {
        val file = vault.seal(photo, print)
        for (i in listOf(0, 9, 12, 30, file.size - 1)) {
            assertNull("byte $i", vault.open(file.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }, print))
        }
        assertNull(vault.open(file.copyOf(file.size / 2), print))
        assertNull(vault.open(ByteArray(3), print))
        assertNull(PhotoVault.create().open(file, print))
        val other = "0".repeat(64)
        assertNull(vault.open(file, other)) // another receipt's file under this name
        assertNull(vault.open(vault.seal(photo, other), other)) // sealed under a fingerprint that isn't the photo's
    }
}
