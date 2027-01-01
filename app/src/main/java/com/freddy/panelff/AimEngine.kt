package com.freddy.panelff

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import kotlin.math.abs
import kotlin.math.hypot

object AimEngine {

    private const val GRID = 5

    private var lastX = -1f
    private var lastY = -1f
    private var lastSeenFrames = 0
    private const val STICKY_TIMEOUT = 45

    fun findNeckTarget(bmp: Bitmap, cx: Int, cy: Int): PointF? {
        val w = bmp.width
        val h = bmp.height
        val r = Config.scanRadius.coerceAtMost(minOf(w, h) / 2)

        val x0 = (cx - r).coerceAtLeast(0)
        val x1 = (cx + r).coerceAtMost(w - 1)
        val y0 = (cy - r).coerceAtLeast(0)
        val y1 = (cy + r).coerceAtMost(h - 1)
        if (x1 <= x0 || y1 <= y0) return null

        val cols = ((x1 - x0) / GRID) + 1
        val rows = ((y1 - y0) / GRID) + 1
        val mask = BooleanArray(cols * rows)

        val region = Bitmap.createBitmap(bmp, x0, y0, x1 - x0, y1 - y0)
        val rw = region.width
        val rh = region.height
        val rp = IntArray(rw * rh)
        region.getPixels(rp, 0, rw, 0, 0, rw, rh)

        for (yy in 0 until rh step 2) {
            for (xx in 0 until rw step 2) {
                if (isEnemyColor(rp[yy * rw + xx])) {
                    val gx = (xx / GRID).coerceIn(0, cols - 1)
                    val gy = (yy / GRID).coerceIn(0, rows - 1)
                    mask[gy * cols + gx] = true
                }
            }
        }

        val visited = BooleanArray(mask.size)
        val queue = IntArray(mask.size)
        val cluster = ArrayList<Int>(128)

        var best: PointF? = null
        var bestScore = Float.MAX_VALUE
        var stickyTarget: PointF? = null

        for (i in mask.indices) {
            if (!mask[i] || visited[i]) continue
            cluster.clear()
            var head = 0
            var tail = 0
            queue[tail++] = i
            visited[i] = true
            while (head < tail) {
                val cur = queue[head++]
                cluster.add(cur)
                val cxp = cur % cols
                val cyp = cur / cols
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = cxp + dx
                    val ny = cyp + dy
                    if (nx < 0 || ny < 0 || nx >= cols || ny >= rows) continue
                    val ni = ny * cols + nx
                    if (mask[ni] && !visited[ni]) {
                        visited[ni] = true
                        queue[tail++] = ni
                    }
                }
            }
            if (cluster.size < 6) continue

            var minX = Int.MAX_VALUE
            var maxX = Int.MIN_VALUE
            var minY = Int.MAX_VALUE
            var maxY = Int.MIN_VALUE
            for (c in cluster) {
                val cxp = c % cols
                val cyp = c / cols
                if (cxp < minX) minX = cxp
                if (cxp > maxX) maxX = cxp
                if (cyp < minY) minY = cyp
                if (cyp > maxY) maxY = cyp
            }
            val cw = (maxX - minX + 1) * GRID
            val ch = (maxY - minY + 1) * GRID
            if (cw < 6 || ch < 12) continue
            val aspect = ch.toFloat() / cw
            if (aspect < 1.2f || aspect > 4.0f) continue

            val topY = minY
            val botY = maxY
            val span = botY - topY
            val rowStart = topY + (span * Config.neckBandLow).toInt()
            val rowEnd = topY + (span * Config.neckBandHigh).toInt()

            var narrowY = -1
            var narrowW = Int.MAX_VALUE
            var narrowCenterX = -1f

            for (ry in rowStart..rowEnd) {
                var count = 0
                var sumX = 0
                var minRx = Int.MAX_VALUE
                var maxRx = Int.MIN_VALUE
                for (c in cluster) {
                    if (c / cols != ry) continue
                    val cxp = c % cols
                    count++
                    sumX += cxp
                    if (cxp < minRx) minRx = cxp
                    if (cxp > maxRx) maxRx = cxp
                }
                if (count < 2) continue
                val widthHere = maxRx - minRx
                if (widthHere < narrowW) {
                    narrowW = widthHere
                    narrowY = ry
                    narrowCenterX = sumX.toFloat() / count
                }
            }
            if (narrowY < 0 || narrowW == Int.MAX_VALUE) continue

            val px = x0 + narrowCenterX * GRID + GRID / 2f
            val py = y0 + narrowY * GRID + GRID / 2f

            if (lastX >= 0 && lastSeenFrames < STICKY_TIMEOUT) {
                val d = hypot((px - lastX).toDouble(), (py - lastY).toDouble()).toFloat()
                if (d < Config.stickyRadiusPx) {
                    stickyTarget = PointF(px, py)
                }
            }

            val dCenter = hypot((px - cx).toDouble(), (py - cy).toDouble()).toFloat()
            if (dCenter < bestScore) {
                bestScore = dCenter
                best = PointF(px, py)
            }
        }

        val result = stickyTarget ?: best
        if (result != null) {
            lastX = result.x
            lastY = result.y
            lastSeenFrames = 0
        } else {
            lastSeenFrames++
            if (lastSeenFrames > STICKY_TIMEOUT) {
                lastX = -1f
                lastY = -1f
            }
        }
        return result
    }

    private fun isEnemyColor(c: Int): Boolean {
        val r = Color.red(c)
        val g = Color.green(c)
        val b = Color.blue(c)
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val v = max / 255f
        val s = if (max == 0) 0f else (max - min) / max.toFloat()

        val skin = r > 90 && g > 35 && b > 15 &&
                (max - min) > 12 && abs(r - g) > 12 && r > g && r > b &&
                v in 0.30f..1.0f && s in 0.15f..0.75f

        val red = r > 170 && g < 95 && b < 95

        val yellowSkin = r > 100 && g > 60 && b < 80 &&
                r > g && g > b && (r - b) > 35

        return skin || red || yellowSkin
    }

    fun resetSticky() {
        lastX = -1f
        lastY = -1f
        lastSeenFrames = 0
    }
}
