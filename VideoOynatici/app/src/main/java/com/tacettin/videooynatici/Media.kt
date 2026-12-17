package com.tacettin.videooynatici

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.drawable.BitmapDrawable
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Galerideki bir fotoğraf ya da video. */
data class Media(
    val id: Long,
    val uri: Uri,
    val name: String,
    val isVideo: Boolean,
    val mime: String,
    val dateMs: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val bucket: String,
    val relPath: String,
    val expiresMs: Long = 0L,
    val hiddenFile: File? = null,
) {
    val key: String get() = uri.toString()
    val isHidden: Boolean get() = hiddenFile != null
    val isScreenshot: Boolean
        get() = relPath.contains("Screenshot", true) || bucket.contains("Screenshot", true) || bucket.contains("Ekran", true)
}

data class Album(val name: String, val relPath: String, val count: Int, val cover: Media, val latest: Long)

/** Küçük resim isteği: Android 10+ sistem önbelleğindeki küçük resmi kullanır (çok hızlı). */
data class Thumb(val uri: Uri)

class ThumbFetcher(private val data: Thumb, private val ctx: Context) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val bmp = if (Build.VERSION.SDK_INT >= 29)
            ctx.contentResolver.loadThumbnail(data.uri, android.util.Size(360, 360), null)
        else throw IOException("thumbnail")
        return DrawableResult(BitmapDrawable(ctx.resources, bmp), isSampled = true, dataSource = DataSource.DISK)
    }

    class Factory(private val ctx: Context) : Fetcher.Factory<Thumb> {
        override fun create(data: Thumb, options: Options, imageLoader: ImageLoader): Fetcher = ThumbFetcher(data, ctx)
    }
}

class ThumbKeyer : Keyer<Thumb> {
    override fun key(data: Thumb, options: Options): String = "thumb:" + data.uri
}

fun thumbModel(m: Media): Any = when {
    m.hiddenFile != null -> m.hiddenFile
    Build.VERSION.SDK_INT >= 29 -> Thumb(m.uri)
    else -> m.uri
}

// ---------------- MediaStore okuma ----------------
object MediaRepo {
    private fun collection(video: Boolean): Uri = if (video) {
        if (Build.VERSION.SDK_INT >= 29) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    } else {
        if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    }

    fun writeCollection(video: Boolean): Uri = if (Build.VERSION.SDK_INT >= 29) {
        if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    } else collection(video)

    fun load(ctx: Context, trashed: Boolean = false): List<Media> {
        if (trashed && Build.VERSION.SDK_INT < 30) return emptyList()
        val out = ArrayList<Media>()
        out += runCatching { query(ctx, false, trashed) }.getOrDefault(emptyList())
        out += runCatching { query(ctx, true, trashed) }.getOrDefault(emptyList())
        out.sortByDescending { it.dateMs }
        return out
    }

