package com.yuererg.cabuknot.ui

import android.content.Context
import com.yuererg.cabuknot.R

/** Bir temanın renkleri, saydamlık olmadan (0xRRGGBB). */
class Palette(
    val background: Int,
    val card: Int,
    /** Arama kutusu, sekme çubuğu. */
    val raised: Int,
    val text: Int,
    val muted: Int,
    /** Kart çerçevesi ve ayırıcı. */
    val outline: Int,
    /** Basılabilen boş yuvarlağın ve düğmenin çizgisi; [outline] bunlar için fazla silik. */
    val rim: Int,
    /** Paletin asıl rengi: artı düğmesi. Üstünde yalnızca simge durur. */
    val vivid: Int,
    val onVivid: Int,
    /** Yazılı ana düğmelerin dolgusu. */
    val primary: Int,
    val onPrimary: Int,
    /** Tamamlandı: biten adım, onay dairesi, açık anahtar. Yazıda kullanılmaz. */
    val accent: Int,
    val onAccent: Int,
    /** Renkli yazı ve simge; paletin renginin okunaklı koyusu. */
    val link: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val amber: Int,
    /** Uyarı kutusunun zemini. */
    val amberContainer: Int,
    val onAmber: Int,
    val error: Int,
    val onError: Int,
    /** Sekme çubuğunda seçili parça. */
    val picked: Int,
)

/**
 * Ayarlardan seçilen tema. Adlar telefona kaydedilir, değiştirilmez. Açık ya da koyu hali telefonun ayarına uyar.
 * @param style Pencerelerin ve saat seçicinin renkleri. @param brand Bildirim simgesinin rengi. @param widget Widget'ın düzeni.
 */
