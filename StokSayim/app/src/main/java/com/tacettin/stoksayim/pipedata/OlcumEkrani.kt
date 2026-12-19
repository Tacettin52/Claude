@file:OptIn(ExperimentalMaterial3Api::class)

package com.tacettin.stoksayim.pipedata

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

private val NPSLER = BORULAR.map { it.nps }

@Composable
fun OlcumEkrani(geri: () -> Unit) {
    var sekme by remember { mutableStateOf(0) }
    val sekmeler = listOf("Boru", "Dirsek / Tee", "Flanş", "Hesap")

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(geri) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
                title = { Text("Ölçüm Aracı") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                sekmeler.forEachIndexed { i, s -> FilterChip(sekme == i, { sekme = i }, label = { Text(s) }) }
            }
            HorizontalDivider()
            Box(Modifier.fillMaxSize()) {
                when (sekme) {
                    0 -> BoruSekmesi()
                    1 -> DirsekSekmesi()
                    2 -> FlansSekmesi()
                    else -> HesapSekmesi()
                }
            }
        }
    }
}

@Composable
private fun NpsSecici(secili: String, haric: Set<String> = emptySet(), sec: (String) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        NPSLER.filterNot { it in haric }.forEach { n ->
            FilterChip(secili == n, { sec(n) }, label = { Text(n + "\"") })
        }
    }
}

