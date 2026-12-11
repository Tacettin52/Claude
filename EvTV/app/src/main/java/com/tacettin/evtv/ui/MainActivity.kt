package com.tacettin.evtv.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import coil.compose.AsyncImage
import com.tacettin.evtv.data.Depo
import com.tacettin.evtv.data.Kamera
import com.tacettin.evtv.data.Kanal
import com.tacettin.evtv.data.Kaynak
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Arka = Color(0xFF0F1420)
private val Kart = Color(0xFF1B2333)
private val Vurgu = Color(0xFFFFC107)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Depo.baslat(this)
        val ob = Depo.durum.value.onbellek
        val eski = System.currentTimeMillis() - ob.guncellemeZamani > 3 * 60 * 60 * 1000L
        if (ob.kanallar.isEmpty() || ob.kameralar.isEmpty() || eski) lifecycleScope.launch { Depo.guncelle() }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Vurgu, background = Arka, surface = Kart)) {
                Box(Modifier.fillMaxSize().background(Arka)) { AnaEkran(::oynat, ::kameraAc) }
            }
        }
    }

    private fun kameraAc(k: Kamera) {
        startActivity(
            Intent(this, KameraActivity::class.java)
                .putExtra(KameraActivity.URL, k.url)
                .putExtra(KameraActivity.AD, "${k.sehir} • ${k.ad}")
        )
    }

    private fun oynat(kanal: Kanal, liste: List<Kanal>) {
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra(PlayerActivity.ANAHTAR, kanal.anahtar)
                .putStringArrayListExtra(PlayerActivity.LISTE, ArrayList(liste.map { it.anahtar }))
        )
    }
}

