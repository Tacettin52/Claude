package com.tacettin.asmedenetim.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tacettin.asmedenetim.data.Gorev
import com.tacettin.asmedenetim.data.Ozet
import java.time.LocalDate

private enum class Filtre(val ad: String) { BANA("Bana atanan"), VERDIGIM("Oluşturduğum"), TUMU("Tümü") }

@Composable
fun GorevEkrani(vm: AnaVM, ozet: Ozet) {
    var filtre by rememberSaveable { mutableStateOf(Filtre.TUMU) }
    var bitenleriGoster by rememberSaveable { mutableStateOf(false) }
    var duzenlenen by remember { mutableStateOf<Gorev?>(null) }
    var yeni by remember { mutableStateOf(false) }

    val bugun = LocalDate.now()
    val liste = ozet.gorevler
        .filter {
            when (filtre) {
                Filtre.BANA -> it.atananId == ozet.ben.id
                Filtre.VERDIGIM -> it.olusturanId == ozet.ben.id
                Filtre.TUMU -> true
            }
        }
        .filter { bitenleriGoster || it.durum != "tamam" }
        .sortedWith(
            compareBy<Gorev>({ it.durum == "tamam" }, { it.sonTarih.ifBlank { "9999-99-99" } }, { oncelikSira(it.oncelik) }, { it.olusturma })
        )
    val bitenSayisi = ozet.gorevler.count { it.durum == "tamam" }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Filtre.entries.forEach { f ->
                    FilterChip(selected = filtre == f, onClick = { filtre = f }, label = { Text(f.ad, fontSize = 12.sp) })
                }
            }
            val tik: (@Composable () -> Unit)? = if (bitenleriGoster) {
                { Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) }
            } else null
            Row(Modifier.padding(horizontal = 12.dp)) {
                FilterChip(
                    selected = bitenleriGoster, onClick = { bitenleriGoster = !bitenleriGoster },
                    label = { Text("Tamamlananları göster ($bitenSayisi)", fontSize = 12.sp) },
                    leadingIcon = tik
                )
            }
            if (liste.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Görev yok", color = Gri, fontWeight = FontWeight.Bold)
                    Text("“Görev ekle” ile yapılacakları yazıp kişilere atayabilirsiniz.", color = Gri, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(liste, key = { it.id }) { g ->
                        GorevKarti(g, ozet, bugun,
                            tikla = { duzenlenen = g },
                            durumDegistir = {
                                val sonraki = if (g.durum == "tamam") "yapilacak" else "tamam"
                                vm.islem("gorevDurum", "id" to g.id, "durum" to sonraki,
                                    basari = if (sonraki == "tamam") "Tamamlandı ✓" else "Yeniden açıldı")
                            })
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { yeni = true },
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text("Görev ekle") },
            containerColor = Turuncu, contentColor = Lacivert,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        )
    }

    if (yeni) GorevDiyalog(vm, ozet, null) { yeni = false }
    duzenlenen?.let { g -> GorevDiyalog(vm, ozet, g) { duzenlenen = null } }
}

private fun oncelikSira(o: String) = when (o) { "yuksek" -> 0; "normal" -> 1; else -> 2 }

@Composable
private fun GorevKarti(g: Gorev, ozet: Ozet, bugun: LocalDate, tikla: () -> Unit, durumDegistir: () -> Unit) {
    val bitti = g.durum == "tamam"
    val son = isoTarih(g.sonTarih)
    val gecikti = !bitti && son != null && son.isBefore(bugun)
    Card(
        Modifier.fillMaxWidth().clickable { tikla() },
        colors = CardDefaults.cardColors(containerColor = if (bitti) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(1.dp)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            // tamamla kutusu
            Box(
                Modifier.padding(top = 2.dp).size(26.dp).clip(CircleShape)
                    .background(if (bitti) Yesil else Color.Transparent)
                    .clickable { durumDegistir() },
                contentAlignment = Alignment.Center
            ) {
                if (bitti) Icon(Icons.Filled.Check, "Tamamlandı", tint = Color.White, modifier = Modifier.size(18.dp))
                else Box(Modifier.size(22.dp).clip(CircleShape).background(Gri.copy(alpha = .35f)).padding(2.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    g.baslik, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (bitti) TextDecoration.LineThrough else null,
                    color = if (bitti) Gri else Color.Unspecified
                )
                if (g.aciklama.isNotBlank() && !bitti) {
                    Text(g.aciklama, fontSize = 13.sp, color = Gri, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Person, null, Modifier.size(14.dp), tint = Gri)
                    Text(ozet.kullaniciAdi(g.atananId), fontSize = 12.sp, color = Gri)
                    if (son != null) {
                        Icon(Icons.Filled.DateRange, null, Modifier.size(14.dp), tint = if (gecikti) Kirmizi else Gri)
                        Text(kisaTarih(g.sonTarih) + if (gecikti) " (gecikti)" else "", fontSize = 12.sp,
                            color = if (gecikti) Kirmizi else Gri, fontWeight = if (gecikti) FontWeight.Bold else FontWeight.Normal)
                    }
                }
                if (!bitti && (g.oncelik != "normal" || g.durum == "devam")) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (g.oncelik == "yuksek") Etiket("Yüksek öncelik", Kirmizi)
                        if (g.oncelik == "dusuk") Etiket("Düşük öncelik", Gri)
                        if (g.durum == "devam") Etiket("Devam ediyor", LacivertAcik)
                    }
                }
            }
        }
    }
}

