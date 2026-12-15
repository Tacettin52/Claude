package com.tacettin.asmedenetim.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

val Lacivert = Color(0xFF0D2847)
val LacivertAcik = Color(0xFF1F4E79)
val Turuncu = Color(0xFFFF9F1C)
val Kirmizi = Color(0xFFC62828)
val Yesil = Color(0xFF2E7D32)
val Gri = Color(0xFF6B7280)

private val Renkler = lightColorScheme(
    primary = Lacivert,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4F5),
    onPrimaryContainer = Lacivert,
    secondary = Turuncu,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFFFFE8C7),
    onSecondaryContainer = Color(0xFF4A2C00),
    background = Color(0xFFF4F6FA),
    surface = Color.White,
    surfaceVariant = Color(0xFFE9EDF3),
    error = Kirmizi
)

@Composable
fun AsmeTema(icerik: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Renkler, content = icerik)
}

private val TR = Locale("tr", "TR")
private val gunAyYil = DateTimeFormatter.ofPattern("d MMMM yyyy", TR)
private val gunAyYilGun = DateTimeFormatter.ofPattern("d MMMM yyyy, EEEE", TR)
private val kisa = DateTimeFormatter.ofPattern("dd.MM.yyyy", TR)
private val zamanFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", TR)

fun isoTarih(iso: String): LocalDate? = runCatching { LocalDate.parse(iso) }.getOrNull()
fun uzunTarih(iso: String): String = isoTarih(iso)?.format(gunAyYilGun) ?: "Belirlenmedi"
fun ortaTarih(iso: String): String = isoTarih(iso)?.format(gunAyYil) ?: ""
fun kisaTarih(iso: String): String = isoTarih(iso)?.format(kisa) ?: ""
fun zaman(ms: Long): String =
    if (ms <= 0) "" else Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(zamanFmt)

fun boyutMetni(b: Long): String = when {
    b <= 0 -> ""
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> "${b / 1024} KB"
    else -> String.format(TR, "%.1f MB", b / 1048576.0)
}

fun durumAdi(d: String) = when (d) {
    "devam" -> "Devam ediyor"
    "tamam" -> "Tamamlandı"
    else -> "Yapılacak"
}

fun oncelikAdi(o: String) = when (o) {
    "yuksek" -> "Yüksek"
    "dusuk" -> "Düşük"
    else -> "Normal"
}

/** Tarih seçici; seçilen gün yyyy-MM-dd olarak döner */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TarihSec(baslangic: String, kapat: () -> Unit, secildi: (String) -> Unit) {
    val ilk = isoTarih(baslangic)?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
    val durum = rememberDatePickerState(initialSelectedDateMillis = ilk ?: System.currentTimeMillis())
    DatePickerDialog(
        onDismissRequest = kapat,
        confirmButton = {
            TextButton(onClick = {
                durum.selectedDateMillis?.let {
                    secildi(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString())
                }
                kapat()
            }) { Text("Tamam") }
        },
        dismissButton = { TextButton(onClick = kapat) { Text("Vazgeç") } }
    ) { DatePicker(state = durum) }
}

/** Basit açılır seçim listesi */
@Composable
fun <T> SecimKutusu(
    etiket: String,
    secenekler: List<Pair<T, String>>,
    secili: T,
    sec: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    var acik by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { acik = true }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                Text(etiket, style = MaterialTheme.typography.labelSmall, color = Gri)
                Text(secenekler.firstOrNull { it.first == secili }?.second ?: "Seçiniz")
            }
        }
        DropdownMenu(expanded = acik, onDismissRequest = { acik = false }) {
            secenekler.forEach { (deger, ad) ->
                DropdownMenuItem(text = { Text(ad) }, onClick = { sec(deger); acik = false })
            }
        }
    }
}

@Composable
fun OnayDiyalog(baslik: String, metin: String, onayMetni: String = "Sil", kapat: () -> Unit, onayla: () -> Unit) {
    AlertDialog(
        onDismissRequest = kapat,
        title = { Text(baslik) },
        text = { Text(metin) },
        confirmButton = {
            TextButton(onClick = { onayla(); kapat() }) { Text(onayMetni, color = Kirmizi) }
        },
        dismissButton = { TextButton(onClick = kapat) { Text("Vazgeç") } }
    )
}
