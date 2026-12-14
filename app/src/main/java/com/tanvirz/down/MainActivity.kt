package com.tanvirz.down

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.ByteArrayInputStream
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private lateinit var urlBox: EditText
    private lateinit var status: TextView
    private lateinit var bar: ProgressBar
    private lateinit var dlBtn: Button
    @Volatile private var engineReady = false
    @Volatile private var busy = false

    private val qualities = listOf(
        "144p" to 144, "240p" to 240, "360p" to 360, "480p" to 480,
        "720p (HD)" to 720, "1080p (Full HD)" to 1080, "2160p (4K)" to 2160
    )

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        initEngine()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)

        val shared = if (intent?.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT) else null
        load(shared ?: "https://www.google.com")
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    @SuppressLint("SetJavaScriptEnabled")
    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }

        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(6), dp(6), dp(6), dp(6)) }
        urlBox = EditText(this).apply {
            hint = "Paste video link or search…"
            setSingleLine(); imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, id, e ->
                if (id == EditorInfo.IME_ACTION_GO || e?.keyCode == KeyEvent.KEYCODE_ENTER) { load(text.toString()); true } else false
            }
        }
        val go = Button(this).apply { text = "Go"; setOnClickListener { load(urlBox.text.toString()) } }
        top.addView(urlBox, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(go)

        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; visibility = View.GONE }

        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? =
                    if (AdBlocker.shouldBlock(r.url.toString()))
                        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    else null

                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                    val u = r.url.toString()
                    return !(u.startsWith("http://") || u.startsWith("https://")) || AdBlocker.shouldBlock(u)
                }
                override fun onPageStarted(v: WebView, url: String, f: Bitmap?) { urlBox.setText(url) }
                override fun onPageFinished(v: WebView, url: String) { v.evaluateJavascript(AdBlocker.HIDE_JS, null) }
            }
        }

        val bottom = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(6), dp(8), dp(8)) }
        status = TextView(this).apply { text = "Open a video page, then tap Download."; gravity = Gravity.CENTER }
        dlBtn = Button(this).apply { text = "⬇  Download video"; setOnClickListener { chooseQuality() } }
        bottom.addView(status); bottom.addView(dlBtn)

        root.addView(top)
        root.addView(bar, LinearLayout.LayoutParams(-1, dp(4)))
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bottom)
        setContentView(root)
    }

    private fun load(input: String) {
        val t = input.trim()
        if (t.isEmpty()) return
        val u = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.contains(".") && !t.contains(" ") -> "https://$t"
            else -> "https://www.google.com/search?q=" + Uri.encode(t)
        }
        web.loadUrl(u)
    }

    private fun initEngine() {
        Thread {
            try {
                YoutubeDL.getInstance().init(application)
                FFmpeg.getInstance().init(application)
                try { YoutubeDL.getInstance().updateYoutubeDL(application) } catch (e: Throwable) {}
                engineReady = true
            } catch (e: Exception) {
                runOnUiThread { status.text = "Engine init failed: ${e.message}" }
            }
        }.start()
    }

    private fun chooseQuality() {
        val url = web.url ?: urlBox.text.toString()
        if (url.isBlank() || url.startsWith("https://www.google.com")) {
            toast("Open a video page first"); return
        }
        if (!engineReady) { toast("Engine is still loading, try again in a moment"); return }
        if (busy) { toast("A download is already running"); return }
        AlertDialog.Builder(this)
            .setTitle("Choose quality")
            .setItems(qualities.map { it.first }.toTypedArray()) { _, i -> startDownload(url, qualities[i].second) }
            .show()
    }
    private fun startDownload(url: String, h: Int) {
        busy = true
        bar.visibility = View.VISIBLE; bar.progress = 0
        status.text = "Starting…"
        val tmp = File(cacheDir, "dl").apply { deleteRecursively(); mkdirs() }

        Thread {
            try {
                val req = YoutubeDLRequest(url).apply {
                    addOption("--no-playlist")
                    addOption("-f", "bv*[height<=$h]+ba/b[height<=$h]/b")
                    addOption("--merge-output-format", "mp4/mkv")
                    addOption("--no-mtime")
                    addOption("-o", tmp.absolutePath + "/%(title).80s.%(ext)s")
                }
                YoutubeDL.getInstance().execute(req, "tanvirz") { p, _, _ ->
                    runOnUiThread { bar.progress = p.toInt(); status.text = "Downloading… ${p.toInt()}%" }
                }
                val files = tmp.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                    ?: emptyList()
                if (files.isEmpty()) throw Exception("No file produced")
                files.forEach { saveToDownloads(it); it.delete() }
                runOnUiThread { status.text = "✅ Saved to Downloads/TanvirzDown"; bar.progress = 100 }
            } catch (e: Exception) {
                runOnUiThread { status.text = "❌ ${e.message?.take(160)}" }
            } finally {
                busy = false
                runOnUiThread { bar.visibility = View.GONE }
            }
        }.start()
    }

    private fun saveToDownloads(f: File) {
        val mime = when (f.extension.lowercase()) {
            "mp4" -> "video/mp4"; "mkv" -> "video/x-matroska"; "webm" -> "video/webm"
            "m4a" -> "audio/mp4"; "mp3" -> "audio/mpeg"; else -> "application/octet-stream"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cv = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, f.name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/TanvirzDown")
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                ?: throw Exception("Cannot create file in Downloads")
            contentResolver.openOutputStream(uri)!!.use { out -> f.inputStream().use { it.copyTo(out) } }
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "TanvirzDown")
            dir.mkdirs()
            f.copyTo(File(dir, f.name), overwrite = true)
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (web.canGoBack()) web.goBack() else super.onBackPressed() }
}
