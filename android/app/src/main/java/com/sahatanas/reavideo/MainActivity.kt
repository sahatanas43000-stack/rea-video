package com.sahatanas.reavideo

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private val Accent = Color(0xFF6644D8)
private val Bg = Color(0xFF0F1020)
private val CardBg = Color(0xFF1B1D33)
private val Muted = Color(0xFFB0B3CC)

class MainActivity : ComponentActivity() {

    private val sharedVideo = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Python.isStarted()) Python.start(AndroidPlatform(this))
        sharedVideo.value = videoFromIntent(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = CardBg)) {
                Box(Modifier.fillMaxSize().background(Bg)) { App(this@MainActivity, sharedVideo) }
            }
        }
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
}

private data class Picked(val uri: Uri, val name: String)

@Composable
private fun App(act: MainActivity, shared: androidx.compose.runtime.MutableState<Uri?>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf<Picked?>(null) }
    var lang by remember { mutableStateOf("en") }
    var running by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var logText by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<JSONObject?>(null) }
    var openReport by remember { mutableStateOf<File?>(null) }
    var toolLine by remember { mutableStateOf("") }
    val history = remember { mutableStateListOf<File>() }

    fun refreshHistory() {
        history.clear()
        history.addAll(act.outRoot.listFiles()?.filter { File(it, "report.html").exists() }
            ?.sortedByDescending { it.name } ?: emptyList())
    }

    LaunchedEffect(Unit) {
        refreshHistory()
        toolLine = withContext(Dispatchers.IO) {
            runCatching {
                Python.getInstance().getModule("rea_android")
                    .callAttr("check_tools", act.ffmpegPath, act.ffprobePath).toString()
            }.getOrElse { "ERROR ${it.message}" }
        }
    }

    LaunchedEffect(shared.value) {
        shared.value?.let { picked = Picked(it, displayName(act, it)); shared.value = null }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) picked = Picked(uri, displayName(act, uri))
    }

    openReport?.let { report ->
        BackHandler { openReport = null }
        ReportView(report, onClose = { openReport = null }, onShare = { shareReport(act, report.parentFile!!) })
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Text("🎬 Rea Video", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("ভিডিওটা ক্যামেরায় তোলা, AI দিয়ে বানানো, নাকি কোড দিয়ে — শট ধরে ধরে বের করে।",
            color = Muted, fontSize = 14.sp)

        SectionCard {
            Text("১. ভিডিও বেছে নিন", fontWeight = FontWeight.SemiBold, color = Color.White)
            Spacer(Modifier.height(8.dp))
            Button(onClick = { pick.launch("video/*") }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                Text(if (picked == null) "📁 ভিডিও বাছাই করুন" else "📁 অন্য ভিডিও")
            }
            picked?.let { Text("✅ ${it.name}", color = Color(0xFF8BE28B), modifier = Modifier.padding(top = 8.dp)) }
        }

        SectionCard {
            Text("২. রিপোর্টের ভাষা", fontWeight = FontWeight.SemiBold, color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = lang == "en", onClick = { lang = "en" }, label = { Text("English") }, enabled = !running)
                FilterChip(selected = lang == "zh", onClick = { lang = "zh" }, label = { Text("中文") }, enabled = !running)
            }
        }

        Button(
            onClick = {
                val p = picked ?: return@Button
                running = true; result = null; logText = ""; status = "ভিডিও কপি হচ্ছে…"
                act.keepScreenOn(true)
                scope.launch {
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    val safe = p.name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_\\-]+"), "_").take(40).ifBlank { "video" }
                    val outDir = File(act.outRoot, "${stamp}_$safe")
                    val logFile = File(act.cacheDir, "run.log")
                    val poller = launch {
                        while (true) {
                            delay(700)
                            if (logFile.exists()) logText = logFile.readLines().takeLast(14).joinToString("\n")
                        }
                    }
                    val json = withContext(Dispatchers.IO) {
                        try {
                            val input = copyToInput(act, p)
                            withContext(Dispatchers.Main) { status = "বিশ্লেষণ চলছে… (কয়েক মিনিট লাগতে পারে)" }
                            Python.getInstance().getModule("rea_android").callAttr(
                                "run", input.absolutePath, outDir.absolutePath, lang,
                                act.ffmpegPath, act.ffprobePath, act.filesDir.absolutePath, logFile.absolutePath
                            ).toString()
                        } catch (t: Throwable) {
                            JSONObject().put("ok", false).put("error", t.toString()).toString()
                        }
                    }
                    poller.cancel()
                    if (logFile.exists()) logText = logFile.readLines().takeLast(14).joinToString("\n")
                    val r = JSONObject(json)
                    result = r
                    running = false
                    act.keepScreenOn(false)
                    status = if (r.optBoolean("ok")) "✅ শেষ! (${r.optInt("seconds")} সেকেন্ড)" else "❌ সমস্যা হয়েছে"
                    refreshHistory()
                }
            },
            enabled = picked != null && !running,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent)
        ) { Text("🔍 বিশ্লেষণ শুরু করুন", fontSize = 17.sp, fontWeight = FontWeight.Bold) }

        if (running || status.isNotEmpty()) {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (running) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.size(10.dp))
                    }
                    Text(status, color = Color.White)
                }
                if (logText.isNotBlank()) {
                    Text(logText, color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(top = 8.dp).heightIn(max = 260.dp))
                }
            }
        }

        result?.let { r ->
            SectionCard {
                if (r.optBoolean("ok")) {
                    Text("ফলাফল", fontWeight = FontWeight.SemiBold, color = Color.White)
                    Text("রায়: ${r.optString("verdict")}", color = Color.White)
                    Text("শট: ${r.optString("shots")}   ·   আস্থা: ${r.optString("confidence")}", color = Muted)
                    val rep = r.optString("report")
                    if (rep.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { openReport = File(rep) }) { Text("📄 রিপোর্ট দেখুন") }
                            OutlinedButton(onClick = { shareReport(act, File(rep).parentFile!!) }) { Text("📤 শেয়ার") }
                        }
                    }
                } else {
                    Text("সমস্যা: ${r.optString("error")}", color = Color(0xFFFF8A80))
                    Text(r.optString("trace"), color = Muted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        if (history.isNotEmpty()) {
            Text("আগের রিপোর্ট", fontWeight = FontWeight.SemiBold, color = Color.White)
            history.take(15).forEach { dir ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    modifier = Modifier.fillMaxWidth().clickable { openReport = File(dir, "report.html") }
                ) { Text("📄 ${dir.name}", color = Color.White, modifier = Modifier.padding(12.dp)) }
            }
        }

        Text(
            "ফোনে যা বাদ: গান/কণ্ঠ আলাদা করা, লেখা পড়া (OCR), কথা শোনা, AI-মডেল দিয়ে দেখা। " +
                "শট, ক্যামেরা, আলো, কাট, রং, শব্দের বিশ্লেষণ চলে।",
            color = Muted, fontSize = 12.sp
        )
        if (toolLine.isNotEmpty()) Text("ffmpeg: $toolLine", color = Muted, fontSize = 10.sp)
        Text("v${BuildConfigCompat.versionName(act)}", color = Muted, fontSize = 10.sp)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) { Column(Modifier.padding(16.dp)) { content() } }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ReportView(report: File, onClose: () -> Unit, onShare: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = onClose) { Text("← ফিরে যান") }
            Button(onClick = onShare) { Text("📤 শেয়ার") }
        }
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

private object BuildConfigCompat {
    fun versionName(act: MainActivity): String =
        runCatching { act.packageManager.getPackageInfo(act.packageName, 0).versionName ?: "" }.getOrDefault("")
}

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
        requireNotNull(input) { "ভিডিও খোলা যায়নি" }
        dst.outputStream().use { input.copyTo(it) }
    }
    return dst
}

private fun shareReport(act: MainActivity, dir: File) {
    val shareDir = File(act.cacheDir, "share").apply { mkdirs() }
    val zip = File(shareDir, "${dir.name}_report.zip")
    ZipOutputStream(zip.outputStream()).use { zos ->
        dir.walkTopDown().filter { it.isFile }.forEach { f ->
            zos.putNextEntry(ZipEntry(f.relativeTo(dir).path))
            f.inputStream().use { it.copyTo(zos) }
            zos.closeEntry()
        }
    }
    val uri = FileProvider.getUriForFile(act, "${act.packageName}.files", zip)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/zip"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    act.startActivity(Intent.createChooser(send, "রিপোর্ট শেয়ার"))
}
