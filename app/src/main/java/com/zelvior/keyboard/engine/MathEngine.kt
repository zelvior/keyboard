package com.zelvior.keyboard.engine

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Tiny exact-arithmetic engine for the suggestion bar.
 *
 * While the user types something like `45+55`, `(12*3)+4` or `200-10%`,
 * the IME asks [detect] about the text immediately before the cursor.
 * When the trailing text is a complete, evaluable expression, the
 * suggestion bar shows `= <result>` and tapping it appends the answer.
 *
 * Percent semantics mirror a pocket calculator:
 *   200 + 10%  -> 220      200 - 10% -> 180
 *   50 * 10%   -> 5        50% alone -> 0.5
 *
 * Grammar (recursive descent, pure Kotlin, unit-testable):
 *   expression := term (('+' | '-') term)*
 *   term       := factor (('*' | '/' | '×' | '÷' | 'x' | implicit) factor)*
 *   factor     := ('-' | '+') factor | power
 *   power      := postfix ('^' factor)?
 *   postfix    := primary '%'*     (when not binary modulo)
 *   primary    := NUMBER | '(' expression ')' | FUNCTION '(' expression ')'
 *               | CONSTANT | '√' postfix
 */
object MathEngine {

    data class Hit(val expression: String, val result: Double, val formatted: String)

    private const val MAX_TAIL = 64

    /**
     * Longest evaluable math expression ending at the cursor in
     * [textBeforeCursor], or null when there is nothing worth showing.
     */
    fun detect(textBeforeCursor: String): Hit? {
        val tail = if (textBeforeCursor.length > MAX_TAIL) {
            textBeforeCursor.takeLast(MAX_TAIL)
        } else {
            textBeforeCursor
        }
        val trimmed = tail.trimEnd().trimEnd('=').trimEnd()
        if (trimmed.isEmpty()) return null

        // Natural language: "20% of 300"
        percentOfPattern.find(trimmed)?.let { match ->
            val percent = match.groupValues[1].toDoubleOrNull()
            val base = match.groupValues[2].toDoubleOrNull()
            if (percent != null && base != null &&
                isStartBoundary(trimmed, match.range.first)
            ) {
                val result = base * percent / 100.0
                return Hit(match.value, result, format(result))
            }
        }

        // Longest suffix that both looks like math and parses cleanly.
        // Start positions inside a word/number are skipped by checking the
        // preceding character, so "abc123+4" still finds "123+4" only when
        // the '1' is not part of a longer number (it cannot be: the first
        // candidate that parses wins, and longer candidates are tried
        // first).
        var work = trimmed
        repeat(4) {
            for (start in work.indices) {
                val candidate = work.substring(start).trim()
                if (candidate.length < 3 || !looksLikeMath(candidate)) continue
                val value = try {
                    Parser(candidate).parse()
                } catch (_: Exception) {
                    null
                }
                if (value != null && value.isFinite()) {
                    return Hit(candidate, value, format(value))
                }
            }
            // "I paid 50+25 yesterday": trailing words kill every suffix,
            // so drop the trailing word and retry a few times.
            val cut = work.lastIndexOf(' ')
            if (cut < 0) return null
            val stripped = work.substring(0, cut).trimEnd().trimEnd('=')
            if (stripped.isEmpty() || stripped.length >= work.length) return null
            work = stripped
        }
        return null
    }

    private fun isStartBoundary(text: String, index: Int): Boolean {
        if (index <= 0) return true
        val previous = text[index - 1]
        return !(previous.isLetterOrDigit() || previous == '.')
    }

    private fun looksLikeMath(candidate: String): Boolean {
        var digits = 0
        var hasOperator = false
        var hasFunction = false
        for (word in functionWords) {
            if (candidate.contains(word)) hasFunction = true
        }
        for (ch in candidate) {
            when {
                ch.isDigit() -> digits++
                ch in "+-*/×÷%^()" -> hasOperator = true
                ch == '√' || ch == 'π' -> hasFunction = true
                ch.isLetter() -> Unit
                ch == '.' || ch == ',' || ch == ' ' -> Unit
                else -> return false
            }
        }
        if (digits == 0 && !hasFunction) return false
        if (!hasOperator && !hasFunction) return false
        return digits >= 2 || hasFunction
    }

