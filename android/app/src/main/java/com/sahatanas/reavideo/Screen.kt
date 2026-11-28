package com.sahatanas.reavideo

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Typeface
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.chaquo.python.Python
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---- palette: taken from the background video (black, blood red, cold steel) ----
internal val Ink = Color(0xFF07070A)
internal val Blood = Color(0xFFD7142E)
private val Ember = Color(0xFFFF4D5E)
private val Bone = Color(0xFFEDE6DF)
private val Ash = Color(0xFF8E8A93)
private val Steel = Color(0xFF8FA0D6)
private val Panel = Color(0xB3070709)
private val Hair = Color(0x33EDE6DF)

// ---- type ----
internal object Fonts {
    val display = FontFamily(Font(R.font.anton))
    val mono = FontFamily(Font(R.font.anonymous_pro, FontWeight.Normal), Font(R.font.anonymous_pro_bold, FontWeight.Bold))
    val sans = FontFamily(
        Font(R.font.fira_regular, FontWeight.Normal),
        Font(R.font.fira_medium, FontWeight.Medium),
        Font(R.font.fira_semibold, FontWeight.SemiBold),
        Font(R.font.fira_bold, FontWeight.Bold),
    )

    // Bangla fonts are fetched into assets/fonts at build time; missing files just fall back.
    var banglaBody: FontFamily? = null
        private set
    var banglaStrong: FontFamily? = null
        private set
    var banglaDisplay: FontFamily? = null
        private set

    fun init(ctx: Context) {
        fun load(name: String): FontFamily? = runCatching {
            FontFamily(Typeface(android.graphics.Typeface.createFromAsset(ctx.assets, "fonts/$name")))
        }.getOrNull()
        banglaBody = load("HindSiliguri-Regular.ttf")
        banglaStrong = load("HindSiliguri-SemiBold.ttf") ?: banglaBody
        banglaDisplay = load("Galada-Regular.ttf")
    }
}

/** Two-language text and the matching fonts: bn = Bangla UI, otherwise English. */
internal class Tx(val bn: Boolean) {
    fun t(bangla: String, english: String) = if (bn) bangla else english
    val body: FontFamily get() = if (bn) Fonts.banglaBody ?: Fonts.sans else Fonts.sans
    val strong: FontFamily get() = if (bn) Fonts.banglaStrong ?: Fonts.sans else Fonts.sans
    val label: FontFamily get() = if (bn) Fonts.banglaStrong ?: Fonts.mono else Fonts.mono
    val script: FontFamily get() = if (bn) Fonts.banglaDisplay ?: Fonts.banglaBody ?: Fonts.sans else Fonts.sans
}

// ===================================================================================
//  Motion
// ===================================================================================

