package com.teledrive.app.media

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.teledrive.app.data.model.DriveNode
import com.teledrive.app.security.ChunkedCrypto
import com.teledrive.app.telegram.TelegramGateway
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Custom Media3 DataSource that streams video/audio directly from TDLib at priority 32 using
 * progressive byte-range downloads with a 4 MiB read-ahead window.
 *
 * Supports both standard files and Chunked AES-256-GCM encrypted files with instant seeking:
 * seeking to any byte offset fetches and decrypts only the 1 MiB chunk containing that offset.
 */
@OptIn(UnstableApi::class)
class TdlibVideoDataSource(
  private val node: DriveNode,
  private val gateway: TelegramGateway,
  private val vaultMasterKey: ByteArray,
) : BaseDataSource(/* isNetwork = */ true) {

  private var currentUri: Uri? = null
  private var readPosition: Long = 0L
  private var bytesRemaining: Long = 0L
  private var opened: Boolean = false
  private var encryptedHeader: ChunkedCrypto.EncryptedHeader? = null
  private var cachedPlainChunkIndex: Long = -1L
  private var cachedPlainChunkBytes: ByteArray = ByteArray(0)

  override fun open(dataSpec: DataSpec): Long {
    transferInitializing(dataSpec)
    currentUri = dataSpec.uri
    readPosition = dataSpec.position

    val totalPlainSize =
      if (node.isEncrypted) {
        val headerFile =
          runBlocking {
            gateway.downloadRange(
              node = node,
              offset = 0L,
              length = ChunkedCrypto.HEADER_SIZE.toLong(),
              readAheadBytes = 2L * 1024L * 1024L,
            )
          }
        val headerBytes = ByteArray(ChunkedCrypto.HEADER_SIZE)
        RandomAccessFile(headerFile, "r").use { raf ->
          raf.seek(0L)
          raf.readFully(headerBytes)
        }
        val header = ChunkedCrypto.decodeHeader(headerBytes)
        encryptedHeader = header
        header.originalSize
      } else {
        node.sizeBytes
      }

    if (readPosition > totalPlainSize) {
      throw IOException("Seek position $readPosition exceeds file size $totalPlainSize")
    }

    bytesRemaining =
      if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
        minOf(dataSpec.length, totalPlainSize - readPosition)
      } else {
        totalPlainSize - readPosition
      }

    opened = true
    transferStarted(dataSpec)
    return bytesRemaining
  }

  override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
    if (length == 0) return 0
    if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

    val toRead = minOf(length.toLong(), bytesRemaining).toInt()
    val bytesRead =
      if (node.isEncrypted) {
        readEncryptedRange(buffer, offset, toRead)
      } else {
        readPlainRange(buffer, offset, toRead)
      }

    if (bytesRead > 0) {
      readPosition += bytesRead
      bytesRemaining -= bytesRead
      bytesTransferred(bytesRead)
    }
    return bytesRead
  }

  private fun readPlainRange(buffer: ByteArray, offset: Int, toRead: Int): Int {
    val backingFile =
      runBlocking {
        gateway.downloadRange(
          node = node,
          offset = readPosition,
          length = toRead.toLong(),
          readAheadBytes = 4L * 1024L * 1024L,
        )
      }
    RandomAccessFile(backingFile, "r").use { raf ->
      raf.seek(readPosition)
      val read = raf.read(buffer, offset, toRead)
      return if (read <= 0) C.RESULT_END_OF_INPUT else read
    }
  }

  private fun readEncryptedRange(buffer: ByteArray, offset: Int, toRead: Int): Int {
    val header = encryptedHeader ?: throw IOException("Missing encrypted header")
    val chunkIndex = readPosition / header.chunkSize.toLong()
    val offsetInsideChunk = (readPosition % header.chunkSize.toLong()).toInt()

    val plainChunk =
      if (cachedPlainChunkIndex == chunkIndex) {
        cachedPlainChunkBytes
      } else {
        val encOffset = header.encryptedOffsetForChunk(chunkIndex)
        val encSize = header.encryptedSizeForChunk(chunkIndex)
        val backingFile =
          runBlocking {
            gateway.downloadRange(
              node = node,
              offset = encOffset,
              length = encSize.toLong(),
              readAheadBytes = 4L * 1024L * 1024L,
            )
          }
        val encBytes = ByteArray(encSize)
        RandomAccessFile(backingFile, "r").use { raf ->
          raf.seek(encOffset)
          raf.readFully(encBytes)
        }
        ChunkedCrypto.decryptChunk(header, chunkIndex, encBytes, vaultMasterKey).also {
          cachedPlainChunkIndex = chunkIndex
          cachedPlainChunkBytes = it
        }
      }

    val available = plainChunk.size - offsetInsideChunk
    if (available <= 0) return C.RESULT_END_OF_INPUT
    val copyLen = minOf(toRead, available)
    System.arraycopy(plainChunk, offsetInsideChunk, buffer, offset, copyLen)
    return copyLen
  }

  override fun getUri(): Uri? = currentUri

  override fun close() {
    currentUri = null
    cachedPlainChunkBytes = ByteArray(0)
    cachedPlainChunkIndex = -1L
    if (opened) {
      opened = false
      transferEnded()
    }
  }

  class Factory(
    private val node: DriveNode,
    private val gateway: TelegramGateway,
    private val vaultMasterKey: ByteArray,
  ) : DataSource.Factory {
    override fun createDataSource(): DataSource =
      TdlibVideoDataSource(node, gateway, vaultMasterKey)
  }
}
