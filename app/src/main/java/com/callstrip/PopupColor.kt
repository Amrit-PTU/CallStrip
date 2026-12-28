package com.callstrip

/** Colour maths on plain ARGB ints, so it can be unit tested. */
object PopupColor {
    /** The most common colour, treating near-identical shades as one. Null if there are no pixels. */
    fun dominant(pixels: IntArray): Int? =
        pixels.toList().groupBy { it and 0xF0F0F0 }.values.maxByOrNull { it.size }
            ?.let { group -> group.groupingBy { it }.eachCount().maxByOrNull { it.value }!!.key or OPAQUE }

    /** White or near-black, whichever is easier to read on [background]. */
    fun textOn(background: Int): Int {
        val red = background shr 16 and 0xFF
        val green = background shr 8 and 0xFF
        val blue = background and 0xFF
        return if (red * 299 + green * 587 + blue * 114 > 165_000) 0xFF111827.toInt() else 0xFFFFFFFF.toInt()
    }

    private const val OPAQUE = 0xFF shl 24
}
