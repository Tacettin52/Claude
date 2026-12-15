package com.tacettin.asmedenetim.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tacettin.asmedenetim.data.Dokuman
import com.tacettin.asmedenetim.data.Ozet

@Composable
fun DokumanEkrani(vm: AnaVM, ozet: Ozet) {
    var seciliId by rememberSaveable { mutableStateOf(ozet.sekmeler.firstOrNull()?.id ?: "") }
    val sekmeler = ozet.sekmeler
    val index = sekmeler.indexOfFirst { it.id == seciliId }.let { if (it < 0) 0 else it }
    val sekme = sekmeler.getOrNull(index)

    var sekmeEkle by remember { mutableStateOf(false) }
    var sekmeDuzenle by remember { mutableStateOf(false) }
    var aramaAcik by remember { mutableStateOf(false) }
    var arama by remember { mutableStateOf("") }
    var yuklenecek by remember { mutableStateOf<AnaVM.SeciliDosya?>(null) }
    var silinecek by remember { mutableStateOf<Dokuman?>(null) }

    val secici = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val d = vm.dosyaBilgisi(uri)
            if (d.boyut > AnaVM.MAKS_BOYUT) vm.mesaj("Dosya çok büyük (en fazla 30 MB)") else yuklenecek = d
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (sekmeler.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    TextButton(onClick = { sekmeEkle = true }) { Text("+ İlk sekmeyi ekle") }
                }
            } else {
                ScrollableTabRow(
                    selectedTabIndex = index,
                    edgePadding = 8.dp,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = Lacivert
                ) {
                    sekmeler.forEachIndexed { i, s ->
                        val adet = ozet.dokumanlar.count { it.sekmeId == s.id }
                        Tab(
                            selected = i == index,
                            onClick = { seciliId = s.id },
                            text = { Text("${s.ad} ($adet)", fontWeight = if (i == index) FontWeight.Bold else FontWeight.Normal) }
                        )
                    }
                    Tab(selected = false, onClick = { sekmeEkle = true }, text = { Text("+ Sekme", color = Turuncu, fontWeight = FontWeight.Bold) })
                }
            }

            if (sekme != null) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (aramaAcik) {
                        OutlinedTextField(
                            arama, { arama = it }, singleLine = true, placeholder = { Text("Tüm sekmelerde ara") },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Text(sekme.ad, fontWeight = FontWeight.Bold, color = Lacivert, fontSize = 18.sp, modifier = Modifier.weight(1f))
                    }
                    IconButton(onClick = { aramaAcik = !aramaAcik; arama = "" }) { Icon(Icons.Filled.Search, "Ara") }
                    if (ozet.ben.yonetici) IconButton(onClick = { sekmeDuzenle = true }) { Icon(Icons.Filled.Edit, "Sekmeyi düzenle") }
                }

                val liste = if (aramaAcik && arama.isNotBlank()) {
                    ozet.dokumanlar.filter { it.ad.contains(arama, true) || it.aciklama.contains(arama, true) }
                } else {
                    ozet.dokumanlar.filter { it.sekmeId == sekme.id }
                }.sortedByDescending { it.tarih }

                if (liste.isEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (aramaAcik && arama.isNotBlank()) "Sonuç yok" else "Bu sekmede doküman yok", color = Gri)
                        Spacer(Modifier.height(4.dp))
                        if (!aramaAcik) Text("Sağ alttaki “Yükle” ile ekleyebilirsiniz. Bilgisayardan yüklemek için: Ayarlar › Bilgisayardan doküman ekle.", color = Gri, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(liste, key = { it.id }) { d ->
                            DokumanSatiri(
                                d, ozet,
                                sekmeAdi = if (aramaAcik) ozet.sekmeler.firstOrNull { it.id == d.sekmeId }?.ad else null,
                                silinebilir = d.yukleyenId == ozet.ben.id || ozet.ben.yonetici,
                                ac = { vm.ac(d) }, paylas = { vm.ac(d, paylas = true) }, sil = { silinecek = d }
                            )
                        }
                    }
                }
            }
        }

        if (sekme != null) {
            ExtendedFloatingActionButton(
                onClick = { secici.launch("*/*") },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Yükle") },
                containerColor = Turuncu,
                contentColor = Lacivert,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
            )
        }
    }

    // ------------------------------------------------------------------ diyaloglar
    if (sekmeEkle) {
        var ad by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { sekmeEkle = false },
            title = { Text("Yeni sekme") },
            text = {
                OutlinedTextField(ad, { ad = it }, singleLine = true, label = { Text("Sekme adı") }, placeholder = { Text("ör. NDE Raporları") })
            },
            confirmButton = {
                TextButton(enabled = ad.isNotBlank(), onClick = {
                    vm.islem("sekmeEkle", "ad" to ad.trim(), basari = "Sekme eklendi")
                    sekmeEkle = false
                }) { Text("Ekle") }
            },
            dismissButton = { TextButton(onClick = { sekmeEkle = false }) { Text("Vazgeç") } }
        )
    }

    if (sekmeDuzenle && sekme != null) {
        var ad by remember { mutableStateOf(sekme.ad) }
        var silOnay by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { sekmeDuzenle = false },
            title = { Text("Sekmeyi düzenle") },
            text = {
                Column {
                    OutlinedTextField(ad, { ad = it }, singleLine = true, label = { Text("Sekme adı") })
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { silOnay = true }) { Text("Bu sekmeyi sil", color = Kirmizi) }
                }
            },
            confirmButton = {
                TextButton(enabled = ad.isNotBlank(), onClick = {
                    vm.islem("sekmeAdlandir", "id" to sekme.id, "ad" to ad.trim())
                    sekmeDuzenle = false
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { sekmeDuzenle = false }) { Text("Vazgeç") } }
        )
        if (silOnay) {
            val adet = ozet.dokumanlar.count { it.sekmeId == sekme.id }
            OnayDiyalog(
                "“${sekme.ad}” silinsin mi?",
                if (adet > 0) "İçindeki $adet doküman da silinecek (Drive çöp kutusuna taşınır)." else "Sekme boş.",
                kapat = { silOnay = false }
            ) {
                vm.islem("sekmeSil", "id" to sekme.id, basari = "Sekme silindi")
                sekmeDuzenle = false
            }
        }
    }

    yuklenecek?.let { dosya ->
        var ad by remember(dosya) { mutableStateOf(dosya.ad) }
        var aciklama by remember(dosya) { mutableStateOf("") }
        var hedef by remember(dosya) { mutableStateOf(sekme?.id ?: "") }
        AlertDialog(
            onDismissRequest = { yuklenecek = null },
            title = { Text("Doküman yükle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(ad, { ad = it }, label = { Text("Dosya adı") }, singleLine = true)
                    OutlinedTextField(aciklama, { aciklama = it }, label = { Text("Açıklama (isteğe bağlı)") }, placeholder = { Text("ör. Rev.2, onaylı") })
                    SecimKutusu("Sekme", sekmeler.map { it.id to it.ad }, hedef, { hedef = it })
                    Text(boyutMetni(dosya.boyut), color = Gri, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(enabled = ad.isNotBlank() && hedef.isNotBlank(), onClick = {
                    vm.yukle(hedef, dosya, ad.trim(), aciklama.trim())
                    seciliId = hedef
                    yuklenecek = null
                }) { Text("Yükle") }
            },
            dismissButton = { TextButton(onClick = { yuklenecek = null }) { Text("Vazgeç") } }
        )
    }

    silinecek?.let { d ->
        OnayDiyalog("Doküman silinsin mi?", d.ad, kapat = { silinecek = null }) {
            vm.islem("dokumanSil", "id" to d.id, basari = "Silindi")
        }
    }
}

@Composable
private fun DokumanSatiri(
    d: Dokuman, ozet: Ozet, sekmeAdi: String?, silinebilir: Boolean,
    ac: () -> Unit, paylas: () -> Unit, sil: () -> Unit
) {
    Card(
        Modifier.fillMaxWidth().clickable { ac() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(1.dp)
    ) {
        Row(Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val (etiket, renk) = turEtiketi(d)
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(renk),
                contentAlignment = Alignment.Center
            ) { Text(etiket, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.ad, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (d.aciklama.isNotBlank()) Text(d.aciklama, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(sekmeAdi, ozet.kullaniciAdi(d.yukleyenId), zaman(d.tarih), boyutMetni(d.boyut).ifBlank { null })
                        .joinToString(" · "),
                    fontSize = 12.sp, color = Gri
                )
            }
            IconButton(onClick = paylas) { Icon(Icons.Filled.Share, "Paylaş", tint = Gri) }
            if (silinebilir) IconButton(onClick = sil) { Icon(Icons.Filled.Delete, "Sil", tint = Gri) }
        }
    }
}

private fun turEtiketi(d: Dokuman): Pair<String, Color> {
    val uz = d.ad.substringAfterLast('.', "").lowercase()
    return when {
        uz == "pdf" || d.mime.contains("pdf") -> "PDF" to Color(0xFFD32F2F)
        uz in setOf("xls", "xlsx", "xlsm", "csv") -> "XLS" to Color(0xFF2E7D32)
        uz in setOf("doc", "docx") -> "DOC" to Color(0xFF1565C0)
        uz in setOf("dwg", "dxf") -> "DWG" to Color(0xFF6A1B9A)
        d.mime.startsWith("image/") -> "IMG" to Color(0xFFEF6C00)
        uz.isNotBlank() -> uz.take(4).uppercase() to Color(0xFF546E7A)
        else -> "DOSYA" to Color(0xFF546E7A)
    }
}
