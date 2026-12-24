package com.example.data.io

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class OcrEnhanceMode(val label: String) {
    /** Best for blue/black pen on ruled notebook paper with back-page bleed-through. */
    NOTEBOOK_CLEAN("Notebook Clean"),
    /** Softer contrast for pencil, faded ink, or clean white paper. */
    SOFT_CONTRAST("Soft Contrast"),
    /** Raw EXIF-corrected image with no thresholding. */
    ORIGINAL("Original")
}

/**
 * Free on-device document image preprocessor tailored for handwritten carpentry notebooks:
 * 1) Corrects EXIF rotation & scales to optimal OCR resolution (max 2000px).
 * 2) Normalizes uneven shadows/lighting using fast local background division.
 * 3) Suppresses faint ink bleed-through from the back of the page.
 * 4) Suppresses thin red margin lines & long horizontal ruled notebook lines
 *    while preserving vertical handwriting strokes that cross them.
 * 5) Adds a clean white margin around the page for better edge detection.
 */
object ImagePreprocessor {

    private const val MAX_DIMENSION = 2000
    private const val QUIET_PADDING_PX = 36

    fun loadExifCorrectedBitmap(context: Context, uri: Uri, maxDim: Int = MAX_DIMENSION): Bitmap {
        // Step 1: Decode bounds only
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        val origW = boundsOpts.outWidth.coerceAtLeast(1)
        val origH = boundsOpts.outHeight.coerceAtLeast(1)

        var sampleSize = 1
        while (max(origW / sampleSize, origH / sampleSize) > maxDim * 2) {
            sampleSize *= 2
        }

        // Step 2: Decode bitmap
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: error("Could not decode image")

        // Step 3: Read EXIF orientation
        val rotationDeg = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)

        // Step 4: Scale cleanly + apply EXIF rotation
        val maxSide = max(decoded.width, decoded.height)
        val scale = if (maxSide > maxDim) maxDim.toFloat() / maxSide.toFloat() else 1f
        if (rotationDeg == 0f && scale == 1f) return decoded

