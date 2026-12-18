package com.tacettin.stoksayim

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

const val MIME_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
const val MIME_CSV = "text/csv"

data class DisaAyar(val excel: Boolean = true, val ekSutunlar: Boolean = true, val birlestir: Boolean = true)

object Disa {

    fun dosyaAdi(s: Sayim, excel: Boolean): String {
        val tarih = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(s.tarih))
        val ad = s.ad.map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")
            .replace(Regex("_+"), "_").trim('_').ifEmpty { "Sayim" }
        return "Sayim_${ad}_$tarih." + if (excel) "xlsx" else "csv"
    }

    /** Aynı özellikteki satırları tek satırda toplar. */
    private fun kalemler(s: Sayim, birlestir: Boolean): List<Kalem> {
        if (!birlestir) return s.kalemler
        val sonuc = mutableListOf<Kalem>()
        s.kalemler.forEach { k ->
            val i = sonuc.indexOfFirst { ayniKalem(it.alan, k.alan) }
            if (i < 0) sonuc += k
            else {
                val e = sonuc[i]
                val top = (sayi(e.miktar) ?: 0.0) + (sayi(k.miktar) ?: 0.0)
                val kod = e.d("stokKodu").ifEmpty { k.d("stokKodu") }
                val not = listOf(e.d("note"), k.d("note")).filter { it.isNotEmpty() }.distinct().joinToString(" / ")
                sonuc[i] = e.copy(miktar = bicim(top), alan = e.alan + mapOf("stokKodu" to kod, "note" to not))
            }
        }
        return sonuc
    }

    private fun tablo(s: Sayim, a: DisaAyar): Pair<List<String>, List<List<Any>>> {
        val basliklar = mutableListOf(MIKTAR_BASLIK)
        basliklar += ALANLAR.map { it.baslik }
        if (a.ekSutunlar) {
            basliklar += EK_ALANLAR[0].baslik
            basliklar += IFS_TANIM_BASLIK
            basliklar += EK_ALANLAR.drop(1).map { it.baslik }
        }
        val satirlar = kalemler(s, a.birlestir).map { k ->
            val r = mutableListOf<Any>(sayi(k.miktar) ?: k.miktar)
            ALANLAR.forEach { r += k.d(it.key) }
            if (a.ekSutunlar) {
                r += k.birim
                r += ifsTanim(k.alan)
                EK_ALANLAR.drop(1).forEach { r += k.d(it.key) }
            }
            r
        }
        return basliklar to satirlar
    }

    fun yaz(out: OutputStream, s: Sayim, a: DisaAyar) {
        val (b, r) = tablo(s, a)
        if (a.excel) Xlsx.yaz(out, s.ad.ifEmpty { "Sayim" }, b, r) else csv(out, b, r)
    }

    private fun csv(out: OutputStream, b: List<String>, r: List<List<Any>>) {
        fun hucre(v: Any): String {
            val t = when (v) { is Double -> bicim(v); else -> v.toString() }
            return if (t.any { it == ';' || it == '"' || it == '\n' }) "\"" + t.replace("\"", "\"\"") + "\"" else t
        }
        val sb = StringBuilder("\uFEFF") // Excel Türkçe karakterleri doğru açsın
        sb.append(b.joinToString(";") { hucre(it) }).append("\r\n")
        r.forEach { row -> sb.append(row.joinToString(";") { hucre(it) }).append("\r\n") }
        out.write(sb.toString().toByteArray(Charsets.UTF_8))
    }

    fun paylas(ctx: Context, s: Sayim, a: DisaAyar) {
        val klasor = File(ctx.cacheDir, "disa").apply { mkdirs() }
        klasor.listFiles()?.forEach { it.delete() }
        val f = File(klasor, dosyaAdi(s, a.excel))
        f.outputStream().use { yaz(it, s, a) }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".dosyalar", f)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = if (a.excel) MIME_XLSX else MIME_CSV
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, f.nameWithoutExtension)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, "Sayımı paylaş"))
    }
}

/** Ek kütüphane gerektirmeyen küçük .xlsx yazıcı. */
object Xlsx {
    private const val NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val NS_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"

