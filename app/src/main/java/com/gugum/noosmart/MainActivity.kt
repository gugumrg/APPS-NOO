package com.gugum.noosmart

import android.Manifest
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.launch

private val Navy = Color(0xFF12345A)
private val Blue = Color(0xFF246BCE)
private val Bg = Color(0xFFF4F7FB)
private val Ink = Color(0xFF17263C)

data class Noo(
    val id: Long = 0, val division: String = "",
    val store: String = "", val address: String = "", val village: String = "",
    val district: String = "", val payment: String = "Tunai", val invoiceLimit: String = "",
    val rupiahLimit: String = "", val owner: String = "", val ktp: String = "",
    val phone: String = "", val ownerSign: String = "", val salesSign: String = "", val created: Long = System.currentTimeMillis(), val status: String = "Draft",
    val provinceCode: String = "", val province: String = "",
    val regencyCode: String = "", val regency: String = "",
    val districtCode: String = "", val villageCode: String = "",
    val latitude: Double? = null, val longitude: Double? = null,
    val gpsAccuracy: Float? = null, val gpsCaptured: Long? = null,
    val clientId: String = java.util.UUID.randomUUID().toString(),
    val ownerUserId: String = "",
    val syncPending: Boolean = true
)
data class RegionItem(val code: String, val name: String)

