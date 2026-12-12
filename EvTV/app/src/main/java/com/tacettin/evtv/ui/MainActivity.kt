package com.tacettin.evtv.ui

import android.app.UiModeManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import kotlinx.coroutines.delay
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import com.tacettin.evtv.data.Kanal
import com.tacettin.evtv.data.Kaynak
import com.tacettin.evtv.data.VARSAYILAN_KAYNAKLAR
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Depo.baslat(this)
        val ob = Depo.durum.value.onbellek
        val eski = System.currentTimeMillis() - ob.guncellemeZamani > 3 * 60 * 60 * 1000L
        if (ob.kanallar.isEmpty() || eski) lifecycleScope.launch { Depo.guncelle() }

        val ilkAcilis = savedInstanceState == null
        val tvMi = televizyonMu()

        // Ayar aciksa son izlenen kanali oynat (TV'de karsilama mesajindan sonra)
        val sonKanaliAc = {
            if (ilkAcilis && Depo.acilistaSonKanal) {
                Depo.durum.value.onbellek.kanallar.firstOrNull { it.anahtar == Depo.sonKanal }
                    ?.let { oynat(it, Depo.durum.value.onbellek.kanallar) }
            }
        }
        if (!tvMi) sonKanaliAc()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Vurgu, background = Arka, surface = Kart)) {
                var karsilama by rememberSaveable { mutableStateOf(tvMi && ilkAcilis) }
                LaunchedEffect(karsilama) {
                    if (karsilama) {
                        delay(3500)
                        karsilama = false
                        sonKanaliAc()
                    }
                }
                Box(Modifier.fillMaxSize().background(Arka)) {
                    AnaEkran(::oynat)
                    AnimatedVisibility(visible = karsilama, enter = fadeIn(), exit = fadeOut()) {
                        Karsilama()
                    }
                }
            }
        }
    }

    private fun televizyonMu(): Boolean {
        val ui = getSystemService(UI_MODE_SERVICE) as UiModeManager
        return ui.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    private fun oynat(kanal: Kanal, liste: List<Kanal>) {
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra(PlayerActivity.ANAHTAR, kanal.anahtar)
                .putStringArrayListExtra(PlayerActivity.LISTE, ArrayList(liste.map { it.anahtar }))
        )
    }
}

/** TV'de acilista 3-4 saniye gorunen karsilama mesaji */
@Composable
private fun Karsilama() {
    Box(
        Modifier.fillMaxSize().background(Color(0xF20F1420)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("📺", fontSize = 64.sp)
            Spacer(Modifier.height(12.dp))
            Text("Merhaba, iyi seyirler!", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            Text(
                "Gülce Hanım'ı ekrandan uzak tutalım 💛",
                color = Vurgu, fontSize = 28.sp, textAlign = TextAlign.Center,
            )
        }
    }
}

private const val FAVORILER = "♥ Favoriler"
private const val SON = "🕘 Son İzlenenler"
private const val TUMU = "Tümü"

@Composable
private fun AnaEkran(oynat: (Kanal, List<Kanal>) -> Unit) {
    val durum by Depo.durum.collectAsStateWithLifecycle()
    val favoriler by Depo.favoriler.collectAsStateWithLifecycle()
    val sonlar by Depo.sonIzlenenler.collectAsStateWithLifecycle()
    var ayarlar by rememberSaveable { mutableStateOf(false) }
    var oluGizle by remember { mutableStateOf(Depo.olulerGizli) }
    val kapsam = rememberCoroutineScope()
    val context = LocalContext.current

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
    var arama by rememberSaveable { mutableStateOf("") }
    var secili by rememberSaveable {
        mutableStateOf(
            when {
                favoriler.isNotEmpty() -> FAVORILER
                sonlar.isNotEmpty() -> SON
                else -> TUMU
            }
        )
    }

    val oncelik = listOf("Genel", "Haber", "Spor", "Çocuk", "Belgesel", "Müzik", "Dini")
    val kategoriler = listOf(FAVORILER, SON, TUMU) +
        ob.kanallar.map { it.kategori }.distinct()
            .sortedWith(compareBy<String> { oncelik.indexOf(it).let { i -> if (i < 0) 99 else i } }.thenBy { it })

    val haritasi = remember(ob.kanallar) { ob.kanallar.associateBy { it.anahtar } }
    val temel = when (secili) {
        FAVORILER -> ob.kanallar.filter { it.anahtar in favoriler }
        SON -> sonlar.mapNotNull { haritasi[it] }
        TUMU -> ob.kanallar
        else -> ob.kanallar.filter { it.kategori == secili }
    }
    val gorunen = temel
        .filter { !oluGizle || Depo.calisiyorMu(it, ob.saglik) }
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

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            items(kategoriler) { k ->
                FilterChip(
                    selected = k == secili, onClick = { secili = k }, label = { Text(k) },
                    modifier = if (k == kategoriler.first()) Modifier.focusRequester(ilkOdak) else Modifier,
                )
            }
        }

        Text(
            "İpucu: Kanalı favorilere eklemek ya da çıkarmak için OK tuşuna basılı tut (telefonda uzun dokun).",
            color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp),
        )

        if (gorunen.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        ob.kanallar.isEmpty() && durum.calisiyor -> "Kanal listeleri indiriliyor…"
                        ob.kanallar.isEmpty() -> "Henüz kanal yok. Yenile tuşuna bas."
                        secili == FAVORILER -> "Henüz favori yok.\nBir kanalın üzerindeyken OK tuşuna basılı tut."
                        secili == SON -> "Henüz kanal izlemedin."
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
                itemsIndexed(gorunen, key = { _, k -> k.anahtar }) { i, k ->
                    KanalKarti(
                        numara = i + 1,
                        kanal = k,
                        calisiyor = Depo.calisiyorMu(k, ob.saglik),
                        favori = k.anahtar in favoriler,
                        tikla = { oynat(k, gorunen) },
                        favoriDegis = { favoriDegistirBildir(context, k.anahtar, k.ad) },
                    )
                }
            }
        }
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

