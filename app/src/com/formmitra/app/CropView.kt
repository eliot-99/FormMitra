package com.formmitra.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** Aspect-locked crop: drag to move, pinch to zoom, frame fixed in centre. */
class CropView(context: Context) : View(context) {
    var bitmap: Bitmap? = null
        set(v) { field = v; resetTransform(); invalidate() }
    var aspectW = 1f
    var aspectH = 1f
    var showFaceGuide = false
    var rotationDeg = 0f
        set(v) { field = ((v % 360) + 360) % 360; clampPan(); invalidate() }

    private var scale = 1f
    private var offX = 0f
    private var offY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false

    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 2f
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f, 8f), 0f)
    }
    private val dimPaint = Paint().apply { color = 0x990B1220.toInt() }
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                val bmp = bitmap ?: return true
                val frame = frameRect()
                val minScale = minScale(bmp, frame)
                val newScale = (scale * d.scaleFactor).coerceIn(minScale, minScale * 8f)
                // zoom around frame centre
                val cx = frame.centerX(); val cy = frame.centerY()
                offX = cx - (cx - offX) * (newScale / scale)
                offY = cy - (cy - offY) * (newScale / scale)
                scale = newScale
                clampPan(); invalidate()
                return true
            }
        })

    fun frameRect(): RectF {
        val pad = 28f
        val availW = width - pad * 2
        val availH = height - pad * 2
        val aspect = aspectW / aspectH
        var fw = availW; var fh = fw / aspect
        if (fh > availH) { fh = availH; fw = fh * aspect }
        val left = (width - fw) / 2f; val top = (height - fh) / 2f
        return RectF(left, top, left + fw, top + fh)
    }

    private fun rotatedSize(bmp: Bitmap): Pair<Float, Float> =
        if (rotationDeg == 90f || rotationDeg == 270f) bmp.height.toFloat() to bmp.width.toFloat()
        else bmp.width.toFloat() to bmp.height.toFloat()

    private fun minScale(bmp: Bitmap, frame: RectF): Float {
        val (rw, rh) = rotatedSize(bmp)
        return max(frame.width() / rw, frame.height() / rh)
    }

    fun resetTransform() {
        val bmp = bitmap ?: return
        if (width == 0) { post { resetTransform() }; return }
        val frame = frameRect()
        scale = minScale(bmp, frame)
        val (rw, rh) = rotatedSize(bmp)
        offX = frame.centerX() - rw * scale / 2f
        offY = frame.centerY() - rh * scale / 2f
        clampPan(); invalidate()
    }

    private fun clampPan() {
        val bmp = bitmap ?: return
        if (width == 0) return
        val frame = frameRect()
        val (rw, rh) = rotatedSize(bmp)
        val dw = rw * scale; val dh = rh * scale
        offX = if (dw <= frame.width()) frame.centerX() - dw / 2f
               else offX.coerceIn(frame.right - dw, frame.left)
        offY = if (dh <= frame.height()) frame.centerY() - dh / 2f
               else offY.coerceIn(frame.bottom - dh, frame.top)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (bitmap != null && ow == 0) resetTransform() else clampPan()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(0xFF0B1220.toInt())
        val bmp = bitmap ?: return
        val frame = frameRect()
        canvas.save()
        canvas.translate(offX, offY)
        canvas.scale(scale, scale)
        val (rw, rh) = rotatedSize(bmp)
        canvas.translate(rw / 2f, rh / 2f)
        canvas.rotate(rotationDeg)
        canvas.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, bmpPaint)
        canvas.restore()

        // dim outside frame
        canvas.drawRect(0f, 0f, width.toFloat(), frame.top, dimPaint)
        canvas.drawRect(0f, frame.bottom, width.toFloat(), height.toFloat(), dimPaint)
        canvas.drawRect(0f, frame.top, frame.left, frame.bottom, dimPaint)
        canvas.drawRect(frame.right, frame.top, width.toFloat(), frame.bottom, dimPaint)

        // rule-of-thirds
        for (i in 1..2) {
            val x = frame.left + frame.width() * i / 3f
            val y = frame.top + frame.height() * i / 3f
            canvas.drawLine(x, frame.top, x, frame.bottom, guidePaint)
            canvas.drawLine(frame.left, y, frame.right, y, guidePaint)
        }
        if (showFaceGuide) {
            val ovalW = frame.width() * 0.62f
            val ovalH = frame.height() * 0.72f
            val cx = frame.centerX(); val cy = frame.top + frame.height() * 0.46f
            canvas.drawOval(RectF(cx - ovalW / 2, cy - ovalH / 2, cx + ovalW / 2, cy + ovalH / 2), guidePaint)
        }
        canvas.drawRect(frame, framePaint)
        // corner handles
        val c = 26f; val t = 7f
        val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF59E0B.toInt(); style = Paint.Style.STROKE; strokeWidth = t }
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            canvas.drawLine(x, y, x + dx * c, y, hp)
            canvas.drawLine(x, y, x, y + dy * c, hp)
        }
        corner(frame.left, frame.top, 1f, 1f)
        corner(frame.right, frame.top, -1f, 1f)
        corner(frame.left, frame.bottom, 1f, -1f)
        corner(frame.right, frame.bottom, -1f, -1f)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dragging = true; lastX = event.x; lastY = event.y }
            MotionEvent.ACTION_MOVE -> {
                if (dragging && event.pointerCount == 1 && !scaleDetector.isInProgress) {
                    offX += event.x - lastX; offY += event.y - lastY
                    lastX = event.x; lastY = event.y
                    clampPan(); invalidate()
                } else { lastX = event.x; lastY = event.y }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    /** Render exactly what is inside the frame at target pixel size. */
    fun exportCrop(targetW: Int, targetH: Int): Bitmap? {
        val bmp = bitmap ?: return null
        val frame = frameRect()
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(0xFFFFFFFF.toInt())
        val sx = targetW / frame.width()
        val sy = targetH / frame.height()
        canvas.scale(sx, sy)
        canvas.translate(-frame.left, -frame.top)
        canvas.translate(offX, offY)
        canvas.scale(scale, scale)
        val (rw, rh) = rotatedSize(bmp)
        canvas.translate(rw / 2f, rh / 2f)
        canvas.rotate(rotationDeg)
        canvas.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, bmpPaint)
        return out
    }
}
