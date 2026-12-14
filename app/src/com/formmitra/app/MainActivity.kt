package com.formmitra.app

import android.app.Activity
import android.content.res.ColorStateList
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.Manifest
import android.content.pm.PackageManager
import android.text.Editable
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ImageSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

class MainActivity : Activity() {

    // Design system — UXDT-aligned: navy primary, emerald accent, warm neutrals,
    // 16sp+ body text, 4.5:1 contrast, 24dp icons, consistent 8dp spacing scale.
    private val ink = 0xFF12233F.toInt()
    private val navy = 0xFF0B2340.toInt()
    private val sub = 0xFF52657E.toInt()
    private val bg = 0xFFF7F8FA.toInt()
    private val cardBg = 0xFFFFFFFF.toInt()
    private val teal = 0xFF087F5B.toInt()
    private val tealDark = 0xFF065F46.toInt()
    private val tealSoft = 0xFFE6F4EE.toInt()
    private val amber = 0xFFB45309.toInt()
    private val line = 0xFFE2E8F0.toInt()
    private val green = 0xFF15803D.toInt()
    private val red = 0xFFB91C1C.toInt()

    private lateinit var root: FrameLayout
    private lateinit var bottomBar: LinearLayout
    private var currentTab: String = "tools"
    private var jobsCache: List<Job> = emptyList()
    private var preset: Preset = Presets.all.first { it.id == "ibps-photo" }
    private var sourceBitmap: Bitmap? = null
    private var cropView: CropView? = null
    private var lastMade: MadeFile? = null
    private var lastFileName: String = "photo.jpg"
    private var activeDropdown: PopupWindow? = null
    private var afterPermissionOnboarding: (() -> Unit)? = null

