/*
 * Local patch (2026-11-22): Edge dock -- the launcher's dock as an overlay that opens anywhere.
 *
 *   [ app strip: 5 app slots + shader button ]   <- while typing: one strip of app suggestions + "web" (Firefox)
 *   [ (ball icon) | search field            ]   <- icon = AuraOrbit ball; Enter = first suggestion
 *
 * The shader button (2026-12-25) closes the dock and toggles ShaderEditor's wallpaper shelf (TOGGLE_SHELF broadcast,
 * ShaderEditor v156 SHELF_STATE.md): the picked wallpapers + the running wallpaper's controls live there now; the dock's
 * own shader page (ShaderMenu) is gone. Hold an app slot to pick its app.
 * The whole panel is drawn through dock.agsl (hologram), read from /data/local/tmp/shaderfx/dock.agsl when
 * readable, else the copy in assets/edgedock/. Effects only run while the dock is open.
 *
 * Triggers: Quick tap (Cybersyn -> EdgeDockTriggerActivity), the home-screen bottom-edge tap zones
 * (HomeEdgeHandles), or `am broadcast -a app.lawnchair.edgedock.TOGGLE -p app.lawnchair.nightly`.
 *
 * Motion lifted from Smart Edge (github.com/Imtiaz-Official/Smart-Edge, MIT License,
 * Copyright (c) 2024 Imtiaz): SpringAnimator open/close (stiffness 400 / 350, no bounce).
 */
package app.lawnchair.edgedock

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Log
import android.util.TypedValue
import android.view.Choreographer
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import app.lawnchair.LawnchairLauncher
import app.lawnchair.font.FontManager
import app.lawnchair.icons.iconpack.IconPackProvider
import app.lawnchair.preferences.PreferenceManager as LcPrefs
import com.android.launcher3.R
import com.android.launcher3.model.data.AppInfo
import java.io.File

object EdgeDock {

    private const val TAG = "EdgeDock"
    const val ACTION_SHOW = "app.lawnchair.edgedock.SHOW"
    const val ACTION_HIDE = "app.lawnchair.edgedock.HIDE"
    const val ACTION_TOGGLE = "app.lawnchair.edgedock.TOGGLE"

    // Colours: secondary (the hologram shader tints everything); panel from the user's Smart Edge setting.
    private const val PANEL_BG = 0xE6001C1C.toInt()
    private const val ACCENT = 0xFF66FFE8.toInt()   // comrade teal
    private const val DIM = 0x8866FFE8.toInt()
    private const val RED = 0xFFE00030.toInt()      // Comrade Icons red
    private const val SCRIM = 0x33000000

    // Layout (owner 2026-12-29): top row = the fixed set (gear = slot 0, wallpaper shelf, Cybersyn remote) + slots
    // 1..TOP_LAST; the other slots sit to the right of the search field and give it their room while typing.
    const val APP_SLOTS = 11
    private const val TOP_LAST = 5
    // Pre-fill = the first apps of the user's old Smart Edge panel (side_panel_prefs.xml panel_apps).
    private val DEFAULT_APPS = listOf(
        "org.swiftapps.swiftbackup", "com.tailscale.ipn", "com.google.android.GoogleCamera",
        "org.kde.kdeconnect_tp", "com.anthropic.claude", "", "", "com.termux.comfy",
    )
    private val BALL = ComponentName("dev.jaimin.auraorbit.lite", "dev.jaimin.auraorbit.SphereModeActivity")
    // The remote opens itself in the ROM's floating window (RemoteActivity.requestFreeform)
    private val REMOTE = ComponentName("com.termux.cybersyn.stub2", "com.termux.cybersyn.stub2.RemoteActivity")
    // its tap is fixed, its swipes are picked like a slot's (owner 2026-12-29)
    private const val REMOTE_UP = "remote_up"
    private const val REMOTE_DOWN = "remote_down"
    private const val FIREFOX = "org.mozilla.firefox"

    // Slot type "it:<intent uri>": a direct intent. Built-in: Diana (our Artemis fork) streams = PC + app, straight
    // into the stream (Diana's own PC-only shortcuts open the PC's app list by design). Values from Diana's
    // computers4.db + cache/applist on 2026-11-22; ShortcutTrampoline is exported and reads these extras.
    private val DIANA = ComponentName("com.termux.diana.root.noir", "com.limelight.ShortcutTrampoline")
    private val DIANA_MAIN = ComponentName("com.termux.diana.root.noir", "com.limelight.PcView")
    private fun dianaStream(host: String, appName: String, appUuid: String, appId: String) =
        "it:intent:#Intent;component=${DIANA.flattenToShortString()};S.UUID=$host;S.AppName=$appName;S.AppUUID=$appUuid;S.AppId=$appId;end"
    // Slot type "cs:<task name>": run a Cybersyn task (Cybersyn is UID 1000, so it can open things apps cannot, e.g.
    // the non-exported SystemUI device controls). Needs android.permission.DUMP granted to Lawnchair (pm grant).
    private val CYBERSYN = ComponentName("com.termux.cybersyn", "com.termux.cybersyn.core.external.AutomationCliReceiver")
    // 2026-12-25: the shader tile toggles ShaderEditor's wallpaper shelf (its receiver needs WRITE_SECURE_SETTINGS)
    private val SHADER_EDITOR = ComponentName("com.termux.shadereditor", "com.termux.shadereditor.receiver.WallpaperControlReceiver")
    private const val ACTION_TOGGLE_SHELF = "com.termux.shadereditor.action.TOGGLE_SHELF"
    // 2026-12-25: the same kind of tile for Diana's and Plenum's own shelves (each app has its own shelf + receiver,
    // owner decision: per app, uniform; both receivers need WRITE_SECURE_SETTINGS like ShaderEditor's)
    private val DIANA_SHELF = ComponentName("com.termux.diana.root.noir", "com.limelight.ShelfReceiver")
    private const val ACTION_DIANA_SHELF = "com.termux.diana.action.TOGGLE_SHELF"
    private val PLENUM_SHELF = ComponentName("com.termux.plenum", "me.rerere.rikkahub.ui.shelf.PlenumShelfReceiver")
    private const val ACTION_PLENUM_SHELF = "com.termux.plenum.action.TOGGLE_SHELF"
    private val TASKS = listOf(
        "Device controls" to "Open device controls",   // examples/device-controls.yaml
        "Pixel heal all" to "Pixel: heal all",         // examples/pixel-heal-all.yaml
    )

