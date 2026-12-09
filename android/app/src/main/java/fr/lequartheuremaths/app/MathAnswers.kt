package fr.lequartheuremaths.app

import java.text.Normalizer
import java.util.Locale

internal fun plainNumber(input: String): Double? {
    val clean = input.replace(Regex("[\\s\\u00A0\\u202F()%€]"), "")
        .replace(Regex("°C?$"), "").replace("−", "-").replace("–", "-").replace(",", ".")
    return clean.takeIf { it.matches(Regex("[+-]?[0-9]+(\\.[0-9]+)?")) }?.toDoubleOrNull()
}
internal fun fractionParts(input: String): Pair<Long, Long>? {
    val parts = input.replace("−", "-").trim().split("/").map(String::trim)
    if (parts.size != 2 || parts.any { !it.matches(Regex("[+-]?[0-9]{1,10}")) }) return null
    val n = parts[0].toLongOrNull() ?: return null
    val d = parts[1].toLongOrNull() ?: return null
    if (kotlin.math.abs(n) > 1_000_000_000L || kotlin.math.abs(d) > 1_000_000_000L || d == 0L) return null
    return n to d
}
internal fun fractionAnswer(raw: String): String? {
    val parts = raw.split(":")
    if (parts.size != 2 || !parts[0].trim().equals("f", true) || fractionParts(parts[1]) == null) return null
    return parts[1].trim()
}
internal fun completionEqual(actual: String, expected: String, fraction: Boolean = false): Boolean {
    if (fraction) {
        val (n, d) = fractionParts(actual) ?: return false
        val (en, ed) = fractionParts(expected) ?: return false
        return kotlin.math.abs(n) == kotlin.math.abs(en) && n * ed == en * d
    }
    val expectedNumber = plainNumber(expected)
    if (expectedNumber != null) return plainNumber(actual)?.let { kotlin.math.abs(it - expectedNumber) <= 1e-9 } ?: false
    fun normalized(x: String) = Normalizer.normalize(x.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    return normalized(actual) == normalized(expected)
}
