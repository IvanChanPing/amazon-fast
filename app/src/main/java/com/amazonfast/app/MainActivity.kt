package com.amazonfast.app

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.animation.PathInterpolator
import android.webkit.CookieManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

const val BAR = 72 // dp, height of the bar above Amazon's page when it is shown

/** Our screens on top, Amazon's real pages under them in the same place. Sign-in and checkout bring the real page to the front. */
class MainActivity : ComponentActivity() {
    private val engines = mutableListOf<Engine>()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT), SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT))
        super.onCreate(null) // the pages can't be restored, so neither are the screens
        Diag.start(this)
        Engine.tester = intent.getStringExtra("agent").orEmpty().filter { it.isLetterOrDigit() }.take(30)
        fastestScreen()
        val root = FrameLayout(this)
        val screens = ComposeView(this)
        var front: Engine? = null // the page of Amazon that the person sees
        var above = 0
        var below = 0
        fun put(e: Engine) {
            (e.layoutParams as FrameLayout.LayoutParams).apply {
                topMargin = above
                bottomMargin = below
            }
            e.requestLayout()
        }
        Look.load(this)
        val shop = Shop(
            getSharedPreferences("shop", MODE_PRIVATE),
            { name, state, problem ->
                Engine(this, name, state, problem).also {
                    root.addView(it, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                    engines += it
                    put(it)
                }
            },
            { e -> // Amazon's page slides in from the right and out again, like every other page
                val gone = front
                front = e
                if (e != null) {
                    e.bringToFront()
                    e.translationX = root.width.toFloat()
                    e.animate().translationX(0f).setDuration(300).setInterpolator(PathInterpolator(.2f, 0f, 0f, 1f)).withEndAction(null)
                } else if (gone != null) {
                    gone.animate().translationX(root.width.toFloat()).setDuration(300).setInterpolator(PathInterpolator(.2f, 0f, 0f, 1f)).withEndAction {
                        if (front == null) screens.bringToFront()
                        gone.translationX = 0f
                    }
                } else screens.bringToFront()
            },
        )
        screens.setContent { Screens(shop) }
        root.addView(screens, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keys = insets.getInsets(WindowInsetsCompat.Type.ime())
            above = bars.top + (BAR * resources.displayMetrics.density).toInt()
            below = maxOf(bars.bottom, keys.bottom)
            engines.forEach { put(it) }
            insets
        }
        setContentView(root)
        onBackPressedDispatcher.addCallback(this) {
            if (!shop.back()) finish()
        }
    }

    /** Some phones start an app at 60 pictures a second. Asks for the screen's highest rate at the same size. */
    private fun fastestScreen() {
        val screen = if (Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
        val now = screen?.mode ?: return
        val best = screen.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
        if (Build.VERSION.SDK_INT >= 35) window.decorView.requestedFrameRate = best.refreshRate
        Diag.note("screen: ${now.refreshRate} Hz now, asked for ${best.refreshRate}")
    }

    override fun onDestroy() {
        super.onDestroy()
        engines.forEach { it.end() }
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush() // stay signed in after a restart
    }
}
