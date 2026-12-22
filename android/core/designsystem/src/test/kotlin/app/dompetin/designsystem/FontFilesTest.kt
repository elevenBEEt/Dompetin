package app.dompetin.designsystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/**
 * One fixed file per weight. A single variable file rendered every weight as Regular on the user's phone, while JVM
 * renders looked right, so no picture test can catch it: check the files themselves.
 */
class FontFilesTest {
    @Test
    fun everyWeightHasItsOwnFixedFile() {
        val weights = File("src/main/res/font").listFiles()!!.associate { f ->
            val b = ByteBuffer.wrap(f.readBytes())
            val tables = (0 until b.getShort(4).toInt()).associate { i ->
                val at = 12 + i * 16
                String(ByteArray(4) { b.get(at + it) }) to b.getInt(at + 8)
            }
            assertFalse("${f.name} is a variable font", "fvar" in tables)
            f.name to b.getShort(tables.getValue("OS/2") + 4).toInt()
        }
        assertEquals(mapOf("inter_regular.ttf" to 400, "inter_medium.ttf" to 500, "inter_semibold.ttf" to 600), weights)
    }
}
