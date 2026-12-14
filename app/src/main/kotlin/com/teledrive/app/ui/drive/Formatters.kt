package com.teledrive.app.ui.drive

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object Formatters {
  fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val exp = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceAtMost(4)
    val prefix = "KMGT"[exp - 1]
    val value = bytes / 1024.0.pow(exp.toDouble())
    return String.format(Locale.US, "%.1f %sB", value, prefix)
  }

  fun formatSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return "Max speed"
    return "${formatBytes(bytesPerSec)}/s"
  }

  fun formatDate(timestampMs: Long): String {
    val sdf = SimpleDateFormat("MMM d, yyyy", Locale.US)
    return sdf.format(Date(timestampMs))
  }
}
