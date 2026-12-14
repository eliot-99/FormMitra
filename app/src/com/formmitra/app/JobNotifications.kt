package com.formmitra.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Branded job notifications and the offline-friendly background feed checker.
 *
 * A new listing is only announced after a successful live-feed fetch and a
 * diff against the fingerprints already seen on this phone. The first fetch
 * establishes the baseline silently, so installing/updating the app never
 * produces a burst of notifications for jobs that were already there.
 */
object JobNotifications {
    const val CHANNEL_NEW_JOBS = "new-job-alerts"
    const val CHANNEL_REMINDERS = "job-reminders-v2"
    const val ACTION_SAVE_JOB = "com.formmitra.app.action.SAVE_JOB"
    const val EXTRA_OPEN_JOB_ID = "openJobId"

    private const val PREFS = "job-notifications"
    private const val KEY_BASELINE_READY = "baseline-ready"
    private const val KEY_SEEN = "seen-fingerprints"
    private const val KEY_LATEST = "latest-fingerprints"
    private const val GROUP_NEW_JOBS = "formmitra-new-jobs"
    private const val PERIODIC_JOB_ID = 7301
    private const val ONE_OFF_JOB_ID = 7302
    private const val SUMMARY_ID = 730300

    private val navy = 0xFF0B2340.toInt()
    private val teal = 0xFF087F5B.toInt()

    fun ensureChannels(ctx: Context) {
        try { ensureChannelsInner(ctx) } catch (e: Throwable) { }
    }

