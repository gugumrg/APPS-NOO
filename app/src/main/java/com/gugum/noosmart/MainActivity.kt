package com.gugum.noosmart

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Navy = Color(0xFF12345A)
private val Blue = Color(0xFF246BCE)
private val PaleBlue = Color(0xFFEAF2FF)
private val Ink = Color(0xFF17263C)
private val Muted = Color(0xFF78869A)
private val Bg = Color(0xFFF5F7FB)
private val Green = Color(0xFF16845B)
private val Orange = Color(0xFFB96B16)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NooApp() }
    }
}

private enum class Screen(val title: String) {
    Home("Beranda"), Form("Buat NOO"), Records("Data NOO"), Settings("Pengaturan")
}

@Composable
private fun NooApp() {
    var screen by remember { mutableStateOf(Screen.Home) }
    var store by remember { mutableStateOf("") }
    var owner by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var payment by remember { mutableStateOf("Tunai") }
    var saved by remember { mutableIntStateOf(0) }

    MaterialTheme(colorScheme = lightColorScheme(primary = Blue, secondary = Navy, background = Bg)) {
        Scaffold(
            containerColor = Bg,
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    Screen.entries.forEach { item ->
                        NavigationBarItem(
                            selected = screen == item,
                            onClick = { screen = item },
                            icon = {
                                Icon(when (item) {
                                    Screen.Home -> Icons.Default.Dashboard
                                    Screen.Form -> Icons.Default.AddCircle
                                    Screen.Records -> Icons.Default.FolderOpen
                                    Screen.Settings -> Icons.Default.Settings
                                }, contentDescription = item.title)
                            },
                            label = { Text(item.title, fontSize = 10.sp) }
                        )
                    }
                }
            }
        ) { padding ->
            Box(Modifier.padding(padding)) {
                when (screen) {
                    Screen.Home -> HomeScreen(saved) { screen = Screen.Form }
                    Screen.Form -> FormScreen(
                        store, { store = it }, owner, { owner = it }, phone, { phone = it },
                        payment, { payment = it },
                        onSave = {
                            if (store.isNotBlank() && owner.isNotBlank()) {
                                saved++
                                screen = Screen.Records
                            }
                        }
                    )
                    Screen.Records -> RecordsScreen(saved)
                    Screen.Settings -> SettingsScreen()
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(total: Int, onCreate: () -> Unit) {
    val months = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")
    val sample = listOf(8, 12, 10, 17, 14, 21, 18, 24, 19, 27, 23, 30)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("NOO SMART", color = Navy, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Text("Dashboard", color = Ink, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    Text("Ringkasan pengajuan outlet baru", color = Muted, fontSize = 13.sp)
                }
                Box(Modifier.size(44.dp).clip(CircleShape).background(PaleBlue), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Storefront, null, tint = Blue)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Total NOO", total.toString(), "Semua data", Icons.Default.Description, Modifier.weight(1f))
                StatCard("Bulan ini", total.toString(), "NOO dibuat", Icons.Default.CalendarMonth, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiniStat("Selesai", total.toString(), Green, Modifier.weight(1f))
                MiniStat("Draft", "0", Orange, Modifier.weight(1f))
                MiniStat("Revisi", "0", Color(0xFFB44B52), Modifier.weight(1f))
            }
        }
        item {
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Analisis NOO Bulanan", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("Jumlah formulir dibuat per bulan", color = Muted, fontSize = 11.sp)
                        }
                        AssistChip(onClick = {}, label = { Text("2026") })
                    }
                    Text("30", color = Navy, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text("NOO • contoh visual grafik", color = Muted, fontSize = 10.sp)
                    MonthlyChart(months, sample)
                    Text("Grafik contoh. Pada versi database, angka dihitung otomatis dari tanggal pembuatan NOO.", color = Muted, fontSize = 11.sp)
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Navy)) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Buat outlet baru?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("Isi formulir NOO langsung dari HP.", color = Color(0xFFD3E2F6), fontSize = 12.sp)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onCreate, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Navy)) {
                            Icon(Icons.Default.Add, null, Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Buat NOO")
                        }
                    }
                    Icon(Icons.Default.AddBusiness, null, tint = Color(0xFFBBD4F8), modifier = Modifier.size(52.dp))
                }
            }
        }
    }
}

