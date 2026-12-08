package com.ewik100.ultraphoto

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class EditorActivity : ComponentActivity() {
    private lateinit var imageView: ImageView
    private var original: Bitmap? = null
    private var edited: Bitmap? = null
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val version = AtomicInteger(0)
    private val sliderBars = mutableListOf<Pair<SeekBar, Int>>()
    private var brightness = 0
    private var contrast = 100
    private var saturation = 100
    private var warmth = 0
    private var vignette = 0
    private var rotation = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        chooseImage()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF101216.toInt())
            setPadding(10, 8, 10, 8)
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(text("ULTRAPHOTO • РЕДАКТОР", 16f, Color.WHITE), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(actionButton("Открыть") { chooseImage() })
        root.addView(header)
        imageView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            setBackgroundColor(Color.BLACK)
        }
        root.addView(imageView, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(sliderRow("Свет", -100, 100, 0) { brightness = it; render() })
        root.addView(sliderRow("Контраст", 0, 200, 100) { contrast = it; render() })
        root.addView(sliderRow("Насыщенность", 0, 200, 100) { saturation = it; render() })
        root.addView(sliderRow("Теплота", -60, 60, 0) { warmth = it; render() })
        root.addView(sliderRow("Виньетка", 0, 100) { vignette = it; render() })
        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER }
        actions.addView(actionButton("Поворот 90°") { rotation = (rotation + 90) % 360; render() }, LinearLayout.LayoutParams(0, 50, 1f))
        actions.addView(actionButton("Сброс") { reset() }, LinearLayout.LayoutParams(0, 50, 1f))
        actions.addView(actionButton("Сохранить") { saveImage() }, LinearLayout.LayoutParams(0, 50, 1f))
        root.addView(actions)
        setContentView(root)
    }

    private fun text(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color)
    }

    private fun actionButton(value: String, action: () -> Unit) = Button(this).apply {
        text = value; isAllCaps = false; setOnClickListener { action() }
    }

    private fun sliderRow(title: String, min: Int, max: Int, initial: Int = min, onChange: (Int) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        row.addView(text(title, 12f, Color.WHITE))
        val seek = SeekBar(this).apply { this.max = max - min; progress = initial - min }
        sliderBars.add(seek to (initial - min))
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) onChange(progress + min)
            }
            override fun onStartTrackingTouch(bar: SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
        row.addView(seek)
        return row
    }

    private fun chooseImage() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, 101)
    }

    @Deprecated("Legacy activity result callback retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 101 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                original = decodeForEditing(uri)
                reset()
            } catch (error: Exception) {
                Toast.makeText(this, "Не удалось открыть фото: ${error.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun decodeForEditing(uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 3000 || bounds.outHeight / sample > 3000) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?.copy(Bitmap.Config.ARGB_8888, true)
    }

    private fun render() {
        val source = original ?: return
        val current = version.incrementAndGet()
        val b = brightness; val c = contrast / 100f; val s = saturation / 100f
        val w = warmth; val v = vignette; val r = rotation
        executor.execute {
            val bitmap = ClassicImageProcessor.process(source, b, c, s, w, v, r)
            if (version.get() == current) handler.post {
                if (!isFinishing && version.get() == current) {
                    edited = bitmap
                    imageView.setImageBitmap(bitmap)
                }
            }
        }
    }

    private fun reset() {
        brightness = 0; contrast = 100; saturation = 100; warmth = 0; vignette = 0; rotation = 0
        sliderBars.forEach { (bar, initialProgress) -> bar.progress = initialProgress }
        original?.let { imageView.setImageBitmap(it); edited = it }
    }

    private fun saveImage() {
        val bitmap = edited ?: original ?: return
        executor.execute {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "UltraPhoto_Edit_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg")
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/UltraPhoto")
                }
                val uri: Uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Не удалось создать файл")
                contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 98, it) }
                handler.post { Toast.makeText(this, "Обработанное фото сохранено", Toast.LENGTH_SHORT).show() }
            } catch (error: Exception) {
                handler.post { Toast.makeText(this, "Ошибка сохранения: ${error.localizedMessage}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        version.incrementAndGet()
        executor.shutdown()
    }
}

private object ClassicImageProcessor {
    fun process(source: Bitmap, brightness: Int, contrast: Float, saturation: Float, warmth: Int, vignette: Int, rotation: Int): Bitmap {
        val width = source.width
        val height = source.height
        val input = IntArray(width * height)
        source.getPixels(input, 0, width, 0, 0, width, height)
        val output = IntArray(input.size)
        val cx = width / 2f
        val cy = height / 2f
        val sat = saturation.coerceIn(0f, 2f)
        val con = contrast.coerceIn(0f, 2f)
        for (y in 0 until height) for (x in 0 until width) {
            val color = input[y * width + x]
            val a = Color.alpha(color)
            val gray = 0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)
            var red = gray + (Color.red(color) - gray) * sat
            var green = gray + (Color.green(color) - gray) * sat
            var blue = gray + (Color.blue(color) - gray) * sat
            red = (red - 127.5f) * con + 127.5f + brightness + warmth * 0.55f
            green = (green - 127.5f) * con + 127.5f + brightness
            blue = (blue - 127.5f) * con + 127.5f + brightness - warmth * 0.55f
            if (vignette > 0) {
                val dx = (x - cx) / cx.coerceAtLeast(1f)
                val dy = (y - cy) / cy.coerceAtLeast(1f)
                val factor = (1f - vignette / 100f * 0.55f * (dx * dx + dy * dy) / 2f).coerceAtLeast(0.35f)
                red *= factor; green *= factor; blue *= factor
            }
            output[y * width + x] = Color.argb(a, red.toInt().coerceIn(0, 255), green.toInt().coerceIn(0, 255), blue.toInt().coerceIn(0, 255))
        }
        val adjusted = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        adjusted.setPixels(output, 0, width, 0, 0, width, height)
        if (rotation == 0) return adjusted
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        val rotated = Bitmap.createBitmap(adjusted, 0, 0, width, height, matrix, true)
        adjusted.recycle()
        return rotated
    }
}
