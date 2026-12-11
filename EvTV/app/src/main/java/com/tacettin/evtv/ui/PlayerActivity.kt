package com.tacettin.evtv.ui

import android.annotation.SuppressLint
import androidx.annotation.OptIn
import android.graphics.Color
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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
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
    private var kanalIndex = 0
    private var yayinlar: List<Yayin> = emptyList()
    private var yayinIndex = 0

    private val handler = Handler(Looper.getMainLooper())
    private val bilgiGizle = Runnable { bilgi.visibility = View.GONE }
    /** Acilis cok uzun surerse sonraki adrese gec. */
    private val zamanAsimi = Runnable { sonrakiYayin("zaman aşımı") }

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

        val kok = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        playerView = PlayerView(this).apply {
            useController = true
            controllerShowTimeoutMs = 3000
            setShowNextButton(false); setShowPreviousButton(false)
            setShowFastForwardButton(false); setShowRewindButton(false)
            keepScreenOn = true
        }
        bilgi = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 22f
            setBackgroundColor(0xAA000000.toInt())
            setPadding(32, 16, 32, 16)
        }
        kok.addView(playerView, FrameLayout.LayoutParams(-1, -1))
        kok.addView(bilgi, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(40, 40, 0, 0) })
        setContentView(kok)

        // Telefonda yukari/asagi kaydirarak kanal degistir
        val jest = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                val dy = e2.y - (e1?.y ?: e2.y)
                if (abs(dy) > 150 && abs(vy) > abs(vx)) {
                    kanalDegistir(if (dy < 0) 1 else -1); return true
                }
                return false
            }
        })
        playerView.setOnTouchListener { v, e -> if (jest.onTouchEvent(e)) true else { if (e.action == MotionEvent.ACTION_UP) v.performClick(); false } }

        if (liste.isEmpty()) { Toast.makeText(this, "Kanal bulunamadı", Toast.LENGTH_LONG).show(); finish(); return }
        kanalAc()
    }

    private fun kanalAc() {
        val kanal = liste[kanalIndex]
        Depo.sonKanal = kanal.anahtar
        yayinlar = Depo.siraliYayinlar(kanal)
        yayinIndex = 0
        bilgiGoster("${kanalIndex + 1}. ${kanal.ad}")
        yayinAc()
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

    private fun kanalDegistir(yon: Int) {
        kanalIndex = (kanalIndex + yon + liste.size) % liste.size
        kanalAc()
    }

    private fun bilgiGoster(metin: String, kalici: Boolean = false) {
        bilgi.text = metin
        bilgi.visibility = View.VISIBLE
        handler.removeCallbacks(bilgiGizle)
        if (!kalici) handler.postDelayed(bilgiGizle, 3500)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val kontrolAcik = playerView.isControllerFullyVisible
        when (keyCode) {
            KeyEvent.KEYCODE_CHANNEL_UP -> { kanalDegistir(1); return true }
            KeyEvent.KEYCODE_CHANNEL_DOWN -> { kanalDegistir(-1); return true }
            KeyEvent.KEYCODE_DPAD_UP -> if (!kontrolAcik) { kanalDegistir(1); return true }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (!kontrolAcik) { kanalDegistir(-1); return true }
            KeyEvent.KEYCODE_MENU -> {
                val k = liste[kanalIndex]
                Depo.favoriDegistir(k.anahtar)
                bilgiGoster(if (k.anahtar in Depo.favoriler.value) "♥ Favorilere eklendi" else "Favorilerden çıkarıldı")
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (!kontrolAcik) {
                bilgiGoster("${kanalIndex + 1}. ${liste[kanalIndex].ad}")
                playerView.showController(); return true
            }
        }
        // Kumandadaki rakam tuslari: kanal numarasina git
        if (keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) { rakam(keyCode - KeyEvent.KEYCODE_0); return true }
        return super.onKeyDown(keyCode, event)
    }

    private var girilen = ""
    private val rakamUygula = Runnable {
        val n = girilen.toIntOrNull()
        girilen = ""
        if (n != null && n in 1..liste.size) { kanalIndex = n - 1; kanalAc() }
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
