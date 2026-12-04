package pl.mzych.noxoairlog.data

/** The collector API's port (PORT in collector/api.py). */
const val DEFAULT_COLLECTOR_PORT = 8000

/**
 * Trimmed, no trailing slashes, `http://` added when no scheme was typed and `:8000` when no port;
 * blank stays blank.
 */
fun normalizeCollectorUrl(input: String): String {
    val s = input.trim().trimEnd('/')
    if (s.isEmpty()) return ""
    val scheme = Regex("^(https?)://", RegexOption.IGNORE_CASE).find(s)
    val prefix = scheme?.groupValues?.get(1)?.lowercase() ?: "http"
    val hostPart = if (scheme == null) s else s.substring(scheme.value.length)
    val withPort = if (hostPart.contains(':')) hostPart else "$hostPart:$DEFAULT_COLLECTOR_PORT"
    return "$prefix://$withPort"
}
