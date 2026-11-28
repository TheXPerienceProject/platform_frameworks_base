/*
 * SPDX-FileCopyrightText: 2026 The XPerience Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.keyguard.util

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Lightweight, zero-dependency subject cutout extractor for Depth Wallpaper.
 *
 * Tuned for mid/low-tier SoCs (e.g. SM8350):
 * - If [source] already carries an alpha mask (e.g. user-supplied transparent PNG),
 *   it returns a trimmed hardware-safe scaled copy untouched.
 * - Otherwise runs a fast single-shot (~40ms) border-seeded geodesic saliency flood
 *   on a 220px mask and applies a bilinear anti-aliased edge feather into ARGB_8888.
 */
object DepthSubjectExtractor {

    private const val WORK_WIDTH = 220
    private const val BORDER_SAMPLE_CLUSTERS = 6

    fun extractForegroundCutout(source: Bitmap, maxOutWidth: Int = 1080): Bitmap? {
        if (source.width < 32 || source.height < 32 || source.isRecycled) return null

        val targetW = min(source.width, maxOutWidth).coerceAtLeast(120)
        val scale = targetW.toFloat() / source.width.toFloat()
        val targetH = (source.height * scale).roundToInt().coerceAtLeast(120)

        val scaled = if (source.width != targetW || source.height != targetH) {
            Bitmap.createScaledBitmap(source, targetW, targetH, true)
        } else {
            source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val argb = if (scaled.config != Bitmap.Config.ARGB_8888) {
            scaled.copy(Bitmap.Config.ARGB_8888, false).also { scaled.recycle() }
        } else {
            scaled
        }

        if (hasMeaningfulTransparency(argb)) {
            return argb
        }

        val w = min(WORK_WIDTH, argb.width).coerceAtLeast(64)
        val h = ((argb.height.toFloat() / argb.width) * w).roundToInt().coerceAtLeast(64)
        val small = Bitmap.createScaledBitmap(argb, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        small.recycle()

        val luma = FloatArray(w * h)
        val rg = FloatArray(w * h)
        val by = FloatArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = Color.red(c) / 255f
            val g = Color.green(c) / 255f
            val b = Color.blue(c) / 255f
            luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
            rg[i] = (r - g) * 1.35f
            by[i] = (0.5f * (r + g) - b) * 1.35f
        }

        // Sobel gradient magnitude for edge barriers
        val edge = FloatArray(w * h)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val gx = abs(luma[row + x + 1] - luma[row + x - 1]) +
                    0.5f * abs(rg[row + x + 1] - rg[row + x - 1]) +
                    0.5f * abs(by[row + x + 1] - by[row + x - 1])
                val gy = abs(luma[(y + 1) * w + x] - luma[(y - 1) * w + x]) +
                    0.5f * abs(rg[(y + 1) * w + x] - rg[(y - 1) * w + x]) +
                    0.5f * abs(by[(y + 1) * w + x] - by[(y - 1) * w + x])
                edge[row + x] = min(1f, sqrt(gx * gx + gy * gy))
            }
        }

