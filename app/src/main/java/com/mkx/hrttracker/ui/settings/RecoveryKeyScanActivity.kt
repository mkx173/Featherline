package com.mkx.hrttracker.ui.settings

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.graphics.withScale
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.marginTop
import androidx.core.view.updatePadding
import com.journeyapps.barcodescanner.CameraPreview
import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import com.journeyapps.barcodescanner.ViewfinderView
import com.mkx.hrttracker.R
import com.mkx.hrttracker.util.withAppLanguage
import kotlin.math.roundToInt

/**
 * C1 Scan: zxing's camera and decoding (CaptureManager, inverted codes too)
 * in this app's own layout: the camera full screen, dimmed outside the frame, four
 * white corners for the frame, the title below it, and a round X at the bottom. Kept out of screenshots and
 * recordings whatever Hide screen content says. Back, the X and a camera
 * denial return no result; a camera that won't open returns [EXTRA_CAMERA_FAILED].
 */
class RecoveryKeyScanActivity : CaptureActivity() {
    // zxing's activity isn't an AppCompat one, so below Android 13 the language
    // chosen in the app doesn't reach it by itself.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withAppLanguage())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // A phone in landscape has no room for the frame and its title below it: portrait
        // there. A tablet or an unfolded foldable turns freely.
        if (resources.configuration.smallestScreenWidthDp < 600) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // Holo's theme leaves the bars' backgrounds to the system, which paints them black;
        // drawn by the window, they take its colours.
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        // Below Android 15 those colours are Holo's black and the camera stops above the
        // navigation bar: edge to edge, as 15 makes every window, the camera runs behind
        // transparent bars.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) WindowCompat.enableEdgeToEdge(window)
        super.onCreate(savedInstanceState)

        val close = findViewById<View>(R.id.recovery_key_scan_close)
        // No result, as Back: the unlock page stays as it was.
        close.setOnClickListener { finish() }
        val text = findViewById<ViewGroup>(R.id.recovery_key_scan_text)
        val title = text.getChildAt(0)
        val hint = text.getChildAt(1)
        val textPadding = text.paddingLeft
        val titleTop = text.paddingTop
        val closeMargin = dp(32)
        val minGap = dp(8)
        val canTake = closeMargin - minGap + dp(42) - minGap
        var barsBottom = 0
        // A window too short for the column (about 740dp with a 3-button bar) takes the X's
        // bottom margin down to 8dp, then the gap over the title. Still short, it drops the
        // hint, then the title: the X always stays clear of the bar.
        // ponytail: a hidden line keeps the height of its last layout, which goes stale only if
        // the window also changes width enough to rewrap it.
        fun fit() {
            fun short(vararg lines: View) =
                (titleTop + lines.sumOf { it.height + it.marginTop } + close.height + closeMargin + barsBottom - text.height)
                    .coerceAtLeast(0)
            val showHint = short(title, hint) <= canTake
            val showTitle = showHint || short(title) <= canTake
            hint.isVisible = showHint
            title.isVisible = showTitle
            val short = when {
                showHint -> short(title, hint)
                showTitle -> short(title)
                else -> 0
            }
            val fromMargin = short.coerceAtMost(closeMargin - minGap)
            val fromGap = (short - fromMargin).coerceAtMost(dp(42) - minGap)
            text.updatePadding(
                top = if (showTitle) titleTop - fromGap else 0,
                bottom = barsBottom + closeMargin - fromMargin,
            )
        }
        text.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> text.post(::fit) }

        // The layout is edge to edge: the X and the title keep clear of the bars.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById<ViewGroup>(android.R.id.content)) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            text.updatePadding(left = bars.left + textPadding, right = bars.right + textPadding)
            barsBottom = bars.bottom
            fit()
            insets
        }
    }

    override fun initializeContent(): DecoratedBarcodeView {
        setContentView(R.layout.recovery_key_scan)
        val scanner = findViewById<DecoratedBarcodeView>(R.id.recovery_key_scanner)
        // Added before CaptureManager's own listener, so it runs first: no camera, or one
        // busy or failing, returns to Unlock, which says so, in place of zxing's English dialog
        // (which skips itself once the activity is finishing).
        scanner.barcodeView.addStateListener(object : CameraPreview.StateListener {
            override fun previewSized() = Unit
            override fun previewStarted() = Unit
            override fun previewStopped() = Unit
            override fun cameraClosed() = Unit
            override fun cameraError(error: Exception) {
                setResult(RESULT_CANCELED, Intent().putExtra(EXTRA_CAMERA_FAILED, true))
                finish()
            }
        })
        return scanner
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        const val EXTRA_CAMERA_FAILED = "com.mkx.hrttracker.extra.SCAN_CAMERA_FAILED"
    }
}

/**
 * The scan frame as four rounded white corners over a dim outside it, in place of
 * zxing's mask, laser line and result points.
 */
class RecoveryKeyViewfinderView(context: Context, attrs: AttributeSet?) : ViewfinderView(context, attrs) {
    private val density = resources.displayMetrics.density
    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = 4 * density
        strokeCap = Paint.Cap.ROUND
    }
    private val corner = Path()
    // Outside the frame: the view, less the frame to the middle of the corners' stroke.
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(0x99, 0, 0, 0) }
    private val mask = Path().apply { fillType = Path.FillType.EVEN_ODD }

    override fun onDraw(canvas: Canvas) {
        refreshSizes()
        val frame = framingRect ?: return
        // The stroke inside the frame, as a CSS border: 52dp arms, a 24dp outer radius. The
        // arms' round ends reach half the stroke past where they stop.
        val inset = cornerPaint.strokeWidth / 2
        val left = frame.left + inset
        val top = frame.top + inset
        val arm = 52 * density - 2 * inset
        val radius = 24 * density - inset
        // Not rewind(), which puts the fill type back to WINDING and dims the frame too.
        mask.reset()
        mask.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        mask.addRoundRect(left, top, frame.right - inset, frame.bottom - inset, radius, radius, Path.Direction.CW)
        canvas.drawPath(mask, maskPaint)
        corner.rewind()
        corner.moveTo(left, top + arm)
        corner.lineTo(left, top + radius)
        corner.arcTo(left, top, left + 2 * radius, top + 2 * radius, 180f, 90f, false)
        corner.lineTo(left + arm, top)
        // The top left corner, mirrored for the other three.
        for (scaleX in floatArrayOf(1f, -1f)) {
            for (scaleY in floatArrayOf(1f, -1f)) {
                canvas.withScale(scaleX, scaleY, frame.exactCenterX(), frame.exactCenterY()) {
                    drawPath(corner, cornerPaint)
                }
            }
        }
    }
}
