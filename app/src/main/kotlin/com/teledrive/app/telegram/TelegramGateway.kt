package com.teledrive.app.telegram

import com.teledrive.app.data.model.DriveManifest
import com.teledrive.app.data.model.DriveNode
import kotlinx.coroutines.flow.StateFlow
import java.io.File

sealed interface AuthState {
  data object NeedsApiKeys : AuthState
  data class Connecting(val step: String = "Connecting securely via TDLib...") : AuthState
  data object WaitPhoneNumber : AuthState
  data class WaitCode(val codeInfoHint: String = "") : AuthState
  data class WaitPassword(val hint: String = "") : AuthState
  data class Ready(
    val userId: Long,
    val displayName: String,
    val isPremium: Boolean,
    val driveChatId: Long,
  ) : AuthState
  data object DemoMode : AuthState
  data class Error(val message: String) : AuthState
}

data class UploadedTelegramFile(
  val chatId: Long,
  val messageId: Long,
  val fileId: Int,
  val remoteFileId: String,
  val thumbnailFileId: Int?,
  val partMessageIds: List<Long> = emptyList(),
)

data class PublicShareResult(
  val publicLink: String,
  val publicChatId: Long,
  val publicMessageId: Long,
)

interface TelegramGateway {
  val authState: StateFlow<AuthState>

  suspend fun start(apiId: Int, apiHash: String)
  suspend fun enterDemoMode()
  suspend fun submitPhoneNumber(phone: String)
  suspend fun submitAuthCode(code: String)
  suspend fun submitPassword(password: String)
  suspend fun logOut()

  /**
   * Max Telegram single-file limit (2 GiB free, 4 GiB Premium).
   */
  fun maxSingleFileBytes(): Long

  /**
   * Uploads a local file (already encrypted if encryption was requested) to the user's private
   * TeleDrive channel at priority 32 (maximum allowed speed, zero artificial throttling).
   */
  suspend fun uploadFile(
    localFile: File,
    displayName: String,
    mimeType: String,
    caption: String,
    onProgress: (transferredBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit,
  ): UploadedTelegramFile

  /**
   * Downloads a full file from Telegram at priority 32 (no client cap) into [destination].
   */
  suspend fun downloadFile(
    node: DriveNode,
    destination: File,
    onProgress: (transferredBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit,
  ): File

  /**
   * Ensures at least [offset + length] bytes (or [length] bytes starting at [offset]) are downloaded
   * locally in TDLib's cache at priority 32, returning the local backing file path once those bytes exist.
   * Used for zero-buffering progressive video/audio streaming and instant seeking.
   */
  suspend fun downloadRange(
    node: DriveNode,
    offset: Long,
    length: Long,
    readAheadBytes: Long = 4L * 1024L * 1024L,
  ): File

  suspend fun getOrCreatePrivateLink(node: DriveNode): String
  suspend fun createPublicLink(node: DriveNode, publicChannelUsername: String): PublicShareResult
  suspend fun revokePublicLink(node: DriveNode)
  suspend fun deleteRemoteNode(node: DriveNode)

  suspend fun pushManifest(manifest: DriveManifest)
  suspend fun pullManifest(): DriveManifest?
}
