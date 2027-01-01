/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.calc

import androidx.annotation.StringRes
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.E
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

enum class EvalError {
    SYNTAX,
    DIVIDE_BY_ZERO,
    DOMAIN,
    OVERFLOW,
}

sealed class EvalResult {
    data class Success(val value: Double) : EvalResult()
    data class Error(val error: EvalError) : EvalResult()
}

/**
 * Recursive-descent scientific expression evaluator with implicit multiplication,
 * inverse trigonometry, contextual percentage, and structured error reporting.
 */
object MathEvaluator {

    fun evaluateDetailed(rawExpr: String, useDegrees: Boolean = true): EvalResult? {
        val cleaned = rawExpr
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(" ", "")
        if (cleaned.isEmpty()) return null
        return try {
            val parser = Parser(cleaned, useDegrees)
            val result = parser.parseExpression()
            when {
                parser.pos != cleaned.length -> EvalResult.Error(EvalError.SYNTAX)
                result.isNaN() -> EvalResult.Error(EvalError.DOMAIN)
                result.isInfinite() -> EvalResult.Error(EvalError.OVERFLOW)
                else -> EvalResult.Success(result)
            }
        } catch (e: EvalException) {
            EvalResult.Error(e.error)
        } catch (_: Exception) {
            EvalResult.Error(EvalError.SYNTAX)
        }
    }

    fun evaluate(rawExpr: String, useDegrees: Boolean = true): Double? =
        (evaluateDetailed(rawExpr, useDegrees) as? EvalResult.Success)?.value

    fun formatResult(value: Double): String {
        if (value == -0.0) return "0"
        val absVal = abs(value)
        val symbols = DecimalFormatSymbols(Locale.US)
        return if (absVal != 0.0 && (absVal >= 1e12 || absVal < 1e-7)) {
            DecimalFormat("0.######E0", symbols).format(value)
        } else {
            DecimalFormat("#.##########", symbols).format(value)
        }
    }

    fun formatCurrency(value: Double): String {
        val symbols = DecimalFormatSymbols(Locale.US)
        return DecimalFormat("0.00", symbols).format(if (value == -0.0) 0.0 else value)
    }

    /**
     * Toggles the sign of the trailing value in [expr] cleanly and reversibly.
     */
    fun toggleSign(expr: String): String {
        if (expr.isEmpty()) return "−"
        if (expr == "−" || expr == "-") return ""
        if (expr.endsWith("(−") || expr.endsWith("(-")) return expr.dropLast(2) + "("
        if (expr.endsWith("(")) return "$expr−"
        if (expr.last() in OPERATOR_CHARS) return "$expr(−"

        val start = findTrailingValueStart(expr)
        if (start == 0) return "−$expr"
        if (start == 1 && (expr[0] == '−' || expr[0] == '-')) return expr.substring(1)
        if (start >= 2 && expr[start - 2] == '(' && (expr[start - 1] == '−' || expr[start - 1] == '-')) {
            return expr.substring(0, start - 2) + expr.substring(start)
        }
        if (start >= 2 && (expr[start - 1] == '−' || expr[start - 1] == '-') &&
            (expr[start - 2] in OPERATOR_CHARS || expr[start - 2] == '(')
        ) {
            return expr.substring(0, start - 1) + expr.substring(start)
        }
        return expr.substring(0, start) + "(−" + expr.substring(start)
    }

    private val OPERATOR_CHARS = setOf('+', '−', '-', '×', '÷', '*', '/', '^')

    private fun findTrailingValueStart(expr: String): Int {
        var i = expr.lastIndex
        while (i >= 0 && (expr[i] == '%' || expr[i] == '!')) i--
        if (i < 0) return 0

        if (expr[i] == ')') {
            var depth = 0
            while (i >= 0) {
                if (expr[i] == ')') depth++
                else if (expr[i] == '(') {
                    depth--
                    if (depth == 0) break
                }
                i--
            }
            if (i > 0) {
                var fnStart = i
                while (fnStart > 0 && (expr[fnStart - 1].isLetter() || expr[fnStart - 1] == '√')) {
                    fnStart--
                }
                return fnStart
            }
            return 0
        }

        if (expr[i] == 'π' || expr[i] == 'e') return i

        // Scan trailing number including scientific notation (e.g., 1.5E-8)
        while (i >= 0) {
            val ch = expr[i]
            if (ch.isDigit() || ch == '.') {
                i--
            } else if ((ch == '-' || ch == '+') && i >= 2 && expr[i - 1] == 'E' && expr[i - 2].isDigit()) {
                i -= 2
            } else if (ch == 'E' && i >= 1 && expr[i - 1].isDigit()) {
                i--
            } else {
                break
            }
        }
        return i + 1
    }

    private data class TermValue(val value: Double, val isPercent: Boolean = false)

    private class EvalException(val error: EvalError) : RuntimeException()

    private class Parser(private val s: String, private val deg: Boolean) {
        var pos = 0

