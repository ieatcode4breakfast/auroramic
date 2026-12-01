package com.auroramic.android

/** Port of config._clean_env_value plus the single-line rule from save_groq_api_key. */
object ApiKeyRules {

    sealed interface Result {
        data class Valid(val key: String) : Result
        data object Empty : Result
        data object Multiline : Result
        data object InvalidChars : Result
    }

    fun isPrintableAsciiNoSpace(key: String): Boolean =
        key.isNotEmpty() && key.all { it.code in 0x21..0x7E }

    fun clean(raw: String): String {
        val trimmed = raw.trim()
        if (
            trimmed.length >= 2 &&
            trimmed.first() == trimmed.last() &&
            (trimmed.first() == '"' || trimmed.first() == '\'')
        ) {
            return trimmed.substring(1, trimmed.length - 1).trim()
        }
        return trimmed
    }

    fun validate(raw: String): Result {
        if (raw.contains('\n') || raw.contains('\r')) return Result.Multiline
        val cleaned = clean(raw)
        if (cleaned.isEmpty()) return Result.Empty
        if (!isPrintableAsciiNoSpace(cleaned)) return Result.InvalidChars
        return Result.Valid(cleaned)
    }
}
