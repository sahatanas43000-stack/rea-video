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

// ---- palette: taken from the background video (black, blood red, cold steel) ----
private val Ink = Color(0xFF07070A)
private val Blood = Color(0xFFD7142E)
private val Ember = Color(0xFFFF4D5E)
private val Bone = Color(0xFFEDE6DF)
private val Ash = Color(0xFF8E8A93)
private val Steel = Color(0xFF7C8AB8)
private val Panel = Color(0xB3070709)
private val Hair = Color(0x33EDE6DF)

private val Mono = FontFamily.Monospace
private val Serif = FontFamily.Serif

/** Two-language text: bn = Bangla UI, otherwise English. */
private class Tx(val bn: Boolean) {
    fun t(bangla: String, english: String) = if (bn) bangla else english
}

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
            @Suppress("DEPRECATION")
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 41)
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

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val dir = pendingDownload ?: return
        pendingDownload = null
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) lifecycleScope.launch { downloadReport(dir) }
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

private data class Picked(val uri: Uri, val name: String)

// ===================================================================================
//  Screen
// ===================================================================================

@Composable
private fun App(act: MainActivity, shared: MutableState<Uri?>) {
    val tx = Tx(act.uiBangla.value)
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf<Picked?>(null) }
    var lang by remember { mutableStateOf("en") }
    var running by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var logText by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<JSONObject?>(null) }
    var openReport by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    val history = remember { mutableStateListOf<File>() }

    fun refreshHistory() {
        history.clear()
        history.addAll(act.outRoot.listFiles()?.filter { File(it, "report.html").exists() }
            ?.sortedByDescending { it.name } ?: emptyList())
    }

    fun saveOrShare(dir: File, download: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            // zipping happens on a background thread inside these
            runCatching { if (download) act.downloadReport(dir) else act.shareReport(dir) }
            busy = false
        }
    }

    LaunchedEffect(Unit) { refreshHistory() }
    LaunchedEffect(shared.value) {
        shared.value?.let { picked = Picked(it, displayName(act, it)); shared.value = null }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) picked = Picked(uri, displayName(act, uri))
    }

    openReport?.let { report ->
        BackHandler { openReport = null }
        ReportView(
            tx, report,
            onClose = { openReport = null },
            onShare = { saveOrShare(report.parentFile!!, false) },
            onDownload = { saveOrShare(report.parentFile!!, true) }
        )
        return
    }

    Box(Modifier.fillMaxSize()) {
        // living backdrop + a scrim that keeps the text readable
        Backdrop(act)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0x8C000000), 0.35f to Color(0xB3000000), 1f to Color(0xF2050507)
                )
            )
        )

        Column(
            Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 14.dp)
        ) {
            // ---- top bar: tag, language switch, music ----
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Label("FIELD KIT / ${BuildInfo.version(act)}", color = Ash)
                Spacer(Modifier.weight(1f))
                Toggle("বাং", act.uiBangla.value) { act.setBangla(true) }
                Text("/", color = Ash, fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
                Toggle("EN", !act.uiBangla.value) { act.setBangla(false) }
                Spacer(Modifier.width(14.dp))
                Toggle(if (act.musicOn.value) "♪ ON" else "♪ OFF", act.musicOn.value) { act.setMusic(!act.musicOn.value) }
            }

            Spacer(Modifier.height(54.dp))
            Text("Rea", fontFamily = Serif, fontStyle = FontStyle.Italic, fontSize = 64.sp, color = Bone, lineHeight = 60.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("VIDEO", fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = Blood, letterSpacing = 10.sp)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.padding(bottom = 10.dp).width(40.dp).height(2.dp).background(Blood))
            }
            Spacer(Modifier.height(14.dp))
            Text(
                tx.t("প্রতিটা শট খুলে দেখে: ক্যামেরায় তোলা, AI-তে বানানো, নাকি কোডে আঁকা।",
                    "Takes a video apart shot by shot: filmed, AI-generated, or drawn in code."),
                color = Bone.copy(alpha = 0.78f), fontSize = 15.sp, lineHeight = 22.sp
            )

            Spacer(Modifier.height(36.dp))

            // ---- 01 source ----
            Step("01", tx.t("ভিডিও", "Source")) {
                Slab(
                    text = picked?.name ?: tx.t("ভিডিও বেছে নিন", "Choose a video"),
                    hint = if (picked == null) tx.t("গ্যালারি বা ফাইল থেকে", "from gallery or files") else tx.t("বদলাতে চাপুন", "tap to change"),
                    enabled = !running, filled = picked != null
                ) { pick.launch("video/*") }
            }

            // ---- 02 report language ----
            Step("02", tx.t("রিপোর্টের ভাষা", "Report language")) {
                Row {
                    Choice("English", lang == "en", !running) { lang = "en" }
                    Spacer(Modifier.width(10.dp))
                    Choice("中文", lang == "zh", !running) { lang = "zh" }
                }
                Text(
                    tx.t("রিপোর্ট শুধু এই দুই ভাষায় লেখা যায়।", "The report itself comes in these two languages."),
                    color = Ash, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)
                )
            }

            // ---- 03 run ----
            Step("03", tx.t("বিশ্লেষণ", "Run")) {
                val ready = picked != null && !running
                Box(
                    Modifier.fillMaxWidth().height(58.dp)
                        .background(if (ready) Blood else Color(0x22EDE6DF))
                        .clickable(enabled = ready) {
                            val p = picked ?: return@clickable
                            running = true; result = null; logText = ""
                            status = tx.t("ভিডিও কপি হচ্ছে", "Copying video")
                            act.keepScreenOn(true)
                            scope.launch {
                                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                val safe = p.name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_\\-]+"), "_").take(40).ifBlank { "video" }
                                val outDir = File(act.outRoot, "${stamp}_$safe")
                                val logFile = File(act.cacheDir, "run.log")
                                logFile.delete()
                                val poller = launch {
                                    while (true) {
                                        delay(700)
                                        if (logFile.exists()) logText = logFile.readLines().takeLast(12).joinToString("\n")
                                    }
                                }
                                val json = withContext(Dispatchers.IO) {
                                    try {
                                        val input = copyToInput(act, p)
                                        withContext(Dispatchers.Main) {
                                            status = tx.t("বিশ্লেষণ চলছে — কয়েক মিনিট লাগতে পারে", "Analysing — this can take a few minutes")
                                        }
                                        Python.getInstance().getModule("rea_android").callAttr(
                                            "run", input.absolutePath, outDir.absolutePath, lang,
                                            act.ffmpegPath, act.ffprobePath, act.filesDir.absolutePath, logFile.absolutePath
                                        ).toString()
                                    } catch (t: Throwable) {
                                        JSONObject().put("ok", false).put("error", t.toString()).toString()
                                    }
                                }
                                poller.cancel()
                                if (logFile.exists()) logText = logFile.readLines().takeLast(12).joinToString("\n")
                                val r = JSONObject(json)
                                result = r
                                running = false
                                act.keepScreenOn(false)
                                status = if (r.optBoolean("ok")) tx.t("শেষ — ${r.optInt("seconds")} সেকেন্ড", "Done — ${r.optInt("seconds")} s")
                                else tx.t("আটকে গেছে", "Stopped with an error")
                                refreshHistory()
                            }
                        },
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (running) tx.t("চলছে…", "Working…") else tx.t("বিশ্লেষণ শুরু", "Start analysis"),
                            color = if (ready || running) Bone else Ash, fontWeight = FontWeight.Bold, fontSize = 17.sp
                        )
                        Spacer(Modifier.weight(1f))
                        Text("→", color = if (ready) Bone else Ash, fontSize = 22.sp, fontFamily = Mono)
                    }
                }

                if (running || status.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    if (running) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = Blood, trackColor = Hair)
                    Spacer(Modifier.height(8.dp))
                    Label(status.uppercase(), color = if (result?.optBoolean("ok") == false) Ember else Bone)
                    if (logText.isNotBlank()) {
                        Column(
                            Modifier.padding(top = 8.dp).fillMaxWidth().background(Panel)
                                .border(BorderStroke(1.dp, Hair)).padding(10.dp).heightIn(max = 240.dp)
                        ) {
                            logText.lines().forEach { line ->
                                Row {
                                    Text("› ", color = Blood, fontFamily = Mono, fontSize = 10.sp)
                                    Text(line, color = Ash, fontFamily = Mono, fontSize = 10.sp, lineHeight = 14.sp)
                                }
                            }
                        }
                    }
                }
            }

            // ---- result ----
            result?.let { r ->
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(Panel).border(BorderStroke(1.dp, Hair))) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(if (r.optBoolean("ok")) Blood else Ember))
                    Column(Modifier.weight(1f).padding(start = 15.dp, end = 14.dp, top = 14.dp, bottom = 14.dp)) {
                        if (r.optBoolean("ok")) {
                            Label(tx.t("রায়", "VERDICT"), color = Ash)
                            Text(r.optString("verdict"), color = Bone, fontFamily = Serif, fontSize = 24.sp, lineHeight = 28.sp)
                            Spacer(Modifier.height(6.dp))
                            Row {
                                Stat(tx.t("শট", "SHOTS"), r.optString("shots"))
                                Spacer(Modifier.width(26.dp))
                                Stat(tx.t("আস্থা", "CONFIDENCE"), r.optString("confidence"))
                            }
                            val rep = r.optString("report")
                            if (rep.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                ActionRow(
                                    tx, busy,
                                    onOpen = { openReport = File(rep) },
                                    onShare = { saveOrShare(File(rep).parentFile!!, false) },
                                    onDownload = { saveOrShare(File(rep).parentFile!!, true) }
                                )
                            }
                        } else {
                            Label(tx.t("সমস্যা", "ERROR"), color = Ember)
                            Text(r.optString("error"), color = Bone, fontSize = 13.sp)
                            Text(r.optString("trace"), color = Ash, fontSize = 9.sp, fontFamily = Mono, lineHeight = 12.sp,
                                modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }

            // ---- archive ----
            if (history.isNotEmpty()) {
                Spacer(Modifier.height(34.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(tx.t("আগের রিপোর্ট", "ARCHIVE"), color = Bone)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f).height(1.dp).background(Hair))
                    Spacer(Modifier.width(10.dp))
                    Label(history.size.toString().padStart(2, '0'), color = Ash)
                }
                Spacer(Modifier.height(4.dp))
                history.take(20).forEachIndexed { i, dir ->
                    Row(
                        Modifier.fillMaxWidth().clickable { openReport = File(dir, "report.html") }.padding(vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("№${(i + 1).toString().padStart(2, '0')}", color = Blood, fontFamily = Mono, fontSize = 12.sp,
                            modifier = Modifier.width(48.dp))
                        Column(Modifier.weight(1f)) {
                            Text(prettyStamp(dir.name), color = Bone, fontSize = 14.sp)
                            Text(dir.name.split('_').drop(2).joinToString("_").ifBlank { dir.name }, color = Ash,
                                fontSize = 11.sp, fontFamily = Mono)
                        }
                        Text("↗", color = Ash, fontFamily = Mono)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Hair))
                }
            }

            Spacer(Modifier.height(30.dp))
            Text(
                tx.t("ফোনে বাদ থাকে: গান/কণ্ঠ আলাদা করা, লেখা পড়া (OCR), কথা শোনা, AI-মডেল দিয়ে দেখা। শট, ক্যামেরা, আলো, কাট, রং আর শব্দের বিশ্লেষণ চলে।",
                    "Not on the phone: stem separation, OCR, speech recognition, VLM review. Shots, camera, light, cuts, colour and sound analysis all run."),
                color = Ash, fontSize = 11.sp, lineHeight = 16.sp
            )
            Spacer(Modifier.height(40.dp))
        }
    }
}

