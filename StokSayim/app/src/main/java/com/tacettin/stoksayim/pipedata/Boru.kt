package com.tacettin.stoksayim.pipedata

import java.util.Locale
import kotlin.math.PI

/**
 * Boru / fitting referans verileri (ASME B36.10M, B36.19M, B16.9, B16.5).
 * Değerler standart tablolardan alınmıştır; kontrollü dokümanla teyit edilmelidir.
 */

data class Cetvel(val etiket: String, val et: Double)

data class BoruOlcu(
    val nps: String,
    val npsInch: Double,
    val od: Double,          // dış çap, mm
    val cetveller: List<Cetvel>,
)

/** "etiket:et,etiket:et" biçimini ayrıştırır. */
private fun c(spec: String): List<Cetvel> =
    spec.split(',').map {
        val i = it.lastIndexOf(':')
        Cetvel(it.substring(0, i).trim(), it.substring(i + 1).trim().toDouble())
    }

val BORULAR: List<BoruOlcu> = listOf(
    BoruOlcu("1/2", 0.5, 21.3, c("5S:1.65,10S:2.11,STD (40):2.77,XS (80):3.73,160:4.78,XXS:7.47")),
    BoruOlcu("3/4", 0.75, 26.7, c("5S:1.65,10S:2.11,STD (40):2.87,XS (80):3.91,160:5.56,XXS:7.82")),
    BoruOlcu("1", 1.0, 33.4, c("5S:1.65,10S:2.77,STD (40):3.38,XS (80):4.55,160:6.35,XXS:9.09")),
    BoruOlcu("1 1/4", 1.25, 42.2, c("5S:1.65,10S:2.77,STD (40):3.56,XS (80):4.85,160:6.35,XXS:9.70")),
    BoruOlcu("1 1/2", 1.5, 48.3, c("5S:1.65,10S:2.77,STD (40):3.68,XS (80):5.08,160:7.14,XXS:10.15")),
    BoruOlcu("2", 2.0, 60.3, c("5S:1.65,10S:2.77,STD (40):3.91,XS (80):5.54,160:8.74,XXS:11.07")),
    BoruOlcu("2 1/2", 2.5, 73.0, c("5S:2.11,10S:3.05,STD (40):5.16,XS (80):7.01,160:9.53,XXS:14.02")),
    BoruOlcu("3", 3.0, 88.9, c("5S:2.11,10S:3.05,STD (40):5.49,XS (80):7.62,160:11.13,XXS:15.24")),
    BoruOlcu("3 1/2", 3.5, 101.6, c("5S:2.11,10S:3.05,STD (40):5.74,XS (80):8.08")),
    BoruOlcu("4", 4.0, 114.3, c("5S:2.11,10S:3.05,STD (40):6.02,XS (80):8.56,120:11.13,160:13.49,XXS:17.12")),
    BoruOlcu("5", 5.0, 141.3, c("5S:2.77,10S:3.40,STD (40):6.55,XS (80):9.53,120:12.70,160:15.88,XXS:19.05")),
    BoruOlcu("6", 6.0, 168.3, c("5S:2.77,10S:3.40,STD (40):7.11,XS (80):10.97,120:14.27,160:18.26,XXS:21.95")),
    BoruOlcu("8", 8.0, 219.1, c("5S:2.77,10S:3.76,20:6.35,30:7.04,STD (40):8.18,60:10.31,XS (80):12.70,100:15.09,120:18.26,140:20.62,XXS:22.23,160:23.01")),
    BoruOlcu("10", 10.0, 273.0, c("5S:3.40,10S:4.19,20:6.35,30:7.80,STD (40):9.27,XS (60):12.70,80:15.09,100:18.26,120:21.44,140 (XXS):25.40,160:28.58")),
    BoruOlcu("12", 12.0, 323.8, c("5S:3.96,10S:4.57,20:6.35,30:8.38,STD:9.53,40:10.31,XS:12.70,60:14.27,80:17.48,100:21.44,120 (XXS):25.40,140:28.58,160:33.32")),
    BoruOlcu("14", 14.0, 355.6, c("10:6.35,20:7.92,STD (30):9.53,40:11.13,XS:12.70,60:15.09,80:19.05,100:23.83,120:27.79,140:31.75,160:35.71")),
    BoruOlcu("16", 16.0, 406.4, c("10:6.35,20:7.92,STD (30):9.53,XS:12.70,40:16.66,60:21.44,80:26.19,100:30.96,120:36.53,140:40.49,160:45.24")),
    BoruOlcu("18", 18.0, 457.0, c("10:6.35,20:7.92,STD:9.53,30:11.13,XS:12.70,40:14.27,60:19.05,80:23.83,100:29.36,120:34.93,140:39.67,160:45.24")),
    BoruOlcu("20", 20.0, 508.0, c("10:6.35,STD (20):9.53,XS (30):12.70,40:15.09,60:20.62,80:26.19,100:32.54,120:38.10,140:44.45,160:50.01")),
    BoruOlcu("24", 24.0, 610.0, c("10:6.35,STD (20):9.53,XS:12.70,30:14.27,40:17.48,60:24.61,80:30.96,100:38.89,120:46.02,140:52.37,160:59.54")),
)

