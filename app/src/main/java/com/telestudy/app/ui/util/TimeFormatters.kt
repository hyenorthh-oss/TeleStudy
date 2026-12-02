package com.telestudy.app.ui.util

object TimeFormatters {

    fun formatDurationSeconds(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val minutes = ((safe % 3600L) / 60L).toInt()
        val seconds = (safe % 60L).toInt()
        return buildString(8) {
            if (hours > 0L) {
                append(hours)
                append(':')
            }
            appendTwoDigits(minutes)
            append(':')
            appendTwoDigits(seconds)
        }
    }

    fun formatTimestampMs(ms: Long): String = formatDurationSeconds(ms.coerceAtLeast(0L) / 1000L)

    fun formatHoursMinutes(totalSeconds: Long): String {
        val safeMinutes = (totalSeconds.coerceAtLeast(0L)) / 60L
        val hours = safeMinutes / 60L
        val minutes = safeMinutes % 60L
        return if (hours > 0L) {
            "${hours}h ${minutes}m"
        } else {
            "${minutes}m"
        }
    }

    fun formatTimerClock(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val minutes = ((safe % 3600L) / 60L).toInt()
        val seconds = (safe % 60L).toInt()
        return buildString(8) {
            if (hours > 0L) {
                if (hours < 10L) append('0')
                append(hours)
                append(':')
            }
            appendTwoDigits(minutes)
            append(':')
            appendTwoDigits(seconds)
        }
    }

    private fun StringBuilder.appendTwoDigits(value: Int) {
        if (value < 10) append('0')
        append(value)
    }
}
