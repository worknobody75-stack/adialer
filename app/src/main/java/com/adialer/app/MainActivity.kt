package com.adialer.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val PERMISSION_REQUEST_CODE = 101

    /**
     * Core dialer permissions, requested together once on first launch.
     * Contacts and SMS are requested contextually from the bridge instead
     * (see AndroidBridge.requestPermission) — never a "Grant All" dump.
     */
    private val corePermissions = arrayOf(
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.CALL_PHONE,
        Manifest.permission.ANSWER_PHONE_CALLS,
        Manifest.permission.POST_NOTIFICATIONS
    )

    // Number from a tel:/DIAL intent, pushed into the dial pad once the page is ready.
    private var pendingDialNumber: String? = null
    private var pageReady = false
    // True while the first-launch default-dialer prompt is waiting for the system dialog result.
    private var startupPending = false

    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val isDefault = AndroidBridge(this).isDefaultDialer()
            webView.evaluateJavascript("window.onDialerRoleChanged && window.onDialerRoleChanged($isDefault)", null)
            if (startupPending) {
                startupPending = false
                continueStartup()
            }
        }

    // True while the outstanding request is the initial core request.
    private var isCoreRequest = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Full screen, transparent status bar
        window.setFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN,
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        )
        supportActionBar?.hide()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.apply {
            clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            statusBarColor = Color.TRANSPARENT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        setContentView(R.layout.activity_main)
        webView = findViewById(R.id.webView)

        setupWebView()
        captureDialNumber(intent)

        // First thing a new user sees: the "make ADialer your default phone app" prompt.
        if (shouldOfferDefaultDialer()) {
            showDefaultDialerPrompt()
        } else {
            continueStartup()
        }
    }

    private fun continueStartup() {
        if (corePermissionsGranted()) {
            loadApp()
        } else {
            showCorePermissionDialog()
        }
    }

    private fun shouldOfferDefaultDialer(): Boolean {
        val prefs = getSharedPreferences("ADialerPrefs", MODE_PRIVATE)
        if (prefs.getBoolean("default_dialer_prompt_shown", false)) return false
        return !AndroidBridge(this).isDefaultDialer()
    }

    private fun showDefaultDialerPrompt() {
        getSharedPreferences("ADialerPrefs", MODE_PRIVATE)
            .edit().putBoolean("default_dialer_prompt_shown", true).apply()
        AlertDialog.Builder(this)
            .setTitle("Set ADialer as your default phone app")
            .setMessage("To show the call screen and block spam on every call, ADialer must be your default phone app. You can change this later in Settings.")
            .setPositiveButton("Set as default") { _, _ ->
                startupPending = true
                if (!requestDefaultDialer()) {
                    startupPending = false
                    continueStartup()
                }
            }
            .setNegativeButton("Not now") { _, _ -> continueStartup() }
            .setCancelable(false)
            .show()
    }

    private fun setupWebView() {
        webView.apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = true
                allowContentAccess = true
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                mediaPlaybackRequiresUserGesture = false
            }

            setBackgroundColor(Color.parseColor("#1A1A1A"))
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    evaluateJavascript("window.onAndroidReady && window.onAndroidReady()", null)
                    pageReady = true
                    pushPendingDialNumber()
                }
            }
            // Debug bridge only in debug builds — never in a shipped APK
            WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
            addJavascriptInterface(AndroidBridge(this@MainActivity), "AndroidBridge")
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureDialNumber(intent)
        if (pageReady) pushPendingDialNumber()
    }

    private fun captureDialNumber(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "tel") return
        // Keep only dial-pad characters; this value is placed into a JS string.
        pendingDialNumber = data.schemeSpecificPart.orEmpty().filter { it.isDigit() || it in "+*#" }
    }

    private fun pushPendingDialNumber() {
        val number = pendingDialNumber ?: return
        pendingDialNumber = null
        webView.evaluateJavascript("window.setDialNumber && window.setDialNumber('$number')", null)
    }

    /** Asks the system to make ADialer the default phone app. */
    internal fun requestDefaultDialer(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm.isRoleAvailable(RoleManager.ROLE_DIALER) && !rm.isRoleHeld(RoleManager.ROLE_DIALER)) {
                roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_DIALER))
                return true
            }
            return false
        }
        val intent = Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
            .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, packageName)
        roleLauncher.launch(intent)
        return true
    }

    private fun loadApp() {
        webView.loadUrl("file:///android_asset/adialer.html")
    }

    internal fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun corePermissionsGranted() =
        corePermissions.all { hasPermission(it) }

    private fun showCorePermissionDialog() {
        AlertDialog.Builder(this)
            .setTitle("ADialer needs permissions")
            .setMessage("To be your dialer, ADialer needs access to your calls and phone state. Contacts and messaging permissions are requested only when you use those features.")
            .setPositiveButton("Grant") { _, _ -> requestCorePermissions() }
            .setNegativeButton("Not now") { _, _ -> loadApp() }
            .setCancelable(false)
            .show()
    }

    internal fun requestCorePermissions() {
        isCoreRequest = true
        ActivityCompat.requestPermissions(this, corePermissions, PERMISSION_REQUEST_CODE)
    }

    /** Used by the bridge for contextual requests (contacts, SMS, etc.). */
    internal fun requestPermission(permission: String) {
        isCoreRequest = false
        ActivityCompat.requestPermissions(this, arrayOf(permission), PERMISSION_REQUEST_CODE)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != PERMISSION_REQUEST_CODE) return

        if (isCoreRequest) {
            isCoreRequest = false
            loadApp()
        } else {
            val allGranted = grantResults.isNotEmpty() &&
                grantResults.all { it == PackageManager.PERMISSION_GRANTED }
            webView.evaluateJavascript(
                "window.androidPermissionResult && window.androidPermissionResult($allGranted)",
                null
            )
        }
    }
}