package com.tacettin.videooynatici

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt

class EditorActivity : ComponentActivity() {
    companion object {
        const val EXTRA_NAME = "name"
        const val EXTRA_POS = "pos"
    }

    lateinit var player: ExoPlayer
    var transformer: Transformer? = null
    var exportFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data
        if (uri == null) {
            finish(); return
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        player = ExoPlayer.Builder(this).build()
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.seekTo(intent.getLongExtra(EXTRA_POS, 0L))
        val name = intent.getStringExtra(EXTRA_NAME) ?: displayName(this, uri)
        setContent { AppTheme { EditorScreen(this, uri, name) } }
    }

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

    override fun onStop() {
        super.onStop()
        if (::player.isInitialized) player.pause()
    }

    override fun onDestroy() {
        cancelExport()
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }
}

data class Segment(val id: Long, val startMs: Long, val endMs: Long) {
    val len: Long get() = endMs - startMs
}

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val progress: Int) : ExportState
    data class Done(val uri: Uri, val name: String) : ExportState
    data class Failed(val msg: String) : ExportState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(act: EditorActivity, uri: Uri, name: String) {
    val ctx = LocalContext.current
    val player = act.player
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    val segments = remember { mutableStateListOf<Segment>() }
    var nextId by remember { mutableLongStateOf(1L) }
    var pendingStart by remember { mutableStateOf<Long?>(null) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var isPlaying by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    var quick by rememberSaveable { mutableStateOf("") }
    var removeAudio by rememberSaveable { mutableStateOf(false) }
    var outName by rememberSaveable { mutableStateOf(name.substringBeforeLast('.') + "_kesit") }
    var editing by remember { mutableStateOf<Segment?>(null) }
    var export by remember { mutableStateOf<ExportState>(ExportState.Idle) }
    var previewJob by remember { mutableStateOf<Job?>(null) }
    val thumbs = remember { mutableStateListOf<ImageBitmap>() }

    LaunchedEffect(Unit) {
        while (true) {
            position = player.currentPosition
            val d = player.duration
            if (d != C.TIME_UNSET && d > 0) duration = d
            isPlaying = player.isPlaying
            delay(80)
        }
    }

    // Zaman çizelgesi için küçük resimler
    LaunchedEffect(uri) {
        withContext(Dispatchers.IO) {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(ctx, uri)
                val d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                if (d > 0) {
                    val n = 12
                    for (i in 0 until n) {
                        val t = d * 1000L * (2 * i + 1) / (2 * n)
                        val bmp: Bitmap? = if (Build.VERSION.SDK_INT >= 27)
                            mmr.getScaledFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 192, 192)
                        else mmr.getFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        if (bmp != null) {
                            val img = bmp.asImageBitmap()
                            withContext(Dispatchers.Main) { thumbs.add(img) }
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                runCatching { mmr.release() }
            }
        }
    }

    fun clampToDur(ms: Long): Long = if (duration > 0) ms.coerceIn(0L, duration) else ms.coerceAtLeast(0L)

    fun stopPreview() {
        previewJob?.cancel(); previewJob = null
    }

    fun seek(ms: Long) {
        stopPreview()
        player.setSeekParameters(SeekParameters.EXACT)
        player.seekTo(clampToDur(ms))
    }

    fun now(): Long = clampToDur(player.currentPosition)

    fun togglePlay() {
        stopPreview()
        if (player.isPlaying) player.pause() else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
    }

    fun preview(list: List<Segment>) {
        stopPreview()
        if (list.isEmpty()) return
        previewJob = scope.launch {
            for (s in list) {
                player.setSeekParameters(SeekParameters.EXACT)
                player.seekTo(s.startMs)
                player.play()
                while (isActive) {
                    delay(30)
                    if (player.currentPosition >= s.endMs || player.playbackState == Player.STATE_ENDED) break
                }
            }
            player.pause()
            previewJob = null
        }
    }

    fun addSegment(a: Long, b: Long): Boolean {
        val s = clampToDur(minOf(a, b))
        val e = clampToDur(maxOf(a, b))
        if (e - s < 200) return false
        segments.add(Segment(nextId++, s, e))
        return true
    }

    fun markStart() {
        pendingStart = now()
    }

    fun markEnd() {
        val s = pendingStart ?: return
        if (addSegment(s, now())) pendingStart = null
        else toast(ctx, "Parça çok kısa. Bitiş noktasını biraz ileri alın.")
    }

    fun addQuick() {
        val ranges = parseRanges(quick)
        if (ranges.isEmpty()) {
            toast(ctx, "Biçim örneği: 0-10, 32-45  ya da  1:05-1:20")
            return
        }
        var added = 0
        ranges.forEach { (a, b) -> if (addSegment(a, b)) added++ }
        quick = ""
        focus.clearFocus()
        toast(ctx, if (added > 0) "$added parça eklendi" else "Aralıklar videonun dışında")
    }

    fun startExport() {
        stopPreview()
        player.pause()
        val segs = segments.toList()
            .map { it.copy(startMs = clampToDur(it.startMs), endMs = clampToDur(it.endMs)) }
            .filter { it.len >= 100 }
        if (segs.isEmpty()) return
        val out = File(ctx.cacheDir, "kesit_${System.currentTimeMillis()}.mp4")
        val items = segs.map { s ->
            val mi = MediaItem.Builder()
                .setUri(uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(s.startMs)
                        .setEndPositionMs(s.endMs)
                        .build()
                )
                .build()
            EditedMediaItem.Builder(mi).setRemoveAudio(removeAudio).build()
        }
        val composition = Composition.Builder(EditedMediaItemSequence(items))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
        val finalName = outName.ifBlank { "video_kesit" }
        export = ExportState.Running(0)
        act.keepScreenOn(true)

        val t = Transformer.Builder(ctx)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    act.transformer = null
                    act.exportFile = null
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { VideoSaver.save(ctx, out, finalName) } }
                        out.delete()
                        act.keepScreenOn(false)
                        export = r.fold(
                            { ExportState.Done(it, finalName) },
                            { ExportState.Failed("Galeriye kaydedilemedi: ${it.message}") },
                        )
                    }
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    act.transformer = null
                    act.exportFile = null
                    out.delete()
                    act.keepScreenOn(false)
                    export = ExportState.Failed(
                        "Video oluşturulamadı (${exportException.errorCodeName}).\n${exportException.message ?: ""}"
                    )
                }
            })
            .build()
        act.transformer = t
        act.exportFile = out
        t.start(composition, out.absolutePath)
        scope.launch {
            val h = ProgressHolder()
            while (act.transformer === t) {
                if (t.getProgress(h) == Transformer.PROGRESS_STATE_AVAILABLE) export = ExportState.Running(h.progress)
                delay(250)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Kes ve Birleştir", fontSize = 18.sp)
                        Text(name, fontSize = 12.sp, color = Color.Gray, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { act.finish() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") }
                },
                actions = {
                    Button(
                        onClick = { startExport() },
                        enabled = segments.isNotEmpty() && export !is ExportState.Running,
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Icon(Icons.Filled.Save, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Kaydet")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            // ---- Önizleme ----
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .background(Color.Black)
                    .pointerInput(Unit) { detectTapGestures { togglePlay() } }
            ) {
                AndroidView(
                    factory = { c ->
                        PlayerView(c).apply {
                            useController = false
                            this.player = player
                            keepScreenOn = true
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // ---- Zaman ve ince ayar ----
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    formatTime(scrubMs ?: position, true),
                    fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White,
                )
                Text(" / " + formatTime(duration, true), fontSize = 14.sp, color = Color.Gray, modifier = Modifier.weight(1f))
                FilledIconButton(onClick = { togglePlay() }) {
                    Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Oynat/Duraklat")
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                NudgeButton("−5 sn") { seek(now() - 5000) }
                NudgeButton("−1 sn") { seek(now() - 1000) }
                NudgeButton("−0.1") { seek(now() - 100) }
                NudgeButton("+0.1") { seek(now() + 100) }
                NudgeButton("+1 sn") { seek(now() + 1000) }
                NudgeButton("+5 sn") { seek(now() + 5000) }
            }
            Spacer(Modifier.height(8.dp))

            Timeline(
                thumbs = thumbs,
                durationMs = duration,
                playheadMs = scrubMs ?: position,
                segments = segments,
                pendingStart = pendingStart,
                onScrub = { ms, final ->
                    stopPreview()
                    if (final) {
                        scrubMs = null
                        player.setSeekParameters(SeekParameters.EXACT)
                        player.seekTo(ms)
                    } else {
                        scrubMs = ms
                        player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                        player.seekTo(ms)
                    }
                },
            )

            // ---- İşaretleme düğmeleri ----
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { markStart() },
                    modifier = Modifier.weight(1f).height(52.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text(
                        if (pendingStart == null) "[  Başlangıç" else "[ " + formatTime(pendingStart!!, true),
                        fontWeight = FontWeight.Bold,
                    )
                }
                Button(
                    onClick = { markEnd() },
                    enabled = pendingStart != null,
                    modifier = Modifier.weight(1f).height(52.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                ) {
                    Text("Bitiş  ]  ekle", fontWeight = FontWeight.Bold)
                }
                if (pendingStart != null) {
                    IconButton(onClick = { pendingStart = null }) { Icon(Icons.Filled.Close, "İşareti iptal et") }
                }
            }

            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = quick,
                            onValueChange = { quick = it },
                            label = { Text("Hızlı aralık gir (örn: 0-10, 32-45)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { addQuick() }),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { addQuick() }) { Text("Ekle") }
                    }
                }

                item {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val total = segments.sumOf { it.len }
                        Text(
                            "Parçalar (${segments.size}) · toplam ${secText(total)} sn",
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        if (segments.isNotEmpty()) {
                            TextButton(onClick = { preview(segments.toList()) }) { Text("Önizle") }
                            TextButton(onClick = {
                                val sorted = segments.sortedBy { it.startMs }
                                segments.clear(); segments.addAll(sorted)
                            }) { Text("Sırala") }
                            TextButton(onClick = { segments.clear(); stopPreview() }) { Text("Temizle") }
                        }
                    }
                }

                if (segments.isEmpty()) {
                    item {
                        Text(
                            "Nasıl kullanılır:\n" +
                                "1) Videoyu istediğiniz yere getirin (çizelgeye dokunun / kaydırın).\n" +
                                "2) [ Başlangıç'a basın, parçanın sonuna gidip Bitiş ] ekle'ye basın.\n" +
                                "3) İstediğiniz kadar parça ekleyin; Kaydet'e basınca hepsi sırayla tek videoda birleşir.\n\n" +
                                "Daha hızlısı: yukarıdaki kutuya 0-10, 32-45 yazıp Ekle'ye basın.",
                            color = Color.Gray,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }

                itemsIndexed(segments, key = { _, s -> s.id }) { i, s ->
                    SegmentRow(
                        index = i,
                        s = s,
                        count = segments.size,
                        onPlay = { preview(listOf(s)) },
                        onEdit = { editing = s },
                        onUp = {
                            if (i > 0) {
                                val t = segments[i]; segments[i] = segments[i - 1]; segments[i - 1] = t
                            }
                        },
                        onDown = {
                            if (i < segments.size - 1) {
                                val t = segments[i]; segments[i] = segments[i + 1]; segments[i + 1] = t
                            }
                        },
                        onDelete = { segments.removeAt(i) },
                    )
                }

                item {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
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
                            Text("Sesi kaldır (sessiz video)")
                        }
                        Text(
                            "Kayıt yeri: Filmler / VideoOynatici",
                            color = Color.Gray, fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }

    // ---- Parça düzenleme penceresi ----
    editing?.let { seg ->
        var a by remember(seg.id) { mutableStateOf(formatTime(seg.startMs, true)) }
        var b by remember(seg.id) { mutableStateOf(formatTime(seg.endMs, true)) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Parçayı düzenle") },
            text = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(a, { a = it }, label = { Text("Başlangıç") }, singleLine = true, modifier = Modifier.weight(1f))
                        TextButton(onClick = { a = formatTime(now(), true) }) { Text("Şu an") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(b, { b = it }, label = { Text("Bitiş") }, singleLine = true, modifier = Modifier.weight(1f))
                        TextButton(onClick = { b = formatTime(now(), true) }) { Text("Şu an") }
                    }
                    Text("Biçim: dk:sn.salise (örn 1:05.5) veya saniye (65.5)", fontSize = 12.sp, color = Color.Gray)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val x = parseTime(a)
                    val y = parseTime(b)
                    if (x == null || y == null) {
                        toast(ctx, "Süre biçimi hatalı")
                    } else {
                        val s = clampToDur(minOf(x, y))
                        val e = clampToDur(maxOf(x, y))
                        if (e - s < 200) toast(ctx, "Parça çok kısa")
                        else {
                            val idx = segments.indexOfFirst { it.id == seg.id }
                            if (idx >= 0) segments[idx] = seg.copy(startMs = s, endMs = e)
                            editing = null
                        }
                    }
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("İptal") } },
        )
    }

    // ---- Dışa aktarma pencereleri ----
    when (val st = export) {
        is ExportState.Running -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Video oluşturuluyor…") },
            text = {
                Column {
                    LinearProgressIndicator(progress = { st.progress / 100f }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("%${st.progress} · ${segments.size} parça birleştiriliyor")
                }
            },
            confirmButton = {
                TextButton(onClick = { act.cancelExport(); export = ExportState.Idle }) { Text("İptal") }
            },
        )
        is ExportState.Done -> AlertDialog(
            onDismissRequest = { export = ExportState.Idle },
            title = { Text("Kaydedildi ✓") },
            text = { Text("\"${st.name}.mp4\" Filmler/VideoOynatici klasörüne kaydedildi.") },
            confirmButton = {
                TextButton(onClick = {
                    export = ExportState.Idle
                    openPlayer(ctx, listOf(st.uri), listOf(st.name), 0)
                }) { Text("Oynat") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { shareVideo(ctx, st.uri) }) { Text("Paylaş") }
                    TextButton(onClick = { export = ExportState.Idle }) { Text("Tamam") }
                }
            },
        )
        is ExportState.Failed -> AlertDialog(
            onDismissRequest = { export = ExportState.Idle },
            title = { Text("Hata") },
            text = { Text(st.msg) },
            confirmButton = { TextButton(onClick = { export = ExportState.Idle }) { Text("Tamam") } },
        )
        ExportState.Idle -> {}
    }
}

@Composable
private fun NudgeButton(label: String, onClick: () -> Unit) {
    Text(
        label,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF24262B))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 8.dp),
        fontSize = 13.sp,
        color = Color.White,
    )
}

@Composable
private fun SegmentRow(
    index: Int,
    s: Segment,
    count: Int,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1D21)),
    ) {
        Row(
            Modifier.padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(28.dp).background(segColor(index), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("${index + 1}", color = Color.Black, fontWeight = FontWeight.Bold)
            }
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onEdit)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text("${formatTime(s.startMs, true)} → ${formatTime(s.endMs, true)}", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("${secText(s.len)} sn · düzenlemek için dokun", fontSize = 11.sp, color = Color.Gray)
            }
            IconButton(onClick = onPlay, modifier = Modifier.size(40.dp)) { Icon(Icons.Filled.PlayArrow, "Önizle") }
            IconButton(onClick = onUp, enabled = index > 0, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.KeyboardArrowUp, "Yukarı") }
            IconButton(onClick = onDown, enabled = index < count - 1, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.KeyboardArrowDown, "Aşağı") }
            IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) { Icon(Icons.Filled.Delete, "Sil", tint = Color(0xFFEF5350)) }
        }
    }
}

