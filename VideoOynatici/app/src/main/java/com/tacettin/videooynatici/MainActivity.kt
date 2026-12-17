package com.tacettin.videooynatici

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil.compose.AsyncImage
import java.util.Calendar
import kotlin.math.ceil

// ======================= İzinler =======================
fun mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.ACCESS_MEDIA_LOCATION,
    )
    Build.VERSION.SDK_INT >= 29 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.ACCESS_MEDIA_LOCATION)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
}

fun hasMediaPermission(ctx: Context): Boolean {
    fun g(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= 34 ->
            g(Manifest.permission.READ_MEDIA_IMAGES) || g(Manifest.permission.READ_MEDIA_VIDEO) ||
                g(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> g(Manifest.permission.READ_MEDIA_IMAGES) || g(Manifest.permission.READ_MEDIA_VIDEO)
        else -> g(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

// ======================= Görüntüleyiciye geçiş =======================
enum class Kind { Normal, Trash, Hidden }

object ViewerSession {
    var items: List<Media> = emptyList()
    var kind: Kind = Kind.Normal
}

fun openMedia(ctx: Context, list: List<Media>, index: Int, kind: Kind) {
    val m = list.getOrNull(index) ?: return
    if (m.isVideo && kind == Kind.Normal) {
        // Videoya dokununca doğrudan oynatıcı: listedeki videolar sırayla
        val vids = list.filter { it.isVideo }
        val vi = vids.indexOfFirst { it.key == m.key }.coerceAtLeast(0)
        openPlayer(ctx, vids.map { it.uri }, vids.map { it.name }, vi)
        return
    }
    ViewerSession.items = list
    ViewerSession.kind = kind
    ctx.startActivity(Intent(ctx, ViewerActivity::class.java).putExtra(ViewerActivity.EXTRA_INDEX, index))
}

// ======================= Aktivite =======================
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val pick = when (intent?.action) {
            Intent.ACTION_PICK, Intent.ACTION_GET_CONTENT -> {
                val t = intent.type ?: intent.data?.let { contentResolver.getType(it) } ?: "*/*"
                PickRequest(
                    images = !t.contains("video"),
                    videos = !t.contains("image"),
                    multiple = intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false),
                )
            }
            else -> null
        }
        setContent { AppTheme { GalleryRoot(pick) } }
    }
}

data class PickRequest(val images: Boolean, val videos: Boolean, val multiple: Boolean)

sealed interface Screen {
    data object Home : Screen
    data class AlbumScreen(val relPath: String, val title: String) : Screen
    data object Favorites : Screen
    data object Videos : Screen
    data object Screenshots : Screen
    data object Trash : Screen
    data object Hidden : Screen
    data object Search : Screen
    data object SettingsScreen : Screen
}

class Selection {
    var keys by mutableStateOf<Set<String>>(emptySet())
    val active: Boolean get() = keys.isNotEmpty()
    fun toggle(k: String) {
        keys = if (keys.contains(k)) keys - k else keys + k
    }
    fun clear() {
        keys = emptySet()
    }
}

@Composable
fun GalleryRoot(pick: PickRequest?) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(hasMediaPermission(ctx)) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasMediaPermission(ctx)
    }
    LaunchedEffect(Unit) { if (!granted) permLauncher.launch(mediaPermissions()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = hasMediaPermission(ctx) }
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++ }
    LaunchedEffect(granted, resumes) { if (granted) Gallery.reload(ctx) }

    if (!granted) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
            Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(72.dp), tint = Mavi)
                Spacer(Modifier.height(16.dp))
                Text("Fotoğraf ve videolarınızı göstermek için erişim izni gerekiyor.", textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { permLauncher.launch(mediaPermissions()) }) { Text("İzin ver") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                    )
                }) { Text("Uygulama ayarlarını aç") }
            }
        }
        return
    }
    if (!Gallery.loaded) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    if (pick != null) {
        PickScreen(pick); return
    }

    val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
    fun go(s: Screen) {
        stack.add(s)
    }
    fun back() {
        if (stack.size > 1) stack.removeAt(stack.size - 1)
    }
    BackHandler(enabled = stack.size > 1) { back() }

    when (val s = stack.last()) {
        Screen.Home -> HomeScreen(::go)
        is Screen.AlbumScreen -> MediaListScreen(s.title, Gallery.all.filter { it.relPath == s.relPath }, Kind.Normal, ::back)
        Screen.Favorites -> MediaListScreen("Favoriler", Gallery.all.filter { Gallery.isFav(it) }, Kind.Normal, ::back)
        Screen.Videos -> MediaListScreen("Videolar", Gallery.all.filter { it.isVideo }, Kind.Normal, ::back)
        Screen.Screenshots -> MediaListScreen("Ekran görüntüleri", Gallery.all.filter { it.isScreenshot }, Kind.Normal, ::back)
        Screen.Trash -> MediaListScreen("Çöp Kutusu", Gallery.trash, Kind.Trash, ::back)
        Screen.Hidden -> {
            DisposableEffect(Unit) { onDispose { Gallery.hiddenUnlocked = false } }
            if (Gallery.hiddenUnlocked) MediaListScreen("Gizli Albüm", Gallery.hidden, Kind.Hidden, ::back)
            else PinGate(onUnlocked = { Gallery.hiddenUnlocked = true }, onBack = ::back)
        }
        Screen.Search -> SearchScreen(::back)
        Screen.SettingsScreen -> SettingsScreen(::back, onOpenHidden = { go(Screen.Hidden) })
    }
}

