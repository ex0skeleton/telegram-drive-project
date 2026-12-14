package com.teledrive.app.telegram

import android.content.Context
import com.teledrive.app.data.model.DriveManifest
import com.teledrive.app.data.model.DriveNode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import kotlin.random.Random

/**
 * Local offline/sandbox gateway mirroring Telegram's behavior so users and automated tests
 * can exercise folder navigation, AES-256-GCM encryption, instant media streaming, and sharing
 * flows before signing into a live Telegram account.
 */
class LocalDemoGateway(private val context: Context) : TelegramGateway {
  private val storageDir = File(context.filesDir, "demo_cloud_blobs").apply { mkdirs() }
  private val _authState = MutableStateFlow<AuthState>(AuthState.DemoMode)
  override val authState: StateFlow<AuthState> = _authState.asStateFlow()

  override suspend fun start(apiId: Int, apiHash: String) {
    _authState.value = AuthState.DemoMode
  }

  override suspend fun enterDemoMode() {
    _authState.value = AuthState.DemoMode
  }

  override suspend fun submitPhoneNumber(phone: String) {}
  override suspend fun submitAuthCode(code: String) {}
  override suspend fun submitPassword(password: String) {}

  override suspend fun logOut() {
    _authState.value = AuthState.NeedsApiKeys
  }

  override fun maxSingleFileBytes(): Long = 2000L * 1024L * 1024L

  override suspend fun uploadFile(
    localFile: File,
    displayName: String,
    mimeType: String,
    caption: String,
    onProgress: (Long, Long, Long) -> Unit,
  ): UploadedTelegramFile {
    val total = localFile.length()
    val blobId = Random.nextInt(10000, 999999)
    val msgId = System.currentTimeMillis()
    val dest = File(storageDir, "blob_$blobId")
    localFile.copyTo(dest, overwrite = true)
    onProgress(total, total, 85_000_000L)
    delay(60)
    return UploadedTelegramFile(
      chatId = -1001999999999L,
      messageId = msgId,
      fileId = blobId,
      remoteFileId = "demo_remote_$blobId",
      thumbnailFileId = null,
    )
  }

  override suspend fun downloadFile(
    node: DriveNode,
    destination: File,
    onProgress: (Long, Long, Long) -> Unit,
  ): File {
    val src = locateBlob(node)
    destination.parentFile?.mkdirs()
    src.copyTo(destination, overwrite = true)
    onProgress(destination.length(), destination.length(), 110_000_000L)
    return destination
  }

  override suspend fun downloadRange(
    node: DriveNode,
    offset: Long,
    length: Long,
    readAheadBytes: Long,
  ): File = locateBlob(node)

  private fun locateBlob(node: DriveNode): File {
    node.telegramFileId?.let { id ->
      val f = File(storageDir, "blob_$id")
      if (f.exists()) return f
    }
    node.localCachedPath?.let { p ->
      val f = File(p)
      if (f.exists()) return f
    }
    error("Local preview blob missing for ${node.name}")
  }

  override suspend fun getOrCreatePrivateLink(node: DriveNode): String {
    val msgId = node.telegramMessageId ?: 1001L
    return "https://t.me/c/1999999999/$msgId"
  }

  override suspend fun createPublicLink(
    node: DriveNode,
    publicChannelUsername: String,
  ): PublicShareResult {
    val clean = publicChannelUsername.trim().removePrefix("@").ifBlank { "teledrive_share" }
    val msgId = System.currentTimeMillis() % 100000L + 100L
    return PublicShareResult(
      publicLink = "https://t.me/$clean/$msgId",
      publicChatId = -1002888888888L,
      publicMessageId = msgId,
    )
  }

  override suspend fun revokePublicLink(node: DriveNode) {}

  override suspend fun deleteRemoteNode(node: DriveNode) {
    node.telegramFileId?.let { File(storageDir, "blob_$it").delete() }
  }

  override suspend fun pushManifest(manifest: DriveManifest) {}
  override suspend fun pullManifest(): DriveManifest? = null
}
