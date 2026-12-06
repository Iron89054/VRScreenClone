package com.example.vrscreenclone

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var projectionManager: MediaProjectionManager

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val intent = Intent(this, VrOverlayService::class.java).apply {
                action = VrOverlayService.ACTION_START
                putExtra(VrOverlayService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(VrOverlayService.EXTRA_DATA, result.data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            moveTaskToBack(true)
        } else {
            Toast.makeText(this, "Доступ к экрану отклонён", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (packageName == "com.example.visionosclone") {
            startActivity(Intent(this, VisionActivity::class.java))
            finish()
            return
        }

        projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val prefs = getSharedPreferences("vr_prefs", Context.MODE_PRIVATE)

        val scrollView = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 32, 40, 32)
        }

        val title = TextView(this).apply {
            text = "VR Клон экрана — Настройки линз"
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 24)
        }
        layout.addView(title)

        // 1. Сдвиг между экранами (IPD): от -200 до +200 px (0 = по умолчанию)
        val ipdValue = prefs.getInt("ipd_offset", 0)
        val tvIpd = TextView(this).apply { text = "1. Сдвиг экранов (IPD): ${ipdValue} px" }
        val sbIpd = SeekBar(this).apply {
            max = 400
            progress = ipdValue + 200
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p - 200
                    tvIpd.text = "1. Сдвиг экранов (IPD): ${v} px"
                    prefs.edit().putInt("ipd_offset", v).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        // 2. Общий размер (Масштаб): от 40% до 130% (100% = по умолчанию)
        val scaleValue = prefs.getInt("scale_pct", 100)
        val tvScale = TextView(this).apply { text = "2. Общий размер (Масштаб): ${scaleValue}%" }
        val sbScale = SeekBar(this).apply {
            max = 90
            progress = scaleValue - 40
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + 40
                    tvScale.text = "2. Общий размер (Масштаб): ${v}%"
                    prefs.edit().putInt("scale_pct", v).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        // 3. Растягивание по ширине: от 50% до 150%
        val widthValue = prefs.getInt("width_pct", 100)
        val tvWidth = TextView(this).apply { text = "3. Ширина экранов: ${widthValue}%" }
        val sbWidth = SeekBar(this).apply {
            max = 100
            progress = widthValue - 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + 50
                    tvWidth.text = "3. Ширина экранов: ${v}%"
                    prefs.edit().putInt("width_pct", v).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        // 4. Растягивание по высоте: от 50% до 150%
        val heightValue = prefs.getInt("height_pct", 100)
        val tvHeight = TextView(this).apply { text = "4. Высота экранов: ${heightValue}%" }
        val sbHeight = SeekBar(this).apply {
            max = 100
            progress = heightValue - 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + 50
                    tvHeight.text = "4. Высота экранов: ${v}%"
                    prefs.edit().putInt("height_pct", v).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        // 5. Закругление краев (Эффект линз)
        val roundEnabled = prefs.getBoolean("round_enabled", true)
        val roundRadius = prefs.getInt("round_radius", 80)
        val cbRound = CheckBox(this).apply {
            text = "5. Включить искривление линз"
            isChecked = roundEnabled
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("round_enabled", isChecked).apply()
            }
        }
        val tvRound = TextView(this).apply { text = "Сила искривления линз: ${roundRadius}" }
        val sbRound = SeekBar(this).apply {
            max = 300
            progress = roundRadius
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    tvRound.text = "Сила искривления линз: ${p}"
                    prefs.edit().putInt("round_radius", p).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        layout.addView(tvIpd)
        layout.addView(sbIpd)
        layout.addView(tvScale)
        layout.addView(sbScale)
        layout.addView(tvWidth)
        layout.addView(sbWidth)
        layout.addView(tvHeight)
        layout.addView(sbHeight)
        layout.addView(cbRound)
        layout.addView(tvRound)
        layout.addView(sbRound)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 0)
        }

        val btnStart = Button(this).apply {
            text = "ЗАПУСТИТЬ VR"
            setOnClickListener { checkPermissionsAndStart() }
        }

        val btnStop = Button(this).apply {
            text = "ОСТАНОВИТЬ"
            setOnClickListener { stopVrService() }
        }

        val btnReset = Button(this).apply {
            text = "СБРОС"
            setOnClickListener {
                prefs.edit().clear().apply()
                sbIpd.progress = 200
                sbScale.progress = 60
                sbWidth.progress = 50
                sbHeight.progress = 50
                cbRound.isChecked = true
                sbRound.progress = 80
                Toast.makeText(this@MainActivity, "Настройки сброшены", Toast.LENGTH_SHORT).show()
            }
        }

        btnRow.addView(btnStart)
        btnRow.addView(btnStop)
        btnRow.addView(btnReset)
        layout.addView(btnRow)

        scrollView.addView(layout)
        setContentView(scrollView)
    }

    private fun checkPermissionsAndStart() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Разрешите показ поверх других окон", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }
        val captureIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val config = android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay()
            projectionManager.createScreenCaptureIntent(config)
        } else {
            projectionManager.createScreenCaptureIntent()
        }
        captureLauncher.launch(captureIntent)
    }

    private fun stopVrService() {
        val intent = Intent(this, VrOverlayService::class.java).apply {
            action = VrOverlayService.ACTION_STOP
        }
        startService(intent)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_START || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
            checkPermissionsAndStart()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}