    private val functionWords = listOf(
        "sqrt", "cbrt", "abs", "sin", "cos", "tan", "asin", "acos", "atan",
        "log", "ln", "pi", "π", "√"
    )

    private val percentOfPattern = Regex(
        """(\d+(?:\.\d+)?)\s*%\s*of\s*(\d+(?:\.\d+)?)""",
        RegexOption.IGNORE_CASE
    )

    /** Format like a calculator: integers plain, else trimmed decimals. */
    /** Evaluate a complete expression, or null if it is not valid math. */
    fun evaluate(expression: String): Double? = try {
        val value = Parser(expression).parse()
        if (value.isFinite()) value else null
    } catch (_: Exception) {
        null
    }

    fun format(value: Double): String {
        if (!value.isFinite()) return "—"
        if (abs(value) < 5e-13) return "0"
        val rounded = Math.round(value * 1e10) / 1e10
        if (abs(rounded - Math.round(rounded)) < 1e-9 && abs(rounded) < 1e15) {
            return groupInteger(Math.round(rounded).toString())
        }
        var text = String.format(Locale.US, "%.8f", rounded)
        text = text.trimEnd('0').trimEnd('.')
        if (text == "-0") return "0"
        val dot = text.indexOf('.')
        return if (dot > 0) {
            groupInteger(text.substring(0, dot)) + text.substring(dot)
        } else {
            text
        }
    }

    /** "1234567" -> "1,234,567" (sign-aware). */
    private fun groupInteger(digits: String): String {
        val negative = digits.startsWith("-")
        val body = if (negative) digits.substring(1) else digits
        if (body.length <= 3) return digits
        val sb = StringBuilder()
        if (negative) sb.append('-')
        var i = body.length % 3
        if (i > 0) sb.append(body, 0, i)
        while (i < body.length) {
            if (sb.length > if (negative) 1 else 0) sb.append(',')
            sb.append(body, i, i + 3)
            i += 3
        }
        return sb.toString()
    }

    private class Parser(private val input: String) {
        private var pos = 0

        /** Raw percent (e.g. 10 for "10%") of the most recent postfix, if any. */
        private var lastPostfixPercentRaw: Double? = null

        /** Raw percent when a whole term was a single percent factor. */
        private var lastTermPercentRaw: Double? = null

        fun parse(): Double {
            val value = parseExpression()
            skipSpaces()
            if (pos != input.length) fail()
            return value
        }

        private fun fail(): Nothing =
            throw IllegalArgumentException("Invalid expression at $pos")

        private fun skipSpaces() {
            while (pos < input.length && input[pos] == ' ') pos++
        }

        private fun consume(ch: Char): Boolean {
            skipSpaces()
            if (pos < input.length && input[pos] == ch) {
                pos++
                return true
            }
            return false
        }

        private fun parseExpression(): Double {
            var value = parseTerm()
            while (true) {
                val plus = consume('+')
                val minus = if (!plus) consume('-') else false
                if (!plus && !minus) return value
                val rhs = parseTerm()
                val rawPercent = lastTermPercentRaw
                val effective = if (rawPercent != null) {
                    value * rawPercent / 100.0
                } else {
                    rhs
                }
                value = if (plus) value + effective else value - effective
            }
        }

