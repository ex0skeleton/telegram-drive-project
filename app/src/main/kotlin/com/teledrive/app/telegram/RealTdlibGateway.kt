package com.teledrive.app.telegram

import android.content.Context
import android.os.Build
import com.teledrive.app.data.model.DriveManifest
import com.teledrive.app.data.model.DriveNode
import com.teledrive.app.security.KeystoreVault
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Production TDLib gateway configured for maximum transfer speed (priority 32, zero client throttling),
 * encrypted local TDLib SQLite DB, FloodWait resilience, and automated Drive channel sync.
 */
class RealTdlibGateway(
  private val context: Context,
  private val vault: KeystoreVault,
) : TelegramGateway {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

  private val _authState = MutableStateFlow<AuthState>(
    if (vault.isDemoMode) AuthState.DemoMode
    else if (vault.apiId <= 0 || vault.apiHash.isBlank()) AuthState.NeedsApiKeys
    else AuthState.Connecting("Restoring Telegram session..."),
  )
  override val authState: StateFlow<AuthState> = _authState.asStateFlow()

  private val startMutex = Mutex()
  private val fileUpdates = MutableSharedFlow<TdApi.File>(extraBufferCapacity = 256)
  private val sendSucceeded = MutableSharedFlow<TdApi.UpdateMessageSendSucceeded>(extraBufferCapacity = 64)
  private val sendFailed = MutableSharedFlow<TdApi.UpdateMessageSendFailed>(extraBufferCapacity = 64)

  @Volatile private var client: Client? = null
  @Volatile private var currentApiId: Int = vault.apiId
  @Volatile private var currentApiHash: String = vault.apiHash
  @Volatile private var isUserPremium: Boolean = false
  @Volatile private var activeDriveChatId: Long = vault.driveChatId ?: 0L

  override fun maxSingleFileBytes(): Long =
    if (isUserPremium) LIMIT_4_GIB else LIMIT_2_GIB

  override suspend fun start(apiId: Int, apiHash: String): Unit = withContext(Dispatchers.IO) {
    if (apiId <= 0 || apiHash.isBlank()) {
      vault.isDemoMode = false
      vault.apiId = 0
      vault.apiHash = ""
      currentApiId = 0
      currentApiHash = ""
      client?.let { c -> runCatching { c.send(TdApi.Close(), null) } }
      client = null
      _authState.value = AuthState.NeedsApiKeys
      return@withContext
    }

    startMutex.withLock {
      vault.isDemoMode = false
      vault.apiId = apiId
      vault.apiHash = apiHash
      currentApiId = apiId
      currentApiHash = apiHash

      _authState.value = AuthState.Connecting("Starting TDLib engine...")
      val existing = client
      if (existing == null) {
        createClient()
        return@withLock
      }

      val currentAuth = withTimeoutOrNull(8_000L) {
        runCatching { send(TdApi.GetAuthorizationState()) }.getOrNull()
      }
      if (currentAuth != null) {
        handleAuthorizationState(currentAuth)
      } else {
        runCatching { existing.send(TdApi.Close(), null) }
        client = null
        createClient()
      }
    }
  }

  override suspend fun enterDemoMode() {
    vault.isDemoMode = true
    _authState.value = AuthState.DemoMode
  }

  private fun createClient() {
    runCatching { Client.execute(TdApi.SetLogVerbosityLevel(1)) }
    val created =
      Client.create(
        { obj -> handleUpdate(obj) },
        { err -> _authState.value = AuthState.Error(err.message ?: "TDLib error") },
        { err -> _authState.value = AuthState.Error(err.message ?: "TDLib default error") },
      )
    client = created
  }

  private fun handleUpdate(obj: TdApi.Object) {
    when (obj) {
      is TdApi.UpdateAuthorizationState -> {
        scope.launch { handleAuthorizationState(obj.authorizationState) }
      }
      is TdApi.UpdateFile -> {
        fileUpdates.tryEmit(obj.file)
      }
      is TdApi.UpdateMessageSendSucceeded -> {
        sendSucceeded.tryEmit(obj)
      }
      is TdApi.UpdateMessageSendFailed -> {
        sendFailed.tryEmit(obj)
      }
    }
  }

  private suspend fun handleAuthorizationState(state: TdApi.AuthorizationState) {
    when (state) {
      is TdApi.AuthorizationStateWaitTdlibParameters -> {
        _authState.value = AuthState.Connecting("Configuring encrypted TDLib vault...")
        // Wait briefly if Client.create hasn't finished assigning the field yet
        var retries = 0
        while (client == null && retries < 20) {
          delay(25)
          retries++
        }
        val dbDir = File(context.filesDir, "tdlib_db").apply { mkdirs() }
        val filesDir = File(context.filesDir, "tdlib_files").apply { mkdirs() }
        val params =
          TdApi.SetTdlibParameters(
            false,
            dbDir.absolutePath,
            filesDir.absolutePath,
            vault.getOrCreateTdlibDbKey(),
            true,
            true,
            true,
            false,
            currentApiId,
            currentApiHash,
            Locale.getDefault().language.ifBlank { "en" },
            Build.MODEL ?: "Android",
            "Android ${Build.VERSION.RELEASE}",
            "1.0.2",
          )
        runCatching {
          withTimeout(15_000L) { send(params) }
        }.onFailure {
          _authState.value = AuthState.Error(it.message ?: "Failed to set TDLib parameters")
        }
      }
      is TdApi.AuthorizationStateWaitPhoneNumber -> {
        _authState.value = AuthState.WaitPhoneNumber
      }
      is TdApi.AuthorizationStateWaitCode -> {
        _authState.value = AuthState.WaitCode()
      }
      is TdApi.AuthorizationStateWaitPassword -> {
        _authState.value = AuthState.WaitPassword(state.passwordHint.orEmpty())
      }
      is TdApi.AuthorizationStateReady -> {
        onAuthorized()
      }
      is TdApi.AuthorizationStateClosed -> {
        client = null
        if (!vault.isDemoMode) {
          _authState.value = AuthState.NeedsApiKeys
        }
      }
    }
  }

  private suspend fun onAuthorized() {
    runCatching {
      _authState.value = AuthState.Connecting("Loading Telegram profile...")
      // Optional performance tuning; never fail or block authorization
      scope.launch {
        runCatching { send(TdApi.SetOption("use_storage_optimizer", TdApi.OptionValueBoolean(false))) }
      }

      val me = withTimeout(15_000L) { send(TdApi.GetMe()) }
      isUserPremium = me.isPremium

      _authState.value = AuthState.Connecting("Preparing TeleDrive Cloud channel...")
      val chatId = withTimeout(20_000L) { ensureDriveChannel() }
      activeDriveChatId = chatId
      vault.driveChatId = chatId

      val name = listOfNotNull(me.firstName, me.lastName.takeIf { it.isNotBlank() }).joinToString(" ")
      _authState.value =
        AuthState.Ready(
          userId = me.id,
          displayName = name.ifBlank { "Telegram User" },
          isPremium = me.isPremium,
          driveChatId = chatId,
        )
    }.onFailure {
      _authState.value = AuthState.Error(it.message ?: "Failed to initialize TeleDrive channel")
    }
  }

  private suspend fun ensureDriveChannel(): Long {
    val saved = vault.driveChatId
    if (saved != null && saved != 0L) {
      val check = withTimeoutOrNull(5_000L) { runCatching { send(TdApi.GetChat(saved)) }.getOrNull() }
      if (check != null) return check.id
    }

    // Check locally cached chats first without blocking on full 100-chat sync
    val search = withTimeoutOrNull(5_000L) {
      runCatching { send(TdApi.SearchChats(DRIVE_CHANNEL_TITLE, null, 10)) }.getOrNull()
    }
    if (search != null) {
      for (chatId in search.chatIds) {
        val chat = withTimeoutOrNull(3_000L) { runCatching { send(TdApi.GetChat(chatId)) }.getOrNull() } ?: continue
        if (chat.title == DRIVE_CHANNEL_TITLE) {
          return chat.id
        }
      }
    }

    val created =
      send(
        TdApi.CreateNewSupergroupChat(
          DRIVE_CHANNEL_TITLE,
          false,
          true,
          "Private TeleDrive encrypted cloud storage repository",
          null,
          0,
          false,
        ),
      )
    return created.id
  }

  override suspend fun submitPhoneNumber(phone: String) {
    send(TdApi.SetAuthenticationPhoneNumber(phone.trim(), null))
  }

  override suspend fun submitAuthCode(code: String) {
    send(TdApi.CheckAuthenticationCode(code.trim()))
  }

  override suspend fun submitPassword(password: String) {
    send(TdApi.CheckAuthenticationPassword(password))
  }

  override suspend fun logOut() {
    runCatching { send(TdApi.LogOut()) }
    vault.driveChatId = null
    vault.manifestMessageId = null
    activeDriveChatId = 0L
    _authState.value =
      if (vault.apiId <= 0 || vault.apiHash.isBlank()) AuthState.NeedsApiKeys
      else AuthState.WaitPhoneNumber
  }

  override suspend fun uploadFile(
    localFile: File,
    displayName: String,
    mimeType: String,
    caption: String,
    onProgress: (Long, Long, Long) -> Unit,
  ): UploadedTelegramFile = withContext(Dispatchers.IO) {
    val chatId = activeDriveChatId.takeIf { it != 0L } ?: ensureDriveChannel().also { activeDriveChatId = it }
    val maxSingle = maxSingleFileBytes()
    val totalLen = localFile.length()

    if (totalLen <= maxSingle) {
      val msg = uploadSinglePart(chatId, localFile, caption, 0L, totalLen, onProgress)
      val doc = (msg.content as? TdApi.MessageDocument)?.document
      val file = doc?.document ?: error("Uploaded message does not contain document")
      return@withContext UploadedTelegramFile(
        chatId = chatId,
        messageId = msg.id,
        fileId = file.id,
        remoteFileId = file.remote.id,
        thumbnailFileId = doc.thumbnail?.file?.id,
      )
    }

    // Split files larger than 2 GiB / 4 GiB cleanly into Telegram-sized parts
    val partSize = maxSingle - (8L * 1024L * 1024L) // safe margin below hard limit
    val partMessages = mutableListOf<Long>()
    var firstFileId = 0
    var firstRemoteId = ""
    var offset = 0L
    var partIdx = 0
    val tempDir = File(context.cacheDir, "upload_parts").apply { mkdirs() }
    val buffer = ByteArray(1024 * 1024)

    FileInputStream(localFile).use { fis ->
      while (offset < totalLen) {
        val len = minOf(partSize, totalLen - offset)
        val partFile = File(tempDir, "${localFile.name}.part$partIdx")
        try {
          FileOutputStream(partFile).use { fos ->
            var remaining = len
            while (remaining > 0) {
              val read = fis.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
              if (read <= 0) break
              fos.write(buffer, 0, read)
              remaining -= read
            }
          }
          val partBase = offset
          val msg =
            uploadSinglePart(
              chatId = chatId,
              partFile = partFile,
              caption = "$caption [part=${partIdx + 1}]",
              baseOffset = partBase,
              overallTotal = totalLen,
              onProgress = onProgress,
            )
          partMessages.add(msg.id)
          if (partIdx == 0) {
            val doc = (msg.content as? TdApi.MessageDocument)?.document
            firstFileId = doc?.document?.id ?: 0
            firstRemoteId = doc?.document?.remote?.id.orEmpty()
          }
        } finally {
          partFile.delete()
        }
        offset += len
        partIdx++
      }
    }

    UploadedTelegramFile(
      chatId = chatId,
      messageId = partMessages.first(),
      fileId = firstFileId,
      remoteFileId = firstRemoteId,
      thumbnailFileId = null,
      partMessageIds = partMessages,
    )
  }

  private suspend fun uploadSinglePart(
    chatId: Long,
    partFile: File,
    caption: String,
    baseOffset: Long,
    overallTotal: Long,
    onProgress: (Long, Long, Long) -> Unit,
  ): TdApi.Message {
    // Pre-upload at priority 32 (maximum TDLib priority) for peak throughput
    val preFile = send(TdApi.PreliminaryUploadFile(TdApi.InputFileLocal(partFile.absolutePath), TdApi.FileTypeDocument(), 32))
    val startedAt = System.currentTimeMillis()
    var lastReportAt = startedAt

    val waitUpload =
      scope.launch {
        fileUpdates
          .filter { it.id == preFile.id }
          .collect { f ->
            val now = System.currentTimeMillis()
            val elapsedSec = ((now - startedAt).coerceAtLeast(1L)) / 1000.0
            val uploaded = f.remote.uploadedSize
            val speed = (uploaded / elapsedSec).toLong()
            if (now - lastReportAt >= 150L || f.remote.isUploadingCompleted) {
              lastReportAt = now
              onProgress(baseOffset + uploaded, overallTotal, speed)
            }
          }
      }

    return try {
      val inputDoc = TdApi.InputDocument(TdApi.InputFileId(preFile.id), null, true)
      val content = TdApi.InputMessageDocument(inputDoc, TdApi.FormattedText(caption, emptyArray()))
      val pendingMsg = send(TdApi.SendMessage(chatId, null, null, null, null, content))
      val completed = CompletableDeferred<TdApi.Message>()

      val okJob =
        scope.launch {
          sendSucceeded
            .filter { it.oldMessageId == pendingMsg.id }
            .first()
            .let { completed.complete(it.message) }
        }
      val failJob =
        scope.launch {
          sendFailed
            .filter { it.oldMessageId == pendingMsg.id }
            .first()
            .let { completed.completeExceptionally(IllegalStateException(it.error.message)) }
        }
      try {
        completed.await()
      } finally {
        okJob.cancel()
        failJob.cancel()
      }
    } finally {
      waitUpload.cancel()
    }
  }

  override suspend fun downloadFile(
    node: DriveNode,
    destination: File,
    onProgress: (Long, Long, Long) -> Unit,
  ): File = withContext(Dispatchers.IO) {
    if (node.partMessageIds.size > 1 && node.telegramChatId != null) {
      return@withContext downloadMultiPart(node, destination, onProgress)
    }

    val fileId = resolveFileId(node)
    val startedAt = System.currentTimeMillis()
    var lastReportAt = startedAt
    val total = node.sizeBytes.coerceAtLeast(1L)

    val collectJob =
      scope.launch {
        fileUpdates
          .filter { it.id == fileId }
          .collect { f ->
            val now = System.currentTimeMillis()
            val elapsedSec = ((now - startedAt).coerceAtLeast(1L)) / 1000.0
            val downloaded = f.local.downloadedSize
            val speed = (downloaded / elapsedSec).toLong()
            if (now - lastReportAt >= 120L || f.local.isDownloadingCompleted) {
              lastReportAt = now
              onProgress(downloaded, maxOf(f.size, total), speed)
            }
          }
      }

    try {
      // synchronous = true with priority = 32 (maximum TDLib priority, no artificial cap)
      val completed = send(TdApi.DownloadFile(fileId, 32, 0L, 0L, true))
      val localPath = completed.local.path
      require(localPath.isNotBlank() && File(localPath).exists()) { "Downloaded file path missing" }
      destination.parentFile?.mkdirs()
      File(localPath).copyTo(destination, overwrite = true)
      onProgress(destination.length(), destination.length(), 0L)
      destination
    } finally {
      collectJob.cancel()
    }
  }

  private suspend fun downloadMultiPart(
    node: DriveNode,
    destination: File,
    onProgress: (Long, Long, Long) -> Unit,
  ): File {
    val chatId = node.telegramChatId ?: error("Missing Telegram chatId")
    destination.parentFile?.mkdirs()
    val startedAt = System.currentTimeMillis()
    var accumulated = 0L

    FileOutputStream(destination).use { out ->
      for (msgId in node.partMessageIds) {
        val msg = send(TdApi.GetMessage(chatId, msgId))
        val doc = (msg.content as? TdApi.MessageDocument)?.document?.document ?: error("Missing part document")
        val done = send(TdApi.DownloadFile(doc.id, 32, 0L, 0L, true))
        FileInputStream(File(done.local.path)).use { input ->
          val buf = ByteArray(1024 * 1024)
          while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            out.write(buf, 0, read)
            accumulated += read
            val elapsedSec = ((System.currentTimeMillis() - startedAt).coerceAtLeast(1L)) / 1000.0
            onProgress(accumulated, node.sizeBytes.coerceAtLeast(accumulated), (accumulated / elapsedSec).toLong())
          }
        }
      }
    }
    return destination
  }

  override suspend fun downloadRange(
    node: DriveNode,
    offset: Long,
    length: Long,
    readAheadBytes: Long,
  ): File = withContext(Dispatchers.IO) {
    val fileId = resolveFileId(node)
    val neededEnd = offset + length
    val windowSize = maxOf(length, readAheadBytes)

    // First check if TDLib already has this byte range locally
    val current = send(TdApi.GetFile(fileId))
    if (hasRangeAvailable(current, offset, neededEnd)) {
      return@withContext File(current.local.path)
    }

    // Request asynchronous download starting at [offset] with max priority (32) and read-ahead window
    val started = send(TdApi.DownloadFile(fileId, 32, offset, windowSize, false))
    if (hasRangeAvailable(started, offset, neededEnd)) {
      return@withContext File(started.local.path)
    }

    // Wait reactively via UpdateFile until [offset .. neededEnd) arrives
    val readyFile =
      fileUpdates
        .filter { it.id == fileId && hasRangeAvailable(it, offset, neededEnd) }
        .first()
    File(readyFile.local.path)
  }

  private fun hasRangeAvailable(file: TdApi.File, offset: Long, neededEnd: Long): Boolean {
    val local = file.local
    if (local.path.isBlank() || !File(local.path).exists()) return false
    if (local.isDownloadingCompleted) return true
    val prefixStart = local.downloadOffset
    val prefixEnd = prefixStart + local.downloadedPrefixSize
    val cappedEnd = if (file.size > 0L) minOf(neededEnd, file.size) else neededEnd
    return offset >= prefixStart && prefixEnd >= cappedEnd
  }

  private suspend fun resolveFileId(node: DriveNode): Int {
    node.telegramFileId?.let { id ->
      val f = runCatching { send(TdApi.GetFile(id)) }.getOrNull()
      if (f != null) return f.id
    }
    val chatId = node.telegramChatId
    val msgId = node.telegramMessageId
    if (chatId != null && msgId != null) {
      val msg = send(TdApi.GetMessage(chatId, msgId))
      val fId =
        when (val content = msg.content) {
          is TdApi.MessageDocument -> content.document.document.id
          is TdApi.MessageVideo -> content.video.video.id
          is TdApi.MessagePhoto -> content.photo.sizes.lastOrNull()?.photo?.id
          else -> null
        }
      if (fId != null) return fId
    }
    val remoteId = node.telegramRemoteFileId
    if (!remoteId.isNullOrBlank()) {
      return send(TdApi.GetRemoteFile(remoteId, TdApi.FileTypeDocument())).id
    }
    error("Unable to resolve Telegram file ID for ${node.name}")
  }

  override suspend fun getOrCreatePrivateLink(node: DriveNode): String {
    val chatId = node.telegramChatId ?: error("No Telegram chat associated with ${node.name}")
    val msgId = node.telegramMessageId ?: error("No Telegram message associated with ${node.name}")
    val link = send(TdApi.GetMessageLink(chatId, msgId, 0, 0, "", false, false))
    return link.link
  }

  override suspend fun createPublicLink(
    node: DriveNode,
    publicChannelUsername: String,
  ): PublicShareResult {
    val cleanUsername = publicChannelUsername.trim().removePrefix("@")
    require(cleanUsername.isNotEmpty()) {
      "Configure a public Telegram channel (@username) in Security & Sharing Settings first."
    }
    val srcChatId = node.telegramChatId ?: error("Missing source chat")
    val srcMsgId = node.telegramMessageId ?: error("Missing source message")
    val targetChat = send(TdApi.SearchPublicChat(cleanUsername))
    val forwarded =
      send(
        TdApi.ForwardMessages(
          targetChat.id,
          null,
          srcChatId,
          longArrayOf(srcMsgId),
          null,
          true,
          false,
        ),
      )
    val newMsg = forwarded.messages.firstOrNull() ?: error("Failed to forward to @$cleanUsername")
    val link = send(TdApi.GetMessageLink(targetChat.id, newMsg.id, 0, 0, "", false, false))
    return PublicShareResult(
      publicLink = link.link,
      publicChatId = targetChat.id,
      publicMessageId = newMsg.id,
    )
  }

  override suspend fun revokePublicLink(node: DriveNode) {
    val chatId = node.publicChatId ?: return
    val msgId = node.publicMessageId ?: return
    runCatching { send(TdApi.DeleteMessages(chatId, longArrayOf(msgId), true)) }
  }

  override suspend fun deleteRemoteNode(node: DriveNode) {
    val chatId = node.telegramChatId ?: return
    val ids =
      if (node.partMessageIds.isNotEmpty()) node.partMessageIds.toLongArray()
      else node.telegramMessageId?.let { longArrayOf(it) } ?: return
    runCatching { send(TdApi.DeleteMessages(chatId, ids, true)) }
    revokePublicLink(node)
  }

  override suspend fun pushManifest(manifest: DriveManifest) {
    val chatId = activeDriveChatId.takeIf { it != 0L } ?: return
    val encoded = INDEX_PREFIX + json.encodeToString(manifest)
    val existingMsgId = vault.manifestMessageId
    if (existingMsgId != null && encoded.length <= 4000) {
      val edited =
        runCatching {
          send(
            TdApi.EditMessageText(
              chatId,
              existingMsgId,
              null,
              TdApi.InputMessageText(TdApi.FormattedText(encoded, emptyArray()), null, true),
            ),
          )
        }.getOrNull()
      if (edited != null) return
    }

    // For larger manifests (>4KB), upload as a pinned JSON document
    val tmp = File(context.cacheDir, "teledrive_manifest.json")
    tmp.writeText(json.encodeToString(manifest))
    val uploaded =
      uploadSinglePart(
        chatId = chatId,
        partFile = tmp,
        caption = INDEX_DOC_CAPTION,
        baseOffset = 0L,
        overallTotal = tmp.length(),
        onProgress = { _, _, _ -> },
      )
    tmp.delete()
    vault.manifestMessageId = uploaded.id
    runCatching { send(TdApi.PinChatMessage(chatId, uploaded.id, true, false)) }
  }

  override suspend fun pullManifest(): DriveManifest? {
    val chatId = activeDriveChatId.takeIf { it != 0L } ?: return null
    val pinned = runCatching { send(TdApi.GetChatPinnedMessage(chatId)) }.getOrNull() ?: return null
    vault.manifestMessageId = pinned.id
    return when (val content = pinned.content) {
      is TdApi.MessageText -> {
        val txt = content.text.text
        if (txt.startsWith(INDEX_PREFIX)) {
          runCatching { json.decodeFromString<DriveManifest>(txt.removePrefix(INDEX_PREFIX)) }.getOrNull()
        } else null
      }
      is TdApi.MessageDocument -> {
        val file = send(TdApi.DownloadFile(content.document.document.id, 32, 0L, 0L, true))
        val text = File(file.local.path).readText()
        runCatching { json.decodeFromString<DriveManifest>(text) }.getOrNull()
      }
      else -> null
    }
  }

  private suspend fun <T : TdApi.Object> send(function: TdApi.Function<T>): T {
    val activeClient = client ?: error("TDLib client not started")
    var attempt = 0
    while (true) {
      try {
        return sendOnce(activeClient, function)
      } catch (e: TdApiException) {
        if (e.code == 429 && attempt < 4) {
          val retrySec = Regex("retry after (\\d+)").find(e.message)?.groupValues?.get(1)?.toLongOrNull() ?: 2L
          delay((retrySec + 1L) * 1000L)
          attempt++
        } else {
          throw e
        }
      }
    }
  }

  @Suppress("UNCHECKED_CAST")
  private suspend fun <T : TdApi.Object> sendOnce(
    activeClient: Client,
    function: TdApi.Function<T>,
  ): T =
    suspendCancellableCoroutine { cont ->
      activeClient.send(
        function,
        { result ->
          if (!cont.isActive) return@send
          if (result is TdApi.Error) {
            cont.resumeWithException(TdApiException(result.code, result.message))
          } else {
            cont.resume(result as T)
          }
        },
        { err ->
          if (cont.isActive) cont.resumeWithException(err)
        },
      )
    }

  class TdApiException(val code: Int, override val message: String) : Exception("TDLib($code): $message")

  companion object {
    private const val DRIVE_CHANNEL_TITLE = "TeleDrive Cloud"
    private const val INDEX_PREFIX = "#TELEDRIVE_INDEX_V1\n"
    private const val INDEX_DOC_CAPTION = "#TELEDRIVE_INDEX_DOC_V1"
    private const val LIMIT_2_GIB = 2000L * 1024L * 1024L
    private const val LIMIT_4_GIB = 4000L * 1024L * 1024L
  }
}