    private fun esc(s: String) = buildString {
        s.forEach { c ->
            when {
                c == '&' -> append("&amp;")
                c == '<' -> append("&lt;")
                c == '>' -> append("&gt;")
                c == '"' -> append("&quot;")
                c < ' ' && c != '\t' && c != '\n' && c != '\r' -> {}
                else -> append(c)
            }
        }
    }

    private fun sutun(i: Int): String {
        var n = i + 1
        val sb = StringBuilder()
        while (n > 0) { val m = (n - 1) % 26; sb.insert(0, ('A' + m)); n = (n - 1) / 26 }
        return sb.toString()
    }

    private fun sayfaAdi(s: String): String =
        s.filterNot { it in "[]:*?/\\'" }.take(31).trim().ifEmpty { "Sayim" }

    fun yaz(out: OutputStream, ad: String, basliklar: List<String>, satirlar: List<List<Any>>) {
        val z = ZipOutputStream(out)
        fun put(name: String, s: String) {
            z.putNextEntry(ZipEntry(name)); z.write(s.toByteArray(Charsets.UTF_8)); z.closeEntry()
        }
        put("[Content_Types].xml", HEAD +
            "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
            "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" +
            "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>" +
            "</Types>")
        put("_rels/.rels", HEAD +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"$NS_R/officeDocument\" Target=\"xl/workbook.xml\"/>" +
            "</Relationships>")
        put("xl/workbook.xml", HEAD +
            "<workbook xmlns=\"$NS\" xmlns:r=\"$NS_R\"><sheets>" +
            "<sheet name=\"${esc(sayfaAdi(ad))}\" sheetId=\"1\" r:id=\"rId1\"/>" +
            "</sheets></workbook>")
        put("xl/_rels/workbook.xml.rels", HEAD +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"$NS_R/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
            "<Relationship Id=\"rId2\" Type=\"$NS_R/styles\" Target=\"styles.xml\"/>" +
            "</Relationships>")
        put("xl/styles.xml", HEAD +
            "<styleSheet xmlns=\"$NS\">" +
            "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font>" +
            "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
            "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>" +
            "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFD9D9D9\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>" +
            "<borders count=\"2\"><border><left/><right/><top/><bottom/><diagonal/></border>" +
            "<border><left style=\"thin\"><color auto=\"1\"/></left><right style=\"thin\"><color auto=\"1\"/></right>" +
            "<top style=\"thin\"><color auto=\"1\"/></top><bottom style=\"thin\"><color auto=\"1\"/></bottom><diagonal/></border></borders>" +
            "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
            "<cellXfs count=\"3\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +
            "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\"/>" +
            "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\"/></cellXfs>" +
            "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>" +
            "</styleSheet>")

        val sb = StringBuilder(HEAD)
        sb.append("<worksheet xmlns=\"$NS\" xmlns:r=\"$NS_R\">")
        sb.append("<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>")
        sb.append("<cols>")
        basliklar.forEachIndexed { i, b ->
            val enUzun = (satirlar.maxOfOrNull { r -> r.getOrNull(i)?.let { if (it is Double) bicim(it) else it.toString() }?.length ?: 0 } ?: 0)
            val w = maxOf(b.length, enUzun).coerceIn(6, 60) + 2
            sb.append("<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"$w\" customWidth=\"1\"/>")
        }
        sb.append("</cols><sheetData>")
        fun satir(no: Int, hucreler: List<Any>, stil: Int) {
            sb.append("<row r=\"$no\">")
            hucreler.forEachIndexed { i, v ->
                val ref = sutun(i) + no
                when (v) {
                    is Double -> sb.append("<c r=\"$ref\" s=\"$stil\"><v>${if (v == Math.floor(v)) v.toLong().toString() else v.toString()}</v></c>")
                    else -> {
                        val t = v.toString()
                        if (t.isEmpty()) sb.append("<c r=\"$ref\" s=\"$stil\"/>")
                        else sb.append("<c r=\"$ref\" s=\"$stil\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(t)}</t></is></c>")
                    }
                }
            }
            sb.append("</row>")
        }
        satir(1, basliklar, 1)
        satirlar.forEachIndexed { i, r -> satir(i + 2, r, 2) }
        sb.append("</sheetData></worksheet>")
        put("xl/worksheets/sheet1.xml", sb.toString())
        z.finish()
        z.flush()
    }
}
