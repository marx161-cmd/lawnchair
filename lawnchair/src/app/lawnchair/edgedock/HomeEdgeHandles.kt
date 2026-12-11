/*
 * Local patch (2026-11-22): home-screen trigger for the edge dock = a TAP at the bottom, left or right of the
 * navigation pill, in a 28dp band right above the navigation strip (the strip itself only talks to SystemUI).
 * Side edges stay free.
 * Only taps are ours: a swipe from there is still the system's home / recents gesture (the gesture monitor
 * steals it), so nothing changes for navigation. Shown only in the home (NORMAL) state.
 */
package app.lawnchair.edgedock

import android.annotation.SuppressLint
import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.statemanager.StateManager

object HomeEdgeHandles {

    private const val SIDE_FRACTION = 0.34f   // each zone: this much of the width, from the screen edge to near the pill
    private const val ZONE_HEIGHT_DP = 28f    // a fingertip, right above the navigation strip

    fun attach(launcher: Launcher) {
        EdgeDock.init(launcher)
        val decor = launcher.window?.decorView as? ViewGroup ?: return
        val zones = listOf(Gravity.START, Gravity.END).map { side ->
            TapZone(launcher).also { zone ->
                decor.addView(zone, FrameLayout.LayoutParams(0, 0, Gravity.BOTTOM or side))
            }
        }
        launcher.stateManager.addStateListener(object : StateManager.StateListener<LauncherState> {
            override fun onStateTransitionStart(toState: LauncherState) {
                if (toState != LauncherState.NORMAL) zones.forEach { it.visibility = View.GONE }
            }

            override fun onStateTransitionComplete(finalState: LauncherState) {
                val v = if (finalState == LauncherState.NORMAL) View.VISIBLE else View.GONE
                zones.forEach { it.visibility = v }
            }
        })
    }

    private fun dp(context: Context, v: Float) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, context.resources.displayMetrics).toInt()

    /** Fires on a clean tap (short, no travel); anything else is left to the system gesture. */
    private class TapZone(context: Context) : View(context) {

        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private val tapTimeout = ViewConfiguration.getTapTimeout() * 3L
        private var startX = 0f
        private var startY = 0f
        private var startT = 0L
        private var moved = false

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            post { fitToNavStrip() }
        }

        override fun onConfigurationChanged(newConfig: android.content.res.Configuration?) {
            super.onConfigurationChanged(newConfig)
            post { fitToNavStrip() }
        }

        /**
         * Sits directly ABOVE the navigation strip (taps inside the strip go to the system navigation window,
         * never to the launcher -- verified 2026-11-22). Width = a third of the screen, edge toward the pill.
         */
        private fun fitToNavStrip() {
            val nav = rootWindowInsets?.getInsets(WindowInsets.Type.navigationBars())?.bottom ?: 0
            val h = dp(context, ZONE_HEIGHT_DP)
            val w = (resources.displayMetrics.widthPixels * SIDE_FRACTION).toInt()
            val lp = layoutParams as? FrameLayout.LayoutParams ?: return
            if (lp.height != h || lp.width != w || lp.bottomMargin != nav) {
                lp.height = h
                lp.width = w
                lp.bottomMargin = nav
                layoutParams = lp
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    startT = event.eventTime
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (Math.abs(event.rawX - startX) > slop || Math.abs(event.rawY - startY) > slop) moved = true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved && event.eventTime - startT <= tapTimeout) {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        EdgeDock.show()
                    }
                }
            }
            return true
        }
    }
}
