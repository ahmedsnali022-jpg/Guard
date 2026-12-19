package com.ahmed.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SafeSearchTest {

    @Test
    fun youtubeHostsFromGooglesList() {
        for (h in listOf("www.youtube.com", "m.youtube.com", "www.youtube-nocookie.com",
            "youtube.googleapis.com", "youtubei.googleapis.com")) {
            assertEquals("restrict.youtube.com", SafeSearch.target(h))
        }
    }

    @Test
    fun hostsGoogleWarnsAgainstAreLeftAlone() {
        for (h in listOf("youtu.be", "youtube.com", "s.ytimg.com", "googleapis.com")) {
            assertNull(SafeSearch.target(h))
        }
    }

    @Test
    fun googleCountryVariants() {
        for (h in listOf("google.com", "www.google.com", "google.com.eg", "google.co.uk", "google.de")) {
            assertEquals("forcesafesearch.google.com", SafeSearch.target(h))
        }
        assertNull(SafeSearch.target("googleusercontent.com"))
        assertNull(SafeSearch.target("notgoogle.com"))
    }

    @Test
    fun bingAndDuckDuckGo() {
        assertEquals("strict.bing.com", SafeSearch.target("www.bing.com"))
        assertEquals("safe.duckduckgo.com", SafeSearch.target("duckduckgo.com"))
        assertEquals("safe.duckduckgo.com", SafeSearch.target("www.duckduckgo.com"))
        assertNull(SafeSearch.target("images.bing.com"))
    }
}
