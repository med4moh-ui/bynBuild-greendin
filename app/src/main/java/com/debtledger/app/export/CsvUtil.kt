package com.debtledger.app.export

object CsvUtil {
    private val numericLike = Regex("^\\+?[0-9][0-9 ]*$")

    /** يمنع تنفيذ الصيغ في Excel: أي نص يبدأ بـ = + - @ يُسبق بفاصلة عليا، مع استثناء الأرقام وأرقام الهواتف. */
    fun text(value: String): String {
        if (value.isEmpty()) return value
        val first = value[0]
        if (first in "=+-@\t\r" && !numericLike.matches(value)) return "'" + value
        return value
    }
}
