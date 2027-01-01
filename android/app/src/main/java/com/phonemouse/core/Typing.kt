package com.phonemouse.core

import java.text.BreakIterator

/** What to send so that the Mac's text goes from [old] to [new]. Autocorrect can rewrite a whole word, so this isn't always one letter. */
fun typingChange(old: String, new: String): Command.Type? {
    if (old == new) return null
    var n = 0
    while (n < old.length && n < new.length && old[n] == new[n]) n++
    while (n > 0 && (splits(old, n) || splits(new, n))) n--
    return Command.Type(deletes(old.substring(n)), new.substring(n))
}

private fun splits(s: String, at: Int): Boolean = at < s.length && at > 0 && !BreakIterator.getCharacterInstance().run { setText(s); isBoundary(at) }

/** One press of delete removes a whole emoji, but one sign at a time in scripts such as Devanagari. */
private fun deletes(s: String): Int {
    val it = BreakIterator.getCharacterInstance(); it.setText(s)
    var count = 0; var from = it.first(); var to = it.next()
    while (to != BreakIterator.DONE) {
        val part = s.substring(from, to)
        count += if (part.any { c -> c.isSurrogate() || c == '\uFE0F' }) 1 else part.codePointCount(0, part.length)
        from = to; to = it.next()
    }
    return count
}