@Composable
private fun Timeline(
    thumbs: List<ImageBitmap>,
    durationMs: Long,
    playheadMs: Long,
    segments: List<Segment>,
    pendingStart: Long?,
    onScrub: (Long, Boolean) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val dur = durationMs.coerceAtLeast(1L)
    val scrub by rememberUpdatedState(onScrub)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .height(68.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF2A2C31))
            .pointerInput(dur) {
                detectTapGestures { o -> scrub((o.x / size.width * dur).toLong().coerceIn(0L, dur), true) }
            }
            .pointerInput(dur) {
                var last = 0L
                detectHorizontalDragGestures(
                    onDragStart = { o ->
                        last = (o.x / size.width * dur).toLong().coerceIn(0L, dur); scrub(last, false)
                    },
                    onDragEnd = { scrub(last, true) },
                    onDragCancel = { scrub(last, true) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        last = (change.position.x / size.width * dur).toLong().coerceIn(0L, dur)
                        scrub(last, false)
                    },
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (thumbs.isNotEmpty()) {
                val cell = w / thumbs.size
                val cellAspect = cell / h
                thumbs.forEachIndexed { i, img ->
                    val imgAspect = img.width.toFloat() / img.height
                    val sw: Int
                    val sh: Int
                    if (imgAspect > cellAspect) {
                        sh = img.height; sw = (img.height * cellAspect).toInt()
                    } else {
                        sw = img.width; sh = (img.width / cellAspect).toInt()
                    }
                    drawImage(
                        image = img,
                        srcOffset = IntOffset((img.width - sw) / 2, (img.height - sh) / 2),
                        srcSize = IntSize(sw.coerceAtLeast(1), sh.coerceAtLeast(1)),
                        dstOffset = IntOffset((i * cell).roundToInt(), 0),
                        dstSize = IntSize(ceil(cell).toInt() + 1, h.toInt()),
                    )
                }
            }
            drawRect(Color.Black.copy(alpha = 0.35f))

            segments.forEachIndexed { i, s ->
                val x1 = s.startMs.toFloat() / dur * w
                val x2 = s.endMs.toFloat() / dur * w
                val c = segColor(i)
                val sz = Size((x2 - x1).coerceAtLeast(2f), h)
                drawRect(c.copy(alpha = 0.35f), Offset(x1, 0f), sz)
                drawRect(c, Offset(x1, 0f), sz, style = Stroke(2.dp.toPx()))
                val label = measurer.measure(
                    "${i + 1}",
                    TextStyle(color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                )
                drawRect(c, Offset(x1, 0f), Size(label.size.width + 8f, label.size.height.toFloat()))
                drawText(label, topLeft = Offset(x1 + 4f, 0f))
            }

            val px = playheadMs.toFloat() / dur * w
            pendingStart?.let { p ->
                val x = p.toFloat() / dur * w
                val left = minOf(x, px)
                drawRect(Color(0x55FFD54F), Offset(left, 0f), Size(kotlin.math.abs(px - x), h))
                drawLine(Color(0xFFFFD54F), Offset(x, 0f), Offset(x, h), strokeWidth = 3.dp.toPx())
            }
            drawLine(Color.White, Offset(px, 0f), Offset(px, h), strokeWidth = 3.dp.toPx())
            drawCircle(Color.White, 5.dp.toPx(), Offset(px, 4.dp.toPx()))
        }
    }
}
