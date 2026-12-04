package com.mkx.hrttracker.ui.settings

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.mkx.hrttracker.data.backup.RecoveryKey
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class RecoveryKeyQrTest {
    @Test
    fun qr_decodesBackToTheKey_andIsVersion1WithAQuietZone() {
        val recoveryKey = RecoveryKey.generate()
        val matrix = recoveryKeyQrMatrix(recoveryKey)

        // Version 1 is 21 modules, plus 4 of quiet zone on each side.
        assertEquals(21 + 2 * 4, matrix.width)
        assertEquals(21 + 2 * 4, matrix.height)
        val scale = 4
        val size = matrix.width * scale
        val pixels = IntArray(size * size) { index ->
            if (matrix[(index % size) / scale, (index / size) / scale]) BLACK else WHITE
        }
        val result = QRCodeReader().decode(
            BinaryBitmap(HybridBinarizer(RGBLuminanceSource(size, size, pixels))),
            mapOf(DecodeHintType.PURE_BARCODE to true),
        )
        assertEquals(recoveryKey, result.text)
    }

    // The page's dots and rounded finders, drawn as the key card does, at
    // several module sizes; dark on light as a light theme shows it, and light
    // on dark once inverted, as the scanner's mixed mode reads a dark theme's.
    @Test
    fun drawnQr_dotsAndRoundedFinders_decodeBackToTheKey() {
        val recoveryKey = RecoveryKey.generate()
        val matrix = recoveryKeyQrMatrix(recoveryKey)
        listOf(6, 8, 12).forEach { scale ->
            val size = matrix.width * scale
            listOf(Color.White to Color.Black, Color.Black to Color.White).forEach { (background, code) ->
                val image = ImageBitmap(size, size)
                val canvas = Canvas(image)
                CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, canvas, Size(size.toFloat(), size.toFloat())) {
                    drawRect(background)
                    drawRecoveryKeyQr(matrix, code)
                }
                val map = image.toPixelMap()
                val isDarkCode = code == Color.Black
                val pixels = IntArray(size * size) { index ->
                    val dark = map[index % size, index / size].red < 0.5f
                    // Light on dark is read inverted.
                    if (dark == isDarkCode) BLACK else WHITE
                }
                val result = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(size, size, pixels))))
                assertEquals("$scale px per module, dark code $isDarkCode", recoveryKey, result.text)
            }
        }
    }

    private companion object {
        private const val BLACK = 0xFF000000.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
    }
}
