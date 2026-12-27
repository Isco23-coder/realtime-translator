package app.taptranslate

object ThaiText {
    /** Thai letters and vowels. Leaves out ฿ (U+0E3F) so that a bare price isn't treated as Thai. */
    fun isIn(text: CharSequence?): Boolean =
        text != null && text.any { it in '\u0E01'..'\u0E3A' || it in '\u0E40'..'\u0E5B' }
}