    // editor state
    private var brightness = 0f
    private var contrast = 0f
    private var whiten = false
    private var clean = false
    private var threshold = 170
    private var usePng = false
    private var editW = 0; private var editH = 0; private var editMin = 0; private var editMax = 0

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int = 18, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color); cornerRadius = dp(radius).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun tv(text: String, size: Float, color: Int = ink, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setLineSpacing(0f, 1.35f)
        }

    private fun iconView(name: String, color: Int, sizeDp: Int = 24): IconView =
        IconView(this, name, color).apply {
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            contentDescription = name
        }

    private fun iconBitmap(name: String, color: Int): BitmapDrawable {
        val px = dp(20)
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val v = IconView(this, name, color)
        v.measure(View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, px, px)
        v.draw(Canvas(bmp))
        return BitmapDrawable(resources, bmp).apply { setBounds(0, 0, px, px) }
    }

    /**
     * Icon immediately left of the label, with icon + label centred as ONE group.
     * A compound drawable is pinned to the button's left edge while the text
     * centres alone, so the icon is embedded inline in the text instead:
     * the whole [icon][gap][label] run is then centred by the button gravity.
     */
    private fun Button.withIcon(name: String, color: Int): Button = apply {
        gravity = Gravity.CENTER
        val label = text?.toString().orEmpty()
        val gap = dp(9)
        val drawable = iconBitmap(name, color)
        val span = object : ImageSpan(drawable) {
            override fun getSize(
                paint: Paint, text: CharSequence?, start: Int, end: Int,
                fm: Paint.FontMetricsInt?
            ): Int {
                val bounds = drawable.bounds
                if (fm != null) {
                    val fontHeight = fm.descent - fm.ascent
                    val extra = bounds.height() - fontHeight
                    if (extra > 0) {
                        fm.ascent -= extra / 2
                        fm.descent += extra - extra / 2
                        fm.top = fm.ascent
                        fm.bottom = fm.descent
                    }
                }
                return bounds.width() + gap
            }

            override fun draw(
                canvas: Canvas, text: CharSequence?, start: Int, end: Int,
                x: Float, top: Int, y: Int, bottom: Int, paint: Paint
            ) {
                val bounds = drawable.bounds
                canvas.save()
                // Vertically centre the icon on the text line.
                val transY = (top + bottom - bounds.height()) / 2f
                canvas.translate(x, transY)
                drawable.draw(canvas)
                canvas.restore()
            }
        }
        val grouped = SpannableString("\uFFFC$label")
        grouped.setSpan(span, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        text = grouped
        contentDescription = label
    }

    private fun pill(text: String, bgColor: Int, fg: Int, icon: String? = null): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = rounded(bgColor, 999)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        if (icon != null) {
            row.addView(iconView(icon, fg, 14))
            row.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(dp(5), 1) })
        }
        row.addView(tv(text, 12f, fg, true))
        return row
    }

    private fun sectionTitle(text: String): TextView = tv(text, 18f, ink, true).apply {
        setPadding(dp(2), dp(20), dp(2), dp(10))
    }

    private fun primaryBtn(label: String, icon: String? = null): Button = Button(this).apply {
        text = label; textSize = 16f; setTextColor(Color.WHITE)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        background = rounded(teal, 14); isAllCaps = false
        stateListAnimator = null; minimumHeight = dp(52)
        setPadding(dp(18), dp(14), dp(18), dp(14))
        if (icon != null) withIcon(icon, Color.WHITE)
    }

    private fun ghostBtn(label: String, icon: String? = null): Button = Button(this).apply {
        text = label; textSize = 15f; setTextColor(ink)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        background = rounded(cardBg, 14, line); isAllCaps = false
        stateListAnimator = null; minimumHeight = dp(50)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        if (icon != null) withIcon(icon, tealDark)
    }

    /** One premium card system: smooth corners, no harsh border, soft shadow. */
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(cardBg, 20)
        setPadding(dp(20), dp(20), dp(20), dp(20))
        elevation = dp(3).toFloat()
        outlineAmbientShadowColor = 0xFF94A3B8.toInt()
        outlineSpotShadowColor = 0xFF94A3B8.toInt()
    }

    /** Pinned bar under the top bar: search/filters stay visible while content scrolls beneath. */
    private fun stickyBar(tagName: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        tag = tagName
        setBackgroundColor(bg)
        setPadding(dp(16), dp(10), dp(16), dp(10))
        elevation = dp(6).toFloat()
        outlineAmbientShadowColor = 0xFF94A3B8.toInt()
        outlineSpotShadowColor = 0xFF94A3B8.toInt()
    }

    private fun logoMark(sizeDp: Int): ImageView? {
        val id = resources.getIdentifier("logo_mark", "drawable", packageName)
        if (id == 0) return null
        return ImageView(this).apply {
            setImageResource(id)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            contentDescription = "FormMitra logo"
        }
    }

    /** Exact supplied lockup: logomark + wordmark in one aligned image. */
    private fun logoLockup(heightDp: Int): View {
        val id = resources.getIdentifier("logo_lockup", "drawable", packageName)
        if (id != 0) return ImageView(this).apply {
            setImageResource(id)
            scaleType = ImageView.ScaleType.FIT_CENTER
            // Supplied lockup aspect ratio is 1024 x 290.
            layoutParams = LinearLayout.LayoutParams(dp(heightDp * 1024 / 290), dp(heightDp))
            contentDescription = "FormMitra"
        }
        // Fallback only when resources are unavailable (test harness).
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            logoMark(heightDp)?.let {
                addView(it)
                addView(Space(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(8), 1)
                })
            }
            addView(wordmark(heightDp * 0.62f))
        }
    }

    private fun wordmark(size: Float): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(tv("Form", size, navy, true))
        row.addView(tv("Mitra", size, teal, true))
        return row
    }

    /**
     * Classy app bar. Main tabs: white bar, logo lockup left, privacy pill right,
     * then a clear page title. Detail screens: back button, title, small mark.
     */
    private fun header(
        title: String,
        subtitle: String,
        showBack: Boolean,
        showHeading: Boolean = true,
        back: () -> Unit
    ): LinearLayout {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(cardBg)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        if (showBack) {
            val b = LinearLayout(this).apply {
                gravity = Gravity.CENTER; isClickable = true
                background = rounded(bg, 999, line)
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                contentDescription = "Back"
                setOnClickListener { back() }
                addView(iconView("arrow_back", ink, 22))
            }
            bar.addView(b)
            bar.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(dp(14), 1) })
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(tv(title, 19f, ink, true).apply { maxLines = 2 })
            texts.addView(tv(subtitle, 13f, sub).apply { setPadding(0, dp(2), 0, 0) })
            bar.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            bar.addView(logoLockup(30).apply {
                (layoutParams as? LinearLayout.LayoutParams)?.leftMargin = dp(12)
            })
        } else {
            bar.addView(logoLockup(36))
            // Version sits beside the lockup, vertically centred with it.
            bar.addView(tv(" - V2.4", 15f, sub, true).apply {
                gravity = Gravity.CENTER_VERTICAL
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(36))
            })
            bar.addView(Space(this), LinearLayout.LayoutParams(0, 1, 1f))
            bar.addView(pill("Private by design", tealSoft, tealDark, "shield"))
        }
        wrap.addView(bar)
        wrap.addView(View(this).apply {
            setBackgroundColor(line)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        })
        if (!showBack && showHeading) {
            val heading = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(20), dp(20), dp(4))
            }
            heading.addView(tv(title, 26f, ink, true))
            heading.addView(tv(subtitle, 15f, sub).apply { setPadding(0, dp(5), 0, 0) })
            wrap.addView(heading)
        }
        return wrap
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = cardBg
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        root = FrameLayout(this).apply { setBackgroundColor(bg) }
        bottomBar = buildBottomBar()
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(bg)
        }
        shell.addView(root, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        shell.addView(bottomBar)
        setContentView(shell)
        // Background job scheduling must never block or crash startup.
        window.decorView.post {
            try { JobNotifications.scheduleChecks(this, runSoon = true) }
            catch (e: Throwable) { }
        }
        val openJobs = intent?.getBooleanExtra("openJobs", false) == true
        val shared = intent?.action == Intent.ACTION_SEND
        if (handleJobIntent(intent)) {
            // Notification tap: open the exact job detail immediately.
        } else if (shared) {
            showHome(); handleShareIntent(intent)
        } else {
            showSplash {
                showPermissionOnboardingIfNeeded {
                    if (openJobs) showJobs() else showHome()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!handleJobIntent(intent)) {
            if (intent.getBooleanExtra("openJobs", false)) showJobs()
            handleShareIntent(intent)
        }
    }

    /** Deep link from a new-job or reminder notification to its exact detail. */
    private fun handleJobIntent(intent: Intent?): Boolean {
        val fromNotification = JobNotifications.jobFromIntent(intent) ?: return false
        if (jobsCache.isEmpty()) {
            jobsCache = try { Jobs.loadLocal(this) } catch (e: Exception) { emptyList() }
        }
        val job = jobsCache.firstOrNull { it.id == fromNotification.id } ?: fromNotification
        showJobDetail(job)
        return true
    }


    private var splashDone = false
    /**
     * Splash exactly like TubeMitra: one large centred logo lockup on a plain
     * full-screen background, gentle fade/scale in, hold, fade out.
     * FormMitra lockup = large logomark above the large wordmark, nothing else.
     */
    private fun showSplash(onDone: () -> Unit) {
        splashDone = false
        val page = FrameLayout(this).apply {
            setBackgroundColor(cardBg)
            isClickable = true
            contentDescription = "FormMitra"
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val mark = logoMark(196)?.apply {
            layoutParams = LinearLayout.LayoutParams(dp(196), dp(196))
                .apply { gravity = Gravity.CENTER_HORIZONTAL }
        }
        if (mark != null) column.addView(mark)
        val wordId = resources.getIdentifier("logo_wordmark", "drawable", packageName)
        val word: View = if (wordId != 0) ImageView(this).apply {
            setImageResource(wordId); scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(308), dp(54))
                .apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(24) }
            contentDescription = "FormMitra"
        } else wordmark(52f).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(24) }
        }
        column.addView(word)
        column.alpha = 0f; column.scaleX = 0.92f; column.scaleY = 0.92f
        page.addView(column, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER))
        column.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(550).start()
        fun finish() {
            if (!splashDone) { splashDone = true; onDone() }
        }
        page.setOnClickListener { finish() }
        setScreen(page)
        // TubeMitra timing: hold, then fade the whole splash out.
        Handler(Looper.getMainLooper()).postDelayed({
            if (!splashDone) page.animate().alpha(0f).setDuration(350).start()
        }, 1400)
        Handler(Looper.getMainLooper()).postDelayed({ finish() }, 1780)
    }

    private fun hasPermission(permission: String): Boolean =
        checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun showPermissionOnboardingIfNeeded(next: () -> Unit) {
        val prefs = getSharedPreferences("formmitra", MODE_PRIVATE)
        val notificationsGranted = Build.VERSION.SDK_INT < 33 ||
            hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        if (prefs.getBoolean("permission_onboarding_done", false) ||
            (hasPermission(Manifest.permission.CAMERA) && notificationsGranted)) {
            next()
            return
        }
        afterPermissionOnboarding = next
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        page.addView(header(
            "Permissions",
            "Only what FormMitra needs, explained before Android asks.",
            false) {})
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(28))
        }
        val intro = card()
        intro.addView(logoLockup(38))
        intro.addView(tv("Set up FormMitra", 24f, ink, true).apply {
            setPadding(0, dp(16), 0, 0)
        })
        intro.addView(tv(
            "Allow these now for the smoothest first use, or continue without them and decide later. Nothing is uploaded.",
            15f, sub).apply { setPadding(0, dp(7), 0, 0) })
        col.addView(intro)

        fun permissionRow(icon: String, title: String, body: String, tint: Int, fg: Int): LinearLayout {
            val row = card().apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(15), dp(16), dp(15))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(12) }
            }
            row.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER
                background = rounded(tint, 13)
                layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
                addView(iconView(icon, fg, 24))
            })
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13), 0, 0, 0)
            }
            texts.addView(tv(title, 16f, ink, true))
            texts.addView(tv(body, 14f, sub).apply { setPadding(0, dp(3), 0, 0) })
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            return row
        }

        col.addView(permissionRow(
            "camera", "Camera",
            "Take your photo or signature inside FormMitra. The camera opens only when you tap Take a photo.",
            tealSoft, tealDark))
        col.addView(permissionRow(
            "bell", "Notifications",
            "Get a popup when a new Sarkari job arrives and a reminder before a saved application closes. No promotional notifications.",
            0xFFEAF0F7.toInt(), navy))
        col.addView(permissionRow(
            "image", "Photos",
            "No broad photo access is requested. Android's picker lets you choose only the image you select.",
            0xFFFEF3C7.toInt(), amber))

        val allow = primaryBtn("Allow camera and notifications", "check").apply {
            tag = "permission_allow"
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(18) }
            setOnClickListener {
                val permissions = mutableListOf<String>()
                if (!hasPermission(Manifest.permission.CAMERA))
                    permissions.add(Manifest.permission.CAMERA)
                if (Build.VERSION.SDK_INT >= 33 &&
                    !hasPermission(Manifest.permission.POST_NOTIFICATIONS))
                    permissions.add(Manifest.permission.POST_NOTIFICATIONS)
                if (permissions.isEmpty()) finishPermissionOnboarding()
                else requestPermissions(permissions.toTypedArray(), REQ_PERMISSION_ONBOARDING)
            }
        }
        col.addView(allow)
        val later = ghostBtn("Continue without allowing", "chevron_right").apply {
            tag = "permission_later"
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(10) }
            setOnClickListener { finishPermissionOnboarding() }
        }
        col.addView(later)
        col.addView(tv(
            "You can change these choices later in Android Settings. Photo and signature processing stays on this phone.",
            13f, sub).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(14), dp(8), 0)
            })
        scroll.addView(col)
        page.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setScreen(page)
    }

    private fun finishPermissionOnboarding() {
        getSharedPreferences("formmitra", MODE_PRIVATE).edit()
            .putBoolean("permission_onboarding_done", true).apply()
        val next = afterPermissionOnboarding
        afterPermissionOnboarding = null
        if (next != null) next() else showHome()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            REQ_PERMISSION_ONBOARDING -> finishPermissionOnboarding()
            REQ_CAMERA_PERMISSION -> {
                val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
                if (granted) showInAppCamera()
                else {
                    toast("Camera permission was not allowed. You can choose an image from your gallery instead.")
                    showPick()
                }
            }
        }
    }

    private fun buildBottomBar(): LinearLayout {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(View(this).apply {
            setBackgroundColor(line)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        })
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(cardBg)
            setPadding(dp(12), dp(8), dp(12), dp(10))
            tag = "tabbar"
        }
        val tabs = listOf(
            Triple("jobs", "briefcase", "Jobs"),
            Triple("tools", "sliders", "Form Tools"),
            Triple("history", "history", "History"))
        for ((key, icon, label) in tabs) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                tag = key; isClickable = true; minimumHeight = dp(56)
                setPadding(dp(6), dp(7), dp(6), dp(7))
                contentDescription = label
                setOnClickListener {
                    when (key) {
                        "jobs" -> showJobs()
                        "tools" -> showHome()
                        else -> showHistory()
                    }
                }
            }
            cell.addView(iconView(icon, sub, 24))
            cell.addView(tv(label, 13f, sub, true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(3), 0, 0)
            })
            bar.addView(cell, LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        wrap.addView(bar)
        return wrap
    }

    private fun paintBottomBar() {
        val bar = bottomBar.findViewWithTag<LinearLayout>("tabbar") ?: return
        for (i in 0 until bar.childCount) {
            val cell = bar.getChildAt(i) as LinearLayout
            val active = cell.tag == currentTab
            cell.background = if (active) rounded(tealSoft, 16) else null
            (cell.getChildAt(0) as IconView).setIconColor(if (active) tealDark else sub)
            (cell.getChildAt(1) as TextView).setTextColor(if (active) tealDark else sub)
        }
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            val uri = if (Build.VERSION.SDK_INT >= 33)
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            if (uri != null) loadImage(uri)
        }
    }

    private fun setScreen(view: View, tab: String? = null) {
        root.removeAllViews()
        root.addView(view, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (tab != null) {
            currentTab = tab
            bottomBar.visibility = View.VISIBLE
            paintBottomBar()
        } else {
            bottomBar.visibility = View.GONE
        }
    }

    // ---------------- HOME ----------------
    private fun showHome() {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        page.addView(header("Form Tools", "", false, showHeading = false) {})
        val sticky = stickyBar("sticky_tools_search")
        page.addView(sticky)
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(28))
        }

        // Exact-size banner, GitHub Copilot banner style: dark dotted card,
        // title + description on the left, split button on the right, close
        // button in the top-right corner. Dismissal is remembered.
        val prefs = getSharedPreferences("formmitra", MODE_PRIVATE)
        val hero = DottedCardView(this)
        // Title gets the card's full width so it always fits on one line;
        // description and the split button share the row below it.
        val heroContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        heroContent.addView(pill("EXACT SIZE, FIRST TIME", 0xFF14365E.toInt(), 0xFF9FE8CB.toInt(), "check"))
        heroContent.addView(tv("No more photo-size rejection.", 21f, Color.WHITE, true).apply {
            tag = "exact_card_title"
            maxLines = 1
            isSingleLine = true
            includeFontPadding = false
            setAutoSizeTextTypeUniformWithConfiguration(
                16, 21, 1, TypedValue.COMPLEX_UNIT_SP)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(14) }
        })
        val heroRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(9) }
        }
        heroRow.addView(
            tv("Choose your examination and FormMitra prepares the exact pixels inside the exact file-size limit, processed on this phone and never uploaded.",
                14.5f, 0xFFC7D5E8.toInt()),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // Split button: main action segment + chevron menu segment.
        val split = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            tag = "exact_split_button"
            background = rounded(teal, 12)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { leftMargin = dp(12) }
        }
        val heroMain = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            isClickable = true; contentDescription = "Make file"
            setPadding(dp(14), dp(13), dp(12), dp(13))
            addView(iconView("sliders", Color.WHITE, 18))
            addView(tv("Make file", 15f, Color.WHITE, true).apply { setPadding(dp(7), 0, 0, 0) })
        }
        val heroChevron = LinearLayout(this).apply {
            gravity = Gravity.CENTER; isClickable = true
            contentDescription = "More options"
            setPadding(dp(10), dp(13), dp(10), dp(13))
            background = GradientDrawable().apply {
                setColor(tealDark)
                cornerRadii = floatArrayOf(0f, 0f, dp(12).toFloat(), dp(12).toFloat(),
                    dp(12).toFloat(), dp(12).toFloat(), 0f, 0f)
            }
            addView(iconView("chevron_down", Color.WHITE, 20).apply { tag = "dropdown_chevron" })
        }
        split.addView(heroMain)
        split.addView(View(this).apply {
            setBackgroundColor(0x40FFFFFF)
            layoutParams = LinearLayout.LayoutParams(dp(1), ViewGroup.LayoutParams.MATCH_PARENT)
        })
        split.addView(heroChevron)
        heroRow.addView(split)
        heroContent.addView(heroRow)
        hero.addView(heroContent, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val heroClose = LinearLayout(this).apply {
            gravity = Gravity.CENTER; isClickable = true
            contentDescription = "Dismiss"
            background = rounded(0x1FFFFFFF, 999)
            addView(iconView("close", 0xFFD6E2F0.toInt(), 16))
        }
        hero.addView(heroClose, FrameLayout.LayoutParams(dp(34), dp(34),
            Gravity.TOP or Gravity.END).apply { topMargin = dp(10); rightMargin = dp(10) })
        heroClose.setOnClickListener {
            hero.visibility = View.GONE
            prefs.edit().putBoolean("exact_card_dismissed", true).apply()
        }
        if (prefs.getBoolean("exact_card_dismissed", false)) hero.visibility = View.GONE
        col.addView(hero)

        // Quick tiles: what the tool guarantees, at a glance.
        val tiles = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) }
        }
        fun tile(icon: String, value: String, label: String, tint: Int, fg: Int): LinearLayout {
            val c = card().apply {
                tag = "quick_card"
                setPadding(dp(12), dp(11), dp(10), dp(11))
                // Fixed equal height: all three quick cards align in one row.
                layoutParams = LinearLayout.LayoutParams(0, dp(88), 1f)
            }
            c.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER; background = rounded(tint, 10)
                layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
                addView(iconView(icon, fg, 18))
            })
            c.addView(tv(value, 17f, ink, true).apply {
                maxLines = 1; includeFontPadding = false
                setPadding(0, dp(7), 0, 0)
            })
            c.addView(tv(label, 11.5f, sub, true).apply {
                maxLines = 1; includeFontPadding = false
                setPadding(0, dp(2), 0, 0)
            })
            return c
        }
        tiles.addView(tile("sliders", Presets.all.size.toString(), "Exam presets", tealSoft, tealDark))
        tiles.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
        tiles.addView(tile("check", "Exact KB", "Size guaranteed", 0xFFEAF0F7.toInt(), navy))
        tiles.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
        tiles.addView(tile("shield", "On-device", "Never uploaded", 0xFFFEF3C7.toInt(), amber))
        col.addView(tiles)
        col.addView(tv("All examination presets", 18f, ink, true)
            .apply { setPadding(dp(2), dp(20), dp(2), dp(2)) })

        val search = EditText(this).apply {
            hint = "Search by examination, for example SSC or WBPSC"
            textSize = 16f; setTextColor(ink); setHintTextColor(sub)
            background = rounded(cardBg, 14, line)
            setPadding(dp(16), dp(14), dp(16), dp(14)); minimumHeight = dp(54)
            setCompoundDrawables(iconBitmap("search", sub), null, null, null); compoundDrawablePadding = dp(10)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        sticky.addView(search)

        val listWrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listWrap)

        fun renderList(query: String) {
            listWrap.removeAllViews()
            val q = query.trim().lowercase()
            val items = Presets.all.filter {
                q.isEmpty() || it.exam.lowercase().contains(q) || it.doc.label.lowercase().contains(q)
            }
            if (items.isEmpty()) {
                listWrap.addView(tv("No matching preset was found. Please try another examination name, or use Custom size.", 15f, sub)
                    .apply { setPadding(dp(4), dp(16), dp(4), dp(16)) })
            }
            var lastExam = ""
            for (p in items) {
                if (p.exam != lastExam) {
                    lastExam = p.exam
                    listWrap.addView(tv(p.exam.uppercase(), 12f, tealDark, true)
                        .apply { setPadding(dp(4), dp(18), dp(4), dp(8)); letterSpacing = 0.08f })
                }
                val c = card().apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { bottomMargin = dp(12) }
                    isClickable = true
                    setOnClickListener { openPreset(p) }
                }
                val iconTile = LinearLayout(this).apply {
                    gravity = Gravity.CENTER
                    background = rounded(if (p.doc == DocType.PHOTO) tealSoft else 0xFFEAF0F7.toInt(), 14)
                    layoutParams = LinearLayout.LayoutParams(dp(50), dp(50))
                    addView(iconView(docIcon(p.doc), if (p.doc == DocType.PHOTO) tealDark else navy, 25))
                }
                c.addView(iconTile)
                val texts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(8), 0)
                }
                texts.addView(tv(p.doc.label, 16f, ink, true))
                texts.addView(tv(p.specLine, 13f, sub))
                c.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                c.addView(iconView("chevron_right", sub, 22))
                listWrap.addView(c)
            }
        }
        renderList("")
        heroMain.setOnClickListener {
            search.requestFocus()
            scroll.post { scroll.smoothScrollTo(0, listWrap.top) }
        }
        var exactDropdown: PopupWindow? = null
        heroChevron.setOnClickListener {
            if (exactDropdown?.isShowing == true) {
                exactDropdown?.dismiss()
                return@setOnClickListener
            }
            val chevronIcon = heroChevron.findViewWithTag<View>("dropdown_chevron")
            chevronIcon?.animate()?.rotation(180f)?.setDuration(160)?.start()
            exactDropdown = showCustomDropdown(
                anchor = split,
                items = listOf(
                    DropdownItem("photo", "person", "Photo presets", tealSoft, tealDark),
                    DropdownItem("signature", "pen", "Signature presets", 0xFFEAF0F7.toInt(), navy),
                    DropdownItem("custom", "sliders", "Custom size", 0xFFFEF3C7.toInt(), amber)
                ),
                onDismiss = {
                    chevronIcon?.animate()?.rotation(0f)?.setDuration(160)?.start()
                }
            ) { item ->
                when (item.id) {
                    "photo" -> {
                        search.setText("Photo")
                        scroll.post { scroll.smoothScrollTo(0, listWrap.top) }
                    }
                    "signature" -> {
                        search.setText("Signature")
                        scroll.post { scroll.smoothScrollTo(0, listWrap.top) }
                    }
                    "custom" -> Presets.all.firstOrNull { it.id == "custom" }
                        ?.let { openPreset(it) }
                }
            }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { renderList(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        val histBtn = ghostBtn("View my saved files", "history").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(14) }
            setOnClickListener { showHistory() }
        }
        col.addView(histBtn)
        col.addView(tv("Specifications were checked against official notices in December 2026. Please confirm them against your own notification. If your notice differs, you can edit every number in the editor.",
            13f, sub).apply { setPadding(dp(4), dp(16), dp(4), 0) })

        scroll.addView(col)
        page.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setScreen(page, "tools")
    }

    private data class DropdownItem(
        val id: String,
        val icon: String,
        val label: String,
        val iconBackground: Int,
        val iconColor: Int
    )

    /**
     * Professional custom dropdown used instead of Android's legacy PopupMenu.
     * Its width always matches the complete button that opened it. The menu is
     * a rounded, elevated card with matching icon tiles, inset separators and
     * a short scale/fade entrance from the button edge.
     */
    private fun showCustomDropdown(
        anchor: View,
        items: List<DropdownItem>,
        onDismiss: () -> Unit = {},
        onSelect: (DropdownItem) -> Unit
    ): PopupWindow {
        val menuWidth = if (anchor.width > 0) anchor.width else dp(220)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "custom_dropdown"
            background = rounded(cardBg, 18, line)
            elevation = dp(12).toFloat()
            clipToOutline = true
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }

        lateinit var popup: PopupWindow
        items.forEachIndexed { index, item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                contentDescription = item.label
                tag = "dropdown_item_${item.id}"
                minimumHeight = dp(50)
                setPadding(dp(6), dp(6), dp(6), dp(6))
                background = StateListDrawable().apply {
                    addState(
                        intArrayOf(android.R.attr.state_pressed),
                        rounded(tealSoft, 13)
                    )
                    addState(intArrayOf(), rounded(Color.TRANSPARENT, 13))
                }
                setOnClickListener {
                    popup.dismiss()
                    onSelect(item)
                }
            }
            row.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER
                background = rounded(item.iconBackground, 10)
                layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
                addView(iconView(item.icon, item.iconColor, 18))
            })
            row.addView(tv(item.label, 13.5f, ink, true).apply {
                maxLines = 1
                isSingleLine = true
                includeFontPadding = false
                setAutoSizeTextTypeUniformWithConfiguration(
                    10, 14, 1, TypedValue.COMPLEX_UNIT_SP)
                setPadding(dp(9), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            content.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            if (index < items.lastIndex) {
                content.addView(View(this).apply {
                    setBackgroundColor(line)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                        leftMargin = dp(47)
                        rightMargin = dp(8)
                    }
                })
            }
        }

        popup = PopupWindow(
            content,
            menuWidth,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            elevation = dp(12).toFloat()
            isOutsideTouchable = true
            isClippingEnabled = true
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setOnDismissListener {
                if (activeDropdown === this) activeDropdown = null
                onDismiss()
            }
        }

        content.alpha = 0f
        content.scaleX = 0.97f
        content.scaleY = 0.97f
        content.pivotX = menuWidth.toFloat()
        content.pivotY = 0f
        activeDropdown = popup
        popup.showAsDropDown(anchor, 0, dp(8), Gravity.START)
        content.post {
            content.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(160)
                .start()
        }
        return popup
    }

    private fun docIcon(d: DocType): String = when (d) {
        DocType.PHOTO -> "person"; DocType.SIGNATURE -> "pen"; DocType.COMBINED -> "doc"
        DocType.THUMB -> "fingerprint"
        DocType.DECLARATION -> "doc"; DocType.DOCUMENT -> "doc"
    }

    private fun openPreset(p: Preset) {
        preset = p
        editW = p.width; editH = p.height; editMin = p.minKb; editMax = p.maxKb
        brightness = 0f; contrast = 0f; whiten = false
        clean = p.doc == DocType.SIGNATURE || p.doc == DocType.THUMB
        threshold = 170; usePng = false
        showPick()
    }

    // ---------------- PICK ----------------
    private fun showPick() {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        page.addView(header("${preset.exam}", preset.doc.label + "  |  " + preset.specLine, true) { showHome() })
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(28))
        }
        val info = card()
        info.addView(tv("Required specification", 18f, ink, true))
        info.addView(tv(preset.note, 15f, sub).apply { setPadding(0, dp(6), 0, dp(10)) })
        info.addView(specRow("Dimensions", "${preset.width} × ${preset.height} px"))
        info.addView(specRow("File size", "${preset.minKb}–${preset.maxKb} KB"))
        info.addView(specRow("Format", "JPG (PNG optional)  |  ${preset.dpi} DPI"))
        col.addView(info)

        val gallery = primaryBtn("Choose from gallery", "image").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(16) }
            setOnClickListener { pickFromGallery() }
        }
        col.addView(gallery)
        val camera = ghostBtn("Take a photo", "camera").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(10) }
            setOnClickListener { takePhoto() }
        }
        col.addView(camera)
        col.addView(tv(
            when (preset.doc) {
                DocType.PHOTO -> "For the best result, stand before a plain white or light background. Keep your face straight, both ears visible, and avoid shadows."
                DocType.COMBINED -> "Use one image with your passport-size photo on top and your full signature clearly below it. Crop the complete combined image; do not upload separate photo and signature files for this preset."
                else ->
                    "For the best result, sign in black ink on plain white paper. Make the signature large and clear, then photograph it straight in good light without shadows."
            },
            14f, sub).apply { setPadding(dp(4), dp(16), dp(4), 0) })
        val steps = card().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(18) }
        }
        steps.addView(tv("How it works", 18f, ink, true))
        listOf(
            "1" to "Choose a clear image from your gallery, or take a new photograph.",
            "2" to "Crop and adjust it inside the frame. The aspect ratio is locked to this specification.",
            "3" to "Create the file and check the confirmation screen before uploading it to the portal."
        ).forEach { (n, t) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, 0)
            }
            row.addView(tv(n, 14f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER; background = rounded(teal, 999)
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
            })
            row.addView(tv(t, 15f, sub).apply { setPadding(dp(12), 0, 0, 0) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            steps.addView(row)
        }
        steps.addView(pill("Processed on your phone. Never uploaded.", tealSoft, tealDark, "shield").apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(16)
        })
        col.addView(steps)
        scroll.addView(col)
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setScreen(page)
    }

    private fun specRow(k: String, v: String): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, dp(8))
        }
        row.addView(tv(k, 15f, sub), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(tv(v, 15f, ink, true))
        return row
    }

    private val REQ_GALLERY = 11
    private val REQ_PERMISSION_ONBOARDING = 41
    private val REQ_CAMERA_PERMISSION = 42

    private fun pickFromGallery() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE)
        }
        try { startActivityForResult(i, REQ_GALLERY) }
        catch (e: Exception) {
            val fallback = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
            try { startActivityForResult(fallback, REQ_GALLERY) }
            catch (e2: Exception) { toast("No gallery app is available on this phone.") }
        }
    }

    /**
     * In-app camera only. The previous external IMAGE_CAPTURE intent failed on
     * the user's phone, so capture now happens in FormMitra's own preview.
     */
    private fun takePhoto() {
        if (hasPermission(Manifest.permission.CAMERA)) {
            showInAppCamera()
        } else {
            requestPermissions(
                arrayOf(Manifest.permission.CAMERA), REQ_CAMERA_PERMISSION)
        }
    }

    private fun showInAppCamera() {
        val camera = InAppCameraView(
            context = this,
            onCaptured = { bitmap ->
                sourceBitmap = bitmap
                showEditor()
            },
            onError = { message ->
                toast(message)
                if (message.contains("could not start")) showPick()
            },
            onClose = { showPick() }
        )
        setScreen(camera)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        if (requestCode == REQ_GALLERY) data?.data?.let { loadImage(it) }
    }

    private fun loadImage(uri: Uri) {
        Thread {
            try {
                val bmp = decodeSampled(uri, 2400)
                runOnUiThread {
                    if (bmp == null) toast("That image could not be read. Please choose a JPG or PNG image.")
                    else { sourceBitmap = bmp; showEditor() }
                }
            } catch (e: Exception) {
                runOnUiThread { toast("That image could not be read. Please choose a JPG or PNG image.") }
            }
        }.start()
    }

    private fun decodeSampled(uri: Uri, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null
        // EXIF rotation
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                val exif = android.media.ExifInterface(input)
                val rot = when (exif.getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION,
                    android.media.ExifInterface.ORIENTATION_NORMAL)) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
                if (rot != 0f) {
                    val m = android.graphics.Matrix().apply { postRotate(rot) }
                    bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                }
            }
        } catch (e: Exception) { /* keep as-is */ }
        return bmp
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    // ---------------- EDITOR ----------------
    private fun showEditor() {
        val bmp = sourceBitmap ?: return
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        page.addView(header("Crop and adjust", "${preset.exam} ${preset.doc.label}. Drag to position and pinch to zoom.", true) { showPick() })

        val crop = CropView(this).apply {
            aspectW = editW.toFloat(); aspectH = editH.toFloat()
            showFaceGuide = preset.doc == DocType.PHOTO
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(380))
        }
        crop.bitmap = bmp
        cropView = crop
        page.addView(crop)

        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(28))
        }

        // rotate / reset row
        val toolRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val rotBtn = ghostBtn("Rotate", "rotate").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { rightMargin = dp(8) }
            setOnClickListener { crop.rotationDeg += 90f; crop.resetTransform() }
        }
        val resetBtn = ghostBtn("Reset crop", "reset").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { crop.rotationDeg = 0f; crop.resetTransform() }
        }
        toolRow.addView(rotBtn); toolRow.addView(resetBtn)
        col.addView(toolRow)

        // adjustments card
        val adj = card().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) }
        }
        adj.addView(tv("Image adjustments", 18f, ink, true))
        adj.addView(sliderRow("Brightness", -100, 100, brightness.toInt()) { brightness = it.toFloat() })
        adj.addView(sliderRow("Contrast", -100, 100, contrast.toInt()) { contrast = it.toFloat() })
        if (preset.doc == DocType.PHOTO || preset.doc == DocType.COMBINED) {
            adj.addView(switchRow("Whiten background", "Turns a light background into clean white.", whiten) { whiten = it })
        }
        if (preset.doc != DocType.PHOTO && preset.doc != DocType.COMBINED) {
            adj.addView(switchRow("Clean signature", "Turns the paper pure white while keeping the ink dark.", clean) { clean = it })
            adj.addView(sliderRow("Clean strength", 90, 235, threshold) { threshold = it })
        }
        adj.addView(switchRow("Save as PNG", "Keep this off for JPG, which most application portals require.", usePng) { usePng = it })
        col.addView(adj)

        // editable spec card
        val spec = card().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) }
        }
        spec.addView(tv("Output specification", 18f, ink, true))
        val numRow = LinearLayout(this).apply {
            tag = "output_spec_fields"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        val wField = numField("Width px", editW)
        val hField = numField("Height px", editH)
        val minField = numField("Min KB", editMin)
        val maxField = numField("Max KB", editMax)
        listOf(wField, hField, minField, maxField).forEachIndexed { i, f ->
            f.layoutParams = LinearLayout.LayoutParams(0, dp(78), 1f)
                .apply { if (i < 3) rightMargin = dp(8) }
            numRow.addView(f)
        }
        spec.addView(numRow)
        spec.addView(tv("Target: $editW × $editH pixels, $editMin–$editMax KB, ${preset.dpi} DPI. Edit these numbers only if your official notification states different requirements. FormMitra will fit the file inside the size range automatically.",
            14f, sub).apply { setPadding(0, dp(10), 0, 0) })
        col.addView(spec)

        val makeBtn = primaryBtn("Create my file", "check").apply {
            textSize = 17f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(16) }
            setPadding(dp(18), dp(16), dp(18), dp(16))
            setOnClickListener {
                val w = wField.text.toString().toIntOrNull()
                val h = hField.text.toString().toIntOrNull()
                val mn = minField.text.toString().toIntOrNull()
                val mx = maxField.text.toString().toIntOrNull()
                if (w == null || h == null || mn == null || mx == null ||
                    w !in 20..4000 || h !in 20..4000 || mn < 0 || mx <= mn || mx > 5000) {
                    toast("Please check the specification. The maximum KB must be greater than the minimum KB.")
                    return@setOnClickListener
                }
                editW = w; editH = h; editMin = mn; editMax = mx
                makeFile()
            }
        }
        col.addView(makeBtn)
        col.addView(tv("All processing happens on this phone. Your image is never uploaded.",
            13f, sub).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0) })

        scroll.addView(col)
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setScreen(page)
    }

    private fun sliderRow(label: String, min: Int, maxV: Int, start: Int, onChange: (Int) -> Unit): LinearLayout {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(0, dp(10), 0, 0)
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        head.addView(tv(label, 14f, ink), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val valTv = tv(start.toString(), 14f, tealDark, true)
        head.addView(valTv)
        wrap.addView(head)
        val seek = SeekBar(this).apply {
            this.max = maxV - min
            progress = start - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + min; valTv.text = v.toString(); onChange(v)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        wrap.addView(seek)
        return wrap
    }

    private fun switchRow(label: String, desc: String, start: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(2))
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(tv(label, 15f, ink, true))
        texts.addView(tv(desc, 12f, sub))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(this).apply {
            isChecked = start
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
        }
        row.addView(sw)
        return row
    }

    private fun numField(label: String, value: Int): LinearLayout {
        val wrap = LinearLayout(this).apply {
            tag = "output_spec_field"
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        wrap.addView(tv(label, 10.5f, sub, true).apply {
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
            maxLines = 1
            includeFontPadding = true
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(20))
        })
        val et = EditText(this).apply {
            textSize = 16f; setTextColor(ink)
            typeface = Typeface.DEFAULT
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_NUMBER
            background = rounded(bg, 12, line)
            setPadding(dp(6), dp(10), dp(6), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52))
                .apply { topMargin = dp(6) }
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            setHorizontallyScrolling(false)
            setText(value.toString())
            setSelection(0)
            scrollTo(0, 0)
        }
        wrap.addView(et)
        return wrap
    }

    private val LinearLayout.text: String
        get() = (getChildAt(1) as? EditText)?.text?.toString() ?: ""

    private fun makeFile() {
        val crop = cropView ?: return
        // render crop at 3x target for quality, engine resizes to exact
        val renderW = (editW * 3).coerceAtMost(2400)
        val renderH = (renderW.toFloat() * editH / editW).toInt().coerceAtLeast(1)
        val cropped = crop.exportCrop(renderW, renderH) ?: run { toast("The crop could not be prepared. Please adjust the image and try again."); return }
        val effective = preset.copy(width = editW, height = editH, minKb = editMin, maxKb = editMax)
        val opt = MakeOptions(brightness, contrast, whiten, clean, threshold, usePng)
        Thread {
            try {
                val made = ImageEngine.make(cropped, effective, opt)
                runOnUiThread {
                    lastMade = made
                    lastFileName = preset.fileName
                        ?: "${preset.id.replace('-', '_')}${if (made.png) ".png" else ".jpg"}"
                    saveToHistory(made, effective)
                    showResult(made, effective)
                }
            } catch (e: Exception) {
                runOnUiThread { toast("The file could not be created. Please review the specification and try again.") }
            }
        }.start()
    }

    // ---------------- RESULT ----------------
    private fun showResult(made: MadeFile, effective: Preset) {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        page.addView(header("Your file is ready", "${preset.exam} ${preset.doc.label}, checked against the required specification.", true) { showEditor() })
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(28))
        }

        val previewCard = card().apply { gravity = Gravity.CENTER_HORIZONTAL }
        val bmp = BitmapFactory.decodeByteArray(made.bytes, 0, made.bytes.size)
        val img = ImageView(this).apply {
            setImageBitmap(bmp)
            adjustViewBounds = true
            background = rounded(bg, 14, line)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(dp(260), dp(280))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        previewCard.addView(img)
        previewCard.addView(tv(lastFileName, 14f, sub, true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0)
        })
        col.addView(previewCard)

        val inRange = made.bytes.size in effective.minBytes..effective.maxBytes
        val checks = card().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) }
        }
        checks.addView(tv(if (inRange) "Ready to upload" else "Please review the file size",
            18f, if (inRange) green else red, true))
        checks.addView(checkRow("Dimensions",
            "${made.width} × ${made.height} px  (want ${effective.width} × ${effective.height})",
            made.width == effective.width && made.height == effective.height))
        checks.addView(checkRow("File size",
            String.format(Locale.US, "%.1f KB  (want %d–%d KB)", made.sizeKb, effective.minKb, effective.maxKb),
            inRange))
        checks.addView(checkRow("Format",
            if (made.png) "PNG" else "JPG, quality ${made.quality}", true))
        checks.addView(checkRow("Resolution", "${effective.dpi} DPI written in file", true))
        if (!inRange) {
            checks.addView(tv("This specification is difficult to fit exactly. Please increase the maximum KB slightly or reduce the pixel dimensions, then create the file again.",
                14f, red).apply { setPadding(0, dp(8), 0, 0) })
        }
        col.addView(checks)

        val saveBtn = primaryBtn("Save to gallery", "download").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(16) }
            setOnClickListener { saveToGallery(made) }
        }
        col.addView(saveBtn)
        val shareBtn = ghostBtn("Share file", "share").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(10) }
            setOnClickListener { shareMade(made) }
        }
        col.addView(shareBtn)
        val againBtn = ghostBtn("Create another file", "sliders").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(10) }
            setOnClickListener { showHome() }
        }
        col.addView(againBtn)

        scroll.addView(col)
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setScreen(page)
    }

    private fun checkRow(k: String, v: String, ok: Boolean): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        row.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = rounded(if (ok) 0xFFDCFCE7.toInt() else 0xFFFEE2E2.toInt(), 999)
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
            addView(iconView(if (ok) "check" else "close", if (ok) green else red, 17))
        })
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(tv(k, 12f, sub, true))
        texts.addView(tv(v, 14f, ink))
        row.addView(texts)
        return row
    }

    private fun saveToGallery(made: MadeFile) {
        try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, lastFileName)
                put(MediaStore.Images.Media.MIME_TYPE, if (made.png) "image/png" else "image/jpeg")
                if (Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/FormMitra")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw Exception("insert failed")
            contentResolver.openOutputStream(uri)?.use { it.write(made.bytes) }
            if (Build.VERSION.SDK_INT >= 29) {
                values.clear(); values.put(MediaStore.Images.Media.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
            }
            toast("Saved to Pictures/FormMitra/$lastFileName")
        } catch (e: Exception) {
            toast("The file could not be saved. Please check storage permission and try again.")
        }
    }

    private fun shareMade(made: MadeFile) {
        try {
            val dir = File(cacheDir, "shared").apply { mkdirs() }
            val f = File(dir, lastFileName)
            f.writeBytes(made.bytes)
            val uri = Uri.parse("content://com.formmitra.app.files/$lastFileName")
            val i = Intent(Intent.ACTION_SEND).apply {
                type = if (made.png) "image/png" else "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(i, "Share file"))
        } catch (e: Exception) {
            toast("The file could not be shared. Please save it to your gallery instead.")
        }
    }

    // ---------------- HISTORY ----------------
    private fun historyDir(): File = File(filesDir, "history").apply { mkdirs() }

    private fun saveToHistory(made: MadeFile, effective: Preset) {
        try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val name = "${stamp}_${lastFileName}"
            File(historyDir(), name).writeBytes(made.bytes)
            val prefs = getSharedPreferences("history", MODE_PRIVATE)
            val meta = "${preset.exam} ${preset.doc.label}|${made.width}×${made.height}|" +
                String.format(Locale.US, "%.1f KB", made.sizeKb)
            prefs.edit().putString(name, meta).apply()
            val files = historyDir().listFiles()?.sortedByDescending { it.lastModified() } ?: return
            files.drop(30).forEach { it.delete(); prefs.edit().remove(it.name).apply() }
        } catch (e: Exception) { /* history is best-effort */ }
    }

    private fun showHistory() {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        page.addView(header("History", "Files you have created with FormMitra, saved privately on this phone.", false) {})
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(28))
        }
        val prefs = getSharedPreferences("history", MODE_PRIVATE)
        val files = historyDir().listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        if (files.isEmpty()) {
            val empty = card().apply { gravity = Gravity.CENTER_HORIZONTAL }
            empty.addView(iconView("history", sub, 40))
            empty.addView(tv("No files yet", 18f, ink, true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0)
            })
            empty.addView(tv("Create your first form photo or signature from Form Tools and it will appear here.", 15f, sub).apply {
                gravity = Gravity.CENTER; setPadding(dp(8), dp(6), dp(8), dp(14))
            })
            empty.addView(primaryBtn("Open Form Tools", "sliders").apply {
                setOnClickListener { showHome() }
            })
            col.addView(empty)
        }
        for (f in files) {
            val c = card().apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = dp(12) }
            }
            val thumb = ImageView(this).apply {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                setImageBitmap(BitmapFactory.decodeFile(f.absolutePath, opts))
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = rounded(bg, 12, line)
                layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
            }
            c.addView(thumb)
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(8), 0)
            }
            texts.addView(tv(f.name.substringAfter('_', f.name), 15f, ink, true))
            texts.addView(tv(prefs.getString(f.name, "") ?: "", 13f, sub))
            c.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val share = ghostBtn("Share", "share").apply {
                setOnClickListener {
                    val bytes = f.readBytes()
                    lastFileName = f.name.substringAfter('_', f.name)
                    shareMade(MadeFile(bytes, 0, 0, 0, 0, f.name.endsWith(".png")))
                }
            }
            c.addView(share)
            col.addView(c)
        }
        scroll.addView(col)
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setScreen(page, "history")
    }

    // ---------------- SARKARI JOBS ----------------
    private fun chipRow(options: List<String>, selected: String, onPick: (String) -> Unit): HorizontalScrollView {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (opt in options) {
            val active = opt == selected
            row.addView(tv(opt, 14f, if (active) Color.WHITE else ink, true).apply {
                background = rounded(if (active) teal else cardBg, 20, if (active) null else line)
                setPadding(dp(16), dp(10), dp(16), dp(10)); minimumHeight = dp(44); gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { rightMargin = dp(8) }
                isClickable = true
                setOnClickListener { onPick(opt) }
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun daysBadge(job: Job): TextView {
        val d = job.daysLeft()
        val (label, bgc, fg) = when {
            job.status == "correction" && d >= 0 ->
                Triple("Correction: ${d}d left", 0xFFFEF3C7.toInt(), 0xFF92400E.toInt())
            d < 0 -> Triple("Closed", 0xFFFEE2E2.toInt(), red)
            d == 0 -> Triple("Last date TODAY", red, Color.WHITE)
            d == 1 -> Triple("1 day left", red, Color.WHITE)
            d <= 3 -> Triple("$d days left", 0xFFFEF3C7.toInt(), 0xFF92400E.toInt())
            else -> Triple("$d days left", 0xFFE3F2EC.toInt(), tealDark)
        }
        return tv(label, 12f, fg, true).apply {
            background = rounded(bgc, 20); setPadding(dp(10), dp(5), dp(10), dp(5))
        }
    }

    private fun fmtDate(iso: String): String {
        val cal = Job.parseDate(iso) ?: return iso
        return SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(cal.time)
    }

    private fun toggleJobAlert(job: Job): String {
        if (job.daysLeft() < 0) return "Applications for this job are closed."
        return if (Jobs.reminderSet(this, job.id)) {
            Jobs.cancelReminder(this, job)
            "Job alert turned off."
        } else {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 77)
            }
            "Alert set. " + Jobs.scheduleReminder(this, job) +
                ". You will also be notified if the last date changes."
        }
    }

    private fun showJobs() {
        if (jobsCache.isEmpty()) jobsCache = try { Jobs.loadLocal(this) } catch (e: Exception) { emptyList() }
        var category = "All"
        var qualification = "All"
        var onlySaved = false
        var query = ""

        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        page.addView(header("Sarkari Jobs", "Verified government recruitment notices with official application links and clear closing dates.", false) {})
        val sticky = stickyBar("sticky_jobs_filters")
        page.addView(sticky)
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(28))
        }
        scroll.addView(col)
        page.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setScreen(page, "jobs")

        fun render() {
            sticky.removeAllViews()
            col.removeAllViews()
            val saved = Jobs.bookmarks(this)
            val open = jobsCache.filter { it.daysLeft() >= 0 }
            val heroInner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(22), dp(22), dp(22), dp(22))
                addView(pill("OFFICIAL NOTICES ONLY", 0xFF14365E.toInt(), 0xFF9FE8CB.toInt(), "shield"))
                addView(tv("${open.size} application forms open now", 23f, Color.WHITE, true)
                    .apply { setPadding(0, dp(14), 0, 0) })
                val srcLabel = when (Jobs.source) {
                    "live" -> "Updated just now from the FormMitra feed."
                    "cached" -> "Showing your saved list while offline. Refresh when you are back online."
                    else -> "Showing the built-in list. Refresh to check for the latest notices."
                }
                addView(tv(srcLabel + if (Jobs.updated.isNotEmpty()) " Feed date: ${fmtDate(Jobs.updated)}." else "",
                    14f, 0xFFD6E2F0.toInt()).apply { setPadding(0, dp(8), 0, dp(12)) })
                addView(tv("Always read the official notification before applying. Dates, eligibility and fees may change through a corrigendum.",
                    14f, 0xFFD6E2F0.toInt()))
            }
            val hero = DottedCardView(this).apply {
                addView(heroInner, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            col.addView(hero)

            // ---- Dashboard: stats, closing soon, category chart ----
            val closing7 = open.count { it.daysLeft() <= 7 }
            val totalPosts = open.sumOf { it.posts }
            val statsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(12) }
            }
            fun statCard(icon: String, value: String, label: String, tint: Int, fg: Int): LinearLayout {
                val c = card().apply {
                    setPadding(dp(14), dp(14), dp(14), dp(14))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                c.addView(LinearLayout(this).apply {
                    gravity = Gravity.CENTER; background = rounded(tint, 12)
                    layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
                    addView(iconView(icon, fg, 20))
                })
                c.addView(tv(value, 21f, ink, true).apply { setPadding(0, dp(10), 0, 0) })
                c.addView(tv(label, 12f, sub, true))
                return c
            }
            statsRow.addView(statCard("briefcase", open.size.toString(), "Forms open", tealSoft, tealDark))
            statsRow.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(dp(10), 1) })
            statsRow.addView(statCard("clock", closing7.toString(), "Closing in 7 days", 0xFFFEF3C7.toInt(), amber))
            statsRow.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(dp(10), 1) })
            statsRow.addView(statCard("users", totalPosts.toString(), "Total posts", 0xFFEAF0F7.toInt(), navy))
            col.addView(statsRow)

            val soon = open.sortedBy { it.daysLeft() }.take(3)
            if (soon.isNotEmpty()) {
                val soonCard = card().apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { topMargin = dp(12) }
                }
                val soonHead = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                }
                soonHead.addView(iconView("clock", amber, 20))
                soonHead.addView(tv("Closing soon", 18f, ink, true).apply { setPadding(dp(8), 0, 0, 0) })
                soonCard.addView(soonHead)
                soon.forEach { j ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        isClickable = true; setPadding(0, dp(12), 0, dp(2))
                        setOnClickListener { showJobDetail(j) }
                    }
                    val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    texts.addView(tv(j.title, 15f, ink, true).apply { maxLines = 1 })
                    texts.addView(tv("${j.org}  |  Last date ${fmtDate(j.lastDate)}", 13f, sub).apply { maxLines = 1 })
                    row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    row.addView(daysBadge(j))
                    soonCard.addView(row)
                }
                col.addView(soonCard)
            }

            val byCat = open.groupingBy { it.category }.eachCount()
                .entries.sortedByDescending { it.value }
            if (byCat.isNotEmpty()) {
                val chartCard = card().apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { topMargin = dp(12) }
                }
                val chartHead = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                }
                chartHead.addView(iconView("chart", tealDark, 20))
                chartHead.addView(tv("Forms by category", 18f, ink, true).apply { setPadding(dp(8), 0, 0, 0) })
                chartCard.addView(chartHead)
                val maxCount = byCat.maxOf { it.value }.coerceAtLeast(1)
                byCat.forEach { (cat, count) ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(12), 0, 0)
                    }
                    row.addView(tv(cat, 14f, ink, true),
                        LinearLayout.LayoutParams(dp(104), ViewGroup.LayoutParams.WRAP_CONTENT))
                    // Weight-based fill: exact proportion, no post-layout sizing.
                    val track = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        background = rounded(0xFFE8EEF4.toInt(), 999)
                        layoutParams = LinearLayout.LayoutParams(0, dp(12), 1f)
                    }
                    track.addView(View(this).apply {
                        background = rounded(teal, 999)
                        layoutParams = LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.MATCH_PARENT, count.toFloat())
                    })
                    if (count < maxCount) track.addView(Space(this).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.MATCH_PARENT, (maxCount - count).toFloat())
                    })
                    row.addView(track)
                    row.addView(tv(count.toString(), 14f, tealDark, true).apply {
                        setPadding(dp(10), 0, 0, 0)
                    })
                    chartCard.addView(row)
                }
                col.addView(chartCard)
            }

            val refresh = ghostBtn("Refresh job list", "refresh").apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(12) }
                setOnClickListener {
                    text = "Refreshing job list"; isEnabled = false
                    Thread {
                        val fresh = Jobs.fetchRemote(this@MainActivity)
                        if (fresh != null) {
                            JobNotifications.processFetched(this@MainActivity, fresh, notify = false)
                        }
                        runOnUiThread {
                            if (fresh != null) {
                                jobsCache = fresh
                                toast("Job list updated. ${fresh.size} notices are available.")
                            } else toast("You appear to be offline. Showing your saved job list.")
                            render()
                        }
                    }.start()
                }
            }
            col.addView(refresh)

            val search = EditText(this).apply {
                hint = "Search by post, organisation or qualification"
                textSize = 15f; setTextColor(ink); setHintTextColor(sub)
                background = rounded(cardBg, 14, line)
                setPadding(dp(16), dp(14), dp(16), dp(14)); minimumHeight = dp(54)
                setCompoundDrawables(iconBitmap("search", sub), null, null, null)
                compoundDrawablePadding = dp(10)
                setText(query)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = dp(10) }
            }
            sticky.addView(search)

            val cats = listOf("All", "West Bengal", "SSC", "Bank", "Railway", "Police", "Saved")
            sticky.addView(chipRow(cats, if (onlySaved) "Saved" else category) { pick ->
                if (pick == "Saved") { onlySaved = true } else { onlySaved = false; category = pick }
                render()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = dp(8) }
            })
            val quals = listOf("All", "Madhyamik (10th)", "12th + Diploma", "Graduate", "Post Graduate")
            sticky.addView(chipRow(quals, qualification) { qualification = it; render() }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = dp(6) }
            })

            val listWrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(listWrap)

            fun renderList() {
                listWrap.removeAllViews()
                val q = query.trim().lowercase()
                val items = jobsCache.filter { j ->
                    (!onlySaved || saved.contains(j.id)) &&
                    (category == "All" || onlySaved || j.category == category) &&
                    (qualification == "All" || j.qualification.contains(qualification.removeSuffix(" (10th)"), true) ||
                        (qualification == "Graduate" && j.qualification.contains("Graduate", true))) &&
                    (q.isEmpty() || (j.title + " " + j.org + " " + j.category + " " +
                        j.qualification).lowercase().contains(q))
                }
                if (items.isEmpty()) {
                    listWrap.addView(tv(
                        if (onlySaved) "You have not saved any jobs yet. Tap the bookmark icon on a notice to keep it here."
                        else "No notice matches these filters. Please choose All or refresh the job list.",
                        15f, sub).apply { setPadding(dp(4), dp(18), dp(4), dp(18)) })
                }
                for (j in items) {
                    val c = card().apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                            .apply { topMargin = dp(10) }
                        isClickable = true
                        setOnClickListener { showJobDetail(j) }
                    }
                    val top = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    }
                    top.addView(tv(j.category.uppercase(), 11f, tealDark, true).apply {
                        background = rounded(0xFFE3F2EC.toInt(), 20)
                        setPadding(dp(9), dp(4), dp(9), dp(4)); letterSpacing = 0.06f
                    })
                    top.addView(Space(this), LinearLayout.LayoutParams(0, 1, 1f))
                    top.addView(daysBadge(j))
                    c.addView(top)
                    c.addView(tv(j.title, 16f, ink, true).apply { setPadding(0, dp(9), 0, 0) })
                    c.addView(tv(j.org, 13f, sub).apply { setPadding(0, dp(3), 0, 0) })
                    val meta = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(10), 0, 0)
                    }
                    meta.addView(tv(if (j.posts == 1) "1 post" else "${j.posts} posts", 13f, ink, true))
                    meta.addView(tv("   |   ${j.qualification}", 13f, sub).apply {
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    val alertOn = Jobs.reminderSet(this, j.id)
                    val bell = LinearLayout(this).apply {
                        gravity = Gravity.CENTER; isClickable = true
                        tag = "job_alert_" + j.id
                        background = rounded(if (alertOn) tealSoft else bg, 999)
                        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                        contentDescription = when {
                            j.daysLeft() < 0 -> "Applications closed"
                            alertOn -> "Job alert on"
                            else -> "Set job alert"
                        }
                        addView(iconView(
                            if (alertOn) "bell_filled" else "bell",
                            when {
                                j.daysLeft() < 0 -> sub
                                alertOn -> tealDark
                                else -> sub
                            }, 24))
                        setOnClickListener {
                            toast(toggleJobAlert(j))
                            render()
                        }
                    }
                    meta.addView(bell)
                    val bm = LinearLayout(this).apply {
                        gravity = Gravity.CENTER; isClickable = true
                        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                        contentDescription = if (saved.contains(j.id)) "Remove saved job" else "Save job"
                        addView(iconView(if (saved.contains(j.id)) "bookmark" else "bookmark_outline",
                            if (saved.contains(j.id)) amber else sub, 24))
                        setOnClickListener {
                            val now = Jobs.toggleBookmark(this@MainActivity, j.id)
                            toast(if (now) "Job saved to your list." else "Job removed from your saved list.")
                            render()
                        }
                    }
                    meta.addView(bm)
                    c.addView(meta)
                    c.addView(tv("Last date: ${fmtDate(j.lastDate)}" +
                        if (j.fee == "No fee") "   |   No application fee" else "",
                        13f, if (j.daysLeft() in 0..3) red else sub, j.daysLeft() in 0..3)
                        .apply { setPadding(0, dp(4), 0, 0) })
                    if (alertOn) {
                        c.addView(tv("Alert on  •  Reminder and last-date updates",
                            12f, tealDark, true).apply { setPadding(0, dp(5), 0, 0) })
                    }
                    listWrap.addView(c)
                }
                listWrap.addView(tv("FormMitra shares information from official notices only. We never charge money and never submit an application on your behalf. Any website asking for an extra payment is not official.",
                    13f, sub).apply { setPadding(dp(4), dp(18), dp(4), 0) })
            }
            renderList()
            search.addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString() ?: ""; renderList()
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
            if (query.isNotEmpty()) search.setSelection(query.length)
        }
        render()

        // silent background refresh once per opening
        Thread {
            val fresh = Jobs.fetchRemote(this)
            if (fresh != null) {
                JobNotifications.processFetched(this, fresh, notify = false)
            }
            if (fresh != null && fresh != jobsCache) {
                jobsCache = fresh
                runOnUiThread { if (currentTab == "jobs") render() }
            }
        }.start()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) { toast("That link could not be opened. Please visit the official website directly.") }
    }

    private fun showJobDetail(job: Job) {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        page.addView(header(job.org, job.category + "  |  Advertisement " + job.advt, true) { showJobs() })
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(28))
        }
        val head = card()
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(tv(job.category.uppercase(), 11f, tealDark, true).apply {
            background = rounded(0xFFE3F2EC.toInt(), 20)
            setPadding(dp(9), dp(4), dp(9), dp(4)); letterSpacing = 0.06f
        })
        top.addView(Space(this), LinearLayout.LayoutParams(0, 1, 1f))
        top.addView(daysBadge(job))
        head.addView(top)
        head.addView(tv(job.title, 20f, ink, true).apply { setPadding(0, dp(10), 0, 0) })
        head.addView(tv(job.org, 14f, sub).apply { setPadding(0, dp(4), 0, 0) })
        col.addView(head)

        val facts = card().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) }
        }
        facts.addView(specRow("Total posts", job.posts.toString()))
        facts.addView(specRow("Qualification", job.qualification))
        facts.addView(specRow("Apply from", fmtDate(job.start)))
        facts.addView(specRow("Last date", fmtDate(job.lastDate) +
            when { job.daysLeft() == 0 -> "  (last date today)"
                job.daysLeft() == 1 -> "  (1 day left)"
                job.daysLeft() > 1 -> "  (${job.daysLeft()} days left)"
                else -> "  (closed)" }))
        facts.addView(specRow("Application fee", job.fee))
        facts.addView(specRow("Advertisement", job.advt))
        col.addView(facts)

        val elig = card().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) }
        }
        elig.addView(tv("Eligibility", 18f, ink, true))
        elig.addView(tv(job.qualDetail, 15f, sub).apply { setPadding(0, dp(6), 0, 0) })
        col.addView(elig)

        // linked form presets
        val photoPreset = Presets.all.firstOrNull { it.id == job.presetPhoto }
        val sigPreset = Presets.all.firstOrNull { it.id == job.presetSig }
        if (photoPreset != null || sigPreset != null) {
            val prep = card().apply {
                background = rounded(0xFFE3F2EC.toInt(), 20, line)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(12) }
            }
            prep.addView(tv("Prepare your application files", 18f, ink, true))
            prep.addView(tv("Create the exact-size application file or files before you begin, so the portal does not reject them.",
                14f, sub).apply { setPadding(0, dp(5), 0, dp(10)) })
            if (photoPreset != null) {
                val label = if (photoPreset.doc == DocType.COMBINED)
                    "Make photo + signature  |  ${photoPreset.specLine}"
                else "Make photo  |  ${photoPreset.specLine}"
                prep.addView(primaryBtn(label, if (photoPreset.doc == DocType.COMBINED) "doc" else "person").apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    setOnClickListener { openPreset(photoPreset) }
                })
            }
            if (sigPreset != null && sigPreset.id != photoPreset?.id) {
                prep.addView(ghostBtn("Make signature  |  ${sigPreset.specLine}", "pen").apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { topMargin = dp(10) }
                    setOnClickListener { openPreset(sigPreset) }
                })
            }
            col.addView(prep)
        }

        val apply = primaryBtn(if (job.status == "correction")
            "Open official correction portal" else "Apply on official website", "external").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(16) }
            setOnClickListener { openUrl(job.applyUrl) }
        }
        col.addView(apply)
        col.addView(ghostBtn("Official website: ${job.officialUrl.removePrefix("https://")}", "external").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(10) }
            setOnClickListener { openUrl(job.officialUrl) }
        })

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(10) }
        }
        val savedNow = Jobs.bookmarks(this).contains(job.id)
        actions.addView(ghostBtn(if (savedNow) "Saved" else "Save job", if (savedNow) "bookmark" else "bookmark_outline").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { rightMargin = dp(6) }
            setOnClickListener {
                val now = Jobs.toggleBookmark(this@MainActivity, job.id)
                toast(if (now) "Job saved to your list." else "Job removed from your saved list.")
                showJobDetail(job)
            }
        })
        val remNow = Jobs.reminderSet(this, job.id)
        actions.addView(ghostBtn(
            if (remNow) "Alert on" else "Set alert",
            if (remNow) "bell_filled" else "bell"
        ).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { leftMargin = dp(6) }
            setOnClickListener {
                toast(toggleJobAlert(job))
                showJobDetail(job)
            }
        })
        col.addView(actions)

        col.addView(tv("Disclaimer: FormMitra is not a government website. Information is collected from official notifications and may change through a corrigendum. Please verify eligibility, dates and fees in the official notice before applying, and never pay an agent.",
            13f, sub).apply { setPadding(dp(4), dp(18), dp(4), 0) })

        scroll.addView(col)
        page.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setScreen(page)
    }
}


