package com.ewik100.ultraphoto

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

class EditorActivity : ComponentActivity() {
    private lateinit var imageView: ImageView
    private lateinit var infoText: TextView
    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val renderId = AtomicInteger(0)
    private val controls = mutableListOf<Control>()

    private var original: Bitmap? = null
    private var edited: Bitmap? = null
    private var exposure = 0
    private var contrast = 100
    private var highlights = 0
    private var shadows = 0
    private var saturation = 100
    private var vibrance = 0
    private var monochrome = false
    private var warmth = 0
    private var sharpness = 0
    private var vignette = 0
    private var rotation = 0

    private data class Control(
        val bar: SeekBar,
        val initial: Int,
        val value: TextView,
        val min: Int,
        val title: String,
        val suffix: String
    )

    private val openImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadImage(uri)
    }

    private val renderTask = Runnable { renderNow() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        buildUi()
        openImage.launch(arrayOf("image/*"))
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(BG)
        }

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(label("ULTRAPHOTO", 17f, Color.WHITE, true))
        brand.addView(label("DARKROOM  •  OFFLINE EDITOR", 9f, MUTED, true))
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(chip("ОТКРЫТЬ ФОТО") { openImage.launch(arrayOf("image/*")) })
        root.addView(header)
        root.addView(space(12))

        val previewCard = FrameLayout(this).apply {
            background = rounded(PANEL, 24)
            clipToOutline = true
        }
        imageView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = false
            setBackgroundColor(0xFF090A10.toInt())
            contentDescription = "Предпросмотр редактируемой фотографии"
        }
        previewCard.addView(imageView, FrameLayout.LayoutParams(-1, -1))
        infoText = label("ВЫБЕРИ ФОТОГРАФИЮ", 10f, MUTED, true).apply {
            gravity = Gravity.CENTER
        }
        previewCard.addView(infoText, FrameLayout.LayoutParams(-1, -1))
        root.addView(previewCard, LinearLayout.LayoutParams(-1, 0, 1.0f))
        root.addView(space(12))

        val toolScroll = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_NEVER
            background = rounded(PANEL, 24)
            clipToOutline = true
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        val tools = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tools.addView(label("БЫСТРЫЕ ОБРАБОТКИ", 10f, MUTED, true))
        tools.addView(space(8))
        val presets = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        presets.addView(chip("NATURAL") { applyPreset(0) }, LinearLayout.LayoutParams(0, dp(38), 1f))
        presets.addView(spaceH(6))
        presets.addView(chip("CINEMA") { applyPreset(1) }, LinearLayout.LayoutParams(0, dp(38), 1f))
        presets.addView(spaceH(6))
        presets.addView(chip("WARM") { applyPreset(2) }, LinearLayout.LayoutParams(0, dp(38), 1f))
        presets.addView(spaceH(6))
        presets.addView(chip("B&W") { applyPreset(3) }, LinearLayout.LayoutParams(0, dp(38), 1f))
        tools.addView(presets)
        tools.addView(space(12))
        tools.addView(label("ТОЧНАЯ НАСТРОЙКА", 10f, MUTED, true))
        tools.addView(space(6))

        tools.addView(slider("Экспозиция", -20, 20, 0, " EV") { exposure = it; scheduleRender() })
        tools.addView(slider("Контраст", 50, 160, 100, "%") { contrast = it; scheduleRender() })
        tools.addView(slider("Света", -100, 100, 0, "") { highlights = it; scheduleRender() })
        tools.addView(slider("Тени", -100, 100, 0, "") { shadows = it; scheduleRender() })
        tools.addView(slider("Насыщенность", 0, 200, 100, "%") {
            saturation = it
            monochrome = false
            scheduleRender()
        })
        tools.addView(slider("Vibrance", -100, 100, 0, "") {
            vibrance = it
            monochrome = false
            scheduleRender()
        })
        tools.addView(slider("Температура", -60, 60, 0, "") { warmth = it; scheduleRender() })
        tools.addView(slider("Резкость", 0, 100, 0, "") { sharpness = it; scheduleRender() })
        tools.addView(slider("Виньетка", 0, 100, 0, "") { vignette = it; scheduleRender() })
        toolScroll.addView(tools)
        root.addView(toolScroll, LinearLayout.LayoutParams(-1, dp(270)))

        root.addView(space(10))
        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        actions.addView(chip("ПОВОРОТ ↻") { rotation = (rotation + 90) % 360; scheduleRender() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(spaceH(8))
        actions.addView(chip("СБРОС") { resetEdits() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(spaceH(8))
        actions.addView(chip("СОХРАНИТЬ") { saveImage() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(actions)
        setContentView(root)
    }

    private fun slider(
        title: String,
        minValue: Int,
        maxValue: Int,
        initial: Int,
        suffix: String,
        onChange: (Int) -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(label(title, 12f, TEXT, false), LinearLayout.LayoutParams(0, -2, 1f))
        val value = label(initial.toString() + suffix, 10f, ACCENT, true)
        header.addView(value)
        row.addView(header)
        val bar = SeekBar(this).apply {
            max = maxValue - minValue
            progress = initial - minValue
        }
        controls.add(Control(bar, initial - minValue, value, minValue, title, suffix))
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val current = progress + minValue
                value.text = formatControlValue(title, current, suffix)
                onChange(current)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        row.addView(bar)
        return row
    }

    private fun formatControlValue(title: String, value: Int, suffix: String): String {
        return if (title == "Экспозиция") {
            String.format(Locale.US, "%.1f EV", value / 10f)
        } else {
            value.toString() + suffix
        }
    }

    private fun applyPreset(preset: Int) {
        when (preset) {
            0 -> { exposure = 0; contrast = 100; highlights = 0; shadows = 0; saturation = 100; vibrance = 0; monochrome = false; warmth = 0; sharpness = 0; vignette = 0 }
            1 -> { exposure = -2; contrast = 118; highlights = -12; shadows = 18; saturation = 112; vibrance = 18; monochrome = false; warmth = -8; sharpness = 12; vignette = 22 }
            2 -> { exposure = 2; contrast = 108; highlights = -20; shadows = 12; saturation = 108; vibrance = 14; monochrome = false; warmth = 24; sharpness = 8; vignette = 8 }
            3 -> { exposure = 0; contrast = 112; highlights = -10; shadows = 12; saturation = 0; vibrance = 0; monochrome = true; warmth = 0; sharpness = 10; vignette = 14 }
        }
        syncControls()
        scheduleRender()
    }

    private fun syncControls() {
        val values = listOf(exposure, contrast, highlights, shadows, saturation, vibrance, warmth, sharpness, vignette)
        controls.forEachIndexed { index, control ->
            val value = values[index]
            control.bar.progress = value - control.min
            control.value.text = formatControlValue(control.title, value, control.suffix)
        }
    }

    private fun loadImage(uri: Uri) {
        renderId.incrementAndGet()
        infoText.text = "ЗАГРУЗКА ФОТОГРАФИИ…"
        worker.execute {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IllegalArgumentException("Некорректное изображение")
                var sample = 1
                while (bounds.outWidth / sample > MAX_PREVIEW_SIDE || bounds.outHeight / sample > MAX_PREVIEW_SIDE) sample *= 2
                val options = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, options)
                } ?: throw IllegalStateException("Не удалось прочитать изображение")
                val mutable = decoded.copy(Bitmap.Config.ARGB_8888, true)
                if (mutable !== decoded) decoded.recycle()
                mainHandler.post {
                    if (isFinishing || isDestroyed) {
                        mutable.recycle()
                        return@post
                    }
                    val previous = edited
                    original = mutable
                    edited = mutable
                    imageView.setImageBitmap(mutable)
                    infoText.visibility = View.GONE
                    if (previous != null && previous !== mutable && previous !== original) previous.recycle()
                    resetEdits()
                }
            } catch (error: Exception) {
                mainHandler.post {
                    infoText.visibility = View.VISIBLE
                    infoText.text = "НЕ УДАЛОСЬ ОТКРЫТЬ ФОТО"
                    Toast.makeText(this, error.localizedMessage ?: "Ошибка чтения", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun scheduleRender() {
        mainHandler.removeCallbacks(renderTask)
        mainHandler.postDelayed(renderTask, 90)
    }

    private fun renderNow() {
        val source = original ?: return
        val id = renderId.incrementAndGet()
        val p = Params(
            exposure / 10f, contrast / 100f, highlights / 100f, shadows / 100f,
            saturation / 100f, vibrance / 100f, warmth, sharpness / 100f, vignette / 100f, rotation, monochrome
        )
        worker.execute {
            val result = ClassicImageProcessor.render(source, p) { id != renderId.get() }
                ?: return@execute
            if (id != renderId.get()) {
                result.recycle()
                return@execute
            }
            mainHandler.post {
                if (isFinishing || isDestroyed || id != renderId.get()) {
                    result.recycle()
                    return@post
                }
                val previous = edited
                edited = result
                imageView.setImageBitmap(result)
                if (previous != null && previous !== source && previous !== result && !previous.isRecycled) previous.recycle()
            }
        }
    }

    private fun resetEdits() {
        exposure = 0; contrast = 100; highlights = 0; shadows = 0
        saturation = 100; vibrance = 0; monochrome = false
        warmth = 0; sharpness = 0; vignette = 0; rotation = 0
        syncControls()
        renderId.incrementAndGet()
        mainHandler.removeCallbacks(renderTask)
        original?.let {
            val previous = edited
            edited = it
            imageView.setImageBitmap(it)
            if (previous != null && previous !== it && !previous.isRecycled) previous.recycle()
            infoText.visibility = View.GONE
        }
    }

    private fun saveImage() {
        val bitmap = edited ?: original
        if (bitmap == null) {
            Toast.makeText(this, "Сначала открой фотографию", Toast.LENGTH_SHORT).show()
            return
        }
        val snapshot = try { bitmap.copy(Bitmap.Config.ARGB_8888, false) } catch (_: Exception) {
            Toast.makeText(this, "Недостаточно памяти для экспорта", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Сохранение…", Toast.LENGTH_SHORT).show()
        worker.execute {
            var uri: Uri? = null
            try {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "UltraPhoto_Edit_$stamp.jpg")
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/UltraPhoto")
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                }
                val outputUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Не удалось создать файл")
                uri = outputUri
                val stream = contentResolver.openOutputStream(outputUri)
                    ?: throw IllegalStateException("Не удалось открыть файл для записи")
                stream.use {
                    if (!snapshot.compress(Bitmap.CompressFormat.JPEG, 98, it)) {
                        throw IllegalStateException("JPEG-кодирование не удалось")
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    contentResolver.update(outputUri, ready, null, null)
                }
                mainHandler.post { Toast.makeText(this, "Фото сохранено · Pictures/UltraPhoto", Toast.LENGTH_LONG).show() }
            } catch (error: Exception) {
                uri?.let { contentResolver.delete(it, null, null) }
                mainHandler.post { Toast.makeText(this, "Ошибка сохранения: " + (error.localizedMessage ?: "неизвестно"), Toast.LENGTH_LONG).show() }
            } finally {
                snapshot.recycle()
            }
        }
    }

    private fun chip(title: String, action: () -> Unit) = TextView(this).apply {
        text = title
        gravity = Gravity.CENTER
        textSize = 10f
        letterSpacing = 0.03f
        setTextColor(Color.WHITE)
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
        setPadding(dp(10), dp(8), dp(10), dp(8))
        background = rounded(SURFACE, 16)
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun label(textValue: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = textValue
        textSize = size
        setTextColor(color)
        typeface = android.graphics.Typeface.create(
            "sans-serif" + if (bold) "-medium" else "",
            if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
        )
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radius).toFloat()
        setColor(color)
        setStroke(dp(1), 0x223D3D59)
    }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun spaceH(width: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(width), 1)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        mainHandler.removeCallbacks(renderTask)
        renderId.incrementAndGet()
        worker.shutdownNow()
        super.onDestroy()
    }

    private data class Params(
        val exposure: Float,
        val contrast: Float,
        val highlights: Float,
        val shadows: Float,
        val saturation: Float,
        val vibrance: Float,
        val warmth: Int,
        val sharpness: Float,
        val vignette: Float,
        val rotation: Int,
        val monochrome: Boolean
    )

    private object ClassicImageProcessor {
        fun render(source: Bitmap, p: Params, cancelled: () -> Boolean): Bitmap? {
            val width = source.width
            val height = source.height
            val pixels = IntArray(width * height)
            source.getPixels(pixels, 0, width, 0, 0, width, height)
            val output = IntArray(pixels.size)
            val cx = width / 2f
            val cy = height / 2f
            val maxDist = sqrt(cx * cx + cy * cy).coerceAtLeast(1f)
            val exposureGain = 2f.pow(p.exposure.coerceIn(-2f, 2f))
            val con = p.contrast.coerceIn(0.5f, 1.6f)
            val warm = p.warmth.coerceIn(-60, 60) * 0.75f
            val vignetteStrength = p.vignette.coerceIn(0f, 1f) * 0.65f
            val sharpen = p.sharpness.coerceIn(0f, 1f) * 0.75f

            for (y in 0 until height) {
                if (cancelled()) return null
                for (x in 0 until width) {
                    val index = y * width + x
                    val pixel = pixels[index]
                    val alpha = Color.alpha(pixel)
                    var red = Color.red(pixel).toFloat() * exposureGain
                    var green = Color.green(pixel).toFloat() * exposureGain
                    var blue = Color.blue(pixel).toFloat() * exposureGain

                    val luminance = (0.2126f * red + 0.7152f * green + 0.0722f * blue).coerceIn(0f, 255f) / 255f
                    val highlightMask = smoothstep(0.42f, 0.95f, luminance)
                    val shadowMask = 1f - smoothstep(0.12f, 0.68f, luminance)
                    val highlightShift = -p.highlights * 0.24f * highlightMask * 255f
                    val shadowShift = p.shadows * 0.22f * shadowMask * 255f
                    red += highlightShift + shadowShift
                    green += highlightShift + shadowShift
                    blue += highlightShift + shadowShift

                    red = (red - 127.5f) * con + 127.5f
                    green = (green - 127.5f) * con + 127.5f
                    blue = (blue - 127.5f) * con + 127.5f

                    val gray = 0.2126f * red + 0.7152f * green + 0.0722f * blue
                    if (p.monochrome) {
                        red = gray
                        green = gray
                        blue = gray
                    } else {
                        val maxChannel = max(red, max(green, blue))
                        val minChannel = min(red, min(green, blue))
                        val chroma = ((maxChannel - minChannel) / 255f).coerceIn(0f, 1f)
                        val adaptiveVibrance = 1f + p.vibrance.coerceIn(-1f, 1f) * (1f - chroma) * 0.9f
                        val saturationGain = (p.saturation.coerceIn(0f, 2f) * adaptiveVibrance).coerceIn(0f, 2f)
                        red = gray + (red - gray) * saturationGain
                        green = gray + (green - gray) * saturationGain
                        blue = gray + (blue - gray) * saturationGain
                    }

                    red += warm
                    blue -= warm
                    if (p.warmth < 0) green += -warm * 0.08f else green += warm * 0.04f

                    if (sharpen > 0f && x in 1 until width - 1 && y in 1 until height - 1) {
                        val left = pixels[index - 1]
                        val right = pixels[index + 1]
                        val up = pixels[index - width]
                        val down = pixels[index + width]
                        val blurredR = (Color.red(left) + Color.red(right) + Color.red(up) + Color.red(down)) * 0.25f
                        val blurredG = (Color.green(left) + Color.green(right) + Color.green(up) + Color.green(down)) * 0.25f
                        val blurredB = (Color.blue(left) + Color.blue(right) + Color.blue(up) + Color.blue(down)) * 0.25f
                        red += (Color.red(pixel) - blurredR) * sharpen
                        green += (Color.green(pixel) - blurredG) * sharpen
                        blue += (Color.blue(pixel) - blurredB) * sharpen
                    }

                    if (vignetteStrength > 0f) {
                        val dx = (x - cx) / maxDist
                        val dy = (y - cy) / maxDist
                        val distance = (dx * dx + dy * dy).coerceIn(0f, 1f)
                        val factor = (1f - distance * vignetteStrength).coerceAtLeast(0.35f)
                        red *= factor
                        green *= factor
                        blue *= factor
                    }

                    output[index] = Color.argb(
                        alpha,
                        red.toInt().coerceIn(0, 255),
                        green.toInt().coerceIn(0, 255),
                        blue.toInt().coerceIn(0, 255)
                    )
                }
            }

            val adjusted = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            adjusted.setPixels(output, 0, width, 0, 0, width, height)
            if (p.rotation == 0) return adjusted
            val matrix = Matrix().apply { postRotate(p.rotation.toFloat()) }
            val rotated = Bitmap.createBitmap(adjusted, 0, 0, width, height, matrix, true)
            adjusted.recycle()
            return rotated
        }

        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }

    companion object {
        private const val MAX_PREVIEW_SIDE = 3000
        private const val BG = 0xFF0B0B12.toInt()
        private const val PANEL = 0xFF171722.toInt()
        private const val SURFACE = 0xFF252536.toInt()
        private const val ACCENT = 0xFFB88CFF.toInt()
        private const val MUTED = 0xFFA8A5BA.toInt()
        private const val TEXT = 0xFFF3F0FA.toInt()
    }
}
