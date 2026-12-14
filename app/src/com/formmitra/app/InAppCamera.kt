package com.formmitra.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max

/**
 * Built-in camera preview and capture.
 *
 * FormMitra's APK is assembled without Gradle/AndroidX, so CameraX AARs and
 * their lifecycle/resource graph cannot be linked by the current build. This
 * uses Android's Camera2 framework API directly, which provides the same
 * user-facing behaviour required here: an in-app preview, front/back switch,
 * tap-to-capture and a full-resolution JPEG, with no external camera intent.
 */
class InAppCameraView(
    context: Context,
    private val onCaptured: (Bitmap) -> Unit,
    private val onError: (String) -> Unit,
    private val onClose: () -> Unit
) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density).toInt()

    private val texture = TextureView(context)
    private val status = TextView(context).apply {
        text = "Starting camera..."
        textSize = 15f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(24), dp(12), dp(24), dp(12))
    }
    private val captureButton = FrameLayout(context).apply {
        contentDescription = "Capture photo"
        isClickable = true
        isEnabled = false
        alpha = 0.45f
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.WHITE)
            setStroke(dp(5), 0xFF087F5B.toInt())
        }
        addView(View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFF087F5B.toInt())
            }
        }, LayoutParams(dp(54), dp(54), Gravity.CENTER))
    }

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var previewSize: Size? = null
    private var sensorOrientation = 90
    private var facingFront = false
    private var opening = false
    private var capturing = false

    init {
        tag = "in_app_camera"
        setBackgroundColor(Color.BLACK)
        addView(texture, LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(status, LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER))

        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(0x66000000)
        }
        top.addView(roundIconButton("close", "Close camera") {
            stopCamera()
            onClose()
        })
        top.addView(TextView(context).apply {
            text = "Take photo"
            textSize = 19f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            setPadding(dp(14), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(roundIconButton("rotate", "Switch camera") {
            facingFront = !facingFront
            restartCamera()
        })
        addView(top, LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        val bottom = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(14), dp(20), dp(24))
            setBackgroundColor(0x66000000)
        }
        bottom.addView(TextView(context).apply {
            text = "Keep the document straight and fill the frame"
            textSize = 14f
            setTextColor(0xFFE2E8F0.toInt())
            gravity = Gravity.CENTER
        })
        captureButton.setOnClickListener { capture() }
        bottom.addView(captureButton, LinearLayout.LayoutParams(dp(76), dp(76)).apply {
            topMargin = dp(12)
            gravity = Gravity.CENTER_HORIZONTAL
        })
        addView(bottom, LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                openCamera()
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                configureTransform(width, height)
            }
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                stopCamera()
                return true
            }
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
        }
    }

    private fun roundIconButton(icon: String, description: String, action: () -> Unit): FrameLayout =
        FrameLayout(context).apply {
            contentDescription = description
            isClickable = true
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x33FFFFFF)
            }
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
            addView(IconView(context, icon, Color.WHITE), LayoutParams(dp(24), dp(24), Gravity.CENTER))
            setOnClickListener { action() }
        }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startThread()
        if (texture.isAvailable) openCamera()
    }

    override fun onDetachedFromWindow() {
        stopCamera()
        stopThread()
        super.onDetachedFromWindow()
    }

    private fun startThread() {
        if (thread != null) return
        thread = HandlerThread("formmitra-camera").apply { start() }
        handler = Handler(thread!!.looper)
    }

    private fun stopThread() {
        thread?.quitSafely()
        try { thread?.join(500) } catch (_: Exception) {}
        thread = null
        handler = null
    }

    private fun restartCamera() {
        stopCamera()
        status.text = "Switching camera..."
        status.visibility = View.VISIBLE
        captureButton.isEnabled = false
        captureButton.alpha = 0.45f
        post { openCamera() }
    }

    private fun chooseCamera(manager: CameraManager): Pair<String, CameraCharacteristics>? {
        val wanted = if (facingFront) CameraCharacteristics.LENS_FACING_FRONT
            else CameraCharacteristics.LENS_FACING_BACK
        var fallback: Pair<String, CameraCharacteristics>? = null
        for (id in manager.cameraIdList) {
            val chars = manager.getCameraCharacteristics(id)
            val pair = id to chars
            if (fallback == null) fallback = pair
            if (chars.get(CameraCharacteristics.LENS_FACING) == wanted) return pair
        }
        return fallback
    }

    private fun chooseSize(sizes: Array<Size>, maxPixels: Long, targetRatio: Double): Size {
        val candidates = sizes.filter { it.width.toLong() * it.height <= maxPixels }
            .ifEmpty { sizes.toList() }
        return candidates.minWithOrNull(
            compareBy<Size> { abs(it.width.toDouble() / it.height - targetRatio) }
                .thenByDescending { it.width.toLong() * it.height }
        ) ?: Size(1280, 960)
    }

    private fun openCamera() {
        if (opening || camera != null) return
        if (context.checkSelfPermission(Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED) {
            status.text = "Camera permission is needed to take a photo inside FormMitra."
            return
        }
        startThread()
        opening = true
        try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val chosen = chooseCamera(manager)
            if (chosen == null) {
                opening = false
                status.text = "No camera is available on this phone. Please choose an image from your gallery."
                return
            }
            val (cameraId, chars) = chosen
            facingFront = chars.get(CameraCharacteristics.LENS_FACING) ==
                CameraCharacteristics.LENS_FACING_FRONT
            sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: throw IllegalStateException("Camera configuration unavailable")
            val previewSizes = map.getOutputSizes(SurfaceTexture::class.java)
                ?: throw IllegalStateException("Camera preview unavailable")
            val jpegSizes = map.getOutputSizes(ImageFormat.JPEG)
                ?: throw IllegalStateException("Camera capture unavailable")
            previewSize = chooseSize(previewSizes, 1920L * 1080L, 4.0 / 3.0)
            val captureSize = chooseSize(jpegSizes, 12_000_000L, 4.0 / 3.0)
            reader?.close()
            reader = ImageReader.newInstance(
                captureSize.width, captureSize.height, ImageFormat.JPEG, 2).apply {
                setOnImageAvailableListener({ r -> handleImage(r) }, handler)
            }
            configureTransform(width, height)
            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    opening = false
                    camera = device
                    createSession()
                }
                override fun onDisconnected(device: CameraDevice) {
                    opening = false
                    device.close()
                    if (camera === device) camera = null
                    post { status.text = "Camera disconnected. Please try again."; status.visibility = View.VISIBLE }
                }
                override fun onError(device: CameraDevice, error: Int) {
                    opening = false
                    device.close()
                    if (camera === device) camera = null
                    post {
                        status.text = "Camera could not start. Please choose an image from your gallery."
                        status.visibility = View.VISIBLE
                        onError("The in-app camera could not start. Please choose an image from your gallery.")
                    }
                }
            }, handler)
        } catch (e: SecurityException) {
            opening = false
            status.text = "Camera permission is needed to take a photo inside FormMitra."
        } catch (e: Exception) {
            opening = false
            status.text = "Camera could not start. Please choose an image from your gallery."
            onError("The in-app camera could not start. Please choose an image from your gallery.")
        }
    }

    private fun createSession() {
        val device = camera ?: return
        val surfaceTexture = texture.surfaceTexture ?: return
        val size = previewSize ?: return
        surfaceTexture.setDefaultBufferSize(size.width, size.height)
        val previewSurface = Surface(surfaceTexture)
        val captureSurface = reader?.surface ?: return
        try {
            @Suppress("DEPRECATION")
            device.createCaptureSession(
                listOf(previewSurface, captureSurface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(captureSession: CameraCaptureSession) {
                        session = captureSession
                        startPreview(previewSurface)
                    }
                    override fun onConfigureFailed(captureSession: CameraCaptureSession) {
                        post {
                            status.text = "Camera preview could not start. Please choose an image from your gallery."
                            status.visibility = View.VISIBLE
                        }
                    }
                }, handler)
        } catch (e: Exception) {
            post { status.text = "Camera preview could not start. Please choose an image from your gallery." }
        }
    }

    private fun startPreview(surface: Surface) {
        val device = camera ?: return
        val captureSession = session ?: return
        try {
            val request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(surface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            }
            captureSession.setRepeatingRequest(request.build(), null, handler)
            post {
                status.visibility = View.GONE
                captureButton.isEnabled = true
                captureButton.alpha = 1f
            }
        } catch (e: Exception) {
            post { status.text = "Camera preview could not start. Please choose an image from your gallery." }
        }
    }

    private fun capture() {
        if (capturing) return
        val device = camera ?: return
        val captureSession = session ?: return
        val captureSurface = reader?.surface ?: return
        capturing = true
        captureButton.isEnabled = false
        captureButton.alpha = 0.55f
        try {
            val request = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(captureSurface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                set(CaptureRequest.JPEG_QUALITY, 95.toByte())
                set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation())
            }
            captureSession.capture(request.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureFailed(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    failure: android.hardware.camera2.CaptureFailure
                ) {
                    capturing = false
                    post {
                        captureButton.isEnabled = true
                        captureButton.alpha = 1f
                        onError("The photo could not be captured. Please try again.")
                    }
                }
            }, handler)
        } catch (e: Exception) {
            capturing = false
            captureButton.isEnabled = true
            captureButton.alpha = 1f
            onError("The photo could not be captured. Please try again.")
        }
    }

    private fun jpegOrientation(): Int {
        val rotation = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
            .defaultDisplay.rotation
        val degrees = when (rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return if (facingFront) (sensorOrientation + degrees) % 360
        else (sensorOrientation - degrees + 360) % 360
    }

    private fun handleImage(imageReader: ImageReader) {
        val image = try { imageReader.acquireLatestImage() } catch (_: Exception) { null }
        if (image == null) {
            capturing = false
            return
        }
        try {
            val buffer = image.planes[0].buffer
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            val bitmap = decodeAndRotate(bytes, jpegOrientation(), facingFront)
            post {
                capturing = false
                stopCamera()
                if (bitmap != null) onCaptured(bitmap)
                else onError("The captured photo could not be read. Please try again.")
            }
        } catch (e: Exception) {
            post {
                capturing = false
                onError("The captured photo could not be read. Please try again.")
            }
        } finally {
            image.close()
        }
    }

    private fun decodeAndRotate(bytes: ByteArray, rotation: Int, mirror: Boolean): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2400) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        if (rotation == 0 && !mirror) return decoded
        val matrix = Matrix().apply {
            postRotate(rotation.toFloat())
            if (mirror) postScale(-1f, 1f)
        }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    private fun configureTransform(viewWidth: Int, viewHeight: Int) {
        val size = previewSize ?: return
        if (viewWidth == 0 || viewHeight == 0) return
        val rotation = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
            .defaultDisplay.rotation
        val matrix = Matrix()
        val viewRect = RectF(0f, 0f, viewWidth.toFloat(), viewHeight.toFloat())
        val centerX = viewRect.centerX()
        val centerY = viewRect.centerY()
        if (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270) {
            val bufferRect = RectF(0f, 0f, size.height.toFloat(), size.width.toFloat())
            bufferRect.offset(centerX - bufferRect.centerX(), centerY - bufferRect.centerY())
            matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL)
            val scale = max(
                viewHeight.toFloat() / size.height,
                viewWidth.toFloat() / size.width)
            matrix.postScale(scale, scale, centerX, centerY)
            matrix.postRotate((90 * (rotation - 2)).toFloat(), centerX, centerY)
        } else if (rotation == Surface.ROTATION_180) {
            matrix.postRotate(180f, centerX, centerY)
        }
        texture.setTransform(matrix)
    }

    private fun stopCamera() {
        try { session?.close() } catch (_: Exception) {}
        session = null
        try { camera?.close() } catch (_: Exception) {}
        camera = null
        try { reader?.close() } catch (_: Exception) {}
        reader = null
        opening = false
        capturing = false
    }
}
