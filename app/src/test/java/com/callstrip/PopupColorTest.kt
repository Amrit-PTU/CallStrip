package com.callstrip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PopupColorTest {
    private val red = 0xFFEB1F0C.toInt()
    private val white = 0xFFFFFFFF.toInt()

    @Test fun picksTheBackgroundNotTheText() =
        assertEquals(red, PopupColor.dominant(intArrayOf(red, white, red, white, red, 0xFF581108.toInt())))

    @Test fun noPixelsMeansNoColour() = assertNull(PopupColor.dominant(IntArray(0)))

    @Test fun textStaysReadable() {
        assertEquals(white, PopupColor.textOn(red))
        assertEquals(white, PopupColor.textOn(0xFF0B6CFF.toInt()))
        assertEquals(0xFF111827.toInt(), PopupColor.textOn(0xFFF5D26B.toInt()))
    }
}