/**
 * Dark dotted banner card in the GitHub Copilot banner style: deep navy
 * gradient, fine dot grid that brightens towards the right, hairline border.
 */
class DottedCardView(context: android.content.Context) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0xFF24344D.toInt(); strokeWidth = density
    }
    init { setWillNotDraw(false) }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = dp(20).toFloat()
        val rect = RectF(0f, 0f, width.toFloat(), height.toFloat())
        bgPaint.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(),
            0xFF0A1428.toInt(), 0xFF0D2138.toInt(), Shader.TileMode.CLAMP)
        val clip = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        canvas.drawRect(rect, bgPaint)
        val step = dp(18).toFloat()
        val dotR = 1.7f * density
        var row = 0
        var y = step * 0.7f
        while (y < height) {
            var x = step * 0.7f + if (row % 2 == 0) 0f else step / 2f
            while (x < width) {
                val t = x / width.toFloat()
                dotPaint.color = Color.argb((26 + 70 * t).toInt(), 160, 200, 235)
                canvas.drawCircle(x, y, dotR, dotPaint)
                x += step
            }
            y += step; row++
        }
        canvas.restore()
        canvas.drawRoundRect(RectF(density / 2, density / 2,
            width - density / 2, height - density / 2), r, r, borderPaint)
    }
}

