package com.scriptlauncher.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.appbar.MaterialToolbar
import java.io.File

class WebActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private var startUrl: String = ""
    private var startHost: String = ""
    private var fitOn = true
    private var desktop = false
    private var defaultUa = ""
    private var fitHandler: ScriptHandler? = null

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var cameraUri: Uri? = null
    private var afterPermission: ((Boolean) -> Unit)? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val action = afterPermission
            afterPermission = null
            action?.invoke(granted)
        }

    private val chooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = fileCallback ?: return@registerForActivityResult
            fileCallback = null
            var uris: Array<Uri>? = null
            if (result.resultCode == Activity.RESULT_OK) {
                val data = result.data
                uris = if (data == null || (data.data == null && data.clipData == null)) {
                    // Hasil dari kamera (disimpan ke cameraUri)
                    cameraUri?.let { arrayOf(it) }
                } else {
                    WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
                }
            }
            cameraUri = null
            callback.onReceiveValue(uris)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val url = intent?.data?.toString() ?: intent?.getStringExtra(EXTRA_URL)
        if (url.isNullOrBlank()) {
            finish()
            return
        }
        startUrl = url
        startHost = Uri.parse(url).host.orEmpty()
        desktop = intent?.getBooleanExtra(EXTRA_DESKTOP, false) ?: false

        setContentView(R.layout.activity_web)
        webView = findViewById(R.id.webView)
        progress = findViewById(R.id.progress)
        setSupportActionBar(findViewById<MaterialToolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.subtitle = startHost

        cleanOldPhotos()
        setupWebView()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl(url)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = false
            builtInZoomControls = false
            displayZoomControls = false
        }
        webView.overScrollMode = View.OVER_SCROLL_NEVER

        // Hilangkan celah kiri-kanan: script dijalankan di semua frame (termasuk iframe Apps Script)
        fitOn = LinkStore(this).fitMode
        defaultUa = webView.settings.userAgentString
        applyViewMode()

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                if (!request.isForMainFrame) return false
                return handleNavigation(request.url)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                progress.animate().cancel()
                progress.alpha = 1f
                progress.visibility = View.VISIBLE
                view.animate().cancel()
                view.alpha = 0.4f
            }

            override fun onPageCommitVisible(view: WebView, url: String?) {
                view.animate().alpha(1f).setDuration(280).start()
            }

            override fun onPageFinished(view: WebView, url: String?) {
                view.animate().alpha(1f).setDuration(200).start()
                if (fitOn && !desktop) view.evaluateJavascript(FIT_SCRIPT, null)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                if (newProgress in 1..99) {
                    progress.animate().cancel()
                    progress.alpha = 1f
                    progress.visibility = View.VISIBLE
                } else {
                    progress.animate().alpha(0f).setDuration(300)
                        .withEndAction { progress.visibility = View.GONE }.start()
                }
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                if (!title.isNullOrBlank()) supportActionBar?.title = title
            }

            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = filePathCallback

                val acceptTypes = fileChooserParams.acceptTypes
                val wantsImage = acceptTypes.isEmpty() ||
                    acceptTypes.any { it.isBlank() || it.startsWith("image") || it == "*/*" }

                if (wantsImage) {
                    withCameraPermission { granted -> launchChooser(fileChooserParams, granted) }
                } else {
                    launchChooser(fileChooserParams, false)
                }
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {
                    if (!request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) {
                        request.deny()
                        return@runOnUiThread
                    }
                    withCameraPermission { granted ->
                        if (granted) {
                            request.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
                        } else {
                            request.deny()
                        }
                    }
                }
            }
        }

        webView.setDownloadListener { url, _, _, _, _ -> openExternal(Uri.parse(url)) }
    }

    // Mobile: lebar layar + pas layar otomatis. Desktop: UA desktop, layout lebar, bisa zoom.
    private fun applyViewMode() {
        val s = webView.settings
        fitHandler?.remove()
        fitHandler = null
        if (desktop) {
            s.userAgentString = DESKTOP_UA
            s.useWideViewPort = true
            s.loadWithOverviewMode = true
            s.builtInZoomControls = true
            s.displayZoomControls = false
        } else {
            s.userAgentString = defaultUa
            s.useWideViewPort = true
            s.loadWithOverviewMode = false
            s.builtInZoomControls = false
            if (fitOn) enableFit()
        }
    }

    private fun enableFit() {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            fitHandler = WebViewCompat.addDocumentStartJavaScript(webView, FIT_SCRIPT, setOf("*"))
        }
    }

    // true = navigasi ditangani di sini (tidak dimuat di WebView)
    private fun handleNavigation(uri: Uri): Boolean {
        val scheme = uri.scheme ?: return true
        val host = uri.host.orEmpty()

        if (scheme != "http" && scheme != "https") {
            openExternal(uri) // wa.me, tel:, mailto:, dll
            return true
        }
        if (host == "accounts.google.com") {
            // Google memblokir login di WebView -> buka di Chrome
            Toast.makeText(this, R.string.butuh_login, Toast.LENGTH_LONG).show()
            // Buka link aplikasinya di Chrome: login dan pilih akun diurus Chrome
            openInCustomTab(Uri.parse(startUrl))
            if (!webView.canGoBack()) finish()
            return true
        }
        if (isInternalHost(host)) return false
        openExternal(uri)
        return true
    }

    private fun isInternalHost(host: String): Boolean =
        host == startHost ||
            host == "script.google.com" ||
            host.endsWith(".googleusercontent.com")

    private fun openInCustomTab(uri: Uri) {
        try {
            CustomTabsIntent.Builder().build().launchUrl(this, uri)
        } catch (e: ActivityNotFoundException) {
            openExternal(uri)
        }
    }

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.tidak_bisa_dibuka, Toast.LENGTH_SHORT).show()
        }
    }

    private fun withCameraPermission(block: (Boolean) -> Unit) {
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            block(true)
        } else {
            afterPermission = block
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchChooser(params: WebChromeClient.FileChooserParams, withCamera: Boolean) {
        try {
            if (withCamera && params.isCaptureEnabled) {
                val camera = createCameraIntent()
                if (camera != null) {
                    chooserLauncher.launch(camera)
                    return
                }
            }
            val chooser = Intent(Intent.ACTION_CHOOSER).apply {
                putExtra(Intent.EXTRA_INTENT, params.createIntent())
                putExtra(Intent.EXTRA_TITLE, getString(R.string.pilih_file))
            }
            if (withCamera) {
                createCameraIntent()?.let {
                    chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(it))
                }
            }
            chooserLauncher.launch(chooser)
        } catch (e: ActivityNotFoundException) {
            fileCallback?.onReceiveValue(null)
            fileCallback = null
        }
    }

    private fun createCameraIntent(): Intent? {
        return try {
            val dir = File(cacheDir, PHOTO_DIR).apply { mkdirs() }
            val file = File.createTempFile("foto_", ".jpg", dir)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            cameraUri = uri
            Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                clipData = ClipData.newRawUri("", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun cleanOldPhotos() {
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        File(cacheDir, PHOTO_DIR).listFiles()?.forEach {
            if (it.lastModified() < cutoff) it.delete()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.web_menu, menu)
        menu.findItem(R.id.action_fit).isChecked = fitOn
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_fit)?.isEnabled = !desktop
        menu.findItem(R.id.action_desktop)?.isChecked = desktop
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> {
            finish()
            true
        }
        R.id.action_refresh -> {
            webView.reload()
            true
        }
        R.id.action_desktop -> {
            desktop = !desktop
            item.isChecked = desktop
            applyViewMode()
            LinkStore(this).setDesktop(startUrl, desktop)
            webView.reload()
            true
        }
        R.id.action_fit -> {
            fitOn = !fitOn
            LinkStore(this).fitMode = fitOn
            item.isChecked = fitOn
            applyViewMode()
            webView.reload()
            true
        }
        R.id.action_account -> {
            showAccountDialog()
            true
        }
        R.id.action_browser -> {
            openInCustomTab(Uri.parse(webView.url ?: startUrl))
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    // Ganti akun Google: buka link yang sama di Chrome dengan akun pilihan
    private fun showAccountDialog() {
        val current = webView.url ?: startUrl
        val names = Array(5) { getString(R.string.akun_n, it + 1) }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.ganti_akun)
            .setItems(names) { _, which ->
                openInCustomTab(Uri.parse(UrlUtils.withAccount(current, which)))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::webView.isInitialized) webView.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) webView.onResume()
    }

    override fun onPause() {
        if (::webView.isInitialized) webView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
        fileCallback?.onReceiveValue(null)
        fileCallback = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "extra_url"
        const val EXTRA_DESKTOP = "extra_desktop"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/124.0.0.0 Safari/537.36"
        private const val PHOTO_DIR = "photos"

        // Pas layar: margin 0, lebar = lebar layar, dan konten yang lebih lebar dari layar
        // diperkecil (zoom) supaya tidak terpotong.
        private const val FIT_SCRIPT = """
(function () {
  var timer = null;
  function css() {
    var root = document.documentElement;
    if (!root) return;
    if (!document.getElementById('__sl_fit')) {
      var st = document.createElement('style');
      st.id = '__sl_fit';
      st.textContent = 'html,body{margin:0!important}';
      (document.head || root).appendChild(st);
    }
    if (window === window.top) {
      var m = document.querySelector('meta[name=viewport]');
      if (!m) {
        m = document.createElement('meta');
        m.name = 'viewport';
        (document.head || root).appendChild(m);
        m.content = 'width=device-width, initial-scale=1';
      }
    }
  }
  function fit() {
    var de = document.documentElement, b = document.body;
    if (!de || !b) return;
    de.style.zoom = '';
    var vw = de.clientWidth || window.innerWidth;
    var sw = Math.max(de.scrollWidth, b.scrollWidth);
    if (vw > 0 && sw > vw + 2) {
      de.style.zoom = Math.max(0.5, vw / sw);
    }
  }
  function schedule() {
    clearTimeout(timer);
    timer = setTimeout(fit, 150);
  }
  css();
  document.addEventListener('DOMContentLoaded', function () { css(); schedule(); });
  window.addEventListener('load', schedule);
  window.addEventListener('resize', schedule);
  try { new MutationObserver(schedule).observe(document, { childList: true, subtree: true }); } catch (e) {}
})();
"""
    }
}
