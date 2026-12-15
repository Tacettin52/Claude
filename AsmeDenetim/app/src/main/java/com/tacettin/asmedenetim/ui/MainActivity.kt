package com.tacettin.asmedenetim.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.tacettin.asmedenetim.work.KontrolWorker
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val vm: AnaVM by viewModels()
    private val acilisSekmesi = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        acilisSekmesi.value = intent?.getStringExtra("sekme")
        setContent { AsmeTema { Kok(vm, acilisSekmesi.value) { acilisSekmesi.value = null } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        acilisSekmesi.value = intent.getStringExtra("sekme")
    }

    override fun onStop() {
        super.onStop()
        if (vm.oturumAcik) KontrolWorker.simdiKontrol(this)
    }
}

@Composable
private fun Kok(vm: AnaVM, acilisSekmesi: String?, acilisKullanildi: () -> Unit) {
    val snack = androidx.compose.runtime.remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.mesajlar.collect { snack.showSnackbar(it) } }

    Box(Modifier.fillMaxSize()) {
        if (vm.oturumAcik && vm.ozet != null) {
            AnaIskelet(vm, snack, acilisSekmesi, acilisKullanildi)
        } else if (vm.oturumAcik) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("Veriler alınıyor…")
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { vm.yenile() }) { Text("Tekrar dene") }
                    TextButton(onClick = { vm.cikis() }) { Text("Çıkış yap") }
                }
            }
            Box(Modifier.align(Alignment.BottomCenter)) { SnackbarHost(snack) }
        } else {
            GirisEkrani(vm)
            Box(Modifier.align(Alignment.BottomCenter).imePadding()) { SnackbarHost(snack) }
        }

        vm.mesgul?.let { metin ->
            Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
                Card {
                    Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(28.dp))
                        Spacer(Modifier.width(16.dp))
                        Text(metin)
                    }
                }
            }
        }
    }
}

internal enum class Bolum(val baslik: String) { SAYAC("Geri Sayım"), DOKUMAN("Dokümanlar"), GOREV("Görevler"), BILDIRIM("Bildirimler") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnaIskelet(vm: AnaVM, snack: SnackbarHostState, acilisSekmesi: String?, acilisKullanildi: () -> Unit) {
    val ozet = vm.ozet ?: return
    var bolum by rememberSaveable { mutableStateOf(Bolum.SAYAC) }
    var ayarlar by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(acilisSekmesi) {
        if (acilisSekmesi == "bildirimler") { bolum = Bolum.BILDIRIM; ayarlar = false; vm.yenile(sessiz = true) }
        if (acilisSekmesi != null) acilisKullanildi()
    }

    // Android 13+ bildirim izni
    val izin = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) izin.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // Uygulama açıkken dakikada bir sessizce tazele
    LifecycleResumeEffect(Unit) {
        vm.yenile(sessiz = true)
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            vm.yenile(sessiz = true)
        }
    }

    BackHandler(enabled = ayarlar || bolum != Bolum.SAYAC) {
        if (ayarlar) ayarlar = false else bolum = Bolum.SAYAC
    }

    val benimAcik = ozet.gorevler.count { it.atananId == ozet.ben.id && it.durum != "tamam" }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(if (ayarlar) "Ayarlar" else bolum.baslik, fontWeight = FontWeight.Bold)
                            Text(ozet.ben.ad + if (ozet.ben.yonetici) " · Yönetici" else "", fontSize = 12.sp, color = Color.White.copy(alpha = .75f))
                        }
                    },
                    actions = {
                        IconButton(onClick = { vm.yenile() }) { Icon(Icons.Filled.Refresh, "Yenile") }
                        IconButton(onClick = { ayarlar = !ayarlar }) { Icon(Icons.Filled.Settings, "Ayarlar") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Lacivert, titleContentColor = Color.White, actionIconContentColor = Color.White
                    )
                )
                if (vm.yukleniyor) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = Turuncu)
            }
        },
        bottomBar = {
            NavigationBar {
                Bolum.entries.forEach { b ->
                    NavigationBarItem(
                        selected = !ayarlar && bolum == b,
                        onClick = { bolum = b; ayarlar = false },
                        label = { Text(b.baslik, fontSize = 11.sp) },
                        icon = {
                            when (b) {
                                Bolum.SAYAC -> Icon(Icons.Filled.Home, null)
                                Bolum.DOKUMAN -> Icon(Icons.AutoMirrored.Filled.List, null)
                                Bolum.GOREV -> BadgedBox(badge = { if (benimAcik > 0) Badge { Text("$benimAcik") } }) {
                                    Icon(Icons.Filled.CheckCircle, null)
                                }
                                Bolum.BILDIRIM -> Icon(Icons.Filled.Notifications, null)
                            }
                        }
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snack) },
        containerColor = MaterialTheme.colorScheme.background
    ) { ic ->
        Box(Modifier.padding(ic).fillMaxSize()) {
            if (ayarlar) AyarlarEkrani(vm, ozet)
            else when (bolum) {
                Bolum.SAYAC -> SayacEkrani(vm, ozet) { bolum = it }
                Bolum.DOKUMAN -> DokumanEkrani(vm, ozet)
                Bolum.GOREV -> GorevEkrani(vm, ozet)
                Bolum.BILDIRIM -> BildirimEkrani(vm, ozet)
            }
        }
    }
}

