package app.taptranslate

object ThaiText {
    /**
     * True for two or more Thai letters or vowels. One alone is an icon or initial, not a word.
     * Leaves out ฿ (U+0E3F) so that a bare price isn't treated as Thai.
     */
    fun isIn(text: CharSequence?): Boolean =
        text != null && text.count { it in '\u0E01'..'\u0E3A' || it in '\u0E40'..'\u0E5B' } >= 2
}
