package com.teledrive.app.data.model

enum class TransferDirection {
  UPLOAD,
  DOWNLOAD,
}

enum class TransferStatus {
  QUEUED,
  RUNNING,
  COMPLETED,
  FAILED,
  CANCELLED,
}

data class TransferTask(
  val id: String,
  val nodeId: String,
  val fileName: String,
  val direction: TransferDirection,
  val transferredBytes: Long = 0L,
  val totalBytes: Long = 0L,
  val speedBytesPerSec: Long = 0L,
  val status: TransferStatus = TransferStatus.QUEUED,
  val errorMessage: String? = null,
  val createdAt: Long = System.currentTimeMillis(),
) {
  val progressFraction: Float
    get() = if (totalBytes <= 0L) 0f else (transferredBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
}
