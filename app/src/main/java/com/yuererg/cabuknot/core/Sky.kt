package com.yuererg.cabuknot.core

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/** Vakti güneşe bağlı olanlar; adlar kayıt dosyasına yazılır, değiştirilmez. */
enum class SkyTime(val at: String, val from: String) {
    SAHUR("sahurda", "sahurdan"), IMSAK("imsakta", "imsaktan"), SABAH("sabah ezanında", "sabah ezanından"), GUNES("gün doğumunda", "gün doğumundan"),
    SABAH_SONU("sabah namazı çıkarken", "sabah namazının çıkışından"), OGLE("öğle ezanında", "öğle ezanından"),
    IKINDI("ikindi ezanında", "ikindi ezanından"), AKSAM("akşam ezanında", "akşam ezanından"),
    GUNBATIMI("gün batımında", "gün batımından"), YATSI("yatsı ezanında", "yatsı ezanından"),
}

/** @param points Sınırın uç noktaları: enlem, boylam. Vakit ilçenin neresinde en son ya da en erken giriyorsa oradan alınır. */
class Place(val province: String, val district: String?, val points: List<Pair<Double, Double>>) {
    val label get() = if (district == null) "$province (bütün il)" else "$district, $province"
}

/**
 * Vakitler internetsiz hesaplanır. Açılar (imsak -18, yatsı -17) ve eklenen paylar (öğle 5, ikindi 4, akşam 7, güneş -7 dk)
 * Diyanet'in yayımladığı vakitlerle karşılaştırılarak doğrulandı; fark bir buçuk dakikayı geçmedi.
 *
 * Ezanlar ilçenin en son girdiği yere göre ve [MARGIN] dakika sonra, imsak en erken girdiği yere göre ve o kadar önce verilir.
 */
object Sky {
    private const val MARGIN = 3
    /** Diyanet sabah ezanının okunduğu saati yayımlamaz; imsaktan bu kadar dakika sonra sayılır. */
    private const val SABAH_AFTER = 40
    private const val TURKEY = 3.0

    fun at(time: SkyTime, day: LocalDate, place: Place, sahurLead: Int = MyDay.current.sahurLead): LocalDateTime {
        fun latest(minutes: (Double, Double) -> Double) = ceil(place.points.maxOf { minutes(it.first, it.second) } + MARGIN)
        fun earliest(minutes: (Double, Double) -> Double) = floor(place.points.minOf { minutes(it.first, it.second) } - MARGIN)
        fun middle(minutes: (Double, Double) -> Double) = floor(place.points.map { minutes(it.first, it.second) }.average() + 0.5)
        val minute = when (time) {
            SkyTime.IMSAK -> earliest { la, lo -> cross(day, la, lo, -18.0, -1) }
            SkyTime.SABAH -> middle { la, lo -> cross(day, la, lo, -18.0, -1) } + SABAH_AFTER
            SkyTime.SAHUR -> earliest { la, lo -> cross(day, la, lo, -18.0, -1) } - sahurLead
            SkyTime.SABAH_SONU -> earliest { la, lo -> cross(day, la, lo, HORIZON, -1) - 7 }
            SkyTime.GUNES -> middle { la, lo -> cross(day, la, lo, HORIZON, -1) }
            SkyTime.OGLE -> latest { _, lo -> noon(day, lo) + 5 }
            SkyTime.IKINDI -> latest { la, lo -> cross(day, la, lo, shadow(day, la), 1) + 4 }
            SkyTime.AKSAM -> latest { la, lo -> cross(day, la, lo, HORIZON, 1) + 7 }
            SkyTime.GUNBATIMI -> middle { la, lo -> cross(day, la, lo, HORIZON, 1) }
            SkyTime.YATSI -> latest { la, lo -> cross(day, la, lo, -17.0, 1) }
        }
        return day.atStartOfDay().plusMinutes(minute.toLong())
    }

    /** Kırılma ve güneşin yarıçapı ile ufuk. */
    private const val HORIZON = -0.833

    private fun rad(d: Double) = Math.toRadians(d)

    /** Güneşin eğimi (radyan) ve zaman denklemi (saat); [hour] Türkiye saatidir. */
    private fun sun(day: LocalDate, hour: Double): Pair<Double, Double> {
        val d = day.toEpochDay() + 2440587.5 + (hour - TURKEY) / 24 - 2451545.0
        val g = rad((357.529 + 0.98560028 * d).mod(360.0))
        val q = (280.459 + 0.98564736 * d).mod(360.0)
        val l = rad((q + 1.915 * sin(g) + 0.020 * sin(2 * g)).mod(360.0))
        val e = rad(23.439 - 0.00000036 * d)
        val ra = Math.toDegrees(atan2(cos(e) * sin(l), cos(l))) / 15
        return kotlin.math.asin(sin(e) * sin(l)) to (q / 15 - ra + 12).mod(24.0) - 12
    }

    private fun noon(day: LocalDate, longitude: Double) = (12 + TURKEY - longitude / 15 - sun(day, 13.0).second) * 60

    /** Güneşin [altitude] dereceye geldiği an, günün dakikası olarak. [side] -1 sabah, 1 akşam. */
    private fun cross(day: LocalDate, latitude: Double, longitude: Double, altitude: Double, side: Int): Double {
        var hour = 12.0
        repeat(3) {
            val (dec, eq) = sun(day, hour)
            val c = (sin(rad(altitude)) - sin(rad(latitude)) * sin(dec)) / (cos(rad(latitude)) * cos(dec))
            hour = 12 + TURKEY - longitude / 15 - eq + side * Math.toDegrees(acos(c.coerceIn(-1.0, 1.0))) / 15
        }
        return hour * 60
    }

    /** İkindi: gölge, boy ile öğle gölgesinin toplamı kadar uzar. */
    private fun shadow(day: LocalDate, latitude: Double): Double =
        Math.toDegrees(atan(1 / (1 + tan(abs(rad(latitude) - sun(day, 15.0).first)))))
}
