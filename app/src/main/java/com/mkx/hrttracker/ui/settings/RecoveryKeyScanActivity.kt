package com.mkx.hrttracker.ui.settings

import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import com.journeyapps.barcodescanner.CaptureActivity
import com.mkx.hrttracker.R
import kotlin.math.roundToInt

/**
 * C1 Scan: zxing's scanner, kept out of screenshots and recordings whatever
 * Hide screen content says. Its preview shows the recovery key's QR.
 *
 * The library's layout knows nothing of edge to edge: its prompt would sit
 * under the navigation bar, and only system Back would leave. The prompt is
 * lifted over the bars here, and an X added.
 */
class RecoveryKeyScanActivity : CaptureActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)

        val content = findViewById<ViewGroup>(android.R.id.content)
        val prompt = findViewById<TextView>(com.google.zxing.client.android.R.id.zxing_status_view)
        prompt.gravity = Gravity.CENTER_HORIZONTAL
        prompt.setLineSpacing(dp(4).toFloat(), 1f)

        val close = ImageButton(this).apply {
            setImageResource(R.drawable.ic_close)
            val ripple = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
            setBackgroundResource(ripple.resourceId)
            contentDescription = getString(R.string.cancel)
            // No result, as Back: the unlock page stays as it was.
            setOnClickListener { finish() }
        }
        content.addView(close, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.START))

        ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            prompt.setPadding(bars.left + dp(24), 0, bars.right + dp(24), bars.bottom + dp(24))
            close.updateLayoutParams<FrameLayout.LayoutParams> {
                topMargin = bars.top + dp(4)
                marginStart = maxOf(bars.left, bars.right) + dp(4)
            }
            insets
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
}
