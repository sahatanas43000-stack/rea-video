package com.sahatanas.reavideo

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream


class MainActivity : ComponentActivity() {

    private val sharedVideo = mutableStateOf<Uri?>(null)
    val musicOn = mutableStateOf(true)
    val uiBangla = mutableStateOf(true)
    private val prefs by lazy { getSharedPreferences("rea", MODE_PRIVATE) }

    lateinit var music: ExoPlayer
        private set
    lateinit var backdrop: ExoPlayer
        private set
    private var pendingDownload: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Python.isStarted()) Python.start(AndroidPlatform(this))
        Fonts.init(this)
        musicOn.value = prefs.getBoolean("music", true)
        uiBangla.value = prefs.getBoolean("bangla", true)

        // Background songs: play only while the app is on screen (onStart / onStop below).
        music = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true
            )
            setMediaItems(listOf(raw(R.raw.song1), raw(R.raw.song2)))
            repeatMode = Player.REPEAT_MODE_ALL
            prepare()
        }
        // Background video: silent file, muted player, endless loop.
        backdrop = ExoPlayer.Builder(this).build().apply {
            setMediaItem(raw(R.raw.bg_video))
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            prepare()
        }

        sharedVideo.value = videoFromIntent(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Blood, background = Ink, surface = Ink)) {
                Box(Modifier.fillMaxSize().background(Ink)) { App(this@MainActivity, sharedVideo) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        backdrop.play()
        if (musicOn.value) music.play()
    }

    override fun onStop() {
        super.onStop()
        backdrop.pause()
        music.pause()
    }

    override fun onDestroy() {
        music.release()
        backdrop.release()
        super.onDestroy()
    }

    private fun raw(id: Int) = MediaItem.fromUri(Uri.parse("android.resource://$packageName/$id"))

    fun setMusic(on: Boolean) {
        musicOn.value = on
        prefs.edit().putBoolean("music", on).apply()
        if (on) music.play() else music.pause()
    }

    fun setBangla(on: Boolean) {
        uiBangla.value = on
        prefs.edit().putBoolean("bangla", on).apply()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        videoFromIntent(intent)?.let { sharedVideo.value = it }
    }

    @Suppress("DEPRECATION")
    private fun videoFromIntent(intent: Intent?): Uri? {
        if (intent?.action != Intent.ACTION_SEND) return null
        return if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else intent.getParcelableExtra(Intent.EXTRA_STREAM)
    }

    fun keepScreenOn(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    val ffmpegPath: String get() = File(applicationInfo.nativeLibraryDir, "libffmpeg.so").absolutePath
    val ffprobePath: String get() = File(applicationInfo.nativeLibraryDir, "libffprobe.so").absolutePath
    val outRoot: File get() = File(filesDir, "out").apply { mkdirs() }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    private val tx get() = Tx(uiBangla.value)

    // ---------------- share / download the report zip ----------------

    suspend fun shareReport(dir: File) {
        val zip = withContext(Dispatchers.IO) {
            val shareDir = File(cacheDir, "share").apply { mkdirs() }
            File(shareDir, "${dir.name}_report.zip").also { z -> z.outputStream().use { zipDir(dir, it) } }
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.files", zip)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, tx.t("রিপোর্ট শেয়ার", "Share report")))
    }

    suspend fun downloadReport(dir: File) {
        if (Build.VERSION.SDK_INT < 29 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownload = dir
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        val name = "${dir.name}_report.zip"
        val where = withContext(Dispatchers.IO) { runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ReaVideo")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = requireNotNull(contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
                requireNotNull(contentResolver.openOutputStream(uri)).use { zipDir(dir, it) }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
            } else {
                @Suppress("DEPRECATION")
                val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "ReaVideo")
                folder.mkdirs()
                File(folder, name).outputStream().use { zipDir(dir, it) }
            }
            "Download/ReaVideo/$name"
        } }
        where.onSuccess { toast(tx.t("সেভ হয়েছে: $it", "Saved: $it")) }
            .onFailure { toast(tx.t("সেভ হয়নি: ${it.message}", "Could not save: ${it.message}")) }
    }

    private val storagePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val dir = pendingDownload ?: return@registerForActivityResult
        pendingDownload = null
        if (granted) lifecycleScope.launch { downloadReport(dir) }
        else toast(tx.t("অনুমতি ছাড়া Downloads-এ সেভ করা যায় না", "Storage permission is needed to save to Downloads"))
    }
}

private fun zipDir(dir: File, out: OutputStream) {
    ZipOutputStream(out).use { zos ->
        dir.walkTopDown().filter { it.isFile }.forEach { f ->
            zos.putNextEntry(ZipEntry(f.relativeTo(dir).path))
            f.inputStream().use { it.copyTo(zos) }
            zos.closeEntry()
        }
    }
}

internal data class Picked(val uri: Uri, val name: String)

