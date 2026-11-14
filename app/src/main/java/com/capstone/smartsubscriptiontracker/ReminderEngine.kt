package com.capstone.smartsubscriptiontracker

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.capstone.smartsubscriptiontracker.data.BillingCycle
import com.capstone.smartsubscriptiontracker.data.IntervalUnit
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/* ------------------------- Saved reminder settings ------------------------- */

/** Reminder settings live on the phone, because the alarms live on the phone too. */
object ReminderPrefs {
    private const val FILE = "reminder_prefs"

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(c: Context): ReminderSettings {
        val p = prefs(c)
        val d = ReminderSettings()
        return ReminderSettings(
            enabled = p.getBoolean("enabled", d.enabled),
            sevenDays = p.getBoolean("seven", d.sevenDays),
            threeDays = p.getBoolean("three", d.threeDays),
            oneDayMorning = p.getBoolean("oneAm", d.oneDayMorning),
            oneDayEvening = p.getBoolean("onePm", d.oneDayEvening),
            renewalDay = p.getBoolean("day0", d.renewalDay),
            morning = minutesToTime(p.getInt("morning", 9 * 60)),
            evening = minutesToTime(p.getInt("evening", 17 * 60))
        )
    }

    fun save(c: Context, s: ReminderSettings) {
        prefs(c).edit()
            .putBoolean("enabled", s.enabled)
            .putBoolean("seven", s.sevenDays)
            .putBoolean("three", s.threeDays)
            .putBoolean("oneAm", s.oneDayMorning)
            .putBoolean("onePm", s.oneDayEvening)
            .putBoolean("day0", s.renewalDay)
            .putInt("morning", s.morning.hour * 60 + s.morning.minute)
            .putInt("evening", s.evening.hour * 60 + s.evening.minute)
            .apply()
    }

    /** Keys of reminders already shown, so rebuilding the schedule never repeats one. */
    fun fired(c: Context): Set<String> = prefs(c).getStringSet("fired", emptySet()) ?: emptySet()

    fun markFired(c: Context, key: String) {
        val updated = (fired(c) + key).toList().takeLast(300).toSet()
        prefs(c).edit().putStringSet("fired", updated).apply()
    }

    fun clearFired(c: Context) {
        prefs(c).edit().remove("fired").apply()
    }

    private fun minutesToTime(m: Int): LocalTime = LocalTime.of((m / 60).coerceIn(0, 23), (m % 60).coerceIn(0, 59))
}

/* --------------------- Local copy of the subscriptions --------------------- */

/**
 * The background jobs cannot read Firestore, so the app keeps a small local copy
 * of what the reminders need (name, price, cycle, renewal date).
 */
object ReminderStore {
    private const val KEY = "snapshot"

    private fun prefs(c: Context) =
        c.applicationContext.getSharedPreferences("reminder_prefs", Context.MODE_PRIVATE)

