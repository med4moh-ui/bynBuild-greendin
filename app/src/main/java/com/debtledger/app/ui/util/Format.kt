package com.debtledger.app.ui.util

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val amountFormat = object : ThreadLocal<DecimalFormat>() {
    override fun initialValue() = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.US))
}

private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

fun formatAmount(value: Double): String = amountFormat.get()!!.format(value)

/** يحوّل الأرقام العربية والفارسية إلى لاتينية (للبحث). */
fun normalizeDigits(text: String): String = buildString {
    for (c in text) {
        when (c) {
            in '\u0660'..'\u0669' -> append('0' + (c - '\u0660'))
            in '\u06F0'..'\u06F9' -> append('0' + (c - '\u06F0'))
            else -> append(c)
        }
    }
}

fun plainNumber(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

fun parseNumber(text: String): Double? {
    val sb = StringBuilder()
    for (c in text.trim()) {
        when {
            c in '\u0660'..'\u0669' -> sb.append('0' + (c - '\u0660'))
            c in '\u06F0'..'\u06F9' -> sb.append('0' + (c - '\u06F0'))
            c == '\u066B' || c == '.' -> sb.append('.')
            c == ',' || c == '\u066C' || c == ' ' -> Unit
            else -> sb.append(c)
        }
    }
    return sb.toString().toDoubleOrNull()?.takeIf { it.isFinite() }
}

fun formatDateTime(date: LocalDate, createdAt: Long): String {
    val time = Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault()).format(timeFormatter)
    return "$date $time"
}
