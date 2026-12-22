package app.dompetin.database

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Receipt photos in the backup folder (ADR 0012): one encrypted file per photo, written once, next to the backups.
 * The random [key] is stored in the settings table, so it travels inside every backup and is exactly as protected as the
 * backup is: with a backup password, nobody without it can open the photos; changing the password needs no re-encryption.
 *
 * File: `DOMPETIN` · `P` · version (1) · IV (12) · AES-256-GCM(photo), with the header and the photo's fingerprint as
 * associated data. The file name is a keyed hash, so it says nothing about the photo.
 */
class PhotoVault(private val key: ByteArray) {
    init { require(key.size == KEY_BYTES) { "photo key size" } }

    fun fileName(fingerprint: String): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }
        return PREFIX + hex(mac.doFinal(fingerprint.toByteArray(Charsets.UTF_8))).take(40) + SUFFIX
    }

    fun seal(photo: ByteArray, fingerprint: String, random: SecureRandom = SecureRandom()): ByteArray {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val out = ByteArray(photo.size + OVERHEAD)
        HEADER.copyInto(out); iv.copyInto(out, HEADER.size)
        cipher(Cipher.ENCRYPT_MODE, iv, fingerprint).doFinal(photo, 0, photo.size, out, HEADER.size + IV_BYTES)
        return out
    }

    /** The original photo, or null if [file] is damaged, was sealed with another key or isn't the photo [fingerprint] names. */
    fun open(file: ByteArray, fingerprint: String): ByteArray? {
        if (file.size < OVERHEAD || !file.copyOf(HEADER.size).contentEquals(HEADER)) return null
        val iv = file.copyOfRange(HEADER.size, HEADER.size + IV_BYTES)
        val start = HEADER.size + IV_BYTES
        val photo = try { cipher(Cipher.DECRYPT_MODE, iv, fingerprint).doFinal(file, start, file.size - start) } catch (_: AEADBadTagException) { return null }
        return photo.takeIf { hex(MessageDigest.getInstance("SHA-256").digest(it)) == fingerprint }
    }

    private fun cipher(mode: Int, iv: ByteArray, fingerprint: String) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        updateAAD(HEADER); updateAAD(fingerprint.toByteArray(Charsets.UTF_8))
    }

    fun encodedKey(): String = Base64.getEncoder().encodeToString(key)

    companion object {
        const val KEY_SETTING = "photo_key"
        const val PREFIX = "photo-"
        const val SUFFIX = ".dompetin"
        private const val KEY_BYTES = 32
        private const val IV_BYTES = 12
        private val HEADER = "DOMPETINP".toByteArray(Charsets.US_ASCII) + 1.toByte()
        /** A sealed file is exactly this much larger than the photo, which is how a half-written one is noticed. */
        val OVERHEAD = HEADER.size + IV_BYTES + 16

        fun create(random: SecureRandom = SecureRandom()) = PhotoVault(ByteArray(KEY_BYTES).also(random::nextBytes))

        fun decode(text: String?): PhotoVault? =
            text?.let { t -> runCatching { PhotoVault(Base64.getDecoder().decode(t)) }.getOrNull() }

        private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    }
}
