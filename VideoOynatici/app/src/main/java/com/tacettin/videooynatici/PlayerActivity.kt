package com.tacettin.videooynatici

import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import android.content.Intent
import android.view.LayoutInflater
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.positionChanged
import androidx.core.content.IntentCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

class PlayerActivity : ComponentActivity() {
    companion object {
        const val EXTRA_URIS = "uris"
        const val EXTRA_NAMES = "names"
        const val EXTRA_INDEX = "index"
    }

    lateinit var player: ExoPlayer
    lateinit var prefs: Prefs
    var pipMode by mutableStateOf(false)
    var userRotated = false
    var transformer: androidx.media3.transformer.Transformer? = null
    var exportFile: java.io.File? = null

    fun keepScreenOn(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    fun cancelExport() {
        transformer?.cancel()
        transformer = null
        exportFile?.delete()
        exportFile = null
        keepScreenOn(false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

        val uris = ArrayList<Uri>()
        val names = ArrayList<String>()
        var index = 0
        val list = intent.getStringArrayListExtra(EXTRA_URIS)
        if (!list.isNullOrEmpty()) {
            list.forEach { uris.add(Uri.parse(it)) }
            names.addAll(intent.getStringArrayListExtra(EXTRA_NAMES) ?: arrayListOf())
            index = intent.getIntExtra(EXTRA_INDEX, 0).coerceIn(0, uris.size - 1)
        } else {
            when (intent.action) {
                Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let { uris.add(it) }
                Intent.ACTION_SEND_MULTIPLE ->
                    IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let { uris.addAll(it) }
                else -> intent.data?.let { uris.add(it) }
            }
            if (uris.isEmpty()) {
                toast(this, "Video açılamadı"); finish(); return
            }
            uris.forEach { names.add(displayName(this, it)) }
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) {
            val a = window.attributes
            a.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = a
        }
        hideSystemBars()

        player = ExoPlayer.Builder(this).build()
        player.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        player.setHandleAudioBecomingNoisy(true)
        val items = uris.mapIndexed { i, u ->
            MediaItem.Builder()
                .setUri(u)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(names.getOrNull(i) ?: "Video").build())
                .build()
        }
        val resume = prefs.resume(uris[index].toString())
        player.setMediaItems(items, index, resume)
        player.setPlaybackSpeed(prefs.speed)
        player.prepare()
        player.playWhenReady = true
        if (resume > 0) toast(this, "Kaldığı yerden devam: " + formatTime(resume))

        addOnPictureInPictureModeChangedListener { info ->
            pipMode = info.isInPictureInPictureMode
            if (!info.isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                player.pause()
            }
        }

        setContent { AppTheme { PlayerScreen(this) } }
    }

    fun hideSystemBars() {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    fun currentUri(): Uri? = player.currentMediaItem?.localConfiguration?.uri

    private fun savePos() {
        val u = currentUri() ?: return
        prefs.saveResume(u.toString(), player.currentPosition, player.duration)
    }

    fun currentBrightness(): Float {
        val b = window.attributes.screenBrightness
        if (b >= 0f) return b
        return try {
            (Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f).coerceIn(0.01f, 1f)
        } catch (_: Exception) {
            0.5f
        }
    }

    fun setBrightness(v: Float) {
        val a = window.attributes
        a.screenBrightness = v.coerceIn(0.01f, 1f)
        window.attributes = a
    }

    fun enterPip() {
        if (Build.VERSION.SDK_INT < 26 || !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            toast(this, "Bu cihaz küçük pencere modunu desteklemiyor")
            return
        }
        val vs = player.videoSize
        var r = if (vs.width > 0 && vs.height > 0) Rational(vs.width, vs.height) else Rational(16, 9)
        val f = r.toFloat()
        if (f > 2.39f) r = Rational(239, 100) else if (f < 1f / 2.39f) r = Rational(100, 239)
        runCatching {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(r).build())
        }
    }

    fun openEditorHere() {
        val u = currentUri() ?: return
        player.pause()
        openEditor(this, u, player.mediaMetadata.title?.toString() ?: displayName(this, u), player.currentPosition)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (::player.isInitialized && player.isPlaying && transformer == null) enterPip()
    }

    override fun onStop() {
        super.onStop()
        if (::player.isInitialized) {
            savePos()
            if (!isInPictureInPictureMode) player.pause()
        }
    }

    override fun onDestroy() {
        cancelExport()
        if (::player.isInitialized) {
            savePos()
            player.release()
        }
        super.onDestroy()
    }
}

private val RESIZE_MODES = intArrayOf(
    AspectRatioFrameLayout.RESIZE_MODE_FIT,
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
    AspectRatioFrameLayout.RESIZE_MODE_FILL,
)
private val RESIZE_NAMES = arrayOf("Sığdır", "Ekranı doldur (kırp)", "Esnet")
private val SPEED_PRESETS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f)

