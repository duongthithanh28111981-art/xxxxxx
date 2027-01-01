package com.freddy.panelff

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.hypot

class PanelService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var root: View

    private var projection: MediaProjection? = null
    private var vDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private val bgThread = HandlerThread("aim-bg").also { it.start() }
    private val bg = Handler(bgThread.looper)

    private var running = false
    private var prevX = -1f
    private var prevY = -1f
    private var holding = false

    override fun onCreate() {
        super.onCreate()
        Config.load(this)
        startForegroundCompat(1, buildNotification())

        val dm = resources.displayMetrics
        Config.screenW = dm.widthPixels
        Config.screenH = dm.heightPixels
        Config.crossX = Config.screenW / 2
        Config.crossY = Config.screenH / 2

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        root = LayoutInflater.from(this).inflate(R.layout.panel_ff, null)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 160
        }
        wm.addView(root, lp)
        bindUi(lp)
    }

    private fun bindUi(lp: WindowManager.LayoutParams) {
        val header = root.findViewById<View>(R.id.header)
        header.setOnTouchListener(object : View.OnTouchListener {
            var dx0 = 0f
            var dy0 = 0f
            var sx = 0
            var sy = 0
            override fun onTouch(v: View?, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        dx0 = e.rawX; dy0 = e.rawY; sx = lp.x; sy = lp.y; return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        lp.x = sx + (e.rawX - dx0).toInt()
                        lp.y = sy + (e.rawY - dy0).toInt()
                        wm.updateViewLayout(root, lp); return true
                    }
                }
                return false
            }
        })

        val tabs = listOf(R.id.tabConfig, R.id.tabNexus, R.id.tabSystem)
        fun selectTab(sel: Int) {
            tabs.forEach { id ->
                val tv = root.findViewById<TextView>(id)
                if (id == sel) {
                    tv.setBackgroundResource(R.drawable.bg_tab_on)
                    tv.setTextColor(0xFF0B0E0B.toInt())
                } else {
                    tv.setBackgroundResource(R.drawable.bg_tab_off)
                    tv.setTextColor(0xFF9AA79A.toInt())
                }
            }
        }
        tabs.forEach { id -> root.findViewById<View>(id).setOnClickListener { selectTab(id) } }

        fun selectTarget(t: String) {
            Config.target = t
            val map = mapOf(
                "HEAD" to Pair(R.id.rowHead, R.id.radioHead),
                "NECK" to Pair(R.id.rowNeck, R.id.radioNeck),
                "TORSO" to Pair(R.id.rowTorso, R.id.radioTorso)
            )
            map.forEach { (k, ids) ->
                val on = (k == t)
                root.findViewById<View>(ids.first).setBackgroundResource(
                    if (on) R.drawable.bg_chip_on else R.drawable.bg_chip)
                root.findViewById<View>(ids.second).setBackgroundResource(
                    if (on) R.drawable.bg_radio_on else R.drawable.bg_radio_off)
            }
            Config.save(this)
        }
        root.findViewById<View>(R.id.rowHead).setOnClickListener { selectTarget("HEAD") }
        root.findViewById<View>(R.id.rowNeck).setOnClickListener { selectTarget("NECK") }
        root.findViewById<View>(R.id.rowTorso).setOnClickListener { selectTarget("TORSO") }
        selectTarget(Config.target)

        bindSwitch(R.id.swAimbot, Config.aimbot) {
            Config.aimbot = it
            Config.save(this)
        }
        bindSwitch(R.id.swAimLock, Config.aimLock) {
            Config.aimLock = it
            if (!it) {
                stopHolding()
                AimEngine.resetSticky()
            }
            Config.save(this)
        }
        bindSwitch(R.id.swPredict, Config.predictAim) {
            Config.predictAim = it
            Config.save(this)
        }
        bindSwitch(R.id.swAutoHS, Config.autoHeadshot) {
            Config.autoHeadshot = it
            Config.save(this)
        }

        val btnLock = root.findViewById<ImageView>(R.id.btnLock)
        btnLock.setOnClickListener {
            Config.dotLocked = !Config.dotLocked
            btnLock.setBackgroundResource(
                if (Config.dotLocked) R.drawable.bg_tab_on else R.drawable.bg_tab_off)
        }

        root.findViewById<View>(R.id.btnClose).setOnClickListener {
            stopSelf()
            stopService(Intent(this, FloatingDotService::class.java))
        }

        root.findViewById<View>(R.id.btnGenerate).setOnClickListener {
            val dpi = resources.displayMetrics.densityDpi
            Config.sensitivity = (1150f / dpi).coerceIn(1.8f, 3.0f)
            root.findViewById<TextView>(R.id.tvAcc).text =
                "${(Config.sensitivity * 30).toInt().coerceIn(65, 99)}%"
        }
    }

    private fun bindSwitch(id: Int, initial: Boolean, onChange: (Boolean) -> Unit) {
        val v = root.findViewById<View>(id)
        var on = initial
        v.setBackgroundResource(if (on) R.drawable.bg_switch_on else R.drawable.bg_switch_off)
        v.setOnClickListener {
            on = !on
            v.setBackgroundResource(if (on) R.drawable.bg_switch_on else R.drawable.bg_switch_off)
            onChange(on)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val code = intent?.getIntExtra("code", 0) ?: 0
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33)
            intent?.getParcelableExtra("data", Intent::class.java)
        else
            @Suppress("DEPRECATION") intent?.getParcelableExtra("data")
        if (code != 0 && data != null && projection == null)
            startProjectionCompat(code, data)
        return START_STICKY
    }

    private fun startProjectionCompat(code: Int, data: Intent) {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mpm.getMediaProjection(code, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                running = false
                stopHolding()
                runCatching { vDisplay?.release() }
                runCatching { reader?.close() }
            }
        }, bg)

        val w = Config.screenW / Config.downScale
        val h = Config.screenH / Config.downScale
        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
        vDisplay = projection?.createVirtualDisplay(
            "panelff", w, h, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader?.surface, null, bg
        )
        running = true
        bg.post(aimLoop)
    }

    private val aimLoop = object : Runnable {
        override fun run() {
            if (!running) return
            try {
                if (Config.aimLock || Config.aimbot) step()
            } catch (_: Throwable) { }
            bg.postDelayed(this, Config.loopMs)
        }
    }

    private fun step() {
        val img = reader?.acquireLatestImage() ?: return
        val plane = img.planes[0]
        val w = img.width
        val h = img.height
        val buf = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = ByteArray(rowStride)
        val out = IntArray(w * h)
        buf.rewind()
        for (y in 0 until h) {
            val toRead = rowStride.coerceAtMost(buf.remaining())
            if (toRead <= 0) break
            buf.get(row, 0, toRead)
            var ox = 0
            for (x in 0 until w) {
                val r = row[ox].toInt() and 0xFF
                val g = row[ox + 1].toInt() and 0xFF
                val b = row[ox + 2].toInt() and 0xFF
                out[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                ox += pixelStride
            }
        }
        bmp.setPixels(out, 0, w, 0, 0, w, h)
        img.close()

        val cx = Config.crossX / Config.downScale
        val cy = Config.crossY / Config.downScale

        val neck = AimEngine.findNeckTarget(bmp, cx, cy)
        bmp.recycle()

        if (neck == null) {
            prevX = -1f
            prevY = -1f
            return
        }

        var tx = neck.x
        var ty = neck.y

        if ((Config.aimLock || Config.predictAim) && prevX > 0) {
            tx += (neck.x - prevX) * 0.85f
            ty += (neck.y - prevY) * 0.85f
        }
        prevX = neck.x
        prevY = neck.y

        val dx = (tx - cx) * Config.downScale
        val dy = (ty - cy) * Config.downScale

        val density = resources.displayMetrics.density
        val anchorX = Config.dotX + 29f * density
        val anchorY = Config.dotY + 29f * density

        val acc = AimAccessibilityService.instance ?: return
        val sensMul = if (Config.aimLock) Config.sensitivity * 1.45f else Config.sensitivity

        if (Config.aimLock) {
            if (!holding) {
                acc.startHold(anchorX, anchorY)
                holding = true
                acc.continueTo(
                    anchorX + dx * sensMul,
                    anchorY + dy * sensMul,
                    8
                )
            } else {
                acc.continueTo(
                    anchorX + dx * sensMul,
                    anchorY + dy * sensMul,
                    Config.loopMs
                )
            }
        } else if (Config.aimbot) {
            if (hypot(dx.toDouble(), dy.toDouble()) < 600) {
                acc.swipe(
                    anchorX, anchorY,
                    anchorX + dx * Config.sensitivity,
                    anchorY + dy * Config.sensitivity,
                    80
                )
            }
        }
    }

    private fun stopHolding() {
        if (holding) {
            AimAccessibilityService.instance?.endHold()
            holding = false
        }
    }

    private fun startForegroundCompat(id: Int, n: Notification) {
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else
            startForeground(id, n)
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    override fun onDestroy() {
        running = false
        stopHolding()
        runCatching { vDisplay?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
        bgThread.quitSafely()
        if (::root.isInitialized) runCatching { wm.removeView(root) }
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val ch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val c = NotificationChannel("panel", "Panel", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(c)
            "panel"
        } else ""
        return Notification.Builder(this, ch)
            .setContentTitle("Panel FF")
            .setContentText("Đang chạy")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
