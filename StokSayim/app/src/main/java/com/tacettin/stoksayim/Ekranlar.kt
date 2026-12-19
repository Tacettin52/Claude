@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package com.tacettin.stoksayim

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import com.tacettin.stoksayim.galeri.ConnectActivity
import com.tacettin.stoksayim.galeri.Paylasim
import com.tacettin.stoksayim.pipedata.OlcumActivity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun tarihYaz(t: Long) = SimpleDateFormat("dd.MM.yyyy", Locale("tr")).format(Date(t))

private fun toplamYaz(s: Sayim): String {
    val birimler = s.kalemler.groupBy { it.birim }
        .map { (b, l) -> bicim(l.sumOf { sayi(it.miktar) ?: 0.0 }) + " " + b.lowercase(Locale("tr")) }
    return "${s.kalemler.size} satır" + if (birimler.isEmpty()) "" else " · " + birimler.joinToString(" · ")
}

private fun kopyala(ctx: Context, metin: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("IFS", metin))
    Toast.makeText(ctx, "Kopyalandı", Toast.LENGTH_SHORT).show()
}

// ───────────────────────── Sayım listesi ─────────────────────────

@Composable
fun SayimListesi(ac: (String) -> Unit) {
    var yeniDialog by remember { mutableStateOf(false) }
    var secenek by remember { mutableStateOf<Sayim?>(null) }
    var yenidenAdlandir by remember { mutableStateOf<Sayim?>(null) }
    var silinecek by remember { mutableStateOf<Sayim?>(null) }
    var galeriDialog by remember { mutableStateOf(false) }
    var adminDialog by remember { mutableStateOf(false) }
    val ctx = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    // Admin girişi: başlığa uzun bas
                    Text(
                        if (Depo.admin) "Stok Sayım · Admin" else "Stok Sayım",
                        Modifier.combinedClickable(onClick = {}, onLongClick = { if (!Depo.admin) adminDialog = true }),
                    )
                },
                actions = {
                    TextButton({ ctx.startActivity(Intent(ctx, OlcumActivity::class.java)) }) {
                        Icon(Icons.Default.Straighten, null); Spacer(Modifier.width(6.dp)); Text("Ölçüm")
                    }
                    if (Depo.admin) {
                        IconButton({ galeriDialog = true }) {
                            Icon(Icons.Default.PhotoLibrary, "Galeri")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { yeniDialog = true },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Yeni sayım") },
            )
        },
    ) { pad ->
        if (Depo.sayimlar.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad).padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Inventory2, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Henüz sayım yok.\nÖrneğin \"Ara stok rafı\" ya da \"Dış saha – profiller\" adıyla bir sayım aç.",
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(Depo.sayimlar, key = { it.id }) { s ->
                    val kodsuz = s.kalemler.count { it.d("stokKodu").isEmpty() }
                    Card(
                        Modifier.fillMaxWidth().combinedClickable(onClick = { ac(s.id) }, onLongClick = { secenek = s }),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(s.ad, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("${tarihYaz(s.tarih)} · ${s.lokasyon}", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(4.dp))
                            Text(toplamYaz(s), style = MaterialTheme.typography.bodyMedium)
                            if (s.kalemler.isNotEmpty() && kodsuz > 0)
                                Text("$kodsuz satırın IFS stok kodu yok", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    if (galeriDialog) {
        AlertDialog(
            onDismissRequest = { galeriDialog = false },
            title = { Text("Wi-Fi galeri") },
            text = {
                Column {
                    Text("Aynı Wi-Fi'de Stok Sayım kurulu cihazların fotoğraf/videolarını gör ve indir. Buluta bir şey gitmez.",
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    TextButton({
                        galeriDialog = false
                        ctx.startActivity(Intent(ctx, ConnectActivity::class.java))
                    }) { Icon(Icons.Default.Wifi, null); Spacer(Modifier.width(8.dp)); Text("Başka cihazın galerisini gör / indir") }
                    TextButton({
                        galeriDialog = false
                        Paylasim.adminCikis(ctx)
                        Depo.admin = false
                    }) { Icon(Icons.AutoMirrored.Filled.Logout, null); Spacer(Modifier.width(8.dp)); Text("Admin çıkışı") }
                }
            },
            confirmButton = { TextButton({ galeriDialog = false }) { Text("Kapat") } },
        )
    }

    if (adminDialog) {
        var sifre by remember { mutableStateOf("") }
        var hata by remember { mutableStateOf(false) }
        val hataYazi: (@Composable () -> Unit)? = if (hata) { { Text("Şifre yanlış") } } else null
        AlertDialog(
            onDismissRequest = { adminDialog = false },
            title = { Text("Admin girişi") },
            text = {
                OutlinedTextField(
                    sifre, { sifre = it; hata = false }, label = { Text("Şifre") }, singleLine = true,
                    isError = hata, supportingText = hataYazi,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            },
            confirmButton = {
                TextButton({
                    if (Paylasim.adminGiris(ctx, sifre)) { Depo.admin = true; adminDialog = false }
                    else hata = true
                }) { Text("Giriş") }
            },
            dismissButton = { TextButton({ adminDialog = false }) { Text("Vazgeç") } },
        )
    }

    if (yeniDialog) {
        var ad by remember { mutableStateOf("") }
        var lok by remember { mutableStateOf(Depo.sonLokasyon) }
        AlertDialog(
            onDismissRequest = { yeniDialog = false },
            title = { Text("Yeni sayım") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(ad, { ad = it }, label = { Text("Sayım adı (raf, alan…)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                    OutlinedTextField(lok, { lok = it }, label = { Text("Lokasyon") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
                }
            },
            confirmButton = {
                TextButton(enabled = ad.isNotBlank(), onClick = {
                    val s = Depo.sayimEkle(ad, lok.ifBlank { "KARTEPE" })
                    yeniDialog = false
                    ac(s.id)
                }) { Text("Oluştur") }
            },
            dismissButton = { TextButton({ yeniDialog = false }) { Text("Vazgeç") } },
        )
    }

    secenek?.let { s ->
        AlertDialog(
            onDismissRequest = { secenek = null },
            title = { Text(s.ad) },
            text = {
                Column {
                    TextButton({ yenidenAdlandir = s; secenek = null }) { Icon(Icons.Default.Edit, null); Spacer(Modifier.width(8.dp)); Text("Adını / lokasyonunu değiştir") }
                    TextButton({ silinecek = s; secenek = null }) { Icon(Icons.Default.Delete, null); Spacer(Modifier.width(8.dp)); Text("Sil") }
                }
            },
            confirmButton = { TextButton({ secenek = null }) { Text("Kapat") } },
        )
    }

    yenidenAdlandir?.let { s ->
        var ad by remember(s.id) { mutableStateOf(s.ad) }
        var lok by remember(s.id) { mutableStateOf(s.lokasyon) }
        AlertDialog(
            onDismissRequest = { yenidenAdlandir = null },
            title = { Text("Sayımı düzenle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(ad, { ad = it }, label = { Text("Sayım adı") }, singleLine = true)
                    OutlinedTextField(lok, { lok = it }, label = { Text("Lokasyon") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = ad.isNotBlank(), onClick = {
                    Depo.sayim(s.id)?.let { Depo.sayimGuncelle(it.copy(ad = ad.trim(), lokasyon = lok.trim())) }
                    yenidenAdlandir = null
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton({ yenidenAdlandir = null }) { Text("Vazgeç") } },
        )
    }

    silinecek?.let { s ->
        AlertDialog(
            onDismissRequest = { silinecek = null },
            title = { Text("Sayım silinsin mi?") },
            text = { Text("\"${s.ad}\" ve içindeki ${s.kalemler.size} satır kalıcı olarak silinecek. Geri alınamaz.") },
            confirmButton = { TextButton({ Depo.sayimSil(s.id); silinecek = null }) { Text("Sil", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ silinecek = null }) { Text("Vazgeç") } },
        )
    }
}

// ───────────────────────── Sayım detayı ─────────────────────────

private const val TUMU = "Tümü"
private const val KODSUZ = "Kodu yok"

@Composable
fun SayimDetay(sayimId: String, geri: () -> Unit, kalemAc: (String?) -> Unit) {
    val ctx = LocalContext.current
    val s = Depo.sayim(sayimId)
    if (s == null) { LaunchedEffect(Unit) { geri() }; return }

    var filtre by remember { mutableStateOf(TUMU) }
    var aramaAcik by remember { mutableStateOf(false) }
    var arama by remember { mutableStateOf("") }
    var disaDialog by remember { mutableStateOf(false) }
    var ayar by remember { mutableStateOf(DisaAyar()) }

    val kaydetXlsx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MIME_XLSX)) { uri ->
        if (uri != null) runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { Disa.yaz(it, s, ayar) }
            Toast.makeText(ctx, "Excel kaydedildi", Toast.LENGTH_SHORT).show()
        }.onFailure { Toast.makeText(ctx, "Kaydedilemedi: ${it.message}", Toast.LENGTH_LONG).show() }
    }
    val kaydetCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MIME_CSV)) { uri ->
        if (uri != null) runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { Disa.yaz(it, s, ayar) }
            Toast.makeText(ctx, "CSV kaydedildi", Toast.LENGTH_SHORT).show()
        }.onFailure { Toast.makeText(ctx, "Kaydedilemedi: ${it.message}", Toast.LENGTH_LONG).show() }
    }

    val malzemeler = s.kalemler.map { it.d("material") }.filter { it.isNotEmpty() }.distinct()
    val gorunen = s.kalemler.asReversed().filter { k ->
        (filtre == TUMU || (filtre == KODSUZ && k.d("stokKodu").isEmpty()) || k.d("material") == filtre) &&
            (arama.isBlank() || (k.miktar + " " + k.alan.values.joinToString(" ")).contains(arama.trim(), ignoreCase = true))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(geri) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
                title = {
                    Column {
                        Text(s.ad, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(toplamYaz(s), style = MaterialTheme.typography.bodySmall)
                    }
                },
                actions = {
                    IconButton({ aramaAcik = !aramaAcik; if (!aramaAcik) arama = "" }) { Icon(Icons.Default.Search, "Ara") }
                    IconButton({ disaDialog = true }, enabled = s.kalemler.isNotEmpty()) { Icon(Icons.Default.Share, "Excel'e aktar") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { kalemAc(null) }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Kalem ekle") })
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (aramaAcik) {
                OutlinedTextField(
                    arama, { arama = it }, Modifier.fillMaxWidth().padding(12.dp, 8.dp, 12.dp, 0.dp),
                    placeholder = { Text("Ara: 1 1/2\", B16.11, dirsek…") }, singleLine = true,
                    trailingIcon = { if (arama.isNotEmpty()) IconButton({ arama = "" }) { Icon(Icons.Default.Close, null) } },
                )
            }
            if (s.kalemler.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf(TUMU) + malzemeler + KODSUZ).forEach { f ->
                        val sayi = when (f) {
                            TUMU -> s.kalemler.size
                            KODSUZ -> s.kalemler.count { it.d("stokKodu").isEmpty() }
                            else -> s.kalemler.count { it.d("material") == f }
                        }
                        FilterChip(filtre == f, { filtre = f }, label = { Text("$f ($sayi)") })
                    }
                }
            }
            if (s.kalemler.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("Saymaya başlamak için \"Kalem ekle\"ye bas.", textAlign = TextAlign.Center)
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 96.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(gorunen, key = { it.id }) { k -> KalemKarti(sayimId, k) { kalemAc(k.id) } }
                }
            }
        }
    }

    if (disaDialog) {
        AlertDialog(
            onDismissRequest = { disaDialog = false },
            title = { Text("Tabloyu dışa aktar") },
            text = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { ayar = ayar.copy(excel = true) }) {
                        RadioButton(ayar.excel, { ayar = ayar.copy(excel = true) }); Text("Excel (.xlsx)")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { ayar = ayar.copy(excel = false) }) {
                        RadioButton(!ayar.excel, { ayar = ayar.copy(excel = false) }); Text("CSV (; ayraçlı)")
                    }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { ayar = ayar.copy(birlestir = !ayar.birlestir) }) {
                        Checkbox(ayar.birlestir, { ayar = ayar.copy(birlestir = it) }); Text("Aynı kalemleri tek satırda topla")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { ayar = ayar.copy(ekSutunlar = !ayar.ekSutunlar) }) {
                        Checkbox(ayar.ekSutunlar, { ayar = ayar.copy(ekSutunlar = it) })
                        Text("Ek sütunlar: birim, IFS tanımı, IFS stok kodu, not")
                    }
                }
            },
            confirmButton = {
                TextButton({
                    disaDialog = false
                    runCatching { Disa.paylas(ctx, s, ayar) }
                        .onFailure { Toast.makeText(ctx, "Paylaşılamadı: ${it.message}", Toast.LENGTH_LONG).show() }
                }) { Text("Paylaş") }
            },
            dismissButton = {
                TextButton({
                    disaDialog = false
                    val ad = Disa.dosyaAdi(s, ayar.excel)
                    if (ayar.excel) kaydetXlsx.launch(ad) else kaydetCsv.launch(ad)
                }) { Text("Telefona kaydet") }
            },
        )
    }
}

@Composable
private fun KalemKarti(sayimId: String, k: Kalem, ac: () -> Unit) {
    val kodVar = k.d("stokKodu").isNotEmpty()
    Card(Modifier.fillMaxWidth().clickable(onClick = ac), colors = CardDefaults.cardColors()) {
        Row(Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(k.baslik.ifEmpty { "—" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (k.altBaslik.isNotEmpty())
                    Text(k.altBaslik, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    if (kodVar) "IFS: ${k.d("stokKodu")}" else "IFS kodu yok",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (kodVar) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                )
            }
            IconButton({
                val m = (sayi(k.miktar) ?: 0.0) - 1
                if (m >= 0) Depo.kalemGuncelle(sayimId, k.copy(miktar = bicim(m)))
            }) { Icon(Icons.Default.Remove, "Azalt") }
            Column(Modifier.widthIn(min = 44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(k.miktar, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(k.birim.lowercase(Locale("tr")), style = MaterialTheme.typography.labelSmall)
            }
            IconButton({
                Depo.kalemGuncelle(sayimId, k.copy(miktar = bicim((sayi(k.miktar) ?: 0.0) + 1)))
            }) { Icon(Icons.Default.Add, "Artır") }
        }
    }
}

// ───────────────────────── Kalem formu ─────────────────────────

@Composable
fun KalemFormu(sayimId: String, kalemId: String?, geri: () -> Unit) {
    val ctx = LocalContext.current
    val s = Depo.sayim(sayimId)
    if (s == null) { LaunchedEffect(Unit) { geri() }; return }

    var duzenlenen by remember { mutableStateOf(kalemId?.let { id -> s.kalemler.firstOrNull { it.id == id } }) }
    var miktar by remember { mutableStateOf(duzenlenen?.miktar ?: "") }
    val alan = remember {
        mutableStateMapOf<String, String>().apply {
            duzenlenen?.let { putAll(it.alan) }
            if (get("location").isNullOrBlank()) put("location", s.lokasyon)
            if (get("unit").isNullOrBlank()) put("unit", "ADET")
        }
    }
    var cakisan by remember { mutableStateOf<Kalem?>(null) }
    var bekleyenDevam by remember { mutableStateOf(false) }
    var silOnay by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val miktarOdak = remember { FocusRequester() }
    val kaydirma = rememberScrollState()

    fun temiz(): Map<String, String> =
        alan.mapValues { (_, v) -> v.trim().replace(Regex("\\s+"), " ") }.filterValues { it.isNotEmpty() }

    fun sonra(devam: Boolean, mesaj: String) {
        if (devam) {
            duzenlenen = null
            miktar = ""
            scope.launch { kaydirma.animateScrollTo(0) }
            runCatching { miktarOdak.requestFocus() }
            scope.launch { snack.showSnackbar(mesaj) }
        } else {
            Toast.makeText(ctx, mesaj, Toast.LENGTH_SHORT).show()
            geri()
        }
    }

    fun kaydet(devam: Boolean, ciftKontrol: Boolean = true) {
        val m = sayi(miktar)
        if (m == null || m <= 0) { scope.launch { snack.showSnackbar("Miktarı gir") }; return }
        if (alan["material"].isNullOrBlank()) { scope.launch { snack.showSnackbar("Malzemeyi seç") }; return }
        val a = temiz()
        val d = duzenlenen
        if (d == null) {
            val c = if (ciftKontrol) Depo.sayim(sayimId)?.kalemler?.firstOrNull { ayniKalem(it.alan, a) } else null
            if (c != null) { cakisan = c; bekleyenDevam = devam; return }
            Depo.kalemEkle(sayimId, Kalem(miktar = bicim(m), alan = a))
            sonra(devam, "Eklendi: ${bicim(m)} ${a["material"]} ${a["type"].orEmpty()} ${a["dia"].orEmpty()}".trim())
        } else {
            Depo.kalemGuncelle(sayimId, d.copy(miktar = bicim(m), alan = a))
            sonra(devam, "Güncellendi")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(geri) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
                title = { Text(if (duzenlenen == null) "Yeni kalem" else "Kalemi düzenle") },
                actions = {
                    if (duzenlenen != null) {
                        IconButton({
                            duzenlenen = null
                            scope.launch { snack.showSnackbar("Kopya: miktarı/çapı değiştirip kaydet") }
                        }) { Icon(Icons.Default.ContentCopy, "Kopyasını oluştur") }
                        IconButton({ silOnay = true }) { Icon(Icons.Default.Delete, "Sil") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            )
        },
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(12.dp, 8.dp, 12.dp, 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton({ kaydet(devam = true) }, Modifier.weight(1f)) { Text("Kaydet + benzeri", maxLines = 1) }
                    Button({ kaydet(devam = false) }, Modifier.weight(1f)) { Text("Kaydet") }
                }
            }
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(kaydirma).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Miktar
            Text("Miktar", style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalIconButton({ miktar = bicim(((sayi(miktar) ?: 0.0) - 1).coerceAtLeast(0.0)) }) { Icon(Icons.Default.Remove, "Azalt") }
                OutlinedTextField(
                    miktar, { miktar = it.filter { c -> c.isDigit() || c == ',' || c == '.' } },
                    Modifier.width(110.dp).focusRequester(miktarOdak),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineSmall.copy(textAlign = TextAlign.Center, fontWeight = FontWeight.Bold),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                FilledTonalIconButton({ miktar = bicim((sayi(miktar) ?: 0.0) + 1) }) { Icon(Icons.Default.Add, "Artır") }
                listOf(5, 10).forEach { n ->
                    FilledTonalButton({ miktar = bicim((sayi(miktar) ?: 0.0) + n) }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("+$n") }
                }
            }
            ChipSatiri(EK_ALANLAR[0].hazir, alan["unit"].orEmpty(), sarma = true) { alan["unit"] = it.ifEmpty { "ADET" } }

            HorizontalDivider()

            // Malzeme
            AlanGirisi(ALANLAR[0], alan["material"].orEmpty(), (ALANLAR[0].hazir + Depo.ogrenilen("material")).distinct(), sarma = true) {
                val eski = alan["material"].orEmpty()
                alan["material"] = it
                if (!eski.equals(it, true)) alan.remove("type")
            }

            val material = alan["material"].orEmpty().trim()
            val siralama = listOf("type", "dia", "description", "standard", "thickness", "grade", "group", "press", "artno", "location")
            siralama.forEach { key ->
                val a = ALANLAR.first { it.key == key }
                val oneriler = if (key == "type")
                    (Depo.ogrenilen("type", material.ifEmpty { null }) + TIP_ONERI[material.uppercase(Locale("tr"))].orEmpty()).distinct()
                else (Depo.ogrenilen(key) + a.hazir).distinct()
                AlanGirisi(a, alan[key].orEmpty(), oneriler, sarma = key == "dia") { alan[key] = it }
            }

            HorizontalDivider()

            // IFS
            val tanim = ifsTanim(temiz())
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("IFS tanımı (önizleme)", style = MaterialTheme.typography.labelMedium)
                        Text(tanim.ifEmpty { "—" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                    IconButton({ if (tanim.isNotEmpty()) kopyala(ctx, tanim) }) { Icon(Icons.Default.ContentCopy, "Kopyala") }
                }
            }
            AlanGirisi(EK_ALANLAR[1], alan["stokKodu"].orEmpty(), emptyList()) { alan["stokKodu"] = it }
            AlanGirisi(EK_ALANLAR[2], alan["note"].orEmpty(), emptyList(), buyukHarf = false) { alan["note"] = it }
            Spacer(Modifier.height(24.dp))
        }
    }

    cakisan?.let { c ->
        val m = sayi(miktar) ?: 0.0
        AlertDialog(
            onDismissRequest = { cakisan = null },
            title = { Text("Bu kalem zaten var") },
            text = { Text("${c.baslik}\n${c.altBaslik}\n\nListede ${c.miktar} ${c.birim.lowercase(Locale("tr"))} kayıtlı. Yeni saydığın ${bicim(m)} eklensin mi?") },
            confirmButton = {
                TextButton({
                    val toplam = (sayi(c.miktar) ?: 0.0) + m
                    Depo.kalemGuncelle(sayimId, c.copy(miktar = bicim(toplam)))
                    cakisan = null
                    sonra(bekleyenDevam, "Mevcut satıra eklendi → toplam ${bicim(toplam)}")
                }) { Text("Üstüne ekle (${bicim((sayi(c.miktar) ?: 0.0) + m)})") }
            },
            dismissButton = {
                TextButton({ cakisan = null; kaydet(bekleyenDevam, ciftKontrol = false) }) { Text("Ayrı satır") }
            },
        )
    }

    if (silOnay) {
        AlertDialog(
            onDismissRequest = { silOnay = false },
            title = { Text("Kalem silinsin mi?") },
            confirmButton = {
                TextButton({
                    duzenlenen?.let { Depo.kalemSil(sayimId, it.id) }
                    silOnay = false
                    geri()
                }) { Text("Sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ silOnay = false }) { Text("Vazgeç") } },
        )
    }
}

@Composable
private fun AlanGirisi(
    a: Alan,
    deger: String,
    oneriler: List<String>,
    sarma: Boolean = false,
    buyukHarf: Boolean = true,
    degisti: (String) -> Unit,
) {
    val alt: (@Composable () -> Unit)? = if (a.key in setOf("stokKodu", "note")) null else { { Text(a.baslik) } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            deger, degisti, Modifier.fillMaxWidth(),
            label = { Text(a.etiket) },
            supportingText = alt,
            singleLine = a.key != "note",
            keyboardOptions = KeyboardOptions(capitalization = if (buyukHarf) KeyboardCapitalization.Characters else KeyboardCapitalization.Sentences),
            trailingIcon = { if (deger.isNotEmpty()) IconButton({ degisti("") }) { Icon(Icons.Default.Close, "Temizle") } },
        )
        if (oneriler.isNotEmpty()) {
            val t = deger.trim()
            val liste = if (t.isEmpty() || oneriler.any { it.equals(t, true) }) oneriler
            else oneriler.filter { it.contains(t, true) }
            if (liste.isNotEmpty()) ChipSatiri(liste.take(40), deger, sarma, degisti)
        }
    }
}

@Composable
private fun ChipSatiri(liste: List<String>, secili: String, sarma: Boolean, sec: (String) -> Unit) {
    val chip: @Composable (String) -> Unit = { v ->
        val s = v.equals(secili.trim(), ignoreCase = true)
        FilterChip(s, { sec(if (s) "" else v) }, label = { Text(v) })
    }
    if (sarma) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { liste.forEach { chip(it) } }
    } else {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { liste.forEach { chip(it) } }
    }
}
