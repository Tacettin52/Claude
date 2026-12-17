package com.tacettin.videooynatici

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.exifinterface.media.ExifInterface
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

class ViewerActivity : ComponentActivity() {
    companion object {
        const val EXTRA_INDEX = "index"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val external = intent.action == Intent.ACTION_VIEW || intent.action?.endsWith("REVIEW") == true
        val items: List<Media>
        val index: Int
        val kind: Kind
        if (external) {
            val uri = intent.data
            if (uri == null) {
                finish(); return
            }
            val m = MediaRepo.fromUri(this, uri, intent.type)
            if (m.isVideo) {
                openPlayer(this, listOf(uri), listOf(m.name), 0); finish(); return
            }
            items = listOf(m); index = 0; kind = Kind.Normal
        } else {
            items = ViewerSession.items
            index = intent.getIntExtra(EXTRA_INDEX, 0)
            kind = ViewerSession.kind
            if (items.isEmpty()) {
                finish(); return
            }
        }
        setContent { AppTheme { ViewerScreen(this, items, index.coerceIn(0, items.size - 1), kind, external) } }
    }

    fun setBarsVisible(v: Boolean) {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (v) c.show(WindowInsetsCompat.Type.systemBars()) else c.hide(WindowInsetsCompat.Type.systemBars())
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ViewerScreen(act: ViewerActivity, initial: List<Media>, start: Int, kind: Kind, external: Boolean) {
    val ctx = LocalContext.current
    val items = remember { mutableStateListOf<Media>().apply { addAll(initial) } }
    val pager = rememberPagerState(initialPage = start) { items.size }
    val actions = rememberMediaActions()
    var chrome by remember { mutableStateOf(true) }
    var slideshow by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<Media?>(null) }
    var more by remember { mutableStateOf(false) }
    var albumDialog by remember { mutableStateOf<String?>(null) }
    var rename by remember { mutableStateOf<Media?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    // Dışarıdan açılan fotoğraf: aynı klasördeki diğerlerini de yükle (kaydırarak gezmek için)
    LaunchedEffect(external) {
        if (external && hasMediaPermission(ctx)) {
            val first = items.firstOrNull() ?: return@LaunchedEffect
            val all = withContext(Dispatchers.IO) { runCatching { MediaRepo.load(ctx) }.getOrDefault(emptyList()) }
            val found = all.firstOrNull { it.uri == first.uri || (it.name == first.name && first.uri.lastPathSegment == it.id.toString()) }
            if (found != null) {
                val siblings = all.filter { it.relPath == found.relPath }
                val idx = siblings.indexOfFirst { it.key == found.key }
                if (idx >= 0) {
                    items.clear(); items.addAll(siblings)
                    pager.scrollToPage(idx)
                }
            }
        }
    }

    LaunchedEffect(chrome) { act.setBarsVisible(chrome) }
    LaunchedEffect(slideshow, pager.currentPage) {
        if (slideshow) {
            chrome = false
            delay(3000)
            if (pager.currentPage < items.size - 1) pager.animateScrollToPage(pager.currentPage + 1)
            else {
                slideshow = false; chrome = true
            }
        }
    }

    val current: Media? = items.getOrNull(pager.currentPage)

    fun removeCurrent() {
        val i = pager.currentPage
        if (i in items.indices) items.removeAt(i)
        if (items.isEmpty()) act.finish()
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (items.isNotEmpty()) {
            HorizontalPager(
                state = pager,
                key = { i -> items.getOrNull(i)?.key ?: i },
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val m = items.getOrNull(page) ?: return@HorizontalPager
                if (m.isVideo) {
                    Box(
                        Modifier.fillMaxSize().clickable {
                            openPlayer(ctx, listOf(m.uri), listOf(m.name), 0)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(thumbModel(m), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                        Box(
                            Modifier.size(84.dp).clip(CircleShape).background(Color(0x99000000)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Filled.PlayArrow, "Oynat", tint = Color.White, modifier = Modifier.size(56.dp)) }
                    }
                } else {
                    ZoomableImage(m, onTap = { chrome = !chrome; slideshow = false })
                }
            }
        }

        // ---- Üst çubuk ----
        AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { act.finish() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(
                        current?.let { if (it.dateMs > 0) dayLabel(it.dateMs, false) else it.name } ?: "",
                        color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        current?.let {
                            (if (it.dateMs > 0) java.text.SimpleDateFormat("HH:mm", Locale.US).format(java.util.Date(it.dateMs)) + " · " else "") +
                                "${pager.currentPage + 1}/${items.size}"
                        } ?: "",
                        color = Color.LightGray, fontSize = 12.sp,
                    )
                }
                IconButton(onClick = { info = current }) { Icon(Icons.Filled.Info, "Bilgi", tint = Color.White) }
            }
        }

        // ---- Alt çubuk ----
        AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                    .navigationBarsPadding()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                val m = current
                if (m != null) when (kind) {
                    Kind.Normal -> {
                        ViewerAction(Icons.Filled.Share, "Paylaş") { actions.share(listOf(m)) }
                        if (!external || m.id != 0L) {
                            ViewerAction(
                                if (Gallery.isFav(m)) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favori",
                                tint = if (Gallery.isFav(m)) Color(0xFFEF5350) else Color.White,
                            ) { actions.toggleFavorite(listOf(m)) }
                        }
                        ViewerAction(Icons.Filled.Edit, "Düzenle") { actions.edit(m) }
                        ViewerAction(Icons.Filled.Delete, "Sil") {
                            if (actions.trashSupported) actions.trash(listOf(m)) { removeCurrent() } else confirmDelete = true
                        }
                        Box {
                            ViewerAction(Icons.Filled.MoreVert, "Daha") { more = true }
                            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                                DropdownMenuItem(text = { Text("Slayt gösterisi") }, leadingIcon = { Icon(Icons.Filled.Slideshow, null) },
                                    onClick = { more = false; slideshow = true })
                                DropdownMenuItem(text = { Text("Farklı ayarla (duvar kağıdı, kişi…)") }, onClick = { more = false; actions.setAs(m) })
                                DropdownMenuItem(text = { Text("Başka uygulamada aç") }, onClick = { more = false; actions.openWith(m) })
                                DropdownMenuItem(text = { Text("Albüme kopyala") }, onClick = { more = false; albumDialog = "copy" })
                                DropdownMenuItem(text = { Text("Albüme taşı") }, onClick = { more = false; albumDialog = "move" })
                                DropdownMenuItem(text = { Text("Yeniden adlandır") }, onClick = { more = false; rename = m })
                                DropdownMenuItem(text = { Text("Gizli albüme taşı") }, onClick = {
                                    more = false; actions.hide(listOf(m)) { removeCurrent() }
                                })
                                DropdownMenuItem(text = { Text("Bilgi") }, onClick = { more = false; info = m })
                            }
                        }
                    }
                    Kind.Trash -> {
                        ViewerAction(Icons.Filled.Restore, "Geri yükle") { actions.restore(listOf(m)) { removeCurrent() } }
                        ViewerAction(Icons.Filled.DeleteForever, "Kalıcı sil") { confirmDelete = true }
                    }
                    Kind.Hidden -> {
                        ViewerAction(Icons.Filled.Visibility, "Göster") { actions.unhide(listOf(m)) { removeCurrent() } }
                        ViewerAction(Icons.Filled.Share, "Paylaş") { actions.share(listOf(m)) }
                        ViewerAction(Icons.Filled.Slideshow, "Slayt") { slideshow = true }
                        ViewerAction(Icons.Filled.DeleteForever, "Sil") { confirmDelete = true }
                    }
                }
            }
        }
    }

    info?.let { InfoDialog(it) { info = null } }
    albumDialog?.let { mode ->
        val m = current
        AlbumPickerDialog(
            title = if (mode == "copy") "Hangi albüme kopyalansın?" else "Hangi albüme taşınsın?",
            onPick = { rel ->
                albumDialog = null
                if (m != null) {
                    if (mode == "copy") actions.copyTo(listOf(m), rel) else actions.moveTo(listOf(m), rel)
                }
            },
            onDismiss = { albumDialog = null },
        )
    }
    rename?.let { m ->
        RenameDialog(m, onDone = { n ->
            rename = null
            actions.rename(m, n) { newName ->
                val i = items.indexOfFirst { it.key == m.key }
                if (i >= 0) items[i] = items[i].copy(name = newName)
            }
        }, onDismiss = { rename = null })
    }
    if (confirmDelete) {
        val m = current
        ConfirmDialog(
            "Kalıcı olarak sil", "Bu öğe kalıcı olarak silinecek. Geri alınamaz.", "Sil",
            onConfirm = { if (m != null) actions.deleteForever(listOf(m)) { removeCurrent() } },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun ViewerAction(icon: ImageVector, label: String, tint: Color = Color.White, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = tint)
        Text(label, color = Color.White, fontSize = 11.sp)
    }
}