@Composable
private fun Etiket(metin: String, renk: Color) {
    Text(
        metin, color = renk, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(renk.copy(alpha = .12f)).padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
private fun GorevDiyalog(vm: AnaVM, ozet: Ozet, g: Gorev?, kapat: () -> Unit) {
    var baslik by remember { mutableStateOf(g?.baslik ?: "") }
    var aciklama by remember { mutableStateOf(g?.aciklama ?: "") }
    var atanan by remember { mutableStateOf(g?.atananId ?: "") }
    var sonTarih by remember { mutableStateOf(g?.sonTarih ?: "") }
    var oncelik by remember { mutableStateOf(g?.oncelik ?: "normal") }
    var durum by remember { mutableStateOf(g?.durum ?: "yapilacak") }
    var tarihSec by remember { mutableStateOf(false) }
    var silOnay by remember { mutableStateOf(false) }
    val silebilir = g != null && (g.olusturanId == ozet.ben.id || ozet.ben.yonetici)

    AlertDialog(
        onDismissRequest = kapat,
        title = { Text(if (g == null) "Yeni görev" else "Görevi düzenle") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(baslik, { baslik = it }, label = { Text("Görev") }, placeholder = { Text("ör. Mukavemet hesaplarını kontrol et") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(aciklama, { aciklama = it }, label = { Text("Açıklama / not") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                SecimKutusu(
                    "Atanan kişi",
                    listOf("" to "Atanmamış") + ozet.kullanicilar.sortedBy { it.ad }.map { it.id to (it.ad + if (it.id == ozet.ben.id) " (ben)" else "") },
                    atanan, { atanan = it }
                )
                OutlinedButton(onClick = { tarihSec = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.DateRange, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (sonTarih.isBlank()) "Son tarih seç (isteğe bağlı)" else "Son tarih: " + ortaTarih(sonTarih), Modifier.weight(1f))
                    if (sonTarih.isNotBlank()) Text("✕", Modifier.clickable { sonTarih = "" }.padding(4.dp), color = Gri)
                }
                SecimKutusu("Öncelik", listOf("yuksek" to "Yüksek", "normal" to "Normal", "dusuk" to "Düşük"), oncelik, { oncelik = it })
                SecimKutusu("Durum", listOf("yapilacak" to "Yapılacak", "devam" to "Devam ediyor", "tamam" to "Tamamlandı"), durum, { durum = it })
                if (g != null) {
                    Text(
                        "Oluşturan: ${ozet.kullaniciAdi(g.olusturanId)} · ${zaman(g.olusturma)}",
                        fontSize = 12.sp, color = Gri
                    )
                    if (silebilir) TextButton(onClick = { silOnay = true }) { Text("Görevi sil", color = Kirmizi) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = baslik.isNotBlank(), onClick = {
                vm.islem(
                    "gorevKaydet",
                    "id" to g?.id, "baslik" to baslik.trim(), "aciklama" to aciklama.trim(), "atananId" to atanan,
                    "sonTarih" to sonTarih, "oncelik" to oncelik, "durum" to durum,
                    basari = if (g == null) (if (atanan.isNotBlank() && atanan != ozet.ben.id) "Görev eklendi, kişiye bildirim gitti" else "Görev eklendi") else "Kaydedildi"
                )
                kapat()
            }) { Text("Kaydet") }
        },
        dismissButton = { TextButton(onClick = kapat) { Text("Vazgeç") } }
    )

    if (tarihSec) TarihSec(sonTarih, kapat = { tarihSec = false }) { sonTarih = it }
    if (silOnay && g != null) {
        OnayDiyalog("Görev silinsin mi?", g.baslik, kapat = { silOnay = false }) {
            vm.islem("gorevSil", "id" to g.id, basari = "Görev silindi")
            kapat()
        }
    }
}