@Composable
private fun Uyari() {
    Text(
        "Değerler ASME standart tablolarından alınmıştır; kritik işlerde kontrollü dokümanla teyit edin.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.outline,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun Baslik(t: String) =
    Text(t, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))

@Composable
private fun Mono(t: String, agirlik: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier) =
    Text(t, fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = agirlik, modifier = modifier)

// ───────── Boru ─────────

@Composable
private fun BoruSekmesi() {
    var nps by remember { mutableStateOf("2") }
    var malzeme by remember { mutableStateOf(YOGUNLUK.first()) }
    val boru = BORULAR.first { it.nps == nps }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        NpsSecici(nps) { nps = it }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            YOGUNLUK.forEach { m ->
                FilterChip(malzeme == m, { malzeme = m }, label = { Text(m.first) })
            }
        }
        Card(Modifier.fillMaxWidth().padding(top = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(12.dp)) {
                Text("$nps\"  boru", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Dış çap (OD): ${fmt(boru.od)} mm   •   ${fmt(boru.od / 25.4, 3)} inç", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Baslik("Et kalınlığı ve ağırlık (${malzeme.first})")
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Mono("Cetvel", FontWeight.Bold, Modifier.width(96.dp))
            Mono("et", FontWeight.Bold, Modifier.width(52.dp))
            Mono("iç çap", FontWeight.Bold, Modifier.width(60.dp))
            Mono("kg/m", FontWeight.Bold, Modifier.weight(1f))
        }
        HorizontalDivider()
        boru.cetveller.forEach { c ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Mono(c.etiket, FontWeight.Medium, Modifier.width(96.dp))
                Mono(fmt(c.et), modifier = Modifier.width(52.dp))
                Mono(fmt(icCap(boru.od, c.et)), modifier = Modifier.width(60.dp))
                Mono(fmt(agirlikKgM(boru.od, c.et, malzeme.second)), modifier = Modifier.weight(1f))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
        val std = boru.cetveller.firstOrNull { it.etiket.startsWith("STD") } ?: boru.cetveller.first()
        Text(
            "Su dolu (${std.etiket}): +${fmt(suKgM(boru.od, std.et))} kg/m",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 6.dp),
        )
        Uyari()
        Spacer(Modifier.height(24.dp))
    }
}

// ───────── Dirsek / Tee / Redüksiyon ─────────

@Composable
private fun DirsekSekmesi() {
    var nps by remember { mutableStateOf("2") }
    val boru = BORULAR.first { it.nps == nps }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        NpsSecici(nps) { nps = it }
        Baslik("Dirsek — merkezden yüze (center-to-end)")
        Satir("90° uzun radyus (LR)", "${fmt(el90LR(boru.npsInch))} mm")
        Satir("90° kısa radyus (SR)", "${fmt(el90SR(boru.npsInch))} mm")
        Satir("45° uzun radyus (LR)", EL45[nps]?.let { "$it mm" } ?: "—")
        Baslik("Eşit Tee — merkezden yüze")
        Satir("Tee (run = branch)", TEE[nps]?.let { "$it mm" } ?: "—")
        Baslik("Redüksiyon boyu (bu çap büyük uç)")
        Satir("Konsantrik / Eksantrik", REDUKSIYON[nps]?.let { "$it mm" } ?: "—")
        Text(
            "90° LR = 1½ × çap, 90° SR = 1 × çap (B16.9). Dirseği keserken ağız payını (root gap) ayrıca ekleyin.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp),
        )
        Uyari()
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Satir(sol: String, sag: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(sol, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(sag, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
}

// ───────── Flanş ─────────

@Composable
private fun FlansSekmesi() {
    var nps by remember { mutableStateOf("2") }
    var sinif by remember { mutableStateOf("Class 150") }
    val f = FLANS[sinif]?.get(nps)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        NpsSecici(nps) { nps = it }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FLANS.keys.forEach { s -> FilterChip(sinif == s, { sinif = s }, label = { Text(s) }) }
        }
        Baslik("$nps\"  $sinif  flanş (B16.5)")
        if (f == null) {
            Text("Bu ölçü için veri yok.", Modifier.padding(top = 8.dp))
        } else {
            Satir("Dış çap (O)", "${fmt(f.od)} mm")
            Satir("Delik çemberi (BC)", "${fmt(f.cap)} mm")
            Satir("Cıvata", "${f.boltSayi} × ${f.bolt}")
            Satir("Flanş kalınlığı", "${fmt(f.kalinlik)} mm")
        }
        Uyari()
        Spacer(Modifier.height(24.dp))
    }
}

// ───────── Hesap ─────────

@Composable
private fun HesapSekmesi() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        OfsetKart()
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        AgirlikKart()
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        CevreKart()
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        CeviriciKart()
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Sonuc(t: String) =
    Text(t, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))

@Composable
private fun AlanRow(deger: String, etiket: String, son: String = "", degisti: (String) -> Unit) {
    OutlinedTextField(
        deger, degisti, Modifier.fillMaxWidth(),
        label = { Text(etiket) }, singleLine = true,
        suffix = if (son.isEmpty()) null else ({ Text(son) }),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

@Composable
private fun OfsetKart() {
    var ofset by remember { mutableStateOf("") }
    var aci by remember { mutableStateOf(45.0) }
    Baslik("Ofset hesabı")
    Row(Modifier.horizontalScroll(rememberScrollState()).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(11.25, 22.5, 30.0, 45.0, 60.0).forEach { a ->
            FilterChip(aci == a, { aci = a }, label = { Text("${fmt(a)}°") })
        }
    }
    Spacer(Modifier.height(6.dp))
    AlanRow(ofset, "Ofset (iki eksen arası)", "mm") { ofset = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }
    val o = say(ofset)
    if (o != null && o > 0) {
        val r = Math.toRadians(aci)
        Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Column(Modifier.padding(12.dp)) {
                Sonuc("Diyagonal (travel): ${fmt(o / sin(r))} mm")
                Sonuc("İlerleme (run): ${fmt(o / tan(r))} mm")
                Text("Diyagonal = ofset ÷ sin(açı). 45°'de diyagonal = ofset × 1,414.", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun AgirlikKart() {
    var od by remember { mutableStateOf("") }
    var et by remember { mutableStateOf("") }
    var boy by remember { mutableStateOf("") }
    Baslik("Boru / profil ağırlığı (çelik)")
    AlanRow(od, "Dış çap", "mm") { od = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }
    Spacer(Modifier.height(6.dp))
    AlanRow(et, "Et kalınlığı", "mm") { et = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }
    Spacer(Modifier.height(6.dp))
    AlanRow(boy, "Boy (opsiyonel)", "m") { boy = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }
    val d = say(od); val t = say(et)
    if (d != null && t != null && t > 0 && t * 2 < d) {
        val kgm = agirlikKgM(d, t, 7.85)
        Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Column(Modifier.padding(12.dp)) {
                Sonuc("${fmt(kgm)} kg/m")
                say(boy)?.let { if (it > 0) Sonuc("${fmt(kgm * it)} kg  ($it m)") }
            }
        }
    }
}

@Composable
private fun CevreKart() {
    var od by remember { mutableStateOf("") }
    Baslik("Çevre / sarma ölçüsü")
    AlanRow(od, "Dış çap", "mm") { od = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }
    say(od)?.let { if (it > 0) Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.padding(12.dp)) { Sonuc("Çevre: ${fmt(Math.PI * it)} mm") }
    } }
}

@Composable
private fun CeviriciKart() {
    var deger by remember { mutableStateOf("") }
    var tur by remember { mutableStateOf("inç → mm") }
    val turler = listOf("inç → mm", "mm → inç", "bar → psi", "psi → bar", "°C → °F", "°F → °C")
    Baslik("Birim çevirici")
    Row(Modifier.horizontalScroll(rememberScrollState()).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        turler.forEach { t -> FilterChip(tur == t, { tur = t }, label = { Text(t) }) }
    }
    Spacer(Modifier.height(6.dp))
    AlanRow(deger, "Değer", "") { deger = it.filter { c -> c.isDigit() || c == ',' || c == '.' || c == '-' } }
    say(deger)?.let { v ->
        val s = when (tur) {
            "inç → mm" -> "${fmt(v * 25.4)} mm"
            "mm → inç" -> "${fmt(v / 25.4, 3)} inç"
            "bar → psi" -> "${fmt(v * 14.5038)} psi"
            "psi → bar" -> "${fmt(v / 14.5038)} bar"
            "°C → °F" -> "${fmt(v * 9 / 5 + 32)} °F"
            else -> "${fmt((v - 32) * 5 / 9)} °C"
        }
        Card(Modifier.fillMaxWidth().padding(top = 8.dp)) { Column(Modifier.padding(12.dp)) { Sonuc(s) } }
    }
}