/** İki parmakla / çift dokunarak yakınlaştırılabilen fotoğraf. */
@Composable
fun ZoomableImage(m: Media, onTap: () -> Unit) {
    val ctx = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }

    fun clamp(o: Offset, s: Float): Offset {
        val mx = (s - 1f) * box.width / 2f
        val my = (s - 1f) * box.height / 2f
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }

    val request = remember(m.key) {
        ImageRequest.Builder(ctx).data(m.hiddenFile ?: m.uri).size(2560).crossfade(true).build()
    }
    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { box = it }
            .pointerInput(m.key) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { p ->
                        if (scale > 1.05f) {
                            scale = 1f; offset = Offset.Zero
                        } else {
                            val s = 2.5f
                            val c = Offset(box.width / 2f, box.height / 2f)
                            scale = s
                            offset = clamp((c - p) * (s - 1f), s)
                        }
                    },
                )
            }
            .pointerInput(m.key) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val e = awaitPointerEvent()
                        val n = e.changes.count { it.pressed }
                        if (n >= 2 || scale > 1.01f) {
                            val ns = (scale * e.calculateZoom()).coerceIn(1f, 6f)
                            scale = ns
                            offset = if (ns <= 1.01f) Offset.Zero else clamp(offset + e.calculatePan(), ns)
                            e.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                    if (scale < 1.02f) {
                        scale = 1f; offset = Offset.Zero
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = request,
            contentDescription = m.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale; scaleY = scale
                translationX = offset.x; translationY = offset.y
            },
        )
    }
}