@Composable
fun PlayerScreen(act: PlayerActivity) {
    val player = act.player
    val ctx = act as Context
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val conf = LocalConfiguration.current

    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var title by remember { mutableStateOf(player.mediaMetadata.title?.toString() ?: "") }
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }
    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var resize by remember { mutableIntStateOf(0) }
    var speedPanel by remember { mutableStateOf(false) }
    var boosting by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    var hintKey by remember { mutableIntStateOf(0) }
    var touch by remember { mutableIntStateOf(0) }
    var seeking by remember { mutableStateOf<Float?>(null) }
    var hasNext by remember { mutableStateOf(false) }
    var hasPrev by remember { mutableStateOf(false) }
    var orientationDone by remember { mutableStateOf(false) }

    // Yakınlaştırma
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var pinching by remember { mutableStateOf(false) }

    // Seçim (kes) durumu
    val scope = rememberCoroutineScope()
    val segments = remember { mutableStateListOf<Segment>() }
    var selStart by remember { mutableStateOf<Long?>(null) }
    var nextSegId by remember { mutableLongStateOf(1L) }
    var saveDialog by remember { mutableStateOf(false) }
    var outName by remember { mutableStateOf("") }
    var removeAudio by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf<ExportState>(ExportState.Idle) }

    fun showHint(t: String) {
        hint = t; hintKey++
    }

    fun applySpeed(s: Float) {
        val v = ((s * 20f).roundToInt() / 20f).coerceIn(0.25f, 4f)
        speed = v
        player.setPlaybackSpeed(v)
        act.prefs.speed = v
        touch++
    }

    fun seekBy(delta: Long) {
        val d = player.duration
        var t = player.currentPosition + delta
        if (t < 0) t = 0
        if (d != C.TIME_UNSET && d > 0 && t > d) t = d
        player.seekTo(t)
    }

    fun toggleSelection() {
        val now = player.currentPosition.coerceAtLeast(0L)
        val s = selStart
        if (s == null) {
            selStart = now
            showHint("●  Seçim başladı  ${formatTime(now)}")
        } else {
            val a = minOf(s, now)
            val b = maxOf(s, now)
            selStart = null
            if (b - a < 300) {
                showHint("Seçim iptal (çok kısa)")
            } else {
                segments.add(Segment(nextSegId++, a, b))
                showHint("■  Parça ${segments.size} eklendi\n${formatTime(a)} → ${formatTime(b)}")
            }
        }
        touch++
    }

    fun undoSelection() {
        if (selStart != null) {
            selStart = null; showHint("Seçim iptal edildi")
        } else if (segments.isNotEmpty()) {
            segments.removeAt(segments.size - 1); showHint("Son parça silindi")
        }
        touch++
    }

    fun startExport() {
        val src = act.currentUri() ?: return
        val segs = segments.toList()
        if (segs.isEmpty()) return
        player.pause()
        val out = java.io.File(ctx.cacheDir, "kesit_${System.currentTimeMillis()}.mp4")
        val finalName = outName.ifBlank { "video_kesit" }
        export = ExportState.Running(0)
        act.keepScreenOn(true)
        val t = SegmentExporter.start(
            ctx, src, segs, removeAudio, out,
            onCompleted = {
                act.transformer = null
                act.exportFile = null
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { VideoSaver.save(ctx, out, finalName) } }
                    out.delete()
                    act.keepScreenOn(false)
                    export = r.fold(
                        { segments.clear(); ExportState.Done(it, finalName) },
                        { ExportState.Failed("Galeriye kaydedilemedi: ${it.message}") },
                    )
                }
            },
            onError = { msg ->
                act.transformer = null
                act.exportFile = null
                act.keepScreenOn(false)
                export = ExportState.Failed(msg)
            },
        )
        act.transformer = t
        act.exportFile = out
        scope.launch {
            val h = androidx.media3.transformer.ProgressHolder()
            while (act.transformer === t) {
                if (t.getProgress(h) == androidx.media3.transformer.Transformer.PROGRESS_STATE_AVAILABLE) {
                    export = ExportState.Running(h.progress)
                }
                delay(250)
            }
        }
    }

    val mediaActions = rememberMediaActions()
    var confirmDelete by remember { mutableStateOf<Media?>(null) }

    fun currentMedia(): Media? {
        val u = act.currentUri() ?: return null
        val base = MediaRepo.fromUri(ctx, u, "video/*").copy(name = title.ifBlank { displayName(ctx, u) })
        val f = if (u.scheme == "file") u.path?.let { java.io.File(it) } else null
        return if (f != null && f.absolutePath.startsWith(java.io.File(ctx.filesDir, "gizli").absolutePath)) base.copy(hiddenFile = f) else base
    }

    fun removeFromPlaylist() {
        val i = player.currentMediaItemIndex
        if (player.mediaItemCount <= 1) act.finish() else player.removeMediaItem(i)
    }

    fun deleteCurrent() {
        val m = currentMedia() ?: return
        player.pause()
        if (m.isHidden || !mediaActions.trashSupported) confirmDelete = m
        else mediaActions.trash(listOf(m)) { removeFromPlaylist() }
        touch++
    }

    fun applyOrientation(vs: VideoSize) {
        if (orientationDone || act.userRotated || vs.width <= 0 || vs.height <= 0) return
        orientationDone = true
        act.requestedOrientation = if (vs.width >= vs.height)
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }

    LaunchedEffect(hintKey) {
        if (hint != null) {
            delay(900); hint = null
        }
    }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(p: Boolean) {
                isPlaying = p
            }

            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                title = item?.mediaMetadata?.title?.toString() ?: ""
                orientationDone = false
                segments.clear()
                selStart = null
                zoom = 1f; pan = Offset.Zero
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                applyOrientation(videoSize)
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                if (!boosting) speed = playbackParameters.speed
            }

            override fun onPlayerError(error: PlaybackException) {
                toast(ctx, "Oynatılamadı: " + error.errorCodeName)
            }
        }
        player.addListener(l)
        applyOrientation(player.videoSize)
        onDispose { player.removeListener(l) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            position = player.currentPosition
            val d = player.duration
            duration = if (d == C.TIME_UNSET || d < 0) 0L else d
            hasNext = player.hasNextMediaItem()
            hasPrev = player.hasPreviousMediaItem()
            delay(250)
        }
    }

    LaunchedEffect(controls, isPlaying, speedPanel, touch, seeking) {
        if (controls && isPlaying && !speedPanel && seeking == null) {
            delay(3500)
            controls = false
        }
    }

    BackHandler(enabled = speedPanel || locked) {
        if (speedPanel) speedPanel = false
        else {
            controls = true
            toast(ctx, "Ekran kilitli. Kilidi açmak için kilit simgesine dokunun.")
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { c ->
                // TextureView: iki parmakla yakınlaştırma için gerekli
                (LayoutInflater.from(c).inflate(R.layout.player_view, null) as PlayerView).apply {
                    this.player = player
                    keepScreenOn = true
                }
            },
            update = { it.resizeMode = RESIZE_MODES[resize] },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = pan.x
                    translationY = pan.y
                },
        )

        if (!act.pipMode) {
            // ---- Dokunma hareketleri ----
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(locked) {
                        detectTapGestures(
                            onTap = { controls = !controls; touch++ },
                            onLongPress = {
                                if (!locked && !pinching && player.isPlaying) {
                                    boosting = true
                                    player.setPlaybackSpeed(if (speed < 2f) 2f else 4f)
                                }
                            },
                            onPress = {
                                tryAwaitRelease()
                                if (boosting) {
                                    boosting = false
                                    player.setPlaybackSpeed(speed)
                                }
                            },
                        )
                    }
                    .pointerInput(locked) {
                        if (locked) return@pointerInput
                        var mode = 0
                        var acc = Offset.Zero
                        var startX = 0f
                        var startPos = 0L
                        var startBright = 0.5f
                        var startVol = 0
                        var target = 0L
                        var wasPlaying = false
                        var lastSeekAt = 0L
                        val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        fun endScrub() {
                            if (mode == 1) {
                                // Bırakınca tam kareye git, oynuyorsa devam et
                                player.setSeekParameters(SeekParameters.EXACT)
                                player.seekTo(target)
                                if (wasPlaying) player.play()
                            }
                            mode = 0
                        }
                        detectDragGestures(
                            onDragStart = { o ->
                                mode = 0; acc = Offset.Zero; startX = o.x
                                startPos = player.currentPosition; target = startPos
                                startBright = act.currentBrightness()
                                startVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                            },
                            onDragEnd = { endScrub() },
                            onDragCancel = { endScrub() },
                            onDrag = drag@{ change, d ->
                                change.consume()
                                if (zoom > 1.01f) {
                                    // Yakınlaştırılmışken tek parmak görüntüyü gezdirir
                                    val mx = (zoom - 1f) * size.width / 2f
                                    val my = (zoom - 1f) * size.height / 2f
                                    pan = Offset((pan.x + d.x).coerceIn(-mx, mx), (pan.y + d.y).coerceIn(-my, my))
                                    return@drag
                                }
                                acc += d
                                if (mode == 0) {
                                    mode = if (abs(acc.x) > abs(acc.y)) 1 else if (startX < size.width / 2f) 2 else 3
                                    if (mode == 1) {
                                        // Kaydırma başladı: videoyu durdurup parmağı takip ettir
                                        wasPlaying = player.isPlaying
                                        player.pause()
                                        player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                                        lastSeekAt = 0L
                                    }
                                }
                                when (mode) {
                                    1 -> {
                                        val dur = player.duration
                                        val delta = (acc.x / size.width * 120_000f).toLong()
                                        val max = if (dur != C.TIME_UNSET && dur > 0) dur else Long.MAX_VALUE
                                        target = (startPos + delta).coerceIn(0L, max)
                                        // Görüntü parmakla birlikte kaysın (saniyede ~16 kare güncelle)
                                        val nowMs = android.os.SystemClock.uptimeMillis()
                                        if (nowMs - lastSeekAt > 60) {
                                            lastSeekAt = nowMs
                                            player.seekTo(target)
                                        }
                                        val sign = if (delta >= 0) "+" else "−"
                                        showHint("$sign${abs(delta) / 1000} sn\n${formatTime(target)}")
                                    }
                                    2 -> {
                                        val v = (startBright - acc.y / (size.height * 0.8f)).coerceIn(0.01f, 1f)
                                        act.setBrightness(v)
                                        showHint("☀  Parlaklık %${(v * 100).roundToInt()}")
                                    }
                                    3 -> {
                                        val v = (startVol - acc.y / (size.height * 0.8f) * maxVol).roundToInt().coerceIn(0, maxVol)
                                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
                                        showHint("🔊  Ses $v / $maxVol")
                                    }
                                }
                            },
                        )
                    }
                    .pointerInput(locked) {
                        if (locked) return@pointerInput
                        // İki parmakla yakınlaştırma / uzaklaştırma
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.count { it.pressed } >= 2) {
                                    pinching = true
                                    val z = (zoom * event.calculateZoom()).coerceIn(1f, 5f)
                                    val mx = (z - 1f) * size.width / 2f
                                    val my = (z - 1f) * size.height / 2f
                                    val p = pan + event.calculatePan()
                                    zoom = z
                                    pan = if (z <= 1.01f) Offset.Zero else Offset(p.x.coerceIn(-mx, mx), p.y.coerceIn(-my, my))
                                    showHint("🔍  ${fmtSpeed((z * 10f).roundToInt() / 10f)}x")
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                            if (pinching && zoom <= 1.05f) {
                                zoom = 1f; pan = Offset.Zero
                            }
                            pinching = false
                        }
                    }
            )

            if (zoom > 1.01f && controls) {
                Text(
                    "🔍 ${fmtSpeed((zoom * 10f).roundToInt() / 10f)}x  ·  Sıfırla",
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(top = 64.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x99000000))
                        .clickable { zoom = 1f; pan = Offset.Zero; touch++ }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    color = Color.White,
                    fontSize = 13.sp,
                )
            }

            hint?.let {
                Text(
                    it,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(Color(0x99000000), RoundedCornerShape(14.dp))
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }

            if (boosting) {
                Text(
                    "${fmtSpeed(if (speed < 2f) 2f else 4f)}x  ▶▶",
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(top = 20.dp)
                        .background(Color(0x99000000), RoundedCornerShape(50))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (!controls && !locked && !boosting && abs(speed - 1f) > 0.01f) {
                Text(
                    "${fmtSpeed(speed)}x",
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(12.dp)
                        .background(Color(0x66000000), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                )
            }

            if (locked) {
                AnimatedVisibility(
                    visible = controls,
                    enter = fadeIn(), exit = fadeOut(),
                    modifier = Modifier.align(Alignment.CenterStart),
                ) {
                    Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(20.dp)) {
                        RoundIcon(Icons.Filled.Lock, "Kilidi aç", size = 56.dp) {
                            locked = false; touch++
                        }
                    }
                }
            } else {
                AnimatedVisibility(
                    visible = controls,
                    enter = fadeIn(), exit = fadeOut(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        // ---- Üst çubuk ----
                        Row(
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { act.finish() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", tint = Color.White)
                            }
                            Text(
                                title,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 16.sp,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { act.enterPip() }) {
                                Icon(Icons.Filled.PictureInPictureAlt, "Küçük pencere", tint = Color.White)
                            }
Spacer(Modifier.width(6.dp))
                        }

                        // ---- Orta düğmeler ----
                        Row(
                            Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RoundIcon(Icons.Filled.SkipPrevious, "Önceki", enabled = hasPrev) { player.seekToPreviousMediaItem(); touch++ }
                            RoundIcon(Icons.Filled.Replay10, "10 sn geri") { seekBy(-10_000); touch++ }
                            RoundIcon(
                                if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                "Oynat/Duraklat", size = 72.dp, iconSize = 44.dp,
                            ) {
                                if (player.isPlaying) player.pause() else {
                                    if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                                    player.play()
                                }
                                touch++
                            }
                            RoundIcon(Icons.Filled.Forward10, "10 sn ileri") { seekBy(10_000); touch++ }
                            RoundIcon(Icons.Filled.SkipNext, "Sonraki", enabled = hasNext) { player.seekToNextMediaItem(); touch++ }
                        }

                        // ---- Alt çubuk ----
                        Column(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val shownPos = seeking?.toLong() ?: position
                                Text(formatTime(shownPos), color = Color.White, fontSize = 13.sp)
                                Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Canvas(Modifier.matchParentSize().padding(horizontal = 4.dp)) {
                                    val dur = duration.coerceAtLeast(1L).toFloat()
                                    val y = size.height - 3.dp.toPx()
                                    val hh = 5.dp.toPx()
                                    segments.forEachIndexed { i, sg ->
                                        val x1 = sg.startMs / dur * size.width
                                        val x2 = sg.endMs / dur * size.width
                                        drawRect(segColor(i), Offset(x1, y - hh), Size((x2 - x1).coerceAtLeast(3f), hh))
                                    }
                                    selStart?.let { st ->
                                        val a = minOf(st, position) / dur * size.width
                                        val b = maxOf(st, position) / dur * size.width
                                        drawRect(Color(0xFFE53935), Offset(a, y - hh), Size((b - a).coerceAtLeast(3f), hh))
                                    }
                                }
                                Slider(
                                    value = (seeking ?: position.toFloat()).coerceIn(0f, duration.coerceAtLeast(1L).toFloat()),
                                    onValueChange = {
                                        seeking = it; touch++
                                        player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                                        player.seekTo(it.toLong())
                                    },
                                    onValueChangeFinished = {
                                        player.setSeekParameters(SeekParameters.EXACT)
                                        seeking?.let { player.seekTo(it.toLong()) }
                                        seeking = null
                                    },
                                    valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
                                    colors = SliderDefaults.colors(
                                        thumbColor = Mavi,
                                        activeTrackColor = Mavi,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                }
                                Text(formatTime(duration), color = Color.White, fontSize = 13.sp)
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row {
                                    IconButton(onClick = { locked = true; controls = true; touch++ }) {
                                        Icon(Icons.Filled.LockOpen, "Ekranı kilitle", tint = Color.White)
                                    }
                                    IconButton(onClick = {
                                        resize = (resize + 1) % RESIZE_MODES.size
                                        showHint(RESIZE_NAMES[resize]); touch++
                                    }) {
                                        Icon(Icons.Filled.AspectRatio, "Görüntü oranı", tint = Color.White)
                                    }
                                }
                                // Hız: her zaman görünür, tek dokunuşla
                                Row(
                                    Modifier.background(Color(0x66000000), RoundedCornerShape(50)).padding(horizontal = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconButton(onClick = { applySpeed(speed - 0.25f) }, modifier = Modifier.size(42.dp)) {
                                        Icon(Icons.Filled.Remove, "Yavaşlat", tint = Color.White)
                                    }
                                    Row(
                                        Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable { speedPanel = true }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Filled.Speed, null, tint = Mavi, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("${fmtSpeed(speed)}x", color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                    IconButton(onClick = { applySpeed(speed + 0.25f) }, modifier = Modifier.size(42.dp)) {
                                        Icon(Icons.Filled.Add, "Hızlandır", tint = Color.White)
                                    }
                                }
                                Row {
                                IconButton(onClick = { deleteCurrent() }) {
                                    Icon(Icons.Filled.Delete, "Sil", tint = Color.White)
                                }
                                IconButton(onClick = {
                                    act.userRotated = true
                                    act.requestedOrientation =
                                        if (conf.orientation == Configuration.ORIENTATION_LANDSCAPE)
                                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                        else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    touch++
                                }) {
                                    Icon(Icons.Filled.ScreenRotation, "Döndür", tint = Color.White)
                                }
                                }
                            }
                        }
                    }
                }
            }

            if (!locked) {
                val active = selStart != null
                val portrait = conf.orientation != Configuration.ORIENTATION_LANDSCAPE
                Column(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .offset(y = if (portrait) 170.dp else 0.dp)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(end = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Başlat / Durdur
                    Box(
                        Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(if (active) Color(0xE6E53935) else Color(0x88000000))
                            .border(2.dp, if (active) Color.White else Mavi, CircleShape)
                            .clickable { toggleSelection() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                if (active) Icons.Filled.Stop else Icons.Filled.ContentCut, null,
                                tint = Color.White, modifier = Modifier.size(24.dp),
                            )
                            Text(
                                if (active) secText((position - (selStart ?: 0L)).coerceAtLeast(0L)) + " sn" else "Başlat",
                                color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    if (active || segments.isNotEmpty()) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(0x88000000))
                                .clickable { undoSelection() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, "Geri al", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                    if (segments.isNotEmpty() && !active) {
                        Box(
                            Modifier
                                .size(66.dp)
                                .clip(CircleShape)
                                .background(Color(0xE62E7D32))
                                .clickable {
                                    player.pause()
                                    if (outName.isBlank()) outName = title.substringBeforeLast('.') + "_kesit"
                                    saveDialog = true
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.Save, null, tint = Color.White, modifier = Modifier.size(22.dp))
                                Text("Kaydet (${segments.size})", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (saveDialog) {
                val total = segments.sumOf { it.len }
                AlertDialog(
                    onDismissRequest = { saveDialog = false },
                    title = { Text("Seçimleri kaydet") },
                    text = {
                        Column {
                            Text("${segments.size} parça (toplam ${secText(total)} sn) sırayla tek videoda birleştirilecek.")
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = outName,
                                onValueChange = { outName = it },
                                label = { Text("Yeni video adı") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                Modifier.fillMaxWidth().clickable { removeAudio = !removeAudio },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = removeAudio, onCheckedChange = { removeAudio = it })
                                Text("Sesi kaldır")
                            }
                            TextButton(onClick = { segments.clear(); saveDialog = false }) {
                                Text("Tüm seçimleri sil", color = Color(0xFFEF5350))
                            }
                        }
                    },
                    confirmButton = {
                        Button(onClick = { saveDialog = false; startExport() }) { Text("Kaydet") }
                    },
                    dismissButton = { TextButton(onClick = { saveDialog = false }) { Text("Vazgeç") } },
                )
            }

            confirmDelete?.let { m ->
                ConfirmDialog(
                    "Videoyu sil", "\"${m.name}\" kalıcı olarak silinecek.", "Sil",
                    onConfirm = { mediaActions.deleteForever(listOf(m)) { removeFromPlaylist() } },
                    onDismiss = { confirmDelete = null },
                )
            }

            ExportDialogs(
                state = export,
                partCount = segments.size,
                onCancel = { act.cancelExport(); export = ExportState.Idle },
                onDismiss = { export = ExportState.Idle },
                onPlay = { export = ExportState.Idle; openPlayer(ctx, listOf(it.uri), listOf(it.name), 0) },
                onShare = { shareVideo(ctx, it.uri) },
            )

            if (speedPanel) {
                SpeedPanel(speed = speed, onSpeed = { applySpeed(it) }, onClose = { speedPanel = false })
            }
        }
    }
}

@Composable
private fun RoundIcon(
    icon: ImageVector,
    desc: String,
    size: Dp = 52.dp,
    iconSize: Dp = 30.dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(size).background(Color(0x55000000), CircleShape),
    ) {
        Icon(
            icon, desc,
            tint = if (enabled) Color.White else Color.White.copy(alpha = 0.3f),
            modifier = Modifier.size(iconSize),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeedPanel(speed: Float, onSpeed: (Float) -> Unit, onClose: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x66000000))
            .pointerInput(Unit) { detectTapGestures { onClose() } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(12.dp)
                .pointerInput(Unit) { detectTapGestures { } },
            shape = RoundedCornerShape(20.dp),
            color = Color(0xF0202124),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Speed, null, tint = Mavi)
                    Spacer(Modifier.width(8.dp))
                    Text("Oynatma hızı", color = Color.White, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    Text("${fmtSpeed(speed)}x", color = Mavi, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(onClick = { onSpeed(speed - 0.05f) }) { Icon(Icons.Filled.Remove, "Azalt") }
                    Slider(
                        value = speed,
                        onValueChange = onSpeed,
                        valueRange = 0.25f..4f,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    FilledTonalIconButton(onClick = { onSpeed(speed + 0.05f) }) { Icon(Icons.Filled.Add, "Arttır") }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SPEED_PRESETS.forEach { s ->
                        FilterChip(
                            selected = abs(speed - s) < 0.01f,
                            onClick = { onSpeed(s) },
                            label = { Text("${fmtSpeed(s)}x") },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "İpucu: Ekrana basılı tuttuğunuz sürece video 2x hızda oynar. Seçtiğiniz hız sonraki videolarda da korunur; ses perdesi bozulmaz.",
                    color = Color.Gray,
                    fontSize = 12.sp,
                )
            }
        }
    }
}
