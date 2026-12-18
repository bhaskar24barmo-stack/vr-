package com.barmo.vr

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.barmo.vr.browser.BarmoWebViewClient
import com.barmo.vr.browser.BrowserShortcuts
import com.barmo.vr.camera.CameraPassthroughController
import com.barmo.vr.core.DeviceCapabilities
import com.barmo.vr.core.PerformanceMode
import com.barmo.vr.core.PerformanceProfile
import com.barmo.vr.core.PermissionManager
import com.barmo.vr.core.ScreenCaptureManager
import com.barmo.vr.databinding.ActivityMainBinding
import com.barmo.vr.gestures.GestureEvent
import com.barmo.vr.gestures.GestureRecognizer
import com.barmo.vr.keyboard.VirtualKeyboardController
import com.barmo.vr.launcher.AppInfo
import com.barmo.vr.launcher.AppLauncherRepository
import com.barmo.vr.rendering.VrCalibration
import com.barmo.vr.settings.BarmoSettings
import com.barmo.vr.tracking.HandTrackerController
import com.barmo.vr.windows.VirtualWindow
import com.barmo.vr.windows.WindowManager
import com.barmo.vr.windows.WindowType
import com.barmo.vr.workspace.WorkspaceManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var deviceCapabilities: DeviceCapabilities
    private lateinit var appLauncherRepository: AppLauncherRepository
    private lateinit var workspaceManager: WorkspaceManager
    private lateinit var screenCaptureManager: ScreenCaptureManager
    private lateinit var virtualKeyboard: VirtualKeyboardController
    private lateinit var handTracker: HandTrackerController
    private lateinit var cameraController: CameraPassthroughController

    private val windowManager = WindowManager()
    private val gestureRecognizer = GestureRecognizer()
    private val windowViews = mutableMapOf<String, View>()

    private var currentSettings = BarmoSettings()
    private var currentProfile = PerformanceProfile.forMode(PerformanceMode.STANDARD)
    private var isVrMode = false
    private var cameraPermissionRequested = false
    private var handPointerDownTime = 0L
    private var handPointerX = 0f
    private var handPointerY = 0f
    private var handPointerVisible = false
    private var thermalLowMode = false
    private var vrExitButton: Button? = null
    private val vrCaptureHandler = Handler(Looper.getMainLooper())
    private val vrCaptureRunnable = object : Runnable {
        override fun run() {
            if (!isVrMode) return
            val browserBody = activeBrowserBody()
            if (browserBody != null && browserBody.width > 0 && browserBody.height > 0) {
                val bitmap = Bitmap.createBitmap(800, 450, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.BLACK)
                canvas.save()
                canvas.scale(800f / browserBody.width, 450f / browserBody.height)
                browserBody.draw(canvas)
                canvas.restore()
                if (handPointerVisible) {
                    val rootW = binding.rootContainer.width.toFloat().coerceAtLeast(1f)
                    val rootH = binding.rootContainer.height.toFloat().coerceAtLeast(1f)
                    val cursor = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(80, 220, 255)
                        style = Paint.Style.FILL
                    }
                    canvas.drawCircle(handPointerX / rootW * 800f, handPointerY / rootH * 450f, 12f, cursor)
                    cursor.color = Color.WHITE
                    canvas.drawCircle(handPointerX / rootW * 800f, handPointerY / rootH * 450f, 4f, cursor)
                }
                binding.vrGlSurfaceView.submitBrowserBitmap(bitmap)
            }
            vrCaptureHandler.postDelayed(this, 100L)
        }
    }

    private val thermalStatusListener = PowerManager.OnThermalStatusChangedListener { status ->
        runOnUiThread {
            val shouldThrottle = status >= PowerManager.THERMAL_STATUS_MODERATE
            if (thermalLowMode != shouldThrottle) {
                thermalLowMode = shouldThrottle
                applyPerformanceProfile()
                if (::cameraController.isInitialized && cameraController.running) {
                    cameraController.stop()
                    startCameraPassthrough()
                }
            }
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        cameraPermissionRequested = false
        if (results[android.Manifest.permission.CAMERA] == true) {
            startCameraPassthrough()
        } else {
            binding.cameraPreviewView.visibility = View.GONE
            Toast.makeText(this, R.string.camera_permission_needed, Toast.LENGTH_LONG).show()
        }
    }

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val ok = screenCaptureManager.onConsentResult(result.resultCode, result.data)
        Toast.makeText(
            this,
            if (ok) "Screen capture session active" else "Screen capture cancelled",
            Toast.LENGTH_SHORT
        ).show()
        binding.btnCapture.text = if (ok) "Stop Cap" else getString(R.string.screen_capture)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        enableImmersiveFullscreen()

        val app = application as BarmoApp
        deviceCapabilities = DeviceCapabilities.detect(this)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            (getSystemService(POWER_SERVICE) as PowerManager)
                .addThermalStatusListener(ContextCompat.getMainExecutor(this), thermalStatusListener)
        }
        appLauncherRepository = AppLauncherRepository(this, app.database)
        workspaceManager = WorkspaceManager(app.database)
        screenCaptureManager = ScreenCaptureManager(this)
        virtualKeyboard = VirtualKeyboardController(this, binding.virtualKeyboardContainer)

        binding.tvDeviceTelemetry.text = deviceCapabilities.compactTelemetry()

        handTracker = HandTrackerController(
            context = this,
            onState = { state ->
                runOnUiThread {
                    val events = gestureRecognizer.consume(state)
                    events.forEach(::handleGestureEvent)
                }
            },
            onStatusMessage = { msg ->
                runOnUiThread { binding.tvTrackingStatus.text = msg }
            }
        )
        handTracker.initialize()

        cameraController = CameraPassthroughController(
            context = this,
            onFrame = { proxy ->
                if (currentSettings.handTrackingEnabled) {
                    handTracker.processFrame(proxy, currentProfile)
                }
            },
            onCameraError = { msg ->
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.camera_failed), Toast.LENGTH_SHORT).show()
                    binding.cameraPreviewView.visibility = View.GONE
                    binding.tvTrackingStatus.text = "Virtual BG ($msg)"
                }
            }
        )

        setupDockListeners()
        binding.vrGlSurfaceView.setOnTouchListener { _, event ->
            if (!isVrMode) return@setOnTouchListener false
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                handPointerDownTime = SystemClock.uptimeMillis()
            }
            dispatchHandTouch(event.actionMasked, event.x, event.y)
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                handPointerDownTime = 0L
            }
            true
        }
        observeSettingsAndWindows()

        // Open default home hub window
        openOrFocusWindow(WindowType.HOME, "BARMO VR Home")
    }

    private fun startCameraPassthrough() {
        if (!currentSettings.passthroughEnabled || !PermissionManager.hasCameraPermission(this)) {
            binding.cameraPreviewView.visibility = View.GONE
            return
        }
        binding.cameraPreviewView.visibility = View.VISIBLE
        cameraController.start(this, binding.cameraPreviewView, currentProfile)
    }

    private fun applyPerformanceProfile() {
        val mode = if (thermalLowMode) PerformanceMode.LOW else currentSettings.performanceMode
        currentProfile = PerformanceProfile.forMode(mode)
        binding.vrGlSurfaceView.updateRenderScale(currentProfile.glRenderScale)
    }

    private fun setupDockListeners() {
        binding.btnApps.setOnClickListener { openOrFocusWindow(WindowType.LAUNCHER, "Android Apps") }
        binding.btnBrowser.setOnClickListener {
            openOrFocusWindow(WindowType.BROWSER, "Web Browser", "https://www.google.com")
        }
        binding.btnWorkspaces.setOnClickListener { openOrFocusWindow(WindowType.WORKSPACE, "Workspaces") }
        binding.btnKeyboard.setOnClickListener { virtualKeyboard.toggle() }
        binding.btnRecenter.setOnClickListener {
            binding.vrGlSurfaceView.recenter()
            Toast.makeText(this, "View recentered", Toast.LENGTH_SHORT).show()
        }
        binding.btnSettings.setOnClickListener { openOrFocusWindow(WindowType.SETTINGS, "Device & VR Settings") }
        binding.btnVrToggle.setOnClickListener { toggleVrMode() }
        binding.btnCapture.setOnClickListener {
            if (screenCaptureManager.isCapturing) {
                screenCaptureManager.stopCapture()
                binding.btnCapture.text = getString(R.string.screen_capture)
            } else {
                screenCaptureLauncher.launch(screenCaptureManager.createConsentIntent())
            }
        }
    }

    private fun toggleVrMode() {
        isVrMode = !isVrMode
        binding.vrGlSurfaceView.visibility = if (isVrMode) View.VISIBLE else View.GONE
        binding.btnVrToggle.text = if (isVrMode) getString(R.string.desktop_mode) else getString(R.string.vr_mode)
        if (isVrMode) {
            var hasBrowser = windowManager.windows.value.any { it.type == WindowType.BROWSER && !it.isMinimized }
            if (!hasBrowser) {
                openOrFocusWindow(WindowType.BROWSER, "VR Browser", "https://www.youtube.com")
            }
            binding.vrGlSurfaceView.bringToFront()
            val exit = vrExitButton ?: Button(this).apply {
                text = "EXIT VR"
                setOnClickListener { toggleVrMode() }
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END
                ).apply { setMargins(0, 20, 20, 0) }
                binding.rootContainer.addView(this)
                vrExitButton = this
            }
            exit.visibility = View.VISIBLE
            exit.bringToFront()
            vrCaptureHandler.removeCallbacks(vrCaptureRunnable)
            vrCaptureHandler.post(vrCaptureRunnable)
        } else {
            vrCaptureHandler.removeCallbacks(vrCaptureRunnable)
            vrExitButton?.visibility = View.GONE
            binding.btnVrToggle.bringToFront()
        }
        windowViews.values.forEach { window ->
            window.findViewWithTag<View>("vr-screen-controls")?.visibility =
                if (isVrMode) View.VISIBLE else View.GONE
        }
        Toast.makeText(
            this,
            if (isVrMode) "VR Browser (${binding.vrGlSurfaceView.sensorModeName()})"
            else "Virtual Desktop Mode",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun activeBrowserBody(): View? {
        val active = windowManager.windows.value
            .filter { it.type == WindowType.BROWSER && !it.isMinimized }
            .maxByOrNull { it.zIndex } ?: return null
        return windowViews[active.id]?.findViewWithTag("vr-browser-body")
    }

    private fun observeSettingsAndWindows() {
        val app = application as BarmoApp
        lifecycleScope.launch {
            app.settingsRepository.settingsFlow.collect { settings ->
                currentSettings = settings
                applyPerformanceProfile()
                binding.vrGlSurfaceView.updateCalibration(settings.calibration)
                if (!settings.passthroughEnabled) {
                    binding.cameraPreviewView.visibility = View.GONE
                    cameraController.stop()
                } else if (PermissionManager.hasCameraPermission(this@MainActivity)) {
                    binding.cameraPreviewView.visibility = View.VISIBLE
                    startCameraPassthrough()
                } else {
                    binding.cameraPreviewView.visibility = View.GONE
                    cameraController.stop()
                    if (!cameraPermissionRequested) {
                        cameraPermissionRequested = true
                        permissionLauncher.launch(arrayOf(android.Manifest.permission.CAMERA))
                    }
                }
            }
        }

        lifecycleScope.launch {
            windowManager.windows.collect { windows ->
                syncWindowViews(windows)
            }
        }
    }

    private fun openOrFocusWindow(type: WindowType, title: String, url: String? = null) {
        val created = windowManager.openWindow(type, title, currentProfile, url)
        if (created == null) {
            Toast.makeText(
                this,
                "Window limit reached (${currentProfile.maxVirtualWindows}) for ${currentProfile.mode.name} mode",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun syncWindowViews(windows: List<VirtualWindow>) {
        val activeIds = windows.map { it.id }.toSet()
        val toRemove = windowViews.keys.filter { it !in activeIds }
        toRemove.forEach { id ->
            windowViews.remove(id)?.let { binding.windowHostContainer.removeView(it) }
        }

        windows.forEach { w ->
            val existing = windowViews[w.id]
            if (existing == null) {
                val view = buildWindowView(w)
                windowViews[w.id] = view
                binding.windowHostContainer.addView(view)
            } else {
                val lp = existing.layoutParams as FrameLayout.LayoutParams
                lp.width = w.widthPx
                lp.height = if (w.isMinimized) 64 else w.heightPx
                existing.layoutParams = lp
                existing.x = w.x
                existing.y = w.y
                existing.elevation = w.zIndex.toFloat()
            }
            windowViews[w.id]?.findViewWithTag<View>("window-body")?.visibility =
                if (w.isMinimized) View.GONE else View.VISIBLE
            windowViews[w.id]?.findViewWithTag<View>("vr-screen-controls")?.visibility =
                if (isVrMode && w.type == WindowType.BROWSER && !w.isMinimized) View.VISIBLE else View.GONE
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildWindowView(window: VirtualWindow): View {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_panel_glass)
            layoutParams = FrameLayout.LayoutParams(
                window.widthPx,
                if (window.isMinimized) 64 else window.heightPx
            )
            x = window.x
            y = window.y
            elevation = window.zIndex.toFloat()
        }

        // Draggable title bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 10, 12, 10)
        }
        val titleTv = TextView(this).apply {
            text = window.title
            textSize = 13f
            setTextColor(getColor(R.color.barmo_accent))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = Button(this).apply {
            text = "✕"
            textSize = 11f
            minWidth = 0
            minimumWidth = 0
            setPadding(20, 4, 20, 4)
            setOnClickListener { windowManager.close(window.id) }
        }
        val minimizeBtn = Button(this).apply {
            text = "▁"
            textSize = 11f
            minWidth = 0
            minimumWidth = 0
            setPadding(12, 4, 12, 4)
            setOnClickListener { windowManager.minimize(window.id) }
        }
        val shrinkBtn = Button(this).apply {
            text = "−"
            textSize = 11f
            minWidth = 0
            minimumWidth = 0
            setPadding(12, 4, 12, 4)
            setOnClickListener {
                val current = windowManager.windows.value.firstOrNull { it.id == window.id } ?: return@setOnClickListener
                windowManager.resize(window.id, current.widthPx - 80, current.heightPx - 60)
            }
        }
        val growBtn = Button(this).apply {
            text = "+"
            textSize = 11f
            minWidth = 0
            minimumWidth = 0
            setPadding(12, 4, 12, 4)
            setOnClickListener {
                val current = windowManager.windows.value.firstOrNull { it.id == window.id } ?: return@setOnClickListener
                windowManager.resize(window.id, current.widthPx + 80, current.heightPx + 60)
            }
        }
        header.addView(titleTv)
        header.addView(shrinkBtn)
        header.addView(growBtn)
        header.addView(minimizeBtn)
        header.addView(closeBtn)

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0f
        var startY = 0f
        header.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    windowManager.focus(window.id)
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = container.x
                    startY = container.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val nx = startX + (event.rawX - downRawX)
                    val ny = startY + (event.rawY - downRawY)
                    container.x = nx.coerceAtLeast(0f)
                    container.y = ny.coerceAtLeast(0f)
                    windowManager.move(window.id, container.x, container.y)
                    true
                }
                else -> false
            }
        }

        container.addView(header)

        val body = when (window.type) {
            WindowType.HOME -> buildHomeBody()
            WindowType.LAUNCHER -> buildLauncherBody()
            WindowType.BROWSER -> buildBrowserBody(window.payloadUrl ?: "https://www.google.com")
            WindowType.WORKSPACE -> buildWorkspaceBody()
            WindowType.SETTINGS -> buildSettingsBody()
        }
        body.tag = "window-body"
        body.visibility = if (window.isMinimized) View.GONE else View.VISIBLE
        container.addView(body, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        return container
    }

    private fun buildHomeBody(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 18, 28, 24)
        }
        box.addView(TextView(this).apply {
            text = "Welcome to BARMO VR"
            textSize = 18f
            setTextColor(getColor(R.color.barmo_text_primary))
        })
        box.addView(TextView(this).apply {
            text = "Native spatial desktop tuned for ${deviceCapabilities.model} (${deviceCapabilities.sensorSummary}).\n\nThird-party apps launch externally via Android Intents; web apps run inside BARMO WebView windows."
            textSize = 12f
            setPadding(0, 12, 0, 18)
            setTextColor(getColor(R.color.barmo_text_secondary))
        })
        val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        quickRow.addView(Button(this).apply {
            text = "Open Apps"
            setOnClickListener { openOrFocusWindow(WindowType.LAUNCHER, "Android Apps") }
        })
        quickRow.addView(Button(this).apply {
            text = "New Browser"
            setOnClickListener { openOrFocusWindow(WindowType.BROWSER, "Web Browser") }
        })
        quickRow.addView(Button(this).apply {
            text = "Enter VR"
            setOnClickListener { if (!isVrMode) toggleVrMode() }
        })
        box.addView(quickRow)
        return box
    }

    private fun buildLauncherBody(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 8, 20, 16)
        }
        val searchInput = EditText(this).apply {
            hint = getString(R.string.search_apps_hint)
            setTextColor(getColor(R.color.barmo_text_primary))
            setHintTextColor(getColor(R.color.barmo_text_secondary))
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) virtualKeyboard.targetEditText = this
            }
        }
        root.addView(searchInput)

        var filterMode = "all"
        var refreshLauncher: () -> Unit = {}
        val filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("All" to "all", "Favorites" to "favorites", "Recent" to "recent").forEach { (title, mode) ->
            filterRow.addView(Button(this).apply {
                text = title
                textSize = 10f
                setOnClickListener {
                    filterMode = mode
                    refreshLauncher()
                }
            })
        }
        root.addView(filterRow)

        val listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(listContainer) }
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        fun refresh(query: String) {
            lifecycleScope.launch {
                val apps = appLauncherRepository.loadLaunchableApps(query)
                val recents = appLauncherRepository.observeRecents().first()
                val recentOrder = recents.mapIndexed { index, recent -> recent.packageName to index }.toMap()
                val visibleApps = when (filterMode) {
                    "favorites" -> apps.filter { it.isFavorite }
                    "recent" -> apps.filter { it.packageName in recentOrder }
                        .sortedBy { recentOrder[it.packageName] }
                    else -> apps
                }
                listContainer.removeAllViews()
                if (visibleApps.isEmpty()) {
                    listContainer.addView(TextView(this@MainActivity).apply {
                        text = when (filterMode) {
                            "favorites" -> "No matching favorites yet. Use Fav on an app to add it."
                            "recent" -> "No matching recently launched apps yet."
                            else -> "No matching launchable apps found."
                        }
                        setTextColor(getColor(R.color.barmo_text_secondary))
                        setPadding(8, 16, 8, 16)
                    })
                    return@launch
                }
                visibleApps.forEach { app ->
                    listContainer.addView(createAppRow(app) { refresh(query) })
                }
            }
        }
        refreshLauncher = { refresh(searchInput.text.toString()) }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = refresh(s?.toString().orEmpty())
        })

        refresh("")
        return root
    }

    private fun createAppRow(app: AppInfo, onFavChanged: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 6, 8, 6)
        }
        val nameTv = TextView(this).apply {
            text = "${if (app.isFavorite) "★ " else ""}${app.label}"
            textSize = 13f
            setTextColor(getColor(R.color.barmo_text_primary))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val favBtn = Button(this).apply {
            text = if (app.isFavorite) "Unfav" else "Fav"
            textSize = 10f
            setOnClickListener {
                lifecycleScope.launch {
                    appLauncherRepository.toggleFavorite(app)
                    onFavChanged()
                }
            }
        }
        val openBtn = Button(this).apply {
            text = "Launch"
            textSize = 10f
            setOnClickListener {
                lifecycleScope.launch {
                    val ok = appLauncherRepository.launchExternalApp(app.packageName, app.label)
                    if (!ok) Toast.makeText(this@MainActivity, "Unable to open ${app.label}", Toast.LENGTH_SHORT).show()
                }
            }
        }
        row.addView(nameTv)
        row.addView(favBtn)
        row.addView(openBtn)
        return row
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun buildBrowserBody(initialUrl: String): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(10, 4, 10, 10)
            tag = "vr-browser-body"
        }

        val urlInput = EditText(this).apply {
            setText(initialUrl)
            hint = getString(R.string.url_hint)
            textSize = 12f
            setSingleLine(true)
            setTextColor(getColor(R.color.barmo_text_primary))
            setHintTextColor(getColor(R.color.barmo_text_secondary))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) virtualKeyboard.targetEditText = this
            }
        }

        val webView = WebView(this)
        var failedUrl: String? = null
        var externalFallbackButton: Button? = null
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }

        val client = BarmoWebViewClient(
            context = this,
            onPageUpdated = { url, loading ->
                runOnUiThread {
                    urlInput.setText(url)
                    progressBar.visibility = if (loading) View.VISIBLE else View.GONE
                    if (loading) externalFallbackButton?.visibility = View.GONE
                }
            },
            onIncompatibleUrl = { badUrl ->
                runOnUiThread {
                    failedUrl = badUrl
                    externalFallbackButton?.visibility = View.VISIBLE
                    Toast.makeText(
                        this,
                        "Page may require external browser: $badUrl",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
        }
        webView.webViewClient = client
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.progress = newProgress
                progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }
        }

        val navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        navBar.addView(Button(this).apply {
            text = "◀"
            textSize = 11f
            minWidth = 0
            setOnClickListener { if (webView.canGoBack()) webView.goBack() }
        })
        navBar.addView(Button(this).apply {
            text = "▶"
            textSize = 11f
            minWidth = 0
            setOnClickListener { if (webView.canGoForward()) webView.goForward() }
        })
        navBar.addView(urlInput)
        navBar.addView(Button(this).apply {
            text = "Go"
            textSize = 11f
            minWidth = 0
            setOnClickListener {
                webView.loadUrl(BrowserShortcuts.normalizeInputToUrl(urlInput.text.toString()))
            }
        })
        navBar.addView(Button(this).apply {
            text = "↻"
            textSize = 11f
            minWidth = 0
            setOnClickListener { webView.reload() }
        })
        navBar.addView(Button(this).apply {
            text = "Ext"
            textSize = 10f
            minWidth = 0
            setOnClickListener {
                client.openExternally(webView.url ?: urlInput.text.toString())
            }
        })
        externalFallbackButton = Button(this).apply {
            text = "Open failed page externally"
            textSize = 9f
            visibility = View.GONE
            setOnClickListener {
                val target = failedUrl ?: webView.url ?: urlInput.text.toString()
                if (!client.openExternally(target)) {
                    Toast.makeText(this@MainActivity, "No external browser can open this page", Toast.LENGTH_SHORT).show()
                }
            }
        }
        navBar.addView(externalFallbackButton)

        val shortcutsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        BrowserShortcuts.DEFAULT.forEach { sc ->
            shortcutsRow.addView(Button(this).apply {
                text = sc.title
                textSize = 10f
                setOnClickListener {
                    urlInput.setText(sc.url)
                    webView.loadUrl(sc.url)
                }
            })
        }

        val vrControls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "vr-screen-controls"
            visibility = View.GONE
            setPadding(0, 2, 0, 2)
        }
        val sizeDistanceRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val fitRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun addVrControl(row: LinearLayout, label: String, action: () -> Unit) {
            row.addView(Button(this).apply {
                text = label
                textSize = 8f
                minWidth = 0
                minimumWidth = 0
                setPadding(4, 2, 4, 2)
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        addVrControl(sizeDistanceRow, "Size −") {
            updateVrCalibration { it.copy(panelScale = (it.panelScale - 0.1f).coerceAtLeast(0.6f)) }
        }
        addVrControl(sizeDistanceRow, "Size +") {
            updateVrCalibration { it.copy(panelScale = (it.panelScale + 0.1f).coerceAtMost(1.6f)) }
        }
        addVrControl(sizeDistanceRow, "Near") {
            updateVrCalibration { it.copy(panelDistance = (it.panelDistance - 0.2f).coerceAtLeast(1.2f)) }
        }
        addVrControl(sizeDistanceRow, "Far") {
            updateVrCalibration { it.copy(panelDistance = (it.panelDistance + 0.2f).coerceAtMost(5.2f)) }
        }
        addVrControl(fitRow, "Lens −") {
            updateVrCalibration { it.copy(ipdOffset = (it.ipdOffset - 0.002f).coerceAtLeast(0.02f)) }
        }
        addVrControl(fitRow, "Lens +") {
            updateVrCalibration { it.copy(ipdOffset = (it.ipdOffset + 0.002f).coerceAtMost(0.08f)) }
        }
        addVrControl(fitRow, "Fit") {
            updateVrCalibration { it.copy(panelScale = 1.0f, panelDistance = 2.4f) }
        }
        addVrControl(fitRow, "Recenter") { binding.vrGlSurfaceView.recenter() }
        vrControls.addView(sizeDistanceRow)
        vrControls.addView(fitRow)

        root.addView(navBar)
        root.addView(shortcutsRow)
        root.addView(vrControls)
        root.addView(progressBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 6
        ))
        root.addView(webView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        webView.loadUrl(BrowserShortcuts.normalizeInputToUrl(initialUrl))
        return root
    }

    private fun buildWorkspaceBody(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 10, 20, 16)
        }
        val nameInput = EditText(this).apply {
            hint = "Workspace name (e.g., Study, Media)"
            setTextColor(getColor(R.color.barmo_text_primary))
            setHintTextColor(getColor(R.color.barmo_text_secondary))
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) virtualKeyboard.targetEditText = this
            }
        }
        val saveBtn = Button(this).apply {
            text = "Save Current Window Layout"
            setOnClickListener {
                lifecycleScope.launch {
                    workspaceManager.saveWorkspace(
                        nameInput.text.toString(),
                        windowManager.windows.first()
                    )
                    Toast.makeText(this@MainActivity, "Workspace saved", Toast.LENGTH_SHORT).show()
                }
            }
        }
        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lifecycleScope.launch {
            workspaceManager.observeWorkspaces().collect { items ->
                listBox.removeAllViews()
                items.forEach { ws ->
                    val row = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    row.addView(TextView(this@MainActivity).apply {
                        text = ws.name
                        setTextColor(getColor(R.color.barmo_text_primary))
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    row.addView(Button(this@MainActivity).apply {
                        text = "Load"
                        textSize = 10f
                        setOnClickListener {
                            windowManager.replaceAll(workspaceManager.parseLayout(ws.layoutJson))
                        }
                    })
                    row.addView(Button(this@MainActivity).apply {
                        text = "Del"
                        textSize = 10f
                        setOnClickListener {
                            lifecycleScope.launch { workspaceManager.deleteWorkspace(ws) }
                        }
                    })
                    listBox.addView(row)
                }
            }
        }
        root.addView(nameInput)
        root.addView(saveBtn)
        root.addView(ScrollView(this).apply { addView(listBox) })
        return root
    }

    private fun buildSettingsBody(): View {
        val app = application as BarmoApp
        val root = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 24)
        }

        val info = TextView(this).apply {
            text = "Device: ${deviceCapabilities.compactTelemetry()}\n" +
                "Gyroscope: ${deviceCapabilities.hasGyroscope} | RotationVector: ${deviceCapabilities.hasRotationVector}\n" +
                "Hand Tracking Model: ${if (handTracker.isAvailable) "Loaded" else "Missing (Touch Fallback)"}"
            textSize = 11f
            setTextColor(getColor(R.color.barmo_text_secondary))
        }
        col.addView(info)

        val lowPerfSwitch = Switch(this).apply {
            text = "Low Performance Mode (Battery / Thermal)"
            isChecked = currentSettings.performanceMode == PerformanceMode.LOW
            setTextColor(getColor(R.color.barmo_text_primary))
            setOnCheckedChangeListener { _, checked ->
                lifecycleScope.launch {
                    app.settingsRepository.setPerformanceMode(
                        if (checked) PerformanceMode.LOW else PerformanceMode.STANDARD
                    )
                }
            }
        }
        col.addView(lowPerfSwitch)

        val passthroughSwitch = Switch(this).apply {
            text = "Camera Passthrough"
            isChecked = currentSettings.passthroughEnabled
            setTextColor(getColor(R.color.barmo_text_primary))
            setOnCheckedChangeListener { _, checked ->
                lifecycleScope.launch { app.settingsRepository.setPassthroughEnabled(checked) }
            }
        }
        col.addView(passthroughSwitch)

        val handSwitch = Switch(this).apply {
            text = "Hand Tracking (MediaPipe)"
            isChecked = currentSettings.handTrackingEnabled
            setTextColor(getColor(R.color.barmo_text_primary))
            setOnCheckedChangeListener { _, checked ->
                lifecycleScope.launch { app.settingsRepository.setHandTrackingEnabled(checked) }
            }
        }
        col.addView(handSwitch)

        col.addView(TextView(this).apply {
            text = "Stereo Separation (IPD)"
            setTextColor(getColor(R.color.barmo_text_primary))
            setPadding(0, 14, 0, 0)
        })
        col.addView(SeekBar(this).apply {
            max = 60
            progress = ((currentSettings.calibration.ipdOffset - 0.02f) * 1000f).toInt().coerceIn(0, 60)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val updated = currentSettings.calibration.copy(ipdOffset = 0.02f + value / 1000f)
                    binding.vrGlSurfaceView.updateCalibration(updated)
                    lifecycleScope.launch { app.settingsRepository.updateCalibration(updated) }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        })

        col.addView(TextView(this).apply {
            text = "VR Interface Distance"
            setTextColor(getColor(R.color.barmo_text_primary))
            setPadding(0, 14, 0, 0)
        })
        col.addView(SeekBar(this).apply {
            max = 40
            progress = ((currentSettings.calibration.panelDistance - 1.2f) * 10f).toInt().coerceIn(0, 40)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val updated = currentSettings.calibration.copy(panelDistance = 1.2f + value / 10f)
                    binding.vrGlSurfaceView.updateCalibration(updated)
                    lifecycleScope.launch { app.settingsRepository.updateCalibration(updated) }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        })

        col.addView(TextView(this).apply {
            text = "VR Panel Size"
            setTextColor(getColor(R.color.barmo_text_primary))
            setPadding(0, 14, 0, 0)
        })
        col.addView(SeekBar(this).apply {
            max = 100
            progress = ((currentSettings.calibration.panelScale - 0.6f) * 100f).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val updated = currentSettings.calibration.copy(panelScale = 0.6f + value / 100f)
                    binding.vrGlSurfaceView.updateCalibration(updated)
                    lifecycleScope.launch { app.settingsRepository.updateCalibration(updated) }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        })

        root.addView(col)
        return root
    }

    private fun handleGestureEvent(event: GestureEvent) {
        val w = binding.rootContainer.width.toFloat().coerceAtLeast(1f)
        val h = binding.rootContainer.height.toFloat().coerceAtLeast(1f)

        when (event) {
            is GestureEvent.CursorMove -> {
                handPointerVisible = true
                binding.handCursorView.visibility = View.VISIBLE
                binding.handCursorView.x = event.x * w
                binding.handCursorView.y = event.y * h
                handPointerX = event.x * w
                handPointerY = event.y * h
            }
            is GestureEvent.PinchSelect -> {
                val px = event.x * w
                val py = event.y * h
                handPointerDownTime = SystemClock.uptimeMillis()
                handPointerX = px
                handPointerY = py
                dispatchHandTouch(MotionEvent.ACTION_DOWN, px, py)
            }
            is GestureEvent.DragUpdate -> {
                handPointerX = event.x * w
                handPointerY = event.y * h
                dispatchHandTouch(MotionEvent.ACTION_MOVE, handPointerX, handPointerY)
            }
            is GestureEvent.DragEnd -> {
                if (handPointerDownTime != 0L) {
                    dispatchHandTouch(MotionEvent.ACTION_UP, handPointerX, handPointerY)
                    handPointerDownTime = 0L
                }
            }
            is GestureEvent.OpenGestureMenu -> {
                openOrFocusWindow(WindowType.WORKSPACE, "Workspaces")
            }
        }
    }

    private fun dispatchHandTouch(action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val downTime = if (action == MotionEvent.ACTION_DOWN) now else handPointerDownTime
        val target = if (isVrMode) activeBrowserBody() else null
        val rootW = binding.rootContainer.width.toFloat().coerceAtLeast(1f)
        val rootH = binding.rootContainer.height.toFloat().coerceAtLeast(1f)
        val targetX = if (target != null) x / rootW * target.width else x
        val targetY = if (target != null) y / rootH * target.height else y
        val touch = MotionEvent.obtain(downTime, now, action, targetX, targetY, 0)
        try {
            (target ?: binding.rootContainer).dispatchTouchEvent(touch)
        } finally {
            touch.recycle()
        }
    }

    private fun updateVrCalibration(
        transform: (com.barmo.vr.rendering.VrCalibration) -> com.barmo.vr.rendering.VrCalibration
    ) {
        val updated = transform(currentSettings.calibration)
        currentSettings = currentSettings.copy(calibration = updated)
        binding.vrGlSurfaceView.updateCalibration(updated)
        lifecycleScope.launch {
            (application as BarmoApp).settingsRepository.updateCalibration(updated)
        }
    }

    private fun enableImmersiveFullscreen() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            )
        }
    }

    override fun onResume() {
        super.onResume()
        binding.vrGlSurfaceView.onResume()
        if (isVrMode) vrCaptureHandler.post(vrCaptureRunnable)
    }

    override fun onPause() {
        vrCaptureHandler.removeCallbacks(vrCaptureRunnable)
        binding.vrGlSurfaceView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            (getSystemService(POWER_SERVICE) as PowerManager)
                .removeThermalStatusListener(thermalStatusListener)
        }
        super.onDestroy()
        cameraController.release()
        handTracker.close()
        screenCaptureManager.stopCapture()
    }
}