        // Collect border palette clusters from top 14% and outer 8% sides
        val clusters = collectBorderClusters(w, h, luma, rg, by)
        val bgDist = FloatArray(w * h)
        var borderMean = 0f
        var borderCount = 0
        val topRows = max(4, (h * 0.14f).roundToInt())
        val sideCols = max(3, (w * 0.08f).roundToInt())

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val idx = row + x
                val d = minClusterDist(luma[idx], rg[idx], by[idx], clusters)
                bgDist[idx] = d
                if (y < topRows || x < sideCols || x >= w - sideCols) {
                    borderMean += d
                    borderCount++
                }
            }
        }
        val avgBorderNoise = if (borderCount > 0) borderMean / borderCount else 0.08f
        val floodThreshold = (avgBorderNoise * 2.35f + 0.14f).coerceIn(0.16f, 0.44f)

        // Geodesic BFS flood from top and upper-side borders
        val isBg = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0

        fun enqueueIfSeedBg(x: Int, y: Int) {
            val idx = y * w + x
            if (isBg[idx]) return
            val cyPenalty =
                if (y > h * 0.42f && x in (w * 0.18f).toInt()..(w * 0.82f).toInt()) 0.08f else 0f
            val cost = bgDist[idx] + edge[idx] * 0.65f + cyPenalty
            if (cost <= floodThreshold) {
                isBg[idx] = true
                queue[tail++] = idx
            }
        }

        for (x in 0 until w) {
            enqueueIfSeedBg(x, 0)
            enqueueIfSeedBg(x, 1)
        }
        val sideSeedMaxY = (h * 0.72f).roundToInt()
        for (y in 0 until sideSeedMaxY) {
            enqueueIfSeedBg(0, y)
            enqueueIfSeedBg(w - 1, y)
        }

        fun tryFlood(nx: Int, ny: Int, prevL: Float, prevRg: Float, prevBy: Float) {
            val nIdx = ny * w + nx
            if (isBg[nIdx]) return
            val stepColorJump =
                abs(luma[nIdx] - prevL) + abs(rg[nIdx] - prevRg) + abs(by[nIdx] - prevBy)
            val cost = bgDist[nIdx] * 0.78f + edge[nIdx] * 0.55f + stepColorJump * 0.65f
            if (cost <= floodThreshold) {
                isBg[nIdx] = true
                queue[tail++] = nIdx
            }
        }

        while (head < tail) {
            val curr = queue[head++]
            val cx = curr % w
            val cy = curr / w
            val prevL = luma[curr]
            val prevRg = rg[curr]
            val prevBy = by[curr]

            if (cx > 0) tryFlood(cx - 1, cy, prevL, prevRg, prevBy)
            if (cx + 1 < w) tryFlood(cx + 1, cy, prevL, prevRg, prevBy)
            if (cy > 0) tryFlood(cx, cy - 1, prevL, prevRg, prevBy)
            if (cy + 1 < h) tryFlood(cx, cy + 1, prevL, prevRg, prevBy)
        }

        // Convert to soft alpha mask (0..255) + 1 morphological majority smooth pass
        val alphaMask = IntArray(w * h)
        var fgTotal = 0
        var topHalfFg = 0
        val halfH = h / 2
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val idx = row + x
                var bgVotes = 0
                var count = 0
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny !in 0 until h) continue
                    for (dx in -1..1) {
                        val nx = x + dx
                        if (nx !in 0 until w) continue
                        count++
                        if (isBg[ny * w + nx]) bgVotes++
                    }
                }
                val fgRatio = 1f - (bgVotes.toFloat() / count.toFloat())
                val a = when {
                    isBg[idx] && fgRatio < 0.55f -> 0
                    fgRatio <= 0.25f -> 0
                    fgRatio >= 0.78f -> 255
                    else -> ((fgRatio - 0.25f) / 0.53f * 255f).roundToInt().coerceIn(0, 255)
                }
                alphaMask[idx] = a
                if (a > 128) {
                    fgTotal++
                    if (y < halfH) topHalfFg++
                }
            }
        }

        val totalFraction = fgTotal.toFloat() / (w * h).toFloat()
        val topFraction = topHalfFg.toFloat() / max(1, halfH * w).toFloat()
        if (totalFraction < 0.03f || topFraction > 0.85f) {
            argb.recycle()
            return null
        }

        // Upscale mask with bilinear filtering onto full-resolution ARGB_8888 cutout
        val maskBytes = IntArray(w * h) { i -> (alphaMask[i] shl 24) }
        val tempAlpha = Bitmap.createBitmap(maskBytes, w, h, Bitmap.Config.ARGB_8888)
        val scaledMask = Bitmap.createScaledBitmap(tempAlpha, targetW, targetH, true)
        tempAlpha.recycle()

        val outPixels = IntArray(targetW * targetH)
        val maskPixels = IntArray(targetW * targetH)
        argb.getPixels(outPixels, 0, targetW, 0, 0, targetW, targetH)
        scaledMask.getPixels(maskPixels, 0, targetW, 0, 0, targetW, targetH)
        scaledMask.recycle()

        for (i in outPixels.indices) {
            val a = (maskPixels[i] ushr 24) and 0xFF
            outPixels[i] = (a shl 24) or (outPixels[i] and 0x00FFFFFF)
        }

        val result = Bitmap.createBitmap(outPixels, targetW, targetH, Bitmap.Config.ARGB_8888)
        argb.recycle()
        return result
    }

    private fun hasMeaningfulTransparency(bmp: Bitmap): Boolean {
        if (!bmp.hasAlpha()) return false
        val stepX = max(1, bmp.width / 16)
        val stepY = max(1, bmp.height / 16)
        var transparentCount = 0
        var totalSamples = 0
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                totalSamples++
                if (Color.alpha(bmp.getPixel(x, y)) < 200) {
                    transparentCount++
                }
                x += stepX
            }
            y += stepY
        }
        return transparentCount > max(4, totalSamples / 20)
    }

    private fun collectBorderClusters(
        w: Int,
        h: Int,
        luma: FloatArray,
        rg: FloatArray,
        by: FloatArray,
    ): Array<FloatArray> {
        val topRows = max(3, (h * 0.12f).roundToInt())
        val samples = ArrayList<FloatArray>(BORDER_SAMPLE_CLUSTERS)
        for (y in 0 until topRows step 2) {
            for (x in 0 until w step max(4, w / 16)) {
                addDistinctCluster(luma[y * w + x], rg[y * w + x], by[y * w + x], samples)
                if (samples.size >= BORDER_SAMPLE_CLUSTERS) break
            }
            if (samples.size >= BORDER_SAMPLE_CLUSTERS) break
        }
        if (samples.size < BORDER_SAMPLE_CLUSTERS) {
            for (y in 0 until (h * 0.6f).roundToInt() step max(4, h / 16)) {
                addDistinctCluster(luma[y * w], rg[y * w], by[y * w], samples)
                addDistinctCluster(
                    luma[y * w + (w - 1)],
                    rg[y * w + (w - 1)],
                    by[y * w + (w - 1)],
                    samples,
                )
                if (samples.size >= BORDER_SAMPLE_CLUSTERS) break
            }
        }
        return samples.toTypedArray()
    }

    private fun addDistinctCluster(
        l: Float,
        rgVal: Float,
        byVal: Float,
        clusters: MutableList<FloatArray>,
    ) {
        for (c in clusters) {
            val d = abs(c[0] - l) + abs(c[1] - rgVal) + abs(c[2] - byVal)
            if (d < 0.12f) return
        }
        clusters.add(floatArrayOf(l, rgVal, byVal))
    }

    private fun minClusterDist(
        l: Float,
        rgVal: Float,
        byVal: Float,
        clusters: Array<FloatArray>,
    ): Float {
        var best = Float.MAX_VALUE
        for (c in clusters) {
            val d = sqrt(
                (c[0] - l) * (c[0] - l) +
                    (c[1] - rgVal) * (c[1] - rgVal) +
                    (c[2] - byVal) * (c[2] - byVal)
            )
            if (d < best) best = d
        }
        return best
    }
}
