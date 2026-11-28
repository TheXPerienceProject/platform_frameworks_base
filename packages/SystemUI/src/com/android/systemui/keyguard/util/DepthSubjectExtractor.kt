/*
 * SPDX-FileCopyrightText: 2026 The XPerience Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.keyguard.util

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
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
 * - Otherwise runs a fast border-seeded geodesic saliency flood on a 220px mask, then
 *   upsamples the mask to full resolution with a joint-bilateral filter guided by the
 *   full-resolution image, so the matte edge snaps to real image edges instead of showing the
 *   220px grid (stair-steps / halos).
 *
 * Limitation: this is a color/edge heuristic, not a learned matte. It cannot match iOS on
 * low-contrast subjects (white shirt on white wall, hair, etc.). See notes in the PR/chat about
 * plugging a TFLite segmenter behind this same function.
 */
object DepthSubjectExtractor {

    private const val WORK_WIDTH = 220
    private const val BORDER_SAMPLE_CLUSTERS = 6

    // Joint-bilateral upsampling. Spatial sigma is in low-res pixels, range sigma in the same
    // (luma + chroma, L1) units used by the flood.
    private const val JBU_SPATIAL_SIGMA = 0.75f
    private const val JBU_RANGE_SIGMA = 0.08f

    fun extractForegroundCutout(source: Bitmap, maxOutWidth: Int = 1080): Bitmap? {
        if (source.width < 32 || source.height < 32 || source.isRecycled) return null

        val targetW = min(source.width, maxOutWidth).coerceAtLeast(120)
        val scale = targetW.toFloat() / source.width.toFloat()
        val targetH = (source.height * scale).roundToInt().coerceAtLeast(120)

        // Parenthesised so the elvis clearly applies to the whole if/else (copy() can return null).
        val scaled = (if (source.width != targetW || source.height != targetH) {
            Bitmap.createScaledBitmap(source, targetW, targetH, true)
        } else {
            source.copy(Bitmap.Config.ARGB_8888, false)
        }) ?: return null
        val argb = if (scaled.config != Bitmap.Config.ARGB_8888) {
            scaled.copy(Bitmap.Config.ARGB_8888, false).also { scaled.recycle() } ?: return null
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
        if (small !== argb) small.recycle()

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
        val floodThreshold = (avgBorderNoise * 1.75f + 0.11f).coerceIn(0.13f, 0.30f)

        // Geodesic BFS flood from top and upper-side borders
        val isBg = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        val centerMinX = (w * 0.22f).roundToInt()
        val centerMaxX = (w * 0.78f).roundToInt()
        val torsoStartY = (h * 0.36f).roundToInt()

        fun enqueueIfSeedBg(x: Int, y: Int) {
            val idx = y * w + x
            if (isBg[idx]) return
            val cyPenalty =
                if (y > torsoStartY && x in centerMinX..centerMaxX) 0.10f else 0f
            val cost = bgDist[idx] + edge[idx] * 0.70f + cyPenalty
            if (cost <= floodThreshold) {
                isBg[idx] = true
                queue[tail++] = idx
            }
        }

        for (x in 0 until w) {
            enqueueIfSeedBg(x, 0)
            enqueueIfSeedBg(x, 1)
        }
        val sideSeedMaxY = (h * 0.54f).roundToInt()
        val lowSideThresholdY = (h * 0.25f).roundToInt()
        for (y in 0 until sideSeedMaxY) {
            if (y < lowSideThresholdY || (edge[y * w] < 0.05f && bgDist[y * w] < floodThreshold)) {
                enqueueIfSeedBg(0, y)
            }
            val rightIdx = y * w + (w - 1)
            if (y < lowSideThresholdY || (edge[rightIdx] < 0.05f && bgDist[rightIdx] < floodThreshold)) {
                enqueueIfSeedBg(w - 1, y)
            }
        }

        val skyGradientMaxY = (h * 0.48f).roundToInt()
        fun tryFlood(nx: Int, ny: Int, prevL: Float, prevRg: Float, prevBy: Float) {
            val nIdx = ny * w + nx
            if (isBg[nIdx]) return
            val stepColorJump =
                abs(luma[nIdx] - prevL) + abs(rg[nIdx] - prevRg) + abs(by[nIdx] - prevBy)
            // Allow smooth vertical gradient skies (e.g. sunset / twilight bands) to flood
            // cleanly when pixel-to-pixel color step and edge gradient are nearly flat.
            val isSmoothSkyStep =
                ny < skyGradientMaxY &&
                    edge[nIdx] < 0.042f &&
                    stepColorJump < 0.028f &&
                    bgDist[nIdx] < 0.52f
            if (isSmoothSkyStep) {
                isBg[nIdx] = true
                queue[tail++] = nIdx
                return
            }
            val torsoPenalty =
                if (ny > torsoStartY && nx in centerMinX..centerMaxX) 0.08f else 0f
            val cost =
                bgDist[nIdx] * 0.78f + edge[nIdx] * 0.70f + stepColorJump * 0.75f + torsoPenalty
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

        // Remove tiny stray specks first so they cannot bridge during morphological closing,
        // close narrow interior subject gaps (radius 2), then prune disconnected splinters.
        pruneSmallForegroundComponents(w, h, isBg, minArea = max(16, (w * h) / 220), relativeRatio = 0f)
        closeForegroundGaps(w, h, isBg, radius = 2)
        pruneSmallForegroundComponents(w, h, isBg, minArea = max(24, (w * h) / 60), relativeRatio = 0.18f)

        // Convert to soft alpha mask (0..255) + 1 morphological majority smooth pass
        val alphaMask = IntArray(w * h)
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
                alphaMask[idx] = when {
                    isBg[idx] && fgRatio < 0.55f -> 0
                    fgRatio <= 0.25f -> 0
                    fgRatio >= 0.78f -> 255
                    else -> ((fgRatio - 0.25f) / 0.53f * 255f).roundToInt().coerceIn(0, 255)
                }
            }
        }

        if (!hasReadableClockSpace(w, h) { alphaMask[it] > 128 }) {
            argb.recycle()
            return null
        }

        // Upsample the 220px mask to full resolution with an image-guided (joint bilateral)
        // filter. Plain bilinear upscaling of a ~5x smaller mask is what produced the blocky,
        // stair-stepped outline and the wide soft halo around the subject.
        val outPixels = IntArray(targetW * targetH)
        argb.getPixels(outPixels, 0, targetW, 0, 0, targetW, targetH)
        val fullMask = upsampleMaskGuided(
            lowMask = alphaMask,
            lowW = w,
            lowH = h,
            lowLuma = luma,
            lowRg = rg,
            lowBy = by,
            fullPixels = outPixels,
            outW = targetW,
            outH = targetH,
        )

        for (i in outPixels.indices) {
            outPixels[i] = (fullMask[i] shl 24) or (outPixels[i] and 0x00FFFFFF)
        }

        val result = Bitmap.createBitmap(outPixels, targetW, targetH, Bitmap.Config.ARGB_8888)
        argb.recycle()
        return result
    }