enum class Look(val label: String, val style: Int, val brand: Int, val widget: Int, private val light: Palette, private val dark: Palette) {
    ADACAYI(
        "Adaçayı", R.style.Theme_App, R.color.brand, R.layout.widget,
        Palette(
            background = 0xF4F6F4, card = 0xFFFFFF, raised = 0xEAEFEA, text = 0x2F3E46, muted = 0x52646B,
            outline = 0xD8E0D8, rim = 0xA7B5AE, vivid = 0x6B9080, onVivid = 0xFFFFFF, primary = 0x527365,
            onPrimary = 0xFFFFFF, accent = 0x588157, onAccent = 0xFFFFFF, link = 0x46695A, primaryContainer = 0xE3ECE8,
            onPrimaryContainer = 0x2F3E46, amber = 0x7A5A12, amberContainer = 0xE9D8A6, onAmber = 0x4A3A10, error = 0xA8483D,
            onError = 0xFFFFFF, picked = 0xFFFFFF,
        ),
        Palette(
            background = 0x161E22, card = 0x1F2A2F, raised = 0x2F3E46, text = 0xF4F6F4, muted = 0xA3B1B6,
            outline = 0x4E626B, rim = 0x6A7E87, vivid = 0x6B9080, onVivid = 0x0F1719, primary = 0x6B9080,
            onPrimary = 0x0F1719, accent = 0x8DB38B, onAccent = 0x101A10, link = 0x9CC2B1, primaryContainer = 0x35524A,
            onPrimaryContainer = 0xD3E7DD, amber = 0xE9D8A6, amberContainer = 0x43361D, onAmber = 0xF3E5BC, error = 0xF0AEA6,
            onError = 0x4F1510, picked = 0x3D5059,
        ),
    ),
    KAGIT(
        "Kâğıt", R.style.Theme_App_Kagit, R.color.brand_kagit, R.layout.widget_kagit,
        Palette(
            background = 0xF7F4EB, card = 0xFFFDF9, raised = 0xEDE7D9, text = 0x2C2A29, muted = 0x6B635B,
            outline = 0xDDD4C3, rim = 0xB3A68F, vivid = 0xE09F3E, onVivid = 0x2C2A29, primary = 0xE09F3E,
            onPrimary = 0x2C2A29, accent = 0x5C7C54, onAccent = 0xFFFFFF, link = 0x855510, primaryContainer = 0xFBF0D9,
            onPrimaryContainer = 0x5A3D0C, amber = 0x8A5A00, amberContainer = 0xF4D35E, onAmber = 0x4A3A06, error = 0xB84A39,
            onError = 0xFFFFFF, picked = 0xFFFDF9,
        ),
        Palette(
            background = 0x1C1917, card = 0x272320, raised = 0x342F2A, text = 0xF3EEE3, muted = 0xB5AB9E,
            outline = 0x574F46, rim = 0x7A7064, vivid = 0xE09F3E, onVivid = 0x241A08, primary = 0xE09F3E,
            onPrimary = 0x241A08, accent = 0x7F9F76, onAccent = 0x12190F, link = 0xEBB765, primaryContainer = 0x4A381C,
            onPrimaryContainer = 0xF7E0B4, amber = 0xF4D35E, amberContainer = 0x4A3F1A, onAmber = 0xF8E7A6, error = 0xF0A093,
            onError = 0x4A130B, picked = 0x4D463E,
        ),
    ),
    KADRAN(
        "Kadran", R.style.Theme_App_Kadran, R.color.brand_kadran, R.layout.widget_kadran,
        Palette(
            background = 0xF8FAFC, card = 0xFFFFFF, raised = 0xF1F5F9, text = 0x1E293B, muted = 0x64748B,
            outline = 0xE2E8F0, rim = 0xA3B1C4, vivid = 0xEF4444, onVivid = 0xFFFFFF, primary = 0xDC2626,
            onPrimary = 0xFFFFFF, accent = 0x10B981, onAccent = 0x06281D, link = 0x2563EB, primaryContainer = 0xFEE2E2,
            onPrimaryContainer = 0x8F1D1D, amber = 0x8A5A00, amberContainer = 0xFEF08A, onAmber = 0x4D3F05, error = 0xDC2626,
            onError = 0xFFFFFF, picked = 0xFFFFFF,
        ),
        Palette(
            background = 0x0F172A, card = 0x1B2538, raised = 0x28344A, text = 0xF1F5F9, muted = 0xA3B1C6,
            outline = 0x44526B, rim = 0x64748B, vivid = 0xEF4444, onVivid = 0xFFFFFF, primary = 0xDC2626,
            onPrimary = 0xFFFFFF, accent = 0x10B981, onAccent = 0x06281D, link = 0x93C5FD, primaryContainer = 0x55262B,
            onPrimaryContainer = 0xFEDADA, amber = 0xFDE047, amberContainer = 0x47400F, onAmber = 0xFEF3A8, error = 0xFCA5A5,
            onError = 0x5B0F0F, picked = 0x3C4960,
        ),
    ),
    MUREKKEP(
        "Mürekkep", R.style.Theme_App_Murekkep, R.color.brand_murekkep, R.layout.widget_murekkep,
        Palette(
            background = 0xFFFBF7, card = 0xFFFFFF, raised = 0xF5F0FF, text = 0x1A1625, muted = 0x5E5470,
            outline = 0xE9E2F8, rim = 0xB5A8D6, vivid = 0x7C3AED, onVivid = 0xFFFFFF, primary = 0x7C3AED,
            onPrimary = 0xFFFFFF, accent = 0x06D6A0, onAccent = 0x06281F, link = 0x6D28D9, primaryContainer = 0xEDE9FE,
            onPrimaryContainer = 0x4C1D95, amber = 0x8A5A00, amberContainer = 0xFFD166, onAmber = 0x4F3A05, error = 0xC2341D,
            onError = 0xFFFFFF, picked = 0xFFFFFF,
        ),
        Palette(
            background = 0x15111F, card = 0x201A2E, raised = 0x2D2540, text = 0xF6F2FC, muted = 0xB4AAC6,
            outline = 0x4E4366, rim = 0x75679A, vivid = 0x7C3AED, onVivid = 0xFFFFFF, primary = 0x7C3AED,
            onPrimary = 0xFFFFFF, accent = 0x06D6A0, onAccent = 0x06281F, link = 0xC4B5FD, primaryContainer = 0x40306B,
            onPrimaryContainer = 0xE4DBFF, amber = 0xFFD166, amberContainer = 0x4A3A14, onAmber = 0xFFE9B8, error = 0xFFAB99,
            onError = 0x5A1408, picked = 0x4E4366,
        ),
    ),
    ;

    fun colors(night: Boolean) = if (night) dark else light

    companion object {
        private var chosen: Look? = null

        /** Kilit hiç açılmadan çalan alarm da temayı okuyabilsin diye cihaz korumalı alandadır. */
        private fun prefs(context: Context) = context.applicationContext.createDeviceProtectedStorageContext().getSharedPreferences("gorunum", Context.MODE_PRIVATE)

        fun current(context: Context): Look = chosen ?: (prefs(context).getString("tema", null).let { name -> entries.firstOrNull { it.name == name } } ?: ADACAYI).also { chosen = it }

        fun choose(context: Context, look: Look) {
            chosen = look
            prefs(context).edit().putString("tema", look.name).apply()
        }
    }
}
