package com.wtube.app

import com.wtube.app.data.Video
import com.wtube.app.ui.ago
import com.wtube.app.ui.facts
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L

    @Test
    fun saysHowLongAgoInSpanish() {
        assertEquals("hace un momento", ago(now - 20_000, now))
        assertEquals("hace 5 min", ago(now - 5 * 60_000, now))
        assertEquals("hace 3 h", ago(now - 3 * 3_600_000, now))
        assertEquals("hace 1 día", ago(now - day, now))
        assertEquals("hace 3 semanas", ago(now - 21 * day, now))
        assertEquals("hace 1 mes", ago(now - 28 * day, now))
        assertEquals("hace 11 meses", ago(now - 340 * day, now))
        assertEquals("hace 1 año", ago(now - 366 * day, now))
        assertEquals("hace 9 años", ago(now - 3_288 * day, now))
    }

    @Test
    fun keepsYouTubesTextWhenThereIsNoDate() {
        assertEquals("hace poco", Video("a", "A", uploaded = "hace poco").facts())
    }
}
