package com.formmitra.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class Job(
    val id: String, val title: String, val org: String, val category: String,
    val posts: Int, val qualification: String, val qualDetail: String,
    val advt: String, val start: String, val lastDate: String, val fee: String,
    val applyUrl: String, val officialUrl: String,
    val presetPhoto: String, val presetSig: String, val status: String
) {
    fun daysLeft(today: Calendar = Calendar.getInstance()): Int {
        val end = parseDate(lastDate) ?: return -999
        val t = today.clone() as Calendar
        t.set(Calendar.HOUR_OF_DAY, 0); t.set(Calendar.MINUTE, 0)
        t.set(Calendar.SECOND, 0); t.set(Calendar.MILLISECOND, 0)
        return ((end.timeInMillis - t.timeInMillis) / 86400000L).toInt()
    }
    companion object {
        fun parseDate(s: String): Calendar? = try {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(s) ?: return null
            Calendar.getInstance().apply { time = d }
        } catch (e: Exception) { null }
    }
}

object Jobs {
    const val FEED_URL = "https://formmitra-data.saptarshi0333.workers.dev/jobs.json"
    var updated: String = ""
    var source: String = "bundled"

    fun parse(json: String): List<Job> {
        val root = JSONObject(json)
        updated = root.optString("updated", "")
        val arr = root.getJSONArray("jobs")
        val out = ArrayList<Job>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Job(
                o.optString("id"), o.optString("title"), o.optString("org"),
                o.optString("category"), o.optInt("posts"), o.optString("qualification"),
                o.optString("qualDetail"), o.optString("advt"), o.optString("start"),
                o.optString("lastDate"), o.optString("fee"), o.optString("applyUrl"),
                o.optString("officialUrl"), o.optString("presetPhoto"),
                o.optString("presetSig"), o.optString("status", "open")))
        }
        return out.sortedBy { it.lastDate }
    }

    private fun cacheFile(ctx: Context) = File(ctx.filesDir, "jobs-cache.json")

    /** Bundled or last cached copy — works fully offline. */
    fun loadLocal(ctx: Context): List<Job> {
        val f = cacheFile(ctx)
        if (f.exists()) {
            try { source = "cached"; return parse(f.readText()) } catch (e: Exception) { }
        }
        source = "bundled"
        return parse(BUNDLED_JSON)
    }

    /** Fetch fresh feed, cache it, return jobs; null on any failure. */
    fun fetchRemote(ctx: Context): List<Job>? {
        return try {
            val conn = URL(FEED_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = 8000; conn.readTimeout = 8000
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode != 200) return null
            val text = conn.inputStream.bufferedReader().readText()
            val jobs = parse(text)
            if (jobs.isEmpty()) return null
            cacheFile(ctx).writeText(text)
            source = "live"
            jobs
        } catch (e: Exception) { null }
    }

    // ---- bookmarks ----
    fun bookmarks(ctx: Context): MutableSet<String> =
        HashSet(ctx.getSharedPreferences("jobs", Context.MODE_PRIVATE)
            .getStringSet("bookmarks", emptySet()) ?: emptySet())

    fun toggleBookmark(ctx: Context, id: String): Boolean {
        val set = bookmarks(ctx)
        val now = if (set.contains(id)) { set.remove(id); false } else { set.add(id); true }
        ctx.getSharedPreferences("jobs", Context.MODE_PRIVATE).edit()
            .putStringSet("bookmarks", set).apply()
        return now
    }

    // ---- reminder: 9 AM, 2 days before last date (or tomorrow if closer) ----
    fun reminderSet(ctx: Context, id: String): Boolean =
        ctx.getSharedPreferences("jobs", Context.MODE_PRIVATE).getBoolean("rem-$id", false)

    fun scheduleReminder(ctx: Context, job: Job): String {
        ensureChannel(ctx)
        val end = Job.parseDate(job.lastDate) ?: return "Could not set reminder"
        val whenCal = (end.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, -2)
            set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
        }
        if (whenCal.timeInMillis <= System.currentTimeMillis()) {
            whenCal.timeInMillis = System.currentTimeMillis() + 60_000L
        }
        val intent = Intent(ctx, ReminderReceiver::class.java).apply {
            putExtra("title", job.title)
            putExtra("org", job.org)
            putExtra("lastDate", job.lastDate)
            putExtra("id", job.id)
        }
        val pi = PendingIntent.getBroadcast(ctx, job.id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenCal.timeInMillis, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenCal.timeInMillis, pi)
            }
        } catch (e: Exception) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenCal.timeInMillis, pi)
        }
        ctx.getSharedPreferences("jobs", Context.MODE_PRIVATE).edit()
            .putBoolean("rem-" + job.id, true).apply()
        val fmt = SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH)
        return "Reminder set for " + fmt.format(whenCal.time)
    }

    fun cancelReminder(ctx: Context, job: Job) {
        val intent = Intent(ctx, ReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(ctx, job.id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
        ctx.getSharedPreferences("jobs", Context.MODE_PRIVATE).edit()
            .putBoolean("rem-" + job.id, false).apply()
    }

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel("job-reminders") == null) {
                nm.createNotificationChannel(NotificationChannel(
                    "job-reminders", "Job last-date reminders",
                    NotificationManager.IMPORTANCE_DEFAULT))
            }
        }
    }

    val BUNDLED_JSON: String = """{
  "version": 1,
  "updated": "2026-12-14",
  "note": "Real notifications only. Always verify on the official notice before applying.",
  "jobs": [
    {"id":"psb-so-2026","title":"Specialist Officer (Manager / Sr Manager / Chief Manager)","org":"Punjab & Sind Bank","category":"Bank","posts":171,"qualification":"Graduate + experience","qualDetail":"Post-wise degree (B.E./B.Tech, MCA, CA/CMA/CFA or graduation) with 3–8 years experience in IT, Credit, Forex, Treasury, Cyber Security etc.","advt":"Lateral Recruitment of Specialist Officers MMGS-II/III, SMGS-IV (30 Nov 2026)","start":"2026-12-01","lastDate":"2026-12-15","fee":"Check official notice","applyUrl":"https://ibpsreg.ibps.in/psbltoct26","officialUrl":"https://punjabandsind.bank.in","presetPhoto":"ibps-photo","presetSig":"ibps-sig","status":"open"},
    {"id":"rrb-cen09-2026","title":"Ministerial & Isolated Categories — correction window","org":"Railway Recruitment Boards (RRB)","category":"Railway","posts":191,"qualification":"Post-wise","qualDetail":"Applications closed 4 Dec 2026. Only the correction/modification window is open now (fee ₹250 per occasion; RRB choice and bank details cannot change).","advt":"CEN 09/2026","start":"2026-12-07","lastDate":"2026-12-16","fee":"₹250 correction fee","applyUrl":"https://rrbapply.gov.in","officialUrl":"https://rrb.indianrailways.gov.in","presetPhoto":"","presetSig":"rrb-sig","status":"correction"},
    {"id":"sbi-rajbhasha-2026","title":"Rajbhasha Adhikari (JMGS-I)","org":"State Bank of India (SBI)","category":"Bank","posts":21,"qualification":"Post Graduate","qualDetail":"Master's in Hindi/English combination with 1 year translation experience. Age 23–32. Fee ₹750 (nil for SC/ST/PwBD).","advt":"CRPD/SCO/2026-27/32","start":"2026-11-30","lastDate":"2026-12-20","fee":"₹750 (SC/ST/PwBD nil)","applyUrl":"https://ibpsreg.ibps.in/sbirajmoct26","officialUrl":"https://sbi.bank.in/web/careers/current-openings","presetPhoto":"ibps-photo","presetSig":"ibps-sig","status":"open"},
    {"id":"kolkata-police-constable-2026","title":"Constable (Ex-Servicemen, contractual)","org":"Kolkata Police","category":"Police","posts":1,"qualification":"Madhyamik (10th)","qualDetail":"Retired Army personnel (Ex-Servicemen) of West Bengal only. Madhyamik pass, able to read/write/speak Bengali. Purely contractual engagement.","advt":"Memo No. 19/2026-1011/RSB dated 02 Dec 2026","start":"2026-12-02","lastDate":"2026-12-21","fee":"Check official notice","applyUrl":"https://rsb.wb.gov.in","officialUrl":"https://rsb.wb.gov.in","presetPhoto":"wbpolice-photo","presetSig":"wbpolice-sig","status":"open"},
    {"id":"wb-police-driver-2026","title":"Driver, Traffic (HQ) — contractual","org":"West Bengal Police","category":"Police","posts":4,"qualification":"Driving licence","qualDetail":"Contractual engagement for 1 year under Traffic (HQ), West Bengal. ₹16,000/month. Apply in prescribed format as per official notice.","advt":"WB Police notice dated 7 Dec 2026","start":"2026-12-08","lastDate":"2026-12-21","fee":"Check official notice","applyUrl":"https://wbpolice.gov.in","officialUrl":"https://wbpolice.gov.in","presetPhoto":"wbpolice-photo","presetSig":"wbpolice-sig","status":"open"},
    {"id":"ssc-steno-ldce-2026","title":"Stenographer Grade 'C' LDCE (departmental only)","org":"Staff Selection Commission (SSC)","category":"SSC","posts":320,"qualification":"Departmental","qualDetail":"LIMITED DEPARTMENTAL exam — only serving Stenographer Grade 'D' staff of the six participating services. Fresh candidates cannot apply. Last date extended by corrigendum dated 4 Dec 2026.","advt":"Notice No. 4/12/2026-CONF-5 dated 17 Nov 2026","start":"2026-11-17","lastDate":"2026-12-22","fee":"Check official notice","applyUrl":"https://ssc.gov.in","officialUrl":"https://ssc.gov.in","presetPhoto":"ssc-photo","presetSig":"ssc-sig","status":"open"},
    {"id":"wbpsc-audit-accounts-2023","title":"West Bengal Audit and Accounts Service","org":"WBPSC","category":"West Bengal","posts":20,"qualification":"Graduate","qualDetail":"Preliminary + Main + Personality Test. No exam fee. Edit window 25–27 Dec 2026. Check the official advertisement for exact eligibility.","advt":"Advt. No. 18/2023","start":"2026-12-02","lastDate":"2026-12-22","fee":"No fee","applyUrl":"https://psc.wb.gov.in","officialUrl":"https://psc.wb.gov.in","presetPhoto":"wbpsc-photo","presetSig":"wbpsc-sig","status":"open"},
    {"id":"wbpsc-lda-2024","title":"Livestock Development Assistant","org":"WBPSC","category":"West Bengal","posts":270,"qualification":"Madhyamik (10th)","qualDetail":"Madhyamik + 1-year Prani Sampad Bikash Prashikshan certificate. Age 18–45 as on 1 Jan 2024. No fee. Edit window 31 Dec 2026 – 6 Jan 2027.","advt":"Advt. No. 23/2024 (detailed notification 30 Nov 2026)","start":"2026-12-07","lastDate":"2026-12-27","fee":"No fee","applyUrl":"https://psc.wb.gov.in","officialUrl":"https://psc.wb.gov.in","presetPhoto":"wbpsc-photo","presetSig":"wbpsc-sig","status":"open"},
    {"id":"wbpsc-vet-pharmacist-2026","title":"Veterinary Pharmacist","org":"WBPSC","category":"West Bengal","posts":100,"qualification":"12th + Diploma","qualDetail":"Higher Secondary (Physics, Chemistry, Biology/Mathematics, 45%; reserved 40%) + 2-year Diploma in Veterinary Pharmacy. Age 18–44 as on 1 Jan 2026. No fee.","advt":"Advt. No. 06/2026 dated 30 Nov 2026","start":"2026-12-08","lastDate":"2026-12-28","fee":"No fee","applyUrl":"https://psc.wb.gov.in","officialUrl":"https://psc.wb.gov.in","presetPhoto":"wbpsc-photo","presetSig":"wbpsc-sig","status":"open"},
    {"id":"wbpsc-vet-officer-2026","title":"Veterinary Officer / Block Livestock Development Officer / Assistant Director","org":"WBPSC","category":"West Bengal","posts":237,"qualification":"B.V.Sc","qualDetail":"B.V.Sc & A.H. or B.V.Sc degree + registration with West Bengal Veterinary Council. Age up to 41 as on 1 Jan 2026. No fee.","advt":"Advt. No. 07/2026","start":"2026-12-09","lastDate":"2026-12-29","fee":"No fee","applyUrl":"https://psc.wb.gov.in","officialUrl":"https://psc.wb.gov.in","presetPhoto":"wbpsc-photo","presetSig":"wbpsc-sig","status":"open"},
    {"id":"sbi-dgm-incident-2026","title":"Deputy General Manager (Incident Response) — contract","org":"State Bank of India (SBI)","category":"Bank","posts":1,"qualification":"Experienced professional","qualDetail":"Fixed-term engagement, cyber incident response. Check the official advertisement for exact qualification and experience.","advt":"CRPD/SCO/2026-27/35","start":"2026-12-10","lastDate":"2026-12-31","fee":"Check official notice","applyUrl":"https://sbi.bank.in/web/careers/current-openings","officialUrl":"https://sbi.bank.in/web/careers","presetPhoto":"ibps-photo","presetSig":"ibps-sig","status":"open"}
  ]
}
"""
}
