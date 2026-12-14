package com.teledrive.app.security

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Seekable, authenticated, zero-knowledge file encryption using Chunked AES-256-GCM.
 *
 * Each 1 MiB plaintext chunk is encrypted with a unique 96-bit random IV and per-file derived
 * 256-bit key, binding `fileId || chunkIndex` as GCM Additional Authenticated Data (AAD).
 * Because every chunk has a deterministic byte offset in the ciphertext stream, media players
 * can seek to any byte offset in large encrypted videos without downloading prior chunks.
 */
object ChunkedCrypto {
  const val MAGIC = "TDRV"
  const val VERSION = 1
  const val HEADER_SIZE = 64
  const val DEFAULT_CHUNK_SIZE = 1024 * 1024 // 1 MiB
  const val IV_SIZE = 12
  const val TAG_BITS = 128
  const val TAG_BYTES = 16
  const val CHUNK_OVERHEAD = IV_SIZE + TAG_BYTES // 28 bytes
  const val FILE_ID_SIZE = 16

  private val random = SecureRandom()

  data class EncryptedHeader(
    val version: Int,
    val chunkSize: Int,
    val fileId: ByteArray,
    val originalSize: Long,
  ) {
    val chunkCount: Long
      get() = if (originalSize == 0L) 0L else ((originalSize - 1L) / chunkSize) + 1L

    val totalEncryptedSize: Long
      get() = HEADER_SIZE + originalSize + (chunkCount * CHUNK_OVERHEAD)

    fun encryptedOffsetForChunk(chunkIndex: Long): Long {
      require(chunkIndex in 0 until chunkCount) { "Chunk index $chunkIndex out of bounds" }
      return HEADER_SIZE.toLong() + chunkIndex * (chunkSize.toLong() + CHUNK_OVERHEAD)
    }

    fun plaintextSizeForChunk(chunkIndex: Long): Int {
      require(chunkIndex in 0 until chunkCount) { "Chunk index $chunkIndex out of bounds" }
      val remaining = originalSize - (chunkIndex * chunkSize.toLong())
      return minOf(chunkSize.toLong(), remaining).toInt()
    }

    fun encryptedSizeForChunk(chunkIndex: Long): Int =
      plaintextSizeForChunk(chunkIndex) + CHUNK_OVERHEAD

    override fun equals(other: Any?): Boolean {
      if (this === other) return true
      if (other !is EncryptedHeader) return false
      return version == other.version &&
        chunkSize == other.chunkSize &&
        originalSize == other.originalSize &&
        fileId.contentEquals(other.fileId)
    }

    override fun hashCode(): Int {
      var result = version
      result = 31 * result + chunkSize
      result = 31 * result + fileId.contentHashCode()
      result = 31 * result + originalSize.hashCode()
      return result
    }
  }

  fun newFileId(): ByteArray = ByteArray(FILE_ID_SIZE).also { random.nextBytes(it) }