/** Tap with a springy squash, a short flash and a haptic tick. */
private fun Modifier.press(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed && enabled) 0.94f else 1f,
        spring(dampingRatio = 0.42f, stiffness = 520f), label = "press-scale"
    )
    val flash by animateFloatAsState(if (pressed && enabled) 0.16f else 0f, tween(120), label = "press-flash")
    val wave = remember { Animatable(1f) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(src, enabled) {
        src.interactions.collect { i ->
            if (i is PressInteraction.Press && enabled) {
                origin = i.pressPosition
                launch { wave.snapTo(0f); wave.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
            }
        }
    }
    val haptic = LocalHapticFeedback.current
    this
        .graphicsLayer { scaleX = scale; scaleY = scale; clip = true }
        .drawWithContent {
            drawContent()
            if (flash > 0f) drawRect(Color.White.copy(alpha = flash))
            if (wave.value < 1f) {
                val maxR = size.maxDimension * 1.2f
                drawCircle(Ember.copy(alpha = 0.45f * (1f - wave.value)), radius = maxR * wave.value, center = origin)
            }
        }
        .clickable(interactionSource = src, indication = null, enabled = enabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

/** Fade + slide up once, after [delayMs]. */
private fun Modifier.rise(delayMs: Int): Modifier = composed {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        a.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
    }
    graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 70f }
}

// ===================================================================================
//  Screen
// ===================================================================================

@Composable
internal fun App(act: MainActivity, shared: MutableState<Uri?>) {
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
    var toDelete by remember { mutableStateOf<File?>(null) }
    var update by remember { mutableStateOf<Updater.Update?>(null) }

    fun refreshHistory() {
        history.clear()
        history.addAll(act.outRoot.listFiles()?.filter { File(it, "report.html").exists() }
            ?.sortedByDescending { it.name } ?: emptyList())
    }

    fun saveOrShare(dir: File, download: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { if (download) act.downloadReport(dir) else act.shareReport(dir) }
            busy = false
        }
    }

    fun start() {
        val p = picked ?: return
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
    }

    LaunchedEffect(Unit) { refreshHistory() }
    LaunchedEffect(Unit) { update = Updater.check(act) }
    LaunchedEffect(shared.value) {
        shared.value?.let { picked = Picked(it, displayName(act, it)); shared.value = null }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) picked = Picked(uri, displayName(act, uri))
    }

    openReport?.let { report ->
        BackHandler { openReport = null }
        ReportView(
            tx, report, busy,
            onClose = { openReport = null },
            onShare = { saveOrShare(report.parentFile!!, false) },
            onDownload = { saveOrShare(report.parentFile!!, true) }
        )
        return
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(act)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color(0x80000000), 0.4f to Color(0xB8000000), 1f to Color(0xF5050507))
            )
        )

        Column(
            Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 14.dp)
        ) {
            // ---- top bar ----
            Row(Modifier.fillMaxWidth().rise(0), verticalAlignment = Alignment.CenterVertically) {
                Label("ANALYZER / ${BuildInfo.version(act)}", color = Ash, family = Fonts.mono)
                Spacer(Modifier.weight(1f))
                Toggle("বাং", act.uiBangla.value, Fonts.banglaStrong ?: Fonts.sans) { act.setBangla(true) }
                Text("/", color = Ash, fontFamily = Fonts.mono, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
                Toggle("EN", !act.uiBangla.value, Fonts.mono) { act.setBangla(false) }
                Spacer(Modifier.width(14.dp))
                MusicToggle(act.musicOn.value) { act.setMusic(!act.musicOn.value) }
            }

            update?.let { u ->
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth().border(1.dp, Blood)
                        .press { Updater.open(act, u) }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tx.t("নতুন আপডেট এসেছে — v${u.version}", "New update — v${u.version}"),
                        color = Bone, fontFamily = tx.strong, fontSize = if (tx.bn) 16.sp else 14.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Label(tx.t("ডাউনলোড ↓", "DOWNLOAD ↓"), color = Blood, family = if (tx.bn) tx.strong else Fonts.mono)
                }
            }

            Spacer(Modifier.height(40.dp))
            Title()
            Spacer(Modifier.height(16.dp))
            Text(
                tx.t("প্রতিটা শট খুলে দেখে — ক্যামেরায় তোলা, AI-তে বানানো, নাকি কোডে আঁকা।",
                    "Takes a video apart, shot by shot — filmed, AI-generated, or drawn in code."),
                color = Bone.copy(alpha = 0.82f), fontSize = if (tx.bn) 19.sp else 16.sp,
                lineHeight = if (tx.bn) 28.sp else 23.sp, fontFamily = tx.script, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).rise(350)
            )

            Spacer(Modifier.height(34.dp))

            Step("01", tx.t("ভিডিও", "SOURCE"), tx, 450) {
                Slab(
                    tx = tx,
                    text = picked?.name ?: tx.t("ভিডিও বেছে নিন", "Choose a video"),
                    hint = if (picked == null) tx.t("গ্যালারি বা ফাইল থেকে", "from gallery or files") else tx.t("বদলাতে চাপুন", "tap to change"),
                    enabled = !running, filled = picked != null
                ) { pick.launch("video/*") }
            }

            Step("02", tx.t("রিপোর্টের ভাষা", "REPORT LANGUAGE"), tx, 550) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Choice("English", lang == "en", !running, Fonts.sans) { lang = "en" }
                    Spacer(Modifier.width(10.dp))
                    Choice("中文", lang == "zh", !running, Fonts.sans) { lang = "zh" }
                }
                Text(
                    tx.t("রিপোর্ট শুধু এই দুই ভাষায় লেখা যায়।", "The report itself comes in these two languages."),
                    color = Ash, fontSize = 12.sp, fontFamily = tx.body, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 9.dp)
                )
            }

            Step("03", tx.t("বিশ্লেষণ", "RUN"), tx, 650) {
                StartButton(
                    tx = tx,
                    ready = picked != null && !running,
                    running = running,
                    onClick = { start() }
                )

                if (running || status.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    if (running) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = Blood, trackColor = Hair)
                    Spacer(Modifier.height(8.dp))
                    Label(
                        if (tx.bn) status else status.uppercase(),
                        color = if (result?.optBoolean("ok") == false) Ember else Bone, family = tx.label
                    )
                    Spacer(Modifier.height(2.dp))
                    if (logText.isNotBlank()) {
                        Column(
                            Modifier.padding(top = 8.dp).fillMaxWidth().background(Panel)
                                .border(BorderStroke(1.dp, Hair)).padding(10.dp).heightIn(max = 240.dp)
                        ) {
                            logText.lines().forEach { line ->
                                Row {
                                    Text("› ", color = Blood, fontFamily = Fonts.mono, fontSize = 11.sp)
                                    Text(line, color = Ash, fontFamily = Fonts.mono, fontSize = 11.sp, lineHeight = 15.sp)
                                }
                            }
                        }
                    }
                }
            }

            result?.let { r ->
                key(r) {
                    ResultCard(
                        tx, r, busy, Modifier.rise(0),
                        onOpen = { openReport = File(r.optString("report")) },
                        onShare = { saveOrShare(File(r.optString("report")).parentFile!!, false) },
                        onDownload = { saveOrShare(File(r.optString("report")).parentFile!!, true) }
                    )
                }
            }

            if (history.isNotEmpty()) {
                Spacer(Modifier.height(34.dp))
                Row(Modifier.fillMaxWidth().rise(750), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(1.dp).background(Hair))
                    Spacer(Modifier.width(12.dp))
                    Label(tx.t("আগের রিপোর্ট", "ARCHIVE"), color = Bone, family = tx.label)
                    Spacer(Modifier.width(8.dp))
                    Label(history.size.toString().padStart(2, '0'), color = Blood, family = Fonts.mono)
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f).height(1.dp).background(Hair))
                }
                Spacer(Modifier.height(6.dp))
                history.take(20).forEachIndexed { i, dir ->
                    key(dir.name) {
                        Box(Modifier.padding(top = 10.dp).rise(800 + i * 70).fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth()
                                .press { openReport = File(dir, "report.html") }
                                .background(Panel).border(BorderStroke(1.dp, Hair)).padding(vertical = 13.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("№${(i + 1).toString().padStart(2, '0')}", color = Blood, fontFamily = Fonts.mono,
                                fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 2.sp)
                            Text(prettyStamp(dir.name), color = Bone, fontSize = 16.sp, fontFamily = Fonts.sans,
                                fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 2.dp))
                            Text(dir.name.split('_').drop(2).joinToString("_").ifBlank { dir.name }, color = Ash,
                                fontSize = 11.sp, fontFamily = Fonts.mono)
                        }
                        // delete: small ✕ in the corner, asks before removing
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(6.dp).press { toDelete = dir }
                                .border(BorderStroke(1.dp, Blood.copy(alpha = 0.6f))).padding(horizontal = 9.dp, vertical = 4.dp)
                        ) { Text("✕", color = Ember, fontFamily = Fonts.mono, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }

            Spacer(Modifier.height(30.dp))
            Text(
                tx.t("ফোনে বাদ থাকে: গান/কণ্ঠ আলাদা করা, লেখা পড়া (OCR), কথা শোনা, AI-মডেল দিয়ে দেখা। শট, ক্যামেরা, আলো, কাট, রং আর শব্দের বিশ্লেষণ চলে।",
                    "Not on the phone: stem separation, OCR, speech recognition, VLM review. Shots, camera, light, cuts, colour and sound analysis all run."),
                color = Ash, fontSize = 12.sp, lineHeight = 18.sp, fontFamily = tx.body, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)
            )
            Spacer(Modifier.height(40.dp))
        }

        toDelete?.let { dir ->
            DeleteDialog(
                tx, prettyStamp(dir.name),
                onCancel = { toDelete = null },
                onDelete = {
                    toDelete = null
                    scope.launch {
                        withContext(Dispatchers.IO) { dir.deleteRecursively() }
                        if (result?.optString("out") == dir.absolutePath) { result = null; status = ""; logText = "" }
                        refreshHistory()
                    }
                }
            )
        }
    }
}

