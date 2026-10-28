package app.gedachtgemacht.riegel

/** Fertige Sperrpakete: App-IDs plus die Domains, über die der Dienst im Browser läuft. */
data class Preset(val name: String, val packages: List<String>, val domains: List<String>)

object Presets {
    val all = listOf(
        Preset(
            "TikTok",
            listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go"),
            listOf(
                "tiktok.com", "tiktokv.com", "tiktokcdn.com", "tiktokcdn-us.com",
                "ttwstatic.com", "byteoversea.com", "ibytedtos.com", "musical.ly"
            )
        ),
        Preset(
            "Instagram",
            listOf("com.instagram.android", "com.instagram.lite"),
            listOf("instagram.com", "cdninstagram.com", "ig.me")
        ),
        Preset(
            "Snapchat",
            listOf("com.snapchat.android"),
            listOf("snapchat.com", "snap.com", "sc-cdn.net", "sc-static.net", "snapkit.com")
        ),
        Preset(
            "YouTube",
            listOf("com.google.android.youtube"),
            listOf(
                "youtube.com", "youtu.be", "ytimg.com", "googlevideo.com",
                "youtube-nocookie.com", "youtubei.googleapis.com", "youtube.googleapis.com"
            )
        ),
        Preset(
            "Facebook",
            listOf("com.facebook.katana", "com.facebook.lite"),
            listOf("facebook.com", "fb.com", "fbcdn.net", "facebook.net", "fb.me")
        ),
        Preset(
            "X",
            listOf("com.twitter.android"),
            listOf("x.com", "twitter.com", "twimg.com", "t.co")
        ),
        Preset(
            "Reddit",
            listOf("com.reddit.frontpage"),
            listOf("reddit.com", "redd.it", "redditmedia.com", "redditstatic.com")
        ),
        Preset(
            "Roblox",
            listOf("com.roblox.client"),
            listOf("roblox.com", "rbxcdn.com")
        ),
        // Browser mit eingebautem Proxy oder Tor laufen am DNS-Filter vorbei.
        Preset(
            "Umgehungs-Browser",
            listOf(
                "com.opera.browser", "com.opera.mini.native", "com.opera.gx",
                "org.torproject.torbrowser", "org.torproject.android"
            ),
            listOf("torproject.org")
        ),
    )
}
