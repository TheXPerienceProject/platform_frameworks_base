/*
 * SPDX-FileCopyrightText: 2026 The XPerience Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.keyguard.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.tensorflow.lite.Interpreter

/** Subject mask produced by the model: [data] is [width] x [height], values 0..255. */
class SubjectMask(val width: Int, val height: Int, val data: IntArray)

/**
 * Salient-object segmentation with a bundled .tflite model (U2-Netp / similar).
 *
 * Put the model at packages/SystemUI/assets/depth_wallpaper/subject_seg.tflite.
 * Input/output layout is read from the model (NHWC or NCHW, any square-ish size), so you can swap
 * models without touching this file as long as: input = float32 RGB normalised with ImageNet
 * mean/std, and output[0] = saliency map (sigmoid or logits; it is min-max normalised here).
 *
 * Runs ONCE per wallpaper on a background dispatcher, result is cached by the controller.
 * Returns null on any failure so the caller can fall back to the heuristic extractor.
 */
object MlSubjectSegmenter {
    private const val TAG = "MlSubjectSegmenter"
    private const val MODEL_ASSET = "depth_wallpaper/subject_seg.tflite"

    /** Minimum peak probability for the model to be considered to have found a subject. */
    private const val MIN_CONFIDENCE = 0.5f

    private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val STD = floatArrayOf(0.229f, 0.224f, 0.225f)

    @Volatile private var interpreter: Interpreter? = null

    /** Only called from [segment], which is @Synchronized, so no extra locking here. */
    private fun getInterpreter(context: Context): Interpreter? {
        interpreter?.let { return it }
        return try {
            val bytes = context.assets.open(MODEL_ASSET).use { it.readBytes() }
            val model = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
            model.put(bytes)
            model.rewind()
            Interpreter(model, Interpreter.Options().setNumThreads(2)).also { interpreter = it }
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to load segmentation model", t)
            null
        }
    }

    /** Frees native memory; call if you want to drop the model after extraction. */
    @Synchronized
    fun release() {
        interpreter?.close()
        interpreter = null
    }

    @Synchronized
    fun segment(context: Context, source: Bitmap): SubjectMask? {
        val interp = getInterpreter(context) ?: return null
        return try {
            val inShape = interp.getInputTensor(0).shape() // [1,H,W,3] or [1,3,H,W]
            if (inShape.size != 4) return null
            val channelsFirst = inShape[1] == 3
            val h = if (channelsFirst) inShape[2] else inShape[1]
            val w = if (channelsFirst) inShape[3] else inShape[2]

            val bmp = Bitmap.createScaledBitmap(source, w, h, true)
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            if (bmp !== source) bmp.recycle()

            val input = ByteBuffer.allocateDirect(w * h * 3 * 4).order(ByteOrder.nativeOrder())
            val fb = input.asFloatBuffer()
            if (channelsFirst) {
                for (ch in 0 until 3) {
                    for (c in px) {
                        val v = when (ch) {
                            0 -> Color.red(c)
                            1 -> Color.green(c)
                            else -> Color.blue(c)
                        } / 255f
                        fb.put((v - MEAN[ch]) / STD[ch])
                    }
                }
            } else {
                for (c in px) {
                    fb.put((Color.red(c) / 255f - MEAN[0]) / STD[0])
                    fb.put((Color.green(c) / 255f - MEAN[1]) / STD[1])
                    fb.put((Color.blue(c) / 255f - MEAN[2]) / STD[2])
                }
            }
            input.rewind()

            val outShape = interp.getOutputTensor(0).shape()
            var outCount = 1
            for (d in outShape) outCount *= d
            if (outCount != w * h) {
                Log.w(TAG, "Unexpected output size ${outShape.contentToString()}")
                return null
            }
            val output = ByteBuffer.allocateDirect(outCount * 4).order(ByteOrder.nativeOrder())
            // Models like U2-Net have several outputs (d0..d6); we only need the first.
            interp.runForMultipleInputsOutputs(arrayOf<Any>(input), mapOf<Int, Any>(0 to output))
            output.rewind()
            val probs = FloatArray(outCount).also { output.asFloatBuffer().get(it) }

            var lo = Float.MAX_VALUE
            var hi = -Float.MAX_VALUE
            for (v in probs) {
                lo = min(lo, v)
                hi = max(hi, v)
            }
            // Output is expected to be a sigmoid probability in [0,1]. If it is outside that
            // range the model emits logits, so squash them first.
            if (lo < -0.001f || hi > 1.001f) {
                for (i in probs.indices) probs[i] = 1f / (1f + kotlin.math.exp(-probs[i]))
                lo = Float.MAX_VALUE
                hi = -Float.MAX_VALUE
                for (v in probs) {
                    lo = min(lo, v)
                    hi = max(hi, v)
                }
            }
            // No pixel the model is reasonably sure about => no subject. (Do NOT min-max stretch
            // a map whose max is e.g. 0.04: that would invent a subject out of pure background.)
            // Return an empty mask (not null): null means "model unavailable/failed", which makes
            // the caller fall back to the heuristic; an empty mask means "ran, found nothing".
            if (hi < MIN_CONFIDENCE) return SubjectMask(w, h, IntArray(outCount))
            val range = max(hi - lo, 1e-6f)
            SubjectMask(
                w,
                h,
                IntArray(outCount) { i -> (((probs[i] - lo) / range) * 255f).roundToInt().coerceIn(0, 255) },
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Segmentation failed", t)
            null
        }
    }
}
