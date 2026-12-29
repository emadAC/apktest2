package com.jarvis.offline

import kotlin.math.*

/**
 * Lightweight offline scientific expression evaluator.
 * Trigonometric functions use degrees, as on a typical handheld calculator.
 */
object JarvisMath {
    fun evaluate(input: String): Double {
        val normalized = input
            .trim()
            .replace('×', '*').replace('÷', '/').replace('−', '-')
            .replace('٫', '.').replace('،', '.')
            .replace('^', '^')
            .replace(Regex("[۰-۹٠-٩]")) { m ->
                val chars = "۰۱۲۳۴۵۶۷۸۹"
                val c = m.value[0]
                val idx = chars.indexOf(c)
                if (idx >= 0) idx.toString() else (c.code - '٠'.code).toString()
            }
            .replace("٪", "%")
            .replace(Regex("(?i)\\bpi\\b"), "pi")
            .replace("π", "pi")
            .replace(Regex("(?i)\\bsen\\b"), "sin")
        if (normalized.isBlank()) throw IllegalArgumentException("یک عبارت ریاضی وارد کن")
        val parser = Parser(normalized)
        val value = parser.parse()
        if (!value.isFinite()) throw IllegalArgumentException("نتیجه در محدوده قابل محاسبه نیست")
        return value
    }

    private class Parser(private val s: String) {
        private var p = 0
        fun parse(): Double {
            val v = expression()
            skip()
            if (p != s.length) fail("نحو عبارت نامعتبر است")
            return v
        }
        private fun skip() { while (p < s.length && s[p].isWhitespace()) p++ }
        private fun eat(c: Char): Boolean {
            skip()
            if (p < s.length && s[p] == c) { p++; return true }
            return false
        }
        private fun fail(msg: String): Nothing = throw IllegalArgumentException(msg)

        private fun expression(): Double {
            var v = term()
            while (true) {
                when { eat('+') -> v += term(); eat('-') -> v -= term(); else -> return v }
            }
        }
        private fun term(): Double {
            var v = unary()
            while (true) {
                when {
                    eat('*') -> v *= unary()
                    eat('/') -> { val d = unary(); if (d == 0.0) fail("تقسیم بر صفر ممکن نیست"); v /= d }
                    eat('%') -> v %= unary()
                    else -> return v
                }
            }
        }
        private fun power(): Double {
            var v = postfix()
            if (eat('^')) v = v.pow(unary())
            return v
        }
        private fun unary(): Double {
            if (eat('+')) return unary()
            if (eat('-')) return -unary()
            return power()
        }
        private fun postfix(): Double {
            var v = primary()
            while (eat('!')) {
                if (v < 0 || v > 170 || v != floor(v)) fail("فاکتوریل فقط برای عدد صحیح ۰ تا ۱۷۰ است")
                var r = 1.0
                for (i in 2..v.toInt()) r *= i
                v = r
            }
            return v
        }
        private fun primary(): Double {
            skip()
            if (eat('(')) {
                val v = expression()
                if (!eat(')')) fail("پرانتز بسته نشده است")
                return v
            }
            if (p >= s.length) fail("عدد یا تابع ناقص است")
            if (s[p].isDigit() || s[p] == '.') return number()
            if (s[p].isLetter() || s[p] == 'π') {
                val name = identifier().lowercase()
                if (name == "pi") return Math.PI
                if (name == "e") return Math.E
                if (!eat('(')) fail("بعد از نام تابع پرانتز بگذار؛ مثل sin(30)")
                val x = expression()
                if (!eat(')')) fail("پرانتز تابع بسته نشده است")
                val r = when (name) {
                    "sin" -> sin(Math.toRadians(x))
                    "cos" -> cos(Math.toRadians(x))
                    "tan" -> tan(Math.toRadians(x))
                    "asin", "arcsin" -> Math.toDegrees(asin(x))
                    "acos", "arccos" -> Math.toDegrees(acos(x))
                    "atan", "arctan" -> Math.toDegrees(atan(x))
                    "sqrt", "根" -> sqrtChecked(x)
                    "cbrt" -> Math.cbrt(x)
                    "ln" -> lnChecked(x)
                    "log", "log10" -> log10Checked(x)
                    "abs" -> abs(x)
                    "exp" -> exp(x)
                    "ceil" -> ceil(x)
                    "floor" -> floor(x)
                    "round" -> round(x)
                    else -> fail("تابع ناشناخته: $name")
                }
                if (!r.isFinite()) fail("ورودی تابع خارج از دامنه مجاز است")
                return r
            }
            fail("عبارت نامعتبر است")
        }
        private fun number(): Double {
            skip()
            val begin = p
            var dot = false
            while (p < s.length && (s[p].isDigit() || s[p] == '.')) {
                if (s[p] == '.') { if (dot) fail("عدد اعشاری نامعتبر است"); dot = true }
                p++
            }
            return s.substring(begin, p).toDoubleOrNull() ?: fail("عدد نامعتبر است")
        }
        private fun identifier(): String {
            val begin = p
            while (p < s.length && s[p].isLetterOrDigit()) p++
            return s.substring(begin, p)
        }
        private fun sqrtChecked(x: Double): Double { if (x < 0) fail("رادیکال عدد منفی حقیقی نیست"); return sqrt(x) }
        private fun lnChecked(x: Double): Double { if (x <= 0) fail("ورودی لگاریتم باید مثبت باشد"); return ln(x) }
        private fun log10Checked(x: Double): Double { if (x <= 0) fail("ورودی لگاریتم باید مثبت باشد"); return log10(x) }
    }
}
