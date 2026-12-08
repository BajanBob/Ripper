package com.bajanbob.videodownloader

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.*
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.*
import java.io.File

class MainActivity : Activity() {
    private val app get() = application as App
    private val ui = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private val processId = "vdl-download"
    private var lastUri: Uri? = null

    private lateinit var url: EditText
    private lateinit var engine: TextView
    private lateinit var status: TextView
    private lateinit var log: TextView
    private lateinit var progress: ProgressBar
    private lateinit var download: Button
    private lateinit var cancel: Button
    private lateinit var open: Button
    private lateinit var update: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        url = findViewById(R.id.url); engine = findViewById(R.id.engine); status = findViewById(R.id.status)
        log = findViewById(R.id.log); progress = findViewById(R.id.progress); download = findViewById(R.id.download)
        cancel = findViewById(R.id.cancel); open = findViewById(R.id.open); update = findViewById(R.id.update)

        findViewById<Button>(R.id.paste).setOnClickListener {
            val clip = (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
            val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            if (text.isNotBlank()) url.setText(extractLinks(text).joinToString("\n").ifEmpty { text.trim() })
        }
        findViewById<Button>(R.id.clear).setOnClickListener { url.setText("") }
        download.setOnClickListener { startDownload() }
        cancel.setOnClickListener {
            YoutubeDL.getInstance().destroyProcessById(processId)
            job?.cancel()
        }
        open.setOnClickListener { lastUri?.let { openFile(it) } }
        update.setOnClickListener { updateEngine() }

        handleShare(intent)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)
        }
        ui.launch {
            app.engineError.collect { e ->
                engine.text = when (e) {
                    null -> "Preparing the download engine (first start takes a moment)…"
                    "" -> "Ready · engine " + (withContext(Dispatchers.IO) { YoutubeDL.getInstance().version(app) } ?: "")
                    else -> "Engine failed to start: $e"
                }
                download.isEnabled = e == "" && job == null
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    override fun onDestroy() {
        ui.cancel()
        super.onDestroy()
    }

    private fun handleShare(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val links = extractLinks(text)
            if (links.isNotEmpty()) {
                url.setText(links.joinToString("\n"))
                status.text = "Link received. Choose a format and tap Download."
            }
        }
    }

    private fun extractLinks(text: String): List<String> =
        Regex("""https?://[^\s<>"']+""").findAll(text).map { it.value.trimEnd('.', ',', ')') }.distinct().toList()

    private fun chosenFormat(): List<Pair<String, String?>> {
        fun video(h: Int?): List<Pair<String, String?>> {
            val lim = if (h == null) "" else "[height<=$h]"
            return listOf("-f" to "bv*$lim[ext=mp4]+ba[ext=m4a]/b$lim[ext=mp4]/bv*$lim+ba/b$lim/b",
                          "--merge-output-format" to "mp4")
        }
        return when (findViewById<RadioGroup>(R.id.format).checkedRadioButtonId) {
            R.id.f1080 -> video(1080)
            R.id.f720 -> video(720)
            R.id.f480 -> video(480)
            R.id.fMp3 -> listOf("-x" to null, "--audio-format" to "mp3", "--audio-quality" to "0")
            else -> video(null)
        }
    }

    private fun setBusy(busy: Boolean) {
        download.isEnabled = !busy && app.engineError.value == ""
        cancel.visibility = if (busy) View.VISIBLE else View.GONE
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        update.isEnabled = !busy
        if (busy) { open.visibility = View.GONE; progress.isIndeterminate = true }
    }

    private fun addLog(line: String) {
        val t = (log.text.toString() + line + "\n").takeLast(6000)
        log.text = t
    }

    private fun startDownload() {
        val links = extractLinks(url.text.toString())
        if (links.isEmpty()) { status.text = "Paste a link that starts with http:// or https://"; return }
        val format = chosenFormat()
        val playlist = findViewById<CheckBox>(R.id.playlist).isChecked
        val zip = findViewById<CheckBox>(R.id.zip).isChecked
        log.text = ""
        setBusy(true)
        job = ui.launch {
            var saved = 0
            var failed = 0
            try {
                for ((n, link) in links.withIndex()) {
                    status.text = "Downloading ${n + 1} of ${links.size}…"
                    val work = File(cacheDir, "dl").apply { deleteRecursively(); mkdirs() }
                    try {
                        withContext(Dispatchers.IO) {
                            val req = YoutubeDLRequest(link)
                            req.addOption("-o", work.absolutePath + "/%(title).120B [%(id)s].%(ext)s")
                            req.addOption(if (playlist) "--yes-playlist" else "--no-playlist")
                            req.addOption("--no-mtime")
                            req.addOption("--newline")
                            for ((k, v) in format) if (v == null) req.addOption(k) else req.addOption(k, v)
                            YoutubeDL.getInstance().execute(req, processId, false) { pct, eta, line ->
                                runOnUiThread {
                                    if (pct >= 0) {
                                        progress.isIndeterminate = false
                                        progress.progress = (pct * 10).toInt()
                                        status.text = "Downloading ${n + 1} of ${links.size} · ${"%.1f".format(pct)}%" +
                                            (if (eta > 0) " · ${eta / 60}:${"%02d".format(eta % 60)} left" else "")
                                    }
                                    if (line.isNotBlank() && !line.startsWith("[download]")) addLog(line)
                                }
                            }
                        }
                        val files = work.listFiles()?.filter { it.isFile && it.length() > 0 && !it.name.endsWith(".part") }
                            .orEmpty().sortedBy { it.name }
                        if (files.isEmpty()) throw IllegalStateException("Nothing was downloaded")
                        status.text = "Saving to Downloads…"
                        withContext(Dispatchers.IO) {
                            if (zip) {
                                val base = if (files.size == 1) files[0].name.substringBeforeLast('.') else "VideoDownloader ${System.currentTimeMillis() / 1000}"
                                val z = Saver.zip(files, File(cacheDir, "$base.zip"))
                                lastUri = Saver.publish(app, z)
                                z.delete()
                            } else {
                                for (f in files) lastUri = Saver.publish(app, f)
                            }
                        }
                        saved += files.size
                        addLog("Saved: " + files.joinToString { it.name } + if (zip) " (zipped)" else "")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: YoutubeDL.CanceledException) {
                        throw CancellationException("cancelled")
                    } catch (e: Throwable) {
                        failed++
                        addLog("FAILED $link\n" + (e.message ?: e.toString()).lines().filter { it.isNotBlank() }.takeLast(6).joinToString("\n"))
                    } finally {
                        work.deleteRecursively()
                    }
                }
                status.text = when {
                    failed == 0 -> "✓ Saved $saved file${if (saved == 1) "" else "s"} to Downloads/${Saver.FOLDER}"
                    saved == 0 -> "✗ Download failed. See Details; if a site changed, tap Update download engine."
                    else -> "Saved $saved, $failed link${if (failed == 1) "" else "s"} failed (see Details)"
                }
                if (saved > 0 && lastUri != null) open.visibility = View.VISIBLE
            } catch (e: CancellationException) {
                status.text = "Cancelled"
            } finally {
                job = null
                setBusy(false)
            }
        }
    }

    private fun updateEngine() {
        setBusy(true)
        status.text = "Updating the download engine…"
        ui.launch {
            try {
                val r = withContext(Dispatchers.IO) { YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE) }
                val v = withContext(Dispatchers.IO) { YoutubeDL.getInstance().version(app) }
                status.text = (if (r == YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE) "Already up to date" else "✓ Updated") + " · engine $v"
                engine.text = "Ready · engine $v"
            } catch (e: Throwable) {
                status.text = "Update failed: ${e.message}"
            } finally {
                setBusy(false)
            }
        }
    }

    private fun openFile(uri: Uri) {
        val type = contentResolver.getType(uri) ?: Saver.mimeOf(uri.lastPathSegment ?: "")
        try {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) {
            Toast.makeText(this, "No app can open this file. Find it in Files → Downloads → ${Saver.FOLDER}.", Toast.LENGTH_LONG).show()
        }
    }
}
