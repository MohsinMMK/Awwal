package com.universal.messenger.network

import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.temporal.ChronoField
import java.util.Locale

/**
 * `Retry-After` parser (RFC 9110 §10.2.3): `Retry-After = HTTP-date / delay-seconds`.
 *
 * HTTP-date accepts all three §5.6.7 formats (IMF-fixdate, obsolete rfc850-date and asctime-date)
 * because "A recipient that parses a timestamp value in an HTTP field MUST accept all three".
 * Ktor's own `fromHttpToGmtDate` only understands IMF-fixdate, and `HttpRequestRetry` only reads
 * delay-seconds, so both paths share this parser instead.
 */
internal object RetryAfter {
    /** Defensive cap: a hostile or buggy server cannot block sending for more than an hour. */
    const val MAX_HONORED_MILLIS: Long = 60 * 60 * 1000L

    private val DELAY_SECONDS = Regex("^\\d+$")

    private val IMF_FIXDATE: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US)
    private val ASCTIME: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE MMM ppd HH:mm:ss yyyy", Locale.US)

    /**
     * rfc850-date uses a two-digit year. §5.6.7: a value that "appears to be more than 50 years in
     * the future" is the most recent past year with the same last two digits, so the reduced-year
     * base is `currentYear - 49` (window: 49 years back .. 50 years ahead).
     */
    private fun rfc850(nowYear: Int): DateTimeFormatter = DateTimeFormatterBuilder()
        .appendPattern("EEEE, dd-MMM-")
        .appendValueReduced(ChronoField.YEAR, 2, 2, nowYear - 49)
        .appendPattern(" HH:mm:ss 'GMT'")
        .toFormatter(Locale.US)

    /** Milliseconds to wait from [nowMillis]; past dates resolve to 0; unparseable values to null. */
    fun parseMillis(value: String?, nowMillis: Long): Long? {
        if (value.isNullOrEmpty()) return null
        if (DELAY_SECONDS.matches(value)) {
            val seconds = value.toLongOrNull() ?: return MAX_HONORED_MILLIS
            if (seconds > MAX_HONORED_MILLIS / 1_000) return MAX_HONORED_MILLIS
            return seconds * 1_000
        }
        val dateMillis = parseHttpDateMillis(value, nowMillis) ?: return null
        return (dateMillis - nowMillis).coerceIn(0L, MAX_HONORED_MILLIS)
    }

    fun fromResponse(response: HttpResponse, nowMillis: Long): Long? =
        parseMillis(response.headers[HttpHeaders.RetryAfter], nowMillis)

    internal fun parseHttpDateMillis(value: String, nowMillis: Long): Long? {
        val nowYear = LocalDateTime.ofEpochSecond(nowMillis / 1_000, 0, ZoneOffset.UTC).year
        for (formatter in listOf(IMF_FIXDATE, rfc850(nowYear), ASCTIME)) {
            val parsed = runCatching { LocalDateTime.parse(value, formatter) }.getOrNull() ?: continue
            return parsed.toInstant(ZoneOffset.UTC).toEpochMilli()
        }
        return null
    }
}

/**
 * One service-limit item of the IETF `RateLimit` field
 * (draft-ietf-httpapi-ratelimit-headers-11): `"policy"; r=<remaining>; t=<window seconds>`.
 */
data class RateLimitItem(val policy: String, val remaining: Long, val windowSeconds: Long?)

/**
 * Strict RFC 9651 (Structured Fields) List parser for the `RateLimit` field. Field lines are
 * combined as one List (RFC 9651 §4.2); any syntax error makes the whole field malformed, and
 * "Malformed RateLimit header fields MUST be ignored". Items without an integer `r` are dropped.
 */
object RateLimitHeader {
    fun parse(fieldValues: List<String>): List<RateLimitItem> {
        if (fieldValues.isEmpty()) return emptyList()
        val members = StructuredListParser(fieldValues.joinToString(", ")).parseList() ?: return emptyList()
        val items = mutableListOf<RateLimitItem>()
        for ((name, params) in members) {
            val r = params["r"] ?: continue
            // A non-integer `r` violates the draft's grammar: treat the whole field as malformed.
            val remaining = (r as? Long) ?: return emptyList()
            val window = params["t"]?.let { (it as? Long) ?: return emptyList() }
            if (remaining < 0 || (window != null && window < 0)) return emptyList()
            items += RateLimitItem(policy = name, remaining = remaining, windowSeconds = window)
        }
        return items
    }

    /**
     * Retry-After wins ("the Retry-After field MUST take precedence and the effective window MAY be
     * ignored"); otherwise the soonest `t` among exhausted (`r == 0`) items, else null.
     */
    fun cooldownMillis(retryAfterMillis: Long?, items: List<RateLimitItem>): Long? {
        if (retryAfterMillis != null) return retryAfterMillis
        return items.filter { it.remaining == 0L && it.windowSeconds != null }
            .minOfOrNull { it.windowSeconds!! }
            ?.let { (it * 1_000).coerceAtMost(RetryAfter.MAX_HONORED_MILLIS) }
    }
}

