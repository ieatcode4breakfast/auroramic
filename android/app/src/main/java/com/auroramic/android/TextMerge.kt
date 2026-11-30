package com.auroramic.android

/**
 * Text + selection + transcript -> new text + cursor.
 *
 * Replaces the current selection, inserts at the caret, or appends when the field
 * reports no selection. Boundaries are snapped so a UTF-16 surrogate pair is never
 * split. [mergeDictation] adds the spaces a smart keyboard would around dictated
 * speech; [merge] inserts text verbatim (e.g. a newline).
 */
object TextMerge {

    private const val OPENERS = "([{<\u00AB\u201C\u2018"
    private const val CLOSING_START = ".,!?;:\u2026)]}>\u00BB\u201D\u2019%"
    private const val CLOSING_AFTER_QUOTE = ".,!?;:\u2026)]}"

    data class Result(val text: String, val cursor: Int, val inserted: String)

    fun merge(
        current: CharSequence?,
        selectionStart: Int,
        selectionEnd: Int,
        insert: String,
        showingHint: Boolean,
    ): Result {
        val (base, start, end) = resolveBounds(current, selectionStart, selectionEnd, showingHint)
        val inserted = normalizeNewlines(insert)
        val text = base.substring(0, start) + inserted + base.substring(end)
        return Result(text, start + inserted.length, inserted)
    }

    fun mergeDictation(
        current: CharSequence?,
        selectionStart: Int,
        selectionEnd: Int,
        spoken: String,
        showingHint: Boolean,
        suppressTrailingSpace: Boolean = false,
    ): Result {
        val (base, start, end) = resolveBounds(current, selectionStart, selectionEnd, showingHint)
        val before = base.substring(0, start)
        val after = base.substring(end)
        val inserted = formatDictation(before, spoken, after, suppressTrailingSpace)
        val text = before + inserted + after
        return Result(text, start + inserted.length, inserted)
    }

    /**
     * Formats dictated text with leading/trailing spaces like a smart keyboard:
     * - Leading space when text before the caret ends in a word or closing punctuation,
     *   never at the start, after whitespace or an opener/opening quote, or before
     *   dictated text starting with closing punctuation.
     * - Trailing space so typing or dictating again continues cleanly, unless text
     *   after the caret already starts with whitespace, closing punctuation, or a
     *   closing quote — or [suppressTrailingSpace] is set at the end of the field.
     */
    fun formatDictation(
        before: String,
        spoken: String,
        after: String,
        suppressTrailingSpace: Boolean = false,
    ): String {
        val words = normalizeNewlines(spoken).trim()
        if (words.isEmpty()) return ""
        val lead = if (
            before.isNotEmpty() &&
            !before.last().isWhitespace() &&
            !opensSomething(before) &&
            words.first() !in CLOSING_START
        ) {
            " "
        } else {
            ""
        }
        val noTail = (suppressTrailingSpace && after.isEmpty()) ||
            (
                after.isNotEmpty() &&
                    (after.first().isWhitespace() || after.first() in CLOSING_START || closesQuote(after))
                )
        val tail = if (noTail) "" else " "
        return lead + words + tail
    }

    private fun opensSomething(before: String): Boolean {
        val last = before.last()
        if (last in OPENERS) return true
        if (last == '"' || last == '\'') {
            val prev = if (before.length >= 2) before[before.length - 2] else null
            return prev == null || prev.isWhitespace() || prev in OPENERS
        }
        return false
    }

    private fun closesQuote(after: String): Boolean {
        val first = after.first()
        if (first != '"' && first != '\'') return false
        if (after.length == 1) return true
        val next = after[1]
        return next.isWhitespace() || next in CLOSING_AFTER_QUOTE
    }

    private fun normalizeNewlines(value: String): String =
        value.replace("\r\n", "\n").replace('\r', '\n')

    private data class Bounds(val base: String, val start: Int, val end: Int)

    private fun resolveBounds(
        current: CharSequence?,
        selectionStart: Int,
        selectionEnd: Int,
        showingHint: Boolean,
    ): Bounds {
        // A hinted text view reports its placeholder as text; treat it as empty.
        val base = if (showingHint) "" else current?.toString().orEmpty()
        val length = base.length

        var start: Int
        var end: Int
        if (selectionStart < 0 || selectionEnd < 0) {
            start = length
            end = length
        } else {
            start = selectionStart.coerceIn(0, length)
            end = selectionEnd.coerceIn(0, length)
            if (start > end) {
                val swap = start
                start = end
                end = swap
            }
            val collapsed = start == end
            start = snapBoundary(base, start, forward = collapsed)
            end = snapBoundary(base, end, forward = true)
            if (start > end) start = end
        }
        return Bounds(base, start, end)
    }

    private fun snapBoundary(text: String, position: Int, forward: Boolean): Int {
        var p = position
        if (p in 1 until text.length) {
            val here = text[p]
            val before = text[p - 1]
            if (Character.isLowSurrogate(here) && Character.isHighSurrogate(before)) {
                p += if (forward) 1 else -1
            }
        }
        return p
    }
}