@Composable
private fun MonthlyChart(months: List<String>, values: List<Int>) {
    val max = (values.maxOrNull() ?: 1).coerceAtLeast(1)
    Column {
        Canvas(Modifier.fillMaxWidth().height(132.dp)) {
            val gap = 7.dp.toPx()
            val barWidth = (size.width - gap * 11) / 12
            val baseline = size.height - 4.dp.toPx()
            values.forEachIndexed { index, value ->
                val height = (baseline - 5.dp.toPx()) * value / max
                val x = index * (barWidth + gap)
                drawRoundRect(
                    color = if (index == 11) Navy else Blue.copy(alpha = 0.78f),
                    topLeft = Offset(x, baseline - height),
                    size = Size(barWidth, height.coerceAtLeast(3.dp.toPx())),
                    cornerRadius = CornerRadius(5.dp.toPx())
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            months.forEach { Text(it, color = Muted, fontSize = 8.sp) }
        }
    }
}

@Composable
private fun StatCard(title: String, value: String, note: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = Blue, modifier = Modifier.size(21.dp))
            Text(value, color = Ink, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text(title, color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(note, color = Muted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun MiniStat(title: String, value: String, color: Color, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(15.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(12.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Spacer(Modifier.height(8.dp))
            Text(value, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(title, color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun FormScreen(
    store: String, onStore: (String) -> Unit,
    owner: String, onOwner: (String) -> Unit,
    phone: String, onPhone: (String) -> Unit,
    payment: String, onPayment: (String) -> Unit,
    onSave: () -> Unit
) {
    var nik by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var district by remember { mutableStateOf("") }
    var village by remember { mutableStateOf("") }
    var division by remember { mutableStateOf("Pilih divisi") }
    var creditLimit by remember { mutableStateOf("") }
    var paymentMenu by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Formulir NOO", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("Data outlet baru", color = Muted, fontSize = 13.sp)
        }
        item {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = PaleBlue)) {
                Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CreditCard, null, tint = Blue, modifier = Modifier.size(28.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("Scan foto KTP", color = Navy, fontWeight = FontWeight.SemiBold)
                        Text("OCR offline • isi identitas otomatis", color = Muted, fontSize = 10.sp)
                    }
                    OutlinedButton(onClick = {}) { Text("Scan") }
                }
            }
        }
        item { FormField("Nama pemilik toko", owner, onOwner) }
        item { FormField("Nomor KTP / NPWP", nik, { nik = it }) }
        item { FormField("Nomor HP", phone, onPhone) }
        item { Text("Informasi outlet", color = Navy, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
        item { FormField("Nama toko", store, onStore) }
        item { FormField("Alamat outlet", address, { address = it }) }
        item { FormField("Kecamatan", district, { district = it }, "Cari kecamatan") }
        item { FormField("Desa / Kelurahan", village, { village = it }, "Cari desa") }
        item {
            OutlinedButton(onClick = { division = if (division == "Pilih divisi") "Divisi 1" else "Pilih divisi" }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Domain, null)
                Spacer(Modifier.width(8.dp))
                Text(division)
            }
        }
        item { Text("Pembayaran", color = Navy, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
        item {
            Box {
                OutlinedButton(onClick = { paymentMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Jenis pembayaran: $payment")
                    Icon(Icons.Default.ExpandMore, null)
                }
                DropdownMenu(expanded = paymentMenu, onDismissRequest = { paymentMenu = false }) {
                    listOf("Tunai", "Kredit").forEach {
                        DropdownMenuItem(text = { Text(it) }, onClick = { onPayment(it); paymentMenu = false })
                    }
                }
            }
        }
        if (payment == "Kredit") item { FormField("Limit invoice", creditLimit, { creditLimit = it }, "Contoh: 30 hari") }
        item { FormField("Limit rupiah", "", {}, "Rp") }
        item { Text("Dokumentasi & tanda tangan", color = Navy, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
        item {
            OutlinedButton(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.CameraAlt, null)
                Spacer(Modifier.width(8.dp))
                Text("Tambah foto toko")
            }
        }
        item {
            OutlinedButton(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Draw, null)
                Spacer(Modifier.width(8.dp))
                Text("Tanda tangan pemilik toko & Sales")
            }
        }
        item {
            Button(onClick = onSave, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.Save, null)
                Spacer(Modifier.width(8.dp))
                Text("Simpan NOO")
            }
        }
    }
}

@Composable
private fun FormField(label: String, value: String, onValue: (String) -> Unit, hint: String = "") {
    OutlinedTextField(
        value = value, onValueChange = onValue,
        label = { Text(label) },
        placeholder = { if (hint.isNotEmpty()) Text(hint) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(13.dp),
        singleLine = true
    )
}

@Composable
private fun RecordsScreen(total: Int) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("Data NOO", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Daftar formulir tersimpan di HP.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(18.dp))
        OutlinedTextField("", {}, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Cari nama toko atau pemilik") }, leadingIcon = { Icon(Icons.Default.Search, null) }, shape = RoundedCornerShape(14.dp))
        Spacer(Modifier.height(14.dp))
        if (total == 0) {
            Column(Modifier.fillMaxWidth().padding(35.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Inbox, null, tint = Muted, modifier = Modifier.size(38.dp))
                Text("Belum ada data NOO", color = Ink, fontWeight = FontWeight.SemiBold)
                Text("Buat NOO pertama Anda.", color = Muted, fontSize = 11.sp)
            }
        } else {
            Text("Data tersimpan: $total", color = Ink, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SettingsScreen() {
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Pengaturan", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Konfigurasi lokal aplikasi.", color = Muted, fontSize = 13.sp)
        SettingItem(Icons.Default.Person, "Profil Sales", "Nama dan kode Sales")
        SettingItem(Icons.Default.Description, "Template NOO", "FORM NOO TERBARU.xlsx")
        SettingItem(Icons.Default.Storage, "Penyimpanan lokal", "Semua data di perangkat")
        SettingItem(Icons.Default.Backup, "Backup & restore", "Cadangkan data ke file")
        SettingItem(Icons.Default.Info, "Tentang aplikasi", "NOO Smart Mobile • Offline")
    }
}

@Composable
private fun SettingItem(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String) {
    Card(shape = RoundedCornerShape(15.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Row(Modifier.fillMaxWidth().clickable { }.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Blue)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(subtitle, color = Muted, fontSize = 10.sp)
            }
            Icon(Icons.Default.ChevronRight, null, tint = Muted)
        }
    }
}