@Composable
private fun AnaEkran(oynat: (Kanal, List<Kanal>) -> Unit, kameraAc: (Kamera) -> Unit) {
    val durum by Depo.durum.collectAsStateWithLifecycle()
    val favoriler by Depo.favoriler.collectAsStateWithLifecycle()
    var ayarlar by rememberSaveable { mutableStateOf(false) }
    var oluGizle by remember { mutableStateOf(Depo.olulerGizli) }
    val kapsam = rememberCoroutineScope()

    if (ayarlar) {
        BackHandler { ayarlar = false }
        AyarlarEkrani(
            oluGizle = oluGizle,
            oluGizleDegis = { oluGizle = it; Depo.olulerGizli = it },
            guncelle = { kapsam.launch { Depo.guncelle() } },
            kapat = { ayarlar = false },
        )
        return
    }

    val ob = durum.onbellek
    var bolum by rememberSaveable { mutableStateOf("TV") }
    var arama by rememberSaveable { mutableStateOf("") }
    var secili by rememberSaveable { mutableStateOf(if (favoriler.isNotEmpty()) "Favoriler" else "Tümü") }

    val oncelik = listOf("Genel", "Haber", "Spor", "Çocuk", "Belgesel", "Müzik", "Dini")
    val kategoriler = listOf("Favoriler", "Tümü") +
        ob.kanallar.map { it.kategori }.distinct()
            .sortedWith(compareBy<String> { oncelik.indexOf(it).let { i -> if (i < 0) 99 else i } }.thenBy { it })

    val gorunen = ob.kanallar
        .filter { !oluGizle || Depo.calisiyorMu(it, ob.saglik) }
        .filter {
            when (secili) {
                "Favoriler" -> it.anahtar in favoriler
                "Tümü" -> true
                else -> it.kategori == secili
            }
        }
        .filter { arama.isBlank() || it.ad.contains(arama.trim(), ignoreCase = true) }

    val ilkOdak = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { ilkOdak.requestFocus() } }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("EvTV", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Vurgu)
            Spacer(Modifier.width(16.dp))
            OutlinedTextField(
                value = arama, onValueChange = { arama = it },
                placeholder = { Text("Kanal ara") }, singleLine = true,
                modifier = Modifier.weight(1f).height(56.dp),
            )
            IconButton(onClick = { kapsam.launch { Depo.guncelle() } }, enabled = !durum.calisiyor) {
                Icon(Icons.Default.Refresh, "Güncelle", tint = Color.White)
            }
            IconButton(onClick = { ayarlar = true }) {
                Icon(Icons.Default.Settings, "Ayarlar", tint = Color.White)
            }
        }

        DurumSatiri(durum.calisiyor, durum.mesaj, durum.ilerleme, ob.guncellemeZamani)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            FilterChip(selected = bolum == "TV", onClick = { bolum = "TV" }, label = { Text("📺 TV Kanalları") })
            FilterChip(selected = bolum == "KAMERA", onClick = { bolum = "KAMERA" }, label = { Text("🎥 Şehir Kameraları") })
        }

        if (bolum == "KAMERA") {
            KameraBolumu(ob, arama, oluGizle, kameraAc)
        } else {

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            items(kategoriler) { k ->
                FilterChip(
                    selected = k == secili, onClick = { secili = k }, label = { Text(k) },
                    modifier = if (k == kategoriler.first()) Modifier.focusRequester(ilkOdak) else Modifier,
                )
            }
        }

        if (gorunen.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        ob.kanallar.isEmpty() && durum.calisiyor -> "Kanal listeleri indiriliyor…"
                        ob.kanallar.isEmpty() -> "Henüz kanal yok. Yenile tuşuna bas."
                        secili == "Favoriler" -> "Favori yok. Bir kanala uzun basarak (TV'de Menü tuşu) favoriye ekle."
                        else -> "Bu filtrede kanal yok."
                    },
                    color = Color.LightGray, textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(gorunen, key = { it.anahtar }) { k ->
                    KanalKarti(
                        kanal = k,
                        calisiyor = Depo.calisiyorMu(k, ob.saglik),
                        favori = k.anahtar in favoriler,
                        tikla = { oynat(k, gorunen) },
                        favoriDegis = { Depo.favoriDegistir(k.anahtar) },
                    )
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KameraBolumu(ob: com.tacettin.evtv.data.Onbellek, arama: String, oluGizle: Boolean, ac: (Kamera) -> Unit) {
    var ulke by rememberSaveable { mutableStateOf("Türkiye") }
    var il by rememberSaveable { mutableStateOf("Tüm iller") }
    val iller = listOf("Tüm iller") + ob.kameralar.filter { it.ulke == "Türkiye" }.map { it.sehir }
        .distinct().sortedWith(compareBy(java.text.Collator.getInstance(java.util.Locale("tr"))) { it })
    val ulkeler = listOf("Tümü") + ob.kameralar.groupingBy { it.ulke }.eachCount().entries
        .sortedWith(compareBy<Map.Entry<String, Int>> { if (it.key == "Türkiye") 0 else 1 }.thenByDescending { it.value })
        .map { it.key }
    val gorunen = ob.kameralar
        .filter { !oluGizle || Depo.kameraCalisiyor(it, ob.kameraSaglik) }
        .filter { ulke == "Tümü" || it.ulke == ulke }
        .filter { ulke != "Türkiye" || il == "Tüm iller" || it.sehir == il }
        .filter {
            val a = arama.trim()
            a.isEmpty() || it.ad.contains(a, true) || it.sehir.contains(a, true) || it.ulke.contains(a, true)
        }
    Column {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            items(ulkeler) { u ->
                FilterChip(selected = u == ulke, onClick = { ulke = u }, label = { Text(u) })
            }
        }
        if (ulke == "Türkiye") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                items(iller) { i ->
                    FilterChip(selected = i == il, onClick = { il = i }, label = { Text(i, fontSize = 12.sp) })
                }
            }
        }
        if (gorunen.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (ob.kameralar.isEmpty()) "Kamera listesi henüz indirilmedi. Yenile tuşuna bas." else "Bu filtrede kamera yok.",
                    color = Color.LightGray, textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(180.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(gorunen, key = { it.url }) { k ->
                    KameraKarti(k, Depo.kameraCalisiyor(k, ob.kameraSaglik)) { ac(k) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KameraKarti(k: Kamera, calisiyor: Boolean, tikla: () -> Unit) {
    var odak by remember { mutableStateOf(false) }
    Column(
        Modifier
            .scale(if (odak) 1.05f else 1f)
            .clip(RoundedCornerShape(12.dp))
            .background(Kart)
            .border(3.dp, if (odak) Vurgu else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged { odak = it.isFocused }
            .combinedClickable(onClick = tikla)
            .alpha(if (calisiyor) 1f else 0.4f)
            .padding(12.dp),
    ) {
        Text(k.sehir, color = Vurgu, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            k.ad, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.height(42.dp),
        )
        Text(
            if (calisiyor) "🎥 ${k.ulke}" else "sayfa açılmıyor",
            color = if (calisiyor) Color.Gray else Color(0xFFEF9A9A), fontSize = 11.sp,
        )
    }
}

@Composable
private fun DurumSatiri(calisiyor: Boolean, mesaj: String?, ilerleme: Pair<Int, Int>?, zaman: Long) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        val saat = if (zaman > 0) SimpleDateFormat("dd.MM HH:mm", Locale("tr")).format(Date(zaman)) else "-"
        Text(
            listOfNotNull(mesaj, "Son liste: $saat").joinToString("  •  "),
            color = Color.Gray, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (calisiyor) {
            if (ilerleme != null && ilerleme.second > 0) {
                LinearProgressIndicator(
                    progress = { ilerleme.first.toFloat() / ilerleme.second },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KanalKarti(
    kanal: Kanal, calisiyor: Boolean, favori: Boolean,
    tikla: () -> Unit, favoriDegis: () -> Unit,
) {
    var odak by remember { mutableStateOf(false) }
    Column(
        Modifier
            .scale(if (odak) 1.06f else 1f)
            .clip(RoundedCornerShape(12.dp))
            .background(Kart)
            .border(3.dp, if (odak) Vurgu else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged { odak = it.isFocused }
            .onPreviewKeyEvent {
                // TV kumandasinda Menu tusu favoriye ekler/cikarir
                if (it.type == KeyEventType.KeyUp && it.key == Key.Menu) { favoriDegis(); true } else false
            }
            .combinedClickable(onClick = tikla, onLongClick = favoriDegis)
            .alpha(if (calisiyor) 1f else 0.4f)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentAlignment = Alignment.Center) {
            if (kanal.logo != null) {
                AsyncImage(
                    model = kanal.logo, contentDescription = kanal.ad,
                    contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(kanal.ad.take(3).uppercase(), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            if (favori) {
                Icon(
                    Icons.Default.Favorite, null, tint = Color(0xFFE53935),
                    modifier = Modifier.align(Alignment.TopEnd).size(18.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            kanal.ad, color = Color.White, fontSize = 14.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        Text(
            if (calisiyor) kanal.kategori else "yayın kapalı",
            color = if (calisiyor) Color.Gray else Color(0xFFEF9A9A), fontSize = 11.sp,
        )
    }
}

@Composable
private fun AyarlarEkrani(
    oluGizle: Boolean, oluGizleDegis: (Boolean) -> Unit,
    guncelle: () -> Unit, kapat: () -> Unit,
) {
    var kaynaklar by remember { mutableStateOf(Depo.kaynaklar()) }
    var yeniAd by remember { mutableStateOf("") }
    var yeniUrl by remember { mutableStateOf("") }
    val durum by Depo.durum.collectAsStateWithLifecycle()
    fun kaydet(l: List<Kaynak>) { kaynaklar = l; Depo.kaynaklariKaydet(l) }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = kapat) { Icon(Icons.Default.ArrowBack, "Geri", tint = Color.White) }
                Text("Ayarlar", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Çalışmayan kanalları gizle", color = Color.White, modifier = Modifier.weight(1f))
                Switch(checked = oluGizle, onCheckedChange = oluGizleDegis)
            }
        }
        item {
            Button(onClick = guncelle, enabled = !durum.calisiyor) {
                Text(if (durum.calisiyor) "Güncelleniyor…" else "Listeleri şimdi güncelle ve kontrol et")
            }
            Text(
                "Uygulama 6 saatte bir listeleri kendiliğinden yeniler ve tüm yayınları dener.",
                color = Color.Gray, fontSize = 12.sp,
            )
        }
        item { Text("Liste kaynakları", color = Vurgu, fontWeight = FontWeight.Bold) }
        items(kaynaklar.size) { i ->
            val k = kaynaklar[i]
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Kart).padding(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(k.ad, color = Color.White)
                    Text(k.url, color = Color.Gray, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Switch(
                    checked = k.aktif,
                    onCheckedChange = { a -> kaydet(kaynaklar.toMutableList().also { it[i] = k.copy(aktif = a) }) },
                )
                IconButton(onClick = { kaydet(kaynaklar.toMutableList().also { it.removeAt(i) }) }) {
                    Icon(Icons.Default.Delete, "Sil", tint = Color(0xFFEF9A9A))
                }
            }
        }
        item {
            Text("Yeni kaynak ekle (M3U adresi)", color = Vurgu, fontWeight = FontWeight.Bold)
            OutlinedTextField(yeniAd, { yeniAd = it }, label = { Text("Ad") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(yeniUrl, { yeniUrl = it }, label = { Text("Adres (http…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = yeniUrl.startsWith("http"),
                    onClick = {
                        kaydet(kaynaklar + Kaynak(yeniAd.ifBlank { "Kaynak ${kaynaklar.size + 1}" }, yeniUrl.trim()))
                        yeniAd = ""; yeniUrl = ""
                    },
                ) { Text("Ekle") }
                Button(onClick = { kaydet(com.tacettin.evtv.data.VARSAYILAN_KAYNAKLAR) }) { Text("Varsayılanlara dön") }
            }
        }
    }
}