    /**
     * Builds the cutout from an externally computed (ML) subject mask instead of the heuristic.
     *
     * [mask] is [maskW] x [maskH] values 0..255 covering the WHOLE source image (the model input
     * is the source squashed to that size, so no aspect correction is needed). The mask is
     * upsampled with the same image-guided filter, so edges snap to the real image.
     * Returns null if the mask looks unusable (no subject / subject covers everything).
     */
    fun cutoutFromMask(
        source: Bitmap,
        maxOutWidth: Int,
        mask: IntArray,
        maskW: Int,
        maskH: Int,
    ): Bitmap? {
        if (source.width < 32 || source.height < 32 || source.isRecycled) return null
        if (mask.size != maskW * maskH) return null

        // Keep depth disabled when the subject obscures the clock itself (e.g. close-up torso
        // portraits that fill the clock band) so the time stays legible.
        if (!hasReadableClockSpace(maskW, maskH) { mask[it] > 128 }) return null

        val targetW = min(source.width, maxOutWidth).coerceAtLeast(120)
        val s = targetW.toFloat() / source.width.toFloat()
        val targetH = (source.height * s).roundToInt().coerceAtLeast(120)
        val scaled = (if (source.width != targetW || source.height != targetH) {
            Bitmap.createScaledBitmap(source, targetW, targetH, true)
        } else {
            source.copy(Bitmap.Config.ARGB_8888, false)
        }) ?: return null
        val argb = if (scaled.config != Bitmap.Config.ARGB_8888) {
            scaled.copy(Bitmap.Config.ARGB_8888, false).also { scaled.recycle() } ?: return null
        } else {
            scaled
        }

        val small = Bitmap.createScaledBitmap(argb, maskW, maskH, true)
        val smallPx = IntArray(maskW * maskH)
        small.getPixels(smallPx, 0, maskW, 0, 0, maskW, maskH)
        if (small !== argb) small.recycle()
        val lowLuma = FloatArray(maskW * maskH)
        val lowRg = FloatArray(maskW * maskH)
        val lowBy = FloatArray(maskW * maskH)
        for (i in smallPx.indices) {
            val c = smallPx[i]
            val r = Color.red(c) / 255f
            val g = Color.green(c) / 255f
            val b = Color.blue(c) / 255f
            lowLuma[i] = 0.299f * r + 0.587f * g + 0.114f * b
            lowRg[i] = (r - g) * 1.35f
            lowBy[i] = (0.5f * (r + g) - b) * 1.35f
        }

        val outPixels = IntArray(targetW * targetH)
        argb.getPixels(outPixels, 0, targetW, 0, 0, targetW, targetH)
        val full = upsampleMaskGuided(
            lowMask = mask,
            lowW = maskW,
            lowH = maskH,
            lowLuma = lowLuma,
            lowRg = lowRg,
            lowBy = lowBy,
            fullPixels = outPixels,
            outW = targetW,
            outH = targetH,
        )
        for (i in outPixels.indices) {
            outPixels[i] = (full[i] shl 24) or (outPixels[i] and 0x00FFFFFF)
        }
        val result = Bitmap.createBitmap(outPixels, targetW, targetH, Bitmap.Config.ARGB_8888)
        argb.recycle()
        return result
    }

