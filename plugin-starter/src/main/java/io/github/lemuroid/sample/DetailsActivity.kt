package io.github.lemuroid.sample

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.lemuroid.plugins.GameLink

// A minimal metadata-only plugin. No network, save, storage or sensor permission.
class DetailsActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val game = GameLink.from(this) ?: return finish()
        val px = resources.displayMetrics.density
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val inset = (26 * px).toInt()
            setPadding(inset, inset * 2, inset, inset)
            setBackgroundColor(Color.rgb(23, 27, 32))
        }
        fun line(value: String, size: Float, accent: Boolean = false) {
            panel.addView(TextView(this).apply {
                text = value
                textSize = size
                setTextColor(if (accent) Color.rgb(196,233,156) else Color.WHITE)
                if (accent) typeface = Typeface.DEFAULT_BOLD
                setPadding(0, (12 * px).toInt(), 0, (12 * px).toInt())
                setTextIsSelectable(true)
            })
        }
        line("GAME DETAILS   /   ${game.system.uppercase()}", 13f, true)
        line(game.title, 28f)
        line("Battery save filename", 15f, true)
        line(game.saveName, 17f)
        line("ROM fingerprint  ·  SHA-256", 15f, true)
        line(game.sha256.chunked(16).joinToString("\n"), 16f)
        panel.addView(Button(this).apply { text = "Back to plugins"; setOnClickListener { finish() } })
        setContentView(ScrollView(this).apply { addView(panel) })
    }
}
