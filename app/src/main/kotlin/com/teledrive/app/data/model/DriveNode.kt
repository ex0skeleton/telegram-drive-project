package com.teledrive.app.data.model

import kotlinx.serialization.Serializable

@Serializable
data class DriveNode(
  val id: String,
  val parentId: String? = null,
  val name: String,
  val isFolder: Boolean,
  val mimeType: String = if (isFolder) MIME_FOLDER else "application/octet-stream",
  val sizeBytes: Long = 0L,
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = createdAt,
  val isStarred: Boolean = false,
  val isTrashed: Boolean = false,
  val trashedAt: Long? = null,
  val isEncrypted: Boolean = false,
  val encryptedFileIdHex: String? = null,
  val encryptedChunkSize: Int = 1024 * 1024,
  val telegramChatId: Long? = null,
  val telegramMessageId: Long? = null,
  val telegramFileId: Int? = null,
  val telegramRemoteFileId: String? = null,
  val telegramThumbnailFileId: Int? = null,
  val privateLink: String? = null,
  val publicLink: String? = null,
  val publicChatId: Long? = null,
  val publicMessageId: Long? = null,
  val localCachedPath: String? = null,
  val partMessageIds: List<Long> = emptyList(),
) {
  val isImage: Boolean
    get() = !isFolder && mimeType.startsWith("image/", ignoreCase = true)

  val isVideo: Boolean
    get() = !isFolder && mimeType.startsWith("video/", ignoreCase = true)

  val isAudio: Boolean
    get() = !isFolder && mimeType.startsWith("audio/", ignoreCase = true)

  companion object {
    const val MIME_FOLDER = "vnd.android.document/directory"
    const val ROOT_ID = "root"
  }
}

@Serializable
data class DriveManifest(
  val version: Int = 1,
  val updatedAt: Long = System.currentTimeMillis(),
  val nodes: List<DriveNode>,
)

enum class SortField {
  NAME,
  DATE,
  SIZE,
  TYPE,
}

enum class SortDirection {
  ASC,
  DESC,
}

enum class ViewMode {
  LIST,
  GRID,
}

data class BreadcrumbItem(
  val id: String?,
  val name: String,
)
