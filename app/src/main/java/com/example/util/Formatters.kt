package com.example.util

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    private val moneyFormat = DecimalFormat("#,##0.00")
    private val qtyFormat = DecimalFormat("#,##0.##")

    fun money(amount: Double, currency: String = "PKR "): String =
        "$currency${moneyFormat.format(amount)}"

    fun moneyPlain(amount: Double): String = moneyFormat.format(amount)

    fun qty(q: Double): String = qtyFormat.format(q)

    fun date(millis: Long, pattern: String = "dd-MM-yyyy"): String {
        if (millis <= 0L) return "-"
        return try {
            SimpleDateFormat(pattern, Locale.getDefault()).format(Date(millis))
        } catch (_: Exception) {
            SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date(millis))
        }
    }

    fun dateTime(millis: Long): String {
        if (millis <= 0L) return "Never"
        return SimpleDateFormat("dd-MM-yyyy hh:mm a", Locale.getDefault()).format(Date(millis))
    }

    fun monthYear(millis: Long): String {
        return SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(millis))
    }

    fun dayMonthYear(millis: Long): String {
        return SimpleDateFormat("dd MMMM yyyy", Locale.getDefault()).format(Date(millis))
    }

    fun dayKey(millis: Long): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis))
    }
}
