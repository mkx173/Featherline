package com.mkx.hrttracker.ui.settings

import android.os.Bundle
import android.view.WindowManager
import com.journeyapps.barcodescanner.CaptureActivity

/**
 * C1 Scan: zxing's scanner, kept out of screenshots and recordings whatever
 * Hide screen content says. Its preview shows the recovery key's QR.
 */
class RecoveryKeyScanActivity : CaptureActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
    }
}