@Composable
private fun DeleteDialog(tx: Tx, what: String, onCancel: () -> Unit, onDelete: () -> Unit) {
    Dialog(onDismissRequest = onCancel) {
        Column(
            Modifier.fillMaxWidth().background(Ink).border(BorderStroke(1.dp, Blood)).padding(22.dp).rise(0),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("✕", color = Blood, fontFamily = Fonts.display, fontSize = 34.sp)
            Text(
                tx.t("রিপোর্ট মুছবেন?", "DELETE REPORT?"), color = Bone, textAlign = TextAlign.Center,
                fontFamily = if (tx.bn) tx.strong else Fonts.display, fontSize = 22.sp, letterSpacing = if (tx.bn) 0.sp else 2.sp
            )
            Text(what, color = Ash, fontFamily = Fonts.mono, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            Text(
                tx.t("ছবি, ক্লিপ আর রিপোর্ট সব মুছে যাবে, ফেরত আনা যাবে না।", "Frames, clips and the report go for good. This can't be undone."),
                color = Bone.copy(alpha = 0.75f), fontFamily = tx.body, fontSize = 13.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp, bottom = 18.dp)
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Act(tx, tx.t("না", "CANCEL"), false, true, Modifier.weight(1f), onCancel)
                Act(tx, tx.t("মুছুন", "DELETE"), true, true, Modifier.weight(1f), onDelete)
            }
        }
    }
}

