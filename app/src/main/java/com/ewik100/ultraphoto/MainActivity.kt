package com.ewik100.ultraphoto

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionSessionConfig
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * UltraPhoto Pro camera screen.
 *
 * CameraX owns the normal auto-exposure, auto-focus and auto-white-balance pipeline.
 * OEM Night/HDR modes are exposed only after the Camera Extensions API confirms support.
 */
class MainActivity : ComponentActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var gridOverlay: GridOverlay
    private lateinit var proPanel: LinearLayout
    private lateinit var zoomRow: LinearLayout
    private lateinit var shutter: FrameLayout
    private lateinit var shutterLabel: TextView
    private lateinit var shutterFill: View
    private lateinit var statusText: TextView
    private lateinit var modePhoto: TextView
    private lateinit var modeVideo: TextView
    private lateinit var flashChip: TextView
    private lateinit var rawChip: TextView
    private lateinit var ultraHdrChip: TextView
    private lateinit var gridChip: TextView
    private lateinit var lowLightChip: TextView
    private lateinit var extensionStatus: TextView
    private lateinit var exposureBar: SeekBar

    private var provider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null

    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var isVideoMode = false
    private var proVisible = false
    private var gridEnabled = false
    private var lowLightEnabled = false
    private var selectedExtension: Int? = null
    private var requestedFormat = FORMAT_JPEG
    private var actualFormat = ImageCapture.OUTPUT_FORMAT_JPEG
    private var supportsRaw = false
    private var supportsUltraHdr = false
    private var flashIndex = 0
    private var pinchInProgress = false

    private val flashModes = intArrayOf(
        ImageCapture.FLASH_MODE_AUTO,
        ImageCapture.FLASH_MODE_OFF,
        ImageCapture.FLASH_MODE_ON
    )
    private val flashNames = arrayOf("Вспышка · AUTO", "Вспышка · OFF", "Вспышка · ON")

    private val mainExecutor by lazy { ContextCompat.getMainExecutor(this) }

    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) initializeCamera()
        else Toast.makeText(this, "Для съёмки требуется доступ к камере", Toast.LENGTH_LONG).show()
    }

    private val audioPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> startRecording(granted) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(9, 12, 17)
        window.navigationBarColor = Color.rgb(9, 12, 17)
        window.decorView.systemUiVisibility = 0
        buildCameraUi()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            initializeCamera()
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun buildCameraUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(CANVAS) }

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        root.addView(previewView, FrameLayout.LayoutParams(-1, -1))

        gridOverlay = GridOverlay(this).apply { visibility = View.GONE }
        root.addView(gridOverlay, FrameLayout.LayoutParams(-1, -1))

        configurePreviewGestures()

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brand.addView(text("ULTRAPHOTO", 17f, Color.WHITE, true))
        brand.addView(text("PRO CAMERA  •  OFFLINE", 9f, MUTED, false))
        top.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(chip("ГАЛЕРЕЯ", false) { openEditor() })
        root.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        val bottomScroll = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_NEVER
            background = rounded(PANEL, 30)
            clipToOutline = true
            setPadding(dp(15), dp(14), dp(15), dp(16))
        }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        statusText = text("АВТО · МАКСИМАЛЬНО ДОСТУПНОЕ РАЗРЕШЕНИЕ", 10f, MUTED, true)
        panel.addView(statusText)
        panel.addView(space(12))

        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        modePhoto = chip("ФОТО", true) { setVideoMode(false) }
        modeVideo = chip("ВИДЕО", false) { setVideoMode(true) }
        modes.addView(modePhoto, LinearLayout.LayoutParams(0, dp(40), 1f))
        modes.addView(spaceHorizontal(8))
        modes.addView(modeVideo, LinearLayout.LayoutParams(0, dp(40), 1f))
        modes.addView(spaceHorizontal(8))
        modes.addView(chip("НОЧЬ", false) { setExtension(ExtensionMode.NIGHT) })
        modes.addView(spaceHorizontal(6))
        modes.addView(chip("HDR", false) { setExtension(ExtensionMode.HDR) })
        modes.addView(spaceHorizontal(6))
        modes.addView(chip("АВТО", false) { setExtension(ExtensionMode.AUTO) })
        panel.addView(horizontalScroll(modes))
        panel.addView(space(10))

        zoomRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        panel.addView(zoomRow)
        panel.addView(space(12))

        val captureControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        flashChip = chip(flashNames[flashIndex], false) { cycleFlash() }
        captureControls.addView(flashChip, LinearLayout.LayoutParams(0, dp(46), 1f))
        captureControls.addView(spaceHorizontal(8))
        shutter = shutterButton()
        captureControls.addView(shutter, LinearLayout.LayoutParams(dp(76), dp(76)))
        captureControls.addView(spaceHorizontal(8))
        captureControls.addView(chip("КАМЕРА ↻", false) { switchCamera() }, LinearLayout.LayoutParams(0, dp(46), 1f))
        panel.addView(captureControls)
        panel.addView(space(10))

        val settingsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        settingsRow.addView(chip("PRO НАСТРОЙКИ", true) {
            proVisible = !proVisible
            proPanel.visibility = if (proVisible) View.VISIBLE else View.GONE
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        panel.addView(settingsRow)

        proPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(12), 0, 0)
        }

        proPanel.addView(text("ЭКСПОКОРРЕКЦИЯ", 10f, MUTED, true))
        exposureBar = SeekBar(this).apply { max = 1000; progress = 500 }
        exposureBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val range = camera?.cameraInfo?.exposureState?.exposureCompensationRange ?: return
                val index = range.lower + ((range.upper - range.lower) * progress / 1000f).toInt()
                camera?.cameraControl?.setExposureCompensationIndex(index)
            }
            override fun onStartTrackingTouch(bar: SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
        proPanel.addView(exposureBar, LinearLayout.LayoutParams(-1, dp(36)))

        extensionStatus = text("Возможности камеры проверяются после подключения.", 10f, MUTED, false)
        proPanel.addView(extensionStatus)
        proPanel.addView(space(8))

        val qualityRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rawChip = chip("RAW / DNG", false) { chooseFormat(FORMAT_RAW) }
        ultraHdrChip = chip("ULTRA HDR", false) { chooseFormat(FORMAT_ULTRA_HDR) }
        qualityRow.addView(rawChip, LinearLayout.LayoutParams(0, dp(42), 1f))
        qualityRow.addView(spaceHorizontal(8))
        qualityRow.addView(ultraHdrChip, LinearLayout.LayoutParams(0, dp(42), 1f))
        proPanel.addView(qualityRow)
        proPanel.addView(space(8))

        val utilityRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        gridChip = chip("СЕТКА: OFF", false) { toggleGrid() }
        lowLightChip = chip("LOW LIGHT", false) { toggleLowLightBoost() }
        utilityRow.addView(gridChip, LinearLayout.LayoutParams(0, dp(42), 1f))
        utilityRow.addView(spaceHorizontal(8))
        utilityRow.addView(lowLightChip, LinearLayout.LayoutParams(0, dp(42), 1f))
        proPanel.addView(utilityRow)
        panel.addView(proPanel)

        panel.addView(space(8))
        panel.addView(text("АВТОФОКУС · АВТОЭКСПОЗИЦИЯ · АВТОБАЛАНС БЕЛОГО", 9f, MUTED, true))

        bottomScroll.addView(panel)
        val bottomParams = FrameLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        bottomParams.setMargins(dp(10), 0, dp(10), dp(10))
        root.addView(bottomScroll, bottomParams)

        setContentView(root)
        rebuildZoomChips()
    }

    private fun configurePreviewGestures() {
        val scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                pinchInProgress = true
                val state = camera?.cameraInfo?.zoomState?.value ?: return true
                val target = (state.zoomRatio * detector.scaleFactor).coerceIn(state.minZoomRatio, state.maxZoomRatio)
                camera?.cameraControl?.setZoomRatio(target)
                return true
            }
        })
        previewView.setOnTouchListener { _, event ->
            scaleDetector.onTouchEvent(event)
            if (event.action == MotionEvent.ACTION_DOWN) pinchInProgress = false
            if (event.action == MotionEvent.ACTION_UP && !pinchInProgress && event.pointerCount == 1) {
                val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                val action = FocusMeteringAction.Builder(point)
                    .setAutoCancelDuration(5, TimeUnit.SECONDS)
                    .build()
                camera?.cameraControl?.startFocusAndMetering(action)
            }
            true
        }
    }

    private fun initializeCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                provider = future.get()
                val managerFuture = ExtensionsManager.getInstanceAsync(this, provider!!)
                managerFuture.addListener({
                    extensionsManager = try { managerFuture.get() } catch (_: Exception) { null }
                    bindCamera()
                }, mainExecutor)
            } catch (error: Exception) {
                toast("Камера не запустилась: " + (error.localizedMessage ?: "ошибка"))
            }
        }, mainExecutor)
    }

    private fun bindCamera() {
        val cameraProvider = provider ?: return
        val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
        try {
            cameraProvider.unbindAll()
            camera = null
            imageCapture = null
            videoCapture = null
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }

            if (isVideoMode) {
                val recorder = Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.from(
                            Quality.UHD,
                            FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD)
                        )
                    )
                    .build()
                val video = VideoCapture.withOutput(recorder)
                videoCapture = video
                camera = cameraProvider.bindToLifecycle(this, selector, preview, video)
                statusText.text = "ВИДЕО · 4K ПРИ ПОДДЕРЖКЕ УСТРОЙСТВОМ · ИНАЧЕ ЛУЧШЕЕ ДОСТУПНОЕ"
                updateCapabilityUi()
                return
            }

            val manager = extensionsManager
            val extension = selectedExtension
            val extensionAvailable = extension != null && manager != null &&
                try { manager.isExtensionAvailable(selector, extension) } catch (_: Exception) { false }

            val capabilityInfo = if (extensionAvailable && manager != null && extension != null) {
                cameraProvider.getCameraInfo(selector, ExtensionSessionConfig(extension, manager))
            } else {
                cameraProvider.getCameraInfo(selector)
            }
            val supported = ImageCapture.getImageCaptureCapabilities(capabilityInfo).supportedOutputFormats
            supportsRaw = ImageCapture.OUTPUT_FORMAT_RAW in supported
            supportsUltraHdr = ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR in supported
            actualFormat = when {
                requestedFormat == FORMAT_RAW && supportsRaw -> ImageCapture.OUTPUT_FORMAT_RAW
                requestedFormat == FORMAT_ULTRA_HDR && supportsUltraHdr -> ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR
                else -> ImageCapture.OUTPUT_FORMAT_JPEG
            }

            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setJpegQuality(100)
                .setOutputFormat(actualFormat)
                .setPostviewEnabled(true)
                .build()
            capture.setFlashMode(flashModes[flashIndex])
            imageCapture = capture

            camera = if (extensionAvailable && manager != null && extension != null) {
                cameraProvider.bindToLifecycle(
                    this, selector,
                    ExtensionSessionConfig(extension, manager, preview, capture)
                )
            } else {
                cameraProvider.bindToLifecycle(this, selector, preview, capture)
            }

            if (requestedFormat == FORMAT_RAW && !supportsRaw) {
                toast("RAW / DNG не поддерживается текущим модулем камеры")
            } else if (requestedFormat == FORMAT_ULTRA_HDR && !supportsUltraHdr) {
                toast("Ultra HDR недоступен на этом модуле камеры")
            }
            statusText.text = when (selectedExtension) {
                ExtensionMode.NIGHT -> "НОЧЬ · ОБРАБОТКА ПРОШИВКОЙ КАМЕРЫ"
                ExtensionMode.HDR -> "HDR · РАСШИРЕННЫЙ ДИАПАЗОН"
                ExtensionMode.AUTO -> "AUTO · АВТОВЫБОР СЦЕНЫ КАМЕРОЙ"
                else -> "АВТО · МАКСИМАЛЬНОЕ ДОСТУПНОЕ РАЗРЕШЕНИЕ"
            }
            updateCapabilityUi()
            updateExposureControl()
            rebuildZoomChips()
        } catch (error: Exception) {
            selectedExtension = null
            try {
                cameraProvider.unbindAll()
                val fallbackPreview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val fallbackCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setJpegQuality(100)
                    .build()
                imageCapture = fallbackCapture
                camera = cameraProvider.bindToLifecycle(this, selector, fallbackPreview, fallbackCapture)
                statusText.text = "АВТО · СОВМЕСТИМЫЙ РЕЖИМ"
                updateCapabilityUi()
            } catch (fallbackError: Exception) {
                toast("Не удалось открыть этот объектив: " + (fallbackError.localizedMessage ?: "ошибка"))
            }
        }
    }

    private fun updateCapabilityUi() {
        rawChip.isEnabled = !isVideoMode && supportsRaw
        ultraHdrChip.isEnabled = !isVideoMode && supportsUltraHdr
        rawChip.alpha = if (rawChip.isEnabled) 1f else 0.4f
        ultraHdrChip.alpha = if (ultraHdrChip.isEnabled) 1f else 0.4f
        rawChip.text = if (actualFormat == ImageCapture.OUTPUT_FORMAT_RAW) "RAW / DNG ✓" else "RAW / DNG"
        ultraHdrChip.text = if (actualFormat == ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR) "ULTRA HDR ✓" else "ULTRA HDR"
        val cameraInfo = camera?.cameraInfo
        val ev = cameraInfo?.exposureState?.exposureCompensationRange
        val parts = mutableListOf<String>()
        parts.add(if (supportsRaw) "RAW" else "RAW недоступен")
        parts.add(if (supportsUltraHdr) "Ultra HDR" else "Ultra HDR недоступен")
        parts.add(if (cameraInfo?.isLowLightBoostSupported == true) "Low-light boost" else "Low-light boost недоступен")
        parts.add(if (ev != null && ev.lower != ev.upper) "EV" else "EV фиксирован")
        extensionStatus.text = parts.joinToString("  ·  ")
        lowLightChip.isEnabled = cameraInfo?.isLowLightBoostSupported == true
        lowLightChip.alpha = if (lowLightChip.isEnabled) 1f else 0.4f
        rawChip.background = rounded(if (actualFormat == ImageCapture.OUTPUT_FORMAT_RAW) ACCENT_DARK else SURFACE, 18)
        ultraHdrChip.background = rounded(if (actualFormat == ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR) ACCENT_DARK else SURFACE, 18)
    }

    private fun updateExposureControl() {
        val state = camera?.cameraInfo?.exposureState ?: return
        val range = state.exposureCompensationRange
        exposureBar.isEnabled = range.lower != range.upper
        val span = (range.upper - range.lower).coerceAtLeast(1)
        exposureBar.progress = (((state.exposureCompensationIndex - range.lower).toFloat() / span) * 1000).toInt()
    }

    private fun setExtension(mode: Int) {
        if (isVideoMode) setVideoMode(false)
        val manager = extensionsManager
        val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
        if (manager == null || !try { manager.isExtensionAvailable(selector, mode) } catch (_: Exception) { false }) {
            toast("Этот режим не предоставлен прошивкой камеры на выбранном объективе")
            return
        }
        selectedExtension = if (selectedExtension == mode) null else mode
        bindCamera()
    }

    private fun setVideoMode(enabled: Boolean) {
        if (enabled == isVideoMode) return
        if (activeRecording != null) stopRecording()
        isVideoMode = enabled
        if (enabled) selectedExtension = null
        modePhoto.background = rounded(if (!enabled) ACCENT_DARK else SURFACE, 18)
        modeVideo.background = rounded(if (enabled) ACCENT_DARK else SURFACE, 18)
        shutterLabel.text = if (enabled) "REC" else ""
        shutterFill.background = oval(if (enabled) 0xFFE45B52.toInt() else ACCENT)
        bindCamera()
    }

    private fun switchCamera() {
        if (activeRecording != null) stopRecording()
        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        selectedExtension = null
        bindCamera()
    }

    private fun chooseFormat(format: Int) {
        if (isVideoMode) return
        if (format == FORMAT_RAW && !supportsRaw) {
            toast("RAW / DNG не поддерживается")
            return
        }
        if (format == FORMAT_ULTRA_HDR && !supportsUltraHdr) {
            toast("Ultra HDR не поддерживается")
            return
        }
        requestedFormat = if (requestedFormat == format) FORMAT_JPEG else format
        bindCamera()
    }

    private fun cycleFlash() {
        flashIndex = (flashIndex + 1) % flashModes.size
        imageCapture?.setFlashMode(flashModes[flashIndex])
        flashChip.text = flashNames[flashIndex]
    }

    private fun toggleGrid() {
        gridEnabled = !gridEnabled
        gridOverlay.visibility = if (gridEnabled) View.VISIBLE else View.GONE
        gridChip.text = if (gridEnabled) "СЕТКА: ON" else "СЕТКА: OFF"
        gridChip.background = rounded(if (gridEnabled) ACCENT_DARK else SURFACE, 18)
    }

    private fun toggleLowLightBoost() {
        val currentCamera = camera ?: return
        if (!currentCamera.cameraInfo.isLowLightBoostSupported) {
            toast("Low-light boost не поддерживается этой камерой")
            return
        }
        lowLightEnabled = !lowLightEnabled
        currentCamera.cameraControl.enableLowLightBoostAsync(lowLightEnabled)
        lowLightChip.text = if (lowLightEnabled) "LOW LIGHT: ON" else "LOW LIGHT"
        lowLightChip.background = rounded(if (lowLightEnabled) ACCENT_DARK else SURFACE, 18)
    }

    private fun rebuildZoomChips() {
        if (!::zoomRow.isInitialized) return
        zoomRow.removeAllViews()
        val state = camera?.cameraInfo?.zoomState?.value
        if (state == null) {
            zoomRow.addView(text("ЗУМ", 10f, MUTED, true))
            return
        }
        val candidates = listOf(0.6f, 1f, 2f, 3f, 5f)
            .filter { it >= state.minZoomRatio && it <= state.maxZoomRatio }
        val targets = if (candidates.isEmpty()) listOf(state.zoomRatio) else candidates
        targets.forEachIndexed { index, ratio ->
            val label = when {
                ratio < 1f -> "0.6×"
                ratio % 1f == 0f -> ratio.toInt().toString() + "×"
                else -> String.format(Locale.US, "%.1f×", ratio)
            }
            val item = chip(label, false) { camera?.cameraControl?.setZoomRatio(ratio) }
            val params = LinearLayout.LayoutParams(0, dp(36), 1f)
            if (index > 0) params.marginStart = dp(6)
            zoomRow.addView(item, params)
        }
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return
        val isRaw = capture.outputFormat == ImageCapture.OUTPUT_FORMAT_RAW
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val ext = if (isRaw) "dng" else "jpg"
        val mime = if (isRaw) "image/x-adobe-dng" else "image/jpeg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "UltraPhoto_" + stamp + "." + ext)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/UltraPhoto")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val output = ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ).build()
        capture.takePicture(output, mainExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                result.savedUri?.let { uri ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                        contentResolver.update(uri, ready, null, null)
                    }
                }
                toast(if (isRaw) "RAW / DNG сохранён" else "Фото сохранено")
            }
            override fun onError(exception: ImageCaptureException) {
                toast("Ошибка съёмки: " + (exception.localizedMessage ?: "неизвестная ошибка"))
            }
        })
    }

    private fun toggleVideoRecording() {
        if (activeRecording != null) {
            stopRecording()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startRecording(true)
        } else {
            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startRecording(withAudio: Boolean) {
        val capture = videoCapture ?: return
        try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME,
                    "UltraPhoto_Video_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4")
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/UltraPhoto")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }
            val options = MediaStoreOutputOptions.Builder(
                contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            ).setContentValues(values).build()
            var pending = capture.output.prepareRecording(this, options)
            if (withAudio) pending = pending.withAudioEnabled()
            activeRecording = pending.start(mainExecutor) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> {
                        shutterLabel.text = "STOP"
                        statusText.text = "ИДЁТ ЗАПИСЬ ВИДЕО"
                    }
                    is VideoRecordEvent.Status -> Unit
                    is VideoRecordEvent.Finalize -> {
                        activeRecording = null
                        shutterLabel.text = "REC"
                        event.outputResults.outputUri.takeIf { it != android.net.Uri.EMPTY }?.let { uri ->
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                                contentResolver.update(uri, ready, null, null)
                            }
                        }
                        if (event.hasError()) {
                            toast("Запись завершилась с ошибкой: " + event.error)
                        } else {
                            toast("Видео сохранено в Movies/UltraPhoto")
                        }
                        statusText.text = "ВИДЕО · 4K ПРИ ПОДДЕРЖКЕ УСТРОЙСТВОМ"
                        shutterLabel.text = "REC"
                    }
                }
            }
        } catch (error: Exception) {
            activeRecording = null
            toast("Не удалось начать запись: " + (error.localizedMessage ?: "ошибка"))
        }
    }

    private fun stopRecording() {
        activeRecording?.stop()
        activeRecording = null
        shutterLabel.text = "REC"
    }

    private fun openEditor() {
        startActivity(android.content.Intent(this, EditorActivity::class.java))
    }

    private fun chip(label: String, active: Boolean, action: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 10.5f
            letterSpacing = 0.03f
            setTextColor(if (active) Color.WHITE else 0xFFE5E8ED.toInt())
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            setPadding(dp(11), dp(8), dp(11), dp(8))
            background = rounded(if (active) ACCENT_DARK else SURFACE, 18)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
    }

    private fun shutterButton(): FrameLayout {
        return FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(4), Color.WHITE)
            }
            shutterFill = View(this@MainActivity).apply { background = oval(ACCENT) }
            addView(shutterFill, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))
            shutterLabel = TextView(this@MainActivity).apply {
                gravity = Gravity.CENTER
                textSize = 11f
                setTextColor(Color.WHITE)
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            }
            addView(shutterLabel, FrameLayout.LayoutParams(-1, -1))
            setOnClickListener {
                if (isVideoMode) toggleVideoRecording() else takePhoto()
            }
        }
    }

    private fun oval(color: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = android.graphics.Typeface.create(
                "sans-serif" + if (bold) "-medium" else "",
                if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
            )
            letterSpacing = if (size <= 10f) 0.04f else 0.01f
        }
    }

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
            setStroke(dp(1), 0x22FFFFFF)
        }
    }

    private fun horizontalScroll(child: View): HorizontalScrollView {
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(child, FrameLayout.LayoutParams(-2, -2))
        }
    }

    private fun space(height: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun spaceHorizontal(width: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(width), 1)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onResume() {
        super.onResume()
        if (provider != null && camera == null && ContextCompat.checkSelfPermission(
                this, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            bindCamera()
        }
    }

    override fun onDestroy() {
        activeRecording?.stop()
        activeRecording = null
        super.onDestroy()
    }

    companion object {
        private const val FORMAT_JPEG = 0
        private const val FORMAT_RAW = 1
        private const val FORMAT_ULTRA_HDR = 2
        private const val CANVAS = 0xFF090C11.toInt()
        private const val PANEL = 0xF0171C25.toInt()
        private const val SURFACE = 0xFF222A35.toInt()
        private const val ACCENT = 0xFFE7A66B.toInt()
        private const val ACCENT_DARK = 0xFF63432D.toInt()
        private const val MUTED = 0xFFAAB3C0.toInt()
    }
}
