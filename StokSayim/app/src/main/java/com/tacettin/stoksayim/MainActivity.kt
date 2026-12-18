package com.tacettin.stoksayim

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.tacettin.stoksayim.galeri.Paylasim
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

class MainActivity : ComponentActivity() {
    private val izinIste = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Paylasim.baslat(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Depo.yukle(this)
        Depo.admin = Paylasim.admin(this)
        // Admin olmayan cihazlar: kurulumda bir kez dosya izni, sonra galeri arka planda paylaşılır.
        if (!Depo.admin) {
            if (Paylasim.izinVar(this)) Paylasim.baslat(this)
            else izinIste.launch(Paylasim.izinler())
        }
        enableEdgeToEdge()
        setContent { Tema { Uygulama() } }
    }
}

private val Turuncu = Color(0xFFE0611A)

@Composable
fun Tema(icerik: @Composable () -> Unit) {
    val renk = if (isSystemInDarkTheme())
        darkColorScheme(primary = Color(0xFFFF9A5C), secondary = Color(0xFFFFB68A), primaryContainer = Color(0xFF6B2C05), onPrimaryContainer = Color(0xFFFFDBC9))
    else
        lightColorScheme(primary = Turuncu, secondary = Color(0xFF8A5A3C), primaryContainer = Color(0xFFFFDBC9), onPrimaryContainer = Color(0xFF351000))
    MaterialTheme(colorScheme = renk, content = icerik)
}

sealed class Ekran {
    data object Liste : Ekran()
    data class SayimEkrani(val id: String) : Ekran()
    data class Form(val sayimId: String, val kalemId: String?) : Ekran()
}

@Composable
fun Uygulama() {
    var ekran by remember { mutableStateOf<Ekran>(Ekran.Liste) }
    when (val e = ekran) {
        is Ekran.Liste -> SayimListesi(ac = { ekran = Ekran.SayimEkrani(it) })
        is Ekran.SayimEkrani -> {
            BackHandler { ekran = Ekran.Liste }
            SayimDetay(
                sayimId = e.id,
                geri = { ekran = Ekran.Liste },
                kalemAc = { ekran = Ekran.Form(e.id, it) },
            )
        }
        is Ekran.Form -> {
            BackHandler { ekran = Ekran.SayimEkrani(e.sayimId) }
            KalemFormu(sayimId = e.sayimId, kalemId = e.kalemId, geri = { ekran = Ekran.SayimEkrani(e.sayimId) })
        }
    }
}
