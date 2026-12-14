package com.teledrive.app.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.crypto.AEADBadTagException
import kotlin.random.Random

class ChunkedCryptoTest {

  private fun testMasterKey(): ByteArray = ByteArray(32) { (it + 7).toByte() }

  @Test
  fun encryptAndDecryptMultiChunkRoundTrip() {
    val chunkSize = 16 * 1024 // 16 KiB
    val original = Random(42).nextBytes(40 * 1024 + 123) // 3 chunks
    val masterKey = testMasterKey()
    val fileId = ChunkedCrypto.newFileId()

    val encryptedOut = ByteArrayOutputStream()
    val header =
      ChunkedCrypto.encryptStream(
        input = ByteArrayInputStream(original),
        output = encryptedOut,
        originalSize = original.size.toLong(),
        masterKey = masterKey,
        fileId = fileId,
        chunkSize = chunkSize,
      )
    val encryptedBytes = encryptedOut.toByteArray()

    assertEquals(3L, header.chunkCount)
    assertEquals(header.totalEncryptedSize, encryptedBytes.size.toLong())

    val decryptedOut = ByteArrayOutputStream()
    val parsed =
      ChunkedCrypto.decryptStream(
        input = ByteArrayInputStream(encryptedBytes),
        output = decryptedOut,
        keyOrMasterKey = masterKey,
      )
    assertEquals(header, parsed)
    assertArrayEquals(original, decryptedOut.toByteArray())
  }

  @Test
  fun seekableRandomAccessChunkDecryptionWorksWithPerFileKey() {
    val chunkSize = 8 * 1024
    val original = Random(99).nextBytes(25 * 1024 + 500)
    val masterKey = testMasterKey()
    val fileId = ChunkedCrypto.newFileId()

    val encOut = ByteArrayOutputStream()
    val header =
      ChunkedCrypto.encryptStream(
        input = ByteArrayInputStream(original),
        output = encOut,
        originalSize = original.size.toLong(),
        masterKey = masterKey,
        fileId = fileId,
        chunkSize = chunkSize,
      )
    val encBytes = encOut.toByteArray()

    // Jump straight to chunk 2 without decrypting chunks 0 or 1 (simulating video seek)
    val chunkIndex = 2L
    val encStart = header.encryptedOffsetForChunk(chunkIndex).toInt()
    val encSize = header.encryptedSizeForChunk(chunkIndex)
    val slice = encBytes.copyOfRange(encStart, encStart + encSize)

    val perFileKey = ChunkedCrypto.deriveFileKey(masterKey, fileId)
    val plainChunk = ChunkedCrypto.decryptChunk(header, chunkIndex, slice, perFileKey, isPerFileKey = true)

    val expectedStart = (chunkIndex * chunkSize).toInt()
    val expectedEnd = expectedStart + header.plaintextSizeForChunk(chunkIndex)
    assertArrayEquals(original.copyOfRange(expectedStart, expectedEnd), plainChunk)
  }

  @Test
  fun tamperedCiphertextOrWrongChunkIndexFailsAuthentication() {
    val chunkSize = 4096
    val original = Random(7).nextBytes(9000)
    val masterKey = testMasterKey()
    val encOut = ByteArrayOutputStream()
    val header =
      ChunkedCrypto.encryptStream(
        input = ByteArrayInputStream(original),
        output = encOut,
        originalSize = original.size.toLong(),
        masterKey = masterKey,
        chunkSize = chunkSize,
      )
    val encBytes = encOut.toByteArray()

    // Tamper 1 bit inside chunk 0
    val tampered = encBytes.copyOf()
    tampered[ChunkedCrypto.HEADER_SIZE + 20] = (tampered[ChunkedCrypto.HEADER_SIZE + 20].toInt() xor 0x01).toByte()
    assertThrows(AEADBadTagException::class.java) {
      ChunkedCrypto.decryptStream(ByteArrayInputStream(tampered), ByteArrayOutputStream(), masterKey)
    }

    // Attempt chunk-swapping (feed chunk 0 bytes with chunkIndex = 1)
    val chunk0Start = header.encryptedOffsetForChunk(0).toInt()
    val chunk0Size = header.encryptedSizeForChunk(0)
    val chunk0Bytes = encBytes.copyOfRange(chunk0Start, chunk0Start + chunk0Size)
    assertThrows(AEADBadTagException::class.java) {
      ChunkedCrypto.decryptChunk(header, 1L, chunk0Bytes, masterKey)
    }
  }
}