    /**
     * Joint bilateral upsampling of [lowMask] (0..255) to [outW] x [outH].
     *
     * Each output pixel averages a 4x4 neighbourhood of low-res mask samples, weighting each by
     * spatial distance AND by how similar the low-res sample's color is to the full-res pixel's
     * color. Result: the mask boundary snaps to the real color edge. Pixels whose whole
     * neighbourhood is uniformly 0 or 255 take a fast path.
     * A final smoothstep tightens the feather to ~1-2 px.
     */
    private inline fun hasReadableClockSpace(
        w: Int,
        h: Int,
        isForeground: (idx: Int) -> Boolean,
    ): Boolean {
        val halfH = h / 2
        val clockY0 = (h * 0.39f).roundToInt()
        val clockY1 = (h * 0.59f).roundToInt()
        val clockTopY1 = (h * 0.48f).roundToInt()
        val clockX0 = (w * 0.22f).roundToInt()
        val clockX1 = (w * 0.78f).roundToInt()

        var fgTotal = 0
        var topHalfFg = 0
        var clockFg = 0
        var clockTotal = 0
        var clockTopFg = 0
        var clockTopTotal = 0

        for (y in 0 until h) {
            val row = y * w
            val inClockY = y in clockY0..clockY1
            val inClockTopY = y in clockY0..clockTopY1
            for (x in 0 until w) {
                val on = isForeground(row + x)
                val inClockX = x in clockX0..clockX1
                if (inClockY && inClockX) {
                    clockTotal++
                    if (on) clockFg++
                    if (inClockTopY) {
                        clockTopTotal++
                        if (on) clockTopFg++
                    }
                }
                if (on) {
                    fgTotal++
                    if (y < halfH) topHalfFg++
                }
            }
        }

        val totalFrac = fgTotal.toFloat() / (w * h).coerceAtLeast(1)
        val topHalfFrac = topHalfFg.toFloat() / max(1, halfH * w)
        val clockFrac = clockFg.toFloat() / max(1, clockTotal)
        val clockTopFrac = clockTopFg.toFloat() / max(1, clockTopTotal)
        return totalFrac in 0.03f..0.78f &&
            topHalfFrac <= 0.82f &&
            clockFrac <= 0.60f &&
            clockTopFrac <= 0.52f
    }

