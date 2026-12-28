package com.callstrip

/** What the banner shows. */
data class CallerInfo(val name: String, val detail: String, val isSpam: Boolean) {

    /** Until the lookup finishes, Truecaller's title can be just the phone number. */
    val hasRealName: Boolean get() = name.any { it.isLetter() }

    /** A popup that is closing loses its fields one by one, so a warning is never replaced by a non-warning. */
    fun mayReplace(old: CallerInfo?): Boolean = this != old && !(old != null && old.isSpam && !isSpam)

    companion object {
        /** Truecaller shows its label ("Potential Fraud", "Education", ...) in one of these views. */
        val TAG_FIELDS = listOf("truecontext", "electedTags", "tagView")

        /** Tags also hold harmless labels such as "Education", so only these words turn the banner red. */
        private val WARNING = Regex("fraud|spam|scam", RegexOption.IGNORE_CASE)

        /** Builds the banner text from the visible popup fields, keyed by view id. Null if there is no name yet. */
        fun from(fields: Map<String, String>): CallerInfo? {
            fun field(id: String) = fields[id]?.replace(Regex("\\s+"), " ")?.trim().orEmpty()

            val name = field("title")
            if (name.isEmpty()) return null
            val spam = field("infoLineSpam")
            val tag = TAG_FIELDS.map(::field).firstOrNull { it.isNotEmpty() }.orEmpty()
            val detail = listOf(
                spam,
                tag,
                field("infoLineOne"),
                field("infoLineTwo"),
                field("infoLineAddress"),
                field("carrierAndNumber"),
            ).filter { it.isNotEmpty() && it != name }.distinct().take(2).joinToString(" · ")
            return CallerInfo(name, detail, spam.isNotEmpty() || WARNING.containsMatchIn(tag))
        }
    }
}

/** Decides when Truecaller's popup may be closed without losing a name that is still loading. */
object ClosePolicy {
    const val MAX_CLOSES = 2
    private const val SETTLED_MS = 150L // Just enough for a fraud label drawn right after the name.
    private const val GIVE_UP_MS = 8_000L

    fun shouldClose(info: CallerInfo, sinceFirstSeen: Long, sinceLastChange: Long, closes: Int): Boolean = when {
        closes >= MAX_CLOSES -> false
        info.hasRealName -> sinceLastChange >= SETTLED_MS
        else -> sinceFirstSeen >= GIVE_UP_MS
    }
}
