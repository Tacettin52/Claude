package com.tacettin.videooynatici

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Paylaş, sil, çöp, gizle, taşı… tüm medya işlemleri. */
class MediaActions(
    private val ctx: Context,
    private val scope: CoroutineScope,
    private val ask: (IntentSender, (Boolean) -> Unit) -> Unit,
) {
    val trashSupported = Build.VERSION.SDK_INT >= 30
    private val cr get() = ctx.contentResolver

    private fun reload() {
        scope.launch { Gallery.reload(ctx) }
    }

    fun shareUri(m: Media): Uri = m.hiddenFile?.let {
        FileProvider.getUriForFile(ctx, ctx.packageName + ".dosyalar", it)
    } ?: m.uri

    fun share(items: List<Media>) {
        if (items.isEmpty()) return
        val uris = items.map { shareUri(it) }
        val type = when {
            items.all { it.isVideo } -> "video/*"
            items.none { it.isVideo } -> "image/*"
            else -> "*/*"
        }
        val i = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).setType(type).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        val clip = ClipData.newRawUri("", uris[0])
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        i.clipData = clip
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, "Paylaş"))
    }

    fun toggleFavorite(items: List<Media>) {
        val makeFav = !items.all { Gallery.isFav(it) }
        Gallery.setFavorite(ctx, items, makeFav)
        toast(ctx, if (makeFav) "Favorilere eklendi" else "Favorilerden çıkarıldı")
    }

    /** Çöp kutusuna taşı (Android 11+). */
    fun trash(items: List<Media>, done: () -> Unit = {}) {
        val list = items.filter { !it.isHidden }
        if (list.isEmpty()) return
        if (!trashSupported) {
            deleteForever(list, done); return
        }
        val pi = runCatching { MediaStore.createTrashRequest(cr, list.map { it.uri }, true) }.getOrElse {
            toast(ctx, "Bu öğe buradan silinemiyor (galeri dışı bir kaynaktan açılmış)"); return
        }
        ask(pi.intentSender) { ok ->
            if (ok) {
                toast(ctx, "${list.size} öğe çöp kutusuna taşındı"); reload(); done()
            }
        }
    }

    fun restore(items: List<Media>, done: () -> Unit = {}) {
        if (items.isEmpty() || !trashSupported) return
        val pi = MediaStore.createTrashRequest(cr, items.map { it.uri }, false)
        ask(pi.intentSender) { ok ->
            if (ok) {
                toast(ctx, "${items.size} öğe geri yüklendi"); reload(); done()
            }
        }
    }

    fun deleteForever(items: List<Media>, done: () -> Unit = {}) {
        if (items.isEmpty()) return
        val hidden = items.filter { it.isHidden }
        val normal = items.filter { !it.isHidden }
        hidden.forEach { HiddenStore.remove(ctx, it.hiddenFile!!) }
        if (normal.isEmpty()) {
            toast(ctx, "${hidden.size} öğe kalıcı olarak silindi"); reload(); done(); return
        }
        if (Build.VERSION.SDK_INT >= 30) {
            val pi = runCatching { MediaStore.createDeleteRequest(cr, normal.map { it.uri }) }.getOrElse {
                toast(ctx, "Bu öğe buradan silinemiyor"); return
            }
            ask(pi.intentSender) { ok ->
                if (ok) {
                    toast(ctx, "${items.size} öğe kalıcı olarak silindi"); reload(); done()
                }
            }
        } else {
            scope.launch {
                val n = withContext(Dispatchers.IO) { normal.count { runCatching { cr.delete(it.uri, null, null) > 0 }.getOrDefault(false) } }
                toast(ctx, "$n öğe silindi"); Gallery.reload(ctx); done()
            }
        }
    }

    /** Gizli albüme taşı: kopyala, sonra orijinali sil. */
    fun hide(items: List<Media>, done: () -> Unit = {}) {
        val list = items.filter { !it.isHidden }
        if (list.isEmpty()) return
        scope.launch {
            val copied = withContext(Dispatchers.IO) {
                list.mapNotNull { m -> runCatching { HiddenStore.add(ctx, m) }.getOrNull()?.let { m to it } }
            }
            if (copied.isEmpty()) {
                toast(ctx, "Gizlenemedi"); return@launch
            }
            val finish: (Boolean) -> Unit = { ok ->
                if (!ok) copied.forEach { HiddenStore.remove(ctx, it.second) }
                scope.launch {
                    Gallery.reload(ctx)
                    if (ok) {
                        toast(ctx, "${copied.size} öğe gizli albüme taşındı"); done()
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= 30) {
                ask(MediaStore.createDeleteRequest(cr, copied.map { it.first.uri }).intentSender, finish)
            } else {
                withContext(Dispatchers.IO) { copied.forEach { runCatching { cr.delete(it.first.uri, null, null) } } }
                finish(true)
            }
        }
    }

    fun unhide(items: List<Media>, done: () -> Unit = {}) {
        val list = items.filter { it.isHidden }
        if (list.isEmpty()) return
        scope.launch {
            val n = withContext(Dispatchers.IO) {
                list.count { m ->
                    runCatching {
                        val f = m.hiddenFile!!
                        MediaRepo.insert(ctx, { f.inputStream() }, m.name, m.mime, m.isVideo, m.relPath, m.dateMs)
                        HiddenStore.remove(ctx, f)
                    }.isSuccess
                }
            }
            toast(ctx, "$n öğe galeriye geri döndü")
            Gallery.reload(ctx); done()
        }
    }

    fun copyTo(items: List<Media>, relPath: String, done: () -> Unit = {}) {
        if (items.isEmpty()) return
        scope.launch {
            val n = withContext(Dispatchers.IO) {
                items.count { m ->
                    runCatching {
                        MediaRepo.insert(
                            ctx, { cr.openInputStream(m.uri) ?: throw java.io.IOException() },
                            m.name, m.mime, m.isVideo, relPath, m.dateMs,
                        )
                    }.isSuccess
                }
            }
            toast(ctx, "$n öğe kopyalandı")
            Gallery.reload(ctx); done()
        }
    }

    fun moveTo(items: List<Media>, relPath: String, done: () -> Unit = {}) {
        val list = items.filter { !it.isHidden && it.relPath != relPath }
        if (list.isEmpty()) return
        if (Build.VERSION.SDK_INT < 30) {
            // Eski sürümlerde: kopyala + sil
            scope.launch {
                withContext(Dispatchers.IO) {
                    list.forEach { m ->
                        runCatching {
                            MediaRepo.insert(ctx, { cr.openInputStream(m.uri)!! }, m.name, m.mime, m.isVideo, relPath, m.dateMs)
                            cr.delete(m.uri, null, null)
                        }
                    }
                }
                Gallery.reload(ctx); done()
            }
            return
        }
        ask(MediaStore.createWriteRequest(cr, list.map { it.uri }).intentSender) { ok ->
            if (ok) scope.launch {
                var failed = 0
                withContext(Dispatchers.IO) {
                    list.forEach { m ->
                        val v = ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, relPath) }
                        val r = runCatching { cr.update(m.uri, v, null, null) }.getOrDefault(0)
                        if (r <= 0) failed++
                    }
                }
                toast(ctx, if (failed == 0) "${list.size} öğe taşındı" else "${list.size - failed} taşındı, $failed taşınamadı")
                Gallery.reload(ctx); done()
            }
        }
    }

    fun rename(m: Media, newBase: String, done: (String) -> Unit = {}) {
        val ext = m.name.substringAfterLast('.', "")
        val clean = newBase.trim().replace(Regex("""[\\/:*?"<>|]"""), "_")
        if (clean.isEmpty()) return
        val newName = if (ext.isNotEmpty()) "$clean.$ext" else clean
        if (Build.VERSION.SDK_INT < 30 || m.isHidden) {
            toast(ctx, "Bu öğe yeniden adlandırılamıyor"); return
        }
        ask(MediaStore.createWriteRequest(cr, listOf(m.uri)).intentSender) { ok ->
            if (ok) scope.launch {
                val r = withContext(Dispatchers.IO) {
                    val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, newName) }
                    runCatching { cr.update(m.uri, v, null, null) }.getOrDefault(0)
                }
                if (r > 0) {
                    toast(ctx, "Yeniden adlandırıldı"); done(newName)
                } else toast(ctx, "Yeniden adlandırılamadı")
                Gallery.reload(ctx)
            }
        }
    }

    fun edit(m: Media) {
        if (m.isVideo) {
            openEditor(ctx, shareUri(m), m.name, 0L); return
        }
        val i = Intent(Intent.ACTION_EDIT).setDataAndType(shareUri(m), m.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        runCatching { ctx.startActivity(Intent.createChooser(i, "Düzenle")) }
            .onFailure { toast(ctx, "Düzenleme uygulaması bulunamadı") }
    }

    fun setAs(m: Media) {
        val i = Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(shareUri(m), m.mime)
            .putExtra("mimeType", m.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { ctx.startActivity(Intent.createChooser(i, "Farklı ayarla")) }
    }

    fun openWith(m: Media) {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(shareUri(m), m.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { ctx.startActivity(Intent.createChooser(i, "Birlikte aç")) }
    }
}

@Composable
fun rememberMediaActions(): MediaActions {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pending = remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val cb = pending.value
        pending.value = null
        cb?.invoke(r.resultCode == Activity.RESULT_OK)
    }
    return remember {
        MediaActions(ctx, scope) { sender, cb ->
            pending.value = cb
            launcher.launch(IntentSenderRequest.Builder(sender).build())
        }
    }
}

/** Albüm seçme penceresi (kopyala / taşı için). */
@Composable
fun AlbumPickerDialog(title: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var newMode by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    val albums = remember { Gallery.albums() }
    if (newMode) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Yeni albüm") },
            text = {
                OutlinedTextField(newName, { newName = it }, label = { Text("Albüm adı") }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = newName.trim().replace(Regex("""[\\/:*?"<>|]"""), "_")
                    if (n.isNotEmpty()) onPick("Pictures/$n/")
                }) { Text("Tamam") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clickable { newMode = true }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.CreateNewFolder, null, Modifier.size(44.dp), tint = Mavi)
                        Spacer(Modifier.width(12.dp))
                        Text("Yeni albüm…", color = Mavi)
                    }
                }
                items(albums) { a ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(a.relPath) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = thumbModel(a.cover), contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${a.count} öğe", fontSize = 12.sp, color = Color.Gray)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } },
    )
}

@Composable
fun RenameDialog(m: Media, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var t by remember { mutableStateOf(m.name.substringBeforeLast('.')) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Yeniden adlandır") },
        text = { OutlinedTextField(t, { t = it }, singleLine = true, label = { Text("Yeni ad") }) },
        confirmButton = { TextButton(onClick = { onDone(t) }) { Text("Tamam") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm, color = Color(0xFFEF5350)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } },
    )
}
