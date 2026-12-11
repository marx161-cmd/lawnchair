/*
 * Local patch (2026-11-22): shader slots, shown as a page inside the edge dock (shader button).
 * A fixed number of slots, names only (nothing is previewed or rendered here). Tapping a slot sends
 * ShaderEditor's SET_WALLPAPER broadcast, which swaps the shader in place inside the one running
 * wallpaper engine -- unlike the ShaderEditor app menu there is never a second heavy shader running.
 * Hold a slot to fill it from the shader list (newest first, with age).
 *
 * The list comes from Termux (Lawnchair cannot read ~/shaders): ~/bin/shader-menu-sync sends
 *   am broadcast -a app.lawnchair.shadermenu.SET_NAMES -p app.lawnchair.nightly --es names "<epoch>\t<name>\n..."
 * Slots can also be set directly: shader-menu-sync slot <1-6> <name>
 *   (= am broadcast -a app.lawnchair.shadermenu.SET_SLOT -p app.lawnchair.nightly --ei slot <0-5> --es name <name>)
 * Needs android.permission.WRITE_SECURE_SETTINGS granted (pm grant), ShaderEditor's receiver requires it.
 */
package app.lawnchair.edgedock

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.util.Log
import android.widget.LinearLayout

object ShaderMenu {

    private const val TAG = "ShaderMenu"
    // Local patch (2026-11-27): 6 -> 10 slots (user had them full). The dock's shader page is a
    // scrollable list, so 10 rows just scroll instead of fitting fully.
    const val SLOT_COUNT = 10
    const val ACTION_SET_NAMES = "app.lawnchair.shadermenu.SET_NAMES"
    const val ACTION_SET_SLOT = "app.lawnchair.shadermenu.SET_SLOT"

    private val SHADER_EDITOR = ComponentName("com.termux.shadereditor", "com.termux.shadereditor.receiver.WallpaperControlReceiver")
    private const val ACTION_SET_WALLPAPER = "com.termux.shadereditor.action.SET_WALLPAPER"

    private fun prefs(c: Context): SharedPreferences = c.applicationContext.getSharedPreferences("shader_menu", Context.MODE_PRIVATE)

    fun slots(c: Context): List<String> = (0 until SLOT_COUNT).map { prefs(c).getString("slot_$it", "").orEmpty() }

    /** (name, modified epoch seconds or 0), newest first. Lines from Termux: "epoch<TAB>name". */
    fun names(c: Context): List<Pair<String, Long>> =
        prefs(c).getString("names", "").orEmpty().lines().mapNotNull { line ->
            val t = line.trim()
            if (t.isEmpty()) return@mapNotNull null
            val tab = t.indexOf('\t')
            if (tab > 0) {
                Pair(t.substring(tab + 1).removeSuffix(".glsl"), t.substring(0, tab).toLongOrNull() ?: 0L)
            } else {
                Pair(t.removeSuffix(".glsl"), 0L)
            }
        }.sortedByDescending { it.second }

    fun setSlot(c: Context, slot: Int, name: String) {
        if (slot in 0 until SLOT_COUNT) prefs(c).edit().putString("slot_$slot", name.removeSuffix(".glsl")).apply()
    }

    fun setNames(c: Context, names: String) = prefs(c).edit().putString("names", names).apply()

    private fun active(c: Context) = prefs(c).getString("active", "").orEmpty()

    fun switchTo(c: Context, name: String) {
        if (name.isEmpty()) return
        try {
            c.sendBroadcast(Intent(ACTION_SET_WALLPAPER).setComponent(SHADER_EDITOR).putExtra("shader", name))
            prefs(c).edit().putString("active", name).apply()
            Log.w(TAG, "switch -> $name")
        } catch (e: Exception) {
            Log.w(TAG, "switch failed", e)
        }
    }

    private fun age(epoch: Long): String {
        if (epoch <= 0) return ""
        val s = System.currentTimeMillis() / 1000 - epoch
        return when {
            s < 86_400 -> "today"
            s < 14 * 86_400 -> "${s / 86_400}d"
            s < 60 * 86_400 -> "${s / (7 * 86_400)}w"
            else -> "${s / (30 * 86_400)}mo"
        }
    }

    /** Fills [into] with the slot list. [ui] supplies the dock's row style; [onSwitched] closes the dock. */
    fun fillSlots(into: LinearLayout, ui: EdgeDock.Ui, onSwitched: () -> Unit) {
        val c = into.context
        into.removeAllViews()
        val active = active(c)
        slots(c).forEachIndexed { i, name ->
            val isActive = name.isNotEmpty() && name == active
            val label = if (name.isEmpty()) "${i + 1}  ·  empty (hold to fill)" else "${i + 1}  ${if (isActive) "▶" else "·"}  $name"
            into.addView(
                ui.row(
                    label,
                    dim = name.isEmpty(),
                    highlight = isActive,
                    onClick = {
                        if (name.isEmpty()) {
                            fillPicker(into, ui, i, onSwitched)
                        } else {
                            switchTo(c, name)
                            onSwitched()
                        }
                    },
                    onLong = { fillPicker(into, ui, i, onSwitched) },
                ),
            )
        }
    }

    private fun fillPicker(into: LinearLayout, ui: EdgeDock.Ui, slot: Int, onSwitched: () -> Unit) {
        val c = into.context
        into.removeAllViews()
        ui.pushBack { fillSlots(into, ui, onSwitched) }
        into.addView(ui.row("←  slot ${slot + 1}", highlight = true, onClick = { ui.goBack() }))
        if (slots(c)[slot].isNotEmpty()) {
            into.addView(ui.row("clear this slot", dim = true, onClick = { setSlot(c, slot, ""); ui.goBack() }))
        }
        val names = names(c)
        if (names.isEmpty()) {
            into.addView(ui.row("no shader list yet: run shader-menu-sync in Termux", dim = true, onClick = {}))
        }
        names.forEach { (n, t) ->
            val a = age(t)
            into.addView(ui.row(if (a.isEmpty()) n else "$a  ·  $n", onClick = { setSlot(c, slot, n); ui.goBack() }))
        }
    }

    /** Static receiver: works even before the launcher has started. */
    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_SET_NAMES -> setNames(context, intent.getStringExtra("names").orEmpty())
                ACTION_SET_SLOT -> setSlot(context, intent.getIntExtra("slot", -1), intent.getStringExtra("name").orEmpty())
            }
        }
    }
}
