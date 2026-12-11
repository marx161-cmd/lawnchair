/*
 * Local patch (2026-11-22): invisible trampoline so anything that can only start an activity
 * (Cybersyn's intent.launch for Quick tap, Tasker, shortcuts) can toggle the edge dock.
 *   am start -n app.lawnchair.nightly/app.lawnchair.edgedock.EdgeDockTriggerActivity [--es action show|hide|toggle]
 */
package app.lawnchair.edgedock

import android.app.Activity
import android.os.Bundle

class EdgeDockTriggerActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EdgeDock.init(this)
        EdgeDock.handle(
            when (intent?.getStringExtra("action")) {
                "show" -> EdgeDock.ACTION_SHOW
                "hide" -> EdgeDock.ACTION_HIDE
                else -> EdgeDock.ACTION_TOGGLE
            },
        )
        finish()
        overridePendingTransition(0, 0)
    }
}