// ===================================================================================
//  Pieces
// ===================================================================================

/** "GAT" with a red ghost behind it, neon flicker on open, then a slow drift. */
@Composable
private fun Title() {
    val flicker = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        flicker.animateTo(1f, keyframes {
            durationMillis = 1300
            0f at 0
            1f at 110
            0.15f at 190
            1f at 300
            0.35f at 380
            0.9f at 520
            0.5f at 600
            1f at 900
        })
    }
    val drift = rememberInfiniteTransition(label = "title")
    val dx by drift.animateFloat(2f, 6f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Reverse), label = "dx")
    val glow by drift.animateFloat(18f, 40f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "glow")

    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = flicker.value }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            Text("GAT", fontFamily = Fonts.display, fontSize = 112.sp, lineHeight = 112.sp,
                color = Blood.copy(alpha = 0.55f), modifier = Modifier.offset(x = dx.dp, y = 3.dp))
            Text(
                "GAT", fontFamily = Fonts.display, fontSize = 112.sp, lineHeight = 112.sp, color = Bone,
                style = TextStyle(shadow = Shadow(color = Blood, offset = Offset.Zero, blurRadius = glow))
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(22.dp).height(3.dp).background(Blood))
            Spacer(Modifier.width(10.dp))
            Text("VIDEO ANALYZER", fontFamily = Fonts.mono, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                color = Blood, letterSpacing = 6.sp)
            Spacer(Modifier.width(4.dp))
            Box(Modifier.width(22.dp).height(3.dp).background(Blood))
        }
    }
}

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
private fun Label(text: String, color: Color, family: FontFamily, size: TextUnit = 12.sp) =
    Text(text, color = color, fontFamily = family, fontSize = size, letterSpacing = if (family == Fonts.mono) 2.5.sp else 0.5.sp)