        private fun peek(): Char = if (pos < s.length) s[pos] else '\u0000'
        private fun eat(ch: Char): Boolean {
            if (peek() == ch) {
                pos++
                return true
            }
            return false
        }

        private fun canStartImplicitFactor(ch: Char): Boolean =
            ch == '(' || ch == 'π' || ch == '√' || ch.isLetter() || ch.isDigit() || ch == '.'

        fun parseExpression(): Double {
            var x = parseTerm().value
            while (true) {
                x = when {
                    eat('+') -> {
                        val rhs = parseTerm()
                        if (rhs.isPercent) x + x * rhs.value else x + rhs.value
                    }
                    eat('-') -> {
                        val rhs = parseTerm()
                        if (rhs.isPercent) x - x * rhs.value else x - rhs.value
                    }
                    else -> return x
                }
            }
        }

        private fun parseTerm(): TermValue {
            val first = parsePower()
            var x = first.value
            var isPct = first.isPercent
            while (true) {
                when {
                    eat('*') -> {
                        x *= parsePower().value
                        isPct = false
                    }
                    eat('/') -> {
                        val divisor = parsePower().value
                        if (divisor == 0.0) throw EvalException(EvalError.DIVIDE_BY_ZERO)
                        x /= divisor
                        isPct = false
                    }
                    canStartImplicitFactor(peek()) -> {
                        x *= parsePower().value
                        isPct = false
                    }
                    else -> return TermValue(x, isPct)
                }
            }
        }

        private fun parsePower(): TermValue {
            val base = parseUnary()
            if (eat('^')) {
                val exp = parsePower().value
                val res = base.value.pow(exp)
                if (res.isNaN()) throw EvalException(EvalError.DOMAIN)
                if (res.isInfinite()) {
                    if (base.value == 0.0 && exp < 0.0) throw EvalException(EvalError.DIVIDE_BY_ZERO)
                    throw EvalException(EvalError.OVERFLOW)
                }
                return TermValue(res, false)
            }
            return base
        }

        private fun parseUnary(): TermValue = when {
            eat('+') -> parseUnary()
            eat('-') -> {
                val inner = parseUnary()
                TermValue(-inner.value, inner.isPercent)
            }
            else -> parsePostfix()
        }

        private fun parsePostfix(): TermValue {
            var x = parsePrimary()
            var isPct = false
            while (true) {
                when {
                    eat('!') -> {
                        x = factorial(x)
                        isPct = false
                    }
                    eat('%') -> {
                        x /= 100.0
                        isPct = true
                    }
                    else -> return TermValue(x, isPct)
                }
            }
        }

        private fun parsePrimary(): Double {
            if (eat('(')) {
                val x = parseExpression()
                eat(')')
                return x
            }
            if (eat('π')) return PI
            if (eat('√')) {
                val arg = parseUnary().value
                if (arg < 0.0) throw EvalException(EvalError.DOMAIN)
                return sqrt(arg)
            }

            val start = pos
            if (peek().isDigit() || peek() == '.') {
                var dotCount = 0
                while (peek().isDigit() || peek() == '.') {
                    if (peek() == '.') dotCount++
                    pos++
                }
                if (dotCount > 1 || (pos - start == 1 && s[start] == '.')) {
                    throw EvalException(EvalError.SYNTAX)
                }
                if (peek() == 'E') {
                    val saved = pos
                    pos++
                    if (peek() == '+' || peek() == '-') pos++
                    val expStart = pos
                    while (peek().isDigit()) pos++
                    if (pos == expStart) {
                        pos = saved
                    }
                }
                return s.substring(start, pos).toDoubleOrNull()
                    ?: throw EvalException(EvalError.SYNTAX)
            }
            if (peek().isLetter()) {
                while (peek().isLetter()) pos++
                val fn = s.substring(start, pos).lowercase(Locale.ROOT)
                if (fn == "e") return E
                if (fn == "pi") return PI
                val arg = parseUnary().value
                return when (fn) {
                    "sin" -> sin(if (deg) Math.toRadians(arg) else arg)
                    "cos" -> cos(if (deg) Math.toRadians(arg) else arg)
                    "tan" -> {
                        if (deg && ((arg % 180.0) + 180.0) % 180.0 == 90.0) {
                            throw EvalException(EvalError.DOMAIN)
                        }
                        tan(if (deg) Math.toRadians(arg) else arg)
                    }
                    "asin" -> {
                        if (arg < -1.0 || arg > 1.0) throw EvalException(EvalError.DOMAIN)
                        val rad = asin(arg)
                        if (deg) Math.toDegrees(rad) else rad
                    }
                    "acos" -> {
                        if (arg < -1.0 || arg > 1.0) throw EvalException(EvalError.DOMAIN)
                        val rad = acos(arg)
                        if (deg) Math.toDegrees(rad) else rad
                    }
                    "atan" -> {
                        val rad = atan(arg)
                        if (deg) Math.toDegrees(rad) else rad
                    }
                    "ln" -> {
                        if (arg <= 0.0) throw EvalException(EvalError.DOMAIN)
                        ln(arg)
                    }
                    "log" -> {
                        if (arg <= 0.0) throw EvalException(EvalError.DOMAIN)
                        log10(arg)
                    }
                    "sqrt" -> {
                        if (arg < 0.0) throw EvalException(EvalError.DOMAIN)
                        sqrt(arg)
                    }
                    else -> throw EvalException(EvalError.SYNTAX)
                }
            }
            throw EvalException(EvalError.SYNTAX)
        }