    private fun ensureChannelsInner(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_NEW_JOBS) == null) {
            nm.createNotificationChannel(NotificationChannel(
                CHANNEL_NEW_JOBS,
                "New Sarkari job alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "A popup when a new verified government job notice appears in FormMitra."
                enableVibration(true)
                setShowBadge(true)
            })
        }
        if (nm.getNotificationChannel(CHANNEL_REMINDERS) == null) {
            nm.createNotificationChannel(NotificationChannel(
                CHANNEL_REMINDERS,
                "Job last-date reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Closing-date reminders for jobs you choose to follow."
                enableVibration(true)
                setShowBadge(true)
            })
        }
    }

    fun notificationsAllowed(ctx: Context, channelId: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED) return false
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = nm.getNotificationChannel(channelId)
            if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
                return false
            }
        }
        return true
    }

    /** Schedule the recurring check and one prompt check after app open/boot. */
    fun scheduleChecks(ctx: Context, runSoon: Boolean = false) {
        // Never let background scheduling crash app startup (v2.3 regression).
        try { scheduleChecksInner(ctx, runSoon) } catch (e: Throwable) { }
    }

    private fun scheduleChecksInner(ctx: Context, runSoon: Boolean) {
        ensureChannels(ctx)
        val scheduler = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        val component = ComponentName(ctx, JobCheckService::class.java)
        if (scheduler.getPendingJob(PERIODIC_JOB_ID) == null) {
            val periodic = JobInfo.Builder(PERIODIC_JOB_ID, component)
                .setPeriodic(TimeUnit.HOURS.toMillis(6))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build()
            scheduler.schedule(periodic)
        }
        if (runSoon && scheduler.getPendingJob(ONE_OFF_JOB_ID) == null) {
            val oneOff = JobInfo.Builder(ONE_OFF_JOB_ID, component)
                .setMinimumLatency(TimeUnit.SECONDS.toMillis(20))
                .setOverrideDeadline(TimeUnit.MINUTES.toMillis(15))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .build()
            scheduler.schedule(oneOff)
        }
    }

    private fun fingerprint(job: Job): String =
        listOf(job.id, job.lastDate, job.status, job.posts.toString()).joinToString("|")

    private fun seenFingerprints(ctx: Context): MutableSet<String> =
        HashSet(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_SEEN, emptySet()) ?: emptySet())

    private fun latestFingerprints(ctx: Context, seen: Set<String>): MutableMap<String, String> {
        val stored = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_LATEST, emptySet()) ?: emptySet()
        val source = if (stored.isNotEmpty()) stored else seen
        val latest = HashMap<String, String>()
        source.forEach { fp ->
            val id = fp.substringBefore('|')
            val previous = latest[id]
            // Migration fallback: the latest ISO date is the newest snapshot.
            if (previous == null || fp > previous) latest[id] = fp
        }
        return latest
    }

    private fun saveSeen(ctx: Context, seen: Set<String>, jobs: List<Job> = emptyList()) {
        val latest = latestFingerprints(ctx, seen)
        jobs.forEach { latest[it.id] = fingerprint(it) }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_BASELINE_READY, true)
            .putStringSet(KEY_SEEN, HashSet(seen))
            .putStringSet(KEY_LATEST, HashSet(latest.values))
            .apply()
    }

    /**
     * Diff a freshly fetched feed. Returns how many job popups were posted.
     * Foreground fetches pass notify=false because the user is already looking
     * at the refreshed list; they still advance the seen baseline.
     */
    @Synchronized
    fun processFetched(ctx: Context, jobs: List<Job>, notify: Boolean): Int {
        return try { processFetchedInner(ctx, jobs, notify) } catch (e: Throwable) { 0 }
    }

    private fun processFetchedInner(ctx: Context, jobs: List<Job>, notify: Boolean): Int {
        ensureChannels(ctx)
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = jobs.associateBy { fingerprint(it) }
        if (!prefs.getBoolean(KEY_BASELINE_READY, false)) {
            saveSeen(ctx, current.keys, jobs)
            return 0
        }

        val seen = seenFingerprints(ctx)
        val latest = latestFingerprints(ctx, seen)
        val unseen = jobs.filter { fingerprint(it) !in seen }
        val bookmarks = Jobs.bookmarks(ctx)
        val alertIds = jobs.filter {
            it.id in latest && (Jobs.reminderSet(ctx, it.id) || it.id in bookmarks)
        }.map { it.id }.toSet()
        fun alertRelated(job: Job): Boolean = job.id in alertIds

        // Move/cancel an existing alert as soon as its notice changes, even
        // if notification permission is currently denied.
        unseen.filter { alertRelated(it) && Jobs.reminderSet(ctx, it.id) }.forEach { job ->
            val previousLastDate = latest[job.id]?.split('|')?.getOrNull(1)
            if (previousLastDate != job.lastDate) {
                if (job.daysLeft() >= 0) Jobs.scheduleReminder(ctx, job)
                else Jobs.cancelReminder(ctx, job)
            }
        }

        val selected = if (notify) {
            unseen.filter { it.daysLeft() >= 0 || alertRelated(it) }
        } else {
            // Foreground refresh already shows new jobs in the list, but a
            // saved/alert job changing its last date still deserves a popup.
            unseen.filter { alertRelated(it) }
        }
        var posted = 0

        if (selected.isNotEmpty()) {
            if (!notificationsAllowed(ctx, CHANNEL_NEW_JOBS)) {
                // Keep them unseen: if the user enables notifications later,
                // the next successful check can still announce them once.
                return 0
            }
            val shown = selected.take(3)
            shown.forEach { job ->
                val previousLastDate = latest[job.id]?.split('|')?.getOrNull(1)
                if (showNewJob(
                        ctx, job,
                        updated = job.id in latest,
                        previousLastDate = previousLastDate,
                        alertRelated = alertRelated(job)
                    )) posted++
            }
            if (notify && selected.size > shown.size) {
                showSummary(ctx, selected)
            }
            if (posted == 0 && selected.size <= shown.size) return 0
        }

        // Closed unseen notices are consumed silently. Announced/foreground
        // notices are consumed too; fingerprints for removed jobs are kept so
        // a feed flicker cannot re-announce the same notice.
        seen.addAll(current.keys)
        saveSeen(ctx, seen, jobs)
        return posted
    }

    fun putJobExtras(intent: Intent, job: Job): Intent = intent.apply {
        putExtra(EXTRA_OPEN_JOB_ID, job.id)
        putExtra("jobTitle", job.title)
        putExtra("jobOrg", job.org)
        putExtra("jobCategory", job.category)
        putExtra("jobPosts", job.posts)
        putExtra("jobQualification", job.qualification)
        putExtra("jobQualDetail", job.qualDetail)
        putExtra("jobAdvt", job.advt)
        putExtra("jobStart", job.start)
        putExtra("jobLastDate", job.lastDate)
        putExtra("jobFee", job.fee)
        putExtra("jobApplyUrl", job.applyUrl)
        putExtra("jobOfficialUrl", job.officialUrl)
        putExtra("jobPresetPhoto", job.presetPhoto)
        putExtra("jobPresetSig", job.presetSig)
        putExtra("jobStatus", job.status)
    }

    fun jobFromIntent(intent: Intent?): Job? {
        if (intent == null) return null
        val id = intent.getStringExtra(EXTRA_OPEN_JOB_ID)
            ?: intent.getStringExtra("id") ?: return null
        val title = intent.getStringExtra("jobTitle")
            ?: intent.getStringExtra("title") ?: return null
        return Job(
            id = id,
            title = title,
            org = intent.getStringExtra("jobOrg") ?: intent.getStringExtra("org") ?: "",
            category = intent.getStringExtra("jobCategory") ?: "Sarkari Jobs",
            posts = intent.getIntExtra("jobPosts", 0),
            qualification = intent.getStringExtra("jobQualification") ?: "",
            qualDetail = intent.getStringExtra("jobQualDetail") ?: "",
            advt = intent.getStringExtra("jobAdvt") ?: "",
            start = intent.getStringExtra("jobStart") ?: "",
            lastDate = intent.getStringExtra("jobLastDate")
                ?: intent.getStringExtra("lastDate") ?: "",
            fee = intent.getStringExtra("jobFee") ?: "Check official notice",
            applyUrl = intent.getStringExtra("jobApplyUrl") ?: "",
            officialUrl = intent.getStringExtra("jobOfficialUrl") ?: "",
            presetPhoto = intent.getStringExtra("jobPresetPhoto") ?: "",
            presetSig = intent.getStringExtra("jobPresetSig") ?: "",
            status = intent.getStringExtra("jobStatus") ?: "open"
        )
    }

    private fun detailPendingIntent(ctx: Context, job: Job, requestSalt: Int): PendingIntent {
        val open = putJobExtras(Intent(ctx, MainActivity::class.java), job).apply {
            action = "com.formmitra.app.action.OPEN_JOB." + job.id
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("openJobs", true)
        }
        return PendingIntent.getActivity(
            ctx, job.id.hashCode() xor requestSalt, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun applyPendingIntent(ctx: Context, job: Job): PendingIntent? {
        if (!job.applyUrl.startsWith("https://")) return null
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(job.applyUrl)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        return PendingIntent.getActivity(
            ctx, job.id.hashCode() xor 0x4150504C, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun savePendingIntent(ctx: Context, job: Job): PendingIntent {
        val save = putJobExtras(Intent(ctx, NotificationActionReceiver::class.java), job).apply {
            action = ACTION_SAVE_JOB
        }
        return PendingIntent.getBroadcast(
            ctx, job.id.hashCode() xor 0x53415645, save,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun fmtDate(iso: String): String {
        val cal = Job.parseDate(iso) ?: return iso
        return SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(cal.time)
    }

    private fun daysLabel(job: Job): String = when (val days = job.daysLeft()) {
        0 -> "Last date today"
        1 -> "1 day left"
        else -> if (days > 1) "$days days left" else "Closed"
    }

    private fun postsLabel(job: Job): String = when {
        job.posts == 1 -> "1 post"
        job.posts > 1 -> "${job.posts} posts"
        else -> "Posts in notice"
    }

    private fun remoteViews(
        ctx: Context,
        layoutId: Int,
        eyebrow: String,
        job: Job,
        body: String,
        primaryLabel: String,
        secondaryLabel: String,
        primaryIntent: PendingIntent,
        secondaryIntent: PendingIntent?
    ): RemoteViews {
        return RemoteViews(ctx.packageName, layoutId).apply {
            setImageViewResource(R.id.notification_logo, R.drawable.logo_mark)
            setTextViewText(R.id.notification_eyebrow, eyebrow)
            setTextViewText(R.id.notification_title, job.title)
            setTextViewText(
                R.id.notification_meta,
                "${job.org}  •  ${postsLabel(job)}  •  ${daysLabel(job)}"
            )
            setTextViewText(R.id.notification_body, body)
            setTextViewText(
                R.id.notification_footer,
                "Last date ${fmtDate(job.lastDate)}  •  Official notice only"
            )
            setTextViewText(R.id.notification_primary, primaryLabel)
            setOnClickPendingIntent(R.id.notification_root, primaryIntent)
            setOnClickPendingIntent(R.id.notification_primary, primaryIntent)
            if (secondaryIntent != null) {
                setTextViewText(R.id.notification_secondary, secondaryLabel)
                setOnClickPendingIntent(R.id.notification_secondary, secondaryIntent)
            } else {
                setViewVisibility(R.id.notification_secondary, android.view.View.GONE)
            }
        }
    }

    private fun builder(ctx: Context, channelId: String): Notification.Builder =
        if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, channelId)
        else @Suppress("DEPRECATION") Notification.Builder(ctx)

    private fun brandedNotification(
        ctx: Context,
        channelId: String,
        eyebrow: String,
        headline: String,
        job: Job,
        body: String,
        primaryLabel: String,
        secondaryLabel: String,
        secondaryIntent: PendingIntent?,
        group: String? = null
    ): Notification {
        ensureChannels(ctx)
        val detail = detailPendingIntent(ctx, job, channelId.hashCode())
        val collapsed = remoteViews(
            ctx, R.layout.notification_job, eyebrow, job, body,
            primaryLabel, secondaryLabel, detail, secondaryIntent
        )
        val expanded = remoteViews(
            ctx, R.layout.notification_job_big, eyebrow, job, body,
            primaryLabel, secondaryLabel, detail, secondaryIntent
        )
        val logo = try {
            BitmapFactory.decodeResource(ctx.resources, R.drawable.logo_mark)
        } catch (e: Exception) { null }
        return builder(ctx, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .apply { if (logo != null) setLargeIcon(logo) }
            .setColor(teal)
            .setContentTitle(headline)
            .setContentText("${job.title} — ${job.org}. Last date ${fmtDate(job.lastDate)}.")
            .setSubText("FormMitra")
            .setStyle(Notification.DecoratedCustomViewStyle())
            .setCustomContentView(collapsed)
            .setCustomBigContentView(expanded)
            .setContentIntent(detail)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .apply {
                if (Build.VERSION.SDK_INT < 26) {
                    @Suppress("DEPRECATION")
                    setPriority(Notification.PRIORITY_HIGH)
                }
                if (group != null) setGroup(group)
                // Primary/secondary actions are the branded buttons inside
                // the expanded custom layout; adding standard actions too
                // would duplicate them under the popup.
            }
            .build()
    }

    fun showNewJob(
        ctx: Context,
        job: Job,
        updated: Boolean = false,
        saved: Boolean = false,
        previousLastDate: String? = null,
        alertRelated: Boolean = false
    ): Boolean {
        if (!notificationsAllowed(ctx, CHANNEL_NEW_JOBS)) return false
        val isSaved = saved || Jobs.bookmarks(ctx).contains(job.id)
        val lastDateChanged = updated && !previousLastDate.isNullOrBlank() &&
            previousLastDate != job.lastDate
        val eyebrow = when {
            lastDateChanged -> "FORMMITRA  •  LAST DATE UPDATED"
            updated -> "FORMMITRA  •  JOB UPDATED"
            else -> "FORMMITRA  •  NEW JOB"
        }
        val headline = when {
            lastDateChanged -> "Last date updated"
            updated -> "Job notice updated"
            else -> "New Sarkari job"
        }
        val body = if (lastDateChanged) {
            buildString {
                append("Last date changed from ${fmtDate(previousLastDate!!)} to ${fmtDate(job.lastDate)}.")
                when {
                    job.daysLeft() < 0 -> append(" Applications are now closed.")
                    alertRelated && Jobs.reminderSet(ctx, job.id) ->
                        append(" Your alert reminder has been moved automatically.")
                    alertRelated -> append(" Tap the bell on the job card to set a closing alert.")
                }
            }
        } else buildString {
            append(job.qualification.ifBlank { "Check eligibility in the official notice" })
            if (job.fee.isNotBlank()) append("  •  Fee: ${job.fee}")
        }
        val notification = try { brandedNotification(
            ctx = ctx,
            channelId = CHANNEL_NEW_JOBS,
            eyebrow = eyebrow,
            headline = headline,
            job = job,
            body = body,
            primaryLabel = "View job",
            secondaryLabel = if (isSaved) "Saved ✓" else "Save job",
            secondaryIntent = savePendingIntent(ctx, job),
            group = GROUP_NEW_JOBS
        ) } catch (e: Throwable) { plainNotification(ctx, CHANNEL_NEW_JOBS, headline, job) }
        return try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(notificationId(job, CHANNEL_NEW_JOBS), notification)
            true
        } catch (e: Exception) { false }
    }

    fun showReminder(ctx: Context, job: Job): Boolean {
        if (!notificationsAllowed(ctx, CHANNEL_REMINDERS)) return false
        val body = "Your saved application window is closing. " +
            "Check eligibility and apply only through the official website."
        val notification = try { brandedNotification(
            ctx = ctx,
            channelId = CHANNEL_REMINDERS,
            eyebrow = "FORMMITRA  •  LAST-DATE REMINDER",
            headline = "Last date near: ${job.org}",
            job = job,
            body = body,
            primaryLabel = "View job",
            secondaryLabel = "Apply official",
            secondaryIntent = applyPendingIntent(ctx, job)
        ) } catch (e: Throwable) { plainNotification(ctx, CHANNEL_REMINDERS, "Last date near: " + job.org, job) }
        return try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(notificationId(job, CHANNEL_REMINDERS), notification)
            true
        } catch (e: Exception) { false }
    }

    /** Fallback if the branded RemoteViews layout fails on a device. */
    private fun plainNotification(ctx: Context, channelId: String, headline: String, job: Job): Notification {
        ensureChannels(ctx)
        return builder(ctx, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(headline)
            .setContentText("${job.title} — ${job.org}. Last date ${fmtDate(job.lastDate)}.")
            .setContentIntent(detailPendingIntent(ctx, job, channelId.hashCode()))
            .setAutoCancel(true)
            .build()
    }

    private fun showSummary(ctx: Context, jobs: List<Job>) {
        if (!notificationsAllowed(ctx, CHANNEL_NEW_JOBS)) return
        val first = jobs.first()
        val detail = detailPendingIntent(ctx, first, SUMMARY_ID)
        val lines = jobs.take(5).joinToString("\n") { "• ${it.title} — ${it.org}" }
        val logo = try {
            BitmapFactory.decodeResource(ctx.resources, R.drawable.logo_mark)
        } catch (e: Exception) { null }
        val notification = builder(ctx, CHANNEL_NEW_JOBS)
            .setSmallIcon(R.drawable.ic_notification)
            .apply { if (logo != null) setLargeIcon(logo) }
            .setColor(teal)
            .setContentTitle("${jobs.size} new Sarkari jobs")
            .setContentText("Tap to open the newest FormMitra job notice.")
            .setSubText("FormMitra")
            .setStyle(Notification.BigTextStyle().bigText(lines))
            .setContentIntent(detail)
            .setAutoCancel(true)
            .setGroup(GROUP_NEW_JOBS)
            .setGroupSummary(true)
            .build()
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(SUMMARY_ID, notification)
        } catch (e: Exception) { }
    }

    private fun notificationId(job: Job, channelId: String): Int =
        (job.id.hashCode() xor channelId.hashCode()).let { if (it == 0) 7301 else it }
}

/** Periodic/one-off network check. Android may batch it to save battery. */
class JobCheckService : JobService() {
    @Volatile private var worker: Thread? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        worker = Thread {
            var success = false
            try {
                val fresh = Jobs.fetchRemote(applicationContext)
                success = fresh != null
                if (fresh != null) {
                    JobNotifications.processFetched(applicationContext, fresh, notify = true)
                }
            } catch (e: Throwable) {
            } finally {
                try { jobFinished(params, !success) } catch (e: Throwable) { }
            }
        }.apply { start() }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        worker?.interrupt()
        return true
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
                intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                JobNotifications.scheduleChecks(context, runSoon = true)
            }
        } catch (e: Throwable) { }
    }
}

class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            if (intent.action != JobNotifications.ACTION_SAVE_JOB) return
            val job = JobNotifications.jobFromIntent(intent) ?: return
            if (!Jobs.bookmarks(context).contains(job.id)) {
                Jobs.toggleBookmark(context, job.id)
            }
            JobNotifications.showNewJob(context, job, saved = true)
        } catch (e: Throwable) { }
    }
}