// ======================= Ana ekran =======================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(go: (Screen) -> Unit) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(1) }
    val sel = remember { Selection() }
    val bar: @Composable () -> Unit = {
        if (!sel.active) {
            NavigationBar(containerColor = Color(0xFF141518)) {
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.Photo, null) }, label = { Text("Fotoğraflar") },
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 },
                    icon = { Icon(Icons.Filled.Collections, null) }, label = { Text("Albümler") },
                )
            }
        }
    }
    if (tab == 0) {
        val memories = remember(Gallery.all) { onThisDay(Gallery.all) }
        MediaBrowser(
            title = "Fotoğraflar",
            items = Gallery.all,
            kind = Kind.Normal,
            sel = sel,
            navIcon = null,
            extraActions = {
                IconButton(onClick = { go(Screen.Search) }) { Icon(Icons.Filled.Search, "Ara") }
                IconButton(onClick = { go(Screen.SettingsScreen) }) { Icon(Icons.Filled.Settings, "Ayarlar") }
            },
            bottomBar = bar,
            header = memHeader(memories, ctx),
        )
    } else {
        AlbumsTab(go, bar)
    }
}

private fun memHeader(memories: List<Media>, ctx: Context): (LazyGridScope.() -> Unit)? {
    if (memories.isEmpty()) return null
    return {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "anilar") {
                        Column(Modifier.padding(vertical = 8.dp)) {
                            Text(
                                "Geçmiş yıllarda bugün",
                                fontWeight = FontWeight.Bold, fontSize = 16.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(memories.size) { i ->
                                    val m = memories[i]
                                    Box(
                                        Modifier.size(width = 120.dp, height = 160.dp).clip(RoundedCornerShape(12.dp))
                                            .clickable { openMedia(ctx, memories, i, Kind.Normal) }
                                    ) {
                                        AsyncImage(thumbModel(m), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        val yrs = Calendar.getInstance().get(Calendar.YEAR) -
                                            Calendar.getInstance().apply { timeInMillis = m.dateMs }.get(Calendar.YEAR)
                                        Text(
                                            "$yrs yıl önce",
                                            color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                            modifier = Modifier.align(Alignment.BottomStart)
                                                .fillMaxWidth()
                                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000))))
                                                .padding(8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumsTab(go: (Screen) -> Unit, bar: @Composable () -> Unit) {
    val albums = remember(Gallery.all) { Gallery.albums() }
    val favCount = Gallery.all.count { Gallery.isFav(it) }
    val vidCount = remember(Gallery.all) { Gallery.all.count { it.isVideo } }
    val shotCount = remember(Gallery.all) { Gallery.all.count { it.isScreenshot } }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Albümler") },
                actions = {
                    IconButton(onClick = { go(Screen.Search) }) { Icon(Icons.Filled.Search, "Ara") }
                    IconButton(onClick = { go(Screen.SettingsScreen) }) { Icon(Icons.Filled.Settings, "Ayarlar") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = bar,
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 16.dp),
            modifier = Modifier.padding(pad).fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF1A1B1F))) {
                    SpecialRow(Icons.Filled.Favorite, Color(0xFFEF5350), "Favoriler", favCount) { go(Screen.Favorites) }
                    SpecialRow(Icons.Filled.PlayCircle, Mavi, "Videolar", vidCount) { go(Screen.Videos) }
                    SpecialRow(Icons.Filled.Screenshot, Color(0xFF81C784), "Ekran görüntüleri", shotCount) { go(Screen.Screenshots) }
                    if (Build.VERSION.SDK_INT >= 30) {
                        SpecialRow(Icons.Filled.Delete, Color.Gray, "Çöp Kutusu", Gallery.trash.size) { go(Screen.Trash) }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Albümlerim", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
            }
            items(albums, key = { it.relPath }) { a ->
                Column(Modifier.clip(RoundedCornerShape(10.dp)).clickable { go(Screen.AlbumScreen(a.relPath, a.name)) }) {
                    AsyncImage(
                        thumbModel(a.cover), null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF222428)),
                    )
                    Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    Text("${a.count}", fontSize = 12.sp, color = Color.Gray)
                }
            }
        }
    }
}

