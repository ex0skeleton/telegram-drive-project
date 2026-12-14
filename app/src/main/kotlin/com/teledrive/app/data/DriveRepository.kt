package com.teledrive.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.teledrive.app.data.local.DriveDatabase
import com.teledrive.app.data.model.BreadcrumbItem
import com.teledrive.app.data.model.DriveNode
import com.teledrive.app.data.model.SortDirection
import com.teledrive.app.data.model.SortField
import com.teledrive.app.data.model.TransferDirection
import com.teledrive.app.data.model.TransferStatus
import com.teledrive.app.data.model.TransferTask
import com.teledrive.app.security.ChunkedCrypto
import com.teledrive.app.security.KeystoreVault
import com.teledrive.app.security.PassphraseKdf
import com.teledrive.app.telegram.AuthState
import com.teledrive.app.telegram.LocalDemoGateway
import com.teledrive.app.telegram.RealTdlibGateway
import com.teledrive.app.telegram.TelegramGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

class DriveRepository(
  private val context: Context,
  val vault: KeystoreVault,
  val db: DriveDatabase,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val realGateway = RealTdlibGateway(context, vault)
  private val demoGateway = LocalDemoGateway(context)

  private val _activeGateway = MutableStateFlow<TelegramGateway>(
    if (vault.isDemoMode) demoGateway else realGateway,
  )

  val activeGateway: TelegramGateway
    get() = _activeGateway.value

  @OptIn(ExperimentalCoroutinesApi::class)
  val authState: StateFlow<AuthState> =
    _activeGateway
      .flatMapLatest { it.authState }
      .stateIn(scope, SharingStarted.Eagerly, _activeGateway.value.authState.value)

  private val _transfers = MutableStateFlow<List<TransferTask>>(emptyList())
  val transfers: StateFlow<List<TransferTask>> = _transfers.asStateFlow()

  private val previewCacheDir = File(context.cacheDir, "decrypted_previews").apply { mkdirs() }

  init {
    scope.launch {
      realGateway.authState.collect { state ->
        if (state is AuthState.Ready && db.countAllNodes() == 0) {
          runCatching { pullManifestFromCloud() }
        }
      }
    }
    if (!vault.isDemoMode && vault.apiId > 0 && vault.apiHash.isNotBlank()) {
      scope.launch {
        realGateway.start(vault.apiId, vault.apiHash)
      }
    }
  }

  suspend fun startTelegramLogin(apiId: Int, apiHash: String) {
    vault.isDemoMode = false
    _activeGateway.value = realGateway
    realGateway.start(apiId, apiHash)
  }

  suspend fun enterDemoMode() {
    vault.isDemoMode = true
    _activeGateway.value = demoGateway
    demoGateway.enterDemoMode()
    seedDemoDriveIfEmpty()
  }

  suspend fun submitPhoneNumber(phone: String) = activeGateway.submitPhoneNumber(phone)
  suspend fun submitAuthCode(code: String) = activeGateway.submitAuthCode(code)
  suspend fun submitPassword(password: String) = activeGateway.submitPassword(password)

  suspend fun logOut() {
    activeGateway.logOut()
    _activeGateway.value = realGateway
    vault.isDemoMode = false
  }

  fun observeChildren(
    parentId: String?,
    sortField: SortField,
    sortDirection: SortDirection,
  ): Flow<List<DriveNode>> = db.observeChildren(parentId, sortField, sortDirection)

  fun observeStarred(): Flow<List<DriveNode>> = db.observeStarred()
  fun observeTrashed(): Flow<List<DriveNode>> = db.observeTrashed()
  fun observeMedia(): Flow<List<DriveNode>> = db.observeMedia()

  fun getBreadcrumbs(folderId: String?): List<BreadcrumbItem> = db.getBreadcrumbs(folderId)
  fun getAllFolders(excludeSubtreeOfId: String? = null): List<DriveNode> {
    val excluded = excludeSubtreeOfId?.let { db.collectSubtreeIds(it).toSet() } ?: emptySet()
    return db.getAllFolders(excluded)
  }

  fun search(query: String): List<DriveNode> = db.search(query)
  fun getTotalUsedBytes(): Long = db.getTotalUsedBytes()
  fun getFolderStats(folderId: String?): Pair<Int, Long> = db.getFolderStats(folderId)

  suspend fun createFolder(parentId: String?, name: String): DriveNode =
    withContext(Dispatchers.IO) {
      val clean = name.trim().ifEmpty { "New Folder" }
      val node =
        DriveNode(
          id = UUID.randomUUID().toString(),
          parentId = parentId,
          name = clean,
          isFolder = true,
        )
      db.upsert(node)
      syncManifestAsync()
      node
    }

  suspend fun renameNode(id: String, newName: String) =
    withContext(Dispatchers.IO) {
      db.rename(id, newName)
      syncManifestAsync()
    }

  suspend fun moveNode(id: String, newParentId: String?): Boolean =
    withContext(Dispatchers.IO) {
      val moved = db.move(id, newParentId)
      if (moved) syncManifestAsync()
      moved
    }

  suspend fun toggleStar(node: DriveNode) =
    withContext(Dispatchers.IO) {
      db.setStarred(node.id, !node.isStarred)
      syncManifestAsync()
    }

  suspend fun moveToTrash(node: DriveNode) =
    withContext(Dispatchers.IO) {
      db.setTrashed(node.id, true)
      syncManifestAsync()
    }

  suspend fun restoreFromTrash(node: DriveNode) =
    withContext(Dispatchers.IO) {
      db.setTrashed(node.id, false)
      syncManifestAsync()
    }

  suspend fun deleteForever(node: DriveNode) =
    withContext(Dispatchers.IO) {
      val deleted = db.deleteForever(node.id)
      for (item in deleted) {
        if (!item.isFolder) {
          activeGateway.deleteRemoteNode(item)
          item.localCachedPath?.let { File(it).delete() }
          File(previewCacheDir, "${item.id}_${item.name}").delete()
        }
      }
      syncManifestAsync()
    }

  suspend fun uploadContentUri(
    uri: Uri,
    parentId: String?,
    encrypt: Boolean = vault.encryptionByDefault,
  ): DriveNode = withContext(Dispatchers.IO) {
    val (displayName, reportedSize, mimeType) = queryUriMetadata(uri)
    val nodeId = UUID.randomUUID().toString()
    val taskId = UUID.randomUUID().toString()
    val tempRaw = File(context.cacheDir, "up_raw_$nodeId")
    val tempUpload = File(context.cacheDir, "up_send_$nodeId")

    upsertTransfer(
      TransferTask(
        id = taskId,
        nodeId = nodeId,
        fileName = displayName,
        direction = TransferDirection.UPLOAD,
        totalBytes = reportedSize,
        status = TransferStatus.RUNNING,
      ),
    )

    try {
      context.contentResolver.openInputStream(uri)?.use { input ->
        FileOutputStream(tempRaw).use { output -> input.copyTo(output, bufferSize = 256 * 1024) }
      } ?: error("Could not read selected file")

      val actualSize = tempRaw.length()
      var encFileIdHex: String? = null
      val fileToSend: File

      if (encrypt) {
        val encFileId = ChunkedCrypto.newFileId()
        encFileIdHex = encFileId.joinToString("") { "%02x".format(it) }
        FileInputStream(tempRaw).use { fis ->
          BufferedOutputStream(FileOutputStream(tempUpload), 256 * 1024).use { bos ->
            ChunkedCrypto.encryptStream(
              input = fis,
              output = bos,
              originalSize = actualSize,
              masterKey = vault.getActiveVaultKey(),
              fileId = encFileId,
            )
          }
        }
        fileToSend = tempUpload
      } else {
        fileToSend = tempRaw
      }

      val uploaded =
        activeGateway.uploadFile(
          localFile = fileToSend,
          displayName = if (encrypt) "$displayName.tdrv" else displayName,
          mimeType = if (encrypt) "application/octet-stream" else mimeType,
          caption = "TeleDrive:$nodeId:$displayName",
          onProgress = { transferred, total, speed ->
            upsertTransfer(
              TransferTask(
                id = taskId,
                nodeId = nodeId,
                fileName = displayName,
                direction = TransferDirection.UPLOAD,
                transferredBytes = transferred,
                totalBytes = maxOf(total, actualSize),
                speedBytesPerSec = speed,
                status = TransferStatus.RUNNING,
              ),
            )
          },
        )

      val node =
        DriveNode(
          id = nodeId,
          parentId = parentId,
          name = displayName,
          isFolder = false,
          mimeType = mimeType,
          sizeBytes = actualSize,
          isEncrypted = encrypt,
          encryptedFileIdHex = encFileIdHex,
          telegramChatId = uploaded.chatId,
          telegramMessageId = uploaded.messageId,
          telegramFileId = uploaded.fileId,
          telegramRemoteFileId = uploaded.remoteFileId,
          telegramThumbnailFileId = uploaded.thumbnailFileId,
          partMessageIds = uploaded.partMessageIds,
        )
      db.upsert(node)
      upsertTransfer(
        TransferTask(
          id = taskId,
          nodeId = nodeId,
          fileName = displayName,
          direction = TransferDirection.UPLOAD,
          transferredBytes = actualSize,
          totalBytes = actualSize,
          speedBytesPerSec = 0L,
          status = TransferStatus.COMPLETED,
        ),
      )
      syncManifestAsync()
      node
    } catch (t: Throwable) {
      upsertTransfer(
        TransferTask(
          id = taskId,
          nodeId = nodeId,
          fileName = displayName,
          direction = TransferDirection.UPLOAD,
          totalBytes = reportedSize,
          status = TransferStatus.FAILED,
          errorMessage = t.message ?: "Upload failed",
        ),
      )
      throw t
    } finally {
      tempRaw.delete()
      tempUpload.delete()
    }
  }

  suspend fun downloadNodeToFile(node: DriveNode, destination: File): File =
    withContext(Dispatchers.IO) {
      val taskId = UUID.randomUUID().toString()
      upsertTransfer(
        TransferTask(
          id = taskId,
          nodeId = node.id,
          fileName = node.name,
          direction = TransferDirection.DOWNLOAD,
          totalBytes = node.sizeBytes,
          status = TransferStatus.RUNNING,
        ),
      )
      try {
        val tempEnc = File(context.cacheDir, "dl_enc_${node.id}")
        val target = if (node.isEncrypted) tempEnc else destination
        activeGateway.downloadFile(node, target) { transferred, total, speed ->
          upsertTransfer(
            TransferTask(
              id = taskId,
              nodeId = node.id,
              fileName = node.name,
              direction = TransferDirection.DOWNLOAD,
              transferredBytes = transferred,
              totalBytes = maxOf(total, node.sizeBytes),
              speedBytesPerSec = speed,
              status = TransferStatus.RUNNING,
            ),
          )
        }
        if (node.isEncrypted) {
          destination.parentFile?.mkdirs()
          FileInputStream(tempEnc).use { fis ->
            BufferedOutputStream(FileOutputStream(destination), 256 * 1024).use { bos ->
              ChunkedCrypto.decryptStream(fis, bos, vault.getActiveVaultKey())
            }
          }
          tempEnc.delete()
        }
        upsertTransfer(
          TransferTask(
            id = taskId,
            nodeId = node.id,
            fileName = node.name,
            direction = TransferDirection.DOWNLOAD,
            transferredBytes = destination.length(),
            totalBytes = destination.length(),
            status = TransferStatus.COMPLETED,
          ),
        )
        destination
      } catch (t: Throwable) {
        upsertTransfer(
          TransferTask(
            id = taskId,
            nodeId = node.id,
            fileName = node.name,
            direction = TransferDirection.DOWNLOAD,
            totalBytes = node.sizeBytes,
            status = TransferStatus.FAILED,
            errorMessage = t.message ?: "Download failed",
          ),
        )
        throw t
      }
    }

  suspend fun preparePreviewFile(node: DriveNode): File =
    withContext(Dispatchers.IO) {
      val cached = File(previewCacheDir, "${node.id}_${node.name}")
      if (cached.exists() && cached.length() == node.sizeBytes) {
        return@withContext cached
      }
      downloadNodeToFile(node, cached)
    }

  suspend fun generatePrivateLink(node: DriveNode): String =
    withContext(Dispatchers.IO) {
      val link = activeGateway.getOrCreatePrivateLink(node)
      db.upsert(node.copy(privateLink = link, updatedAt = System.currentTimeMillis()))
      syncManifestAsync()
      link
    }

  suspend fun generatePublicLink(node: DriveNode, channelUsername: String): String =
    withContext(Dispatchers.IO) {
      val result = activeGateway.createPublicLink(node, channelUsername)
      db.upsert(
        node.copy(
          publicLink = result.publicLink,
          publicChatId = result.publicChatId,
          publicMessageId = result.publicMessageId,
          updatedAt = System.currentTimeMillis(),
        ),
      )
      syncManifestAsync()
      result.publicLink
    }

  suspend fun revokePublicLink(node: DriveNode) =
    withContext(Dispatchers.IO) {
      activeGateway.revokePublicLink(node)
      db.upsert(
        node.copy(
          publicLink = null,
          publicChatId = null,
          publicMessageId = null,
          updatedAt = System.currentTimeMillis(),
        ),
      )
      syncManifestAsync()
    }

  fun buildPerFileSharePasskey(node: DriveNode): String? {
    val hex = node.encryptedFileIdHex ?: return null
    val fileId = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    val derived = ChunkedCrypto.deriveFileKey(vault.getActiveVaultKey(), fileId)
    return PassphraseKdf.encodeShareKey(derived)
  }

  suspend fun pullManifestFromCloud(): Boolean =
    withContext(Dispatchers.IO) {
      val remote = activeGateway.pullManifest() ?: return@withContext false
      db.replaceAllFromManifest(remote)
      true
    }

  private fun syncManifestAsync() {
    scope.launch {
      runCatching { activeGateway.pushManifest(db.exportManifest()) }
    }
  }

  private fun upsertTransfer(task: TransferTask) {
    _transfers.update { list ->
      val idx = list.indexOfFirst { it.id == task.id }
      if (idx >= 0) list.toMutableList().apply { set(idx, task) } else listOf(task) + list
    }
  }

  fun clearCompletedTransfers() {
    _transfers.update { list ->
      list.filter { it.status == TransferStatus.RUNNING || it.status == TransferStatus.QUEUED }
    }
  }

  private fun queryUriMetadata(uri: Uri): Triple<String, Long, String> {
    var name = "file_${System.currentTimeMillis()}"
    var size = 0L
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (nameIdx >= 0) cursor.getString(nameIdx)?.let { name = it }
        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
      }
    }
    val mime =
      context.contentResolver.getType(uri)
        ?: MimeTypeMap.getSingleton()
          .getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        ?: "application/octet-stream"
    return Triple(name, size, mime)
  }

  /**
   * Seeds realistic navigable parent-child folders + an encrypted high-res PNG and playable MP4
   * inside Demo Mode so the user can test folder navigation, encryption, instant video streaming,
   * pinch-to-zoom photo preview, and sharing immediately.
   */
  suspend fun seedDemoDriveIfEmpty() = withContext(Dispatchers.IO) {
    if (db.countAllNodes() > 0) return@withContext

    val workId = UUID.randomUUID().toString()
    val mediaId = UUID.randomUUID().toString()
    val photosSubId = UUID.randomUUID().toString()
    val videosSubId = UUID.randomUUID().toString()
    val docsSubId = UUID.randomUUID().toString()

    db.upsert(DriveNode(id = workId, parentId = null, name = "Work & Projects", isFolder = true, isStarred = true))
    db.upsert(DriveNode(id = mediaId, parentId = null, name = "Media Vault", isFolder = true, isStarred = true))
    db.upsert(DriveNode(id = photosSubId, parentId = mediaId, name = "Photos 2026", isFolder = true))
    db.upsert(DriveNode(id = videosSubId, parentId = mediaId, name = "Videos 4K", isFolder = true))
    db.upsert(DriveNode(id = docsSubId, parentId = workId, name = "Security Specs", isFolder = true))

    // Generate sample PNG photo & upload encrypted
    val samplePng = File(context.cacheDir, "sample_horizon.png")
    createSamplePng(samplePng)
    uploadSampleLocalFile(samplePng, photosSubId, "Mountain_Horizon.png", "image/png", encrypt = true)
    samplePng.delete()

    // Generate sample playable MP4 video & upload encrypted
    val sampleMp4 = File(context.cacheDir, "sample_stream.mp4")
    if (createSampleMp4(sampleMp4)) {
      uploadSampleLocalFile(sampleMp4, videosSubId, "TeleDrive_FastStream_Demo.mp4", "video/mp4", encrypt = true)
      sampleMp4.delete()
    }

    // Generate sample text specification document
    val sampleTxt = File(context.cacheDir, "TeleDrive_Architecture.txt")
    sampleTxt.writeText(
      "TeleDrive Cloud Architecture\n" +
        "- Zero-Knowledge Chunked AES-256-GCM (1 MiB seekable chunks)\n" +
        "- TDLib Priority 32 unthrottled transfers & 4 MiB progressive video read-ahead\n" +
        "- Hardware AndroidKeyStore master key wrapping\n",
    )
    uploadSampleLocalFile(sampleTxt, docsSubId, "TeleDrive_Architecture.txt", "text/plain", encrypt = true)
    sampleTxt.delete()
  }

  private suspend fun uploadSampleLocalFile(
    rawFile: File,
    parentId: String?,
    displayName: String,
    mimeType: String,
    encrypt: Boolean,
  ) {
    val nodeId = UUID.randomUUID().toString()
    val actualSize = rawFile.length()
    val toSend = File(context.cacheDir, "seed_$nodeId")
    var encHex: String? = null
    if (encrypt) {
      val fid = ChunkedCrypto.newFileId()
      encHex = fid.joinToString("") { "%02x".format(it) }
      FileInputStream(rawFile).use { fis ->
        FileOutputStream(toSend).use { fos ->
          ChunkedCrypto.encryptStream(fis, fos, actualSize, vault.getActiveVaultKey(), fid)
        }
      }
    } else {
      rawFile.copyTo(toSend, overwrite = true)
    }
    val uploaded = demoGateway.uploadFile(toSend, displayName, mimeType, displayName) { _, _, _ -> }
    toSend.delete()
    db.upsert(
      DriveNode(
        id = nodeId,
        parentId = parentId,
        name = displayName,
        isFolder = false,
        mimeType = mimeType,
        sizeBytes = actualSize,
        isEncrypted = encrypt,
        encryptedFileIdHex = encHex,
        telegramChatId = uploaded.chatId,
        telegramMessageId = uploaded.messageId,
        telegramFileId = uploaded.fileId,
        telegramRemoteFileId = uploaded.remoteFileId,
        privateLink = "https://t.me/c/1999999999/${uploaded.messageId}",
      ),
    )
  }

  private fun createSamplePng(dest: File) {
    val bmp = Bitmap.createBitmap(800, 500, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val bgPaint = Paint().apply { color = Color.rgb(16, 42, 76) }
    canvas.drawRect(0f, 0f, 800f, 500f, bgPaint)
    val accent = Paint().apply { color = Color.rgb(56, 189, 248); isAntiAlias = true }
    canvas.drawCircle(620f, 130f, 65f, accent)
    val textPaint = Paint().apply {
      color = Color.WHITE
      textSize = 42f
      isAntiAlias = true
    }
    canvas.drawText("TeleDrive Zero-Knowledge Vault", 60f, 260f, textPaint)
    textPaint.textSize = 26f
    textPaint.color = Color.rgb(148, 163, 184)
    canvas.drawText("Encrypted AES-256-GCM • Instant Preview", 60f, 310f, textPaint)
    FileOutputStream(dest).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
    bmp.recycle()
  }

  private fun createSampleMp4(dest: File): Boolean = runCatching {
    val width = 320
    val height = 240
    val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
      setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
      setInteger(MediaFormat.KEY_BIT_RATE, 400_000)
      setInteger(MediaFormat.KEY_FRAME_RATE, 15)
      setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
    }
    val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    codec.start()
    val muxer = MediaMuxer(dest.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    var trackIndex = -1
    var muxerStarted = false
    val bufferInfo = MediaCodec.BufferInfo()
    val frameCount = 30
    val yuvSize = width * height * 3 / 2

    try {
      for (i in 0..frameCount) {
        val inIdx = codec.dequeueInputBuffer(10_000)
        if (inIdx >= 0) {
          val inBuf = codec.getInputBuffer(inIdx)!!
          inBuf.clear()
          if (i == frameCount) {
            codec.queueInputBuffer(inIdx, 0, 0, i * 66_666L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
          } else {
            val frameData = ByteArray(yuvSize) { ((i * 8) % 200 + 30).toByte() }
            inBuf.put(frameData, 0, minOf(frameData.size, inBuf.remaining()))
            codec.queueInputBuffer(inIdx, 0, frameData.size, i * 66_666L, 0)
          }
        }
        var outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
        while (outIdx >= 0 || outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
          if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            trackIndex = muxer.addTrack(codec.outputFormat)
            muxer.start()
            muxerStarted = true
          } else if (outIdx >= 0) {
            val outBuf = codec.getOutputBuffer(outIdx)!!
            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0 && muxerStarted) {
              outBuf.position(bufferInfo.offset)
              outBuf.limit(bufferInfo.offset + bufferInfo.size)
              muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
            }
            codec.releaseOutputBuffer(outIdx, false)
          }
          outIdx = codec.dequeueOutputBuffer(bufferInfo, 0)
        }
      }
    } finally {
      runCatching { codec.stop() }
      runCatching { codec.release() }
      if (muxerStarted) runCatching { muxer.stop() }
      runCatching { muxer.release() }
    }
    dest.exists() && dest.length() > 100
  }.getOrDefault(false)
}
