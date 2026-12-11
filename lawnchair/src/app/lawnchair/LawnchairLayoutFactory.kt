package app.lawnchair

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.TextView
import app.lawnchair.font.FontManager
import com.android.launcher3.BubbleTextView
import com.android.launcher3.util.SafeCloseable
import com.android.launcher3.views.DoubleShadowBubbleTextView

class LawnchairLayoutFactory(context: Context) :
    LayoutInflater.Factory2,
    SafeCloseable {

    private val fontManager by lazy { FontManager.INSTANCE.get(context) }
    private val constructorMap = mapOf<String, (Context, AttributeSet) -> View>(
        "Button" to ::Button,
        "TextView" to ::TextView,
        BubbleTextView::class.java.name to ::BubbleTextView,
        DoubleShadowBubbleTextView::class.java.name to ::DoubleShadowBubbleTextView,
    )

    override fun onCreateView(
        parent: View?,
        name: String,
        context: Context,
        attrs: AttributeSet,
    ): View? {
        val view = constructorMap[name]?.let { it(context, attrs) } ?: createOtherTextView(name, context, attrs)
        if (view is TextView) {
            runCatching { fontManager.overrideFont(view, attrs) }
        }
        return view
    }

    // Local patch (2026-11-22): every TextView subclass (folder names, shortcut labels, smartspace
    // and other custom text classes) also goes through FontManager, not only the four names above.
    private val textViewClassCache = HashMap<String, Boolean>()

    private fun createOtherTextView(name: String, context: Context, attrs: AttributeSet): View? {
        if (name == "view" || name == "fragment" || name == "include" || name == "merge") return null
        val fullName = if ('.' in name) name else "android.widget.$name"
        val isText = textViewClassCache.getOrPut(fullName) {
            runCatching {
                TextView::class.java.isAssignableFrom(Class.forName(fullName, false, context.classLoader))
            }.getOrDefault(false)
        }
        if (!isText) return null
        return runCatching { LayoutInflater.from(context).createView(context, fullName, null, attrs) }.getOrNull()
    }

    override fun onCreateView(name: String, context: Context, attrs: AttributeSet): View? {
        return onCreateView(null, name, context, attrs)
    }

    override fun close() {
        TODO("Not yet implemented")
    }
}
