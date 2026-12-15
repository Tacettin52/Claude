package com.tacettin.asmedenetim.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tacettin.asmedenetim.data.Ozet
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Denetim saati olarak sabah 09:00 kabul edilir */
private val DENETIM_SAATI: LocalTime = LocalTime.of(9, 0)

@Composable
internal fun SayacEkrani(vm: AnaVM, ozet: Ozet, git: (Bolum) -> Unit) {
    val ayar = ozet.ayarlar
    val hedefGun = isoTarih(ayar.denetimTarihi)
    var simdi by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            simdi = LocalDateTime.now()
            delay(1000)
        }
    }
    var tarihSec by remember { mutableStateOf(false) }
    var adDuzenle by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ---------------------------------------------------- büyük sayaç
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Lacivert, LacivertAcik)))
                .padding(22.dp)
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        ayar.denetimAdi.uppercase(), color = Turuncu, fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp, fontSize = 13.sp
                    )
                    if (ozet.ben.yonetici) {
                        Icon(
                            Icons.Filled.Edit, "Adı değiştir", tint = Color.White.copy(alpha = .6f),
                            modifier = Modifier.padding(start = 6.dp).size(16.dp).clickable { adDuzenle = true }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (hedefGun == null) {
                    Text("Denetim tarihi belirlenmedi", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (ozet.ben.yonetici) "Aşağıdan tarihi seçin" else "Yönetici tarihi belirleyince sayaç başlayacak",
                        color = Color.White.copy(alpha = .7f)
                    )
                } else {
                    val bugun = simdi.toLocalDate()
                    val gunFark = java.time.temporal.ChronoUnit.DAYS.between(bugun, hedefGun)
                    when {
                        gunFark < 0 -> {
                            Text("Denetim tamamlandı", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                            Text("${-gunFark} gün önce", color = Color.White.copy(alpha = .7f))
                        }
                        gunFark == 0L -> {
                            Text("BUGÜN", color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Black)
                            Text("Denetim günü — başarılar!", color = Color.White.copy(alpha = .8f))
                        }
                        else -> {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text("$gunFark", color = Color.White, fontSize = 88.sp, fontWeight = FontWeight.Black, lineHeight = 88.sp)
                                Spacer(Modifier.width(8.dp))
                                Text("gün\nkaldı", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 14.dp))
                            }
                            val kalan = Duration.between(simdi, LocalDateTime.of(hedefGun, DENETIM_SAATI))
                            if (!kalan.isNegative) {
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SayacKutusu(kalan.toHours() % 24, "saat")
                                    SayacKutusu(kalan.toMinutes() % 60, "dakika")
                                    SayacKutusu(kalan.seconds % 60, "saniye")
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            val hafta = gunFark / 7
                            if (hafta > 0) Text("≈ $hafta hafta · ${isGunu(bugun, hedefGun)} iş günü", color = Color.White.copy(alpha = .7f), fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.DateRange, null, tint = Turuncu, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(uzunTarih(ayar.denetimTarihi), color = Color.White)
                    }
                }
                if (ozet.ben.yonetici) {
                    Spacer(Modifier.height(14.dp))
                    OutlinedButton(onClick = { tarihSec = true }) {
                        Text(if (hedefGun == null) "Denetim tarihini seç" else "Tarihi değiştir", color = Color.White)
                    }
                }
            }
        }

        // ---------------------------------------------------- görev ilerlemesi
        val toplam = ozet.gorevler.size
        val biten = ozet.gorevler.count { it.durum == "tamam" }
        val devam = ozet.gorevler.count { it.durum == "devam" }
        Kart(baslik = "Hazırlık durumu", tikla = { git(Bolum.GOREV) }) {
            if (toplam == 0) {
                Text("Henüz görev yok. Görevler sekmesinden ekleyin.", color = Gri)
            } else {
                val oran = biten.toFloat() / toplam
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("%${(oran * 100).toInt()}", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Lacivert)
                    Spacer(Modifier.width(12.dp))
                    Text("$biten / $toplam görev tamamlandı\n$devam devam ediyor", color = Gri, fontSize = 13.sp)
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { oran }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    color = Yesil, trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }

        // ---------------------------------------------------- bana atananlar
        val benim = ozet.gorevler.filter { it.atananId == ozet.ben.id && it.durum != "tamam" }
            .sortedWith(compareBy({ it.sonTarih.ifBlank { "9999" } }, { it.olusturma }))
        Kart(baslik = "Bana atanan görevler (${benim.size})", tikla = { git(Bolum.GOREV) }) {
            if (benim.isEmpty()) Text("Açık göreviniz yok 👍", color = Gri)
            benim.take(5).forEach { g ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (g.oncelik == "yuksek") Kirmizi else Turuncu))
                    Spacer(Modifier.width(10.dp))
                    Text(g.baslik, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (g.sonTarih.isNotBlank()) {
                        val gecti = isoTarih(g.sonTarih)?.isBefore(LocalDate.now()) == true
                        Text(kisaTarih(g.sonTarih), fontSize = 12.sp, color = if (gecti) Kirmizi else Gri)
                    }
                }
            }
            if (benim.size > 5) Text("+${benim.size - 5} görev daha", color = Gri, fontSize = 12.sp)
        }

        // ---------------------------------------------------- dokümanlar
        Kart(baslik = "Dokümanlar (${ozet.dokumanlar.size})", tikla = { git(Bolum.DOKUMAN) }) {
            ozet.sekmeler.forEach { s ->
                val adet = ozet.dokumanlar.count { it.sekmeId == s.id }
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(s.ad, Modifier.weight(1f))
                    Text("$adet", fontWeight = FontWeight.Bold, color = if (adet == 0) Kirmizi else Lacivert)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (tarihSec) {
        TarihSec(ayar.denetimTarihi, kapat = { tarihSec = false }) { yeni ->
            vm.islem("ayarKaydet", "denetimTarihi" to yeni, basari = "Denetim tarihi kaydedildi")
        }
    }
    if (adDuzenle) {
        var ad by remember { mutableStateOf(ayar.denetimAdi) }
        AlertDialog(
            onDismissRequest = { adDuzenle = false },
            title = { Text("Denetim adı") },
            text = { OutlinedTextField(ad, { ad = it }, singleLine = true, placeholder = { Text("ör. ASME U/R Sertifika Yenileme") }) },
            confirmButton = {
                TextButton(onClick = {
                    vm.islem("ayarKaydet", "denetimAdi" to ad)
                    adDuzenle = false
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { adDuzenle = false }) { Text("Vazgeç") } }
        )
    }
}

@Composable
private fun SayacKutusu(deger: Long, etiket: String) {
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = .12f)).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(deger.toString().padStart(2, '0'), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(etiket, color = Color.White.copy(alpha = .7f), fontSize = 11.sp)
    }
}

@Composable
fun Kart(baslik: String, tikla: (() -> Unit)? = null, icerik: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().let { if (tikla != null) it.clickable { tikla?.invoke() } else it },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(baslik, fontWeight = FontWeight.Bold, color = Lacivert)
            Spacer(Modifier.height(10.dp))
            icerik()
        }
    }
}

/** Bugünden (hariç) hedef güne (hariç) hafta içi gün sayısı */
private fun isGunu(bas: LocalDate, son: LocalDate): Int {
    var g = bas.plusDays(1)
    var n = 0
    while (g.isBefore(son)) {
        if (g.dayOfWeek.value <= 5) n++
        g = g.plusDays(1)
    }
    return n
}
