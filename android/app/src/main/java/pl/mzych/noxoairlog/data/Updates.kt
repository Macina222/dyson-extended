package pl.mzych.noxoairlog.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Newest GitHub Release. Release tags must be "v" + versionName (e.g. v1.1), see android/ROADMAP.md. */
data class LatestRelease(val version: String, val url: String)

private const val LATEST_RELEASE_API = "https://api.github.com/repos/Macina222/noxo-airlog/releases/latest"

suspend fun fetchLatestRelease(): LatestRelease = withContext(Dispatchers.IO) {
    val j = JSONObject(httpGet(LATEST_RELEASE_API))
    LatestRelease(j.getString("tag_name").removePrefix("v"), j.getString("html_url"))
}

/** True when [latest] ("1.10") is a higher dotted version than [current] ("1.9"); missing parts count as 0. */
fun isNewerVersion(latest: String, current: String): Boolean {
    val a = latest.split('.').map { it.toIntOrNull() ?: 0 }
    val b = current.split('.').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(a.size, b.size)) {
        val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
        if (d != 0) return d > 0
    }
    return false
}
