package app.gedachtgemacht.riegel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlocklistTest {

    private val list = Blocklist(setOf("tiktok.com", "ig.me"))

    @Test fun blocksDomainAndSubdomains() {
        assertTrue(list.isBlocked("tiktok.com"))
        assertTrue(list.isBlocked("www.tiktok.com"))
        assertTrue(list.isBlocked("a.b.c.tiktok.com"))
    }

    @Test fun ignoresCaseAndTrailingDot() {
        assertTrue(list.isBlocked("WWW.TikTok.com."))
    }

    @Test fun doesNotBlockLookalikes() {
        assertFalse(list.isBlocked("nottiktok.com"))
        assertFalse(list.isBlocked("tiktok.com.example.org"))
        assertFalse(list.isBlocked("com"))
    }

    @Test fun emptyListBlocksNothing() {
        assertFalse(Blocklist(emptySet()).isBlocked("tiktok.com"))
    }

    @Test fun loopholesAreAlwaysBlockedOnceMerged() {
        val merged = Blocklist(emptySet<String>() + Blocklist.LOOPHOLES)
        assertTrue(merged.isBlocked("dns.google"))
        assertTrue(merged.isBlocked("use-application-dns.net"))
    }
}

class NormalizeDomainTest {

    private fun n(s: String) = Store.normalizeDomain(s)

    @Test fun stripsSchemePathWwwAndCase() {
        assertEquals("tiktok.com", n("https://www.TikTok.com/@xyz?x=1#a"))
    }

    @Test fun stripsPortUserinfoAndWildcard() {
        assertEquals("example.org", n("http://user:pw@example.org:8080/x"))
        assertEquals("example.org", n("*.example.org"))
    }

    @Test fun keepsOtherSubdomains() {
        assertEquals("m.youtube.com", n("m.youtube.com"))
    }

    @Test fun convertsIdn() {
        assertEquals("xn--bcher-kva.de", n("bücher.de"))
    }

    @Test fun rejectsGarbage() {
        assertNull(n(""))
        assertNull(n("   "))
        assertNull(n("localhost"))
        assertNull(n("a..b.com"))
        assertNull(n("exa mple.com"))
        assertNull(n("under_score.com"))
    }

    @Test fun validatesPackages() {
        assertTrue(Store.isValidPackage("com.instagram.android"))
        assertFalse(Store.isValidPackage("instagram"))
        assertFalse(Store.isValidPackage("com..x"))
        assertFalse(Store.isValidPackage("1com.x"))
    }
}
