/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.calc

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.E
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Recursive-descent scientific expression evaluator.
 */
object MathEvaluator {

    fun evaluate(rawExpr: String, useDegrees: Boolean = true): Double? {
        val cleaned = rawExpr
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(" ", "")
        if (cleaned.isEmpty()) return null
        return runCatching {
            val parser = Parser(cleaned, useDegrees)
            val result = parser.parseExpression()
            if (parser.pos != cleaned.length || result.isNaN() || result.isInfinite()) null else result
        }.getOrNull()
    }

    fun formatResult(value: Double): String {
        if (value == -0.0) return "0"
        val absVal = kotlin.math.abs(value)
        val symbols = DecimalFormatSymbols(Locale.US)
        return if (absVal != 0.0 && (absVal >= 1e12 || absVal < 1e-7)) {
            DecimalFormat("0.######E0", symbols).format(value)
        } else {
            DecimalFormat("#.##########", symbols).format(value)
        }
    }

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

        fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+') -> x + parseTerm()
                    eat('-') -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parsePower()
            while (true) {
                x = when {
                    eat('*') -> x * parsePower()
                    eat('/') -> x / parsePower()
                    eat('%') -> x / 100.0
                    else -> return x
                }
            }
        }

        private fun parsePower(): Double {
            var x = parseUnary()
            if (eat('^')) {
                x = x.pow(parsePower())
            }
            return x
        }

        private fun parseUnary(): Double = when {
            eat('+') -> parseUnary()
            eat('-') -> -parseUnary()
            else -> parsePostfix()
        }

        private fun parsePostfix(): Double {
            var x = parsePrimary()
            while (true) {
                x = when {
                    eat('!') -> factorial(x)
                    eat('%') -> x / 100.0
                    else -> return x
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
            if (eat('√')) return sqrt(parseUnary())

            val start = pos
            if (peek().isDigit() || peek() == '.') {
                while (peek().isDigit() || peek() == '.') pos++
                return s.substring(start, pos).toDouble()
            }
            if (peek().isLetter()) {
                while (peek().isLetter()) pos++
                val fn = s.substring(start, pos).lowercase(Locale.ROOT)
                if (fn == "e") return E
                if (fn == "pi") return PI
                val arg = parseUnary()
                val rad = if (deg) Math.toRadians(arg) else arg
                return when (fn) {
                    "sin" -> sin(rad)
                    "cos" -> cos(rad)
                    "tan" -> tan(rad)
                    "ln" -> ln(arg)
                    "log" -> log10(arg)
                    "sqrt" -> sqrt(arg)
                    else -> Double.NaN
                }
            }
            throw IllegalArgumentException("Unexpected char at $pos")
        }

        private fun factorial(n: Double): Double {
            val k = n.toInt()
            if (n < 0 || n != k.toDouble() || k > 170) return Double.NaN
            var acc = 1.0
            for (i in 2..k) acc *= i
            return acc
        }
    }
}

data class UnitDef(val label: String, val toBase: (Double) -> Double, val fromBase: (Double) -> Double)

data class UnitCategory(val nameEs: String, val nameEn: String, val units: List<UnitDef>)

object UnitConverterCatalog {
    val categories = listOf(
        UnitCategory(
            "Longitud", "Length",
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
            "Peso", "Mass",
            listOf(
                UnitDef("mg", { it / 1e6 }, { it * 1e6 }),
                UnitDef("g", { it / 1000.0 }, { it * 1000.0 }),
                UnitDef("kg", { it }, { it }),
                UnitDef("oz", { it * 0.0283495 }, { it / 0.0283495 }),
                UnitDef("lb", { it * 0.45359237 }, { it / 0.45359237 }),
            )
        ),
        UnitCategory(
            "Temperatura", "Temperature",
            listOf(
                UnitDef("°C", { it }, { it }),
                UnitDef("°F", { (it - 32.0) * 5.0 / 9.0 }, { it * 9.0 / 5.0 + 32.0 }),
                UnitDef("K", { it - 273.15 }, { it + 273.15 }),
            )
        ),
        UnitCategory(
            "Datos", "Data",
            listOf(
                UnitDef("KB", { it / 1024.0 }, { it * 1024.0 }),
                UnitDef("MB", { it }, { it }),
                UnitDef("GB", { it * 1024.0 }, { it / 1024.0 }),
                UnitDef("TB", { it * 1024.0 * 1024.0 }, { it / (1024.0 * 1024.0) }),
            )
        ),
        UnitCategory(
            "Velocidad", "Speed",
            listOf(
                UnitDef("m/s", { it }, { it }),
                UnitDef("km/h", { it / 3.6 }, { it * 3.6 }),
                UnitDef("mph", { it * 0.44704 }, { it / 0.44704 }),
                UnitDef("kt", { it * 0.514444 }, { it / 0.514444 }),
            )
        ),
        UnitCategory(
            "Tiempo", "Time",
            listOf(
                UnitDef("s", { it }, { it }),
                UnitDef("min", { it * 60.0 }, { it / 60.0 }),
                UnitDef("h", { it * 3600.0 }, { it / 3600.0 }),
                UnitDef("d", { it * 86400.0 }, { it / 86400.0 }),
            )
        ),
        UnitCategory(
            "Área", "Area",
            listOf(
                UnitDef("m²", { it }, { it }),
                UnitDef("ha", { it * 10_000.0 }, { it / 10_000.0 }),
                UnitDef("km²", { it * 1_000_000.0 }, { it / 1_000_000.0 }),
                UnitDef("ft²", { it * 0.092903 }, { it / 0.092903 }),
            )
        ),
    )
}
