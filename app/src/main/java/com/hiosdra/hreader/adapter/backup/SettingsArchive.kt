package com.hiosdra.hreader.adapter.backup

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.hiosdra.hreader.adapter.preferences.AiPreferenceKeys
import com.hiosdra.hreader.adapter.preferences.CurationPreferenceKeys
import com.hiosdra.hreader.adapter.preferences.ReaderPreferenceKeys
import com.hiosdra.hreader.adapter.preferences.SyncPreferenceKeys
import com.hiosdra.hreader.adapter.preferences.TtsPreferenceKeys
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal object SettingsArchive {
    const val LIMIT = 8 * 1024 * 1024
    private val strings = listOf(
        AiPreferenceKeys.aiModel, AiPreferenceKeys.gemmaBackend, ReaderPreferenceKeys.paywallBypassMethod,
        CurationPreferenceKeys.curationState, SyncPreferenceKeys.syncMode, TtsPreferenceKeys.ttsModel
    )
    private val flags = listOf(
        AiPreferenceKeys.gemmaDownloadUnmeteredOnly, ReaderPreferenceKeys.bionicReadingEnabled,
        ReaderPreferenceKeys.credibilityScoreEnabled, SyncPreferenceKeys.imageDownloadEnabled,
        SyncPreferenceKeys.syncOnUnmeteredOnly, SyncPreferenceKeys.syncWhileRoaming, SyncPreferenceKeys.quietHoursEnabled
    )
    private val integers = listOf(
        SyncPreferenceKeys.offlineBacklogTarget, SyncPreferenceKeys.imageCacheBudgetMegabytes,
        SyncPreferenceKeys.syncIntervalMinutes, SyncPreferenceKeys.quietHoursStart, SyncPreferenceKeys.quietHoursEnd,
        TtsPreferenceKeys.ttsThreads, TtsPreferenceKeys.ttsSupertonicSpeaker, TtsPreferenceKeys.ttsSupertonicSteps,
        TtsPreferenceKeys.ttsKokoroSpeaker
    )
    private val decimals = listOf(
        ReaderPreferenceKeys.articleTextScale, TtsPreferenceKeys.ttsSpeed, TtsPreferenceKeys.ttsSilenceScale,
        TtsPreferenceKeys.ttsVitsNoiseScale, TtsPreferenceKeys.ttsVitsDurationNoiseScale
    )
    private val languages = TtsPreferenceKeys.ttsLanguageOverrides
    val keys = strings + flags + integers + decimals + languages

    fun encode(settings: Preferences): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { output ->
            for (key in keys) {
                val value = settings[key]
                output.writeBoolean(value != null)
                when (value) {
                    is String -> value.toByteArray().let {
                        output.writeInt(it.size)
                        output.write(it)
                    }
                    is Boolean -> output.writeBoolean(value)
                    is Int -> output.writeInt(value)
                    is Float -> output.writeFloat(value)
                    is Set<*> -> {
                        output.writeInt(value.size)
                        value.map { it as String }.sorted().forEach(output::writeUTF)
                    }
                }
            }
        }
        return buffer.toByteArray().also { require(it.size < LIMIT - 64) }
    }

    private fun decode(bytes: ByteArray): Preferences = DataInputStream(bytes.inputStream()).use { input ->
        val restored = mutablePreferencesOf()
        for (key in strings) if (input.readBoolean()) {
            val size = input.readInt()
            require(size in 0..input.available())
            restored[key] = ByteArray(size).also(input::readFully).decodeToString()
        }
        for (key in flags) if (input.readBoolean()) restored[key] = input.readBoolean()
        for (key in integers) if (input.readBoolean()) restored[key] = input.readInt()
        for (key in decimals) if (input.readBoolean()) restored[key] = input.readFloat().also { require(it.isFinite()) }
        if (input.readBoolean()) {
            val count = input.readInt()
            require(count in 0..4096)
            restored[languages] = List(count) { input.readUTF() }.toSet()
        }
        require(input.available() == 0)
        restored.toPreferences()
    }

    private val header = "hReader/1".toByteArray()
    private val random = SecureRandom()

    fun seal(bytes: ByteArray, password: String): ByteArray {
        val salt = ByteArray(16).also(random::nextBytes)
        val nonce = ByteArray(12).also(random::nextBytes)
        return header + salt + nonce + cipher(Cipher.ENCRYPT_MODE, password, salt, nonce).doFinal(bytes)
    }

    fun open(bytes: ByteArray, password: String): Preferences {
        val start = header.size
        require(bytes.size in (start + 44)..LIMIT && bytes.copyOfRange(0, start).contentEquals(header))
        val salt = bytes.copyOfRange(start, start + 16)
        val nonce = bytes.copyOfRange(start + 16, start + 28)
        return decode(cipher(Cipher.DECRYPT_MODE, password, salt, nonce).doFinal(bytes, start + 28, bytes.size - start - 28))
    }

    private fun cipher(mode: Int, password: String, salt: ByteArray, nonce: ByteArray): Cipher {
        val spec = PBEKeySpec(password.toCharArray(), salt, 600_000, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
        spec.clearPassword()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key.encoded, "AES"), GCMParameterSpec(128, nonce))
            updateAAD(header)
        }
    }
}
