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

data class CloudOutlet(
    val id: String,
    val clientId: String,
    val ownerUserId: String,
    val storeName: String,
    val ownerName: String,
    val address: String,
    val latitude: Double?,
    val longitude: Double?,
    val status: String,
    val province: String,
    val regency: String,
    val district: String,
    val village: String
)

data class CloudNotification(
    val id: Long,
    val outletId: String?,
    val title: String,
    val body: String,
    val createdAt: String,
    val readAt: String?
)

data class CloudAuditLog(
    val id: Long,
    val outletId: String,
    val actorUserId: String,
    val action: String,
    val detail: String,
    val createdAt: String
)

data class SyncSummary(
    val uploaded: Int,
    val outlets: List<CloudOutlet>,
    val notifications: List<CloudNotification>,
    val auditLogs: List<CloudAuditLog>
)

/**
 * Minimal Supabase Auth REST client. The publishable key is configuration, not a
 * secret; user tokens are encrypted with an Android Keystore AES-GCM key.
 *
 * SQLite remains the offline source of truth. Pending records are uploaded
 * idempotently by their stable client UUID; server RLS and triggers enforce roles.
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
            runCatching { refreshSession(session) }.getOrElse { session }
        } else session
    }

    private suspend fun freshSession(): SupabaseSession {
        val session = loadSession() ?: throw IllegalStateException("Login Supabase diperlukan.")
        return if (session.expiresAtMillis <= System.currentTimeMillis() + 60_000L) {
            refreshSession(session)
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

    internal suspend fun syncPending(db: NooDb): SyncSummary = withContext(Dispatchers.IO) {
        val session = freshSession()
        val config = validateConfig(savedConfig().projectUrl, savedConfig().publishableKey)
        var uploaded = 0

        db.pendingForSync().forEach { item ->
            if (item.ownerUserId.isNotBlank() && item.ownerUserId != session.userId) {
                throw IllegalStateException(
                    "Data lokal ${item.store} terikat ke akun lain. Logout dari akun lama atau ekspor backup sebelum mengganti akun."
                )
            }
            if (item.status != "Draft" && item.status != "Diajukan") {
                throw IllegalStateException("Status ${item.status} pada ${item.store} hanya dapat diubah oleh Admin.")
            }
            if (item.status == "Diajukan") {
                val captured = item.gpsCaptured ?: throw IllegalStateException("Lokasi GPS ${item.store} belum direkam.")
                val age = System.currentTimeMillis() - captured
                if (item.latitude == null || item.longitude == null ||
                    item.gpsAccuracy == null || item.gpsAccuracy < 0f || item.gpsAccuracy > 100f ||
                    age < 0L || age > 10 * 60 * 1000L) {
                    throw IllegalStateException("Lokasi GPS ${item.store} tidak valid atau sudah kedaluwarsa.")
                }
            }

            require(normalizeNik(item.ktp).length == 16) {
                "NIK ${item.store} harus berisi 16 digit sebelum sinkronisasi."
            }
            val payload = JSONObject()
                .put("client_id", item.clientId)
                .put("owner_user_id", session.userId)
                .put("division", item.division)
                .put("store_name", item.store)
                .put("address", item.address)
                .put("village", item.village)
                .put("district", item.district)
                .put("province_code", item.provinceCode)
                .put("province", item.province)
                .put("regency_code", item.regencyCode)
                .put("regency", item.regency)
                .put("district_code", item.districtCode)
                .put("village_code", item.villageCode)
                .put("payment", item.payment)
                .put("invoice_limit", item.invoiceLimit)
                .put("rupiah_limit", item.rupiahLimit)
                .put("owner_name", item.owner)
                .put("nik_hash", nikDigest(item.ktp))
                .put("phone", item.phone)
                .put("status", item.status)
            if (item.latitude != null) payload.put("latitude", item.latitude) else payload.put("latitude", JSONObject.NULL)
            if (item.longitude != null) payload.put("longitude", item.longitude) else payload.put("longitude", JSONObject.NULL)
            if (item.gpsAccuracy != null) payload.put("gps_accuracy_m", item.gpsAccuracy) else payload.put("gps_accuracy_m", JSONObject.NULL)
            if (item.gpsCaptured != null) {
                payload.put("gps_captured_at", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
                    .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(item.gpsCaptured)))
            } else payload.put("gps_captured_at", JSONObject.NULL)

            request(
                config = config,
                path = "/rest/v1/outlets?on_conflict=owner_user_id,client_id",
                method = "POST",
                accessToken = session.accessToken,
                body = payload,
                headers = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal")
            )
            db.markSynced(item.clientId, session.userId)
            uploaded++
        }

        SyncSummary(
            uploaded = uploaded,
            outlets = fetchOutlets(config, session),
            notifications = fetchNotifications(config, session),
            auditLogs = fetchAuditLogs(config, session)
        )
    }

    suspend fun refreshCloudSnapshot(): SyncSummary = withContext(Dispatchers.IO) {
        val session = freshSession()
        val config = validateConfig(savedConfig().projectUrl, savedConfig().publishableKey)
        SyncSummary(0, fetchOutlets(config, session), fetchNotifications(config, session), fetchAuditLogs(config, session))
    }

    suspend fun setOutletDecision(outletId: String, approved: Boolean, rejectionNote: String = "") =
        withContext(Dispatchers.IO) {
            val session = freshSession()
            require(session.role == "admin") { "Hanya Admin yang dapat memverifikasi NOO." }
            val config = validateConfig(savedConfig().projectUrl, savedConfig().publishableKey)
            val encoded = URLEncoder.encode(outletId, Charsets.UTF_8.name())
            val patch = JSONObject().put("status", if (approved) "Disetujui" else "Ditolak")
            if (!approved) patch.put("rejection_note", rejectionNote.ifBlank { "Ditolak oleh Admin" })
            request(
                config = config,
                path = "/rest/v1/outlets?id=eq.$encoded",
                method = "PATCH",
                accessToken = session.accessToken,
                body = patch,
                headers = mapOf("Prefer" to "return=minimal")
            )
        }

    suspend fun markNotificationRead(notificationId: Long) = withContext(Dispatchers.IO) {
        val session = freshSession()
        val config = validateConfig(savedConfig().projectUrl, savedConfig().publishableKey)
        request(
            config = config,
            path = "/rest/v1/notifications?id=eq.$notificationId",
            method = "PATCH",
            accessToken = session.accessToken,
            body = JSONObject().put("read_at", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
                .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date())),
            headers = mapOf("Prefer" to "return=minimal")
        )
    }

    private fun fetchOutlets(config: SupabaseConfig, session: SupabaseSession): List<CloudOutlet> {
        val result = mutableListOf<CloudOutlet>()
        var start = 0
        while (true) {
            val rows = request(
                config = config,
                path = "/rest/v1/outlets?select=id,client_id,owner_user_id,store_name,owner_name,address,latitude,longitude,status,province,regency,district,village&order=created_at.desc",
                method = "GET",
                accessToken = session.accessToken,
                headers = mapOf("Range" to "$start-${start + 999}", "Range-Unit" to "items")
            ).optJSONArray("rows") ?: org.json.JSONArray()
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                result += CloudOutlet(
                    id = row.optString("id"),
                    clientId = row.optString("client_id"),
                    ownerUserId = row.optString("owner_user_id"),
                    storeName = row.optString("store_name"),
                    ownerName = row.optString("owner_name"),
                    address = row.optString("address"),
                    latitude = if (row.isNull("latitude")) null else row.optDouble("latitude"),
                    longitude = if (row.isNull("longitude")) null else row.optDouble("longitude"),
                    status = row.optString("status"),
                    province = row.optString("province"),
                    regency = row.optString("regency"),
                    district = row.optString("district"),
                    village = row.optString("village")
                )
            }
            if (rows.length() < 1000) break
            start += 1000
        }
        return result
    }

    private fun fetchNotifications(config: SupabaseConfig, session: SupabaseSession): List<CloudNotification> {
        val rows = request(
            config = config,
            path = "/rest/v1/notifications?user_id=eq.${URLEncoder.encode(session.userId, Charsets.UTF_8.name())}&select=id,outlet_id,title,body,created_at,read_at&order=created_at.desc&limit=50",
            method = "GET",
            accessToken = session.accessToken
        ).optJSONArray("rows") ?: org.json.JSONArray()
        return buildList {
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                add(CloudNotification(
                    id = row.optLong("id"),
                    outletId = if (row.isNull("outlet_id")) null else row.optString("outlet_id"),
                    title = row.optString("title"),
                    body = row.optString("body"),
                    createdAt = row.optString("created_at"),
                    readAt = if (row.isNull("read_at")) null else row.optString("read_at")
                ))
            }
        }
    }

    private fun fetchAuditLogs(config: SupabaseConfig, session: SupabaseSession): List<CloudAuditLog> {
        val result = mutableListOf<CloudAuditLog>()
        var start = 0
        while (true) {
            val rows = request(
                config = config,
                path = "/rest/v1/audit_logs?select=id,outlet_id,actor_user_id,action,detail,created_at&order=created_at.desc",
                method = "GET",
                accessToken = session.accessToken,
                headers = mapOf("Range" to "$start-${start + 499}", "Range-Unit" to "items")
            ).optJSONArray("rows") ?: org.json.JSONArray()
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                result += CloudAuditLog(
                    id = row.optLong("id"),
                    outletId = row.optString("outlet_id"),
                    actorUserId = row.optString("actor_user_id"),
                    action = row.optString("action"),
                    detail = row.optString("detail"),
                    createdAt = row.optString("created_at")
                )
            }
            if (rows.length() < 500) break
            start += 500
        }
        return result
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
        require(
            parsed.protocol.equals("https", ignoreCase = true) &&
                parsed.host.endsWith(".supabase.co", ignoreCase = true) &&
                parsed.port in listOf(-1, 443) &&
                parsed.userInfo == null &&
                parsed.query == null &&
                parsed.ref == null &&
                parsed.path.isNullOrEmpty().or(parsed.path == "/")
        ) {
            "Gunakan URL HTTPS project Supabase resmi (*.supabase.co) tanpa port atau parameter tambahan."
        }
        return SupabaseConfig(normalized, publishableKey.trim())
    }

    private fun request(
        config: SupabaseConfig,
        path: String,
        method: String,
        accessToken: String? = null,
        body: JSONObject? = null,
        headers: Map<String, String> = emptyMap()
    ): JSONObject {
        val connection = (URL(config.projectUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("apikey", config.publishableKey)
            setRequestProperty("Accept", "application/json")
            if (accessToken != null) setRequestProperty("Authorization", "Bearer $accessToken")
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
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
