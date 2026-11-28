package com.sahatanas.reavideo

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/**
 * Looks for a newer Gat Video Analyzer build in the public GetMods-Releases repo.
 * That repo also holds GetMods Browser releases, so only tags starting with "gat-v" count.
 */
internal object Updater {
    private const val API = "https://api.github.com/repos/sahatanas43000-stack/GetMods-Releases/releases?per_page=40"

    data class Update(val version: String, val url: String)

    suspend fun check(ctx: Context): Update? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000; readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val installed = parse(ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "")
            val list = JSONArray(body)
            var best: Update? = null
            var bestV = installed
            for (i in 0 until list.length()) {
                val r = list.getJSONObject(i)
                if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
                val tag = r.optString("tag_name")
                if (!tag.startsWith("gat-v")) continue
                val v = parse(tag.removePrefix("gat-v"))
                if (compare(v, bestV) <= 0) continue
                val assets = r.optJSONArray("assets") ?: continue
                for (j in 0 until assets.length()) {
                    val a = assets.getJSONObject(j)
                    if (a.optString("name").endsWith(".apk")) {
                        best = Update(tag.removePrefix("gat-v"), a.optString("browser_download_url")); bestV = v; break
                    }
                }
            }
            best
        }.getOrNull()
    }

    fun open(ctx: Context, u: Update) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun parse(s: String): List<Int> = s.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }

    private fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }
}
