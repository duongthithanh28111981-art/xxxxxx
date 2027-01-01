package com.freddy.panelff

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var btnOverlay: Button
    private lateinit var btnAcc: Button
    private lateinit var btnStart: Button
    private lateinit var tvState: TextView

    private val notifPerm = registerForActivityResult(
        ActivityResultContracts.RequestPermission()) { }

    private val projLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK && res.data != null) {
            val i = Intent(this, PanelService::class.java).apply {
                putExtra("code", res.resultCode)
                putExtra("data", res.data)
            }
            val dot = Intent(this, FloatingDotService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(i)
                startForegroundService(dot)
            } else {
                startService(i)
                startService(dot)
            }
            tvState.text = "Panel đang chạy. Quay lại game."
        } else {
            tvState.text = "Bạn đã huỷ cấp quyền ghi màn hình."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= 33) {
            notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 80, 48, 48)
        }

        tvState = TextView(this).apply {
            text = "Bước 1: Overlay\nBước 2: Accessibility\nBước 3: Bắt đầu"
            textSize = 15f
            setPadding(0, 0, 0, 40)
        }
        btnOverlay = Button(this).apply { text = "1. Cấp quyền Overlay" }
        btnAcc = Button(this).apply { text = "2. Bật Accessibility (Panel FF)" }
        btnStart = Button(this).apply { text = "3. Bắt đầu Panel" }

        root.addView(tvState)
        root.addView(btnOverlay)
        root.addView(btnAcc)
        root.addView(btnStart)
        setContentView(root)

        btnOverlay.setOnClickListener {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")))
        }
        btnAcc.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        btnStart.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                tvState.text = "Chưa có quyền Overlay."
                return@setOnClickListener
            }
            if (!isAccEnabled()) {
                tvState.text = "Chưa bật Accessibility."
                return@setOnClickListener
            }
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projLauncher.launch(mpm.createScreenCaptureIntent())
        }
    }

    private fun isAccEnabled(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == packageName }
    }
}
