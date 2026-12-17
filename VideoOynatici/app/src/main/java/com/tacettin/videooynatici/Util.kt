package com.tacettin.videooynatici

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.core.content.FileProvider
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import java.io.File
import java.io.IOException
import java.util.Locale

class App : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components {
                add(ThumbFetcher.Factory(this@App))
                add(ThumbKeyer())
                add(VideoFrameDecoder.Factory())
                if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory())
            }
            .crossfade(true)
            .build()
}

// ---------- Tema ----------
val Mavi = Color(0xFF3D8BFF)

private val KoyuTema = darkColorScheme(
    primary = Mavi,
    onPrimary = Color.White,
    secondary = Color(0xFF7FB2FF),
    background = Color(0xFF0E0F11),
    surface = Color(0xFF16171A),
    surfaceVariant = Color(0xFF24262B),
    onBackground = Color(0xFFE8EAED),
    onSurface = Color(0xFFE8EAED),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = KoyuTema, content = content)
}

private val SegmentRenkleri = listOf(
    Color(0xFF4FC3F7), Color(0xFFFFB74D), Color(0xFF81C784),
    Color(0xFFF06292), Color(0xFFBA68C8), Color(0xFFFFF176),
)

fun segColor(i: Int): Color = SegmentRenkleri[i % SegmentRenkleri.size]

// ---------- Zaman ----------
fun formatTime(ms: Long, tenths: Boolean = false): String {
    val safe = if (ms < 0) 0 else ms
    val totalSec = safe / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    val base = if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
    return if (tenths) base + "." + ((safe % 1000) / 100) else base
}

fun secText(ms: Long): String = String.format(Locale.US, "%.1f", ms / 1000.0)

fun fmtSpeed(s: Float): String {
    var t = String.format(Locale.US, "%.2f", s).trimEnd('0')
    if (t.endsWith(".")) t += "0"
    return t
}

/** "65", "1:05", "1:05.5", "1:02:03" -> milisaniye */
fun parseTime(raw: String): Long? {
    val s = raw.trim()
    if (s.isEmpty()) return null
    val parts = s.split(':')
    if (parts.size > 3) return null
    var total = 0.0
    for (p in parts) {
        val v = p.trim().toDoubleOrNull() ?: return null
        if (v < 0) return null
        total = total * 60 + v
    }
    return (total * 1000).toLong()
}

/** "0-10, 32-45" veya "1:05-1:20; 2:00-2:30" -> aralık listesi (ms). Ondalık için nokta kullanılır. */
fun parseRanges(text: String): List<Pair<Long, Long>> {
    val rx = Regex("""(\d+(?:[:.]\d+)*)\s*[-–—]\s*(\d+(?:[:.]\d+)*)""")
    return rx.findAll(text).mapNotNull { m ->
        val a = parseTime(m.groupValues[1]) ?: return@mapNotNull null
        val b = parseTime(m.groupValues[2]) ?: return@mapNotNull null
        if (a == b) null else Pair(minOf(a, b), maxOf(a, b))
    }.toList()
}

// ---------- Yardımcılar ----------
fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

fun displayName(ctx: Context, uri: Uri): String {
    try {
        if (uri.scheme == "content") {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getString(0)
                    if (!n.isNullOrBlank()) return n
                }
            }
        }
    } catch (_: Exception) {
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "Video"
}

fun openPlayer(ctx: Context, uris: List<Uri>, names: List<String>, index: Int) {
    var from = 0
    var to = uris.size
    if (uris.size > 300) {
        from = (index - 150).coerceAtLeast(0)
        to = (from + 300).coerceAtMost(uris.size)
    }
    val i = Intent(ctx, PlayerActivity::class.java)
        .putStringArrayListExtra(PlayerActivity.EXTRA_URIS, ArrayList(uris.subList(from, to).map { it.toString() }))
        .putStringArrayListExtra(PlayerActivity.EXTRA_NAMES, ArrayList(names.subList(from, to)))
        .putExtra(PlayerActivity.EXTRA_INDEX, index - from)
    ctx.startActivity(i)
}

fun openEditor(ctx: Context, uri: Uri, name: String, positionMs: Long) {
    val i = Intent(ctx, EditorActivity::class.java)
        .setData(uri)
        .putExtra(EditorActivity.EXTRA_NAME, name)
        .putExtra(EditorActivity.EXTRA_POS, positionMs)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(i)
}

fun shareVideo(ctx: Context, uri: Uri) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("video/*")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Videoyu paylaş"))
}

// ---------- Ayarlar ----------
class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)

    var speed: Float
        get() = p.getFloat("hiz", 1f)
        set(v) = p.edit().putFloat("hiz", v).apply()

    fun resume(key: String): Long = p.getLong("pos_$key", 0L)

    fun saveResume(key: String, pos: Long, dur: Long) {
        val e = p.edit()
        val nearEnd = dur > 0 && pos > dur - 5000
        if (pos < 5000 || nearEnd) e.remove("pos_$key") else e.putLong("pos_$key", pos)
        e.apply()
    }
}

// ---------- Galeriye kaydetme ----------
object VideoSaver {
    fun save(ctx: Context, src: File, wantedName: String): Uri {
        var name = wantedName.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifEmpty { "video" }
        if (!name.lowercase(Locale.ROOT).endsWith(".mp4")) name += ".mp4"
        return if (Build.VERSION.SDK_INT >= 29) {
            val resolver = ctx.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/VideoOynatici")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values
            ) ?: throw IOException("Galeride kayıt oluşturulamadı")
            try {
                val out = resolver.openOutputStream(uri) ?: throw IOException("Dosya açılamadı")
                out.use { o -> src.inputStream().use { it.copyTo(o) } }
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "VideoOynatici")
            dir.mkdirs()
            var f = File(dir, name)
            var i = 1
            while (f.exists()) {
                f = File(dir, name.removeSuffix(".mp4") + "_" + i + ".mp4"); i++
            }
            src.copyTo(f)
            MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), arrayOf("video/mp4"), null)
            FileProvider.getUriForFile(ctx, ctx.packageName + ".dosyalar", f)
        }
    }
}
