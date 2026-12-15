package com.tacettin.asmedenetim.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tacettin.asmedenetim.data.Ozet

@Composable
fun BildirimEkrani(vm: AnaVM, ozet: Ozet) {
    var gonder by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        if (ozet.bildirimler.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Henüz bildirim yok", color = Gri, fontWeight = FontWeight.Bold)
                Text(
                    "Görev atamaları, yeni dokümanlar ve duyurular burada görünür; telefonunuza da bildirim olarak gelir.",
                    color = Gri, fontSize = 13.sp
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ozet.bildirimler, key = { it.id }) { b ->
                    val bana = b.hedef == ozet.ben.id
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (bana) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(1.dp)
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(b.baslik, fontWeight = FontWeight.Bold, color = Lacivert, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                Text(zaman(b.tarih), fontSize = 11.sp, color = Gri)
                            }
                            if (b.mesaj.isNotBlank()) Text(b.mesaj, fontSize = 14.sp)
                            Text(
                                (if (bana) "Size özel" else "Herkese") +
                                    (if (b.gonderenId.isNotBlank()) " · " + ozet.kullaniciAdi(b.gonderenId) else ""),
                                fontSize = 11.sp, color = Gri
                            )
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { gonder = true },
            icon = { Icon(Icons.AutoMirrored.Filled.Send, null) },
            text = { Text("Bildirim gönder") },
            containerColor = Turuncu, contentColor = Lacivert,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        )
    }

    if (gonder) {
        var hedef by remember { mutableStateOf("*") }
        var baslik by remember { mutableStateOf("") }
        var mesaj by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { gonder = false },
            title = { Text("Bildirim gönder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecimKutusu(
                        "Kime",
                        listOf("*" to "Herkes") + ozet.kullanicilar.filter { it.id != ozet.ben.id }.sortedBy { it.ad }.map { it.id to it.ad },
                        hedef, { hedef = it }
                    )
                    OutlinedTextField(baslik, { baslik = it }, label = { Text("Başlık") }, singleLine = true, placeholder = { Text("ör. Toplantı 14:00'te") })
                    OutlinedTextField(mesaj, { mesaj = it }, label = { Text("Mesaj") }, minLines = 3)
                    Text("Alıcılar en geç ~15 dakika içinde telefon bildirimi alır.", fontSize = 12.sp, color = Gri)
                }
            },
            confirmButton = {
                TextButton(enabled = baslik.isNotBlank() || mesaj.isNotBlank(), onClick = {
                    vm.islem("bildirimGonder", "hedef" to hedef, "baslik" to baslik.trim(), "mesaj" to mesaj.trim(),
                        basari = "Bildirim gönderildi", mesgulMetin = "Gönderiliyor…")
                    gonder = false
                }) { Text("Gönder") }
            },
            dismissButton = { TextButton(onClick = { gonder = false }) { Text("Vazgeç") } }
        )
    }
}