        private fun factorial(n: Double): Double {
            val k = n.toInt()
            if (n < 0.0 || n != k.toDouble()) throw EvalException(EvalError.DOMAIN)
            if (k > 170) throw EvalException(EvalError.OVERFLOW)
            var acc = 1.0
            for (i in 2..k) acc *= i
            return acc
        }
    }
}

data class UnitDef(val label: String, val toBase: (Double) -> Double, val fromBase: (Double) -> Double)

data class UnitCategory(@StringRes val nameRes: Int, val units: List<UnitDef>)

object UnitConverterCatalog {
    val categories = listOf(
        UnitCategory(
            R.string.unit_length,
            listOf(
                UnitDef("mm", { it / 1000.0 }, { it * 1000.0 }),
                UnitDef("cm", { it / 100.0 }, { it * 100.0 }),
                UnitDef("m", { it }, { it }),
                UnitDef("km", { it * 1000.0 }, { it / 1000.0 }),
                UnitDef("in", { it * 0.0254 }, { it / 0.0254 }),
                UnitDef("ft", { it * 0.3048 }, { it / 0.3048 }),
                UnitDef("mi", { it * 1609.344 }, { it / 1609.344 }),
            )
        ),
        UnitCategory(
            R.string.unit_mass,
            listOf(
                UnitDef("mg", { it / 1e6 }, { it * 1e6 }),
                UnitDef("g", { it / 1000.0 }, { it * 1000.0 }),
                UnitDef("kg", { it }, { it }),
                UnitDef("oz", { it * 0.0283495 }, { it / 0.0283495 }),
                UnitDef("lb", { it * 0.45359237 }, { it / 0.45359237 }),
            )
        ),
        UnitCategory(
            R.string.unit_temperature,
            listOf(
                UnitDef("°C", { it }, { it }),
                UnitDef("°F", { (it - 32.0) * 5.0 / 9.0 }, { it * 9.0 / 5.0 + 32.0 }),
                UnitDef("K", { it - 273.15 }, { it + 273.15 }),
            )
        ),
        UnitCategory(
            R.string.unit_volume,
            listOf(
                UnitDef("mL", { it / 1000.0 }, { it * 1000.0 }),
                UnitDef("L", { it }, { it }),
                UnitDef("m³", { it * 1000.0 }, { it / 1000.0 }),
                UnitDef("fl oz", { it * 0.0295735295625 }, { it / 0.0295735295625 }),
                UnitDef("cup", { it * 0.2365882365 }, { it / 0.2365882365 }),
                UnitDef("pt", { it * 0.473176473 }, { it / 0.473176473 }),
                UnitDef("gal", { it * 3.785411784 }, { it / 3.785411784 }),
            )
        ),
        UnitCategory(
            R.string.unit_data,
            listOf(
                UnitDef("KB", { it / 1024.0 }, { it * 1024.0 }),
                UnitDef("MB", { it }, { it }),
                UnitDef("GB", { it * 1024.0 }, { it / 1024.0 }),
                UnitDef("TB", { it * 1024.0 * 1024.0 }, { it / (1024.0 * 1024.0) }),
            )
        ),
        UnitCategory(
            R.string.unit_speed,
            listOf(
                UnitDef("m/s", { it }, { it }),
                UnitDef("km/h", { it / 3.6 }, { it * 3.6 }),
                UnitDef("mph", { it * 0.44704 }, { it / 0.44704 }),
                UnitDef("kt", { it * 0.514444 }, { it / 0.514444 }),
            )
        ),
        UnitCategory(
            R.string.unit_time,
            listOf(
                UnitDef("s", { it }, { it }),
                UnitDef("min", { it * 60.0 }, { it / 60.0 }),
                UnitDef("h", { it * 3600.0 }, { it / 3600.0 }),
                UnitDef("d", { it * 86400.0 }, { it / 86400.0 }),
            )
        ),
        UnitCategory(
            R.string.unit_area,
            listOf(
                UnitDef("m²", { it }, { it }),
                UnitDef("ha", { it * 10_000.0 }, { it / 10_000.0 }),
                UnitDef("km²", { it * 1_000_000.0 }, { it / 1_000_000.0 }),
                UnitDef("ft²", { it * 0.092903 }, { it / 0.092903 }),
            )
        ),
    )
}