@Composable
private fun SpecialRow(icon: ImageVector, tint: Color, title: String, count: Int?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(14.dp))
        Text(title, modifier = Modifier.weight(1f))
        if (count != null) Text("$count", color = Color.Gray)
    }
}

// ======================= Liste ekranı =======================
@Composable
fun MediaListScreen(title: String, items: List<Media>, kind: Kind, onBack: () -> Unit) {
    val sel = remember { Selection() }
    val actions = rememberMediaActions()
    var confirmEmpty by remember { mutableStateOf(false) }
    MediaBrowser(
        title = title,
        items = items,
        kind = kind,
        sel = sel,
        navIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
        extraActions = {
            if (kind == Kind.Trash && items.isNotEmpty()) {
                TextButton(onClick = { confirmEmpty = true }) { Text("Boşalt", color = Color(0xFFEF5350)) }
            }
        },
        subtitle = when (kind) {
            Kind.Trash -> "Öğeler 30 gün sonra kalıcı olarak silinir."
            Kind.Hidden -> "Bu öğeler diğer uygulamalarda görünmez."
            else -> null
        },
    )
    if (confirmEmpty) {
        ConfirmDialog(
            "Çöp kutusunu boşalt", "${items.size} öğe kalıcı olarak silinecek.", "Boşalt",
            onConfirm = { actions.deleteForever(items) }, onDismiss = { confirmEmpty = false },
        )
    }
}