internal class NooDb(context: android.content.Context) :
    SQLiteOpenHelper(context, "noo_local.db", null, 7) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE noo (
            id INTEGER PRIMARY KEY AUTOINCREMENT, code TEXT, division TEXT, store TEXT NOT NULL,
            address TEXT, village TEXT, district TEXT, payment TEXT, invoiceLimit TEXT,
            rupiahLimit TEXT, owner TEXT, ktp TEXT, phone TEXT, ownerSign TEXT NOT NULL DEFAULT '',
            salesSign TEXT NOT NULL DEFAULT '', created INTEGER NOT NULL, status TEXT NOT NULL DEFAULT 'Draft',
            provinceCode TEXT NOT NULL DEFAULT '', province TEXT NOT NULL DEFAULT '',
            regencyCode TEXT NOT NULL DEFAULT '', regency TEXT NOT NULL DEFAULT '',
            districtCode TEXT NOT NULL DEFAULT '', villageCode TEXT NOT NULL DEFAULT '',
            latitude REAL, longitude REAL, gpsAccuracy REAL, gpsCaptured INTEGER,
            clientId TEXT NOT NULL DEFAULT '', ownerUserId TEXT NOT NULL DEFAULT '',
            syncPending INTEGER NOT NULL DEFAULT 1)""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_noo_client_id ON noo(clientId) WHERE clientId <> ''")
        db.execSQL("CREATE TABLE nik_blacklist (hash TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE app_meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        db.execSQL("""CREATE TABLE audit_log (
            id INTEGER PRIMARY KEY AUTOINCREMENT, nooId INTEGER NOT NULL, action TEXT NOT NULL,
            detail TEXT NOT NULL, created INTEGER NOT NULL)""")
        createRegionTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE noo ADD COLUMN ownerSign TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE noo ADD COLUMN salesSign TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE noo ADD COLUMN status TEXT NOT NULL DEFAULT 'Draft'")
            db.execSQL("CREATE TABLE nik_blacklist (hash TEXT PRIMARY KEY)")
            db.execSQL("""CREATE TABLE audit_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT, nooId INTEGER NOT NULL, action TEXT NOT NULL,
                detail TEXT NOT NULL, created INTEGER NOT NULL)""")
        }
        if (oldVersion < 4) {
            db.execSQL("CREATE TABLE app_meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            db.execSQL("UPDATE nik_blacklist SET hash=SUBSTR(hash,1,8) WHERE LENGTH(hash)>8")
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE noo ADD COLUMN provinceCode TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE noo ADD COLUMN province TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE noo ADD COLUMN regencyCode TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE noo ADD COLUMN regency TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE noo ADD COLUMN districtCode TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE noo ADD COLUMN villageCode TEXT NOT NULL DEFAULT ''")
            createRegionTables(db)
        }
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE noo ADD COLUMN latitude REAL")
            db.execSQL("ALTER TABLE noo ADD COLUMN longitude REAL")
            db.execSQL("ALTER TABLE noo ADD COLUMN gpsAccuracy REAL")
            db.execSQL("ALTER TABLE noo ADD COLUMN gpsCaptured INTEGER")
        }
        if (oldVersion < 7) {
            db.execSQL("ALTER TABLE noo ADD COLUMN clientId TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE noo ADD COLUMN ownerUserId TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE noo ADD COLUMN syncPending INTEGER NOT NULL DEFAULT 1")
            val rowsNeedingIds = mutableListOf<Long>()
            db.rawQuery("SELECT id FROM noo WHERE clientId='' OR clientId IS NULL", null).use { c ->
                while (c.moveToNext()) rowsNeedingIds += c.getLong(0)
            }
            rowsNeedingIds.forEach { rowId ->
                db.update("noo", ContentValues().apply {
                    put("clientId", java.util.UUID.randomUUID().toString())
                }, "id=?", arrayOf(rowId.toString()))
            }
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_noo_client_id ON noo(clientId) WHERE clientId <> ''")
        }
    }

    private fun createRegionTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS region_province (code TEXT PRIMARY KEY, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS region_regency (code TEXT PRIMARY KEY, parentCode TEXT NOT NULL, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS region_district (code TEXT PRIMARY KEY, parentCode TEXT NOT NULL, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS region_village (code TEXT PRIMARY KEY, parentCode TEXT NOT NULL, name TEXT NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_regency_parent ON region_regency(parentCode)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_district_parent ON region_district(parentCode)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_village_parent ON region_village(parentCode)")
    }

    fun all(query: String = ""): List<Noo> {
        val result = mutableListOf<Noo>()
        val c = readableDatabase.query("noo", null,
            if (query.isBlank()) null else "store LIKE ? OR owner LIKE ? OR code LIKE ?",
            if (query.isBlank()) null else arrayOf("%$query%", "%$query%", "%$query%"),
            null, null, "created DESC")
        c.use { while (it.moveToNext()) result += Noo(
            id = it.getLong(it.getColumnIndexOrThrow("id")),
            division = it.getString(it.getColumnIndexOrThrow("division")) ?: "",
            store = it.getString(it.getColumnIndexOrThrow("store")) ?: "",
            address = it.getString(it.getColumnIndexOrThrow("address")) ?: "",
            village = it.getString(it.getColumnIndexOrThrow("village")) ?: "",
            district = it.getString(it.getColumnIndexOrThrow("district")) ?: "",
            payment = it.getString(it.getColumnIndexOrThrow("payment")) ?: "Tunai",
            invoiceLimit = it.getString(it.getColumnIndexOrThrow("invoiceLimit")) ?: "",
            rupiahLimit = it.getString(it.getColumnIndexOrThrow("rupiahLimit")) ?: "",
            owner = it.getString(it.getColumnIndexOrThrow("owner")) ?: "",
            ktp = it.getString(it.getColumnIndexOrThrow("ktp")) ?: "",
            phone = it.getString(it.getColumnIndexOrThrow("phone")) ?: "",
            ownerSign = it.getString(it.getColumnIndexOrThrow("ownerSign")) ?: "",
            salesSign = it.getString(it.getColumnIndexOrThrow("salesSign")) ?: "",
            created = it.getLong(it.getColumnIndexOrThrow("created")),
            status = it.getString(it.getColumnIndexOrThrow("status")) ?: "Draft",
            provinceCode = it.getString(it.getColumnIndexOrThrow("provinceCode")) ?: "",
            province = it.getString(it.getColumnIndexOrThrow("province")) ?: "",
            regencyCode = it.getString(it.getColumnIndexOrThrow("regencyCode")) ?: "",
            regency = it.getString(it.getColumnIndexOrThrow("regency")) ?: "",
            districtCode = it.getString(it.getColumnIndexOrThrow("districtCode")) ?: "",
            villageCode = it.getString(it.getColumnIndexOrThrow("villageCode")) ?: "",
            latitude = if (it.isNull(it.getColumnIndexOrThrow("latitude"))) null else it.getDouble(it.getColumnIndexOrThrow("latitude")),
            longitude = if (it.isNull(it.getColumnIndexOrThrow("longitude"))) null else it.getDouble(it.getColumnIndexOrThrow("longitude")),
            gpsAccuracy = if (it.isNull(it.getColumnIndexOrThrow("gpsAccuracy"))) null else it.getFloat(it.getColumnIndexOrThrow("gpsAccuracy")),
            gpsCaptured = if (it.isNull(it.getColumnIndexOrThrow("gpsCaptured"))) null else it.getLong(it.getColumnIndexOrThrow("gpsCaptured")),
            clientId = it.getString(it.getColumnIndexOrThrow("clientId")).orEmpty().ifBlank { java.util.UUID.randomUUID().toString() },
            ownerUserId = it.getString(it.getColumnIndexOrThrow("ownerUserId")).orEmpty(),
            syncPending = it.getInt(it.getColumnIndexOrThrow("syncPending")) != 0
        ) }
        return result
    }

    fun save(n: Noo): Long {
        val database = writableDatabase
        val previousStatus = if (n.id == 0L) null else
            database.rawQuery("SELECT status FROM noo WHERE id=?", arrayOf(n.id.toString())).use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        val values = ContentValues().apply {
            put("division", n.division); put("store", n.store)
            put("address", n.address); put("village", n.village); put("district", n.district)
            put("payment", n.payment); put("invoiceLimit", n.invoiceLimit)
            put("rupiahLimit", n.rupiahLimit); put("owner", n.owner); put("ktp", n.ktp)
            put("phone", n.phone); put("ownerSign", n.ownerSign); put("salesSign", n.salesSign)
            put("created", n.created); put("status", n.status)
            put("provinceCode", n.provinceCode); put("province", n.province)
            put("regencyCode", n.regencyCode); put("regency", n.regency)
            put("districtCode", n.districtCode); put("villageCode", n.villageCode)
            if (n.latitude != null) put("latitude", n.latitude) else putNull("latitude")
            if (n.longitude != null) put("longitude", n.longitude) else putNull("longitude")
            if (n.gpsAccuracy != null) put("gpsAccuracy", n.gpsAccuracy) else putNull("gpsAccuracy")
            if (n.gpsCaptured != null) put("gpsCaptured", n.gpsCaptured) else putNull("gpsCaptured")
            put("clientId", n.clientId.ifBlank { java.util.UUID.randomUUID().toString() })
            put("ownerUserId", n.ownerUserId)
            put("syncPending", 1)
        }
        val id = if (n.id == 0L) database.insert("noo", null, values) else {
            database.update("noo", values, "id=?", arrayOf(n.id.toString()))
            n.id
        }
        if (id > 0L) {
            val action = if (n.id == 0L) "NOO dibuat" else "NOO diperbarui"
            val detail = if (previousStatus != null && previousStatus != n.status)
                "Status berubah: $previousStatus → ${n.status}" else "Data formulir disimpan"
            addAudit(id, action, detail)
        }
        return id
    }

    fun pendingForSync(): List<Noo> = all().filter { it.syncPending }

    fun markSynced(clientId: String, ownerUserId: String) {
        writableDatabase.update("noo", ContentValues().apply {
            put("ownerUserId", ownerUserId)
            put("syncPending", 0)
        }, "clientId=?", arrayOf(clientId))
    }

    fun applyCloudStatuses(outlets: List<CloudOutlet>) {
        val database = writableDatabase
        outlets.forEach { outlet ->
            val previous = database.rawQuery(
                "SELECT id,status FROM noo WHERE clientId=?",
                arrayOf(outlet.clientId)
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) to cursor.getString(1) else null
            } ?: return@forEach

            if (previous.second != outlet.status) {
                database.update("noo", ContentValues().apply {
                    put("status", outlet.status)
                    put("ownerUserId", outlet.ownerUserId)
                    put("syncPending", 0)
                }, "id=?", arrayOf(previous.first.toString()))
                addAudit(previous.first, "Status cloud diperbarui", "Status: ${previous.second} → ${outlet.status}")
            }
        }
    }

    fun delete(id: Long) {
        addAudit(id, "NOO dihapus", "Data formulir dihapus dari perangkat")
        writableDatabase.delete("noo", "id=?", arrayOf(id.toString()))
    }

    fun nikDuplicateReason(value: String, excludingId: Long): String? {
        val normalized = normalizeNik(value)
        if (normalized.length != 16) return "NIK harus terdiri dari 16 digit."
        if (excludingId > 0L && all().any { it.id == excludingId && normalizeNik(it.ktp) == normalized }) {
            return null
        }
        val fullHash = nikDigest(normalized)
        val legacyHash = legacyNikDigest(normalized)
        readableDatabase.rawQuery(
            "SELECT 1 FROM nik_blacklist WHERE hash=? OR hash=? LIMIT 1",
            arrayOf(fullHash, legacyHash)
        ).use {
            if (it.moveToFirst()) return "NIK sudah tercatat dalam master blacklist ALL CUST."
        }
        if (all().any { it.id != excludingId && normalizeNik(it.ktp) == normalized }) {
            return "NIK sudah digunakan pada pengajuan NOO lain di perangkat ini."
        }
        return null
    }

    fun importNikMaster(context: android.content.Context, uri: android.net.Uri): Pair<Int, Int> {
        val values = readNikValuesFromXlsx(context, uri)
        val database = writableDatabase
        var added = 0
        database.beginTransaction()
        try {
            values.forEach { nik ->
                val result = database.insertWithOnConflict("nik_blacklist", null,
                    ContentValues().apply { put("hash", nikDigest(nik)) }, SQLiteDatabase.CONFLICT_IGNORE)
                if (result != -1L) added++
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
        return values.size to added
    }

    fun blacklistCount(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM nik_blacklist", null).use {
        if (it.moveToFirst()) it.getInt(0) else 0
    }

    fun ensureRegionMaster(context: android.content.Context): Int {
        val installed = readableDatabase.rawQuery(
            "SELECT value FROM app_meta WHERE key='region_master_2025'", null
        ).use { it.moveToFirst() }
        if (!installed) {
            val database = writableDatabase
            createRegionTables(database)
            database.beginTransaction()
            try {
                fun importAsset(file: String, table: String, hasParent: Boolean) {
                    context.assets.open("wilayah/$file").bufferedReader(Charsets.UTF_8).useLines { lines ->
                        lines.drop(1).forEach { line ->
                            val fields = line.split(",", limit = 3)
                            if ((hasParent && fields.size == 3) || (!hasParent && fields.size == 2)) {
                                val values = ContentValues().apply {
                                    put("code", fields[0].trim())
                                    if (hasParent) {
                                        put("parentCode", fields[1].trim())
                                        put("name", fields[2].trim().removeSurrounding("\"").replace("\"\"", "\""))
                                    } else {
                                        put("name", fields[1].trim())
                                    }
                                }
                                database.insertWithOnConflict(table, null, values, SQLiteDatabase.CONFLICT_IGNORE)
                            }
                        }
                    }
                }
                importAsset("provinces.csv", "region_province", false)
                importAsset("regencies.csv", "region_regency", true)
                importAsset("districts.csv", "region_district", true)
                importAsset("villages.csv", "region_village", true)
                val importedCount = database.rawQuery(
                    "SELECT (SELECT COUNT(*) FROM region_province)+(SELECT COUNT(*) FROM region_regency)+" +
                        "(SELECT COUNT(*) FROM region_district)+(SELECT COUNT(*) FROM region_village)", null
                ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
                require(importedCount == 91599) { "Master wilayah tidak lengkap: $importedCount dari 91.599 baris." }
                database.insertWithOnConflict("app_meta", null, ContentValues().apply {
                    put("key", "region_master_2025"); put("value", "91599")
                }, SQLiteDatabase.CONFLICT_REPLACE)
                database.setTransactionSuccessful()
            } finally {
                database.endTransaction()
            }
        }
        return regionCount()
    }

    fun regionCount(): Int = readableDatabase.rawQuery(
        "SELECT (SELECT COUNT(*) FROM region_province)+(SELECT COUNT(*) FROM region_regency)+" +
            "(SELECT COUNT(*) FROM region_district)+(SELECT COUNT(*) FROM region_village)", null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    private fun regionQuery(table: String, parent: String? = null): List<RegionItem> {
        val result = mutableListOf<RegionItem>()
        val cursor = if (parent == null) readableDatabase.query(table, arrayOf("code","name"),
            null, null, null, null, "name COLLATE NOCASE") else
            readableDatabase.query(table, arrayOf("code","name"), "parentCode=?",
                arrayOf(parent), null, null, "name COLLATE NOCASE")
        cursor.use { while (it.moveToNext()) result += RegionItem(it.getString(0), it.getString(1)) }
        return result
    }

    fun provinces() = regionQuery("region_province")
    fun regencies(province: String) = if (province.isBlank()) emptyList() else regionQuery("region_regency", province)
    fun districts(regency: String) = if (regency.isBlank()) emptyList() else regionQuery("region_district", regency)
    fun villages(district: String) = if (district.isBlank()) emptyList() else regionQuery("region_village", district)



    fun ensureBundledNikMaster(context: android.content.Context): Int {
        val installed = readableDatabase.rawQuery(
            "SELECT value FROM app_meta WHERE key='bundled_nik_master_v1'", null
        ).use { it.moveToFirst() }
        if (!installed) {
            val fingerprints = loadBundledNikFingerprints(context)
            val database = writableDatabase
            database.beginTransaction()
            try {
                fingerprints.forEach { fingerprint ->
                    database.insertWithOnConflict("nik_blacklist", null,
                        ContentValues().apply { put("hash", fingerprint.toString(16).padStart(8, '0')) },
                        SQLiteDatabase.CONFLICT_IGNORE)
                }
                database.insertWithOnConflict("app_meta", null, ContentValues().apply {
                    put("key", "bundled_nik_master_v1")
                    put("value", fingerprints.size.toString())
                }, SQLiteDatabase.CONFLICT_REPLACE)
                database.setTransactionSuccessful()
            } finally {
                database.endTransaction()
            }
        }
        return blacklistCount()
    }

    private fun addAudit(nooId: Long, action: String, detail: String) {
        writableDatabase.insert("audit_log", null, ContentValues().apply {
            put("nooId", nooId); put("action", action); put("detail", detail)
            put("created", System.currentTimeMillis())
        })
    }

    fun history(nooId: Long): List<String> {
        val rows = mutableListOf<String>()
        readableDatabase.query("audit_log", arrayOf("action", "detail", "created"),
            "nooId=?", arrayOf(nooId.toString()), null, null, "created DESC").use { c ->
            while (c.moveToNext()) {
                val date = SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id")).format(Date(c.getLong(2)))
                rows += "$date • ${c.getString(0)} • ${c.getString(1)}"
            }
        }
        return rows
    }

    fun backupJson(): JSONObject {
        val records = JSONArray()
        all().forEach { n ->
            records.put(JSONObject().apply {
                put("id", n.id); put("division", n.division); put("store", n.store)
                put("address", n.address); put("village", n.village); put("district", n.district)
                put("payment", n.payment); put("invoiceLimit", n.invoiceLimit); put("rupiahLimit", n.rupiahLimit)
                put("owner", n.owner); put("ktp", n.ktp); put("phone", n.phone)
                put("ownerSign", n.ownerSign); put("salesSign", n.salesSign)
                put("created", n.created); put("status", n.status)
                put("provinceCode", n.provinceCode); put("province", n.province)
                put("regencyCode", n.regencyCode); put("regency", n.regency)
                put("districtCode", n.districtCode); put("villageCode", n.villageCode)
                if (n.latitude != null) put("latitude", n.latitude)
                if (n.longitude != null) put("longitude", n.longitude)
                if (n.gpsAccuracy != null) put("gpsAccuracy", n.gpsAccuracy)
                if (n.gpsCaptured != null) put("gpsCaptured", n.gpsCaptured)
                put("clientId", n.clientId)
                put("ownerUserId", n.ownerUserId)
                put("syncPending", n.syncPending)
            })
        }
        val hashes = JSONArray()
        readableDatabase.rawQuery("SELECT hash FROM nik_blacklist", null).use { c ->
            while (c.moveToNext()) hashes.put(c.getString(0))
        }
        val logs = JSONArray()
        readableDatabase.rawQuery("SELECT nooId,action,detail,created FROM audit_log ORDER BY id", null).use { c ->
            while (c.moveToNext()) logs.put(JSONObject().put("nooId", c.getLong(0))
                .put("action", c.getString(1)).put("detail", c.getString(2)).put("created", c.getLong(3)))
        }
        return JSONObject().put("format", "NOO-SMART-BACKUP").put("version", 1)
            .put("records", records).put("nikHashes", hashes).put("history", logs)
    }

    fun restoreBackup(data: JSONObject) {
        require(data.optString("format") == "NOO-SMART-BACKUP") { "File bukan backup NOO SMART." }
        val records = data.optJSONArray("records") ?: throw IllegalArgumentException("Data NOO tidak ditemukan.")
        val database = writableDatabase
        database.beginTransaction()
        try {
            database.delete("noo", null, null)
            database.delete("nik_blacklist", null, null)
            database.delete("audit_log", null, null)
            database.delete("app_meta", null, null)
            for (i in 0 until records.length()) {
                val r = records.getJSONObject(i)
                database.insertOrThrow("noo", null, ContentValues().apply {
                    put("id", r.optLong("id")); put("division", r.optString("division"))
                    put("store", r.optString("store")); put("address", r.optString("address"))
                    put("village", r.optString("village")); put("district", r.optString("district"))
                    put("payment", r.optString("payment", "Tunai")); put("invoiceLimit", r.optString("invoiceLimit"))
                    put("rupiahLimit", r.optString("rupiahLimit")); put("owner", r.optString("owner"))
                    put("ktp", r.optString("ktp")); put("phone", r.optString("phone"))
                    put("ownerSign", r.optString("ownerSign")); put("salesSign", r.optString("salesSign"))
                    put("created", r.optLong("created")); put("status", r.optString("status", "Draft"))
                    put("provinceCode", r.optString("provinceCode")); put("province", r.optString("province"))
                    put("regencyCode", r.optString("regencyCode")); put("regency", r.optString("regency"))
                    put("districtCode", r.optString("districtCode")); put("villageCode", r.optString("villageCode"))
                    if (r.has("latitude")) put("latitude", r.getDouble("latitude"))
                    if (r.has("longitude")) put("longitude", r.getDouble("longitude"))
                    if (r.has("gpsAccuracy")) put("gpsAccuracy", r.getDouble("gpsAccuracy"))
                    if (r.has("gpsCaptured")) put("gpsCaptured", r.getLong("gpsCaptured"))
                    put("clientId", r.optString("clientId").ifBlank { java.util.UUID.randomUUID().toString() })
                    put("ownerUserId", r.optString("ownerUserId"))
                    put("syncPending", 1)
                })
            }
            val hashes = data.optJSONArray("nikHashes") ?: JSONArray()
            for (i in 0 until hashes.length()) {
                val hash = normalizeRestoredNikHash(hashes.getString(i))
                database.insertWithOnConflict("nik_blacklist", null,
                    ContentValues().apply { put("hash", hash) }, SQLiteDatabase.CONFLICT_IGNORE)
            }
            val logs = data.optJSONArray("history") ?: JSONArray()
            for (i in 0 until logs.length()) {
                val log = logs.getJSONObject(i)
                database.insert("audit_log", null, ContentValues().apply {
                    put("nooId", log.optLong("nooId")); put("action", log.optString("action"))
                    put("detail", log.optString("detail")); put("created", log.optLong("created"))
                })
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }
}

private fun exportNooBackup(context: android.content.Context, uri: android.net.Uri, db: NooDb) {
    val output = context.contentResolver.openOutputStream(uri)
        ?: throw IllegalStateException("Lokasi file backup tidak dapat dibuka.")
    ZipOutputStream(output).use { zip ->
        zip.putNextEntry(ZipEntry("backup.json"))
        zip.write(db.backupJson().toString().toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }
}

private fun importNooBackup(context: android.content.Context, uri: android.net.Uri, db: NooDb) {
    val input = context.contentResolver.openInputStream(uri)
        ?: throw IllegalStateException("File backup tidak dapat dibuka.")
    var jsonText: String? = null
    ZipInputStream(input).use { zip ->
        var entry = zip.nextEntry
        while (entry != null) {
            if (entry.name == "backup.json") jsonText = zip.readBytes().toString(Charsets.UTF_8)
            zip.closeEntry()
            entry = zip.nextEntry
        }
    }
    val payload = jsonText ?: throw IllegalArgumentException("Isi backup.json tidak ditemukan.")
    db.restoreBackup(JSONObject(payload))
    db.ensureBundledNikMaster(context)
}

class MainActivity : ComponentActivity() {
    private lateinit var db: NooDb
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = NooDb(this)
        setContent {
            var ready by remember { mutableStateOf(false) }
            var setupError by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                runCatching {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        db.ensureBundledNikMaster(this@MainActivity)
                        db.ensureRegionMaster(this@MainActivity)
                    }
                }.onSuccess { ready = true }
                    .onFailure { setupError = it.message ?: "Gagal menyiapkan data bawaan." }
            }
            if (ready) NooApp(db) else {
                MaterialTheme(colorScheme = lightColorScheme(primary = Blue, background = Bg)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                        Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator()
                            Text("Menyiapkan database wilayah dan blacklist NIK…", color = Ink)
                            if (setupError.isNotBlank()) Text(setupError, color = Color.Red)
                        }
                    }
                }
            }
        }
    }
}

private enum class Screen { Home, Form, Records, Settings }

@Composable
private fun NooApp(db: NooDb) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val supabase = remember(context) { SupabaseClient(context) }
    var exportRows by remember { mutableStateOf<List<Noo>>(emptyList()) }
    var masterCount by remember { mutableIntStateOf(db.blacklistCount()) }
    var restoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val excelLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        if (uri != null) runCatching { exportNooExcel(context, uri, exportRows) }
            .onSuccess { android.widget.Toast.makeText(context, "Excel berhasil disimpan", android.widget.Toast.LENGTH_SHORT).show() }
            .onFailure { android.widget.Toast.makeText(context, "Ekspor Excel gagal: ${it.message}", android.widget.Toast.LENGTH_LONG).show() }
    }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) runCatching { exportNooPdf(context, uri, exportRows) }
            .onSuccess { android.widget.Toast.makeText(context, "PDF berhasil disimpan", android.widget.Toast.LENGTH_SHORT).show() }
            .onFailure { android.widget.Toast.makeText(context, "Ekspor PDF gagal: ${it.message}", android.widget.Toast.LENGTH_LONG).show() }
    }
    val masterLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { db.importNikMaster(context, uri) }
            .onSuccess { (total, added) ->
                masterCount = db.blacklistCount()
                android.widget.Toast.makeText(context, "Master terbaca: $total NIK unik; $added data baru ditambahkan.", android.widget.Toast.LENGTH_LONG).show()
            }
            .onFailure { android.widget.Toast.makeText(context, "Impor master gagal: ${it.message}", android.widget.Toast.LENGTH_LONG).show() }
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) runCatching { exportNooBackup(context, uri, db) }
            .onSuccess { android.widget.Toast.makeText(context, "Backup berhasil disimpan", android.widget.Toast.LENGTH_SHORT).show() }
            .onFailure { android.widget.Toast.makeText(context, "Backup gagal: ${it.message}", android.widget.Toast.LENGTH_LONG).show() }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        restoreUri = uri
    }
    var screen by remember { mutableStateOf(Screen.Home) }
    var records by remember { mutableStateOf(db.all()) }
    var editing by remember { mutableStateOf<Noo?>(null) }
    var search by remember { mutableStateOf("") }
    var dateFrom by remember { mutableStateOf("") }
    var dateTo by remember { mutableStateOf("") }
    fun refresh() { records = db.all() }
    MaterialTheme(colorScheme = lightColorScheme(primary = Blue, background = Bg)) {
        Scaffold(
            containerColor = Bg,
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    listOf(Screen.Home to "Beranda", Screen.Form to "Buat NOO",
                        Screen.Records to "Data NOO", Screen.Settings to "Pengaturan").forEach { (s, label) ->
                        NavigationBarItem(screen == s, { screen = s; if (s == Screen.Records || s == Screen.Home) refresh() },
                            icon = { Icon(when(s) {
                                Screen.Home -> Icons.Default.Dashboard
                                Screen.Form -> Icons.Default.AddCircle
                                Screen.Records -> Icons.Default.FolderOpen
                                Screen.Settings -> Icons.Default.Settings
                            }, null) }, label = { Text(label, fontSize = 10.sp) })
                    }
                }
            }
        ) { padding ->
            Box(Modifier.padding(padding)) {
                when (screen) {
                    Screen.Home -> Home(records) { editing = null; screen = Screen.Form }
                    Screen.Form -> NooForm(editing, masterCount, db, validateNik = { value, id -> db.nikDuplicateReason(value, id) },
                        onCancel = { screen = Screen.Records },
                        onSave = { db.save(it); refresh(); editing = null; screen = Screen.Records })
                    Screen.Records -> Records(records.filter {
                        val matchesSearch = search.isBlank() || it.store.contains(search, true) || it.owner.contains(search, true)
                        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it.created))
                        matchesSearch && (dateFrom.isBlank() || day >= dateFrom) && (dateTo.isBlank() || day <= dateTo)
                    }, search, { search = it }, dateFrom, { dateFrom = it }, dateTo, { dateTo = it },
                        { editing = it; screen = Screen.Form }, { db.delete(it); refresh() },
                        { db.history(it) },
                        { exportRows = it; excelLauncher.launch("NOO-Rekap.xlsx") },
                        { exportRows = it; pdfLauncher.launch("NOO-Formulir.pdf") })
                    Screen.Settings -> Settings(masterCount, db, supabase,
                        { masterLauncher.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) },
                        { backupLauncher.launch("NOO-SMART-Backup.zip") },
                        { restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream")) })
                }
            }
        }
        restoreUri?.let { uri ->
            AlertDialog(
                onDismissRequest = { restoreUri = null },
                title = { Text("Pulihkan backup?") },
                text = { Text("Pemulihan akan mengganti seluruh data NOO dan master blacklist di HP ini dengan isi file backup. Pastikan Anda sudah membuat backup terbaru. File backup berisi data pribadi dan tanda tangan.") },
                confirmButton = {
                    TextButton(onClick = {
                        runCatching { importNooBackup(context, uri, db) }
                            .onSuccess {
                                refresh()
                                masterCount = db.blacklistCount()
                                android.widget.Toast.makeText(context, "Backup berhasil dipulihkan", android.widget.Toast.LENGTH_LONG).show()
                            }
                            .onFailure { android.widget.Toast.makeText(context, "Pemulihan gagal: ${it.message}", android.widget.Toast.LENGTH_LONG).show() }
                        restoreUri = null
                    }) { Text("Pulihkan") }
                },
                dismissButton = { TextButton(onClick = { restoreUri = null }) { Text("Batal") } }
            )
        }
    }
}

private fun sameMonth(time: Long): Boolean {
    val f = SimpleDateFormat("yyyyMM", Locale.US)
    return f.format(Date(time)) == f.format(Date())
}

@Composable
private fun Home(records: List<Noo>, create: () -> Unit) {
    val now = System.currentTimeMillis()
    val current = records.count { sameMonth(it.created, now) }
    val monthly = (5 downTo 0).map { offset ->
        val cal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.MONTH, -offset) }
        val count = records.count { sameMonth(it.created, cal.timeInMillis) }
        SimpleDateFormat("MMM", Locale("id")).format(cal.time) to count
    }
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("NOO SMART", color = Blue, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Text("Dashboard", color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Ringkasan berdasarkan data yang tersimpan di HP ini.", color = Color.Gray)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SummaryCard("Total NOO", records.size.toString(), Modifier.weight(1f))
            SummaryCard("Bulan ini", current.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SummaryCard("Diajukan", records.count { it.status == "Diajukan" }.toString(), Modifier.weight(1f))
            SummaryCard("Disetujui", records.count { it.status == "Disetujui" }.toString(), Modifier.weight(1f))
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("Grafik NOO 6 bulan terakhir", fontWeight = FontWeight.Bold, color = Ink)
                Spacer(Modifier.height(14.dp))
                MonthlyChart(monthly)
            }
        }
        Button(onClick = create, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Buat formulir NOO")
        }
    }
}

private fun sameMonth(time: Long, reference: Long): Boolean {
    val a = java.util.Calendar.getInstance().apply { timeInMillis = time }
    val b = java.util.Calendar.getInstance().apply { timeInMillis = reference }
    return a.get(java.util.Calendar.YEAR) == b.get(java.util.Calendar.YEAR) &&
        a.get(java.util.Calendar.MONTH) == b.get(java.util.Calendar.MONTH)
}

@Composable
private fun MonthlyChart(data: List<Pair<String, Int>>) {
    val max = (data.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(140.dp), horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
        data.forEach { (month, count) ->
            Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom, modifier = Modifier.weight(1f)) {
                Text(count.toString(), fontSize = 10.sp, color = Color.Gray)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.width(22.dp).height((82f * count / max).coerceAtLeast(3f).dp)
                    .background(Blue, RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)))
                Spacer(Modifier.height(5.dp))
                Text(month, fontSize = 10.sp, color = Color.Gray)
            }
        }
    }
}

@Composable
private fun SummaryCard(title: String, value: String, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(18.dp)) {
            Text(title, color = Color.Gray, fontSize = 12.sp)
            Text(value, color = Navy, fontWeight = FontWeight.Bold, fontSize = 30.sp)
        }
    }
}

@Composable
private fun RegionPicker(
    label: String,
    value: String,
    options: List<RegionItem>,
    enabled: Boolean = true,
    onSelect: (RegionItem) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    var search by remember(showDialog) { mutableStateOf("") }
    val filtered = remember(options, search) {
        options.asSequence().filter { it.name.contains(search, ignoreCase = true) }.take(300).toList()
    }
    OutlinedButton(
        onClick = { showDialog = true },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(label, fontSize = 11.sp, color = Color.Gray)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (value.isBlank()) "Pilih $label" else value, color = if (value.isBlank()) Color.Gray else Ink)
                Icon(Icons.Default.ArrowDropDown, null)
            }
        }
    }
    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Pilih $label") },
            text = {
                Column(Modifier.heightIn(max = 430.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = search, onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Cari $label…") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        singleLine = true
                    )
                    if (filtered.isEmpty()) {
                        Text("Wilayah tidak ditemukan.", color = Color.Gray)
                    } else {
                        LazyColumn(Modifier.weight(1f)) {
                            items(filtered, key = { it.code }) { option ->
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        onSelect(option)
                                        showDialog = false
                                    }.padding(vertical = 11.dp, horizontal = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(option.name, color = Ink)
                                    if (option.name == value) Icon(Icons.Default.Check, null, tint = Blue)
                                }
                                Divider()
                            }
                        }
                        if (options.size > 300 && filtered.size == 300) {
                            Text("Ketik nama lebih spesifik untuk mempersempit daftar.", color = Color.Gray, fontSize = 11.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDialog = false }) { Text("Tutup") } }
        )
    }
}

@Composable
private fun NooForm(initial: Noo?, masterCount: Int, db: NooDb, validateNik: (String, Long) -> String?, onCancel: () -> Unit, onSave: (Noo) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var gpsPoint by remember(initial) { mutableStateOf(
        if (initial?.latitude != null && initial.longitude != null && initial.gpsAccuracy != null && initial.gpsCaptured != null)
            GpsPoint(initial.latitude, initial.longitude, initial.gpsAccuracy, initial.gpsCaptured) else null
    ) }
    var gpsBusy by remember { mutableStateOf(false) }
    val gpsPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            scope.launch {
                gpsBusy = true
                val point = captureFreshGpsPoint(context)
                gpsPoint = point
                gpsBusy = false
            }
        }
    }
    var division by remember(initial) { mutableStateOf(initial?.division ?: "") }
    var store by remember(initial) { mutableStateOf(initial?.store ?: "") }
    var address by remember(initial) { mutableStateOf(initial?.address ?: "") }
    var village by remember(initial) { mutableStateOf(if (initial?.villageCode.isNullOrBlank()) "" else initial.village) }
    var district by remember(initial) { mutableStateOf(if (initial?.districtCode.isNullOrBlank()) "" else initial.district) }
    var payment by remember(initial) { mutableStateOf(initial?.payment ?: "Tunai") }
    var invoice by remember(initial) { mutableStateOf(initial?.invoiceLimit ?: "") }
    var rupiah by remember(initial) { mutableStateOf(initial?.rupiahLimit ?: "") }
    var owner by remember(initial) { mutableStateOf(initial?.owner ?: "") }
    var ktp by remember(initial) { mutableStateOf(initial?.ktp ?: "") }
    var phone by remember(initial) { mutableStateOf(initial?.phone ?: "") }
    var ownerSign by remember(initial) { mutableStateOf(initial?.ownerSign ?: "") }
    var salesSign by remember(initial) { mutableStateOf(initial?.salesSign ?: "") }
    var status by remember(initial) {
        mutableStateOf(initial?.status?.takeIf { it == "Draft" || it == "Diajukan" } ?: "Draft")
    }
    var provinceCode by remember(initial) { mutableStateOf(initial?.provinceCode ?: "") }
    var province by remember(initial) { mutableStateOf(initial?.province ?: "") }
    var regencyCode by remember(initial) { mutableStateOf(initial?.regencyCode ?: "") }
    var regency by remember(initial) { mutableStateOf(initial?.regency ?: "") }
    var districtCode by remember(initial) { mutableStateOf(initial?.districtCode ?: "") }
    var villageCode by remember(initial) { mutableStateOf(initial?.villageCode ?: "") }
    val provinceOptions = remember(db) { db.provinces() }
    val regencyOptions = remember(provinceCode) { db.regencies(provinceCode) }
    val districtOptions = remember(regencyCode) { db.districts(regencyCode) }
    val villageOptions = remember(districtCode) { db.villages(districtCode) }
    var errorText by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(if (initial == null) "Formulir NOO" else "Edit NOO", fontSize = 25.sp,
                fontWeight = FontWeight.Bold, color = Ink)
            Text("Isi data outlet. Semua data disimpan di HP ini.", color = Color.Gray, fontSize = 12.sp)
            Text(
                if (masterCount > 0) "Master blacklist aktif: $masterCount NIK."
                else "Peringatan: master blacklist belum diimpor. Duplikasi antar-HP belum dapat diperiksa.",
                color = if (masterCount > 0) Color(0xFF16804A) else Color(0xFFB42318), fontSize = 11.sp
            )
        }
        item { Section("Identitas outlet") }
        
        item { Field("Divisi", division) { division = it } }
        item { Field("Nama toko *", store) { store = it } }
        item { Field("Alamat", address) { address = it } }
        item { Section("Wilayah outlet") }
        item {
            RegionPicker("Provinsi", province, provinceOptions) { selected ->
                provinceCode = selected.code; province = selected.name
                regencyCode = ""; regency = ""; districtCode = ""; district = ""; villageCode = ""; village = ""
            }
        }
        item {
            RegionPicker("Kabupaten / Kota", regency, regencyOptions, provinceCode.isNotBlank()) { selected ->
                regencyCode = selected.code; regency = selected.name
                districtCode = ""; district = ""; villageCode = ""; village = ""
            }
        }
        item {
            RegionPicker("Kecamatan", district, districtOptions, regencyCode.isNotBlank()) { selected ->
                districtCode = selected.code; district = selected.name; villageCode = ""; village = ""
            }
        }
        item {
            RegionPicker("Desa / Kelurahan", village, villageOptions, districtCode.isNotBlank()) { selected ->
                villageCode = selected.code; village = selected.name
            }
        }
        item { Section("Pemilik toko") }
        item { Field("Nama pemilik *", owner) { owner = it } }
        item { Field("NIK / No. KTP (16 digit) *", ktp, keyboardType = KeyboardType.Number) { ktp = normalizeNik(it).take(16) } }
        item { Field("Nomor HP *", phone, keyboardType = KeyboardType.Phone) { phone = it.filter(Char::isDigit) } }
        item { Section("Pembayaran") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(payment == "Tunai", { payment = "Tunai" }, label = { Text("Tunai") })
                FilterChip(payment == "Kredit", { payment = "Kredit" }, label = { Text("Kredit") })
            }
        }
        item { Field("Limit invoice", invoice, keyboardType = KeyboardType.Number) { invoice = it.filter(Char::isDigit) } }
        item { Field("Limit rupiah", rupiah, prefix = "Rp.", keyboardType = KeyboardType.Number) { rupiah = formatRupiah(it) } }
        item { Section("Lokasi outlet (GPS untuk pengajuan)") }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (gpsPoint == null) {
                        Text("Lokasi belum direkam. Ambil titik GPS sebelum menyimpan pengajuan.", color = Color(0xFFB42318), fontSize = 12.sp)
                    } else {
                        Text("Koordinat: %.6f, %.6f".format(Locale.US, gpsPoint!!.latitude, gpsPoint!!.longitude),
                            color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text("Akurasi: %.0f meter • %s".format(Locale.US, gpsPoint!!.accuracyMeters,
                            SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale("id")).format(Date(gpsPoint!!.capturedAtMillis))),
                            color = Color.Gray, fontSize = 11.sp)
                    }
                    Button(
                        onClick = {
                            gpsPermissionLauncher.launch(arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            ))
                        },
                        enabled = !gpsBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (gpsBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Default.MyLocation, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (gpsBusy) "Mengambil lokasi…" else if (gpsPoint == null) "Ambil titik GPS" else "Ambil ulang titik GPS")
                    }
                }
            }
        }
        item { Section("Status pengajuan") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(status == "Draft", { status = "Draft" }, label = { Text("Draft") })
                FilterChip(status == "Diajukan", { status = "Diajukan" }, label = { Text("Diajukan") })
            }
            Text("Status Disetujui/Ditolak hanya dapat diberikan oleh Admin.", color = Color.Gray, fontSize = 11.sp)
        }
        item { Section("Tanda tangan pemilik toko") }
        item { SignaturePad(ownerSign) { ownerSign = it } }
        item { Section("Tanda tangan Sales") }
        item { SignaturePad(salesSign) { salesSign = it } }
        if (errorText.isNotBlank()) item { Text(errorText, color = Color.Red, fontSize = 12.sp) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Batal") }
                Button(onClick = {
                    val validation = when {
                        store.isBlank() || owner.isBlank() || phone.isBlank() || ktp.isBlank() ->
                            "Nama toko, nama pemilik, NIK, dan nomor HP wajib diisi."
                        provinceCode.isBlank() || regencyCode.isBlank() || districtCode.isBlank() || villageCode.isBlank() ->
                            "Pilih provinsi, kabupaten/kota, kecamatan, dan desa/kelurahan."
                        normalizeNik(ktp).length != 16 -> "NIK wajib terdiri dari tepat 16 digit."
                        status == "Diajukan" && gpsPoint == null ->
                            "Lokasi GPS outlet wajib direkam sebelum mengajukan NOO."
                        gpsPoint != null && gpsPoint!!.accuracyMeters > 100f ->
                            "Akurasi GPS masih lebih dari 100 meter. Ambil ulang lokasi di area terbuka."
                        gpsPoint != null && (gpsPoint!!.capturedAtMillis > System.currentTimeMillis() ||
                            System.currentTimeMillis() - gpsPoint!!.capturedAtMillis > 10 * 60 * 1000L) ->
                            "Waktu rekaman GPS tidak valid atau sudah lebih dari 10 menit. Ambil ulang sebelum menyimpan."
                        else -> validateNik(ktp, initial?.id ?: 0L)
                    }
                    if (validation != null) errorText = validation
                    else onSave(Noo(initial?.id ?: 0, division, store, address, village,
                        district, payment, invoice, rupiah, owner, ktp, phone, ownerSign, salesSign,
                        initial?.created ?: System.currentTimeMillis(), status,
                        provinceCode, province, regencyCode, regency, districtCode, villageCode,
                        gpsPoint?.latitude, gpsPoint?.longitude, gpsPoint?.accuracyMeters, gpsPoint?.capturedAtMillis,
                        initial?.clientId ?: java.util.UUID.randomUUID().toString(),
                        initial?.ownerUserId ?: "", true))
                }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Save, null); Spacer(Modifier.width(5.dp)); Text("Simpan")
                }
            }
        }
    }
}

@Composable
private fun SignaturePad(value: String, onChange: (String) -> Unit) {
    val points = remember(value) { mutableStateListOf<Offset>().apply {
        if (value.isNotBlank()) value.split(";").forEach { pair ->
            val p = pair.split(","); if (p.size == 2) runCatching { add(Offset(p[0].toFloat(), p[1].toFloat())) }
        }
    } }
    Column {
        Canvas(Modifier.fillMaxWidth().height(110.dp).background(Color.White, RoundedCornerShape(10.dp))
            .pointerInput(Unit) { detectDragGestures(onDragStart = { points.clear(); points.add(it) },
                onDrag = { change, _ -> points.add(change.position); change.consume() },
                onDragEnd = { onChange(points.joinToString(";") { p -> p.x.toString() + "," + p.y.toString() }) }) }) {
            drawRoundRect(Color.LightGray, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            if (points.size > 1) {
                val path = ComposePath().apply { moveTo(points.first().x, points.first().y); points.drop(1).forEach { lineTo(it.x, it.y) } }
                drawPath(path, Color.Black, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            }
        }
        TextButton(onClick = { points.clear(); onChange("") }) { Text("Hapus tanda tangan") }
    }
}
@Composable
private fun Section(text: String) {
    Text(text, color = Navy, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        modifier = Modifier.padding(top = 8.dp))
}

private fun formatRupiah(input: String): String {
    val digits = input.filter(Char::isDigit).trimStart('0')
    if (digits.isEmpty()) return ""
    return digits.reversed().chunked(3).joinToString(".").reversed()
}

@Composable
private fun Field(label: String, value: String, prefix: String? = null, keyboardType: KeyboardType = KeyboardType.Text, change: (String) -> Unit) {
    OutlinedTextField(value, change, label = { Text(label) },
        leadingIcon = if (prefix != null) ({ Text(prefix, fontWeight = FontWeight.SemiBold) }) else null,
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType))
}

@Composable
private fun DateFilterButton(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val calendar = remember(value) {
        java.util.Calendar.getInstance().apply {
            if (value.isNotBlank()) runCatching {
                val parts = value.split("-")
                set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt())
            }
        }
    }
    OutlinedButton(onClick = {
        android.app.DatePickerDialog(context, { _, year, month, day ->
            onChange(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day))
        }, calendar.get(java.util.Calendar.YEAR), calendar.get(java.util.Calendar.MONTH),
            calendar.get(java.util.Calendar.DAY_OF_MONTH)).show()
    }, modifier = modifier) {
        Column {
            Text(label, fontSize = 10.sp)
            Text(if (value.isBlank()) "Semua tanggal" else value, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Records(data: List<Noo>, search: String, onSearch: (String) -> Unit,
                    dateFrom: String, onDateFrom: (String) -> Unit, dateTo: String, onDateTo: (String) -> Unit,
                    edit: (Noo) -> Unit, delete: (Long) -> Unit,
                    history: (Long) -> List<String>,
                    exportExcel: (List<Noo>) -> Unit, exportPdf: (List<Noo>) -> Unit) {
    var historyItem by remember { mutableStateOf<Noo?>(null) }
    var deleteItem by remember { mutableStateOf<Noo?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text("Data NOO", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink,
            modifier = Modifier.padding(top = 18.dp))
        OutlinedTextField(search, onSearch, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Cari toko atau pemilik") }, leadingIcon = { Icon(Icons.Default.Search, null) },
            shape = RoundedCornerShape(12.dp), singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DateFilterButton("Dari tanggal", dateFrom, onDateFrom, Modifier.weight(1f))
            DateFilterButton("Sampai tanggal", dateTo, onDateTo, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { onDateFrom(""); onDateTo("") }, enabled = dateFrom.isNotBlank() || dateTo.isNotBlank()) {
                Text("Hapus filter tanggal")
            }
            Text("Hasil: " + data.size, modifier = Modifier.padding(top = 10.dp), color = Color.Gray, fontSize = 12.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { exportExcel(data) }, enabled = data.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Ekspor Excel") }
            OutlinedButton(onClick = { exportPdf(data) }, enabled = data.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Ekspor PDF") }
        }
        if (data.isEmpty()) {
            Text("Belum ada data NOO. Tekan Buat NOO untuk mulai.", color = Color.Gray,
                modifier = Modifier.padding(24.dp))
        } else {
            LazyColumn(contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                items(data, key = { it.id }) { item ->
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            Text(item.store, fontWeight = FontWeight.Bold, color = Ink, fontSize = 16.sp)
                            Text(item.owner, color = Color.Gray, fontSize = 12.sp)
                            Text(item.address, color = Color.Gray, fontSize = 11.sp)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(item.status, color = when (item.status) {
                                    "Disetujui" -> Color(0xFF16804A)
                                    "Ditolak" -> Color(0xFFB42318)
                                    "Diajukan" -> Blue
                                    else -> Color.Gray
                                }, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Text(SimpleDateFormat("dd MMM yyyy", Locale("id")).format(Date(item.created)),
                                    color = Color.Gray, fontSize = 11.sp)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { historyItem = item }) {
                                    Icon(Icons.Default.History, null); Text("Riwayat")
                                }
                                if (item.syncPending || item.status == "Draft" || item.status == "Ditolak") {
                                    TextButton(onClick = { edit(item) }) {
                                        Icon(Icons.Default.Edit, null); Text("Edit")
                                    }
                                }
                                if (item.syncPending) {
                                    TextButton(onClick = { deleteItem = item }) {
                                        Icon(Icons.Default.Delete, null, tint = Color.Red); Text("Hapus", color = Color.Red)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    historyItem?.let { selected ->
        AlertDialog(
            onDismissRequest = { historyItem = null },
            title = { Text("Riwayat • ${selected.store}") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    val logs = history(selected.id)
                    if (logs.isEmpty()) Text("Belum ada riwayat.")
                    else logs.forEach { Text(it, Modifier.padding(vertical = 5.dp), fontSize = 12.sp) }
                }
            },
            confirmButton = { TextButton(onClick = { historyItem = null }) { Text("Tutup") } }
        )
    }
    deleteItem?.let { selected ->
        AlertDialog(
            onDismissRequest = { deleteItem = null },
            title = { Text("Hapus NOO?") },
            text = { Text("Data ${selected.store} akan dihapus dari daftar pada perangkat ini.") },
            confirmButton = {
                TextButton(onClick = { delete(selected.id); deleteItem = null }) { Text("Hapus", color = Color.Red) }
            },
            dismissButton = { TextButton(onClick = { deleteItem = null }) { Text("Batal") } }
        )
    }
}

@Composable
private fun Settings(
    masterCount: Int,
    db: NooDb,
    supabase: SupabaseClient,
    importMaster: () -> Unit,
    createBackup: () -> Unit,
    restoreBackup: () -> Unit
) {
    val config = supabase.savedConfig()
    var projectUrl by remember(supabase) { mutableStateOf(config.projectUrl) }
    var publishableKey by remember(supabase) { mutableStateOf(config.publishableKey) }
    var email by remember(supabase) { mutableStateOf("") }
    var password by remember(supabase) { mutableStateOf("") }
    var session by remember(supabase) { mutableStateOf(supabase.loadSession()) }
    var loginBusy by remember { mutableStateOf(false) }
    var authMessage by remember { mutableStateOf("") }
    var syncMessage by remember { mutableStateOf("") }
    var syncBusy by remember { mutableStateOf(false) }
    var cloudOutlets by remember { mutableStateOf<List<CloudOutlet>>(emptyList()) }
    var cloudNotifications by remember { mutableStateOf<List<CloudNotification>>(emptyList()) }
    var cloudAuditLogs by remember { mutableStateOf<List<CloudAuditLog>>(emptyList()) }
    val scope = rememberCoroutineScope()

    suspend fun refreshCloud() {
        val snapshot = supabase.refreshCloudSnapshot()
        db.applyCloudStatuses(snapshot.outlets)
        cloudOutlets = snapshot.outlets
        cloudNotifications = snapshot.notifications
        cloudAuditLogs = snapshot.auditLogs
    }

    LaunchedEffect(supabase) {
        session = runCatching { supabase.validSession() }.getOrNull()
    }

    LaunchedEffect(session?.userId) {
        if (session != null) {
            runCatching { refreshCloud() }
                .onFailure { syncMessage = "Belum dapat memuat data cloud: ${it.message}" }
        } else {
            cloudOutlets = emptyList()
            cloudNotifications = emptyList()
            cloudAuditLogs = emptyList()
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Pengaturan", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink)
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Akun dan koneksi Supabase", fontWeight = FontWeight.Bold)
                Text(
                    "SQLite tetap bekerja offline. Masukkan URL project dan publishable key Supabase untuk mengaktifkan login.",
                    color = Color.Gray, fontSize = 12.sp
                )
                Field("Project URL", projectUrl) { projectUrl = it }
                Field("Publishable key", publishableKey) { publishableKey = it }
                if (session == null) {
                    Field("Email", email, keyboardType = KeyboardType.Email) { email = it }
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                loginBusy = true
                                authMessage = ""
                                try {
                                    session = supabase.signIn(projectUrl, publishableKey, email, password)
                                    password = ""
                                    authMessage = "Login berhasil. Role: ${session?.role}."
                                } catch (error: Exception) {
                                    authMessage = error.message ?: "Login Supabase gagal."
                                } finally {
                                    loginBusy = false
                                }
                            }
                        },
                        enabled = !loginBusy && projectUrl.isNotBlank() && publishableKey.isNotBlank() &&
                            email.isNotBlank() && password.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (loginBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Default.Login, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (loginBusy) "Menghubungkan…" else "Login Supabase")
                    }
                } else {
                    Text("Terhubung: ${session?.email}", fontWeight = FontWeight.SemiBold)
                    Text("Hak akses: ${session?.role?.uppercase(Locale.US)}", color = Blue, fontSize = 12.sp)
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                loginBusy = true
                                runCatching { supabase.signOut() }
                                session = null
                                authMessage = "Anda sudah logout."
                                loginBusy = false
                            }
                        },
                        enabled = !loginBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Logout, null); Spacer(Modifier.width(6.dp)); Text("Logout")
                    }
                }
                if (session != null) {
                    Button(
                        onClick = {
                            scope.launch {
                                syncBusy = true
                                syncMessage = ""
                                try {
                                    val result = supabase.syncPending(db)
                                    cloudOutlets = result.outlets
                                    cloudNotifications = result.notifications
                                    cloudAuditLogs = result.auditLogs
                                    syncMessage = "Sinkronisasi selesai: ${result.uploaded} data lokal dikirim. Data cloud: ${result.outlets.size} outlet."
                                } catch (error: Exception) {
                                    syncMessage = error.message ?: "Sinkronisasi gagal."
                                } finally {
                                    syncBusy = false
                                }
                            }
                        },
                        enabled = !syncBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (syncBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Default.Sync, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (syncBusy) "Menyinkronkan…" else "Sinkronkan data lokal")
                    }
                }
                if (authMessage.isNotBlank()) Text(authMessage, color = if (session != null) Blue else Color(0xFFB42318), fontSize = 12.sp)
                if (syncMessage.isNotBlank()) Text(syncMessage, color = if (syncMessage.contains("gagal") || syncMessage.contains("Belum")) Color(0xFFB42318) else Blue, fontSize = 12.sp)
                Text(
                    "Sesi login disimpan terenkripsi dengan Android Keystore. Hanya fingerprint SHA-256 NIK yang dikirim; NIK mentah tetap di HP. SQLite tetap dapat dipakai offline.",
                    color = Color.Gray, fontSize = 11.sp
                )
            }
        }
        if (session != null) {
            if (session?.role == "admin") {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Peta semua outlet", fontWeight = FontWeight.Bold)
                        Text("Peta memerlukan internet. Titik hanya ditampilkan untuk outlet yang memiliki koordinat GPS.", color = Color.Gray, fontSize = 11.sp)
                        AdminOutletMap(cloudOutlets)
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (session?.role == "admin") "Verifikasi NOO" else "Status outlet tersinkron", fontWeight = FontWeight.Bold)
                    if (cloudOutlets.isEmpty()) {
                        Text("Belum ada data outlet dari server.", color = Color.Gray, fontSize = 12.sp)
                    } else {
                        cloudOutlets.forEach { outlet ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(outlet.storeName, fontWeight = FontWeight.SemiBold, color = Ink)
                                Text("${outlet.ownerName} • ${outlet.regency} • ${outlet.status}", color = Color.Gray, fontSize = 11.sp)
                                Text(outlet.address, color = Color.Gray, fontSize = 11.sp)
                                if (session?.role == "admin" && outlet.status == "Diajukan") {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    syncBusy = true
                                                    runCatching {
                                                        supabase.setOutletDecision(outlet.id, true)
                                                        refreshCloud()
                                                    }.onFailure { syncMessage = it.message ?: "Gagal menyetujui NOO." }
                                                    syncBusy = false
                                                }
                                            },
                                            enabled = !syncBusy,
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Setujui") }
                                        OutlinedButton(
                                            onClick = {
                                                scope.launch {
                                                    syncBusy = true
                                                    runCatching {
                                                        supabase.setOutletDecision(outlet.id, false, "Data ditolak oleh Admin")
                                                        refreshCloud()
                                                    }.onFailure { syncMessage = it.message ?: "Gagal menolak NOO." }
                                                    syncBusy = false
                                                }
                                            },
                                            enabled = !syncBusy,
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Tolak") }
                                    }
                                }
                            }
                            Divider()
                        }
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Riwayat audit cloud", fontWeight = FontWeight.Bold)
                    if (cloudAuditLogs.isEmpty()) {
                        Text("Belum ada aktivitas tersimpan di server.", color = Color.Gray, fontSize = 12.sp)
                    } else {
                        cloudAuditLogs.take(100).forEach { log ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(log.action, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                Text(log.detail, color = Color.Gray, fontSize = 11.sp)
                                Text(log.createdAt, color = Color.Gray, fontSize = 10.sp)
                            }
                            Divider()
                        }
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Notifikasi", fontWeight = FontWeight.Bold)
                    if (cloudNotifications.isEmpty()) {
                        Text("Belum ada notifikasi.", color = Color.Gray, fontSize = 12.sp)
                    } else {
                        cloudNotifications.forEach { notice ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(notice.title, fontWeight = if (notice.readAt == null) FontWeight.Bold else FontWeight.Normal)
                                    Text(notice.body, fontSize = 12.sp, color = Color.Gray)
                                    Text(notice.createdAt, fontSize = 10.sp, color = Color.Gray)
                                }
                                if (notice.readAt == null) {
                                    TextButton(onClick = {
                                        scope.launch {
                                            runCatching {
                                                supabase.markNotificationRead(notice.id)
                                                refreshCloud()
                                            }.onFailure { syncMessage = it.message ?: "Gagal memperbarui notifikasi." }
                                        }
                                    }) { Text("Tandai dibaca") }
                                }
                            }
                            Divider()
                        }
                    }
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Master blacklist NIK", fontWeight = FontWeight.Bold)
                Text("$masterCount NIK unik berada di master blacklist.")
                Text("Master ALL CUST sudah tertanam dan dimuat otomatis di HP ini. Impor manual hanya diperlukan bila ada file pembaruan; data baru akan digabung tanpa menghapus blacklist lama.",
                    color = Color.Gray, fontSize = 12.sp)
                Button(onClick = importMaster, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.UploadFile, null); Spacer(Modifier.width(6.dp)); Text("Impor pembaruan master (opsional)")
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Backup dan pemulihan", fontWeight = FontWeight.Bold)
                Text("Simpan data NOO, tanda tangan, status, riwayat, dan master blacklist untuk dipindahkan ke HP lain.")
                Button(onClick = createBackup, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Backup, null); Spacer(Modifier.width(6.dp)); Text("Buat backup")
                }
                OutlinedButton(onClick = restoreBackup, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Restore, null); Spacer(Modifier.width(6.dp)); Text("Pulihkan backup")
                }
                Text("File backup mengandung data pribadi (NIK, nomor HP, dan tanda tangan). Simpan di lokasi yang aman.",
                    color = Color(0xFF9A6700), fontSize = 11.sp)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Mode penyimpanan", fontWeight = FontWeight.Bold)
                Text("SQLite lokal tetap menjadi penyimpanan utama dan tetap dapat dipakai tanpa internet.")
                Text("Login, sinkronisasi antrean lokal, verifikasi Admin, peta outlet, dan notifikasi database menggunakan Supabase. Data formulir tetap tersimpan lokal saat offline.", color = Color.Gray, fontSize = 12.sp)
            }
        }
        Text("Data wilayah offline: 38 provinsi, 514 kabupaten/kota, 7.285 kecamatan, 83.762 desa/kelurahan.", color = Color.Gray, fontSize = 11.sp)
        Text("Sumber: Kepmendagri No. 300.2.2-2138 Tahun 2025 • Lisensi MIT.", color = Color.Gray, fontSize = 10.sp)
        Text("NOO SMART • Versi 0.6.0 • Offline", color = Color.Gray, fontSize = 12.sp)
    }
}


@Composable
private fun AdminOutletMap(outlets: List<CloudOutlet>) {
    val html = remember(outlets) {
        val points = JSONArray()
        outlets.filter { it.latitude != null && it.longitude != null }.forEach { outlet ->
            points.put(JSONObject()
                .put("lat", outlet.latitude)
                .put("lng", outlet.longitude)
                .put("store", outlet.storeName)
                .put("owner", outlet.ownerName)
                .put("status", outlet.status)
                .put("address", outlet.address))
        }
        val data = points.toString()
            .replace("<", "\\u003c")
            .replace(">", "\\u003e")
            .replace("&", "\\u0026")
        """
        <!doctype html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
          <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css">
          <style>html,body,#map{height:100%;margin:0;padding:0} .leaflet-popup-content{font:14px Arial,sans-serif}</style>
        </head>
        <body>
          <div id="map"></div>
          <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
          <script>
            const points = $data;
            const map = L.map('map').setView([-2.2,117.3],5);
            L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png',{
              maxZoom:19, attribution:'&copy; OpenStreetMap contributors'
            }).addTo(map);
            const bounds=[];
            points.forEach(p=>{
              const marker=L.marker([p.lat,p.lng]).addTo(map);
              const box=document.createElement('div');
              const name=document.createElement('strong'); name.textContent=p.store; box.appendChild(name);
              const owner=document.createElement('div'); owner.textContent=p.owner; box.appendChild(owner);
              const status=document.createElement('div'); status.textContent=p.status; box.appendChild(status);
              const address=document.createElement('div'); address.textContent=p.address; box.appendChild(address);
              marker.bindPopup(box); bounds.push([p.lat,p.lng]);
            });
            if(bounds.length) map.fitBounds(bounds,{padding:[20,20],maxZoom:13});
          </script>
        </body>
        </html>
        """.trimIndent()
    }
    if (outlets.none { it.latitude != null && it.longitude != null }) {
        Text("Belum ada titik koordinat untuk ditampilkan.", color = Color.Gray, fontSize = 12.sp)
    } else {
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(320.dp),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = WebViewClient()
                    loadDataWithBaseURL("https://unpkg.com/", html, "text/html", "UTF-8", null)
                }
            },
            update = { view ->
                view.loadDataWithBaseURL("https://unpkg.com/", html, "text/html", "UTF-8", null)
            }
        )
    }
}