@Composable
private fun GirisEkrani(vm: AnaVM) {
    var kayit by rememberSaveable { mutableStateOf(false) }
    var url by rememberSaveable { mutableStateOf(vm.depo.url) }
    var ad by rememberSaveable { mutableStateOf("") }
    var kullanici by rememberSaveable { mutableStateOf(vm.depo.kullaniciAdi) }
    var sifre by rememberSaveable { mutableStateOf("") }
    var ekipKodu by rememberSaveable { mutableStateOf("") }
    var sunucuGoster by rememberSaveable { mutableStateOf(vm.depo.url.isBlank()) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Lacivert)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(Modifier.height(32.dp))
        Box(
            Modifier.size(84.dp).background(Turuncu, RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center
        ) { Text("✓", fontSize = 44.sp, color = Lacivert, fontWeight = FontWeight.Black) }
        Spacer(Modifier.height(16.dp))
        Text("ASME Denetim", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Hazırlık takip uygulaması", color = Color.White.copy(alpha = .7f))
        Spacer(Modifier.height(24.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Text(if (kayit) "Yeni hesap oluştur" else "Giriş yap", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                if (kayit) {
                    OutlinedTextField(ad, { ad = it }, label = { Text("Ad Soyad") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    kullanici, { kullanici = it.trim() }, label = { Text("Kullanıcı adı") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    sifre, { sifre = it }, label = { Text("Şifre") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                if (kayit) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        ekipKodu, { ekipKodu = it.trim() }, label = { Text("Ekip kodu") }, singleLine = true,
                        supportingText = { Text("Yöneticiden alın. İlk kayıt olan kişi için gerekmez.") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (sunucuGoster) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        url, { url = it.trim() }, label = { Text("Sunucu adresi") },
                        placeholder = { Text("https://script.google.com/macros/s/…/exec") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { vm.giris(url, kullanici, sifre, kayit, ad, ekipKodu) },
                    enabled = kullanici.isNotBlank() && sifre.isNotBlank() && url.isNotBlank() && (!kayit || ad.isNotBlank()),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text(if (kayit) "Kayıt ol" else "Giriş yap") }
                TextButton(onClick = { kayit = !kayit }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (kayit) "Hesabım var, giriş yap" else "Hesabım yok, kayıt ol")
                }
                if (!sunucuGoster) {
                    TextButton(onClick = { sunucuGoster = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Sunucu adresini değiştir", fontSize = 12.sp, color = Gri)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Bilgileriniz ekibin ortak Google sunucusunda saklanır.",
            color = Color.White.copy(alpha = .6f), fontSize = 12.sp, textAlign = TextAlign.Center
        )
    }
}
