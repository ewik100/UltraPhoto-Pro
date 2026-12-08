package com.ewik100.ultraphoto

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var zoomBar: SeekBar
    private lateinit var exposureBar: SeekBar
    private lateinit var proPanel: LinearLayout
    private lateinit var torchButton: Button
    private var imageCapture: ImageCapture? = null
    private var camera: Camera? = null
    private var frontCamera = false
    private var proVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        if (hasCameraPermission()) startCamera()
        else ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 41)
    }

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun buildUi() {
        val root = android.widget.FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        root.addView(previewView, android.widget.FrameLayout.LayoutParams(-1, -1))
        previewView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                val action = FocusMeteringAction.Builder(point).setAutoCancelDuration(3, TimeUnit.SECONDS).build()
                camera?.cameraControl?.startFocusAndMetering(action)
            }
            true
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(14, 12, 14, 8)
            setBackgroundColor(0x66000000)
        }
        top.addView(label("ULTRAPHOTO PRO", 18f, Color.WHITE), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(button("Редактор") { openEditor() })
        root.addView(top, android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(12, 8, 12, 18)
            setBackgroundColor(0x99000000.toInt())
        }
        bottom.addView(label("Зум", 12f, Color.WHITE))
        zoomBar = SeekBar(this).apply { max = 1000 }
        bottom.addView(zoomBar, LinearLayout.LayoutParams(-1, -2))
        zoomBar.setOnSeekBarChangeListener(seek { progress ->
            val state = camera?.cameraInfo?.zoomState?.value
            if (state != null) {
                val ratio = state.minZoomRatio + (state.maxZoomRatio - state.minZoomRatio) * progress / 1000f
                camera?.cameraControl?.setZoomRatio(ratio)
            }
        })

        proPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        proPanel.addView(label("Экспокоррекция (EV)", 12f, Color.WHITE))
        exposureBar = SeekBar(this).apply { max = 1000; progress = 500 }
        proPanel.addView(exposureBar, LinearLayout.LayoutParams(-1, -2))
        exposureBar.setOnSeekBarChangeListener(seek { progress ->
            val range = camera?.cameraInfo?.exposureState?.exposureCompensationRange
            if (range != null) {
                val index = range.lower + ((range.upper - range.lower) * progress / 1000f).toInt()
                camera?.cameraControl?.setExposureCompensationIndex(index)
            }
        })
        bottom.addView(proPanel)

        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        torchButton = button("Фонарик") { toggleTorch() }
        controls.addView(torchButton, LinearLayout.LayoutParams(0, 54, 1f))
        controls.addView(button("Pro") {
            proVisible = !proVisible
            proPanel.visibility = if (proVisible) View.VISIBLE else View.GONE
        }, LinearLayout.LayoutParams(0, 54, 1f))
        controls.addView(button("●") { takePhoto() }.apply { textSize = 30f }, LinearLayout.LayoutParams(88, 68))
        controls.addView(button("↻") { switchCamera() }, LinearLayout.LayoutParams(0, 54, 1f))
        bottom.addView(controls)
        bottom.addView(label("Коснись объекта для фокусировки • Фото: Pictures/UltraPhoto", 10f, 0xFFDDDDDD.toInt()))
        root.addView(bottom, android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
    }

    private fun label(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color); gravity = Gravity.CENTER
    }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value; isAllCaps = false; setOnClickListener { action() }
    }

    private fun seek(action: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) { if (fromUser) action(progress) }
        override fun onStartTrackingTouch(bar: SeekBar?) = Unit
        override fun onStopTrackingTouch(bar: SeekBar?) = Unit
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setJpegQuality(100)
                .build()
            imageCapture = capture
            val selector = if (frontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            try {
                provider.unbindAll()
                camera = provider.bindToLifecycle(this, selector, preview, capture)
                updateControls()
            } catch (error: Exception) {
                Toast.makeText(this, "Не удалось запустить камеру: ${error.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun updateControls() {
        val state = camera?.cameraInfo?.zoomState?.value
        if (state != null) {
            val span = (state.maxZoomRatio - state.minZoomRatio).coerceAtLeast(0.001f)
            zoomBar.progress = (((state.zoomRatio - state.minZoomRatio) / span) * 1000).toInt()
        }
        val range = camera?.cameraInfo?.exposureState?.exposureCompensationRange
        exposureBar.isEnabled = range != null && range.lower != range.upper
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return
        val filename = "UltraPhoto_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/UltraPhoto")
        }
        val output = ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ).build()
        capture.takePicture(output, ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                Toast.makeText(this@MainActivity, "Фото сохранено", Toast.LENGTH_SHORT).show()
            }
            override fun onError(exception: ImageCaptureException) {
                Toast.makeText(this@MainActivity, "Ошибка съёмки: ${exception.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        })
    }

    private fun toggleTorch() {
        val enabled = camera?.cameraInfo?.torchState?.value == TorchState.ON
        camera?.cameraControl?.enableTorch(!enabled)
        torchButton.text = if (enabled) "Фонарик" else "Фонарик: вкл."
    }

    private fun switchCamera() {
        frontCamera = !frontCamera
        startCamera()
    }

    private fun openEditor() = startActivity(android.content.Intent(this, EditorActivity::class.java))

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startCamera()
        else Toast.makeText(this, "Для съёмки нужно разрешение камеры", Toast.LENGTH_LONG).show()
    }
}