@Composable
private fun Toggle(text: String, active: Boolean, family: FontFamily, onClick: () -> Unit) {
    val line by animateDpAsState(if (active) 20.dp else 0.dp, spring(dampingRatio = 0.5f), label = "tg-line")
    val col by animateColorAsState(if (active) Bone else Ash, tween(250), label = "tg-col")
    Column(Modifier.press(onClick = onClick).padding(vertical = 6.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = col, fontFamily = family, fontSize = 14.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
        Box(Modifier.padding(top = 3.dp).width(line).height(2.dp).background(Blood))
    }
}

/** Music on/off with little equalizer bars that dance while it plays. */
@Composable
private fun MusicToggle(on: Boolean, onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "eq")
    val a by t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(1f, 0.25f, infiniteRepeatable(tween(560), RepeatMode.Reverse), label = "b")
    val c by t.animateFloat(0.45f, 0.95f, infiniteRepeatable(tween(350), RepeatMode.Reverse), label = "c")
    Row(
        Modifier.press(onClick = onClick).border(BorderStroke(1.dp, if (on) Blood else Hair)).padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        listOf(a, b, c).forEach { h ->
            Box(Modifier.padding(horizontal = 1.dp).width(3.dp).height((14 * (if (on) h else 0.2f)).dp).background(if (on) Blood else Ash))
        }
        Spacer(Modifier.width(6.dp))
        Text(if (on) "ON" else "OFF", color = if (on) Bone else Ash, fontFamily = Fonts.mono, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Step(num: String, title: String, tx: Tx, delayMs: Int, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 30.dp).rise(delayMs), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(num, color = Blood, fontFamily = Fonts.display, fontSize = 32.sp, lineHeight = 34.sp)
        Text(
            title, color = Bone, fontSize = if (tx.bn) 16.sp else 12.sp, fontFamily = if (tx.bn) tx.strong else Fonts.mono,
            fontWeight = FontWeight.Bold, letterSpacing = if (tx.bn) 0.sp else 3.5.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )
        content()
    }
}

@Composable
private fun Slab(tx: Tx, text: String, hint: String, enabled: Boolean, filled: Boolean, onClick: () -> Unit) {
    val edge by animateColorAsState(if (filled) Blood.copy(alpha = 0.85f) else Hair, tween(400), label = "slab")
    val plusTurn by animateFloatAsState(if (filled) 45f else 0f, spring(dampingRatio = 0.5f), label = "plus")
    Row(
        Modifier.fillMaxWidth().press(enabled, onClick).background(Panel)
            .border(BorderStroke(1.dp, edge)).padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(text, color = Bone, fontSize = 16.sp, maxLines = 2, fontFamily = if (filled) Fonts.sans else tx.strong,
                fontWeight = FontWeight.Medium)
            Text(hint, color = Ash, fontSize = 12.sp, fontFamily = tx.body)
        }
        Text("+", color = if (filled) Blood else Bone, fontSize = 28.sp, fontFamily = Fonts.mono,
            modifier = Modifier.graphicsLayer { rotationZ = plusTurn })
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, enabled: Boolean, family: FontFamily, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Bone else Panel, tween(250), label = "ch-bg")
    val fg by animateColorAsState(if (selected) Ink else Bone, tween(250), label = "ch-fg")
    Box(
        Modifier.press(enabled, onClick).background(bg)
            .border(BorderStroke(1.dp, if (selected) Bone else Hair))
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) { Text(text, color = fg, fontSize = 15.sp, fontFamily = family, fontWeight = FontWeight.SemiBold) }
}

/** The big red button: a light sweep and a nudging arrow while it waits for a tap. */
@Composable
private fun StartButton(tx: Tx, ready: Boolean, running: Boolean, onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "start")
    val sweep by t.animateFloat(-0.4f, 1.4f, infiniteRepeatable(tween(2300, easing = LinearEasing)), label = "sweep")
    val nudge by t.animateFloat(0f, 7f, infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "nudge")
    val bg by animateColorAsState(if (ready || running) Blood else Color(0x26EDE6DF), tween(350), label = "start-bg")
    Box(
        Modifier.fillMaxWidth().height(60.dp).press(ready, onClick).background(bg)
            .drawWithContent {
                drawContent()
                if (ready || running) {
                    val x = size.width * sweep
                    drawRect(
                        Brush.linearGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.28f), Color.Transparent),
                            start = Offset(x - 140f, 0f), end = Offset(x + 140f, size.height)
                        )
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (running) tx.t("চলছে…", "WORKING…") else tx.t("বিশ্লেষণ শুরু", "START ANALYSIS"),
                color = if (ready || running) Bone else Ash,
                fontFamily = if (tx.bn) tx.strong else Fonts.display,
                fontSize = if (tx.bn) 19.sp else 21.sp, letterSpacing = if (tx.bn) 0.sp else 2.sp
            )
            Spacer(Modifier.width(14.dp))
            Text("→", color = if (ready) Bone else Ash, fontSize = 24.sp, fontFamily = Fonts.mono,
                modifier = Modifier.offset(x = if (ready) nudge.dp else 0.dp))
        }
    }
}