    fun save(c: Context, items: List<CostItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id).put("name", it.name).put("serviceId", it.serviceId)
                    .put("category", it.category).put("price", it.price).put("currency", it.currency)
                    .put("cycle", it.cycle.name).put("interval", it.interval).put("unit", it.unit.name)
                    .put("renewal", it.nextRenewal.toString())
            )
        }
        prefs(c).edit().putString(KEY, arr.toString()).apply()
    }

    fun load(c: Context): List<CostItem> = try {
        val arr = JSONArray(prefs(c).getString(KEY, "[]"))
        List(arr.length()) {
            val o = arr.getJSONObject(it)
            CostItem(
                id = o.getString("id"), name = o.getString("name"),
                serviceId = o.optString("serviceId"), category = o.optString("category"),
                price = o.getDouble("price"), currency = o.getString("currency"),
                cycle = BillingCycle.valueOf(o.getString("cycle")),
                interval = o.getInt("interval"), unit = IntervalUnit.valueOf(o.getString("unit")),
                nextRenewal = LocalDate.parse(o.getString("renewal"))
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun clear(c: Context) {
        prefs(c).edit().remove(KEY).apply()
    }
}

/* ------------------------------ Notifications ------------------------------ */

object ReminderNotifier {
    const val CHANNEL_ID = "renewal_reminders"

    /** On Android 13+ the user must allow notifications; before that it is automatic. */
    fun canNotify(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    fun ensureChannel(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Renewal reminders", NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "Heads-up before a subscription renews" }
            c.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    /** Returns false when notifications are blocked. */
    @SuppressLint("MissingPermission")
    fun show(c: Context, id: Int, title: String, body: String): Boolean {
        val app = c.applicationContext
        val manager = NotificationManagerCompat.from(app)
        if (!canNotify(app) || !manager.areNotificationsEnabled()) return false
        ensureChannel(app)

        val launch = app.packageManager.getLaunchIntentForPackage(app.packageName)
            ?.apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP }
        val pending = launch?.let {
            PendingIntent.getActivity(app, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val notification = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFFFB22E.toInt())
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        manager.notify(id, notification)
        return true
    }
}

/* --------------------------------- Workers --------------------------------- */

/** Fires one reminder at its scheduled time. */
class ReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val app = applicationContext
        // Do nothing if the user turned reminders off or signed out since this was scheduled.
        if (!ReminderPrefs.load(app).enabled || FirebaseAuth.getInstance().currentUser == null) {
            return Result.success()
        }
        val key = inputData.getString("key") ?: return Result.success()
        val title = inputData.getString("title") ?: return Result.success()
        val body = inputData.getString("body") ?: return Result.success()
        if (key in ReminderPrefs.fired(app)) return Result.success()

        if (ReminderNotifier.show(app, key.hashCode(), title, body)) {
            ReminderPrefs.markFired(app, key)
        }
        return Result.success()
    }
}

/** Runs twice a day so reminders keep being scheduled even if the app is not opened. */
class ReminderRefreshWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        ReminderScheduler.replan(applicationContext)
        return Result.success()
    }
}

/* -------------------------------- Scheduler -------------------------------- */

object ReminderScheduler {
    private const val TAG = "subify_reminder"
    private const val REFRESH = "subify_reminder_refresh"
    private const val GRACE_MINUTES = 120L

    /** Call whenever the subscriptions or the on/off switch change. */
    fun sync(context: Context, items: List<CostItem>, settings: ReminderSettings) {
        val app = context.applicationContext
        ReminderPrefs.save(app, settings)
        ReminderStore.save(app, items)
        replan(app)
        if (settings.enabled) {
            val refresh = PeriodicWorkRequestBuilder<ReminderRefreshWorker>(12, TimeUnit.HOURS).build()
            WorkManager.getInstance(app)
                .enqueueUniquePeriodicWork(REFRESH, ExistingPeriodicWorkPolicy.KEEP, refresh)
        } else {
            WorkManager.getInstance(app).cancelUniqueWork(REFRESH)
        }
    }

    /** Turn all reminders on or off (the Settings toggle). */
    fun setEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        ReminderPrefs.save(app, ReminderPrefs.load(app).copy(enabled = enabled))
        replan(app)
    }

    /** Rebuild the schedule from the saved settings and the local copy of the subscriptions. */
    fun replan(context: Context) {
        val app = context.applicationContext
        val work = WorkManager.getInstance(app)
        work.cancelAllWorkByTag(TAG)

        val settings = ReminderPrefs.load(app)
        if (!settings.enabled) return

        val now = LocalDateTime.now()
        val fired = ReminderPrefs.fired(app)
        planReminders(ReminderStore.load(app), settings, now, graceMinutes = GRACE_MINUTES)
            .filter { it.key !in fired }
            .forEach { e ->
                val delay = Duration.between(now, e.at).toMillis().coerceAtLeast(0L)
                val request = OneTimeWorkRequestBuilder<ReminderWorker>()
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .setInputData(workDataOf("key" to e.key, "title" to e.title(), "body" to e.body()))
                    .addTag(TAG)
                    .build()
                work.enqueueUniqueWork(e.key, ExistingWorkPolicy.REPLACE, request)
            }
    }

    /** Sign out or delete account: nothing should fire for this user any more. */
    fun cancelAll(context: Context) {
        val app = context.applicationContext
        val work = WorkManager.getInstance(app)
        work.cancelAllWorkByTag(TAG)
        work.cancelUniqueWork(REFRESH)
        ReminderStore.clear(app)
        ReminderPrefs.clearFired(app)
    }
}