/** Izgara + üst çubuk + seçim modu. Tüm listeler bunu kullanır. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaBrowser(
    title: String,
    items: List<Media>,
    kind: Kind,
    sel: Selection,
    navIcon: (@Composable () -> Unit)?,
    extraActions: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    header: (LazyGridScope.() -> Unit)? = null,
    subtitle: String? = null,
) {
    val ctx = LocalContext.current
    val actions = rememberMediaActions()
    var columns by remember { mutableIntStateOf(Store.columns(ctx)) }
    val byMonth = remember { Store.groupByMonth(ctx) }
    var albumDialog by remember { mutableStateOf<String?>(null) } // "copy" / "move"
    var confirm by remember { mutableStateOf<String?>(null) }
    var more by remember { mutableStateOf(false) }
    BackHandler(enabled = sel.active) { sel.clear() }

    val selected = items.filter { sel.keys.contains(it.key) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (sel.active) {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = { sel.clear() }) { Icon(Icons.Filled.Close, "Kapat") } },
                    title = { Text("${sel.keys.size} seçildi") },
                    actions = {
                        IconButton(onClick = {
                            sel.keys = if (sel.keys.size == items.size) emptySet() else items.map { it.key }.toSet()
                        }) { Icon(Icons.Filled.SelectAll, "Tümünü seç") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF1A2333)),
                )
            } else {
                TopAppBar(
                    navigationIcon = { navIcon?.invoke() },
                    title = {
                        Column {
                            Text(title)
                            Text("${items.size} öğe", fontSize = 12.sp, color = Color.Gray)
                        }
                    },
                    actions = { extraActions() },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            }
        },
        bottomBar = {
            if (sel.active) {
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFF141518)).padding(vertical = 4.dp)
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    when (kind) {
                        Kind.Normal -> {
                            BarAction(Icons.Filled.Share, "Paylaş") { actions.share(selected) }
                            BarAction(
                                if (selected.all { Gallery.isFav(it) }) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                "Favori",
                            ) { actions.toggleFavorite(selected) }
                            BarAction(Icons.Filled.Delete, "Sil") {
                                if (actions.trashSupported) actions.trash(selected) { sel.clear() } else confirm = "sil"
                            }
                            BarAction(Icons.Filled.VisibilityOff, "Gizle") { actions.hide(selected) { sel.clear() } }
                            Box {
                                BarAction(Icons.Filled.MoreVert, "Daha") { more = true }
                                DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Albüme kopyala") },
                                        leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                                        onClick = { more = false; albumDialog = "copy" },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Albüme taşı") },
                                        leadingIcon = { Icon(Icons.Filled.DriveFileMove, null) },
                                        onClick = { more = false; albumDialog = "move" },
                                    )
                                }
                            }
                        }
                        Kind.Trash -> {
                            BarAction(Icons.Filled.Restore, "Geri yükle") { actions.restore(selected) { sel.clear() } }
                            BarAction(Icons.Filled.DeleteForever, "Kalıcı sil") { confirm = "kalici" }
                        }
                        Kind.Hidden -> {
                            BarAction(Icons.Filled.Visibility, "Göster") { actions.unhide(selected) { sel.clear() } }
                            BarAction(Icons.Filled.Share, "Paylaş") { actions.share(selected) }
                            BarAction(Icons.Filled.DeleteForever, "Sil") { confirm = "kalici" }
                        }
                    }
                }
            } else bottomBar()
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (subtitle != null) {
                Text(subtitle, color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            if (items.isEmpty() && header == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Burada hiç öğe yok", color = Color.Gray) }
            } else {
                MediaGrid(
                    items = items,
                    columns = columns,
                    onColumns = { columns = it; Store.setColumns(ctx, it) },
                    byMonth = byMonth,
                    sel = sel,
                    showExpiry = kind == Kind.Trash,
                    onOpen = { i -> openMedia(ctx, items, i, kind) },
                    header = header,
                )
            }
        }
    }

    albumDialog?.let { mode ->
        AlbumPickerDialog(
            title = if (mode == "copy") "Hangi albüme kopyalansın?" else "Hangi albüme taşınsın?",
            onPick = { rel ->
                albumDialog = null
                if (mode == "copy") actions.copyTo(selected, rel) { sel.clear() } else actions.moveTo(selected, rel) { sel.clear() }
            },
            onDismiss = { albumDialog = null },
        )
    }
    confirm?.let { c ->
        ConfirmDialog(
            title = "Kalıcı olarak sil",
            text = "${selected.size} öğe kalıcı olarak silinecek. Bu işlem geri alınamaz.",
            confirm = "Sil",
            onConfirm = { actions.deleteForever(selected) { sel.clear() } },
            onDismiss = { confirm = null },
        )
    }
}

@Composable
private fun BarAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = Color.White)
        Text(label, fontSize = 11.sp, color = Color.White)
    }
}

private sealed interface Row2 {
    data class Header(val label: String, val keys: List<String>) : Row2
    data class Cell(val m: Media, val index: Int) : Row2
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaGrid(
    items: List<Media>,
    columns: Int,
    onColumns: (Int) -> Unit,
    byMonth: Boolean,
    sel: Selection,
    showExpiry: Boolean = false,
    onOpen: (Int) -> Unit,
    header: (LazyGridScope.() -> Unit)? = null,
    grouped: Boolean = true,
) {
    val rows = remember(items, byMonth, grouped) {
        val out = ArrayList<Row2>()
        if (!grouped) {
            items.forEachIndexed { i, m -> out += Row2.Cell(m, i) }
        } else {
            var lastKey: String? = null
            var group = ArrayList<String>()
            var headerIdx = -1
            items.forEachIndexed { i, m ->
                val k = dayKey(m.dateMs, byMonth)
                if (k != lastKey) {
                    if (headerIdx >= 0) out[headerIdx] = (out[headerIdx] as Row2.Header).copy(keys = group)
                    group = ArrayList()
                    out += Row2.Header(dayLabel(m.dateMs, byMonth), emptyList())
                    headerIdx = out.size - 1
                    lastKey = k
                }
                group += m.key
                out += Row2.Cell(m, i)
            }
            if (headerIdx >= 0) out[headerIdx] = (out[headerIdx] as Row2.Header).copy(keys = group)
        }
        out
    }
    val cols by rememberUpdatedState(columns)
    val setCols by rememberUpdatedState(onColumns)
    val state = rememberLazyGridState()
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = state,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // İki parmakla sütun sayısını değiştir
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var acc = 1f
                    do {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.changes.count { it.pressed } >= 2) {
                            acc *= e.calculateZoom()
                            if (acc > 1.3f) {
                                if (cols > 2) setCols(cols - 1); acc = 1f
                            } else if (acc < 0.77f) {
                                if (cols < 7) setCols(cols + 1); acc = 1f
                            }
                            e.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            },
    ) {
        header?.invoke(this)
        rows.forEach { r ->
            when (r) {
                is Row2.Header -> item(span = { GridItemSpan(maxLineSpan) }, key = "h_" + r.label + r.keys.firstOrNull()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(r.label, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        if (sel.active) {
                            val all = r.keys.all { sel.keys.contains(it) }
                            Icon(
                                if (all) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, "Grubu seç",
                                tint = if (all) Mavi else Color.Gray,
                                modifier = Modifier.clip(CircleShape).clickable {
                                    sel.keys = if (all) sel.keys - r.keys.toSet() else sel.keys + r.keys
                                }.padding(4.dp),
                            )
                        }
                    }
                }
                is Row2.Cell -> item(key = r.m.key) {
                    val m = r.m
                    val isSel = sel.keys.contains(m.key)
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .padding(1.dp)
                            .background(Color(0xFF1E1F23))
                            .combinedClickable(
                                onClick = { if (sel.active) sel.toggle(m.key) else onOpen(r.index) },
                                onLongClick = { sel.toggle(m.key) },
                            )
                    ) {
                        AsyncImage(
                            model = thumbModel(m), contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().padding(if (isSel) 8.dp else 0.dp)
                                .clip(RoundedCornerShape(if (isSel) 8.dp else 0.dp)),
                        )
                        if (m.isVideo) {
                            Row(
                                Modifier.align(Alignment.BottomEnd).padding(4.dp)
                                    .background(Color(0x99000000), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.PlayCircle, null, tint = Color.White, modifier = Modifier.size(11.dp))
                                if (m.durationMs > 0) {
                                    Spacer(Modifier.width(2.dp))
                                    Text(formatTime(m.durationMs), color = Color.White, fontSize = 10.sp)
                                }
                            }
                        }
                        if (Gallery.isFav(m)) {
                            Icon(
                                Icons.Filled.Favorite, null, tint = Color(0xFFEF5350),
                                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).size(14.dp),
                            )
                        }
                        if (showExpiry && m.expiresMs > 0) {
                            val days = ceil((m.expiresMs - System.currentTimeMillis()) / 86_400_000.0).toInt().coerceAtLeast(0)
                            Text(
                                "$days gün", color = Color.White, fontSize = 10.sp,
                                modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
                                    .background(Color(0x99000000), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
                            )
                        }
                        if (sel.active) {
                            Icon(
                                if (isSel) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                                tint = if (isSel) Mavi else Color.White,
                                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp)
                                    .background(if (isSel) Color.White else Color(0x44000000), CircleShape),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ======================= Arama =======================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var q by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val filters = listOf("Tümü", "Fotoğraf", "Video", "Ekran görüntüsü", "GIF", "Bu ay", "Büyük (>50 MB)", "Favori")
    val results = remember(q, filter, Gallery.all, Gallery.favorites) {
        val monthAgo = System.currentTimeMillis() - 30L * 86_400_000
        Gallery.all.filter { m ->
            val text = q.isBlank() || m.name.contains(q, true) || m.bucket.contains(q, true) ||
                dayLabel(m.dateMs, false).contains(q, true) || dayLabel(m.dateMs, true).contains(q, true)
            val f = when (filter) {
                1 -> !m.isVideo
                2 -> m.isVideo
                3 -> m.isScreenshot
                4 -> m.mime.contains("gif")
                5 -> m.dateMs >= monthAgo
                6 -> m.size > 50L * 1_048_576
                7 -> Gallery.isFav(m)
                else -> true
            }
            text && f
        }.let { if (filter == 6) it.sortedByDescending { m -> m.size } else it }
    }
    val sel = remember { Selection() }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
            title = {
                OutlinedTextField(
                    q, { q = it }, singleLine = true,
                    placeholder = { Text("Ad, albüm, tarih (örn. Aralık 2025)") },
                    modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                )
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filters.size) { i -> FilterChip(selected = filter == i, onClick = { filter = i }, label = { Text(filters[i]) }) }
        }
        Text("${results.size} sonuç", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(12.dp, 6.dp))
        MediaGrid(
            items = results, columns = 4, onColumns = {}, byMonth = false, sel = sel, grouped = false,
            onOpen = { i -> openMedia(ctx, results, i, Kind.Normal) },
        )
    }
}

// ======================= Ayarlar =======================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenHidden: () -> Unit) {
    val ctx = LocalContext.current
    var cols by remember { mutableIntStateOf(Store.columns(ctx)) }
    var month by remember { mutableStateOf(Store.groupByMonth(ctx)) }
    var bio by remember { mutableStateOf(Store.useBiometric(ctx)) }
    var pinDialog by remember { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }
    val canManage = remember(resumeTick) { Build.VERSION.SDK_INT >= 31 && MediaStore.canManageMedia(ctx) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
                title = { Text("Ayarlar") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            SettingTitle("Görünüm")
            Text("Izgara sütun sayısı: $cols  (ızgarada iki parmakla da değiştirebilirsiniz)")
            Slider(
                value = cols.toFloat(), valueRange = 2f..7f, steps = 4,
                onValueChange = { cols = it.toInt(); Store.setColumns(ctx, cols) },
            )
            SwitchRow("Fotoğrafları aya göre grupla", month) { month = it; Store.setGroupByMonth(ctx, it) }

            SettingTitle("Varsayılan galeri")
            Text(
                "Ayarlar → Uygulamalar → Varsayılan uygulamalar → Galeri bölümünden bu uygulamayı seçin. " +
                    "Böylece diğer uygulamalardan açılan fotoğraflar burada açılır.",
                color = Color.Gray, fontSize = 13.sp,
            )
            OutlinedButton(onClick = {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
                    .onFailure { ctx.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }) { Text("Varsayılan uygulamalar ayarını aç") }

            if (Build.VERSION.SDK_INT >= 31) {
                SettingTitle("Silme / taşıma onayları")
                Text(
                    if (canManage) "✓ Medya yönetimi izni verildi. Silme ve taşıma işlemlerinde her seferinde onay sorulmaz."
                    else "Android her silme/taşıma işleminde onay ister. \"Medya yönetimi\" iznini verirseniz bu sorular çıkmaz.",
                    color = Color.Gray, fontSize = 13.sp,
                )
                if (!canManage) {
                    OutlinedButton(onClick = {
                        runCatching {
                            ctx.startActivity(Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, Uri.parse("package:" + ctx.packageName)))
                        }.onFailure { toast(ctx, "Bu cihazda bu ayar bulunamadı") }
                    }) { Text("Medya yönetimi iznini ver") }
                }
            }

            SettingTitle("Gizli Albüm")
            Text("Gizli Albüm uygulamanın hiçbir yerinde görünmez, yalnızca buradan açılır.", color = Color.Gray, fontSize = 13.sp)
            Button(onClick = onOpenHidden) {
                Icon(Icons.Filled.Lock, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Gizli Albümü aç")
            }
            SwitchRow("Parmak izi / yüz ile aç", bio) { bio = it; Store.setUseBiometric(ctx, it) }
            OutlinedButton(onClick = { pinDialog = true }) { Text(if (Store.hasPin(ctx)) "PIN'i değiştir" else "PIN oluştur") }

            SettingTitle("Hakkında")
            val ver = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
            Text("Galeri $ver", color = Color.Gray)
        }
    }
    if (pinDialog) ChangePinDialog { pinDialog = false }
}

@Composable
private fun SettingTitle(t: String) {
    Spacer(Modifier.height(18.dp))
    Text(t, color = Mavi, fontWeight = FontWeight.Bold)
    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Color(0xFF2A2C31))
}

@Composable
private fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
private fun ChangePinDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var old by remember { mutableStateOf("") }
    var new1 by remember { mutableStateOf("") }
    val has = Store.hasPin(ctx)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (has) "PIN'i değiştir" else "PIN oluştur") },
        text = {
            Column {
                if (has) OutlinedTextField(old, { old = it.filter(Char::isDigit).take(4) }, label = { Text("Mevcut PIN") }, singleLine = true)
                OutlinedTextField(new1, { new1 = it.filter(Char::isDigit).take(4) }, label = { Text("Yeni PIN (4 hane)") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    has && !Store.checkPin(ctx, old) -> toast(ctx, "Mevcut PIN yanlış")
                    new1.length != 4 -> toast(ctx, "PIN 4 haneli olmalı")
                    else -> {
                        Store.setPin(ctx, new1); toast(ctx, "PIN kaydedildi"); onDismiss()
                    }
                }
            }) { Text("Kaydet") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } },
    )
}

// ======================= PIN kapısı =======================
@Composable
fun PinGate(onUnlocked: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val act = ctx as? FragmentActivity
    val hasPin = remember { Store.hasPin(ctx) }
    var entered by remember { mutableStateOf("") }
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val bioOk = remember {
        act != null && Store.useBiometric(ctx) &&
            BiometricManager.from(ctx).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
    }
    fun bio() {
        if (act == null) return
        val prompt = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onUnlocked()
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Gizli Albüm")
            .setSubtitle("Açmak için kimliğinizi doğrulayın")
            .setNegativeButtonText("PIN kullan")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(info)
    }
    LaunchedEffect(Unit) { if (hasPin && bioOk) bio() }

    fun onDigit(d: Char) {
        if (entered.length >= 4) return
        entered += d
        error = null
        if (entered.length == 4) {
            if (hasPin) {
                if (Store.checkPin(ctx, entered)) onUnlocked() else {
                    error = "PIN yanlış"; entered = ""
                }
            } else if (first == null) {
                first = entered; entered = ""
            } else if (first == entered) {
                Store.setPin(ctx, entered); toast(ctx, "PIN oluşturuldu"); onUnlocked()
            } else {
                error = "PIN'ler eşleşmedi, baştan girin"; first = null; entered = ""
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp).padding(top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth()) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") }
        }
        Icon(Icons.Filled.Lock, null, Modifier.size(56.dp), tint = Color(0xFFFFB74D))
        Spacer(Modifier.height(12.dp))
        Text(
            when {
                hasPin -> "Gizli Albüm PIN'i"
                first == null -> "Gizli Albüm için 4 haneli PIN belirleyin"
                else -> "PIN'i tekrar girin"
            },
            fontSize = 18.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(4) { i ->
                Box(
                    Modifier.size(16.dp).clip(CircleShape)
                        .background(if (i < entered.length) Mavi else Color.Transparent)
                        .border(2.dp, Mavi, CircleShape)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(error ?: " ", color = Color(0xFFEF5350))
        Spacer(Modifier.weight(1f))
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "B", "0", "<")
        keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                row.forEach { k ->
                    Box(
                        Modifier.size(72.dp).clip(CircleShape).background(Color(0xFF1E1F23)).clickable {
                            when (k) {
                                "<" -> entered = entered.dropLast(1)
                                "B" -> if (hasPin && bioOk) bio()
                                else -> onDigit(k[0])
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        when (k) {
                            "<" -> Icon(Icons.Filled.Backspace, "Sil")
                            "B" -> if (hasPin && bioOk) Icon(Icons.Filled.Fingerprint, "Parmak izi", tint = Mavi)
                            else -> Text(k, fontSize = 26.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ======================= Seçici (diğer uygulamalar için) =======================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickScreen(pick: PickRequest) {
    val ctx = LocalContext.current
    val act = ctx as Activity
    val items = remember(Gallery.all) {
        Gallery.all.filter { (it.isVideo && pick.videos) || (!it.isVideo && pick.images) }
    }
    val sel = remember { Selection() }
    fun finishWith(list: List<Media>) {
        if (list.isEmpty()) return
        val data = Intent().setData(list[0].uri)
        if (list.size > 1 || pick.multiple) {
            val clip = ClipData.newRawUri("", list[0].uri)
            list.drop(1).forEach { clip.addItem(ClipData.Item(it.uri)) }
            data.clipData = clip
        }
        data.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        act.setResult(Activity.RESULT_OK, data)
        act.finish()
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { act.finish() }) { Icon(Icons.Filled.Close, "Kapat") } },
                title = { Text(if (pick.multiple) "Seçin (${sel.keys.size})" else "Bir öğe seçin") },
                actions = {
                    if (pick.multiple && sel.active) {
                        Button(onClick = { finishWith(items.filter { sel.keys.contains(it.key) }) }) { Text("Tamam") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad)) {
            var cols by remember { mutableIntStateOf(Store.columns(ctx)) }
            MediaGrid(
                items = items, columns = cols, onColumns = { cols = it }, byMonth = false, sel = sel,
                onOpen = { i -> if (pick.multiple) sel.toggle(items[i].key) else finishWith(listOf(items[i])) },
            )
        }
    }
}
