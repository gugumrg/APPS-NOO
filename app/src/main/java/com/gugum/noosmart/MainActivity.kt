package com.gugum.noosmart

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Navy = Color(0xFF12345A)
private val Blue = Color(0xFF246BCE)
private val Bg = Color(0xFFF4F7FB)
private val Ink = Color(0xFF17263C)

data class Noo(
    val id: Long = 0, val division: String = "",
    val store: String = "", val address: String = "", val village: String = "",
    val district: String = "", val payment: String = "Tunai", val invoiceLimit: String = "",
    val rupiahLimit: String = "", val owner: String = "", val ktp: String = "",
    val phone: String = "", val ownerSign: String = "", val salesSign: String = "", val created: Long = System.currentTimeMillis()
)

private class NooDb(context: android.content.Context) :
    SQLiteOpenHelper(context, "noo_local.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE noo (
            id INTEGER PRIMARY KEY AUTOINCREMENT, code TEXT, division TEXT, store TEXT NOT NULL,
            address TEXT, village TEXT, district TEXT, payment TEXT, invoiceLimit TEXT,
            rupiahLimit TEXT, owner TEXT, ktp TEXT, phone TEXT, ownerSign TEXT NOT NULL DEFAULT '', salesSign TEXT NOT NULL DEFAULT '', created INTEGER NOT NULL)""")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE noo ADD COLUMN ownerSign TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE noo ADD COLUMN salesSign TEXT NOT NULL DEFAULT ''")
        }
    }
    fun all(query: String = ""): List<Noo> {
        val result = mutableListOf<Noo>()
        val c = readableDatabase.query("noo", null,
            if (query.isBlank()) null else "store LIKE ? OR owner LIKE ? OR code LIKE ?",
            if (query.isBlank()) null else arrayOf("%$query%", "%$query%", "%$query%"),
            null, null, "created DESC")
        c.use { while (it.moveToNext()) result += Noo(
            it.getLong(it.getColumnIndexOrThrow("id")),
            it.getString(it.getColumnIndexOrThrow("division")) ?: "",
            it.getString(it.getColumnIndexOrThrow("store")) ?: "",
            it.getString(it.getColumnIndexOrThrow("address")) ?: "",
            it.getString(it.getColumnIndexOrThrow("village")) ?: "",
            it.getString(it.getColumnIndexOrThrow("district")) ?: "",
            it.getString(it.getColumnIndexOrThrow("payment")) ?: "Tunai",
            it.getString(it.getColumnIndexOrThrow("invoiceLimit")) ?: "",
            it.getString(it.getColumnIndexOrThrow("rupiahLimit")) ?: "",
            it.getString(it.getColumnIndexOrThrow("owner")) ?: "",
            it.getString(it.getColumnIndexOrThrow("ktp")) ?: "",
            it.getString(it.getColumnIndexOrThrow("phone")) ?: "",
            it.getString(it.getColumnIndexOrThrow("ownerSign")) ?: "",
            it.getString(it.getColumnIndexOrThrow("salesSign")) ?: "",
            it.getLong(it.getColumnIndexOrThrow("created"))
        ) }
        return result
    }
    fun save(n: Noo): Long {
        val v = ContentValues().apply {
            put("division", n.division); put("store", n.store)
            put("address", n.address); put("village", n.village); put("district", n.district)
            put("payment", n.payment); put("invoiceLimit", n.invoiceLimit)
            put("rupiahLimit", n.rupiahLimit); put("owner", n.owner); put("ktp", n.ktp)
            put("phone", n.phone); put("ownerSign", n.ownerSign); put("salesSign", n.salesSign); put("created", n.created)
        }
        return if (n.id == 0L) writableDatabase.insert("noo", null, v)
        else { writableDatabase.update("noo", v, "id=?", arrayOf(n.id.toString())); n.id }
    }
    fun delete(id: Long) { writableDatabase.delete("noo", "id=?", arrayOf(id.toString())) }
}

class MainActivity : ComponentActivity() {
    private lateinit var db: NooDb
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = NooDb(this)
        setContent { NooApp(db) }
    }
}

private enum class Screen { Home, Form, Records, Settings }

@Composable
private fun NooApp(db: NooDb) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var exportRows by remember { mutableStateOf<List<Noo>>(emptyList()) }
    val excelLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.ms-excel")) { uri ->
        if (uri != null) runCatching { exportNooExcel(context, uri, exportRows) }
            .onFailure { android.widget.Toast.makeText(context, "Ekspor Excel gagal", android.widget.Toast.LENGTH_LONG).show() }
    }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) runCatching { exportNooPdf(context, uri, exportRows) }
            .onFailure { android.widget.Toast.makeText(context, "Ekspor PDF gagal", android.widget.Toast.LENGTH_LONG).show() }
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
                    Screen.Home -> Home(records) {
                        editing = null; screen = Screen.Form
                    }
                    Screen.Form -> NooForm(editing, onCancel = { screen = Screen.Records },
                        onSave = { db.save(it); refresh(); editing = null; screen = Screen.Records })
                    Screen.Records -> Records(records.filter {
                        val matchesSearch = search.isBlank() || it.store.contains(search, true) || it.owner.contains(search, true)
                        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it.created))
                        matchesSearch && (dateFrom.isBlank() || day >= dateFrom) && (dateTo.isBlank() || day <= dateTo)
                    }, search, { search = it }, dateFrom, { dateFrom = it }, dateTo, { dateTo = it },
                        { editing = it; screen = Screen.Form },
                        { db.delete(it); refresh() },
                        { exportRows = it; excelLauncher.launch("NOO-Formulir.xls") },
                        { exportRows = it; pdfLauncher.launch("NOO-Formulir.pdf") })
                    Screen.Settings -> Settings()
                }
            }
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
private fun NooForm(initial: Noo?, onCancel: () -> Unit, onSave: (Noo) -> Unit) {
    
    var division by remember(initial) { mutableStateOf(initial?.division ?: "") }
    var store by remember(initial) { mutableStateOf(initial?.store ?: "") }
    var address by remember(initial) { mutableStateOf(initial?.address ?: "") }
    var village by remember(initial) { mutableStateOf(initial?.village ?: "") }
    var district by remember(initial) { mutableStateOf(initial?.district ?: "") }
    var payment by remember(initial) { mutableStateOf(initial?.payment ?: "Tunai") }
    var invoice by remember(initial) { mutableStateOf(initial?.invoiceLimit ?: "") }
    var rupiah by remember(initial) { mutableStateOf(initial?.rupiahLimit ?: "") }
    var owner by remember(initial) { mutableStateOf(initial?.owner ?: "") }
    var ktp by remember(initial) { mutableStateOf(initial?.ktp ?: "") }
    var phone by remember(initial) { mutableStateOf(initial?.phone ?: "") }
    var ownerSign by remember(initial) { mutableStateOf(initial?.ownerSign ?: "") }
    var salesSign by remember(initial) { mutableStateOf(initial?.salesSign ?: "") }
    var error by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(if (initial == null) "Formulir NOO" else "Edit NOO", fontSize = 25.sp,
                fontWeight = FontWeight.Bold, color = Ink)
            Text("Isi data outlet. Semua data disimpan di HP ini.", color = Color.Gray, fontSize = 12.sp)
        }
        item { Section("Identitas outlet") }
        
        item { Field("Divisi", division) { division = it } }
        item { Field("Nama toko *", store) { store = it } }
        item { Field("Alamat", address) { address = it } }
        item { Field("Desa / Kelurahan", village) { village = it } }
        item { Field("Kecamatan", district) { district = it } }
        item { Section("Pemilik toko") }
        item { Field("Nama pemilik *", owner) { owner = it } }
        item { Field("Nomor KTP / NPWP *", ktp, keyboardType = KeyboardType.Number) { ktp = it.filter(Char::isDigit) } }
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
        item { Section("Tanda tangan pemilik toko") }
        item { SignaturePad(ownerSign) { ownerSign = it } }
        item { Section("Tanda tangan Sales") }
        item { SignaturePad(salesSign) { salesSign = it } }
        if (error) item { Text("Nama toko, nama pemilik, nomor KTP/NPWP, dan nomor HP wajib diisi.", color = Color.Red) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Batal") }
                Button(onClick = {
                    if (store.isBlank() || owner.isBlank() || ktp.isBlank() || phone.isBlank()) error = true
                    else onSave(Noo(initial?.id ?: 0, division, store, address, village,
                        district, payment, invoice, rupiah, owner, ktp, phone, ownerSign, salesSign,
                        initial?.created ?: System.currentTimeMillis()))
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
                    exportExcel: (List<Noo>) -> Unit, exportPdf: (List<Noo>) -> Unit) {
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
                            Text(item.owner,
                                color = Color.Gray, fontSize = 12.sp)
                            Text(item.address, color = Color.Gray, fontSize = 11.sp)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { edit(item) }) { Icon(Icons.Default.Edit, null); Text("Edit") }
                                TextButton(onClick = { delete(item.id) }) {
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

@Composable
private fun Settings() {
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Pengaturan", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink)
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(16.dp)) {
                Text("Mode penyimpanan", fontWeight = FontWeight.Bold)
                Text("Database SQLite lokal di penyimpanan internal aplikasi.")
                Text("Tidak memakai akun, server, Firebase, atau sinkronisasi cloud.",
                    color = Color.Gray, fontSize = 12.sp)
            }
        }
        Text("Versi awal 0.2.0 • NOO Smart Mobile", color = Color.Gray, fontSize = 12.sp)
    }
}
