package app.dompetin.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DecodeSizeTest {
    @Test
    fun smallPhotosKeepTheirPixels() {
        assertEquals(DecodeSize(1, 1080, 2400), decodeSize(1080, 2400, 2560))
        assertEquals(DecodeSize(1, 2560, 1440), decodeSize(2560, 1440, 2560))
    }

    @Test
    fun bigPhotosComeOutAtTheLimitNotFarBelowIt() {
        // 5200 px used to be halved twice, to 1300.
        for ((w, h) in listOf(5200 to 3900, 4000 to 3000, 3000 to 4000, 8160 to 6120, 2561 to 1000, 12000 to 9000)) {
            val s = decodeSize(w, h, 2560)
            assertEquals("$w x $h", 2560, maxOf(s.width, s.height))
            val decoded = maxOf(w, h) / s.sample
            assertTrue("$w: decoded at $decoded", decoded in 2560..5120) // never enlarged, never more than twice too big
            assertEquals(w.toDouble() / h, s.width.toDouble() / s.height, 0.01)
        }
    }
}
