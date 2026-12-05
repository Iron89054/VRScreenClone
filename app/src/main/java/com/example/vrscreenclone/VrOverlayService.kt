package com.example.vrscreenclone

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ServiceInfo
import android.graphics.*
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.*
import android.widget.Button
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.app.NotificationCompat

class VrOverlayService : Service() {

    companion object {
        const val ACTION_START = "ACTION_START"
        const val ACTION_STOP = "ACTION_STOP"
        const val EXTRA_RESULT_CODE = "EXTRA_RESULT_CODE"
        const val EXTRA_DATA = "EXTRA_DATA"
    }

    private var windowManager: WindowManager? = null
    private var rootLayout: FrameLayout? = null
    private var vrView: VrDualView? = null
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var screenWidth = 1280
    private var screenHeight = 720
    private var screenDensity = 320
    private var isPaused = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                try {
                    startForegroundNotification()
                    val code = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                    val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(EXTRA_DATA)
                    }
                    if (data != null) {
                        setupOverlayAndCapture(code, data)
                    } else {
                        stopSelf()
                    }
                } catch (e: Exception) {
                    Toast.makeText(this, "Ошибка VR: ${e.message}", Toast.LENGTH_LONG).show()
                    stopSelf()
                }
            }
            ACTION_STOP -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startForegroundNotification() {
        val channelId = "vr_clone_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "VR Screen Clone", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("VR Режим активен")
            .setContentText("Дублирование экрана работает")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notification)
        }
    }

    private fun setupOverlayAndCapture(resultCode: Int, data: Intent) {
        if (rootLayout != null) return

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager?.defaultDisplay?.getRealMetrics(metrics)
        screenWidth = maxOf(metrics.widthPixels, metrics.heightPixels) / 2
        screenHeight = minOf(metrics.widthPixels, metrics.heightPixels) / 2
        screenDensity = metrics.densityDpi

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // Параметры окна: изначально компактное (только кнопки), чтобы не перекрывать экран
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            screenOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        vrView = VrDualView(this).apply {
            visibility = View.GONE
        }
        isPaused = true

        // Функция переключения между мини-кнопками и полноэкранным VR
        fun setVrActive(active: Boolean) {
            isPaused = !active
            if (active) {
                vrView?.visibility = View.VISIBLE
                params.width = WindowManager.LayoutParams.MATCH_PARENT
                params.height = WindowManager.LayoutParams.MATCH_PARENT
                params.format = PixelFormat.OPAQUE
            } else {
                vrView?.visibility = View.GONE
                params.width = WindowManager.LayoutParams.WRAP_CONTENT
                params.height = WindowManager.LayoutParams.WRAP_CONTENT
                params.format = PixelFormat.TRANSLUCENT
            }
            if (rootLayout != null) {
                windowManager?.updateViewLayout(rootLayout, params)
            }
        }

        val stopButton = Button(this).apply {
            text = "✕"
            alpha = 0.7f
            setOnClickListener { stopSelf() }
        }

        val toggleButton = Button(this).apply {
            text = "👁"
            alpha = 0.7f
            setOnClickListener { setVrActive(isPaused) }
        }

        val topButtonsRow = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            addView(toggleButton, android.widget.LinearLayout.LayoutParams(120, 120))
            addView(stopButton, android.widget.LinearLayout.LayoutParams(120, 120))
        }

        rootLayout = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN &&
                    (event.keyCode == KeyEvent.KEYCODE_BUTTON_START || event.keyCode == KeyEvent.KEYCODE_BUTTON_THUMBR)
                ) {
                    setVrActive(isPaused)
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            addView(vrView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
            addView(topButtonsRow, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ))
        }

        windowManager?.addView(rootLayout, params)

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = projectionManager.getMediaProjection(resultCode, data)

        val mainHandler = Handler(Looper.getMainLooper())

        Toast.makeText(this, "Откройте игру! VR включится через 5 сек (или нажмите 👁)", Toast.LENGTH_LONG).show()
        mainHandler.postDelayed({
            if (rootLayout != null && isPaused) {
                setVrActive(true)
            }
        }, 5000L)

        mediaProjection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                mainHandler.post { stopSelf() }
            }
        }, mainHandler)

        imageReader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "VRDisplay",
            screenWidth,
            screenHeight,
            screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            mainHandler
        )

        imageReader?.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            if (isPaused) {
                image.close()
                return@setOnImageAvailableListener
            }
            try {
                val planes = image.planes
                val buffer = planes[0].buffer
                val pixelStride = planes[0].pixelStride
                val rowStride = planes[0].rowStride
                val rowPadding = rowStride - pixelStride * screenWidth

                val fullWidth = screenWidth + rowPadding / pixelStride
                val tempBitmap = Bitmap.createBitmap(fullWidth, screenHeight, Bitmap.Config.ARGB_8888)
                tempBitmap.copyPixelsFromBuffer(buffer)

                val finalBitmap = if (fullWidth != screenWidth) {
                    val cropped = Bitmap.createBitmap(tempBitmap, 0, 0, screenWidth, screenHeight)
                    tempBitmap.recycle()
                    cropped
                } else {
                    tempBitmap
                }
                vrView?.updateFrame(finalBitmap)
            } catch (_: Exception) {
            } finally {
                image.close()
            }
        }, mainHandler)
    }



    override fun onDestroy() {
        super.onDestroy()
        try {
            virtualDisplay?.release()
            mediaProjection?.stop()
            imageReader?.close()
            rootLayout?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {
        }
        rootLayout = null
    }
    private class VrDualView(context: Context) : View(context) {
        private var currentBitmap: Bitmap? = null
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val prefs = context.getSharedPreferences("vr_prefs", Context.MODE_PRIVATE)
        private val dividerPaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 8f
        }

        // Сетка 16x16 для оптического искривления линз (Barrel Distortion)
        private val meshCols = 16
        private val meshRows = 16
        private val meshVerts = FloatArray((meshCols + 1) * (meshRows + 1) * 2)

        fun updateFrame(bmp: Bitmap) {
            val old = currentBitmap
            currentBitmap = bmp
            invalidate()
            if (old != null && !old.isRecycled) {
                old.recycle()
            }
        }

        private fun drawDistortedEye(canvas: Canvas, bmp: Bitmap, rect: Rect, k: Float) {
            if (k <= 0.001f) {
                canvas.drawBitmap(bmp, null, rect, paint)
                return
            }

            val cx = rect.exactCenterX()
            val cy = rect.exactCenterY()
            val rx = rect.width() / 2f
            val ry = rect.height() / 2f
            if (rx <= 0f || ry <= 0f) return

            // Отрицательная дисторсия: сжимает углы и выгибает края наружу (бочкообразный эффект)
            var idx = 0
            for (row in 0..meshRows) {
                val ny = (row.toFloat() / meshRows) * 2f - 1f
                for (col in 0..meshCols) {
                    val nx = (col.toFloat() / meshCols) * 2f - 1f
                    val r2 = nx * nx + ny * ny
                    val factor = (1f - k * r2).coerceAtLeast(0.1f)

                    meshVerts[idx++] = cx + nx * rx * factor
                    meshVerts[idx++] = cy + ny * ry * factor
                }
            }
            canvas.drawBitmapMesh(bmp, meshCols, meshRows, meshVerts, 0, null, 0, paint)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawColor(Color.BLACK)
            val bmp = currentBitmap ?: return
            if (bmp.isRecycled) return

            val ipdOffset = prefs.getInt("ipd_offset", 0)
            val scaleFactor = prefs.getInt("scale_pct", 100) / 100f
            val widthFactor = prefs.getInt("width_pct", 100) / 100f
            val heightFactor = prefs.getInt("height_pct", 100) / 100f
            val lensEnabled = prefs.getBoolean("round_enabled", true)
            // Переводим ползунок (0..300) в коэффициент дисторсии линз (0.0 .. 0.45)
            val lensStrength = if (lensEnabled) (prefs.getInt("round_radius", 80) / 300f) * 0.45f else 0f

            val halfW = width / 2
            val h = height

            val baseScale = minOf(halfW.toFloat() / bmp.width, h.toFloat() / bmp.height)

            val drawW = (bmp.width * baseScale * scaleFactor * widthFactor).toInt()
            val drawH = (bmp.height * baseScale * scaleFactor * heightFactor).toInt()
            val topOffset = (h - drawH) / 2

            val leftEyeX = (halfW - drawW) / 2 - (ipdOffset / 2)
            val rightEyeX = halfW + (halfW - drawW) / 2 + (ipdOffset / 2)

            val leftRect = Rect(leftEyeX, topOffset, leftEyeX + drawW, topOffset + drawH)
            val rightRect = Rect(rightEyeX, topOffset, rightEyeX + drawW, topOffset + drawH)

            drawDistortedEye(canvas, bmp, leftRect, lensStrength)
            drawDistortedEye(canvas, bmp, rightRect, lensStrength)

            canvas.drawLine(halfW.toFloat(), 0f, halfW.toFloat(), h.toFloat(), dividerPaint)
        }
    }
}


   