    private fun upsampleMaskGuided(
        lowMask: IntArray,
        lowW: Int,
        lowH: Int,
        lowLuma: FloatArray,
        lowRg: FloatArray,
        lowBy: FloatArray,
        fullPixels: IntArray,
        outW: Int,
        outH: Int,
    ): IntArray {
        val out = IntArray(outW * outH)
        val sx = lowW.toFloat() / outW
        val sy = lowH.toFloat() / outH
        val invSpatial = 1f / (2f * JBU_SPATIAL_SIGMA * JBU_SPATIAL_SIGMA)
        val invRange = 1f / (JBU_RANGE_SIGMA * JBU_RANGE_SIGMA)

        for (y in 0 until outH) {
            val ly = (y + 0.5f) * sy - 0.5f
            val y0 = floor(ly).toInt()
            for (x in 0 until outW) {
                val lx = (x + 0.5f) * sx - 0.5f
                val x0 = floor(lx).toInt()

                // Fast path: whole 4x4 low-res neighbourhood is solidly background (<= 4) or
                // solidly foreground (>= 251). A tolerance (not exact 0/255) matters for ML masks,
                // whose interior is e.g. 253..255 and would otherwise always take the slow path.
                var mn = 255
                var mx = 0
                for (j in -1..2) {
                    val row = (y0 + j).coerceIn(0, lowH - 1) * lowW
                    for (i in -1..2) {
                        val v = lowMask[row + (x0 + i).coerceIn(0, lowW - 1)]
                        if (v < mn) mn = v
                        if (v > mx) mx = v
                    }
                }
                if (mx <= 4) {
                    out[y * outW + x] = 0
                    continue
                }
                if (mn >= 251) {
                    out[y * outW + x] = 255
                    continue
                }

                val c = fullPixels[y * outW + x]
                val r = ((c shr 16) and 0xFF) / 255f
                val g = ((c shr 8) and 0xFF) / 255f
                val b = (c and 0xFF) / 255f
                val fl = 0.299f * r + 0.587f * g + 0.114f * b
                val frg = (r - g) * 1.35f
                val fby = (0.5f * (r + g) - b) * 1.35f

                var sum = 0f
                var wsum = 0f
                for (jj in -1..2) {
                    val yy = (y0 + jj).coerceIn(0, lowH - 1)
                    val dy = (y0 + jj) - ly
                    for (ii in -1..2) {
                        val xx = (x0 + ii).coerceIn(0, lowW - 1)
                        val dx = (x0 + ii) - lx
                        val idx = yy * lowW + xx
                        val d = abs(lowLuma[idx] - fl) +
                            abs(lowRg[idx] - frg) +
                            abs(lowBy[idx] - fby)
                        val wgt = exp(-(dx * dx + dy * dy) * invSpatial) / (1f + d * d * invRange)
                        sum += wgt * lowMask[idx]
                        wsum += wgt
                    }
                }
                val a = if (wsum > 0f) sum / wsum / 255f else 0f
                // Tighten the transition so the edge is crisp instead of a wide soft halo.
                val t = ((a - 0.35f) / 0.30f).coerceIn(0f, 1f)
                out[y * outW + x] = (t * t * (3f - 2f * t) * 255f + 0.5f).toInt().coerceIn(0, 255)
            }
        }
        return out
    }