// ===================================================================================
//  Pieces
// ===================================================================================

@OptIn(UnstableApi::class)
@Composable
private fun Backdrop(act: MainActivity) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { c ->
            PlayerView(c).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                player = act.backdrop
            }
        },
        onRelease = { it.player = null }
    )
}

@Composable
private fun Label(text: String, color: Color, size: TextUnit = 11.sp) =
    Text(text, color = color, fontFamily = Mono, fontSize = size, letterSpacing = 2.sp)

@Composable
private fun Toggle(text: String, active: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = if (active) Bone else Ash, fontFamily = Mono, fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
        Box(Modifier.padding(top = 3.dp).width(18.dp).height(2.dp).background(if (active) Blood else Color.Transparent))
    }
}

@Composable
private fun Step(num: String, title: String, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 26.dp)) {
        Column(Modifier.width(52.dp)) {
            Text(num, color = Blood, fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.padding(top = 6.dp).width(1.dp).height(36.dp).background(Hair))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Bone, fontSize = 13.sp, letterSpacing = 1.sp, modifier = Modifier.padding(bottom = 10.dp))
            content()
        }
    }
}

@Composable
private fun Slab(text: String, hint: String, enabled: Boolean, filled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Panel)
            .border(BorderStroke(1.dp, if (filled) Blood.copy(alpha = 0.7f) else Hair))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(text, color = Bone, fontSize = 15.sp, maxLines = 2)
            Text(hint, color = Ash, fontSize = 11.sp, fontFamily = Mono)
        }
        Text("+", color = if (filled) Blood else Bone, fontSize = 24.sp, fontFamily = Mono)
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.background(if (selected) Bone else Panel)
            .border(BorderStroke(1.dp, if (selected) Bone else Hair))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) { Text(text, color = if (selected) Ink else Bone, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Label(label, color = Ash, size = 10.sp)
        Text(value, color = Steel, fontFamily = Mono, fontSize = 16.sp)
    }
}

