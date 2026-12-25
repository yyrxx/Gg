package com.example.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.graphics.Color
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.log10
import kotlin.math.pow

object FormatUtils {

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        val pattern = if (digitGroups == 0) "#,##0" else "#,##0.0"
        return "${DecimalFormat(pattern).format(value)} ${units[digitGroups]}"
    }

    fun formatShortDate(isoDate: String?): String {
        if (isoDate.isNullOrBlank()) return "-"
        return isoDate.substringBefore("T")
    }

    fun formatRelativeDate(isoDate: String?, isArabic: Boolean): String {
        if (isoDate.isNullOrBlank()) return "-"
        return runCatching {
            val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed = parser.parse(isoDate) ?: return@runCatching formatShortDate(isoDate)
            val diffMs = (System.currentTimeMillis() - parsed.time).coerceAtLeast(0L)
            val minutes = diffMs / 60_000L
            val hours = minutes / 60L
            val days = hours / 24L
            val months = days / 30L
            val years = days / 365L

            if (isArabic) {
                when {
                    minutes < 1 -> "الآن"
                    minutes < 60 -> "منذ $minutes د"
                    hours < 24 -> "منذ $hours س"
                    days < 30 -> "منذ $days ي"
                    months < 12 -> "منذ $months ش"
                    else -> "منذ $years سنة"
                }
            } else {
                when {
                    minutes < 1 -> "just now"
                    minutes < 60 -> "${minutes}m ago"
                    hours < 24 -> "${hours}h ago"
                    days < 30 -> "${days}d ago"
                    months < 12 -> "${months}mo ago"
                    else -> "${years}y ago"
                }
            }
        }.getOrElse { formatShortDate(isoDate) }
    }

    fun formatCompactCount(count: Int): String {
        return when {
            count >= 1_000_000 -> "${DecimalFormat("#,##0.#").format(count / 1_000_000.0)}M"
            count >= 1_000 -> "${DecimalFormat("#,##0.#").format(count / 1_000.0)}k"
            else -> count.toString()
        }
    }

    fun languageColor(language: String?): Color {
        return when (language?.trim()?.lowercase(Locale.US)) {
            "kotlin" -> Color(0xFFA97BFF)
            "java" -> Color(0xFFB07219)
            "python" -> Color(0xFF3572A5)
            "javascript" -> Color(0xFFF1E05A)
            "typescript" -> Color(0xFF3178C6)
            "swift" -> Color(0xFFF05138)
            "dart" -> Color(0xFF00B4AB)
            "go" -> Color(0xFF00ADD8)
            "rust" -> Color(0xFFDEA584)
            "c++" -> Color(0xFFF34B7D)
            "c" -> Color(0xFF7A869A)
            "c#" -> Color(0xFF178600)
            "html" -> Color(0xFFE34C26)
            "css" -> Color(0xFF563D7C)
            "scss" -> Color(0xFFC6538C)
            "php" -> Color(0xFF4F5D95)
            "ruby" -> Color(0xFFCC342D)
            "shell", "bash" -> Color(0xFF89E051)
            "vue" -> Color(0xFF41B883)
            "json" -> Color(0xFF22D3EE)
            "xml" -> Color(0xFF0060AC)
            else -> Color(0xFF64748B)
        }
    }

    fun openExternalUrl(context: Context, url: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openEmail(context: Context, email: String, subject: String): Boolean {
        return runCatching {
            val uri = Uri.parse("mailto:$email?subject=${Uri.encode(subject)}")
            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