    private fun pruneSmallForegroundComponents(
        w: Int,
        h: Int,
        isBg: BooleanArray,
        minArea: Int,
        relativeRatio: Float,
    ) {
        val n = w * h
        val labels = IntArray(n)
        val bfs = IntArray(n)
        val areas = ArrayList<Int>(32)

        for (start in 0 until n) {
            if (isBg[start] || labels[start] != 0) continue
            val lbl = areas.size + 1
            var head = 0
            var tail = 0
            labels[start] = lbl
            bfs[tail++] = start

            while (head < tail) {
                val curr = bfs[head++]
                val cx = curr % w
                val cy = curr / w

                if (cx > 0) {
                    val left = curr - 1
                    if (!isBg[left] && labels[left] == 0) {
                        labels[left] = lbl
                        bfs[tail++] = left
                    }
                }
                if (cx + 1 < w) {
                    val right = curr + 1
                    if (!isBg[right] && labels[right] == 0) {
                        labels[right] = lbl
                        bfs[tail++] = right
                    }
                }
                if (cy > 0) {
                    val up = curr - w
                    if (!isBg[up] && labels[up] == 0) {
                        labels[up] = lbl
                        bfs[tail++] = up
                    }
                }
                if (cy + 1 < h) {
                    val down = curr + w
                    if (!isBg[down] && labels[down] == 0) {
                        labels[down] = lbl
                        bfs[tail++] = down
                    }
                }
            }
            areas.add(tail)
        }

        if (areas.isEmpty()) return
        var maxArea = 0
        for (a in areas) {
            if (a > maxArea) maxArea = a
        }
        val cutoff = max(minArea, (maxArea * relativeRatio).roundToInt())
        for (i in 0 until n) {
            val lbl = labels[i]
            if (lbl > 0 && areas[lbl - 1] < cutoff) {
                isBg[i] = true
            }
        }
    }

    private fun closeForegroundGaps(w: Int, h: Int, isBg: BooleanArray, radius: Int) {
        val n = w * h
        val tempA = BooleanArray(n)
        val tempB = BooleanArray(n)

        // Separable 2D dilation of foreground (!isBg)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var anyFg = false
                val startX = max(0, x - radius)
                val endX = min(w - 1, x + radius)
                for (nx in startX..endX) {
                    if (!isBg[row + nx]) {
                        anyFg = true
                        break
                    }
                }
                tempA[row + x] = anyFg
            }
        }
        for (y in 0 until h) {
            val startY = max(0, y - radius)
            val endY = min(h - 1, y + radius)
            val row = y * w
            for (x in 0 until w) {
                var anyFg = false
                for (ny in startY..endY) {
                    if (tempA[ny * w + x]) {
                        anyFg = true
                        break
                    }
                }
                tempB[row + x] = anyFg
            }
        }

        // Separable 2D erosion back to original contour size, preserving screen borders
        for (y in 0 until h) {
            val startY = max(0, y - radius)
            val endY = min(h - 1, y + radius)
            val row = y * w
            for (x in 0 until w) {
                var allFg = true
                for (ny in startY..endY) {
                    if (!tempB[ny * w + x]) {
                        allFg = false
                        break
                    }
                }
                tempA[row + x] = allFg
            }
        }
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var allFg = true
                val startX = max(0, x - radius)
                val endX = min(w - 1, x + radius)
                for (nx in startX..endX) {
                    if (!tempA[row + nx]) {
                        allFg = false
                        break
                    }
                }
                isBg[row + x] = !allFg
            }
        }
    }

    fun hasMeaningfulTransparency(bmp: Bitmap): Boolean {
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
