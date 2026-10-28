package app.gedachtgemacht.riegel

/** Eine gesperrte Domain sperrt immer auch alle Subdomains. */
class Blocklist(private val domains: Set<String>) {

    fun isBlocked(name: String): Boolean {
        if (domains.isEmpty()) return false
        var n = name.trimEnd('.').lowercase()
        while (n.isNotEmpty()) {
            if (n in domains) return true
            val dot = n.indexOf('.')
            if (dot < 0) return false
            n = n.substring(dot + 1)
        }
        return false
    }

    companion object {
        /**
         * Immer gesperrt: bekannte DNS-over-HTTPS-Anbieter, über die Browser und Apps
         * am Filter vorbei auflösen könnten. Dazu die Canary-Domain, mit der Firefox
         * sein automatisches DNS-over-HTTPS abschaltet.
         */
        val LOOPHOLES: Set<String> = setOf(
            "use-application-dns.net",
            "dns.google", "dns.google.com", "8888.google",
            "cloudflare-dns.com", "one.one.one.one",
            "quad9.net",
            "doh.opendns.com", "doh.familyshield.opendns.com",
            "dns.nextdns.io",
            "dns.adguard.com", "dns-family.adguard.com", "dns-unfiltered.adguard.com",
            "dns.adguard-dns.com", "family.adguard-dns.com", "unfiltered.adguard-dns.com",
            "doh.cleanbrowsing.org",
            "dns.mullvad.net", "doh.mullvad.net",
            "doh.dns.sb",
            "dns.controld.com", "freedns.controld.com",
        )
    }
}
