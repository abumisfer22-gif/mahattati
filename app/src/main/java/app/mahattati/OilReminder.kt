package app.mahattati

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import app.mahattati.data.FillLog
import app.mahattati.ui.MainActivity

/** Checks once a day whether a car is close to its oil change. */
@SuppressLint("SpecifyJobSchedulerIdRange")
class OilReminderJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        OilReminder.check(this, System.currentTimeMillis())
        return false
    }

    override fun onStopJob(params: JobParameters) = false
}

object OilReminder {
    private const val CHANNEL = "oil"
    private const val JOB = 1
    private const val DAY_MS = 86_400_000L

    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (scheduler.getPendingJob(JOB) != null) return
        scheduler.schedule(
            JobInfo.Builder(JOB, ComponentName(context, OilReminderJob::class.java))
                .setPeriodic(DAY_MS)
                .setPersisted(true)
                .build()
        )
    }

    /** Notifies once when a change is near, and once when it is due. */
    fun check(context: Context, now: Long) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        val log = FillLog(context)
        for (car in log.cars()) {
            val left = log.oilEstimate(car.id, now) ?: continue
            if (left > FillLog.OIL_SOON_KM) continue
            val due = left <= 0
            if (!log.markOilTold(car.id, due)) continue
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "تذكير تغيير الزيت", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            manager.notify(
                car.id,
                Notification.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_oil)
                    .setColor(context.getColor(R.color.brand))
                    .setContentTitle(if (due) "حان موعد تغيير الزيت" else "اقترب موعد تغيير الزيت")
                    .setContentText(if (due) car.name else "${car.name}: باقي نحو $left كم")
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
            )
        }
    }
}
