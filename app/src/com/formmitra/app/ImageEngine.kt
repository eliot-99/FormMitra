package com.formmitra.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

data class MakeOptions(
    val brightness: Float = 0f,      // -100..100
    val contrast: Float = 0f,        // -100..100
    val whitenBackground: Boolean = false,
    val cleanSignature: Boolean = false,
    val threshold: Int = 170,        // 80..240
    val png: Boolean = false
)

data class MadeFile(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    val quality: Int,
    val paddedBytes: Int,
    val png: Boolean
) {
    val sizeKb: Double get() = bytes.size / 1024.0
}

object ImageEngine {

    /** Full pipeline: adjust -> exact resize -> encode inside exact KB window. */
    fun make(source: Bitmap, preset: Preset, opt: MakeOptions): MadeFile {
        var bmp = adjust(source, opt)
        if (bmp.width != preset.width || bmp.height != preset.height) {
            bmp = Bitmap.createScaledBitmap(bmp, preset.width, preset.height, true)
        }
        return if (opt.png) encodePng(bmp, preset) else encodeJpeg(bmp, preset)
    }

    fun adjust(src: Bitmap, opt: MakeOptions): Bitmap {
        var bmp = src
        if (opt.cleanSignature) bmp = thresholdClean(bmp, opt.threshold)
        else if (opt.whitenBackground) bmp = whiten(bmp)
        if (opt.brightness != 0f || opt.contrast != 0f) {
            val c = 1f + opt.contrast / 100f
            val t = opt.brightness * 1.2f + (1f - c) * 128f
            val cm = ColorMatrix(floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f))
            val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            paint.colorFilter = ColorMatrixColorFilter(cm)
            canvas.drawColor(0xFFFFFFFF.toInt())
            canvas.drawBitmap(bmp, 0f, 0f, paint)
            bmp = out
        }
        return bmp
    }

    /** Signature clean: near-white paper -> pure white, ink stays dark (soft threshold). */
    fun thresholdClean(src: Bitmap, threshold: Int): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val soft = 40
        for (i in px.indices) {
            val p = px[i]
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            val lum = (r * 299 + g * 587 + b * 114) / 1000
            val v = when {
                lum >= threshold -> 255
                lum <= threshold - soft -> (lum * 255 / maxOf(1, threshold - soft)).coerceIn(0, 255)
                else -> {
                    val f = (lum - (threshold - soft)).toFloat() / soft
                    (200 + f * 55).toInt().coerceIn(0, 255)
                }
            }
            px[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    /** Whiten light background areas while keeping the subject. */
    fun whiten(src: Bitmap): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val p = px[i]
            var r = (p shr 16) and 0xFF; var g = (p shr 8) and 0xFF; var b = p and 0xFF
            val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
            // light + low saturation => background-ish
            if (mn > 165 && mx - mn < 42) {
                val f = ((mn - 165).toFloat() / 90f).coerceIn(0f, 1f)
                r += ((255 - r) * f).toInt(); g += ((255 - g) * f).toInt(); b += ((255 - b) * f).toInt()
                px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    private fun jpegAt(bmp: Bitmap, quality: Int): ByteArray {
        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, bos)
        return bos.toByteArray()
    }

    fun encodeJpeg(bmp: Bitmap, preset: Preset): MadeFile {
        val minB = preset.minBytes; val maxB = preset.maxBytes
        // Binary search highest quality that still fits under maxB
        var lo = 1; var hi = 100; var best: ByteArray? = null; var bestQ = 0
        val at100 = jpegAt(bmp, 100)
        if (at100.size <= maxB) { best = at100; bestQ = 100 }
        else {
            while (lo <= hi) {
                val mid = (lo + hi) / 2
                val bytes = jpegAt(bmp, mid)
                if (bytes.size <= maxB) { best = bytes; bestQ = mid; lo = mid + 1 }
                else hi = mid - 1
            }
        }
        var bytes = best ?: jpegAt(bmp, 1)
        if (best == null) bestQ = 1
        bytes = setJpegDpi(bytes, preset.dpi)
        var padded = 0
        if (bytes.size < minB) {
            // Pad with JPEG COM segments (ignored by decoders) up into the window.
            val target = minOf(maxB, minB + (maxB - minB) / 4)
            val need = target - bytes.size
            if (need > 4) {
                bytes = padJpeg(bytes, need)
                padded = need
            }
        }
        return MadeFile(bytes, bmp.width, bmp.height, bestQ, padded, false)
    }

    fun encodePng(bmp: Bitmap, preset: Preset): MadeFile {
        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
        var bytes = bos.toByteArray()
        bytes = setPngDpi(bytes, preset.dpi)
        var padded = 0
        val minB = preset.minBytes; val maxB = preset.maxBytes
        if (bytes.size < minB) {
            val target = minOf(maxB, minB + (maxB - minB) / 4)
            val need = target - bytes.size
            if (need > 16) { bytes = padPng(bytes, need); padded = need }
        }
        return MadeFile(bytes, bmp.width, bmp.height, 100, padded, true)
    }

    /** Insert COM segment(s) right after SOI (FFD8). Each segment <= 65533 data bytes. */
    fun padJpeg(jpeg: ByteArray, addBytes: Int): ByteArray {
        require(jpeg.size >= 2 && jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte())
        val out = ByteArrayOutputStream()
        out.write(jpeg, 0, 2)
        var remaining = addBytes
        while (remaining > 0) {
            val segTotal = minOf(remaining, 65537) // marker(2)+length(2)+data(<=65533)
            val dataLen = segTotal - 4
            if (dataLen < 0) break
            out.write(0xFF); out.write(0xFE)
            val len = dataLen + 2
            out.write((len shr 8) and 0xFF); out.write(len and 0xFF)
            val filler = ByteArray(dataLen) { ' '.code.toByte() }
            val tag = "FormMitra".toByteArray()
            System.arraycopy(tag, 0, filler, 0, minOf(tag.size, dataLen))
            out.write(filler)
            remaining -= segTotal
        }
        out.write(jpeg, 2, jpeg.size - 2)
        return out.toByteArray()
    }

    /** Set JFIF APP0 density. Inserts APP0 if missing. */
    fun setJpegDpi(jpeg: ByteArray, dpi: Int): ByteArray {
        if (jpeg.size < 4) return jpeg
        // Existing APP0 JFIF?
        if (jpeg[2] == 0xFF.toByte() && jpeg[3] == 0xE0.toByte() && jpeg.size >= 18 &&
            jpeg[6] == 'J'.code.toByte() && jpeg[7] == 'F'.code.toByte()) {
            val out = jpeg.copyOf()
            out[13] = 1 // units = dots per inch
            out[14] = ((dpi shr 8) and 0xFF).toByte(); out[15] = (dpi and 0xFF).toByte()
            out[16] = ((dpi shr 8) and 0xFF).toByte(); out[17] = (dpi and 0xFF).toByte()
            return out
        }
        val app0 = byteArrayOf(
            0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10,
            'J'.code.toByte(), 'F'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 0,
            1, 1, 1,
            ((dpi shr 8) and 0xFF).toByte(), (dpi and 0xFF).toByte(),
            ((dpi shr 8) and 0xFF).toByte(), (dpi and 0xFF).toByte(),
            0, 0)
        val out = ByteArrayOutputStream()
        out.write(jpeg, 0, 2); out.write(app0); out.write(jpeg, 2, jpeg.size - 2)
        return out.toByteArray()
    }

    private fun pngChunk(type: String, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val len = data.size
        out.write((len shr 24) and 0xFF); out.write((len shr 16) and 0xFF)
        out.write((len shr 8) and 0xFF); out.write(len and 0xFF)
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        out.write(typeBytes); out.write(data)
        val crc = CRC32(); crc.update(typeBytes); crc.update(data)
        val v = crc.value
        out.write(((v shr 24) and 0xFF).toInt()); out.write(((v shr 16) and 0xFF).toInt())
        out.write(((v shr 8) and 0xFF).toInt()); out.write((v and 0xFF).toInt())
        return out.toByteArray()
    }

    /** Insert pHYs chunk after IHDR (first chunk ends at offset 33). */
    fun setPngDpi(png: ByteArray, dpi: Int): ByteArray {
        if (png.size < 33) return png
        val ppm = Math.round(dpi / 0.0254).toInt()
        val data = byteArrayOf(
            ((ppm shr 24) and 0xFF).toByte(), ((ppm shr 16) and 0xFF).toByte(),
            ((ppm shr 8) and 0xFF).toByte(), (ppm and 0xFF).toByte(),
            ((ppm shr 24) and 0xFF).toByte(), ((ppm shr 16) and 0xFF).toByte(),
            ((ppm shr 8) and 0xFF).toByte(), (ppm and 0xFF).toByte(), 1)
        val out = ByteArrayOutputStream()
        out.write(png, 0, 33); out.write(pngChunk("pHYs", data)); out.write(png, 33, png.size - 33)
        return out.toByteArray()
    }

    /** Pad PNG with a tEXt chunk before IEND. */
    fun padPng(png: ByteArray, addBytes: Int): ByteArray {
        if (png.size < 12) return png
        val iendStart = png.size - 12
        val dataLen = addBytes - 12 // chunk overhead: len+type+crc
        if (dataLen < 2) return png
        val data = ByteArray(dataLen) { ' '.code.toByte() }
        val key = "Comment\u0000FormMitra".toByteArray(Charsets.US_ASCII)
        System.arraycopy(key, 0, data, 0, minOf(key.size, dataLen))
        val out = ByteArrayOutputStream()
        out.write(png, 0, iendStart); out.write(pngChunk("tEXt", data)); out.write(png, iendStart, 12)
        return out.toByteArray()
    }
}
