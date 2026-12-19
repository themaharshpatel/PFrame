package dev.maharshpatel.pframe.core.store

import dev.maharshpatel.pframe.core.model.Outcome
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretStoreTest {

    private val plain = "test-key".toByteArray()

    @Test
    fun roundTripWithFreshIvEachTime() {
        val store = AesGcmSecretStore(PlainKeyProvider())
        val a = store.encrypt(plain)
        val b = store.encrypt(plain)
        // 12-byte IV + ciphertext + 16-byte tag.
        assertTrue(a.size == 12 + plain.size + 16)
        assertFalse(a.contentEquals(b))
        assertArrayEquals(plain, (store.decrypt(a) as Outcome.Ok).value)
        assertArrayEquals(plain, (store.decrypt(b) as Outcome.Ok).value)
    }

    @Test
    fun tamperedBlobIsErr() {
        val store = AesGcmSecretStore(PlainKeyProvider())
        val blob = store.encrypt(plain)
        blob[blob.size - 1] = (blob[blob.size - 1].toInt() xor 1).toByte()
        assertTrue(store.decrypt(blob) is Outcome.Err)
        assertTrue(store.decrypt(ByteArray(5)) is Outcome.Err)
    }

    @Test
    fun missingOrReplacedKeyIsErr() {
        val keys = PlainKeyProvider()
        val store = AesGcmSecretStore(keys)
        val blob = store.encrypt(plain)
        keys.key = null
        assertTrue(store.decrypt(blob) is Outcome.Err)
        keys.key = PlainKeyProvider.newKey()
        assertTrue(store.decrypt(blob) is Outcome.Err)
    }
}