@Composable
private fun ResultCard(
    tx: Tx, r: JSONObject, busy: Boolean, modifier: Modifier,
    onOpen: () -> Unit, onShare: () -> Unit, onDownload: () -> Unit
) {
    val ok = r.optBoolean("ok")
    Row(modifier.padding(top = 6.dp).fillMaxWidth().height(IntrinsicSize.Min).background(Panel).border(BorderStroke(1.dp, Hair))) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(if (ok) Blood else Ember))
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 14.dp, top = 16.dp, bottom = 16.dp)) {
            if (ok) {
                Label(tx.t("রায়", "VERDICT"), color = Ash, family = tx.label)
                Spacer(Modifier.height(4.dp))
                Text(r.optString("verdict"), color = Bone, fontFamily = Fonts.sans, fontWeight = FontWeight.SemiBold,
                    fontSize = 21.sp, lineHeight = 27.sp)
                Spacer(Modifier.height(12.dp))
                Row {
                    Stat(tx, tx.t("শট", "SHOTS"), r.optString("shots"))
                    Spacer(Modifier.width(30.dp))
                    Stat(tx, tx.t("আস্থা", "CONFIDENCE"), r.optString("confidence"))
                }
                if (r.optString("report").isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    ActionRow(tx, busy, onOpen = onOpen, onShare = onShare, onDownload = onDownload)
                }
            } else {
                Label(tx.t("সমস্যা", "ERROR"), color = Ember, family = tx.label)
                Text(r.optString("error"), color = Bone, fontSize = 13.sp, fontFamily = Fonts.sans)
                Text(r.optString("trace"), color = Ash, fontSize = 9.sp, fontFamily = Fonts.mono, lineHeight = 12.sp,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun Stat(tx: Tx, label: String, value: String) {
    Column {
        Label(label, color = Ash, family = tx.label, size = 11.sp)
        Text(value, color = Steel, fontFamily = Fonts.display, fontSize = 26.sp)
    }
}

@Composable
private fun ActionRow(tx: Tx, busy: Boolean, onOpen: (() -> Unit)?, onShare: () -> Unit, onDownload: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onOpen != null) Act(tx, tx.t("খুলুন", "OPEN"), true, !busy, Modifier.weight(1f), onOpen)
        Act(tx, tx.t("শেয়ার", "SHARE"), false, !busy, Modifier.weight(1f), onShare)
        Act(tx, tx.t("ডাউনলোড", "DOWNLOAD"), false, !busy, Modifier.weight(1f), onDownload)
    }
}

@Composable
private fun Act(tx: Tx, text: String, primary: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).press(enabled, onClick).background(if (primary) Blood else Color(0x14EDE6DF))
            .border(BorderStroke(1.dp, if (primary) Blood else Bone.copy(alpha = 0.45f))),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, color = if (enabled) Bone else Ash, textAlign = TextAlign.Center,
            fontFamily = if (tx.bn) tx.strong else Fonts.mono, fontWeight = FontWeight.Bold,
            fontSize = if (tx.bn) 14.sp else 12.sp, letterSpacing = if (tx.bn) 0.sp else 2.sp
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ReportView(tx: Tx, report: File, busy: Boolean, onClose: () -> Unit, onShare: () -> Unit, onDownload: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Ink).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", color = Bone, fontFamily = Fonts.mono, fontSize = 24.sp,
                modifier = Modifier.press(onClick = onClose).padding(end = 14.dp))
            Column(Modifier.weight(1f)) {
                Label(tx.t("রিপোর্ট", "REPORT"), color = Blood, family = tx.label, size = 11.sp)
                Text(prettyStamp(report.parentFile?.name ?: ""), color = Bone, fontSize = 15.sp, fontFamily = Fonts.sans,
                    fontWeight = FontWeight.Medium)
            }
        }
        Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
            ActionRow(tx, busy, onOpen = null, onShare = onShare, onDownload = onDownload)
        }
        Spacer(Modifier.height(8.dp))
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
