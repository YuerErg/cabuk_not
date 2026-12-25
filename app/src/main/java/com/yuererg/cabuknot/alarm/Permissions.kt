package com.yuererg.cabuknot.alarm

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/** Alarmın zamanında ve ekranda çalması için gereken izinler. */
enum class Permission(val title: String, val reason: String, val missing: String) {
    NOTIFICATIONS("Bildirimler", "Alarm çalınca durdurma ekranı açılabilsin.", "Alarm çalar ama durdurma ekranı açılmaz, yalnızca bildirimle hatırlatılanlar görünmez."),
    EXACT("Alarm kurma", "Alarm tam dakikasında çalsın.", "Alarm geç çalabilir."),
    FULL_SCREEN("Tam ekran", "Telefon kilitliyken alarm ekranı açılsın.", "Telefon kilitliyken alarm ekranı açılmaz."),
    BATTERY("Pil kısıtlaması olmasın", "Telefon, pil için alarmı geciktirmesin.", "Pil tasarrufu alarmı geciktirebilir."),
    AUTOSTART("Otomatik başlatma", "Açılan listede Çabuk Not'u aç. Bu markada kapalıysa alarm çalmayabilir.", "");

    /** Bu telefonda böyle bir izin var mı? */
    fun exists(): Boolean = when (this) {
        NOTIFICATIONS, BATTERY -> true
        EXACT -> Build.VERSION.SDK_INT in 31..32
        FULL_SCREEN -> Build.VERSION.SDK_INT >= 34
        AUTOSTART -> autostartScreens().isNotEmpty()
    }

    /** Otomatik başlatmanın durumunu Android bildirmez; orada ekranın bir kez açılmış olmasına bakılır. */
    fun granted(context: Context): Boolean = when (this) {
        NOTIFICATIONS -> Notifications.allowed(context)
        EXACT -> Alarms.canBeExact(context)
        FULL_SCREEN -> Notifications.canShowFullScreen(context)
        BATTERY -> context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
        AUTOSTART -> prefs(context).getBoolean("otomatik", false)
    }

    @SuppressLint("BatteryLife", "InlinedApi")
    fun ask(activity: Activity) {
        when (this) {
            NOTIFICATIONS -> askNotifications(activity)
            EXACT -> activity.open(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
            FULL_SCREEN -> activity.open(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
            BATTERY -> activity.open(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            AUTOSTART -> {
                prefs(activity).edit().putBoolean("otomatik", true).apply()
                val opened = autostartScreens().any { screen ->
                    runCatching { activity.startActivity(Intent().setComponent(screen)) }.isSuccess
                }
                if (!opened) activity.open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            }
        }
    }

    companion object {
        fun missing(context: Context): List<Permission> = entries.filter { it.exists() && !it.granted(context) }

        fun prefs(context: Context) = context.getSharedPreferences("izin", Context.MODE_PRIVATE)

        private fun Activity.open(action: String) {
            val uri = Uri.fromParts("package", packageName, null)
            runCatching { startActivity(Intent(action, uri)) }.onFailure {
                runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)) }
            }
        }

        /** İki kez reddedilince Android izin penceresini bir daha göstermez; o zaman ayarlar açılır. */
        private fun askNotifications(activity: Activity) {
            val name = Manifest.permission.POST_NOTIFICATIONS
            val canAsk = Build.VERSION.SDK_INT >= 33 &&
                activity.checkSelfPermission(name) != PackageManager.PERMISSION_GRANTED &&
                (!prefs(activity).getBoolean("soruldu", false) || activity.shouldShowRequestPermissionRationale(name))
            if (canAsk) {
                prefs(activity).edit().putBoolean("soruldu", true).apply()
                activity.requestPermissions(arrayOf(name), 1)
                return
            }
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
            runCatching { activity.startActivity(intent) }
                .onFailure { activity.open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }
        }

        /** Otomatik başlatmayı kendisi kısıtlayan markaların ayar ekranları; sürüme göre adı değişir, sırayla denenir. */
        private fun autostartScreens(): List<ComponentName> {
            val brand = (Build.MANUFACTURER + " " + Build.BRAND).lowercase(java.util.Locale.ROOT)
            fun has(vararg names: String) = names.any { it in brand }
            return when {
                has("xiaomi", "redmi", "poco") -> listOf(
                    ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                )
                has("oppo", "realme") -> listOf(
                    ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                    ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                    ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
                )
                has("vivo", "iqoo") -> listOf(
                    ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                    ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
                )
                has("huawei", "honor") -> listOf(
                    ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                    ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
                )
                else -> emptyList()
            }
        }
    }
}
