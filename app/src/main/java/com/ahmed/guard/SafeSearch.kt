package com.ahmed.guard

/**
 * Search engines that publish a way to force their safe results, answered at the DNS
 * level so every app on the phone gets them, not only a browser with the setting on.
 *
 * The host lists are the engines' own:
 * - YouTube (Google Workspace admin help, "Control YouTube content"): exactly these five
 *   hosts, CNAMEd to restrict.youtube.com for strict mode. That page also warns not to
 *   touch youtu.be, youtube.com, s.ytimg.com or googleapis.com, so they are not here.
 * - Google search: forcesafesearch.google.com, including the country variants.
 * - Bing: strict.bing.com.
 * - DuckDuckGo: safe.duckduckgo.com.
 */
object SafeSearch {

    private const val YOUTUBE = "restrict.youtube.com"
    private const val GOOGLE = "forcesafesearch.google.com"
    private const val BING = "strict.bing.com"
    private const val DUCK = "safe.duckduckgo.com"

    private val EXACT: Map<String, String> = mapOf(
        "www.youtube.com" to YOUTUBE,
        "m.youtube.com" to YOUTUBE,
        "www.youtube-nocookie.com" to YOUTUBE,
        "youtube.googleapis.com" to YOUTUBE,
        "youtubei.googleapis.com" to YOUTUBE,
        "www.bing.com" to BING,
        "bing.com" to BING,
        "duckduckgo.com" to DUCK,
        "www.duckduckgo.com" to DUCK,
        "www.google.com" to GOOGLE,
        "google.com" to GOOGLE,
    )

    /** google.de, google.co.uk, google.com.eg, google.com: every country variant. */
    private val GOOGLE_COUNTRY = Regex("^(www\\.)?google\\.(com|[a-z]{2,3}|com?\\.[a-z]{2}|co\\.[a-z]{2})$")

    /** The safe host for this name, or null when the engine has no documented mode. */
    fun target(host: String): String? {
        val h = host.lowercase().trimEnd('.')
        if (h.isEmpty()) return null
        EXACT[h]?.let { return it }
        if (GOOGLE_COUNTRY.matches(h)) return GOOGLE
        return null
    }
}