    private fun query(ctx: Context, video: Boolean, trashed: Boolean): List<Media> {
        val coll = collection(video)
        val proj = mutableListOf(
            "_id", "_display_name", "mime_type", "datetaken", "date_modified", "date_added",
            "_size", "width", "height", "bucket_display_name",
        )
        if (video) proj += "duration"
        if (Build.VERSION.SDK_INT >= 29) proj += "relative_path" else proj += "_data"
        if (Build.VERSION.SDK_INT >= 30) proj += "date_expires"
        val cr = ctx.contentResolver
        val cursor: Cursor? = if (Build.VERSION.SDK_INT >= 30) {
            val args = Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, if (trashed) MediaStore.MATCH_ONLY else MediaStore.MATCH_EXCLUDE)
                putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_EXCLUDE)
            }
            cr.query(coll, proj.toTypedArray(), args, null)
        } else cr.query(coll, proj.toTypedArray(), null, null, null)

        val list = ArrayList<Media>()
        cursor?.use { c ->
            fun idx(n: String) = c.getColumnIndex(n)
            val iId = idx("_id"); val iName = idx("_display_name"); val iMime = idx("mime_type")
            val iTaken = idx("datetaken"); val iMod = idx("date_modified"); val iAdd = idx("date_added")
            val iSize = idx("_size"); val iW = idx("width"); val iH = idx("height"); val iB = idx("bucket_display_name")
            val iDur = idx("duration"); val iRel = idx("relative_path"); val iData = idx("_data"); val iExp = idx("date_expires")
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val taken = if (iTaken >= 0) c.getLong(iTaken) else 0L
                val mod = if (iMod >= 0) c.getLong(iMod) else 0L
                val add = if (iAdd >= 0) c.getLong(iAdd) else 0L
                val date = when {
                    taken > 0 -> taken
                    mod > 0 -> mod * 1000
                    else -> add * 1000
                }
                val rel = when {
                    iRel >= 0 -> c.getString(iRel) ?: ""
                    iData >= 0 -> relFromData(c.getString(iData))
                    else -> ""
                }
                list += Media(
                    id = id,
                    uri = ContentUris.withAppendedId(coll, id),
                    name = c.getString(iName) ?: "?",
                    isVideo = video,
                    mime = (if (iMime >= 0) c.getString(iMime) else null) ?: if (video) "video/mp4" else "image/jpeg",
                    dateMs = date,
                    size = if (iSize >= 0) c.getLong(iSize) else 0L,
                    width = if (iW >= 0) c.getInt(iW) else 0,
                    height = if (iH >= 0) c.getInt(iH) else 0,
                    durationMs = if (iDur >= 0) c.getLong(iDur) else 0L,
                    bucket = (if (iB >= 0) c.getString(iB) else null) ?: rel.trimEnd('/').substringAfterLast('/').ifEmpty { "Diğer" },
                    relPath = rel,
                    expiresMs = if (iExp >= 0) c.getLong(iExp) * 1000 else 0L,
                )
            }
        }
        return list
    }

    private fun relFromData(data: String?): String {
        if (data == null) return ""
        val root = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/') + "/"
        val parent = data.substringBeforeLast('/') + "/"
        return if (parent.startsWith(root)) parent.removePrefix(root) else parent
    }

    fun fromUri(ctx: Context, uri: Uri, type: String?): Media {
        val mime = type ?: ctx.contentResolver.getType(uri) ?: "image/*"
        return Media(
            id = 0, uri = uri, name = displayName(ctx, uri), isVideo = mime.startsWith("video"), mime = mime,
            dateMs = 0, size = 0, width = 0, height = 0, durationMs = 0, bucket = "", relPath = "",
        )
    }

    /** Yeni bir medya dosyası oluşturur (kopyalama, gizliden çıkarma). */
    fun insert(
        ctx: Context, open: () -> InputStream, name: String, mime: String, isVideo: Boolean,
        relPath: String, dateMs: Long,
    ): Uri {
        val folderName = relPath.trimEnd('/').substringAfterLast('/').ifEmpty { "Galeri" }
        return try {
            insertAt(ctx, open, name, mime, isVideo, relPath, dateMs)
        } catch (e: IllegalArgumentException) {
            // Örn. fotoğraf Movies klasörüne konamaz -> Pictures altına
            insertAt(ctx, open, name, mime, isVideo, "Pictures/$folderName/", dateMs)
        }
    }

    private fun insertAt(
        ctx: Context, open: () -> InputStream, name: String, mime: String, isVideo: Boolean,
        relPath: String, dateMs: Long,
    ): Uri {
        val rel = relPath.ifBlank { if (isVideo) "Movies/Galeri/" else "Pictures/Galeri/" }.let { if (it.endsWith("/")) it else "$it/" }
        val cr = ctx.contentResolver
        return if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
                if (dateMs > 0) put(MediaStore.MediaColumns.DATE_TAKEN, dateMs)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = cr.insert(writeCollection(isVideo), v) ?: throw IOException("Kayıt oluşturulamadı")
            try {
                val os = cr.openOutputStream(uri) ?: throw IOException("Dosya açılamadı")
                os.use { o -> open().use { it.copyTo(o) } }
            } catch (e: Exception) {
                cr.delete(uri, null, null); throw e
            }
            v.clear(); v.put(MediaStore.MediaColumns.IS_PENDING, 0)
            cr.update(uri, v, null, null)
            uri
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStorageDirectory(), rel)
            dir.mkdirs()
            var f = File(dir, name)
            var i = 1
            while (f.exists()) {
                f = File(dir, name.substringBeforeLast('.') + "_" + i + "." + name.substringAfterLast('.', "jpg")); i++
            }
            f.outputStream().use { o -> open().use { it.copyTo(o) } }
            MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), arrayOf(mime), null)
            Uri.fromFile(f)
        }
    }
}

