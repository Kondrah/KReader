package com.kreader.ui.components

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Short Portuguese relative time ("agora", "há 5 min", "ontem", "12 de mar."), matching the app's language. */
fun relativeTime(time: Long, now: Long = System.currentTimeMillis()): String {
    val diff = (now - time).coerceAtLeast(0)
    val min = diff / 60_000
    val hours = min / 60
    val days = hours / 24
    return when {
        min < 1 -> "agora"
        min < 60 -> "há $min min"
        hours < 24 -> "há $hours h"
        days < 2 -> "ontem"
        days < 7 -> "há $days dias"
        else -> SimpleDateFormat("d 'de' MMM 'de' yyyy", Locale.forLanguageTag("pt-BR")).format(Date(time))
    }
}
