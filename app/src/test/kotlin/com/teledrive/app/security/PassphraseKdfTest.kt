package com.teledrive.app.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PassphraseKdfTest {

  @Test
  fun deriveVerifyAndEncodeShareKey() {
    val salt = PassphraseKdf.generateSalt()
    val master = PassphraseKdf.deriveMasterKey("CorrectHorseBatteryStaple!", salt)
    val verifier = PassphraseKdf.computeVerifier(master)

    assertTrue(PassphraseKdf.verifyMasterKey(master, verifier))

    val wrong = PassphraseKdf.deriveMasterKey("WrongPassphrase", salt)
    assertFalse(PassphraseKdf.verifyMasterKey(wrong, verifier))

    val fileKey = ChunkedCrypto.deriveFileKey(master, ChunkedCrypto.newFileId())
    val token = PassphraseKdf.encodeShareKey(fileKey)
    val decoded = PassphraseKdf.decodeShareKey(token)
    assertArrayEquals(fileKey, decoded)
  }
}