// ---------------- Kalıcı ayarlar ----------------
object Store {
    private fun p(ctx: Context) = ctx.getSharedPreferences("galeri", Context.MODE_PRIVATE)

    fun favorites(ctx: Context): Set<String> = p(ctx).getStringSet("favoriler", emptySet())!!.toSet()
    fun saveFavorites(ctx: Context, s: Set<String>) = p(ctx).edit().putStringSet("favoriler", s).apply()

    fun columns(ctx: Context): Int = p(ctx).getInt("sutun", 4)
    fun setColumns(ctx: Context, n: Int) = p(ctx).edit().putInt("sutun", n).apply()

    fun groupByMonth(ctx: Context): Boolean = p(ctx).getBoolean("ay_grup", false)
    fun setGroupByMonth(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("ay_grup", v).apply()

    fun hasPin(ctx: Context): Boolean = p(ctx).contains("pin")
    fun setPin(ctx: Context, pin: String) = p(ctx).edit().putString("pin", hash(pin)).apply()
    fun checkPin(ctx: Context, pin: String): Boolean = p(ctx).getString("pin", null) == hash(pin)

    fun useBiometric(ctx: Context): Boolean = p(ctx).getBoolean("biyometrik", true)
    fun setUseBiometric(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("biyometrik", v).apply()

    private fun hash(pin: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(("galeri-tuz:" + pin).toByteArray())
        return d.joinToString("") { "%02x".format(it) }
    }
}

/** Gizli albüm: dosyalar uygulamanın özel klasörüne taşınır, diğer galeriler göremez. */
object HiddenStore {
    private fun dir(ctx: Context) = File(ctx.filesDir, "gizli").apply { mkdirs() }
    private fun meta(ctx: Context) = ctx.getSharedPreferences("gizli_meta", Context.MODE_PRIVATE)

    fun list(ctx: Context): List<Media> {
        val mp = meta(ctx)
        return (dir(ctx).listFiles() ?: emptyArray()).filter { it.isFile }.map { f ->
            val j = runCatching { JSONObject(mp.getString(f.name, "{}")!!) }.getOrDefault(JSONObject())
            val isVideo = j.optBoolean("v", f.name.endsWith(".mp4", true))
            Media(
                id = f.name.hashCode().toLong(),
                uri = Uri.fromFile(f),
                name = j.optString("n", f.name),
                isVideo = isVideo,
                mime = j.optString("m", if (isVideo) "video/mp4" else "image/jpeg"),
                dateMs = j.optLong("d", f.lastModified()),
                size = f.length(),
                width = 0, height = 0,
                durationMs = j.optLong("t", 0L),
                bucket = "Gizli",
                relPath = j.optString("p", ""),
                hiddenFile = f,
            )
        }.sortedByDescending { it.dateMs }
    }

    fun add(ctx: Context, m: Media): File {
        val safe = m.name.replace(Regex("""[\\/:*?"<>|]"""), "_")
        val f = File(dir(ctx), "${System.currentTimeMillis()}_$safe")
        val input = ctx.contentResolver.openInputStream(m.uri) ?: throw IOException("Okunamadı")
        try {
            input.use { i -> f.outputStream().use { i.copyTo(it) } }
        } catch (e: Exception) {
            f.delete(); throw e
        }
        val j = JSONObject().put("n", m.name).put("p", m.relPath).put("v", m.isVideo)
            .put("d", m.dateMs).put("m", m.mime).put("t", m.durationMs)
        meta(ctx).edit().putString(f.name, j.toString()).apply()
        return f
    }

    fun remove(ctx: Context, f: File) {
        f.delete()
        meta(ctx).edit().remove(f.name).apply()
    }
}

/** Uygulama genelindeki galeri durumu. */
object Gallery {
    var all by mutableStateOf<List<Media>>(emptyList())
    var trash by mutableStateOf<List<Media>>(emptyList())
    var hidden by mutableStateOf<List<Media>>(emptyList())
    var favorites by mutableStateOf<Set<String>>(emptySet())
    var loaded by mutableStateOf(false)
    var hiddenUnlocked by mutableStateOf(false)

    suspend fun reload(ctx: Context) {
        val app = ctx.applicationContext
        val a = withContext(Dispatchers.IO) { MediaRepo.load(app) }
        val t = withContext(Dispatchers.IO) { MediaRepo.load(app, trashed = true) }
        val h = withContext(Dispatchers.IO) { runCatching { HiddenStore.list(app) }.getOrDefault(emptyList()) }
        all = a; trash = t; hidden = h
        favorites = Store.favorites(app)
        loaded = true
    }

    fun isFav(m: Media) = favorites.contains(m.key)

    fun setFavorite(ctx: Context, items: List<Media>, fav: Boolean) {
        val s = favorites.toMutableSet()
        items.forEach { if (fav) s.add(it.key) else s.remove(it.key) }
        favorites = s
        Store.saveFavorites(ctx, s)
    }

    fun albums(): List<Album> {
        return all.groupBy { it.relPath }.map { (rel, l) ->
            Album(l.first().bucket, rel, l.size, l.first(), l.first().dateMs)
        }.sortedWith(compareBy<Album>({
            when {
                it.relPath.contains("DCIM/Camera", true) -> 0
                it.relPath.contains("Screenshot", true) -> 1
                else -> 2
            }
        }, { -it.latest }))
    }
}

// ---------------- Tarih ----------------
private val TR = Locale("tr", "TR")

fun dayKey(ms: Long, month: Boolean): String {
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    return if (month) "${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH)}"
    else "${c.get(Calendar.YEAR)}-${c.get(Calendar.DAY_OF_YEAR)}"
}

fun dayLabel(ms: Long, month: Boolean): String {
    if (ms <= 0) return "Tarihsiz"
    if (month) return SimpleDateFormat("MMMM yyyy", TR).format(Date(ms)).replaceFirstChar { it.uppercase(TR) }
    val now = Calendar.getInstance()
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    val sameYear = now.get(Calendar.YEAR) == c.get(Calendar.YEAR)
    if (sameYear && now.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR)) return "Bugün"
    now.add(Calendar.DAY_OF_YEAR, -1)
    if (now.get(Calendar.YEAR) == c.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR)) return "Dün"
    return SimpleDateFormat(if (sameYear) "d MMMM, EEEE" else "d MMMM yyyy, EEEE", TR).format(Date(ms))
}

fun fullDate(ms: Long): String = if (ms <= 0) "-" else SimpleDateFormat("d MMMM yyyy, EEEE HH:mm", TR).format(Date(ms))

fun sizeText(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576 -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024 -> String.format(Locale.US, "%d KB", bytes / 1024)
    else -> "$bytes B"
}

/** "Geçmiş yıllarda bugün" */
fun onThisDay(all: List<Media>): List<Media> {
    val now = Calendar.getInstance()
    val y = now.get(Calendar.YEAR); val m = now.get(Calendar.MONTH); val d = now.get(Calendar.DAY_OF_MONTH)
    val c = Calendar.getInstance()
    return all.filter {
        if (it.dateMs <= 0) return@filter false
        c.timeInMillis = it.dateMs
        c.get(Calendar.YEAR) < y && c.get(Calendar.MONTH) == m && c.get(Calendar.DAY_OF_MONTH) == d
    }
}

fun mediaContentResolver(ctx: Context): ContentResolver = ctx.contentResolver
