package com.hiosdra.hreader.adapter.preferences

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.charset.StandardCharsets.UTF_8
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
private const val KEY_ALIAS = "hreader.secrets.v1"
private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
private const val GCM_TAG_BITS = 128
private const val WIRE_VERSION = "v1"
private const val IV_BYTES = 12

internal class SecretCipher(
    private val existingKeyProvider: () -> SecretKey,
    private val keyGenerator: () -> SecretKey = existingKeyProvider
) {
    fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyGenerator())
        val iv = cipher.iv ?: throw IllegalStateException("Cipher did not provide an IV")
        require(iv.size == IV_BYTES) { "Invalid generated secret IV" }
        val ciphertext = cipher.doFinal(value.toByteArray(UTF_8))
        return listOf(WIRE_VERSION, encode(iv), encode(ciphertext)).joinToString(".")
    }

    fun decrypt(value: String): String {
        val parts = value.split('.')
        require(parts.size == 3 && parts[0] == WIRE_VERSION) { "Unsupported secret format" }
        val iv = decode(parts[1]).also { require(it.size == IV_BYTES) { "Invalid secret IV" } }
        val ciphertext = decode(parts[2]).also { require(it.size > GCM_TAG_BITS / 8) { "Invalid secret payload" } }
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, existingKeyProvider(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext).toString(UTF_8)
    }

    private fun encode(value: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(value)

    private fun decode(value: String): ByteArray = Base64.getUrlDecoder().decode(value)
}

internal class SecretKeyUnavailableException(message: String) : IllegalStateException(message)

internal class AndroidKeystoreSecretKeyProvider {
    private val lock = Any()
    @Volatile
    private var cachedKey: SecretKey? = null

    fun getExisting(): SecretKey = cachedKey ?: synchronized(lock) {
        cachedKey ?: loadKeyStore().readKey().also { cachedKey = it }
    }

    fun getOrCreate(): SecretKey = cachedKey ?: synchronized(lock) {
        cachedKey ?: run {
            val keyStore = loadKeyStore()
            if (keyStore.containsAlias(KEY_ALIAS)) keyStore.readKey() else generateKey()
        }.also { cachedKey = it }
    }

    private fun loadKeyStore(): KeyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }

    private fun KeyStore.readKey(): SecretKey {
        if (!containsAlias(KEY_ALIAS)) {
            throw SecretKeyUnavailableException(
                "Android Keystore alias '$KEY_ALIAS' does not exist"
            )
        }
        return getKey(KEY_ALIAS, null) as? SecretKey
            ?: throw SecretKeyUnavailableException(
                "Android Keystore alias '$KEY_ALIAS' is not an AES secret key"
            )
    }

    private fun generateKey(): SecretKey = KeyGenerator.getInstance(
        KeyProperties.KEY_ALGORITHM_AES,
        KEYSTORE_PROVIDER
    ).apply {
        init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
    }.generateKey()
}