  /**
   * Derives a 256-bit per-file key from the user's vault master key and unique fileId.
   * Sharing a derived per-file key never exposes the vault master key.
   */
  fun deriveFileKey(masterKey: ByteArray, fileId: ByteArray): ByteArray {
    require(masterKey.size == 32) { "Master key must be 32 bytes" }
    require(fileId.size == FILE_ID_SIZE) { "fileId must be $FILE_ID_SIZE bytes" }
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(masterKey, "HmacSHA256"))
    mac.update("TeleDrive-FileKey-v1".toByteArray(Charsets.UTF_8))
    mac.update(fileId)
    return mac.doFinal()
  }

  fun encodeHeader(header: EncryptedHeader): ByteArray {
    val buf = ByteBuffer.allocate(HEADER_SIZE)
    buf.put(MAGIC.toByteArray(Charsets.US_ASCII))
    buf.putInt(header.version)
    buf.putInt(header.chunkSize)
    buf.put(header.fileId)
    buf.putLong(header.originalSize)
    while (buf.hasRemaining()) buf.put(0)
    return buf.array()
  }

  fun decodeHeader(bytes: ByteArray): EncryptedHeader {
    require(bytes.size >= HEADER_SIZE) { "Header must be at least $HEADER_SIZE bytes" }
    val buf = ByteBuffer.wrap(bytes, 0, HEADER_SIZE)
    val magic = ByteArray(4).also { buf.get(it) }.toString(Charsets.US_ASCII)
    require(magic == MAGIC) { "Invalid TeleDrive encrypted header magic" }
    val version = buf.int
    require(version == VERSION) { "Unsupported encryption version: $version" }
    val chunkSize = buf.int
    require(chunkSize in 4096..(16 * 1024 * 1024)) { "Invalid chunk size: $chunkSize" }
    val fileId = ByteArray(FILE_ID_SIZE).also { buf.get(it) }
    val originalSize = buf.long
    require(originalSize >= 0L) { "Negative original size" }
    return EncryptedHeader(version, chunkSize, fileId, originalSize)
  }

  fun encryptStream(
    input: InputStream,
    output: OutputStream,
    originalSize: Long,
    masterKey: ByteArray,
    fileId: ByteArray = newFileId(),
    chunkSize: Int = DEFAULT_CHUNK_SIZE,
    onBytesProcessed: ((Long) -> Unit)? = null,
  ): EncryptedHeader {
    val header = EncryptedHeader(VERSION, chunkSize, fileId, originalSize)
    val fileKey = deriveFileKey(masterKey, fileId)
    val keySpec = SecretKeySpec(fileKey, "AES")
    output.write(encodeHeader(header))

    val buffer = ByteArray(chunkSize)
    var chunkIndex = 0L
    var totalRead = 0L
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")

    while (totalRead < originalSize) {
      val toRead = minOf(chunkSize.toLong(), originalSize - totalRead).toInt()
      readFully(input, buffer, toRead)
      val iv = ByteArray(IV_SIZE).also { random.nextBytes(it) }
      cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(TAG_BITS, iv))
      cipher.updateAAD(buildAad(fileId, chunkIndex))
      val ciphertext = cipher.doFinal(buffer, 0, toRead)
      output.write(iv)
      output.write(ciphertext)
      totalRead += toRead
      chunkIndex++
      onBytesProcessed?.invoke(totalRead)
    }
    output.flush()
    return header
  }

  fun decryptStream(
    input: InputStream,
    output: OutputStream,
    keyOrMasterKey: ByteArray,
    isPerFileKey: Boolean = false,
    onBytesProcessed: ((Long) -> Unit)? = null,
  ): EncryptedHeader {
    val headerBytes = ByteArray(HEADER_SIZE)
    readFully(input, headerBytes, HEADER_SIZE)
    val header = decodeHeader(headerBytes)
    val fileKey = if (isPerFileKey) keyOrMasterKey else deriveFileKey(keyOrMasterKey, header.fileId)
    val keySpec = SecretKeySpec(fileKey, "AES")
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")

    var totalWritten = 0L
    for (chunkIndex in 0 until header.chunkCount) {
      val encSize = header.encryptedSizeForChunk(chunkIndex)
      val encChunk = ByteArray(encSize)
      readFully(input, encChunk, encSize)
      val plain = decryptChunkWithFileKey(header, chunkIndex, encChunk, keySpec, cipher)
      output.write(plain)
      totalWritten += plain.size
      onBytesProcessed?.invoke(totalWritten)
    }
    output.flush()
    return header
  }

  fun decryptChunk(
    header: EncryptedHeader,
    chunkIndex: Long,
    encryptedChunk: ByteArray,
    keyOrMasterKey: ByteArray,
    isPerFileKey: Boolean = false,
  ): ByteArray {
    val fileKey = if (isPerFileKey) keyOrMasterKey else deriveFileKey(keyOrMasterKey, header.fileId)
    val keySpec = SecretKeySpec(fileKey, "AES")
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    return decryptChunkWithFileKey(header, chunkIndex, encryptedChunk, keySpec, cipher)
  }

  private fun decryptChunkWithFileKey(
    header: EncryptedHeader,
    chunkIndex: Long,
    encryptedChunk: ByteArray,
    keySpec: SecretKeySpec,
    cipher: Cipher,
  ): ByteArray {
    val expectedSize = header.encryptedSizeForChunk(chunkIndex)
    require(encryptedChunk.size == expectedSize) {
      "Chunk $chunkIndex length ${encryptedChunk.size} != expected $expectedSize"
    }
    val iv = encryptedChunk.copyOfRange(0, IV_SIZE)
    cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(TAG_BITS, iv))
    cipher.updateAAD(buildAad(header.fileId, chunkIndex))
    return cipher.doFinal(encryptedChunk, IV_SIZE, encryptedChunk.size - IV_SIZE)
  }

  private fun buildAad(fileId: ByteArray, chunkIndex: Long): ByteArray =
    ByteBuffer.allocate(FILE_ID_SIZE + 8)
      .put(fileId)
      .putLong(chunkIndex)
      .array()

  private fun readFully(input: InputStream, dest: ByteArray, length: Int) {
    var offset = 0
    while (offset < length) {
      val read = input.read(dest, offset, length - offset)
      if (read < 0) throw EOFException("Unexpected EOF after $offset of $length bytes")
      offset += read
    }
  }
}
