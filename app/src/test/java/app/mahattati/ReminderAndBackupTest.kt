package app.mahattati

import android.app.Application
import android.app.NotificationManager
import android.app.job.JobScheduler
import androidx.test.core.app.ApplicationProvider
import app.mahattati.data.Backup
import app.mahattati.data.Fill
import app.mahattati.data.FillLog
import app.mahattati.data.FuelStats.DAY_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderAndBackupTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val log = FillLog(app)
    private val notices = shadowOf(app.getSystemService(NotificationManager::class.java))

    private fun check(day: Int): Int {
        app.getSystemService(NotificationManager::class.java).cancelAll()
        OilReminder.check(app, day * DAY_MS)
        return notices.size()
    }

    @Test fun oilNoticesOnceNearAndOnceDue() {
        log.oilChangedAt = 0
        log.oilInterval = 2_000
        log.save(Fill(1, 0, "a", odometer = 100))
        log.save(Fill(2, 10 * DAY_MS, "a", odometer = 1_100)) // 100 km a day, 900 left.
        assertEquals(0, check(day = 11))
        assertEquals(1, check(day = 15))
        assertEquals(0, check(day = 16))
        assertEquals(1, check(day = 20))
        assertEquals(0, check(day = 30))
        log.oilChangedAt = 2_000
        assertEquals(0, check(day = 20))
    }

    @Test fun blockedNoticesAreNotCountedAsSent() {
        log.oilChangedAt = 0
        log.save(Fill(1, 0, "a", odometer = 20_000))
        notices.setNotificationsEnabled(false)
        assertEquals(0, check(day = 1))
        notices.setNotificationsEnabled(true)
        assertEquals(1, check(day = 1))
    }

    @Test fun dailyJobIsScheduled() {
        OilReminder.schedule(app)
        assertNotNull(app.getSystemService(JobScheduler::class.java).getPendingJob(1))
    }

    @Test fun backupRoundTrip() {
        log.save(Fill(1, 5, "أ", 50.5, 20.0, 900))
        log.price = 2.33
        log.car = log.addCar("ب")
        log.oilChangedAt = 700
        log.save(Fill(2, 6, "x", car = log.car.id))
        val text = log.backup()
        app.getSharedPreferences("fills", 0).edit().clear().commit()
        val backup = Backup.read(text)!!
        assertEquals(2, backup.fillCount)
        log.restore(backup)
        assertEquals("ب", log.car.name)
        assertEquals(700, log.oilChangedAt)
        log.car = log.cars()[0]
        assertEquals(listOf(Fill(1, 5, "أ", 50.5, 20.0, 900)), log.fills())
        assertEquals(2.33, log.price!!, 0.0)
        assertEquals(2, log.addCar("ج").id)
    }

    @Test fun brokenBackupsAreRefused() {
        fun values(v: String) = """{"app":"mahattati","version":1,"values":{$v}}"""
        assertNotNull(Backup.read(values("")))
        listOf(
            "", "hello", "[]", """{"app":"other","version":1,"values":{}}""",
            """{"app":"mahattati","version":2,"values":{}}""",
            values(""""list":"broken""""), values(""""cars":"[]""""),
            values(""""list":"[{\"id\":1,\"time\":1,\"station\":\"a\",\"car\":7}]""""),
        ).forEach { assertNull(it, Backup.read(it)) }
    }
}
