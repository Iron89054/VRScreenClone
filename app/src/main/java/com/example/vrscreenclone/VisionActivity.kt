package com.example.vrscreenclone

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors

class VisionActivity : AppCompatActivity() {

    private lateinit var visionView: VisionPassthroughView
    private val cameraExecutor = Executors.newSingleThreadExecutor()

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startCamera()
        } else {
            Toast.makeText(this, "Нужно разрешение на камеру для Passthrough", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        visionView = VisionPassthroughView(this)
        setContentView(visionView)
        hideSystemUI()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun hideSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val imageAnalysis = ImageAnalysis.Builder()
                .setTargetResolution(android.util.Size(1280, 720))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()

            imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                val bmp = imageProxy.toBitmap()
                visionView.updateCameraFrame(bmp)
                imageProxy.close()
            }

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    imageAnalysis
                )
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Ошибка камеры: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_A || keyCode == KeyEvent.KEYCODE_ENTER) {
            visionView.triggerClick()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            finish()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
    }

    data class AppItem(val label: String, val packageName: String, val icon: Bitmap)

    class VisionPassthroughView(private val activity: VisionActivity) : View(activity) {
        private var cameraBitmap: Bitmap? = null
        private val prefs = activity.getSharedPreferences("vr_prefs", Context.MODE_PRIVATE)
        private val apps = mutableListOf<AppItem>()

        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val glassBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(135, 35, 38, 46) // Полупрозрачное темное стекло VisionOS
            style = Paint.Style.FILL
        }
        private val glassBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(140, 255, 255, 255) // Светлая стеклянная кромка
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 24f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 36f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        }

        private val meshCols = 16
        private val meshRows = 16
        private val meshVerts = FloatArray((meshCols + 1) * (meshRows + 1) * 2)
        private val eyeSceneBitmapLock = Any()

        init {
            loadInstalledApps()
        }

        private fun loadInstalledApps() {
            val pm = activity.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = pm.queryIntentActivities(mainIntent, 0)
            for (ri in resolveInfos) {
                val pkg = ri.activityInfo.packageName
                if (pkg == activity.packageName) continue
                val label = ri.loadLabel(pm).toString()
                val drawable = ri.loadIcon(pm)
                apps.add(AppItem(label, pkg, drawableToCircleBitmap(drawable, 110)))
                if (apps.size >= 12) break // Первые 12 приложений в сетке VisionOS
            }
        }

        private fun drawableToCircleBitmap(drawable: Drawable, size: Int): Bitmap {
            val raw = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(raw)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(c)

            val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val outCanvas = Canvas(output)
            val clipPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            outCanvas.drawCircle(size / 2f, size / 2f, size / 2f, clipPaint)
            clipPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            outCanvas.drawBitmap(raw, 0f, 0f, clipPaint)
            raw.recycle()
            return output
        }

        fun updateCameraFrame(bmp: Bitmap) {
            synchronized(eyeSceneBitmapLock) {
                val old = cameraBitmap
                cameraBitmap = bmp
                if (old != null && !old.isRecycled) old.recycle()
            }
            postInvalidate()
        }

        fun triggerClick() {
            // Запуск первого приложения для теста (на следующем этапе привяжем к жесту щипка пальцами)
            if (apps.isNotEmpty()) {
                val launchIntent = activity.packageManager.getLaunchIntentForPackage(apps[0].packageName)
                if (launchIntent != null) activity.startActivity(launchIntent)
            }
        }

        private fun drawVisionOSInterface(canvas: Canvas, rect: Rect) {
            val w = rect.width().toFloat()
            val h = rect.height().toFloat()
            val cx = rect.exactCenterX()
            val cy = rect.exactCenterY()

            // Главное стеклянное окно VisionOS в центре пространства
            val winW = w * 0.72f
            val winH = h * 0.62f
            val winRect = RectF(cx - winW / 2f, cy - winH / 2f - 10f, cx + winW / 2f, cy + winH / 2f - 10f)
            canvas.drawRoundRect(winRect, 44f, 44f, glassBgPaint)
            canvas.drawRoundRect(winRect, 44f, 44f, glassBorderPaint)

            // Верхний виджет времени в стиле VisionOS
            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            canvas.drawText(timeStr, cx, winRect.top + 52f, timePaint)

            // Сетка круглых иконок приложений (4 колонки x 3 ряда)
            val cols = 4
            val cellW = winW / cols
            val startY = winRect.top + 115f
            val rowH = (winH - 135f) / 3f

            for (i in apps.indices) {
                val r = i / cols
                val c = i % cols
                val itemX = winRect.left + cellW * c + cellW / 2f
                val itemY = startY + rowH * r

                val icon = apps[i].icon
                canvas.drawBitmap(icon, itemX - icon.width / 2f, itemY - icon.height / 2f, paint)
                val shortName = if (apps[i].label.length > 10) apps[i].label.take(9) + "…" else apps[i].label
                canvas.drawText(shortName, itemX, itemY + icon.height / 2f + 26f, textPaint)
            }

            // Нижняя капсула управления VisionOS (Home Bar)
            val barW = winW * 0.35f
            val barRect = RectF(cx - barW / 2f, winRect.bottom + 18f, cx + barW / 2f, winRect.bottom + 30f)
            canvas.drawRoundRect(barRect, 6f, 6f, glassBorderPaint)
        }

        private fun drawDistortedCamera(canvas: Canvas, bmp: Bitmap, rect: Rect, k: Float) {
            if (k <= 0.001f) {
                            canvas.drawBitmap(bmp, null, rect, paint)
                return
            }

            val cx = rect.exactCenterX()
            val cy = rect.exactCenterY()
            val rx = rect.width() / 2f
            val ry = rect.height() / 2f
            if (rx <= 0f || ry <= 0f) return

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

            val ipdOffset = prefs.getInt("ipd_offset", 0)
            val scaleFactor = prefs.getInt("scale_pct", 100) / 100f
            val widthFactor = prefs.getInt("width_pct", 100) / 100f
            val heightFactor = prefs.getInt("height_pct", 100) / 100f
            val lensEnabled = prefs.getBoolean("round_enabled", true)
            val lensStrength = if (lensEnabled) (prefs.getInt("round_radius", 80) / 300f) * 0.45f else 0f

            val halfW = width / 2
            val h = height

            val drawW = (halfW * scaleFactor * widthFactor).toInt()
            val drawH = (h * scaleFactor * heightFactor).toInt()
            val topOffset = (h - drawH) / 2

            val leftEyeX = (halfW - drawW) / 2 - (ipdOffset / 2)
            val rightEyeX = halfW + (halfW - drawW) / 2 + (ipdOffset / 2)

            val leftRect = Rect(leftEyeX, topOffset, leftEyeX + drawW, topOffset + drawH)
            val rightRect = Rect(rightEyeX, topOffset, rightEyeX + drawW, topOffset + drawH)

            synchronized(eyeSceneBitmapLock) {
                val bmp = cameraBitmap
                if (bmp != null && !bmp.isRecycled) {
                    drawDistortedCamera(canvas, bmp, leftRect, lensStrength)
                    drawDistortedCamera(canvas, bmp, rightRect, lensStrength)
                }
            }

            // Поверх сквозной камеры рисуем парящий интерфейс VisionOS для каждого глаза
            drawVisionOSInterface(canvas, leftRect)
            drawVisionOSInterface(canvas, rightRect)
        }
    }
}

