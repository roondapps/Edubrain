package com.edubrain.mobile.util

import java.util.Locale
import kotlin.math.abs

private val UNITS = arrayOf("B", "KB", "MB", "GB", "TB", "PB")

/**
 * Format byte menjadi teks mudah dibaca (basis 1024, hingga 2 desimal, nol di belakang dibuang).
 * 0 -> "0 B"; nilai negatif diberi awalan "-" (misal -1024 -> "-1 KB").
 */
fun formatBytes(bytes: Long): String {
    if (bytes == 0L) return "0 B"
    val sign = if (bytes < 0) "-" else ""
    var value = abs(bytes.toDouble())
    var unit = 0
    while (value >= 1024.0 && unit < UNITS.lastIndex) {
        value /= 1024.0
        unit++
    }
    val number = if (unit == 0) {
        value.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
    }
    return "$sign$number ${UNITS[unit]}"
}