/** Malzeme yoğunlukları (g/cm³). */
val YOGUNLUK = listOf(
    "Karbon çeliği" to 7.85,
    "Paslanmaz" to 8.00,
    "Alüminyum" to 2.70,
)

/** B16.9 dirsek merkezden-yüze (center-to-end), 90° uzun radyus. */
fun el90LR(inch: Double) = 1.5 * inch * 25.4

/** B16.9 dirsek merkezden-yüze, 90° kısa radyus. */
fun el90SR(inch: Double) = inch * 25.4

/** B16.9 45° uzun radyus dirsek merkezden-yüze (mm). */
val EL45: Map<String, Int> = mapOf(
    "1/2" to 16, "3/4" to 19, "1" to 22, "1 1/4" to 25, "1 1/2" to 29, "2" to 35, "2 1/2" to 44,
    "3" to 51, "3 1/2" to 57, "4" to 64, "5" to 79, "6" to 95, "8" to 127, "10" to 159, "12" to 190,
    "14" to 222, "16" to 254, "18" to 286, "20" to 318, "24" to 381,
)

/** B16.9 eşit tee merkezden-yüze (run = branch), mm. */
val TEE: Map<String, Int> = mapOf(
    "1/2" to 25, "3/4" to 29, "1" to 38, "1 1/4" to 48, "1 1/2" to 57, "2" to 64, "2 1/2" to 76,
    "3" to 86, "3 1/2" to 95, "4" to 105, "5" to 124, "6" to 143, "8" to 178, "10" to 216, "12" to 254,
    "14" to 279, "16" to 305, "18" to 343, "20" to 381, "24" to 457,
)

/** B16.9 redüksiyon boyu (büyük uca göre), mm. */
val REDUKSIYON: Map<String, Int> = mapOf(
    "3/4" to 38, "1" to 51, "1 1/4" to 51, "1 1/2" to 64, "2" to 76, "2 1/2" to 89, "3" to 89,
    "3 1/2" to 102, "4" to 102, "5" to 127, "6" to 140, "8" to 152, "10" to 178, "12" to 203,
    "14" to 330, "16" to 356, "18" to 381, "20" to 508, "24" to 508,
)

data class Flans(val od: Double, val cap: Double, val boltSayi: Int, val bolt: String, val kalinlik: Double)