@Composable
private fun KanalKarti(
    numara: Int, kanal: Kanal, calisiyor: Boolean, favori: Boolean,
    tikla: () -> Unit, favoriDegis: () -> Unit,
) {
    var odak by remember { mutableStateOf(false) }
    Column(
        Modifier
            .scale(if (odak) 1.06f else 1f)
            .clip(RoundedCornerShape(12.dp))
            .background(if (odak) Color(0xFF26324A) else Kart)
            .border(3.dp, if (odak) Vurgu else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged { odak = it.isFocused }
            .kumandaTiklama(tikla = tikla, uzunBas = favoriDegis)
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
            Text(
                "$numara", color = Color.White, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.TopStart)
                    .background(Color(0x99000000), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
            )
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
private fun AyarSatiri(baslik: String, aciklama: String?, deger: Boolean, degis: (Boolean) -> Unit) {
    var odak by remember { mutableStateOf(false) }
    // Satirin tamami tek odak noktasi: kumandada OK ile acilip kapanir
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (odak) Color(0xFF26324A) else Kart)
            .border(2.dp, if (odak) Vurgu else Color.Transparent, RoundedCornerShape(8.dp))
            .onFocusChanged { odak = it.isFocused }
            .clickable { degis(!deger) }
            .padding(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(baslik, color = Color.White)
            if (aciklama != null) Text(aciklama, color = Color.Gray, fontSize = 12.sp)
        }
        Switch(checked = deger, onCheckedChange = null)
    }
}

@Composable
private fun AyarlarEkrani(
    oluGizle: Boolean, oluGizleDegis: (Boolean) -> Unit,
    guncelle: () -> Unit, kapat: () -> Unit,
) {
    var kaynaklar by remember { mutableStateOf(Depo.kaynaklar()) }
    var sonKanal by remember { mutableStateOf(Depo.acilistaSonKanal) }
    var yeniAd by remember { mutableStateOf("") }
    var yeniUrl by remember { mutableStateOf("") }
    val durum by Depo.durum.collectAsStateWithLifecycle()
    fun kaydet(l: List<Kaynak>) { kaynaklar = l; Depo.kaynaklariKaydet(l) }
    val ilk = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { ilk.requestFocus() } }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = kapat) { Icon(Icons.Default.ArrowBack, "Geri", tint = Color.White) }
                Text("Ayarlar", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
        item {
            Box(Modifier.focusRequester(ilk)) {
                AyarSatiri("Çalışmayan kanalları gizle", "Kontrolde açılmayan yayınlar listede görünmez", oluGizle, oluGizleDegis)
            }
        }
        item {
            AyarSatiri("Açılışta son kanalı oynat", "Uygulama açılınca en son izlediğin kanal başlar", sonKanal) {
                sonKanal = it; Depo.acilistaSonKanal = it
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
                Button(onClick = { kaydet(VARSAYILAN_KAYNAKLAR) }) { Text("Varsayılanlara dön") }
            }
        }
    }
}
