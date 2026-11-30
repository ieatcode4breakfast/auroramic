package com.auroramic.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiKeyRulesTest {

    @Test
    fun `plain key is accepted`() {
        val result = ApiKeyRules.validate("gsk_abc123")
        assertTrue(result is ApiKeyRules.Result.Valid)
        assertEquals("gsk_abc123", (result as ApiKeyRules.Result.Valid).key)
    }

    @Test
    fun `surrounding whitespace and matching quotes are stripped`() {
        assertEquals("gsk_abc", ApiKeyRules.clean("  \"gsk_abc\"  "))
        assertEquals("gsk_abc", ApiKeyRules.clean("'gsk_abc'"))
        assertEquals("gsk_abc", ApiKeyRules.clean("\" gsk_abc \""))
    }

    @Test
    fun `mismatched quotes are preserved`() {
        assertEquals("\"gsk_abc'", ApiKeyRules.clean("\"gsk_abc'"))
    }

    @Test
    fun `newlines are rejected`() {
        assertTrue(ApiKeyRules.validate("gsk_abc\ndef") is ApiKeyRules.Result.Multiline)
        assertTrue(ApiKeyRules.validate("gsk_abc\r") is ApiKeyRules.Result.Multiline)
    }

    @Test
    fun `blank input is rejected`() {
        assertTrue(ApiKeyRules.validate("") is ApiKeyRules.Result.Empty)
        assertTrue(ApiKeyRules.validate("   ") is ApiKeyRules.Result.Empty)
        assertTrue(ApiKeyRules.validate("\"\"") is ApiKeyRules.Result.Empty)
    }

    @Test
    fun `quoted value survives validation`() {
        val result = ApiKeyRules.validate(" \"gsk_xyz\" ")
        assertEquals("gsk_xyz", (result as ApiKeyRules.Result.Valid).key)
    }
}
