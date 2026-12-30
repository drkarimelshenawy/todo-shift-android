package com.exmore.app.appcore

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class DownloadDisplayTest {
    @Test fun exactDecimalUnitsInArabicAndEnglish() {
        val previous = Locale.getDefault()
        try {
            for (locale in listOf(Locale.US,Locale("ar","EG"))) {
                Locale.setDefault(locale)
                assertEquals("0 KB",DownloadDisplay.size(0))
                assertEquals("1.00 KB",DownloadDisplay.size(1000))
                assertEquals("999.00 KB",DownloadDisplay.size(999000))
                assertEquals("1.00 MB",DownloadDisplay.size(1000000))
                assertEquals("23.76 MB",DownloadDisplay.size(23757872))
                assertEquals("256.00 KB/s",DownloadDisplay.speed(256000))
                assertEquals("2.50 MB/s",DownloadDisplay.speed(2500000))
                assertEquals("0 KB/s",DownloadDisplay.speed(0))
                assertEquals("<0.01 KB/s",DownloadDisplay.speed(1))
            }
        } finally { Locale.setDefault(previous) }
    }
    @Test fun excludesRetainedBytesAndMeasuresMonotonicWindow() {
        val start=DownloadRate().observe(5_000_000,0,5_000_000,10000)
        assertNull(start.reading(10000,5_000_000,10_000_000).bytesPerSecond)
        val first = start.observe(5_250_000,1000,5_000_000,11000)
        assertEquals(250000L,first.reading(11000,5_250_000,10_000_000).bytesPerSecond)
        assertEquals(19L,first.reading(11000,5_250_000,10_000_000).remainingSeconds)
        val next = first.observe(7_250_000,2000,5_000_000,12000)
        assertEquals(2000000L,next.reading(12000,7_250_000,10_000_000).bytesPerSecond)
        assertEquals(2L,next.reading(12000,7_250_000,10_000_000).remainingSeconds)
    }
    @Test fun staleRateDropsToZeroEvenWithoutNetworkCallback() {
        val first=DownloadRate().observe(0,0,0,100)
            .observe(1000000,1000,0,1100)
        assertEquals(1000000L,first.reading(4099,1000000,2000000).bytesPerSecond)
        assertEquals(0L,first.reading(4100,1000000,2000000).bytesPerSecond)
        assertNull(first.reading(4100,1000000,2000000).remainingSeconds)
        val recovery=first.observe(1500000,5000,0,5100)
        assertEquals(125000L,recovery.reading(5100,1500000,2000000).bytesPerSecond)
    }
    @Test fun retryAndRestartResetHistory() {
        val first=DownloadRate().observe(0,0,0,100)
            .observe(1000000,1000,0,1100)
        val retry=first.observe(1000000,0,1000000,9000)
        assertNull(retry.reading(9000,1000000,2000000).bytesPerSecond)
        val resumed=retry.observe(1100000,1000,1000000,10000)
        assertEquals(100000L,resumed.reading(10000,1100000,2000000).bytesPerSecond)
        val restarted=resumed.observe(1000,2000,0,11000)
        assertNull(restarted.reading(11000,1000,2000000).bytesPerSecond)
    }
    @Test fun freshOrCompleteNeverAdvertisesOldRateOrEta() {
        val first=DownloadRate().observe(0,0,0,100)
            .observe(1000000,1000,0,1100)
        assertNull(first.reading(1100,1000000,1000000).bytesPerSecond)
        assertNull(first.reading(1100,1000000,1000000).remainingSeconds)
        assertNull(DownloadRate().reading(99999,1000000,2000000).bytesPerSecond)
    }
}