    private val STREAMS = listOf(
        "comrade · Desktop" to dianaStream("EDEDD80A-305F-E602-A38F-9D808120875A", "Desktop", "D35489BC-EF06-D101-D003-1F39FECBE5CD", "894565521"),
        "Dell landscape · Desktop" to dianaStream("a59864fb-a1fa-4c1a-b45b-833b171afea0", "Desktop", "D35489BC-EF06-D101-D003-1F39FECBE5CD", "738773569"),
        "comrade · Remote Input" to dianaStream("EDEDD80A-305F-E602-A38F-9D808120875A", "Remote Input", "8CB5C136-DA67-4F99-B4A1-F9CD35005CF4", "784389194"),
        "Dell landscape · Remote Input" to dianaStream("a59864fb-a1fa-4c1a-b45b-833b171afea0", "Remote Input", "8CB5C136-DA67-4F99-B4A1-F9CD35005CF4", "784389194"),
    )
    private const val LIVE_SHADER = "/data/local/tmp/shaderfx/dock.agsl"
    // Local patch (2026-11-27): burst guard for the Quick tap trigger, see debouncedToggle().
    private const val TOGGLE_DEBOUNCE_MS = 1000L

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private var root: DockRoot? = null
    private var closing = false
    private var lastToggleAt = 0L
    private var initialized = false