        val matrix = Matrix().apply {
            if (scale != 1f) postScale(scale, scale)
            if (rotationDeg != 0f) postRotate(rotationDeg)
        }
        val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (transformed != decoded) decoded.recycle()
        return transformed
    }

    fun preprocess(source: Bitmap, mode: OcrEnhanceMode): Bitmap {
        if (mode == OcrEnhanceMode.ORIGINAL) {
            return addQuietPadding(source, copyIfUnpadded = true)
        }

        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        // Convert to ink-friendly luminance (down-weighting red/pink margin lines slightly)
        val gray = IntArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            // Pink/red ruled margin lines have high R and low B/G; push them lighter.
            val redBias = r - max(g, b)
            val baseLum = (r * 30 + g * 50 + b * 20) / 100
            val inkLum = if (mode == OcrEnhanceMode.NOTEBOOK_CLEAN && redBias > 30) {
                min(255, baseLum + redBias * 2)
            } else {
                baseLum
            }
            gray[i] = inkLum.coerceIn(0, 255)
        }

        // Fast local background estimate via downsampled max-ish percentile grid + smooth interpolation
        val gridW = max(12, w / 28)
        val gridH = max(12, h / 28)
        val bgGrid = computeLocalBackgroundGrid(gray, w, h, gridW, gridH)

        // Normalize illumination & suppress faint back-page bleed-through
        val norm = IntArray(w * h)
        val whiteClipRatio = if (mode == OcrEnhanceMode.NOTEBOOK_CLEAN) 0.76f else 0.89f
        val blackClipRatio = if (mode == OcrEnhanceMode.NOTEBOOK_CLEAN) 0.50f else 0.35f
        val span = max(0.05f, whiteClipRatio - blackClipRatio)

        for (y in 0 until h) {
            val gy = (y.toFloat() / h * (gridH - 1)).coerceIn(0f, (gridH - 1).toFloat())
            val gy0 = gy.toInt()
            val gy1 = min(gridH - 1, gy0 + 1)
            val wy = gy - gy0

            val rowOff = y * w
            for (x in 0 until w) {
                val gx = (x.toFloat() / w * (gridW - 1)).coerceIn(0f, (gridW - 1).toFloat())
                val gx0 = gx.toInt()
                val gx1 = min(gridW - 1, gx0 + 1)
                val wx = gx - gx0

                val bgTop = bgGrid[gy0 * gridW + gx0] * (1f - wx) + bgGrid[gy0 * gridW + gx1] * wx
                val bgBot = bgGrid[gy1 * gridW + gx0] * (1f - wx) + bgGrid[gy1 * gridW + gx1] * wx
                val localBg = max(60f, bgTop * (1f - wy) + bgBot * wy)

                val ratio = gray[rowOff + x].toFloat() / localBg
                val outVal = when {
                    ratio >= whiteClipRatio -> 255
                    ratio <= blackClipRatio -> 0
                    else -> {
                        val t = (ratio - blackClipRatio) / span
                        // Slight S-curve to sharpen ink strokes while cleaning paper noise
                        val curved = t * t * (3f - 2f * t)
                        (curved * 255f).roundToInt().coerceIn(0, 255)
                    }
                }
                norm[rowOff + x] = outVal
            }
        }

        if (mode == OcrEnhanceMode.NOTEBOOK_CLEAN) {
            // Suppress continuous horizontal ruled notebook lines while protecting crossing vertical strokes
            suppressHorizontalRuledLines(norm, w, h)
            // Remove tiny isolated 1px speckles (noise from bleed-through / paper grain)
            removeTinySpeckles(norm, w, h)
        }

        // Pack back into ARGB bitmap
        for (i in norm.indices) {
            val v = norm[i]
            pixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }

        val outBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        val padded = addQuietPadding(outBitmap, copyIfUnpadded = false)
        if (padded != outBitmap) outBitmap.recycle()
        return padded
    }

    /**
     * Estimates the paper background brightness in each tile using the 82nd percentile
     * (bright paper, immune to dark ink strokes and shadows).
     */
    private fun computeLocalBackgroundGrid(
        gray: IntArray,
        w: Int,
        h: Int,
        gridW: Int,
        gridH: Int
    ): FloatArray {
        val grid = FloatArray(gridW * gridH)
        val hist = IntArray(256)
        val tileW = max(1, w / gridW)
        val tileH = max(1, h / gridH)

        for (gy in 0 until gridH) {
            val yStart = (gy * h) / gridH
            val yEnd = min(h, yStart + tileH)
            for (gx in 0 until gridW) {
                val xStart = (gx * w) / gridW
                val xEnd = min(w, xStart + tileW)
                hist.fill(0)
                var count = 0
                var y = yStart
                while (y < yEnd) {
                    val rowOff = y * w
                    var x = xStart
                    while (x < xEnd) {
                        hist[gray[rowOff + x]]++
                        count++
                        x += 2 // Subsample for speed
                    }
                    y += 2
                }
                if (count == 0) {
                    grid[gy * gridW + gx] = 220f
                } else {
                    val target = (count * 82) / 100
                    var acc = 0
                    var chosen = 220
                    for (v in 0..255) {
                        acc += hist[v]
                        if (acc >= target) {
                            chosen = v
                            break
                        }
                    }
                    grid[gy * gridW + gx] = chosen.toFloat()
                }
            }
        }
        return grid
    }

    /**
     * Detects thin continuous horizontal bands (notebook ruled lines) and erases pixels
     * that do NOT belong to taller vertical handwriting strokes crossing the line.
     */
    private fun suppressHorizontalRuledLines(norm: IntArray, w: Int, h: Int) {
        val darkThreshold = 175
        val rowDarkFraction = FloatArray(h)
        for (y in 0 until h) {
            val rowOff = y * w
            var darkCount = 0
            for (x in 0 until w) {
                if (norm[rowOff + x] < darkThreshold) darkCount++
            }
            rowDarkFraction[y] = darkCount.toFloat() / w.toFloat()
        }

        // Mark rows where a thin horizontal band spans >48% of the page width
        val isRuledRow = BooleanArray(h)
        for (y in 3 until h - 3) {
            if (rowDarkFraction[y] > 0.48f) {
                isRuledRow[y] = true
            }
        }

        // Expand gently by 1px vertically to clear anti-aliased line edges only when no stroke above/below
        val checkOffset = 3
        for (y in checkOffset until h - checkOffset) {
            if (!isRuledRow[y]) continue
            // If a thick band (more than 6 consecutive rows) is dark, it might be a dark banner/border — skip
            val thickCount = (max(0, y - 4)..min(h - 1, y + 4)).count { isRuledRow[it] }
            if (thickCount > 6) continue

            val rowOff = y * w
            val upOff = (y - checkOffset) * w
            val downOff = (y + checkOffset) * w
            for (x in 0 until w) {
                if (norm[rowOff + x] < 235) {
                    val strokeAbove = norm[upOff + x] < 165 || (y >= 2 && norm[(y - 2) * w + x] < 165)
                    val strokeBelow = norm[downOff + x] < 165 || (y + 2 < h && norm[(y + 2) * w + x] < 165)
                    // Keep pixel only if a vertical handwriting stroke actually crosses through this spot
                    if (!(strokeAbove && strokeBelow)) {
                        norm[rowOff + x] = 255
                    }
                }
            }
        }
    }

    /**
     * Clears tiny isolated dark speckles that have at most 1 dark 8-neighbor.
     */
    private fun removeTinySpeckles(norm: IntArray, w: Int, h: Int) {
        val copy = norm.copyOf()
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                if (copy[rowOff + x] >= 180) continue
                var darkNeighbors = 0
                for (dy in -1..1) {
                    val nOff = (y + dy) * w
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        if (copy[nOff + x + dx] < 190) darkNeighbors++
                    }
                }
                if (darkNeighbors <= 1) {
                    norm[rowOff + x] = 255
                }
            }
        }
    }

    private fun addQuietPadding(bitmap: Bitmap, copyIfUnpadded: Boolean): Bitmap {
        val padded = Bitmap.createBitmap(
            bitmap.width + QUIET_PADDING_PX * 2,
            bitmap.height + QUIET_PADDING_PX * 2,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(padded)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap, QUIET_PADDING_PX.toFloat(), QUIET_PADDING_PX.toFloat(), null)
        return padded
    }

    /**
     * Creates a lightweight JPEG-sized thumbnail preview bitmap for the OCR review screen.
     */
    fun createPreviewThumbnail(source: Bitmap, maxWidth: Int = 900): Bitmap {
        val ratio = source.width.toFloat() / max(1, source.height).toFloat()
        if (source.width <= maxWidth) return source.copy(Bitmap.Config.ARGB_8888, false)
        val newH = max(1, (maxWidth / ratio).roundToInt())
        return Bitmap.createScaledBitmap(source, maxWidth, newH, true)
    }

    fun diffIsMeaningful(a: Int, b: Int): Boolean = abs(a - b) > 10
}
