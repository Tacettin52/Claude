package com.tacettin.evtv.ui

import android.annotation.SuppressLint
import android.graphics.Color as AColor
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.tacettin.evtv.data.Depo
import com.tacettin.evtv.data.Kanal
import com.tacettin.evtv.data.Yayin
import kotlin.math.abs

@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    companion object {
        const val ANAHTAR = "anahtar"
        const val LISTE = "liste"
    }

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var bilgi: TextView

    private var liste: List<Kanal> = emptyList()
    private var kanalIndex by mutableIntStateOf(0)
    private var oncekiIndex = -1
    private var yayinlar: List<Yayin> = emptyList()
    private var yayinIndex by mutableIntStateOf(0)
    private var panelAcik by mutableStateOf(false)

    private val handler = Handler(Looper.getMainLooper())
    private val bilgiGizle = Runnable { bilgi.visibility = View.GONE }
    /** Acilis cok uzun surerse sonraki adrese gec. */
    private val zamanAsimi = Runnable { sonrakiYayin("zaman aşımı") }
    /** Panel bir sure kullanilmazsa kendiliginden kapanir. */
    private val paneliKapat = Runnable { panelAcik = false }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        Depo.baslat(this)
        val tum = Depo.durum.value.onbellek.kanallar.associateBy { it.anahtar }
        val anahtarlar = intent.getStringArrayListExtra(LISTE).orEmpty()
        liste = anahtarlar.mapNotNull { tum[it] }.ifEmpty { tum.values.toList() }
        kanalIndex = liste.indexOfFirst { it.anahtar == intent.getStringExtra(ANAHTAR) }.coerceAtLeast(0)

        val kok = FrameLayout(this).apply { setBackgroundColor(AColor.BLACK) }
        playerView = PlayerView(this).apply {
            useController = false          // canli yayinda ileri/geri gereksiz; kendi panelimiz var
            isFocusable = false
            keepScreenOn = true
        }
        bilgi = TextView(this).apply {
            setTextColor(AColor.WHITE)
            textSize = 22f
            setBackgroundColor(0xAA000000.toInt())
            setPadding(32, 16, 32, 16)
        }
        val panel = ComposeView(this).apply {
            setContent {
                MaterialTheme(colorScheme = darkColorScheme(primary = Vurgu)) {
                    if (panelAcik) {
                        KanalPaneli(
                            liste = liste,
                            aktif = kanalIndex,
                            yayinBilgi = if (yayinlar.size > 1) "Yayın ${yayinIndex + 1}/${yayinlar.size}" else null,
                            oncekiVar = oncekiIndex in liste.indices && oncekiIndex != kanalIndex,
                            sec = { i -> panelAcik = false; kanalSec(i) },
                            favori = { i -> favori(i) },
                            onceki = { panelAcik = false; oncekiKanal() },
                            kapat = { panelAcik = false },
                            dokunuldu = { paneliErtele() },
                        )
                    }
                }
            }
        }
        kok.addView(playerView, FrameLayout.LayoutParams(-1, -1))
        kok.addView(bilgi, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, 40, 40, 0) })
        kok.addView(panel, FrameLayout.LayoutParams(-1, -1))
        setContentView(kok)

        // Telefonda: dokun -> kanal paneli, cift dokun -> favori, yukari/asagi kaydir -> kanal degistir
        val jest = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean { panelAc(); return true }
            override fun onDoubleTap(e: MotionEvent): Boolean { favori(kanalIndex); return true }
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                val dy = e2.y - (e1?.y ?: e2.y)
                if (abs(dy) > 150 && abs(vy) > abs(vx)) {
                    kanalDegistir(if (dy < 0) 1 else -1); return true
                }
                return false
            }
        })
        playerView.setOnTouchListener { v, e -> jest.onTouchEvent(e); if (e.action == MotionEvent.ACTION_UP) v.performClick(); true }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (panelAcik) panelAcik = false else finish()
            }
        })

        if (liste.isEmpty()) { Toast.makeText(this, "Kanal bulunamadı", Toast.LENGTH_LONG).show(); finish(); return }
        kanalAc()
    }

    // ---------- Kanal ve yayin ----------

    private fun kanalSec(i: Int) {
        if (i == kanalIndex) return
        oncekiIndex = kanalIndex
        kanalIndex = i
        kanalAc()
    }

    private fun kanalDegistir(yon: Int) = kanalSec((kanalIndex + yon + liste.size) % liste.size)

    private fun oncekiKanal() {
        if (oncekiIndex in liste.indices) kanalSec(oncekiIndex)
        else bilgiGoster("Önceki kanal yok")
    }

    private fun kanalAc() {
        val kanal = liste[kanalIndex]
        Depo.izlendi(kanal.anahtar)
        yayinlar = Depo.siraliYayinlar(kanal)
        yayinIndex = 0
        bilgiGoster(kanalBasligi())
        yayinAc()
    }

    private fun kanalBasligi(): String {
        val k = liste[kanalIndex]
        val kalp = if (Depo.favoriMi(k.anahtar)) "  ♥" else ""
        return "${kanalIndex + 1}  ${k.ad}$kalp"
    }

    private fun yayinAc() {
        handler.removeCallbacks(zamanAsimi)
        val y = yayinlar.getOrNull(yayinIndex) ?: run {
            bilgiGoster("${liste[kanalIndex].ad}: yayın açılamadı", kalici = true)
            return
        }
        player?.release()

        val ds = DefaultHttpDataSource.Factory()
            .setUserAgent(y.userAgent ?: Depo.VARSAYILAN_UA)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000).setReadTimeoutMs(15_000)
        y.referer?.let { ds.setDefaultRequestProperties(mapOf("Referer" to it)) }

        val item = MediaItem.Builder().setUri(y.url).apply {
            val u = y.url.lowercase()
            if (u.contains(".m3u8") || u.contains("/hls/") || u.contains("playlist")) setMimeType(MimeTypes.APPLICATION_M3U8)
        }.build()

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(ds))
            .build().also { p ->
                playerView.player = p
                p.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_READY) {
                            handler.removeCallbacks(zamanAsimi)
                            Depo.saglikBildir(y.url, true)
                        }
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                            p.seekToDefaultPosition(); p.prepare(); return
                        }
                        sonrakiYayin(error.errorCodeName)
                    }
                })
                p.setMediaItem(item)
                p.playWhenReady = true
                p.prepare()
            }
        handler.postDelayed(zamanAsimi, 20_000)
    }

    /** Bu adres calismadi: isaretle ve ayni kanalin yedek adresine gec. */
    private fun sonrakiYayin(neden: String) {
        val y = yayinlar.getOrNull(yayinIndex) ?: return
        Depo.saglikBildir(y.url, false)
        yayinIndex++
        if (yayinIndex < yayinlar.size) bilgiGoster("Yedek yayına geçiliyor (${yayinIndex + 1}/${yayinlar.size})…")
        else android.util.Log.w("EvTV", "Tum yayinlar basarisiz: $neden")
        yayinAc()
    }

    // ---------- Arayuz ----------

    private fun favori(i: Int) {
        val k = liste.getOrNull(i) ?: return
        favoriDegistirBildir(this, k.anahtar, k.ad)
        if (i == kanalIndex && !panelAcik) bilgiGoster(kanalBasligi())
        paneliErtele()
    }

    private fun panelAc() {
        panelAcik = true
        bilgi.visibility = View.GONE
        paneliErtele()
    }

    private fun paneliErtele() {
        handler.removeCallbacks(paneliKapat)
        if (panelAcik) handler.postDelayed(paneliKapat, 20_000)
    }

    private fun bilgiGoster(metin: String, kalici: Boolean = false) {
        bilgi.text = metin
        bilgi.visibility = View.VISIBLE
        handler.removeCallbacks(bilgiGizle)
        if (!kalici) handler.postDelayed(bilgiGizle, 3500)
    }

    // ---------- Kumanda ----------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (panelAcik && event.action == KeyEvent.ACTION_DOWN) paneliErtele()
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (panelAcik) return super.onKeyDown(keyCode, event)   // panel tuslari kendisi yonetir
        when {
            okTusu(keyCode) -> { event.startTracking(); return true }
            keyCode == KeyEvent.KEYCODE_CHANNEL_UP || keyCode == KeyEvent.KEYCODE_DPAD_UP -> { kanalDegistir(1); return true }
            keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN || keyCode == KeyEvent.KEYCODE_DPAD_DOWN -> { kanalDegistir(-1); return true }
            keyCode == KeyEvent.KEYCODE_DPAD_LEFT -> { panelAc(); return true }
            keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_INFO -> { bilgiGoster(kanalBasligi()); return true }
            keyCode == KeyEvent.KEYCODE_LAST_CHANNEL -> { oncekiKanal(); return true }
            keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_BOOKMARK -> { favori(kanalIndex); return true }
            keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> { rakam(keyCode - KeyEvent.KEYCODE_0); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    /** OK'a basili tutunca favori */
    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (!panelAcik && okTusu(keyCode)) { favori(kanalIndex); return true }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (!panelAcik && okTusu(keyCode)) {
            val uzunBasildi = (event.flags and KeyEvent.FLAG_CANCELED_LONG_PRESS) != 0
            if (event.isTracking && !uzunBasildi) panelAc()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private var girilen = ""
    private val rakamUygula = Runnable {
        val n = girilen.toIntOrNull()
        girilen = ""
        if (n != null && n in 1..liste.size) kanalSec(n - 1) else bilgiGoster("Kanal bulunamadı")
    }

    private fun rakam(r: Int) {
        girilen += r
        bilgiGoster("Kanal: $girilen")
        handler.removeCallbacks(rakamUygula)
        handler.postDelayed(rakamUygula, 1500)
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onStart() {
        super.onStart()
        player?.play()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        super.onDestroy()
    }
}

@Composable
private fun KanalPaneli(
    liste: List<Kanal>,
    aktif: Int,
    yayinBilgi: String?,
    oncekiVar: Boolean,
    sec: (Int) -> Unit,
    favori: (Int) -> Unit,
    onceki: () -> Unit,
    kapat: () -> Unit,
    dokunuldu: () -> Unit,
) {
    val favoriler by Depo.favoriler.collectAsStateWithLifecycle()
    val durum = rememberLazyListState(initialFirstVisibleItemIndex = (aktif - 3).coerceAtLeast(0))
    val aktifOdak = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { aktifOdak.requestFocus() } }

    Box(Modifier.fillMaxSize()) {
        // Panelin disina dokununca kapanir (odaklanamaz, kumandayi etkilemez)
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { kapat() } })
        Column(
            Modifier.fillMaxHeight().width(380.dp)
                .background(Color(0xEE0F1420))
                .padding(12.dp),
        ) {
            val k = liste[aktif]
            Text(
                "Şu an: ${aktif + 1}  ${k.ad}", color = Vurgu, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (yayinBilgi != null) Text(yayinBilgi, color = Color.Gray, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelDugmesi(if (k.anahtar in favoriler) "♥ Favoriden çıkar" else "♡ Favorilere ekle") { favori(aktif) }
                if (oncekiVar) PanelDugmesi("↩ Önceki") { onceki() }
                PanelDugmesi("✕") { kapat() }
            }
            Spacer(Modifier.height(6.dp))
            Text("OK: kanalı aç  •  Basılı tut: favori", color = Color.Gray, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
            LazyColumn(state = durum, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(liste, key = { _, c -> c.anahtar }) { i, c ->
                    PanelSatiri(
                        numara = i + 1, kanal = c, aktif = i == aktif, favori = c.anahtar in favoriler,
                        modifier = if (i == aktif) Modifier.focusRequester(aktifOdak) else Modifier,
                        tikla = { sec(i) }, uzunBas = { favori(i) }, odaklandi = dokunuldu,
                    )
                }
            }
        }
    }
}

@Composable
private fun PanelDugmesi(metin: String, tikla: () -> Unit) {
    var odak by remember { mutableStateOf(false) }
    Text(
        metin, color = if (odak) Color.Black else Color.White, fontSize = 13.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (odak) Vurgu else Color(0xFF26324A))
            .onFocusChanged { odak = it.isFocused }
            .kumandaTiklama(tikla = tikla, uzunBas = tikla)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun PanelSatiri(
    numara: Int, kanal: Kanal, aktif: Boolean, favori: Boolean, modifier: Modifier,
    tikla: () -> Unit, uzunBas: () -> Unit, odaklandi: () -> Unit,
) {
    var odak by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    odak -> Color(0xFF33405E)
                    aktif -> Color(0xFF1F2A40)
                    else -> Color.Transparent
                }
            )
            .border(2.dp, if (odak) Vurgu else Color.Transparent, RoundedCornerShape(8.dp))
            .onFocusChanged { odak = it.isFocused; if (it.isFocused) odaklandi() }
            .kumandaTiklama(tikla = tikla, uzunBas = uzunBas)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text("$numara", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.width(34.dp))
        Box(Modifier.size(width = 56.dp, height = 32.dp), contentAlignment = Alignment.Center) {
            if (kanal.logo != null) {
                AsyncImage(
                    model = kanal.logo, contentDescription = null, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            kanal.ad, color = if (aktif) Vurgu else Color.White, fontSize = 15.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (favori) Text("♥", color = Color(0xFFE53935), fontSize = 15.sp)
    }
}