@Composable
fun InfoDialog(m: Media, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var exif by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var latLng by remember { mutableStateOf<DoubleArray?>(null) }
    LaunchedEffect(m.key) {
        if (m.isVideo) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            runCatching {
                val src = if (m.hiddenFile == null && Build.VERSION.SDK_INT >= 29 &&
                    androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_MEDIA_LOCATION) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                ) runCatching { MediaStore.setRequireOriginal(m.uri) }.getOrDefault(m.uri) else (m.hiddenFile?.let { Uri.fromFile(it) } ?: m.uri)
                ctx.contentResolver.openInputStream(src)?.use { input ->
                    val e = ExifInterface(input)
                    val l = ArrayList<Pair<String, String>>()
                    val make = e.getAttribute(ExifInterface.TAG_MAKE)
                    val model = e.getAttribute(ExifInterface.TAG_MODEL)
                    if (make != null || model != null) l += "Kamera" to listOfNotNull(make, model).joinToString(" ")
                    e.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { l += "Diyafram" to "f/$it" }
                    e.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()?.let {
                        l += "Pozlama" to if (it < 1) "1/${(1 / it).toInt()} sn" else "$it sn"
                    }
                    e.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { l += "ISO" to it }
                    e.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)?.let { fl ->
                        val v = fl.split("/").let { p -> if (p.size == 2) (p[0].toDoubleOrNull() ?: 0.0) / (p[1].toDoubleOrNull() ?: 1.0) else fl.toDoubleOrNull() ?: 0.0 }
                        l += "Odak uzaklığı" to String.format(Locale.US, "%.1f mm", v)
                    }
                    val w = e.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
                    val h = e.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
                    if (m.width == 0 && w > 0) l += "Çözünürlük" to "$w × $h"
                    val ll = e.latLong
                    withContext(Dispatchers.Main) { exif = l; latLng = ll }
                }
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bilgi") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                InfoLine("Ad", m.name)
                InfoLine("Tarih", fullDate(m.dateMs))
                if (m.size > 0) InfoLine("Boyut", sizeText(m.size))
                if (m.width > 0) {
                    val mp = m.width.toLong() * m.height / 1_000_000.0
                    InfoLine("Çözünürlük", "${m.width} × ${m.height}" + if (!m.isVideo && mp >= 0.1) String.format(Locale.US, "  (%.1f MP)", mp) else "")
                }
                if (m.isVideo && m.durationMs > 0) InfoLine("Süre", formatTime(m.durationMs))
                if (m.relPath.isNotEmpty()) InfoLine("Konum", m.relPath)
                InfoLine("Tür", m.mime)
                exif.forEach { (k, v) -> InfoLine(k, v) }
                latLng?.let { ll ->
                    InfoLine("GPS", String.format(Locale.US, "%.5f, %.5f", ll[0], ll[1]))
                    TextButton(onClick = {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${ll[0]},${ll[1]}?q=${ll[0]},${ll[1]}")))
                        }
                    }) { Text("Haritada göster") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tamam") } },
    )
}

@Composable
private fun InfoLine(k: String, v: String) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(k, color = Color.Gray, fontSize = 12.sp)
        Text(v)
    }
}

