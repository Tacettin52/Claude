package com.tacettin.evtv.ui

import android.content.Context
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.tacettin.evtv.data.Depo

val Arka = Color(0xFF0F1420)
val Kart = Color(0xFF1B2333)
val Vurgu = Color(0xFFFFC107)

private val OK_TUSLARI = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA)

/**
 * Kumanda ve dokunmatik icin ortak tiklama:
 *  - OK'a kisa bas  -> tikla
 *  - OK'a basili tut -> uzunBas (Menu tusu olmayan kumandalar icin)
 *  - Menu / Bilgi tusu varsa o da uzunBas yapar
 *  - Dokunmatikte uzun dokunma -> uzunBas
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.kumandaTiklama(tikla: () -> Unit, uzunBas: () -> Unit): Modifier = composed {
    var basildi by remember { mutableStateOf(false) }
    var uzunYapildi by remember { mutableStateOf(false) }
    this
        .onPreviewKeyEvent { e ->
            val k = e.key
            when {
                k == Key.Menu || k == Key.Info || k == Key.Bookmark -> {
                    if (e.type == KeyEventType.KeyUp) uzunBas()
                    true
                }
                k in OK_TUSLARI && e.type == KeyEventType.KeyDown -> {
                    val tekrar = e.nativeKeyEvent.repeatCount
                    if (tekrar == 0) { basildi = true; uzunYapildi = false }
                    else if (!uzunYapildi && (tekrar >= 1 || e.nativeKeyEvent.isLongPress)) {
                        uzunYapildi = true; uzunBas()
                    }
                    true
                }
                k in OK_TUSLARI && e.type == KeyEventType.KeyUp -> {
                    if (basildi && !uzunYapildi) tikla()
                    basildi = false; uzunYapildi = false
                    true
                }
                else -> false
            }
        }
        .combinedClickable(onClick = tikla, onLongClick = uzunBas)
}

fun favoriDegistirBildir(context: Context, anahtar: String, ad: String) {
    Depo.favoriDegistir(anahtar)
    val mesaj = if (Depo.favoriMi(anahtar)) "♥ $ad favorilere eklendi" else "$ad favorilerden çıkarıldı"
    Toast.makeText(context, mesaj, Toast.LENGTH_SHORT).show()
}

/** Activity tarafinda (Compose disi) OK uzun basma tespiti icin yardimci */
fun okTusu(keyCode: Int) = keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER ||
    keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A
