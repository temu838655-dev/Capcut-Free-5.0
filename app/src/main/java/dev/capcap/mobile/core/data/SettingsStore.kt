package dev.capcap.mobile.core.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private val Context.settingsData by preferencesDataStore(name = "settings")

data class AppSettings(
    val openAiKeys: String = "",
    val geminiKeys: String = "",
    val fptKeys: String = "",
    val openAiModel: String = "gpt-5-mini",
    val geminiModel: String = "gemini-3.5-flash-lite",
    val allowFallback: Boolean = false,
    val offlineVoice: String = ""
) {
    val firstOpenAiKey: String
        get() = openAiKeys.split('\n', '\r', ',', ';').map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
    val firstFptKey: String
        get() = fptKeys.split('\n', '\r', ',', ';').map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
}

class SettingsStore(private val context: Context) {
    private val openAi = stringPreferencesKey("openai_keys")
    private val gemini = stringPreferencesKey("gemini_keys")
    private val fpt = stringPreferencesKey("fpt_keys")
    private val openAiModel = stringPreferencesKey("openai_model")
    private val geminiModel = stringPreferencesKey("gemini_model")
    private val fallback = booleanPreferencesKey("allow_fallback")
    private val offlineVoice = stringPreferencesKey("offline_voice")

    val settings: Flow<AppSettings> = context.settingsData.data.map { data ->
        val base = AppSettings()
        AppSettings(
            openAiKeys = KeyCipher.decrypt(data[openAi].orEmpty()),
            geminiKeys = KeyCipher.decrypt(data[gemini].orEmpty()),
            fptKeys = KeyCipher.decrypt(data[fpt].orEmpty()),
            openAiModel = data[openAiModel] ?: base.openAiModel,
            geminiModel = data[geminiModel] ?: base.geminiModel,
            allowFallback = data[fallback] ?: false,
            offlineVoice = data[offlineVoice]
                ?: context.getSharedPreferences("MainActivity", Context.MODE_PRIVATE)
                    .getString("offlineVoice", "").orEmpty()
        )
    }.flowOn(Dispatchers.IO)

    suspend fun current(): AppSettings = settings.first()

    suspend fun save(value: AppSettings) {
        context.settingsData.edit { data ->
            data[openAi] = KeyCipher.encrypt(value.openAiKeys.trim())
            data[gemini] = KeyCipher.encrypt(value.geminiKeys.trim())
            data[fpt] = KeyCipher.encrypt(value.fptKeys.trim())
            data[openAiModel] = value.openAiModel.trim()
            data[geminiModel] = value.geminiModel.trim()
            data[fallback] = value.allowFallback
            data[offlineVoice] = value.offlineVoice
        }
        context.getSharedPreferences("MainActivity", Context.MODE_PRIVATE)
            .edit().putString("offlineVoice", value.offlineVoice).apply()
    }
}

/** AES-GCM with a key that never leaves the Android Keystore. */
private object KeyCipher {
    private const val ALIAS = "capcut_free_api_keys"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12

    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    fun decrypt(encoded: String): String {
        if (encoded.isEmpty()) return ""
        return try {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
        } catch (e: Exception) {
            Log.w("KeyCipher", "Stored key can no longer be decrypted", e)
            ""
        }
    }

    @Synchronized
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }
}
