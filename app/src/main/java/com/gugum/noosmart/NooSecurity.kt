package com.gugum.noosmart

import android.content.Context
import android.net.Uri
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

fun normalizeNik(value: String): String = value.filter { it in '0'..'9' }

/**
 * Full SHA-256 fingerprint for new imports and server-side duplicate checks.
 * Never upload the raw NIK to Supabase.
 */
fun nikDigest(value: String): String {
    val bytes = MessageDigest.getInstance("SHA-256")
        .digest(normalizeNik(value).toByteArray(Charsets.US_ASCII))
    return bytes.joinToString("") { "%02x".format(it) }
}

/**
 * Compatibility fingerprint used only by the historical bundled seed.
 * The original NIK values are not present in that compact seed, so its
 * 32-bit fingerprints cannot be upgraded or reversed into SHA-256 values.
 */
fun legacyNikDigest(value: String): String {
    val bytes = MessageDigest.getInstance("SHA-256")
        .digest(normalizeNik(value).toByteArray(Charsets.US_ASCII))
    return bytes.take(4).joinToString("") { "%02x".format(it) }
}

/** Keeps current full SHA-256 entries and historical 32-bit entries intact in restored backups. */
internal fun normalizeRestoredNikHash(value: String): String {
    val hash = value.lowercase(Locale.US)
    require(hash.matches(Regex("(?:[0-9a-f]{8}|[0-9a-f]{64})"))) {
        "Fingerprint blacklist pada backup tidak valid."
    }
    return hash
}

fun loadBundledNikFingerprints(context: Context): List<Long> {
    val parts = context.assets.list("nik_seed")?.filter { it.endsWith(".b64") }?.sorted().orEmpty()
    require(parts.size == 5) { "Paket master NIK bawaan tidak lengkap." }
    val encoded = buildString {
        parts.forEach { part ->
            append(context.assets.open("nik_seed/$part").bufferedReader().use { it.readText().trim() })
        }
    }
    val bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
    val values = ArrayList<Long>(8808)
    var index = 0
    var previous = 0L
    while (index < bytes.size) {
        var delta = 0L
        var shift = 0
        var current: Int
        do {
            require(index < bytes.size && shift <= 28) { "Paket master NIK rusak." }
            current = bytes[index++].toInt() and 0xff
            delta = delta or ((current and 0x7f).toLong() shl shift)
            shift += 7
        } while (current and 0x80 != 0)
        previous += delta
        require(previous in 0L..0xffffffffL) { "Fingerprint master NIK tidak valid." }
        values += previous
    }
    require(values.size == 8808 && values.zipWithNext().all { it.first < it.second }) {
        "Jumlah atau urutan master NIK bawaan tidak valid."
    }
    return values
}

fun readNikValuesFromXlsx(context: Context, uri: Uri): Set<String> {
    val entries = mutableMapOf<String, ByteArray>()
    val input = context.contentResolver.openInputStream(uri)
        ?: throw IllegalArgumentException("File master tidak dapat dibuka.")
    ZipInputStream(input).use { zip ->
        var entry = zip.nextEntry
        while (entry != null) {
            if (!entry.isDirectory) entries[entry.name] = zip.readBytes()
            zip.closeEntry()
            entry = zip.nextEntry
        }
    }

    val sheet = entries["xl/worksheets/sheet1.xml"]
        ?: throw IllegalArgumentException("Sheet pertama tidak ditemukan. Pastikan file berformat .xlsx.")
    val shared = entries["xl/sharedStrings.xml"]?.let(::parseSharedStrings).orEmpty()
    val parser = Xml.newPullParser()
    parser.setInput(ByteArrayInputStream(sheet), "UTF-8")
    val result = linkedSetOf<String>()
    var cellRef = ""
    var cellType = ""
    var value = ""
    var inlineValue = ""
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
        when {
            event == XmlPullParser.START_TAG && parser.name == "c" -> {
                cellRef = parser.getAttributeValue(null, "r") ?: ""
                cellType = parser.getAttributeValue(null, "t") ?: ""
                value = ""
                inlineValue = ""
            }
            event == XmlPullParser.START_TAG && parser.name == "v" -> value = parser.nextText()
            event == XmlPullParser.START_TAG && parser.name == "t" && cellType == "inlineStr" ->
                inlineValue += parser.nextText()
            event == XmlPullParser.END_TAG && parser.name == "c" && cellRef.matches(Regex("U[0-9]+")) && cellRef != "U1" -> {
                val raw = when (cellType) {
                    "s" -> shared.getOrNull(value.toIntOrNull() ?: -1).orEmpty()
                    "inlineStr" -> inlineValue
                    else -> value
                }
                val normalized = normalizeNik(raw)
                if (normalized.length == 16) result += normalized
            }
        }
        event = parser.next()
    }
    if (result.isEmpty()) throw IllegalArgumentException("Kolom U (NIK) tidak berisi data yang dapat dibaca.")
    return result
}

private fun parseSharedStrings(bytes: ByteArray): List<String> {
    val parser = Xml.newPullParser()
    parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
    val values = mutableListOf<String>()
    var current: StringBuilder? = null
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
        when {
            event == XmlPullParser.START_TAG && parser.name == "si" -> current = StringBuilder()
            event == XmlPullParser.START_TAG && parser.name == "t" && current != null ->
                current.append(parser.nextText())
            event == XmlPullParser.END_TAG && parser.name == "si" -> {
                values += current?.toString().orEmpty()
                current = null
            }
        }
        event = parser.next()
    }
    return values
}