/** B16.5 flanş ölçüleri: OD, delik çemberi (bolt circle), cıvata sayısı, cıvata, kalınlık (mm). */
val FLANS: Map<String, Map<String, Flans>> = mapOf(
    "Class 150" to mapOf(
        "1/2" to Flans(88.9, 60.5, 4, "1/2\"", 11.2),
        "3/4" to Flans(98.6, 69.9, 4, "1/2\"", 12.7),
        "1" to Flans(108.0, 79.2, 4, "1/2\"", 14.3),
        "1 1/4" to Flans(117.3, 88.9, 4, "1/2\"", 15.9),
        "1 1/2" to Flans(127.0, 98.6, 4, "1/2\"", 17.5),
        "2" to Flans(152.4, 120.7, 4, "5/8\"", 19.1),
        "2 1/2" to Flans(177.8, 139.7, 4, "5/8\"", 22.3),
        "3" to Flans(190.5, 152.4, 4, "5/8\"", 23.9),
        "4" to Flans(228.6, 190.5, 8, "5/8\"", 23.9),
        "5" to Flans(254.0, 215.9, 8, "3/4\"", 23.9),
        "6" to Flans(279.4, 241.3, 8, "3/4\"", 25.4),
        "8" to Flans(342.9, 298.5, 8, "3/4\"", 28.6),
        "10" to Flans(406.4, 362.0, 12, "7/8\"", 30.2),
        "12" to Flans(482.6, 431.8, 12, "7/8\"", 31.8),
        "14" to Flans(533.4, 476.3, 12, "1\"", 35.0),
        "16" to Flans(596.9, 539.8, 16, "1\"", 36.6),
        "18" to Flans(635.0, 577.9, 16, "1 1/8\"", 39.7),
        "20" to Flans(698.5, 635.0, 20, "1 1/8\"", 42.9),
        "24" to Flans(812.8, 749.3, 20, "1 1/4\"", 47.7),
    ),
    "Class 300" to mapOf(
        "1/2" to Flans(95.3, 66.7, 4, "1/2\"", 14.3),
        "3/4" to Flans(117.3, 82.6, 4, "5/8\"", 15.9),
        "1" to Flans(123.8, 88.9, 4, "5/8\"", 17.5),
        "1 1/4" to Flans(133.4, 98.6, 4, "5/8\"", 19.1),
        "1 1/2" to Flans(155.4, 114.3, 4, "3/4\"", 20.7),
        "2" to Flans(165.1, 127.0, 8, "5/8\"", 22.3),
        "2 1/2" to Flans(190.5, 149.4, 8, "3/4\"", 25.4),
        "3" to Flans(209.6, 168.3, 8, "3/4\"", 28.6),
        "4" to Flans(254.0, 200.2, 8, "3/4\"", 31.8),
        "5" to Flans(279.4, 235.0, 8, "3/4\"", 35.0),
        "6" to Flans(317.5, 269.9, 12, "3/4\"", 36.6),
        "8" to Flans(381.0, 330.2, 12, "7/8\"", 41.3),
        "10" to Flans(444.5, 387.4, 16, "1\"", 47.7),
        "12" to Flans(520.7, 450.8, 16, "1 1/8\"", 50.8),
        "14" to Flans(584.2, 514.4, 20, "1 1/8\"", 54.0),
        "16" to Flans(647.7, 571.5, 20, "1 1/4\"", 57.2),
        "18" to Flans(711.2, 628.6, 24, "1 1/4\"", 60.3),
        "20" to Flans(774.7, 685.8, 24, "1 1/4\"", 63.5),
        "24" to Flans(914.4, 812.8, 24, "1 1/2\"", 69.9),
    ),
)

// ───────── hesaplamalar ─────────

fun icCap(od: Double, et: Double) = od - 2 * et

/** Boru ağırlığı kg/m. */
fun agirlikKgM(od: Double, et: Double, yogunluk: Double) =
    PI * (od - et) * et * yogunluk / 1000.0

/** İçi su dolu boru ağırlığı kg/m (sadece su). */
fun suKgM(od: Double, et: Double): Double {
    val ic = icCap(od, et)
    return PI / 4.0 * ic * ic / 1000.0
}

fun say(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()

fun fmt(d: Double, ondalik: Int = 2): String {
    if (d.isNaN() || d.isInfinite()) return "—"
    val s = String.format(Locale.US, "%.${ondalik}f", d)
    return s.trimEnd('0').trimEnd('.').replace('.', ',')
}