    /**
     * Local patch (2026-11-27): Columbus' back-tap (Quick tap) can fire in bursts -- live log showed
     * ~25 quick_tap events in 2 s while a stream was playing, each one toggling the dock, which made
     * it flicker open/closed. Only the first toggle of a burst counts; the window slides forward while
     * the burst keeps arriving, so the dock stays open (or closed) instead of flapping.
     */
    private fun debouncedToggle() {
        val now = SystemClock.uptimeMillis()
        if (now - lastToggleAt < TOGGLE_DEBOUNCE_MS) {
            lastToggleAt = now   // keep extending while the burst lasts
            return
        }
        lastToggleAt = now
        if (isShowing) hide() else show()
    }

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        app = context.applicationContext
        val filter = IntentFilter().apply {
            addAction(ACTION_SHOW)
            addAction(ACTION_HIDE)
            addAction(ACTION_TOGGLE)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = handle(intent.action)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            app.registerReceiver(receiver, filter)
        }
    }

    fun handle(action: String?) {
        main.post {
            when (action) {
                ACTION_SHOW -> show()
                ACTION_HIDE -> hide()
                else -> debouncedToggle()
            }
        }
    }

    val isShowing get() = root != null && !closing

    fun toggle() = debouncedToggle()

    fun show() {
        if (!initialized) return
        val existing = root
        if (existing != null) {
            if (!closing) return
            // A close animation is still running: drop that window instead of stacking a second one
            // (two stacked EdgeDock windows were observed live, 2026-11-27).
            runCatching { existing.context.getSystemService(WindowManager::class.java).removeView(existing) }
            root = null
            closing = false
        }
        if (!Settings.canDrawOverlays(app)) {
            Log.w(TAG, "no overlay permission: appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
            Toast.makeText(app, "Edge dock needs 'Display over other apps'", Toast.LENGTH_LONG).show()
            return
        }
        val ctx = ContextThemeWrapper(app, android.R.style.Theme_DeviceDefault)
        val view = DockRoot(ctx)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // NOT_FOCUSABLE until the search field is tapped: the app underneath keeps its focus, so closing the
            // dock does not hand focus back and flash that app's keyboard (user 2026-11-22).
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            title = "EdgeDock"
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        }
        try {
            ctx.getSystemService(WindowManager::class.java).addView(view, lp)
            root = view
            view.open()
        } catch (e: Exception) {
            Log.e(TAG, "addView failed", e)
        }
    }

    fun hide() {
        val view = root ?: return
        if (closing) return
        closing = true
        view.close {
            closing = false
            if (root === view) root = null
            runCatching { view.context.getSystemService(WindowManager::class.java).removeView(view) }
        }
    }

    private fun prefs() = app.getSharedPreferences("edge_dock", Context.MODE_PRIVATE)

    // Each slot has three actions (Nova style): tap = "app_<i>", swipe up = "app_<i>_up", swipe down = "app_<i>_down".
    // Value = flattened component (app) or "sc:<package>:<id>" (launcher shortcut), "" = none.
    private fun tapKey(i: Int) = "app_$i"
    private fun upKey(i: Int) = "app_${i}_up"
    private fun downKey(i: Int) = "app_${i}_down"

    private fun slotValue(key: String): String {
        val v = prefs().getString(key, null)
        if (v != null) return v
        val m = Regex("^app_(\\d+)$").find(key) ?: return ""
        return DEFAULT_APPS.getOrElse(m.groupValues[1].toInt()) { "" }
    }

    private fun setSlotValue(key: String, value: String) = prefs().edit().putString(key, value).apply()

    /** Lawnchair's own app list (icon pack applied); empty if the launcher activity is not up yet. */
    private fun allApps(): List<AppInfo> =
        runCatching { LawnchairLauncher.instance?.appsView?.appsStore?.apps?.toList() }.getOrNull().orEmpty()

    /** A slot entry: an app, or a launcher shortcut (pinned / dynamic / manifest), e.g. Diana's "Desktop (comrade)". */
    private class Entry(val key: String, val label: String, val icon: () -> Drawable?, val launch: () -> Unit, val pinned: Boolean = false)

    private fun shortcutKey(si: ShortcutInfo) = "sc:${si.`package`}:${si.id}"

    private fun allShortcuts(): List<ShortcutInfo> {
        val la = app.getSystemService(LauncherApps::class.java) ?: return emptyList()
        if (!runCatching { la.hasShortcutHostPermission() }.getOrDefault(false)) return emptyList()
        val q = LauncherApps.ShortcutQuery().setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST,
        )
        return runCatching { la.getShortcuts(q, android.os.Process.myUserHandle()) }.getOrNull().orEmpty()
            .filter { it.isEnabled }
    }

    private fun shortcutEntry(si: ShortcutInfo, appLabel: String?): Entry {
        val la = app.getSystemService(LauncherApps::class.java)
        val label = si.shortLabel?.toString() ?: si.id
        return Entry(
            shortcutKey(si),
            if (appLabel != null) "$appLabel · $label" else label,
            icon = { runCatching { la.getShortcutIconDrawable(si, app.resources.displayMetrics.densityDpi) }.getOrNull() },
            launch = { runCatching { la.startShortcut(si.`package`, si.id, null, null, si.userHandle) } },
            pinned = si.isPinned,
        )
    }

    private fun findApp(apps: List<AppInfo>, key: String): AppInfo? {
        if (key.isEmpty()) return null
        return if ('/' in key) {
            apps.firstOrNull { it.componentName?.flattenToShortString() == key }
        } else {
            apps.firstOrNull { it.componentName?.packageName == key }
        }
    }

    private fun search(apps: List<AppInfo>, q: String): List<AppInfo> {
        val query = q.trim().lowercase()
        if (query.isEmpty()) return emptyList()
        fun rank(a: AppInfo): Int {
            val t = a.title?.toString()?.lowercase() ?: return 99
            return when {
                t.startsWith(query) -> 0
                t.split(' ', '-', '_', '.').any { it.startsWith(query) } -> 1
                t.contains(query) -> 2
                else -> 99
            }
        }
        return apps.map { it to rank(it) }.filter { it.second < 99 }
            .sortedWith(compareBy({ it.second }, { it.first.title?.toString()?.lowercase() }))
            .map { it.first }.take(8)
    }

    /** The raw icon from the launcher's icon pack (Comrade Icons): no backdrop, no shape. Null if the pack has none. */
    private fun packIcon(cn: ComponentName?): Drawable? {
        cn ?: return null
        return runCatching {
            val packName = LcPrefs.getInstance(app).iconPackPackage.get()
            val pack = IconPackProvider.INSTANCE.get(app).getIconPack(packName) ?: return null
            pack.loadBlocking()
            val entry = pack.getIcon(cn) ?: return null
            val d = pack.getIcon(entry, app.resources.displayMetrics.densityDpi) ?: return null
            if (d is android.graphics.drawable.AdaptiveIconDrawable) d.foreground ?: d else d
        }.getOrNull()
    }

    /** Panel: chamfered corners (top-left + bottom-right cut), teal neon line, HUD corner ticks, red accent. */
    private class CyberPanelDrawable(private val stroke: Float) : Drawable() {
        private val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = PANEL_BG }
        private val line = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = stroke
            color = (ACCENT and 0x00FFFFFF) or 0xAA000000.toInt()
        }
        private val glow = android.graphics.Paint(line).apply {
            strokeWidth = stroke * 5f
            color = (ACCENT and 0x00FFFFFF) or 0x22000000
        }
        private val red = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = stroke * 2.5f
            color = RED
        }
        private val path = android.graphics.Path()
        override fun draw(c: android.graphics.Canvas) {
            val b = bounds
            val cut = stroke * 18f
            val l = b.left + stroke; val t = b.top + stroke; val r = b.right - stroke; val bt = b.bottom - stroke
            path.reset()
            path.moveTo(l + cut, t); path.lineTo(r, t); path.lineTo(r, bt - cut); path.lineTo(r - cut, bt)
            path.lineTo(l, bt); path.lineTo(l, t + cut); path.close()
            c.drawPath(path, fill)
            c.drawPath(path, glow)
            c.drawPath(path, line)
            // red accent on the top edge, right side, and a short one on the left edge
            c.drawLine(r - cut * 5f, t, r - cut * 1.5f, t, red)
            c.drawLine(l, bt - cut * 2.5f, l, bt - cut * 0.8f, red)
            // HUD ticks
            val tk = stroke * 8f
            c.drawLine(r - tk, bt - cut - tk * 0.5f, r, bt - cut - tk * 0.5f, line)
            c.drawLine(l + cut + tk * 0.5f, t + tk, l + cut + tk * 0.5f, t, line)
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(cf: android.graphics.ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** Four corner brackets around a box (icon frames, empty slots). */
    private class BracketDrawable(private val stroke: Float, private val len: Float, color: Int = ACCENT) : Drawable() {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = stroke
            this.color = color
        }
        override fun draw(c: android.graphics.Canvas) {
            val b = bounds
            val l = b.left + stroke; val t = b.top + stroke; val r = b.right - stroke; val bt = b.bottom - stroke
            c.drawLine(l, t, l + len, t, p); c.drawLine(l, t, l, t + len, p)
            c.drawLine(r, t, r - len, t, p); c.drawLine(r, t, r, t + len, p)
            c.drawLine(l, bt, l + len, bt, p); c.drawLine(l, bt, l, bt - len, p)
            c.drawLine(r, bt, r - len, bt, p); c.drawLine(r, bt, r, bt - len, p)
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(cf: android.graphics.ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** Search field: a teal underline that fades out to the right, a red notch at its start. */
    private class UnderlineDrawable(private val stroke: Float, private val notch: Float) : Drawable() {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = stroke }
        private val red = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = stroke * 2.5f; color = RED }
        override fun draw(c: android.graphics.Canvas) {
            val b = bounds
            val y = b.bottom - stroke
            p.shader = android.graphics.LinearGradient(
                b.left.toFloat(), 0f, b.right.toFloat(), 0f, ACCENT, (ACCENT and 0x00FFFFFF), android.graphics.Shader.TileMode.CLAMP,
            )
            c.drawLine(b.left.toFloat(), y, b.right.toFloat(), y, p)
            c.drawLine(b.left.toFloat(), y, b.left + notch, y, red)
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(cf: android.graphics.ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** Highlighted list row: a red bar on the left and a faint red wash fading right. */
    private class RedBarDrawable(private val w: Float) : Drawable() {
        private val bar = android.graphics.Paint().apply { color = RED }
        private val wash = android.graphics.Paint()
        override fun draw(c: android.graphics.Canvas) {
            val b = bounds
            wash.shader = android.graphics.LinearGradient(
                b.left.toFloat(), 0f, b.right.toFloat(), 0f, (RED and 0x00FFFFFF) or 0x33000000, 0, android.graphics.Shader.TileMode.CLAMP,
            )
            c.drawRect(b, wash)
            c.drawRect(b.left.toFloat(), b.top.toFloat(), b.left + w, b.bottom.toFloat(), bar)
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(cf: android.graphics.ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /**
     * A dock icon with Nova-style actions: tap, swipe up, swipe down (24dp of travel), hold = edit.
     * Tiny ticks show which swipes are set: teal ▲ on top, red ▼ below. When a down action exists the
     * dock's own swipe-down-to-close is held back for touches that start on this icon.
     */
    @SuppressLint("ViewConstructor")
    private class GestureTile(
        context: Context,
        icon: Drawable?,
        private val onTap: () -> Unit,
        private val onUp: (() -> Unit)?,
        private val onDown: (() -> Unit)?,
        private val onLong: () -> Unit,
        sizeDp: Float = 50f,
        padDp: Float = 7f,
    ) : FrameLayout(context) {
        private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
        private val size = dp(sizeDp).toInt()
        private val travel = dp(24f)
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var moved = false
        private var longFired = false
        private val longPress = Runnable {
            longFired = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            onLong()
        }
        private val tick = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val tri = android.graphics.Path()

        init {
            setWillNotDraw(false)
            val pad = dp(5f).toInt()
            setPadding(pad, dp(padDp).toInt(), pad, dp(padDp).toInt())
            addView(
                ImageView(context).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    if (icon == null) background = BracketDrawable(dp(1f), dp(8f), DIM) else setImageDrawable(icon)
                },
                LayoutParams(size, size),
            )
        }

        override fun dispatchDraw(canvas: android.graphics.Canvas) {
            super.dispatchDraw(canvas)
            val cx = width / 2f
            val w = dp(4f)
            if (onUp != null) {
                tick.color = ACCENT
                tri.reset(); tri.moveTo(cx - w, dp(5f)); tri.lineTo(cx + w, dp(5f)); tri.lineTo(cx, dp(1f)); tri.close()
                canvas.drawPath(tri, tick)
            }
            if (onDown != null) {
                tick.color = RED
                val b = height.toFloat()
                tri.reset(); tri.moveTo(cx - w, b - dp(5f)); tri.lineTo(cx + w, b - dp(5f)); tri.lineTo(cx, b - dp(1f)); tri.close()
                canvas.drawPath(tri, tick)
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    moved = false
                    longFired = false
                    if (onDown != null || onUp != null) parent?.requestDisallowInterceptTouchEvent(true)
                    postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                    alpha = 0.7f
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (!moved && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                        moved = true
                        removeCallbacks(longPress)
                        // a sideways drag belongs to the strip's scroll
                        if (Math.abs(dx) > Math.abs(dy)) parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    translationY = (dy * 0.35f).coerceIn(-travel, travel)
                }
                MotionEvent.ACTION_UP -> {
                    removeCallbacks(longPress)
                    alpha = 1f
                    animate().translationY(0f).setDuration(120).start()
                    if (longFired) return true
                    val dy = ev.rawY - downY
                    val dx = ev.rawX - downX
                    when {
                        dy < -travel && Math.abs(dy) > Math.abs(dx) && onUp != null -> fire(onUp)
                        dy > travel && Math.abs(dy) > Math.abs(dx) && onDown != null -> fire(onDown)
                        !moved -> fire(onTap)
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    removeCallbacks(longPress)
                    alpha = 1f
                    animate().translationY(0f).setDuration(120).start()
                }
            }
            return true
        }

        private fun fire(action: () -> Unit) {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            action()
        }
    }

    @SuppressLint("ViewConstructor")
    private class DockRoot(context: Context) : FrameLayout(context) {

        private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

        private val fonts = FontManager.INSTANCE.get(context)
        private val backStack = ArrayList<() -> Unit>()
        private val apps = allApps()

        // ---- views -----------------------------------------------------------------------------
        private val strip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        private val stripScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(strip)
        }
        private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        private val listScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            visibility = GONE
            addView(list)
        }
        private val field = EditText(context).apply {
            hint = "search"
            setHintTextColor(DIM)
            setTextColor(ACCENT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = null
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_GO
            fonts.setCustomFont(this, R.id.font_body)
        }
        private val searchRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        private val extras = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        private val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(14f).toInt()
            setPadding(pad, dp(8f).toInt(), pad, pad)
            background = CyberPanelDrawable(dp(1f))
        }
        private val clock = TextView(context)

        // ---- hologram --------------------------------------------------------------------------
        private val shader: RuntimeShader? = loadShader(context)
        private val t0 = SystemClock.uptimeMillis()
        private var amount = 1f
        private var running = false
        private val frame = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!running) return
                applyShader()
                Choreographer.getInstance().postFrameCallback(this)
            }
        }

        private var bottomInset = 0
        private var imeInset = 0
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private val closeThreshold = dp(16f) * 2.5f
        private var downY = 0f
        private var downX = 0f
        private var downInPanel = false
        private var dragging = false

        init {
            setBackgroundColor(Color.TRANSPARENT)
            isFocusableInTouchMode = true

            val ball = ImageView(context).apply {
                setImageDrawable(packIcon(BALL) ?: runCatching { context.packageManager.getActivityIcon(BALL) }.getOrNull())
                val p = dp(8f).toInt()
                setPadding(p, p, p, p)
                background = BracketDrawable(dp(1.2f), dp(7f))
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    launch(Intent().setComponent(BALL).putExtra("widget_name", "x"))
                }
            }
            val prompt = TextView(context).apply {
                text = ">"
                setTextColor(RED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setPadding(dp(10f).toInt(), 0, dp(4f).toInt(), 0)
                fonts.setCustomFont(this, R.id.font_heading)
            }
            val search = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UnderlineDrawable(dp(1.2f), dp(36f))
            }
            search.addView(ball, LinearLayout.LayoutParams(dp(44f).toInt(), dp(44f).toInt()))
            search.addView(prompt)
            search.addView(field, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            searchRow.minimumHeight = dp(54f).toInt()   // same height with and without the icons
            searchRow.addView(search, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            searchRow.addView(extras)

            // HUD header: ◢ EDGE//DOCK ............ 22:41 ☭
            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(6f).toInt())
            }
            val title = TextView(context).apply {
                text = "◢ EDGE//DOCK"
                setTextColor(DIM)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                letterSpacing = 0.25f
                fonts.setCustomFont(this, R.id.font_heading_medium)
            }
            clock.apply {
                text = android.text.format.DateFormat.format("HH:mm", System.currentTimeMillis())
                setTextColor(DIM)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                letterSpacing = 0.2f
                fonts.setCustomFont(this, R.id.font_body)
            }
            val star = TextView(context).apply {
                text = "  ☭"
                setTextColor(RED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            }
            header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            header.addView(clock)
            header.addView(star)
            panel.addView(header)

            panel.addView(stripScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            panel.addView(
                listScroll,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            panel.addView(
                searchRow,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            addView(
                panel,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                    leftMargin = dp(12f).toInt()
                    rightMargin = dp(12f).toInt()
                },
            )

            field.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) = if (pickingKey != null) fillPicker() else refreshStrip()
            })
            field.setOnEditorActionListener { _, actionId, event ->
                val enter = actionId == EditorInfo.IME_ACTION_GO ||
                    (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_UP)
                if (enter && pickingKey == null) {
                    val q = field.text.toString()
                    val first = search(apps, q).firstOrNull()
                    if (first != null) launchApp(first) else if (q.isNotBlank()) web(q)
                }
                enter
            }
            field.setOnTouchListener { _, ev ->
                if (ev.actionMasked == MotionEvent.ACTION_UP) enableTyping()
                false
            }
            refreshStrip()
        }

        private var typing = false

        /** First tap on the search field: take focus now (window was NOT_FOCUSABLE) and bring up the keyboard. */
        private fun enableTyping() {
            if (typing) return
            typing = true
            extras.visibility = GONE
            val lp = layoutParams as? WindowManager.LayoutParams ?: return
            lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            context.getSystemService(WindowManager::class.java).updateViewLayout(this, lp)
            field.post {
                field.requestFocus()
                context.getSystemService(InputMethodManager::class.java)?.showSoftInput(field, 0)
            }
        }

        override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
            bottomInset = insets.getInsets(WindowInsets.Type.systemBars()).bottom
            imeInset = insets.getInsets(WindowInsets.Type.ime()).bottom
            (panel.layoutParams as LayoutParams).bottomMargin = maxOf(bottomInset, imeInset) + dp(12f).toInt()
            panel.requestLayout()
            updateExtras()
            return insets
        }

        /** The icons beside the search field make room while something is typed or picked. */
        private fun updateExtras() {
            val busy = pickingKey != null || imeInset > 0 || !field.text.isNullOrBlank()
            extras.visibility = if (busy) GONE else VISIBLE
        }

        private fun slotTile(i: Int, shortcuts: List<ShortcutInfo>, sizeDp: Float = 50f, padDp: Float = 7f): View {
            val tap = resolve(slotValue(tapKey(i)), shortcuts)
            val up = resolve(slotValue(upKey(i)), shortcuts)
            val down = resolve(slotValue(downKey(i)), shortcuts)
            return GestureTile(
                context,
                icon = (tap ?: up ?: down)?.first,
                onTap = { if (tap != null) tap.second() else editSlot(i) },
                onUp = up?.second,
                onDown = down?.second,
                onLong = { editSlot(i) },
                sizeDp = sizeDp,
                padDp = padDp,
            )
        }

        // ---- strip: app slots, or suggestions while typing --------------------------------------
        private fun refreshStrip() {
            strip.removeAllViews()
            val q = field.text?.toString().orEmpty()
            if (q.isBlank()) {
                val shortcuts = allShortcuts()
                strip.addView(slotTile(0, shortcuts))
                // ONE shelf tile (owner 2026-12-25): tap = ShaderEditor's wallpaper shelf, swipe up = Diana's shelf,
                // swipe down = Plenum's shelf (each app has its own shelf + receiver; a hold does nothing)
                strip.addView(
                    GestureTile(
                        context,
                        icon = context.getDrawable(R.drawable.ic_wallpaper)?.mutate()?.apply { setTint(RED) }
                            ?.let { android.graphics.drawable.InsetDrawable(it, dp(9f).toInt()) },
                        onTap = { toggleShelf() },
                        onUp = { toggleShelf(DIANA_SHELF, ACTION_DIANA_SHELF) },
                        onDown = { toggleShelf(PLENUM_SHELF, ACTION_PLENUM_SHELF) },
                        onLong = {},
                    ),
                )
                strip.addView(
                    GestureTile(
                        context,
                        icon = context.getDrawable(R.drawable.ic_remote_pad)?.mutate()?.apply { setTint(ACCENT) }
                            ?.let { android.graphics.drawable.InsetDrawable(it, dp(7f).toInt()) },
                        onTap = { launch(Intent(Intent.ACTION_MAIN).setComponent(REMOTE)) },
                        onUp = resolve(slotValue(REMOTE_UP), shortcuts)?.second,
                        onDown = resolve(slotValue(REMOTE_DOWN), shortcuts)?.second,
                        onLong = { editActions("remote", listOf(Triple(REMOTE_UP, "[ ▲ ]", "swipe up"), Triple(REMOTE_DOWN, "[ ▼ ]", "swipe down"))) },
                    ),
                )
                for (i in 1..TOP_LAST) strip.addView(slotTile(i, shortcuts))
                extras.removeAllViews()
                for (i in TOP_LAST + 1 until APP_SLOTS) extras.addView(slotTile(i, shortcuts, 44f, 5f))
            } else {
                search(apps, q).forEach { a ->
                    strip.addView(tile(packIcon(a.componentName) ?: a.bitmap?.newIcon(context), a.title?.toString(), onClick = { launchApp(a) }))
                }
                val ffApp = apps.firstOrNull { it.componentName?.packageName == FIREFOX }
                val ff = packIcon(ffApp?.componentName) ?: runCatching { context.packageManager.getApplicationIcon(FIREFOX) }.getOrNull()
                strip.addView(tile(ff, "web", onClick = { web(q) }))
            }
            updateExtras()
        }

        private fun showList(fill: (LinearLayout) -> Unit) {
            stripScroll.visibility = GONE
            searchRow.visibility = GONE
            listScroll.visibility = VISIBLE
            hideKeyboard()
            fill(list)
            val max = (resources.displayMetrics.heightPixels * 0.5f).toInt()
            listScroll.post {
                val lp = listScroll.layoutParams
                lp.height = if (list.height > max) max else ViewGroup.LayoutParams.WRAP_CONTENT
                listScroll.layoutParams = lp
            }
        }

        private fun showMain() {
            backStack.clear()
            pickingKey = null
            hideKeyboard()
            field.hint = "search"
            listScroll.layoutParams = listScroll.layoutParams.also { it.height = ViewGroup.LayoutParams.WRAP_CONTENT }
            listScroll.visibility = GONE
            stripScroll.visibility = VISIBLE
            searchRow.visibility = VISIBLE
            refreshStrip()
        }

        /** 2026-12-25: the shader tile opens / closes ShaderEditor's wallpaper shelf (needs WRITE_SECURE_SETTINGS). */
        private fun toggleShelf(shelf: ComponentName = SHADER_EDITOR, action: String = ACTION_TOGGLE_SHELF) {
            try {
                context.sendBroadcast(Intent(action).setComponent(shelf))
            } catch (e: Exception) {
                Log.w(TAG, "shelf toggle failed", e)
            }
            hide()
        }

        /** value -> (icon, launch); null when empty or the app/shortcut is gone. */
        private fun resolve(value: String, shortcuts: List<ShortcutInfo>): Pair<Drawable?, () -> Unit>? {
            if (value.isEmpty()) return null
            if (value.startsWith("cs:")) {
                val task = value.removePrefix("cs:")
                val icon = if (task == "Open device controls") context.getDrawable(R.drawable.ic_setting)?.mutate()?.apply { setTint(ACCENT) }
                else packIcon(ComponentName("com.termux.cybersyn", "com.termux.cybersyn.app.MainActivity"))
                    ?: context.getDrawable(R.drawable.ic_setting)?.mutate()?.apply { setTint(RED) }
                return Pair(icon, {
                    try {
                        context.sendBroadcast(
                            Intent("com.termux.cybersyn.action.RUN_TASK").setComponent(CYBERSYN)
                                .putExtra("com.termux.cybersyn.extra.TASK_NAME", task),
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "cybersyn task failed: $task", e)
                    }
                    hide()
                })
            }
            if (value.startsWith("it:")) {
                val intent = runCatching { Intent.parseUri(value.removePrefix("it:"), Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return null
                val owner = intent.component?.let { if (it == DIANA) DIANA_MAIN else it }
                val icon = packIcon(owner) ?: owner?.let { runCatching { context.packageManager.getActivityIcon(it) }.getOrNull() }
                return Pair(icon, { launch(intent) })
            }
            if (value.startsWith("sc:")) {
                val si = shortcuts.firstOrNull { shortcutKey(it) == value } ?: return null
                val e = shortcutEntry(si, null)
                return Pair(e.icon(), { e.launch(); hide() })
            }
            val a = findApp(apps, value) ?: return null
            return Pair(packIcon(a.componentName) ?: a.bitmap?.newIcon(context), { launchApp(a) })
        }

        private fun labelOf(value: String, shortcuts: List<ShortcutInfo>): String {
            if (value.isEmpty()) return "—"
            if (value.startsWith("cs:")) return "Cybersyn · " + value.removePrefix("cs:")
            if (value.startsWith("it:")) return STREAMS.firstOrNull { it.second == value }?.let { "Diana · ${it.first}" } ?: "intent"
            if (value.startsWith("sc:")) {
                val si = shortcuts.firstOrNull { shortcutKey(it) == value } ?: return "(gone) $value"
                val appLabel = apps.firstOrNull { it.componentName?.packageName == si.`package` }?.title?.toString()
                return shortcutEntry(si, appLabel).label
            }
            return findApp(apps, value)?.title?.toString() ?: "(gone) $value"
        }

        /** Hold a slot: its three actions; tap one to pick what it does. */
        private fun editSlot(i: Int) = editActions(
            if (i == 0) "gear" else "slot $i",
            listOf(
                Triple(tapKey(i), "[TAP]", "tap"),
                Triple(upKey(i), "[ ▲ ]", "swipe up"),
                Triple(downKey(i), "[ ▼ ]", "swipe down"),
            ),
            swapFrom = i.takeIf { it > 0 },   // the gear belongs to the fixed set and keeps its place
        )

        /** Pick the other slot; tap and both swipes change places together. */
        private fun pickSwap(from: Int) {
            backStack.add { showMain() }
            showList { into ->
                val sc = allShortcuts()
                into.removeAllViews()
                into.addView(row("←  slot $from  ⇄  …", highlight = true, onClick = { goBack() }))
                for (i in 1 until APP_SLOTS) {
                    if (i == from) continue
                    val names = listOf(tapKey(i), upKey(i), downKey(i)).map { slotValue(it) }.filter { it.isNotEmpty() }.map { labelOf(it, sc) }
                    into.addView(
                        row("$i  ${names.joinToString(" / ").ifEmpty { "—" }}", dim = names.isEmpty(), onClick = {
                            for ((a, b) in listOf(tapKey(from) to tapKey(i), upKey(from) to upKey(i), downKey(from) to downKey(i))) {
                                val va = slotValue(a)
                                val vb = slotValue(b)
                                setSlotValue(a, vb)
                                setSlotValue(b, va)
                            }
                            showMain()
                        }),
                    )
                }
            }
        }

        private fun editActions(title: String, actions: List<Triple<String, String, String>>, swapFrom: Int? = null) {
            backStack.add { showMain() }
            showList { into ->
                val sc = allShortcuts()
                into.removeAllViews()
                into.addView(row("←  $title", highlight = true, onClick = { goBack() }))
                actions.forEach { (key, tag, name) ->
                    into.addView(row("$tag  ${labelOf(slotValue(key), sc)}", onClick = { pickFor(key, "$title · $name") }))
                }
                if (swapFrom != null) into.addView(row("⇄  swap with…", onClick = { pickSwap(swapFrom) }))
            }
        }

        private var pickingKey: String? = null
        private var pickingTitle = ""

        private fun pickFor(key: String, title: String) {
            backStack.add { pickingKey = null; field.setText(""); showMain() }
            pickingKey = key
            pickingTitle = title
            stripScroll.visibility = GONE
            listScroll.visibility = VISIBLE
            searchRow.visibility = VISIBLE    // stays: typing filters the picker
            field.hint = "filter apps + shortcuts"
            updateExtras()
            fillPicker()
        }

        private fun fillPicker() {
            val key = pickingKey ?: return
            val q = field.text?.toString().orEmpty().trim().lowercase()
            val labels = apps.associate { (it.componentName?.packageName ?: "") to (it.title?.toString() ?: "") }
            val shortcuts = allShortcuts()
                .sortedWith(compareBy({ !it.isPinned }, { labels[it.`package`].orEmpty().lowercase() }))
                .map { shortcutEntry(it, labels[it.`package`] ?: it.`package`) }
            val appEntries = apps.sortedBy { it.title?.toString()?.lowercase() }.map { a ->
                Entry(a.componentName?.flattenToShortString().orEmpty(), a.title?.toString().orEmpty(), { null }, {})
            }
            fun keep(e: Entry) = q.isEmpty() || e.label.lowercase().contains(q)
            fun pick(v: String) {
                setSlotValue(key, v)
                field.setText("")
                goBack()
            }
            list.removeAllViews()
            list.addView(row("←  $pickingTitle", highlight = true, onClick = { goBack() }))
            if (slotValue(key).isNotEmpty()) list.addView(row("clear", dim = true, onClick = { pick("") }))
            val tk = TASKS.filter { q.isEmpty() || ("cybersyn task " + it.first + " " + it.second).lowercase().contains(q) }
            if (tk.isNotEmpty()) list.addView(row("tasks (Cybersyn)", dim = true, onClick = {}))
            tk.forEach { (label, task) -> list.addView(row("⚙ $label", onClick = { pick("cs:$task") })) }
            val st = STREAMS.filter { q.isEmpty() || ("diana stream " + it.first).lowercase().contains(q) }
            if (st.isNotEmpty()) list.addView(row("streams (Diana, straight into the stream)", dim = true, onClick = {}))
            st.forEach { (label, uri) -> list.addView(row("▶ $label", onClick = { pick(uri) })) }
            val sc = shortcuts.filter(::keep)
            if (sc.isNotEmpty()) list.addView(row("shortcuts", dim = true, onClick = {}))
            sc.forEach { e -> list.addView(row((if (e.pinned) "📌 " else "") + e.label, onClick = { pick(e.key) })) }
            val ap = appEntries.filter(::keep)
            if (ap.isNotEmpty()) list.addView(row("apps", dim = true, onClick = {}))
            ap.forEach { e -> list.addView(row(e.label, onClick = { pick(e.key) })) }
            val max = (resources.displayMetrics.heightPixels * 0.45f).toInt()
            val lp = listScroll.layoutParams
            lp.height = max
            listScroll.layoutParams = lp
        }

        // ---- rows + back stack ----------------------------------------------------------------------
        private fun row(text: String, dim: Boolean = false, highlight: Boolean = false, onClick: () -> Unit): View {
            return TextView(context).apply {
                this.text = text
                setTextColor(if (dim) DIM else ACCENT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                val p = dp(10f).toInt()
                setPadding(p + dp(4f).toInt(), p, p, p)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                if (highlight) background = RedBarDrawable(dp(3f))
                fonts.setCustomFont(this, if (highlight) R.id.font_heading_medium else R.id.font_body)
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onClick()
                }
            }
        }

        private fun goBack(): Boolean {
            val prev = backStack.removeLastOrNull() ?: return false
            prev()
            return true
        }

        // ---- tiles ---------------------------------------------------------------------------------
        private fun tile(icon: Drawable?, label: String?, tint: Boolean = false, onClick: () -> Unit, onLong: (() -> Unit)? = null): View {
            val size = dp(50f).toInt()
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                val pad = dp(5f).toInt()
                setPadding(pad, pad / 2, pad, pad / 2)
                isClickable = true
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onClick()
                }
                if (onLong != null) {
                    setOnLongClickListener {
                        it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        onLong()
                        true
                    }
                }
            }
            val image = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                if (icon == null) {
                    // empty slot: dashed HUD brackets, hold to fill
                    background = BracketDrawable(dp(1f), dp(8f), DIM)
                } else {
                    setImageDrawable(icon)
                }
                if (tint) {
                    setColorFilter(RED)
                    val p = dp(11f).toInt()
                    setPadding(p, p, p, p)
                    background = BracketDrawable(dp(1.2f), dp(8f), RED)
                }
            }
            box.addView(image, LinearLayout.LayoutParams(size, size))
            if (label != null) {
                val text = TextView(context).apply {
                    text = label
                    setTextColor(ACCENT)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                fonts.setCustomFont(text, R.id.font_body)
                box.addView(text, LinearLayout.LayoutParams(size + dp(10f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            return box
        }

        // ---- launching -------------------------------------------------------------------------------
        private fun launchApp(a: AppInfo) {
            val cn = a.componentName ?: return
            try {
                context.getSystemService(LauncherApps::class.java).startMainActivity(cn, a.user, null, null)
            } catch (e: Exception) {
                Log.w(TAG, "launch failed: $cn", e)
            }
            hide()
        }

        private fun web(q: String) {
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))).setPackage(FIREFOX))
        }

        private fun launch(intent: Intent) {
            try {
                context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                Log.w(TAG, "startActivity failed: $intent", e)
            }
            hide()
        }

        private fun hideKeyboard() {
            context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
        }

        // ---- open / close ------------------------------------------------------------------------------
        private fun applyShader() {
            val s = shader ?: return
            if (panel.width <= 0) return
            s.setFloatUniform("iResolution", panel.width.toFloat(), panel.height.toFloat())
            s.setFloatUniform("iAmount", amount)
            s.setFloatUniform("iTime", (SystemClock.uptimeMillis() - t0) / 1000f)
            panel.setRenderEffect(RenderEffect.createRuntimeShaderEffect(s, "content"))
        }

        fun open() {
            setBackgroundColor(SCRIM)
            running = shader != null
            if (running) Choreographer.getInstance().postFrameCallback(frame)
            panel.post {
                panel.translationY = panel.height + dp(12f) + bottomInset
                SpringAnimation(panel, DynamicAnimation.TRANSLATION_Y, 0f).apply {
                    spring.stiffness = 400f
                    spring.dampingRatio = SpringForce.DAMPING_RATIO_NO_BOUNCY
                    start()
                }
                animateAmount(1f, 0f, 420L, null)
            }
        }

        fun close(onEnd: () -> Unit) {
            hideKeyboard()
            setBackgroundColor(Color.TRANSPARENT)
            animateAmount(amount, 1f, 260L, null)
            SpringAnimation(panel, DynamicAnimation.TRANSLATION_Y, panel.height + dp(12f) + maxOf(bottomInset, imeInset)).apply {
                spring.stiffness = 350f
                spring.dampingRatio = SpringForce.DAMPING_RATIO_NO_BOUNCY
                addEndListener { _, _, _, _ ->
                    running = false
                    onEnd()
                }
                start()
            }
        }

        private fun animateAmount(from: Float, to: Float, ms: Long, end: (() -> Unit)?) {
            if (shader == null) {
                amount = to
                panel.alpha = 1f - to
                end?.invoke()
                return
            }
            android.animation.ValueAnimator.ofFloat(from, to).apply {
                duration = ms
                addUpdateListener { amount = it.animatedValue as Float }
                if (end != null) {
                    addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) = end()
                    })
                }
                start()
            }
        }

        // ---- touch: outside closes at once, swipe down on the dock closes, Back pops a page ------------
        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    dragging = false
                    downInPanel = isInPanel(ev)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = ev.rawY - downY
                    if (downInPanel && listScroll.visibility != VISIBLE && dy > slop && dy > Math.abs(ev.rawX - downX) * 2f) {
                        dragging = true
                        return true
                    }
                }
            }
            return false
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (!isInPanel(ev)) {
                        hide()
                        return true
                    }
                    downX = ev.rawX
                    downY = ev.rawY
                    downInPanel = true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragging || downInPanel) panel.translationY = (ev.rawY - downY).coerceAtLeast(0f)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (ev.rawY - downY > closeThreshold) {
                        hide()
                    } else {
                        SpringAnimation(panel, DynamicAnimation.TRANSLATION_Y, 0f).apply {
                            spring.stiffness = 400f
                            spring.dampingRatio = SpringForce.DAMPING_RATIO_NO_BOUNCY
                            start()
                        }
                    }
                    dragging = false
                }
            }
            return true
        }

        private fun isInPanel(ev: MotionEvent): Boolean {
            val loc = IntArray(2)
            panel.getLocationOnScreen(loc)
            return ev.rawX >= loc[0] && ev.rawX <= loc[0] + panel.width &&
                ev.rawY >= loc[1] && ev.rawY <= loc[1] + panel.height
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP && !goBack()) hide()
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        override fun onDetachedFromWindow() {
            running = false
            super.onDetachedFromWindow()
        }

        companion object {
            /** Live file first (tunable with the shaderfx tooling), then the bundled copy; null = plain dock. */
            fun loadShader(context: Context): RuntimeShader? {
                val live = runCatching { File(LIVE_SHADER).readText() }.getOrNull()
                val bundled = runCatching { context.assets.open("edgedock/dock.agsl").bufferedReader().use { it.readText() } }.getOrNull()
                for ((name, src) in listOf("live" to live, "bundled" to bundled)) {
                    if (src == null) continue
                    try {
                        return RuntimeShader(src).also { Log.w(TAG, "dock.agsl: using $name copy") }
                    } catch (e: Exception) {
                        Log.w(TAG, "dock.agsl ($name) did not compile", e)
                    }
                }
                return null
            }
        }
    }
}
