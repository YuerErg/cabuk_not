package com.yuererg.cabuknot.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Saati güneşe göre kayan vakitler. */
enum class SkyTime { SAHUR, IMSAK, SABAH, GUNES, SABAH_SONU, OGLE, IKINDI, AKSAM, GUNBATIMI, YATSI }

/**
 * "İftar saat kaçta?" diye sorulurken önerilecek saatler. İftar kışın 16.00, yazın 20.45 dolayındadır; sabit üç saat işe yaramazdı.
 *
 * Kullanıcının yeri sorulmaz: ülkenin doğusu, ortası ve batısı için birer saat verilir. Alarm bu hesapla kendiliğinden kurulmaz.
 * Açılar (imsak -18, yatsı -17) ve paylar Diyanet'in yayımladığı vakitlerle karşılaştırılarak doğrulandı.
 */
object Sky {
    /** Diyanet sabah ezanının okunduğu saati yayımlamaz; imsaktan bu kadar dakika sonra sayılır. */
    private const val SABAH_AFTER = 40
    private const val SAHUR_BEFORE = 45
    private const val TURKEY = 3.0
    /** Van, Kayseri, İstanbul: enlem, boylam. */
    private val COUNTRY = listOf(38.5 to 43.4, 38.7 to 35.5, 41.0 to 29.0)

    /** Üç saat, günün dakikası olarak; 5 dakikaya yuvarlanır. */
    fun usual(time: SkyTime, day: LocalDate): List<Int> =
        COUNTRY.map { (la, lo) -> Math.round(minute(time, day, la, lo) / 5).toInt() * 5 }.map { it.mod(1440) }.distinct().sorted()

    /** Günün dakikası. */
    fun minute(time: SkyTime, day: LocalDate, la: Double, lo: Double): Double = when (time) {
        SkyTime.IMSAK -> cross(day, la, lo, -18.0, -1)
        SkyTime.SABAH -> cross(day, la, lo, -18.0, -1) + SABAH_AFTER
        SkyTime.SAHUR -> cross(day, la, lo, -18.0, -1) - SAHUR_BEFORE
        SkyTime.SABAH_SONU -> cross(day, la, lo, HORIZON, -1) - 7
        SkyTime.GUNES -> cross(day, la, lo, HORIZON, -1)
        SkyTime.OGLE -> noon(day, lo) + 5
        SkyTime.IKINDI -> cross(day, la, lo, shadow(day, la), 1) + 4
        SkyTime.AKSAM -> cross(day, la, lo, HORIZON, 1) + 7
        SkyTime.GUNBATIMI -> cross(day, la, lo, HORIZON, 1)
        SkyTime.YATSI -> cross(day, la, lo, -17.0, 1)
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