/** Crisp code-drawn vector icon (24-unit grid, consistent 1.9 stroke). */
class IconView(context: android.content.Context, private val name: String, color: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        this.color = color
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; this.color = color
    }
    fun setIconColor(c: Int) { paint.color = c; fill.color = c; invalidate() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val u = minOf(width, height) / 24f
        fun x(v: Float) = v * u
        paint.strokeWidth = 1.9f * u
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            canvas.drawLine(x(x1), x(y1), x(x2), x(y2), paint)
        fun circle(cx: Float, cy: Float, r: Float, filled: Boolean = false) =
            canvas.drawCircle(x(cx), x(cy), x(r), if (filled) fill else paint)
        fun rect(l: Float, t: Float, r: Float, b: Float, rad: Float = 2f) =
            canvas.drawRoundRect(RectF(x(l), x(t), x(r), x(b)), x(rad), x(rad), paint)
        fun path(vararg pts: Float, close: Boolean = false) {
            val pth = Path()
            pth.moveTo(x(pts[0]), x(pts[1]))
            var i = 2
            while (i < pts.size) { pth.lineTo(x(pts[i]), x(pts[i + 1])); i += 2 }
            if (close) pth.close()
            canvas.drawPath(pth, paint)
        }
        fun arc(l: Float, t: Float, r: Float, b: Float, start: Float, sweep: Float) =
            canvas.drawArc(RectF(x(l), x(t), x(r), x(b)), start, sweep, false, paint)
        when (name) {
            "briefcase" -> { rect(3f, 7f, 21f, 20f); path(9f,7f, 9f,4.5f, 15f,4.5f, 15f,7f); line(3f,12.5f,21f,12.5f); rect(10f,11f,14f,14f,1f) }
            "sliders" -> { line(4f,7f,20f,7f); line(4f,12f,20f,12f); line(4f,17f,20f,17f); circle(9f,7f,2.2f,true); circle(15f,12f,2.2f,true); circle(8f,17f,2.2f,true) }
            "history" -> {
                // Lucide "history": M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8
                // M3 3v5h5  M12 7v5l4 2
                val arcPath = Path().apply {
                    moveTo(x(3f), x(12f))
                    arcTo(RectF(x(3f), x(3f), x(21f), x(21f)), 180f, -270f, false)
                    quadTo(x(8.2f), x(3.1f), x(5.26f), x(5.74f))
                    lineTo(x(3f), x(8f))
                }
                canvas.drawPath(arcPath, paint)
                path(3f,3f, 3f,8f, 8f,8f)
                path(12f,7f, 12f,12f, 16f,14f)
            }
            "camera" -> { rect(3f,7f,21f,19f); path(8.5f,7f, 10f,4.5f, 14f,4.5f, 15.5f,7f); circle(12f,13f,3.4f) }
            "image" -> { rect(3f,5f,21f,19f); circle(8.5f,9.5f,1.6f,true); path(4f,18f, 9f,12.5f, 12.5f,16f, 15.5f,13f, 20f,18f) }
            "search" -> { circle(10.5f,10.5f,6.5f); line(15.5f,15.5f,20.5f,20.5f) }
            "chevron_right" -> path(9f,5f, 16f,12f, 9f,19f)
            "chevron_down" -> path(5f,9f, 12f,16f, 19f,9f)
            "arrow_back" -> { line(20f,12f,5f,12f); path(11f,5f, 4f,12f, 11f,19f) }
            "check" -> path(4.5f,12.5f, 9.5f,17.5f, 19.5f,6.5f)
            "close" -> { line(6f,6f,18f,18f); line(18f,6f,6f,18f) }
            "bookmark", "bookmark_outline" -> {
                path(7f,4f, 17f,4f, 17f,20f, 12f,16f, 7f,20f, close = true)
                if (name == "bookmark") {
                    val pth = Path(); pth.moveTo(x(8.6f), x(5.6f)); pth.lineTo(x(15.4f), x(5.6f))
                    pth.lineTo(x(15.4f), x(17.4f)); pth.lineTo(x(12f), x(14.8f)); pth.lineTo(x(8.6f), x(17.4f)); pth.close()
                    canvas.drawPath(pth, fill)
                }
            }
            "bell", "bell_filled" -> {
                if (name == "bell_filled") {
                    val bellPath = Path().apply {
                        moveTo(x(6f), x(16f)); lineTo(x(6f), x(10f))
                        lineTo(x(12f), x(4.5f)); lineTo(x(18f), x(10f))
                        lineTo(x(18f), x(16f)); lineTo(x(20f), x(18.5f))
                        lineTo(x(4f), x(18.5f)); close()
                    }
                    canvas.drawPath(bellPath, fill)
                    circle(12f, 20f, 1.8f, true)
                } else {
                    path(6f,16f, 6f,10f, 12f,4.5f, 18f,10f, 18f,16f, 20f,18.5f, 4f,18.5f, close = true)
                    arc(9.5f,18f,14.5f,22f,15f,150f)
                }
            }
            "refresh", "rotate" -> { arc(5f,5f,19f,19f,-40f,300f); path(19.5f,4f, 19.5f,9f, 14.5f,9f) }
            "reset" -> { arc(5f,5f,19f,19f,140f,300f); path(4.5f,4f, 4.5f,9f, 9.5f,9f) }
            "share" -> { circle(6f,12f,2.6f); circle(17.5f,5.5f,2.6f); circle(17.5f,18.5f,2.6f); line(8.3f,10.8f,15.2f,6.7f); line(8.3f,13.2f,15.2f,17.3f) }
            "download" -> { line(12f,4f,12f,15f); path(6.5f,10f, 12f,15.5f, 17.5f,10f); path(4.5f,19f, 4.5f,20.5f, 19.5f,20.5f, 19.5f,19f) }
            "shield" -> { path(12f,3f, 19f,5.5f, 19f,11f, 12f,21f, 5f,11f, 5f,5.5f, close = true); path(8.8f,11.8f, 11.2f,14.2f, 15.4f,9.4f) }
            "pen" -> { path(4f,20f, 5f,15.5f, 16.5f,4f, 20f,7.5f, 8.5f,19f, close = true); line(14.5f,6f,18f,9.5f) }
            "fingerprint" -> { arc(5f,5f,19f,19f,180f,180f); arc(7.5f,7.5f,16.5f,16.5f,180f,200f); arc(10f,10f,14f,14f,180f,220f); line(7f,14f,7f,18f); line(17f,13f,17f,17f); line(12f,14f,12f,19f) }
            "doc" -> { path(6f,3.5f, 14f,3.5f, 18f,7.5f, 18f,20.5f, 6f,20.5f, close = true); path(14f,3.5f, 14f,8f, 18f,8f); line(9f,12.5f,15f,12.5f); line(9f,16f,15f,16f) }
            "person" -> { circle(12f,8f,3.6f); arc(5f,13f,19f,23f,180f,180f) }
            "external" -> { path(14f,4f, 20f,4f, 20f,10f); line(20f,4f,11f,13f); path(19f,13f, 19f,20f, 5f,20f, 5f,6f, 12f,6f) }
            "calendar" -> { rect(4f,5.5f,20f,20f); line(4f,10f,20f,10f); line(8f,3.5f,8f,7.5f); line(16f,3.5f,16f,7.5f) }
            "chart" -> { line(4f,4f,4f,20f); line(4f,20f,20f,20f); line(8.5f,16f,8.5f,11f); line(12.5f,16f,12.5f,7f); line(16.5f,16f,16.5f,9.5f) }
            "users" -> { circle(9f,8.5f,3.2f); arc(3.5f,13f,14.5f,22f,180f,180f); arc(14f,5.5f,20.5f,12f,270f,140f); arc(15f,13.5f,21.5f,21f,200f,130f) }
            "clock" -> { circle(12f,12f,8.5f); line(12f,7.5f,12f,12f); line(12f,12f,15.5f,14f) }
            else -> circle(12f,12f,7f)
        }
    }
}

/** Animated signature stroke for the splash screen. */
class SignatureStrokeView(context: android.content.Context, color: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; this.color = color
    }
    private var progress = 0f
    private var startedAt = 0L
    fun startAnimation() { startedAt = System.currentTimeMillis(); invalidate() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (startedAt == 0L) return
        progress = ((System.currentTimeMillis() - startedAt) / 750f).coerceIn(0f, 1f)
        val w = width.toFloat(); val h = height.toFloat()
        val pth = Path().apply {
            moveTo(w * 0.04f, h * 0.78f)
            cubicTo(w * 0.30f, h * 0.10f, w * 0.42f, h * 0.95f, w * 0.55f, h * 0.55f)
            cubicTo(w * 0.66f, h * 0.22f, w * 0.82f, h * 0.45f, w * 0.97f, h * 0.30f)
        }
        paint.strokeWidth = h * 0.09f
        val measure = PathMeasure(pth, false)
        val segment = Path()
        measure.getSegment(0f, measure.length * progress, segment, true)
        canvas.drawPath(segment, paint)
        if (progress < 1f) postInvalidateOnAnimation()
    }
}
