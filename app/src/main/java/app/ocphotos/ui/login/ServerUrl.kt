package app.ocphotos.ui.login

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val schemeRegex = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

/**
 * Turns what the user typed into a server origin Retrofit accepts: trimmed, `https://`
 * added when no scheme is given, no trailing slash. Returns null when the result is
 * still not an http(s) URL with a host.
 */
fun normalizeServerUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val withScheme = if (schemeRegex.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
    val normalized = withScheme.trimEnd('/')
    val url = normalized.toHttpUrlOrNull() ?: return null
    if (url.host.isBlank()) return null
    return normalized
}