/** Minimal RFC 9651 List parser: bare items (string/token) with parameters. */
private class StructuredListParser(private val input: String) {
    private var pos = 0

    fun parseList(): List<Pair<String, Map<String, Any>>>? = runCatching {
        val members = mutableListOf<Pair<String, Map<String, Any>>>()
        skipSp()
        if (pos >= input.length) return@runCatching members
        while (true) {
            members += parseItem()
            skipOws()
            if (pos >= input.length) return@runCatching members
            expect(',')
            skipOws()
            if (pos >= input.length) error("trailing comma")
        }
        @Suppress("UNREACHABLE_CODE")
        members
    }.getOrNull()

    private fun parseItem(): Pair<String, Map<String, Any>> {
        val name = when (val bare = parseBareItem()) {
            is String -> bare
            is Token -> bare.value
            else -> error("unsupported item type")
        }
        return name to parseParameters()
    }

    private fun parseParameters(): Map<String, Any> {
        val params = linkedMapOf<String, Any>()
        while (pos < input.length && input[pos] == ';') {
            pos++
            while (pos < input.length && input[pos] == ' ') pos++
            val key = parseKey()
            val value: Any = if (pos < input.length && input[pos] == '=') {
                pos++
                when (val bare = parseBareItem()) {
                    is Token -> bare.value
                    else -> bare
                }
            } else {
                true
            }
            params[key] = value
        }
        return params
    }

    private fun parseKey(): String {
        val start = pos
        if (pos >= input.length || !(input[pos] in 'a'..'z' || input[pos] == '*')) error("bad key")
        pos++
        while (pos < input.length && (input[pos] in 'a'..'z' || input[pos] in '0'..'9' || input[pos] in "_-.*")) pos++
        return input.substring(start, pos)
    }

    private fun parseBareItem(): Any {
        if (pos >= input.length) error("missing item")
        val c = input[pos]
        return when {
            c == '-' || c in '0'..'9' -> parseNumber()
            c == '"' -> parseString()
            c == ':' -> parseByteSequence()
            c == '?' -> parseBoolean()
            c.isAsciiLetter() || c == '*' -> parseToken()
            else -> error("bad bare item")
        }
    }

    private fun parseNumber(): Any {
        val start = pos
        if (input[pos] == '-') pos++
        val digitsStart = pos
        while (pos < input.length && input[pos] in '0'..'9') pos++
        if (pos == digitsStart) error("no digits")
        if (pos < input.length && input[pos] == '.') {
            pos++
            val fractionStart = pos
            while (pos < input.length && input[pos] in '0'..'9') pos++
            if (pos == fractionStart || pos - fractionStart > 3 || fractionStart - 1 - digitsStart > 12) error("bad decimal")
            return input.substring(start, pos).toDouble()
        }
        if (pos - digitsStart > 15) error("integer too long")
        return input.substring(start, pos).toLong()
    }

    private fun parseString(): String {
        pos++
        val out = StringBuilder()
        while (pos < input.length) {
            val c = input[pos++]
            when {
                c == '\\' -> {
                    if (pos >= input.length) error("dangling escape")
                    val next = input[pos++]
                    if (next != '"' && next != '\\') error("bad escape")
                    out.append(next)
                }
                c == '"' -> return out.toString()
                c.code < 0x20 || c.code > 0x7e -> error("bad string char")
                else -> out.append(c)
            }
        }
        error("unterminated string")
    }

    private fun parseByteSequence(): ByteArray {
        pos++
        val start = pos
        while (pos < input.length && input[pos] != ':') {
            if (!(input[pos].isAsciiLetter() || input[pos] in '0'..'9' || input[pos] in "+/=")) error("bad base64")
            pos++
        }
        if (pos >= input.length) error("unterminated byte sequence")
        val encoded = input.substring(start, pos)
        pos++
        return java.util.Base64.getDecoder().decode(encoded)
    }

    private fun parseBoolean(): Boolean {
        pos++
        if (pos >= input.length) error("bad boolean")
        return when (input[pos++]) {
            '1' -> true
            '0' -> false
            else -> error("bad boolean")
        }
    }

    private fun parseToken(): Token {
        val start = pos
        pos++
        while (pos < input.length && (input[pos].isAsciiLetter() || input[pos] in '0'..'9' || input[pos] in "!#$%&'*+-.^_`|~:/")) pos++
        return Token(input.substring(start, pos))
    }

    private fun skipSp() { while (pos < input.length && input[pos] == ' ') pos++ }
    private fun skipOws() { while (pos < input.length && (input[pos] == ' ' || input[pos] == '\t')) pos++ }
    private fun expect(c: Char) {
        if (pos >= input.length || input[pos] != c) error("expected $c")
        pos++
    }

    private data class Token(val value: String)

    private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'
}
