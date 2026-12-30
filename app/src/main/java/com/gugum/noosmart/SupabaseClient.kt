package com.gugum.noosmart

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class SupabaseSession(
    val userId: String,
    val email: String,
    val role: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long
)

data class SupabaseConfig(
    val projectUrl: String,
    val publishableKey: String
)

/**
 * Minimal Supabase Auth REST client. The publishable key is configuration, not a
 * secret; user tokens are encrypted with an Android Keystore AES-GCM key.
 *
 * This class intentionally does not upload data yet. Local SQLite remains the
 * source of truth until the sync queue and conflict policy are wired and tested.
 */
class SupabaseClient(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("srs_noo_supabase", Context.MODE_PRIVATE)

    fun savedConfig(): SupabaseConfig = SupabaseConfig(
        projectUrl = prefs.getString(KEY_URL, "") ?: "",
        publishableKey = prefs.getString(KEY_KEY, "") ?: ""
    )

    fun loadSession(): SupabaseSession? {
        val encrypted = prefs.getString(KEY_SESSION, null) ?: return null
        return runCatching {
            val json = JSONObject(decrypt(encrypted))
            SupabaseSession(
                userId = json.getString("userId"),
                email = json.optString("email"),
                role = json.getString("role"),
                accessToken = json.getString("accessToken"),
                refreshToken = json.getString("refreshToken"),
                expiresAtMillis = json.getLong("expiresAtMillis")
            )
        }.getOrElse {
            prefs.edit().remove(KEY_SESSION).apply()
            null
        }
    }

    suspend fun signIn(
        projectUrl: String,
        publishableKey: String,
        email: String,
        password: String
    ): SupabaseSession = withContext(Dispatchers.IO) {
        val config = validateConfig(projectUrl, publishableKey)
        require(email.isNotBlank() && password.isNotBlank()) { "Email dan password wajib diisi." }
        prefs.edit().putString(KEY_URL, config.projectUrl)
            .putString(KEY_KEY, config.publishableKey).apply()

        val auth = request(
            config = config,
            path = "/auth/v1/token?grant_type=password",
            method = "POST",
            body = JSONObject().put("email", email.trim()).put("password", password)
        )
        val user = auth.optJSONObject("user") ?: throw IllegalStateException("Respons login tidak berisi data pengguna.")
        val userId = user.optString("id")
        require(userId.isNotBlank()) { "ID pengguna Supabase tidak ditemukan." }

        val encodedId = URLEncoder.encode(userId, Charsets.UTF_8.name())
        val profileRows = request(
            config = config,
            path = "/rest/v1/profiles?id=eq.$encodedId&select=role,active&limit=1",
            method = "GET",
            accessToken = auth.getString("access_token")
        )
        val profile = profileRows.optJSONArray("rows")?.optJSONObject(0)
            ?: throw IllegalStateException("Profil belum tersedia. Pastikan migration Supabase 001 dan trigger profil sudah dijalankan.")
        if (!profile.optBoolean("active", true)) {
            throw IllegalStateException("Akun dinonaktifkan. Hubungi Admin.")
        }
        val role = profile.optString("role")
        if (role !in setOf("sales", "admin")) {
            throw IllegalStateException("Role akun tidak valid.")
        }

        val session = SupabaseSession(
            userId = userId,
            email = user.optString("email", email.trim()),
            role = role,
            accessToken = auth.getString("access_token"),
            refreshToken = auth.getString("refresh_token"),
            expiresAtMillis = System.currentTimeMillis() + auth.optLong("expires_in", 3600L) * 1000L
        )
        saveSession(session)
        session
    }

    suspend fun refreshSession(session: SupabaseSession = loadSession()
        ?: throw IllegalStateException("Belum login.")): SupabaseSession = withContext(Dispatchers.IO) {
        val config = savedConfig()
        validateConfig(config.projectUrl, config.publishableKey)
        val auth = request(
            config = config,
            path = "/auth/v1/token?grant_type=refresh_token",
            method = "POST",
            body = JSONObject().put("refresh_token", session.refreshToken)
        )
        val refreshed = session.copy(
            accessToken = auth.getString("access_token"),
            refreshToken = auth.optString("refresh_token", session.refreshToken),
            expiresAtMillis = System.currentTimeMillis() + auth.optLong("expires_in", 3600L) * 1000L
        )
        saveSession(refreshed)
        refreshed
    }

    suspend fun validSession(): SupabaseSession? {
        val session = loadSession() ?: return null
        return if (session.expiresAtMillis <= System.currentTimeMillis() + 60_000L) {
            runCatching { refreshSession(session) }.getOrNull()
        } else session
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        val session = loadSession()
        val config = savedConfig()
        if (session != null && config.projectUrl.isNotBlank() && config.publishableKey.isNotBlank()) {
            runCatching {
                request(
                    config = validateConfig(config.projectUrl, config.publishableKey),
                    path = "/auth/v1/logout",
                    method = "POST",
                    accessToken = session.accessToken
                )
            }
        }
        prefs.edit().remove(KEY_SESSION).apply()
    }

    private fun saveSession(session: SupabaseSession) {
        val json = JSONObject()
            .put("userId", session.userId)
            .put("email", session.email)
            .put("role", session.role)
            .put("accessToken", session.accessToken)
            .put("refreshToken", session.refreshToken)
            .put("expiresAtMillis", session.expiresAtMillis)
        prefs.edit().putString(KEY_SESSION, encrypt(json.toString())).apply()
    }

    private fun validateConfig(projectUrl: String, publishableKey: String): SupabaseConfig {
        val normalized = projectUrl.trim().trimEnd('/')
        require(normalized.startsWith("https://", ignoreCase = true)) {
            "URL project Supabase harus menggunakan HTTPS."
        }
        require(publishableKey.trim().isNotBlank()) { "Publishable key Supabase wajib diisi." }
        val parsed = URL(normalized)
        require(parsed.host.endsWith(".supabase.co") || parsed.host.contains("supabase")) {
            "URL bukan alamat project Supabase yang valid."
        }
        return SupabaseConfig(normalized, publishableKey.trim())
    }

    private fun request(
        config: SupabaseConfig,
        path: String,
        method: String,
        accessToken: String? = null,
        body: JSONObject? = null
    ): JSONObject {
        val connection = (URL(config.projectUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("apikey", config.publishableKey)
            setRequestProperty("Accept", "application/json")
            if (accessToken != null) setRequestProperty("Authorization", "Bearer $accessToken")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                val errorText = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val safeMessage = runCatching {
                    val error = JSONObject(errorText)
                    error.optString("msg").ifBlank {
                        error.optString("message").ifBlank {
                            error.optString("error_description").ifBlank { "Permintaan Supabase ditolak." }
                        }
                    }
                }.getOrDefault("Permintaan Supabase ditolak (HTTP $code).")
                throw IllegalStateException("$safeMessage (HTTP $code)")
            }
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            return if (text.isBlank()) JSONObject() else if (text.trimStart().startsWith("[")) {
                JSONObject().put("rows", org.json.JSONArray(text))
            } else JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        require(packed.size > GCM_IV_LENGTH) { "Data sesi tersimpan tidak valid." }
        val iv = packed.copyOfRange(0, GCM_IV_LENGTH)
        val cipherText = packed.copyOfRange(GCM_IV_LENGTH, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(cipherText).toString(Charsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEY_URL = "project_url"
        const val KEY_KEY = "publishable_key"
        const val KEY_SESSION = "encrypted_session"
        const val KEY_ALIAS = "srs_noo_supabase_session"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val GCM_IV_LENGTH = 12
    }
}
