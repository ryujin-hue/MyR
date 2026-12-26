package app.myr.extension

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.BigInteger
import java.security.MessageDigest

object Hashing {
    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun decodeHexOrNull(raw: String): ByteArray? {
        if (raw.isEmpty() || raw.length % 2 != 0) return null
        if (!raw.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return ByteArray(raw.length / 2) { index ->
            raw.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    fun decodeBase64OrNull(raw: String): ByteArray? =
        runCatching { java.util.Base64.getDecoder().decode(raw) }.getOrNull()

    fun constantTimeEquals(left: ByteArray, right: ByteArray): Boolean {
        if (left.size != right.size) return false
        var diff = 0
        for (i in left.indices) diff = diff or (left[i].toInt() xor right[i].toInt())
        return diff == 0
    }
}

object JsonGuard {
    private const val MAX_DEPTH = 32

    fun requireBoundedJson(text: String, maxBytes: Int) {
        require(text.toByteArray(Charsets.UTF_8).size <= maxBytes) { "JSON payload exceeds size limit" }
        var depth = 0
        var inString = false
        var escaped = false
        for (ch in text) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    ch == '"' -> inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{', '[' -> {
                    depth++
                    require(depth <= MAX_DEPTH) { "JSON nesting exceeds limit" }
                }
                '}', ']' -> depth--
                else -> Unit
            }
        }
    }
}

object CanonicalJson {
    /** Deterministic compact JSON with lexicographically sorted object keys. */
    fun canonicalize(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> {
            val keys = value.keys().asSequence().toList().sorted()
            keys.joinToString(prefix = "{", separator = ",", postfix = "}") { key ->
                "\"${escape(key)}\":${canonicalize(value.opt(key))}"
            }
        }
        is JSONArray -> (0 until value.length()).joinToString(prefix = "[", separator = ",", postfix = "]") { index ->
            canonicalize(value.opt(index))
        }
        is String -> "\"${escape(value)}\""
        is Boolean -> value.toString()
        is Int, is Long, is Short, is Byte -> value.toString()
        is BigDecimal -> value.stripTrailingZeros().toPlainString()
        is Double, is Float -> {
            val number = (value as Number).toDouble()
            require(number.isFinite()) { "Non-finite JSON number" }
            BigDecimal.valueOf(number).stripTrailingZeros().toPlainString()
        }
        is BigInteger -> value.toString()
        is Number -> value.toString()
        else -> throw IllegalArgumentException("Unsupported JSON value type")
    }

    private fun escape(text: String): String {
        val builder = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                '"' -> builder.append("\\\"")
                '\\' -> builder.append("\\\\")
                '\b' -> builder.append("\\b")
                '\u000C' -> builder.append("\\f")
                '\n' -> builder.append("\\n")
                '\r' -> builder.append("\\r")
                '\t' -> builder.append("\\t")
                else -> if (ch < ' ') builder.append("\\u%04x".format(ch.code)) else builder.append(ch)
            }
        }
        return builder.toString()
    }
}