        private fun parseTerm(): Double {
            var value = parseFactor()
            val firstPercentRaw = lastPostfixPercentRaw
            var operations = 0
            while (true) {
                when {
                    consume('*') || consume('×') || consume('x') || consume('X') -> {
                        operations++
                        value *= parseFactor()
                    }
                    consume('/') || consume('÷') -> {
                        operations++
                        val divisor = parseFactor()
                        if (divisor == 0.0) fail()
                        value /= divisor
                    }
                    consume('%') -> {
                        operations++
                        val rhs = parseFactor()
                        if (rhs == 0.0) fail()
                        value %= rhs
                    }
                    else -> {
                        // Implicit multiplication: 2(3+4), 2pi, 3sqrt(9).
                        skipSpaces()
                        val next = if (pos < input.length) input[pos] else null
                        if (next != null &&
                            (next.isDigit() || next == '.' || next == '(' ||
                                next.isLetter())
                        ) {
                            operations++
                            value *= parseFactor()
                        } else {
                            lastTermPercentRaw =
                                if (operations == 0) firstPercentRaw else null
                            return value
                        }
                    }
                }
            }
        }

        private fun parseFactor(): Double {
            skipSpaces()
            if (consume('-')) {
                val value = parseFactor()
                lastPostfixPercentRaw = null
                return -value
            }
            if (consume('+')) return parseFactor()
            return parsePower()
        }

        private fun parsePower(): Double {
            val base = parsePostfix()
            val basePercentRaw = lastPostfixPercentRaw
            skipSpaces()
            if (pos < input.length && input[pos] == '^') {
                pos++
                val exponent = parseFactor()
                lastPostfixPercentRaw = null
                return base.pow(exponent)
            }
            lastPostfixPercentRaw = basePercentRaw
            return base
        }

        private fun parsePostfix(): Double {
            var value = parsePrimary()
            var rawPercent: Double? = null
            while (true) {
                skipSpaces()
                if (pos >= input.length || input[pos] != '%') break
                if (isBinaryModuloAhead()) break
                pos++
                if (rawPercent == null) rawPercent = value
                value /= 100.0
            }
            lastPostfixPercentRaw = rawPercent
            return value
        }

        /** "10%3" — a percent sign directly before an operand is modulo. */
        private fun isBinaryModuloAhead(): Boolean {
            var index = pos + 1
            while (index < input.length && input[index] == ' ') index++
            if (index >= input.length) return false
            val next = input[index]
            return next.isDigit() || next == '.' || next == '('
        }

        private fun parsePrimary(): Double {
            skipSpaces()
            if (pos >= input.length) fail()
            val ch = input[pos]
            return when {
                ch == '(' -> {
                    pos++
                    val value = parseExpression()
                    if (!consume(')')) fail()
                    value
                }
                ch == '√' -> {
                    pos++
                    sqrt(parsePostfix())
                }
                ch.isDigit() || ch == '.' || ch == ',' -> parseNumber()
                ch.isLetter() -> parseName()
                else -> fail()
            }
        }

        private fun parseNumber(): Double {
            val start = pos
            var seenDot = false
            while (pos < input.length) {
                val ch = input[pos]
                if (ch.isDigit()) {
                    pos++
                } else if ((ch == '.' || ch == ',') && !seenDot) {
                    seenDot = true
                    pos++
                } else {
                    break
                }
            }
            val text = input.substring(start, pos).replace(',', '.')
            return text.toDoubleOrNull() ?: fail()
        }

        private fun parseName(): Double {
            val start = pos
            while (pos < input.length && input[pos].isLetter()) pos++
            val name = input.substring(start, pos).lowercase(Locale.ROOT)
            return when (name) {
                "pi", "π" -> PI
                "e" -> Math.E
                "sqrt" -> sqrt(parseCall())
                "cbrt" -> Math.cbrt(parseCall())
                "abs" -> abs(parseCall())
                "sin" -> sin(Math.toRadians(parseCall()))
                "cos" -> cos(Math.toRadians(parseCall()))
                "tan" -> tan(Math.toRadians(parseCall()))
                "asin" -> Math.toDegrees(asin(parseCall()))
                "acos" -> Math.toDegrees(acos(parseCall()))
                "atan" -> Math.toDegrees(atan(parseCall()))
                "log" -> log10(parseCall())
                "ln" -> ln(parseCall())
                else -> fail()
            }
        }

        private fun parseCall(): Double {
            if (!consume('(')) fail()
            val value = parseExpression()
            if (!consume(')')) fail()
            return value
        }
    }
}
