package com.freddy.panelff

import android.content.Context

object Config {
    var aimbot = false
    var aimLock = false
    var predictAim = false
    var autoHeadshot = false
    var target = "NECK"
    var dotLocked = false

    var dotX = 0
    var dotY = 0

    var sensitivity = 2.4f
    var scanRadius = 220
    var loopMs = 12L
    var stickyRadiusPx = 80
    var forceNeck = true
    var neckBandLow = 0.20f
    var neckBandHigh = 0.55f
    var neckWidthRatio = 1.0f

    var crossX = 0
    var crossY = 0
    var screenW = 0
    var screenH = 0
    var downScale = 4

    fun save(ctx: Context) {
        ctx.getSharedPreferences("panelff", Context.MODE_PRIVATE).edit().apply {
            putBoolean("aimbot", aimbot)
            putBoolean("aimLock", aimLock)
            putBoolean("predict", predictAim)
            putBoolean("autoHS", autoHeadshot)
            putString("target", target)
            putFloat("sens", sensitivity)
        }.apply()
    }

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences("panelff", Context.MODE_PRIVATE)
        aimbot = p.getBoolean("aimbot", false)
        aimLock = p.getBoolean("aimLock", false)
        predictAim = p.getBoolean("predict", false)
        autoHeadshot = p.getBoolean("autoHS", false)
        target = p.getString("target", "NECK") ?: "NECK"
        sensitivity = p.getFloat("sens", 2.4f)
    }
}
