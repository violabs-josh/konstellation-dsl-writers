package org.khorum.oss.konstellation.writer.yaml

import org.khorum.oss.konstellation.writer.StringNode
import org.khorum.oss.konstellation.writer.StringStyle
import java.math.BigDecimal

/**
 * Chooses how each scalar is written. Whatever the style asked for, the text always reads back the
 * same: it is only plain where YAML allows that, and only single-quoted where that can carry it.
 */
internal class YamlScalars(
    private val quoteYaml11Words: Boolean,
    private val stringQuoting: StringQuoting,
) {

    /** A `|` block: the header (`|`, `|-`) and its lines, without indentation. */
    internal data class LiteralBlock(val header: String, val lines: List<String>)

    /** Text for a value on one line. The node's own style wins over [stringQuoting]. */
    fun flow(node: StringNode): String = when (node.style) {
        StringStyle.DEFAULT -> when (stringQuoting) {
            StringQuoting.MINIMAL -> minimal(node.value)
            StringQuoting.ALWAYS_SINGLE -> quoted(node.value)
            StringQuoting.ALWAYS_DOUBLE -> doubleQuoted(node.value)
        }
        StringStyle.PLAIN -> minimal(node.value)
        StringStyle.SINGLE_QUOTED -> quoted(node.value)
        StringStyle.DOUBLE_QUOTED -> doubleQuoted(node.value)
    }

    /** Quoted only when it has to be, whatever [stringQuoting] is. Map keys are always written this way. */
    fun minimal(text: String): String = if (isPlainSafe(text)) text else quoted(text)

    /**
     * Multi-line [text] as a literal block, or `null` when it is single-line or a block can't
     * carry it exactly (control characters, leading spaces, extra trailing line breaks).
     */
    fun literalBlock(text: String): LiteralBlock? {
        if ('\n' !in text || text.isBlank()) return null
        if (text.any { it != '\n' && it != '\t' && isSpecial(it) }) return null
        val lines = text.split('\n')
        // A block reads its indentation from its first non-empty line, so that line can't start
        // with a space or tab. Lines before it are empty, which a block keeps as line breaks.
        if (lines.first { it.isNotEmpty() }.first().isWhitespace()) return null
        return when {
            text.endsWith("\n\n") -> null
            text.endsWith("\n") -> LiteralBlock("|", lines.dropLast(1))
            else -> LiteralBlock("|-", lines)
        }
    }

    /** A number as YAML reads it back. */
    fun number(value: Number): String = when (value) {
        is Double -> floating(value)
        is Float -> floating(value.toDouble(), value.toString())
        is BigDecimal -> value.toPlainString()
        else -> value.toString()
    }

    private fun floating(value: Double, text: String = value.toString()): String = when {
        value.isNaN() -> ".nan"
        value == Double.POSITIVE_INFINITY -> ".inf"
        value == Double.NEGATIVE_INFINITY -> "-.inf"
        // Kotlin writes 1.0E10; YAML 1.1 readers need the exponent's sign (1.0E+10).
        else -> EXPONENT_WITHOUT_SIGN.replace(text) { "${it.groupValues[1]}+${it.groupValues[2]}" }
    }

    /** Single quotes, or double ones for characters that need an escape. */
    private fun quoted(text: String): String =
        if (text.any(::isSpecial)) doubleQuoted(text) else "'" + text.replace("'", "''") + "'"

    private fun doubleQuoted(text: String): String = buildString {
        append('"')
        for (c in text) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\t' -> append("\\t")
                '\r' -> append("\\r")
                '\u0000' -> append("\\0")
                else -> if (isSpecial(c)) append("\\u%04x".format(c.code)) else append(c)
            }
        }
        append('"')
    }

    @Suppress("CyclomaticComplexMethod")
    private fun isPlainSafe(text: String): Boolean {
        if (text.isEmpty()) return false
        if (text.first().isWhitespace() || text.last().isWhitespace()) return false
        if (text.any { isSpecial(it) || it == '\t' }) return false
        if (text.startsWith("---") || text.startsWith("...")) return false
        if (!startsSafely(text)) return false
        if (text.endsWith(':') || ": " in text || " #" in text) return false
        val lower = text.lowercase()
        if (lower in CORE_WORDS) return false
        if (quoteYaml11Words && lower in YAML11_WORDS) return false
        if (text == "=" || text == "<<") return false
        if (NUMBER_LIKE.containsMatchIn(text)) return false
        return true
    }

    /** An indicator character can only start plain text when it is `-`, `?` or `:` followed by text. */
    private fun startsSafely(text: String): Boolean {
        val first = text.first()
        if (first !in INDICATORS) return true
        if (first !in "-?:") return false
        val second = text.getOrNull(1) ?: return false
        return !second.isWhitespace() && second !in ",[]{}"
    }

    /** Characters that only a double-quoted string can carry. */
    private fun isSpecial(c: Char): Boolean =
        (c < ' ' && c != '\t') || c == '\u007f' || c in '\u0080'..'\u009f' ||
            c == '\u2028' || c == '\u2029' || c == '\ufeff' || c == '\ufffe' || c == '\uffff'

    private companion object {
        const val INDICATORS = "-?:,[]{}#&*!|>'\"%@`"

        /** Read as null or a boolean by every YAML version. */
        val CORE_WORDS = setOf("null", "~", "true", "false")

        /** Read as booleans by YAML 1.1 (and the readers still on it). */
        val YAML11_WORDS = setOf("yes", "no", "on", "off", "y", "n")

        /**
         * Anything that starts like a number: integers, floats, hex, octal, binary, .inf, .nan,
         * YAML 1.1 sexagesimal numbers (12:30) and dates (2026-12-23). Quoting all of these keeps
         * text like versions (1.2.3) and times as text for every reader.
         */
        val NUMBER_LIKE = Regex("""^[-+]?(\.?[0-9]|\.(inf|nan)$)""", RegexOption.IGNORE_CASE)

        val EXPONENT_WITHOUT_SIGN = Regex("""([eE])([0-9])""")
    }
}