@Composable
private fun ActionRow(tx: Tx, busy: Boolean, onOpen: (() -> Unit)?, onShare: () -> Unit, onDownload: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onOpen != null) Act(tx.t("খুলুন", "Open"), true, Modifier.weight(1f), onOpen)
        Act(tx.t("শেয়ার", "Share"), false, Modifier.weight(1f), if (busy) ({}) else onShare)
        Act(tx.t("ডাউনলোড", "Download"), false, Modifier.weight(1f), if (busy) ({}) else onDownload)
    }
}

@Composable
private fun Act(text: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(42.dp).background(if (primary) Blood else Color.Transparent)
            .border(BorderStroke(1.dp, if (primary) Blood else Bone.copy(alpha = 0.5f)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, color = Bone, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ReportView(tx: Tx, report: File, onClose: () -> Unit, onShare: () -> Unit, onDownload: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Ink).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", color = Bone, fontFamily = Mono, fontSize = 22.sp,
                modifier = Modifier.clickable(onClick = onClose).padding(end = 12.dp))
            Column(Modifier.weight(1f)) {
                Label(tx.t("রিপোর্ট", "REPORT"), color = Ash, size = 10.sp)
                Text(prettyStamp(report.parentFile?.name ?: ""), color = Bone, fontSize = 13.sp)
            }
        }
        Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
            ActionRow(tx, false, onOpen = null, onShare = onShare, onDownload = onDownload)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Blood))
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = true
                    @Suppress("DEPRECATION")
                    settings.allowFileAccessFromFileURLs = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    webViewClient = WebViewClient()
                    loadUrl(Uri.fromFile(report).toString())
                }
            }
        )
    }
}

private object BuildInfo {
    fun version(act: MainActivity): String =
        runCatching { "v" + (act.packageManager.getPackageInfo(act.packageName, 0).versionName ?: "") }.getOrDefault("")
}

/** "20261127_014441_6594" -> "27 Nov 2026 · 01:44" */
private fun prettyStamp(name: String): String = runCatching {
    val d = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).parse(name.take(15))!!
    SimpleDateFormat("d MMM yyyy · HH:mm", Locale.US).format(d)
}.getOrDefault(name)

private fun displayName(act: MainActivity, uri: Uri): String {
    runCatching {
        act.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: "video.mp4"
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "video.mp4"
}

private fun copyToInput(act: MainActivity, p: Picked): File {
    val dir = File(act.cacheDir, "input").apply { deleteRecursively(); mkdirs() }
    val ext = p.name.substringAfterLast('.', "mp4").lowercase().take(5).ifBlank { "mp4" }
    val safe = p.name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_\\-]+"), "_").take(40).ifBlank { "video" }
    val dst = File(dir, "$safe.$ext")
    act.contentResolver.openInputStream(p.uri).use { input ->
        requireNotNull(input) { "cannot open video" }
        dst.outputStream().use { input.copyTo(it) }
    }
    return dst
}
