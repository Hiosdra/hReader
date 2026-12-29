package com.hiosdra.hreader.adapter.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsModel
import com.hiosdra.hreader.core.application.tts.TtsModelCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

internal data class MigratedPreferences(
    val regular: Preferences,
    val secrets: Preferences
)

internal class PreferenceMigration(
    context: Context,
    private val secretCipher: SecretCipher = defaultSecretCipher()
) {
    private val applicationContext = context.applicationContext
    private val legacyPreferences: SharedPreferences by lazy {
        applicationContext.getSharedPreferences(PREFERENCES_FILE, Context.MODE_PRIVATE)
    }
    private val legacySecretPreferences: SharedPreferences by lazy {
        applicationContext.getSharedPreferences(SECRETS_FILE, Context.MODE_PRIVATE)
    }

    suspend fun migrate(
        preferencesDataStore: DataStore<Preferences>,
        secretDataStore: DataStore<Preferences>
    ): MigratedPreferences {
        val currentRegular = preferencesDataStore.data.first()
        val regular = if (hasLegacyRegularKeys(currentRegular)) {
            preferencesDataStore.edit { preferences ->
                migrateLegacyPreferenceKeys(preferences)
            }
        } else {
            currentRegular
        }

        val currentSecrets = secretDataStore.data.first()
        val hasAnyLegacyKeyInStore = secretDefinitions.any { definition ->
            !currentSecrets[definition.legacyKey].isNullOrBlank()
        }
        val secretsComplete = currentSecrets[SecretPreferenceKeys.migrationState] == "complete" &&
            currentSecrets[SecretPreferenceKeys.legacyCleanupDone] == true &&
            !hasAnyLegacyKeyInStore
        if (secretsComplete) {
            return MigratedPreferences(regular = regular, secrets = currentSecrets)
        }

        val afterLegacyCopy = migrateLegacySecretsIntoDataStore(secretDataStore, currentSecrets)
        val afterSecretMigration = migrateSecrets(secretDataStore, afterLegacyCopy)
        val finalSecrets = clearMigratedLegacySecrets(secretDataStore, afterSecretMigration)
        return MigratedPreferences(regular = regular, secrets = finalSecrets)
    }

    private suspend fun migrateLegacySecretsIntoDataStore(
        secretDataStore: DataStore<Preferences>,
        current: Preferences
    ): Preferences {
        if (current[SecretPreferenceKeys.legacyCleanupDone] == true) return current
        val valuesToCopy = secretDefinitions.mapNotNull { definition ->
            if (!current[definition.legacyKey].isNullOrBlank() ||
                !current[definition.encryptedKey].isNullOrBlank()
            ) {
                return@mapNotNull null
            }
            val value = legacySecretValue(definition.legacyName) ?: return@mapNotNull null
            definition to value
        }
        if (valuesToCopy.isEmpty()) return current

        return secretDataStore.edit { preferences ->
            valuesToCopy.forEach { (definition, value) ->
                preferences[definition.legacyKey] = value
            }
        }
    }

    private suspend fun migrateSecrets(
        secretDataStore: DataStore<Preferences>,
        loaded: Preferences
    ): Preferences {
        val hasAnyLegacyKey = secretDefinitions.any { !loaded[it.legacyKey].isNullOrBlank() }
        val hasAnyEncryptedKey = secretDefinitions.any { !loaded[it.encryptedKey].isNullOrBlank() }
        if (!hasAnyLegacyKey && (!hasAnyEncryptedKey || loaded[SecretPreferenceKeys.migrationState] == "complete")) {
            return loaded
        }

        val plan = planSecretMigration(
            slots = secretDefinitions.map { definition ->
                SecretSlot(
                    id = definition.id,
                    legacyValue = loaded[definition.legacyKey],
                    encryptedValue = loaded[definition.encryptedKey]
                )
            },
            decrypt = secretCipher::decrypt,
            encrypt = secretCipher::encrypt
        )
        if (plan.valuesToWrite.isEmpty() && plan.legacyKeysWithReadableEncryptedValue.isEmpty()) {
            return loaded
        }

        val prepared = secretDataStore.edit { preferences ->
            plan.valuesToWrite.forEach { (id, value) ->
                preferences[definitionFor(id).encryptedKey] = value.encrypted
            }
            preferences[SecretPreferenceKeys.migrationState] =
                if (plan.valuesToWrite.isEmpty()) "complete" else "prepared"
        }

        val verified = try {
            plan.valuesToWrite.all { (id, value) ->
                prepared[definitionFor(id).encryptedKey]?.let(secretCipher::decrypt) == value.plaintext
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        }
        if (!verified) return prepared

        return secretDataStore.edit { preferences ->
            (plan.valuesToWrite.keys + plan.legacyKeysWithReadableEncryptedValue).forEach { id ->
                preferences.remove(definitionFor(id).legacyKey)
            }
            preferences[SecretPreferenceKeys.migrationState] = "complete"
        }
    }

    private suspend fun clearMigratedLegacySecrets(
        secretDataStore: DataStore<Preferences>,
        stored: Preferences
    ): Preferences {
        if (stored[SecretPreferenceKeys.legacyCleanupDone] == true) return stored

        val presentLegacyNames = secretDefinitions.filter { definition ->
            hasLegacySecretKey(definition.legacyName)
        }
        if (presentLegacyNames.isEmpty()) {
            if (stored[SecretPreferenceKeys.migrationState] == "complete") {
                return secretDataStore.edit { preferences ->
                    preferences[SecretPreferenceKeys.legacyCleanupDone] = true
                }
            }
            return stored
        }

        val readableIds = presentLegacyNames.mapNotNull { definition ->
            val result = readSecretValueWithDiagnostics(
                legacyValue = stored[definition.legacyKey],
                encryptedValue = stored[definition.encryptedKey],
                decrypt = secretCipher::decrypt
            )
            definition.id.takeIf { result.source == SecretReadSource.ENCRYPTED }
        }
        if (readableIds.isEmpty()) return stored

        listOf(legacySecretPreferences, legacyPreferences).forEach { preferences ->
            val namesToRemove = readableIds.map { definitionFor(it).legacyName }
                .filter { preferences.contains(it) }
            if (namesToRemove.isNotEmpty()) {
                val editor = preferences.edit()
                namesToRemove.forEach { editor.remove(it) }
                editor.commit()
            }
        }

        val remainingLegacy = secretDefinitions.any { hasLegacySecretKey(it.legacyName) }
        if (!remainingLegacy && stored[SecretPreferenceKeys.migrationState] == "complete") {
            return secretDataStore.edit { preferences ->
                preferences[SecretPreferenceKeys.legacyCleanupDone] = true
            }
        }
        return stored
    }

    private fun hasLegacySecretKey(name: String): Boolean =
        runCatching { legacySecretPreferences.contains(name) }.getOrDefault(false) ||
            runCatching { legacyPreferences.contains(name) }.getOrDefault(false)

    private fun legacySecretValue(name: String): String? = sequenceOf(
        legacySecretPreferences,
        legacyPreferences
    ).mapNotNull { preferences ->
        runCatching { preferences.getString(name, null) }
            .getOrNull()
            ?.takeIf(String::isNotBlank)
    }.firstOrNull()

    private companion object {
        const val PREFERENCES_FILE = "hreader_prefs"
        const val SECRETS_FILE = "hreader_secrets"
    }
}

private fun hasLegacyRegularKeys(preferences: Preferences): Boolean =
    preferences.contains(TtsPreferenceKeys.legacyTtsVitsNoiseScale) ||
        preferences.contains(TtsPreferenceKeys.legacyTtsVitsDurationNoiseScale) ||
        preferences.contains(TtsPreferenceKeys.legacyTtsKokoroSpeaker) ||
        preferences.contains(TtsPreferenceKeys.legacyTtsKittenSpeaker)

internal fun migrateLegacyPreferenceKeys(preferences: MutablePreferences) {
    if (preferences[TtsPreferenceKeys.ttsVitsNoiseScale] == null) {
        preferences[TtsPreferenceKeys.legacyTtsVitsNoiseScale]?.let { value ->
            preferences[TtsPreferenceKeys.ttsVitsNoiseScale] = value
        }
    }
    if (preferences[TtsPreferenceKeys.ttsVitsDurationNoiseScale] == null) {
        preferences[TtsPreferenceKeys.legacyTtsVitsDurationNoiseScale]?.let { value ->
            preferences[TtsPreferenceKeys.ttsVitsDurationNoiseScale] = value
        }
    }
    preferences.remove(TtsPreferenceKeys.legacyTtsVitsNoiseScale)
    preferences.remove(TtsPreferenceKeys.legacyTtsVitsDurationNoiseScale)
    preferences.remove(TtsPreferenceKeys.legacyTtsKokoroSpeaker)
    preferences.remove(TtsPreferenceKeys.legacyTtsKittenSpeaker)
}

internal fun TtsAdvancedSettings.normalizedForStorage() = copy(
    numThreads = numThreads.coerceIn(1, 4),
    silenceScale = silenceScale.coerceIn(0f, 1f),
    supertonicSpeaker = supertonicSpeaker.coerceIn(TtsModelCatalog.voiceIdRange(TtsModel.SUPERTONIC)),
    supertonicSteps = supertonicSteps.coerceIn(4, 12),
    kokoroSpeaker = kokoroSpeaker.coerceIn(TtsModelCatalog.voiceIdRange(TtsModel.KOKORO)),
    vitsNoiseScale = vitsNoiseScale.coerceIn(0f, 1f),
    vitsDurationNoiseScale = vitsDurationNoiseScale.coerceIn(0f, 1f)
)
