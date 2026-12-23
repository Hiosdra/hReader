package com.hiosdra.hreader.adapter.persistence

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import com.hiosdra.hreader.core.application.port.out.PLATED_IMAGE_SUFFIX
import java.io.File

internal const val IMAGE_PLATE_COLOR = 0xFFF4F1EA.toInt()

private const val SAMPLE_SIZE = 192
private const val MAX_PLATED_PIXELS = 12_000_000L
private const val MIN_TRANSPARENT_SHARE = 0.05
private const val MIN_DARK_SHARE = 0.3
private const val VISIBLE_ALPHA = 128
private const val TRANSPARENT_ALPHA = 32
private const val DARK_LUMINANCE = 0.12f
private const val WEBP_FLAGS_OFFSET = 20
private const val WEBP_ANIMATION_FLAG = 0x02

internal fun plateDarkTransparentImage(file: File, mimeType: String): Boolean {
    if (mimeType !in setOf("image/png", "image/webp") || file.isAnimatedWebp(mimeType)) return false
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val pixels = bounds.outWidth.toLong() * bounds.outHeight
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || pixels > MAX_PLATED_PIXELS) return false
    val sample = BitmapFactory.decodeFile(
        file.path,
        BitmapFactory.Options().apply {
            inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / SAMPLE_SIZE).coerceAtLeast(1)
        }
    ) ?: return false
    if (!sample.needsPlate()) return false
    val source = BitmapFactory.decodeFile(file.path) ?: return false
    return source.onPlate().writePng(file)
}

internal fun Bitmap.needsPlate(): Boolean {
    if (!hasAlpha()) return false
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    val transparent = pixels.count { Color.alpha(it) < TRANSPARENT_ALPHA }
    if (transparent < pixels.size * MIN_TRANSPARENT_SHARE) return false
    val visible = pixels.filter { Color.alpha(it) >= VISIBLE_ALPHA }
    if (visible.isEmpty()) return false
    return visible.count { Color.luminance(it) < DARK_LUMINANCE } >= visible.size * MIN_DARK_SHARE
}

internal fun Bitmap.onPlate(): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
    Canvas(it).apply {
        drawColor(IMAGE_PLATE_COLOR)
        drawBitmap(this@onPlate, 0f, 0f, null)
    }
}

internal fun Bitmap.writePng(file: File): Boolean =
    file.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }

private fun File.isAnimatedWebp(mimeType: String): Boolean {
    if (mimeType != "image/webp") return false
    val header = ByteArray(WEBP_FLAGS_OFFSET + 1)
    val read = inputStream().use { it.read(header) }
    return read == header.size && String(header, 12, 4, Charsets.US_ASCII) == "VP8X" &&
        header[WEBP_FLAGS_OFFSET].toInt() and WEBP_ANIMATION_FLAG != 0
}
