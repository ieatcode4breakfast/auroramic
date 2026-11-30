package com.auroramic.android

/** Port of config._clean_env_value plus the single-line rule from save_groq_api_key. */
object ApiKeyRules {

    sealed interface Result {
        data class Valid(val key: String) : Result
        data object Empty : Result
        data object Multiline : Result
    }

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
        return Result.Valid(cleaned)
    }
}
