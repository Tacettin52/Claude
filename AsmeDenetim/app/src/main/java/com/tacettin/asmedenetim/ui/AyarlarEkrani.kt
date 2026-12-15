package com.tacettin.asmedenetim.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tacettin.asmedenetim.BuildConfig
import com.tacettin.asmedenetim.data.Kullanici
import com.tacettin.asmedenetim.data.Ozet

@Composable
fun AyarlarEkrani(vm: AnaVM, ozet: Ozet) {
    val ctx = LocalContext.current
    var sifreDiyalog by remember { mutableStateOf(false) }
    var ekipKoduDiyalog by remember { mutableStateOf(false) }
    var silinecek by remember { mutableStateOf<Kullanici?>(null) }
    var cikisOnay by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Kart("Hesabım") {
            Text(ozet.ben.ad, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("@${ozet.ben.kullaniciAdi} · " + if (ozet.ben.yonetici) "Yönetici" else "Üye", color = Gri)
            Spacer(Modifier.padding(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { sifreDiyalog = true }) {
                    Icon(Icons.Filled.Lock, null); Spacer(Modifier.width(6.dp)); Text("Şifre değiştir")
                }
                OutlinedButton(onClick = { cikisOnay = true }) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, null); Spacer(Modifier.width(6.dp)); Text("Çıkış")
                }
            }
        }

        Kart("Ekibi davet et") {
            Text("Ekip arkadaşlarınız APK'yı kurup bu bilgilerle kayıt olabilir.", fontSize = 13.sp, color = Gri)
            ozet.ayarlar.ekipKodu?.let {
                Spacer(Modifier.padding(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ekip kodu: ", color = Gri)
                    Text(it, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { ekipKoduDiyalog = true }) { Text("Değiştir") }
                }
            }
            Spacer(Modifier.padding(4.dp))
            Button(onClick = {
                val metin = buildString {
                    appendLine("ASME Denetim uygulamasına katıl.")
                    appendLine("APK: https://github.com/Tacettin52/Claude/releases")
                    if (BuildConfig.SUNUCU.isBlank()) appendLine("Sunucu adresi: ${vm.depo.url}")
                    ozet.ayarlar.ekipKodu?.let { appendLine("Ekip kodu: $it") }
                }
                ctx.startActivity(
                    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, metin), "Davet gönder")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }) { Icon(Icons.Filled.Share, null); Spacer(Modifier.width(6.dp)); Text("Davet bilgilerini paylaş") }
        }

        Kart("Bilgisayardan doküman ekle") {
            Text(
                "Bu adresi bilgisayarda tarayıcıda açın, aynı kullanıcı adı ve şifreyle giriş yapın. " +
                    "Dosyaları sürükleyip bırakarak istediğiniz sekmeye yükleyebilirsiniz.",
                fontSize = 13.sp, color = Gri
            )
            Spacer(Modifier.padding(4.dp))
            Text(vm.depo.url, fontSize = 12.sp, color = Lacivert)
            Spacer(Modifier.padding(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    ctx.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_SUBJECT, "ASME Denetim — bilgisayardan doküman yükleme")
                                .putExtra(Intent.EXTRA_TEXT, vm.depo.url), "Adresi gönder"
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }) { Icon(Icons.Filled.Share, null); Spacer(Modifier.width(6.dp)); Text("Adresi gönder") }
            }
        }

        Kart("Ekip (${ozet.kullanicilar.size} kişi)") {
            ozet.kullanicilar.sortedWith(compareBy({ !it.yonetici }, { it.ad })).forEachIndexed { i, k ->
                if (i > 0) HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(k.ad + if (k.id == ozet.ben.id) " (ben)" else "", fontWeight = FontWeight.SemiBold)
                        val acik = ozet.gorevler.count { it.atananId == k.id && it.durum != "tamam" }
                        Text("@${k.kullaniciAdi} · ${if (k.yonetici) "Yönetici" else "Üye"} · $acik açık görev", fontSize = 12.sp, color = Gri)
                    }
                    if (ozet.ben.yonetici && k.id != ozet.ben.id) {
                        TextButton(onClick = {
                            vm.islem("kullaniciRol", "id" to k.id, "rol" to if (k.yonetici) "uye" else "yonetici",
                                basari = if (k.yonetici) "${k.ad} artık üye" else "${k.ad} artık yönetici")
                        }) {
                            Icon(Icons.Filled.Star, null, tint = if (k.yonetici) Turuncu else Gri)
                            Spacer(Modifier.width(4.dp))
                            Text(if (k.yonetici) "Üye yap" else "Yönetici yap", fontSize = 12.sp)
                        }
                        IconButton(onClick = { silinecek = k }) { Icon(Icons.Filled.Delete, "Sil", tint = Gri) }
                    }
                }
            }
        }

        Kart("Bildirimler hakkında") {
            Text(
                "Herkese giden bildirimler: her sabah 08:00'den sonra denetime kalan gün, yeni dokümanlar ve tamamlanan görevler. " +
                    "Görev atandığında atanan kişiye ayrıca bildirim gider. Uygulama yaklaşık 15 dakikada bir kontrol eder; " +
                    "bildirim gelmiyorsa telefon ayarlarından bu uygulama için pil kısıtlamasını kapatın.",
                fontSize = 13.sp, color = Gri
            )
        }

        Text("Sürüm ${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = Gri, modifier = Modifier.align(Alignment.CenterHorizontally))
    }

    if (sifreDiyalog) {
        var eski by remember { mutableStateOf("") }
        var yeni by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { sifreDiyalog = false },
            title = { Text("Şifre değiştir") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(eski, { eski = it }, label = { Text("Mevcut şifre") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                    OutlinedTextField(yeni, { yeni = it }, label = { Text("Yeni şifre (en az 4)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = {
                TextButton(enabled = eski.isNotBlank() && yeni.length >= 4, onClick = {
                    vm.islem("sifreDegistir", "eski" to eski, "yeni" to yeni, basari = "Şifre değişti")
                    sifreDiyalog = false
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { sifreDiyalog = false }) { Text("Vazgeç") } }
        )
    }

    if (ekipKoduDiyalog) {
        var kod by remember { mutableStateOf(ozet.ayarlar.ekipKodu ?: "") }
        AlertDialog(
            onDismissRequest = { ekipKoduDiyalog = false },
            title = { Text("Ekip kodu") },
            text = {
                Column {
                    OutlinedTextField(kod, { kod = it.trim() }, singleLine = true, label = { Text("Yeni kod (en az 4)") })
                    Text("Sadece yeni kayıtlarda istenir; mevcut kullanıcılar etkilenmez.", fontSize = 12.sp, color = Gri)
                }
            },
            confirmButton = {
                TextButton(enabled = kod.length >= 4, onClick = {
                    vm.islem("ayarKaydet", "ekipKodu" to kod, basari = "Ekip kodu değişti")
                    ekipKoduDiyalog = false
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { ekipKoduDiyalog = false }) { Text("Vazgeç") } }
        )
    }

    silinecek?.let { k ->
        OnayDiyalog("${k.ad} silinsin mi?", "Hesabı kapanır; atanmış görevleri “Silinmiş kullanıcı” olarak kalır.", kapat = { silinecek = null }) {
            vm.islem("kullaniciSil", "id" to k.id, basari = "Kullanıcı silindi")
        }
    }

    if (cikisOnay) {
        AlertDialog(
            onDismissRequest = { cikisOnay = false },
            title = { Text("Çıkış yapılsın mı?") },
            text = { Text("Çıkış yaptığınızda bildirim almazsınız.") },
            confirmButton = {
                Button(onClick = { cikisOnay = false; vm.cikis() }, colors = ButtonDefaults.buttonColors(containerColor = Kirmizi)) { Text("Çıkış yap") }
            },
            dismissButton = { TextButton(onClick = { cikisOnay = false }) { Text("Vazgeç") } }
        )
    }
}
