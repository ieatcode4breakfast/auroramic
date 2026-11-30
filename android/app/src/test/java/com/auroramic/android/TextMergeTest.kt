package com.auroramic.android

import org.junit.Assert.assertEquals
import org.junit.Test

class TextMergeTest {

    @Test
    fun `inserts at the cursor`() {
        val result = TextMerge.merge("hello", 5, 5, " world", showingHint = false)
        assertEquals("hello world", result.text)
        assertEquals(11, result.cursor)
    }

    @Test
    fun `inserts in the middle of existing text`() {
        val result = TextMerge.merge("helloworld", 5, 5, " ", showingHint = false)
        assertEquals("hello world", result.text)
        assertEquals(6, result.cursor)
    }

    @Test
    fun `replaces the current selection`() {
        val result = TextMerge.merge("hello world", 6, 11, "there", showingHint = false)
        assertEquals("hello there", result.text)
        assertEquals(11, result.cursor)
    }

    @Test
    fun `appends when the selection is unknown`() {
        val result = TextMerge.merge("abc", -1, -1, "X", showingHint = false)
        assertEquals("abcX", result.text)
        assertEquals(4, result.cursor)
    }

    @Test
    fun `hint text is treated as empty`() {
        val result = TextMerge.merge("Search", 0, 0, "q", showingHint = true)
        assertEquals("q", result.text)
        assertEquals(1, result.cursor)
    }

    @Test
    fun `crlf is normalised to lf`() {
        val result = TextMerge.merge("", 0, 0, "one\r\ntwo\rthree", showingHint = false)
        assertEquals("one\ntwo\nthree", result.text)
    }

    @Test
    fun `cursor inside an emoji pair is snapped forward`() {
        val emoji = "a\uD83D\uDE00b" // a, high, low, b
        val result = TextMerge.merge(emoji, 2, 2, "X", showingHint = false)
        assertEquals("a\uD83D\uDE00Xb", result.text)
        assertEquals(4, result.cursor)
    }

    @Test
    fun `selection boundaries never split a surrogate pair`() {
        val emoji = "a\uD83D\uDE00b"
        // Selection ends on the low surrogate: it is expanded to keep the emoji whole.
        val result = TextMerge.merge(emoji, 1, 2, "X", showingHint = false)
        assertEquals("aXb", result.text)
        assertEquals(2, result.cursor)
    }

    @Test
    fun `out of range selection is clamped`() {
        val result = TextMerge.merge("abc", 99, 99, "d", showingHint = false)
        assertEquals("abcd", result.text)
        assertEquals(4, result.cursor)
    }

    @Test
    fun `dictation spacing matches smart keyboard rules`() {
        val cases = listOf(
            Triple("", "hello there", "") to "hello there ",
            Triple("Hello", "how are you", "") to " how are you ",
            Triple("Hello ", "how are you", "") to "how are you ",
            Triple("Hello\n", "next line", "") to "next line ",
            Triple("We ate,", "and then left", "") to " and then left ",
            Triple("Done.", "Next thing", "") to " Next thing ",
            Triple("Hello", ", world", "") to ", world ",
            Triple("Hello", "?", "") to "? ",
            Triple("(", "aside", ")") to "aside",
            Triple("say \"", "hi", "\"") to "hi",
            Triple("he said.\"", "Then", "") to " Then ",
            Triple("one", "two", " three") to " two",
            Triple("I said", "hello", "\"quoted\"") to " hello ",
            Triple("one", "two", "three") to " two ",
            Triple("one ", "two", ".") to "two",
            Triple("", "  padded  ", "") to "padded ",
            Triple("x", "   ", "") to "",
        )
        for ((input, expected) in cases) {
            val (before, spoken, after) = input
            assertEquals(
                "before='$before' spoken='$spoken' after='$after'",
                expected,
                TextMerge.formatDictation(before, spoken, after),
            )
        }
    }

    @Test
    fun `dictation merge places cursor after trailing space`() {
        val result = TextMerge.mergeDictation("Hello", 5, 5, "world", showingHint = false)
        assertEquals("Hello world ", result.text)
        assertEquals(" world ", result.inserted)
        assertEquals(12, result.cursor)
    }

    @Test
    fun `suppress trailing space skips space at end of field`() {
        val result = TextMerge.mergeDictation(
            "Hello",
            5,
            5,
            "world",
            showingHint = false,
            suppressTrailingSpace = true,
        )
        assertEquals("Hello world", result.text)
        assertEquals(" world", result.inserted)
        assertEquals(11, result.cursor)
    }

    @Test
    fun `suppress trailing space still separates words mid-sentence`() {
        val result = TextMerge.mergeDictation(
            "onethree",
            3,
            3,
            "two",
            showingHint = false,
            suppressTrailingSpace = true,
        )
        assertEquals("one two three", result.text)
        assertEquals(" two ", result.inserted)
        assertEquals(8, result.cursor)
    }

    @Test
    fun `dictation into hinted field treats hint as empty`() {
        val result = TextMerge.mergeDictation("Message", 0, 0, "hi", showingHint = true)
        assertEquals("hi ", result.text)
        assertEquals("hi ", result.inserted)
        assertEquals(3, result.cursor)
    }

    @Test
    fun `dictation replaces selection with smart spacing`() {
        val result = TextMerge.mergeDictation("hello world!", 6, 11, "there", showingHint = false)
        assertEquals("hello there!", result.text)
        assertEquals("there", result.inserted)
        assertEquals(11, result.cursor)
    }
}
