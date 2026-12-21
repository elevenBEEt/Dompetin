package app.dompetin.database

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented (needs a device/emulator): persistence across a close/reopen cycle.
 * The v1→v2 migration is covered on the JVM by MigrationFromV1Test; an on-device MigrationTestHelper test is not written yet.
 */
@RunWith(AndroidJUnit4::class)
class DatabaseInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "instrumented-test.db"

    private fun open() = Room.databaseBuilder<DompetinDatabase>(context, name)
        .setDriver(AndroidSQLiteDriver())
        .build()

    @After
    fun cleanUp() {
        context.deleteDatabase(name)
    }

    @Test
    fun settingsSurviveReopen() = runTest {
        val first = open()
        try {
            first.settings().put(SettingEntity("currency", "IDR"))
        } finally {
            first.close()
        }
        val second = open()
        try {
            assertEquals("IDR", second.settings().get("currency"))
            assertNull(second.settings().get("missing"))
        } finally {
            second.close()
        }
    }
}
