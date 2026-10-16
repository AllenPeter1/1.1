package com.allenpeter.dailytracker.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * Many phones (Realme, Oppo, OnePlus, Xiaomi, Vivo, Samsung …) stop apps in the background to save
 * battery, which quietly stops payment spotting and delays reminders. This gives brand-specific,
 * plain steps and opens the right settings screen where it can.
 */
object KeepAlive {

    data class Guide(val brand: String, val steps: List<String>, val hasAutoStart: Boolean)

    /** True when Android's own battery optimisation is off for Daysum. */
    fun unrestricted(context: Context): Boolean {
        val pm = context.getSystemService(PowerManager::class.java) ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    private val maker: String get() = Build.MANUFACTURER.orEmpty().lowercase()

    fun guide(): Guide = when {
        maker in setOf("realme", "oppo", "oneplus") -> Guide(
            Build.MANUFACTURER.replaceFirstChar(Char::uppercase),
            listOf(
                "App info → Battery usage → turn on “Allow background activity” (and “Allow auto launch”).",
                "Settings → Battery → More settings → App battery management → Daysum → “Don't optimise”.",
                "Open Recent apps, pull Daysum down (or tap ⋮) and choose “Lock”, so clearing apps doesn't close it.",
            ),
            hasAutoStart = true,
        )
        maker in setOf("xiaomi", "redmi", "poco") -> Guide(
            "Xiaomi / Redmi / Poco",
            listOf(
                "App info → Autostart → turn on.",
                "App info → Battery saver → “No restrictions”.",
                "Open Recent apps, long-press Daysum and tap the lock icon.",
            ),
            hasAutoStart = true,
        )
        maker in setOf("vivo", "iqoo") -> Guide(
            "Vivo / iQOO",
            listOf(
                "Settings → Battery → Background power consumption management → Daysum → “Allow”.",
                "i Manager → App manager → Auto-start manager → turn on Daysum.",
                "Open Recent apps, pull Daysum down to lock it.",
            ),
            hasAutoStart = true,
        )
        maker == "samsung" -> Guide(
            "Samsung",
            listOf(
                "App info → Battery → “Unrestricted”.",
                "Settings → Battery → Background usage limits → Never sleeping apps → add Daysum.",
            ),
            hasAutoStart = false,
        )
        maker in setOf("huawei", "honor") -> Guide(
            Build.MANUFACTURER.replaceFirstChar(Char::uppercase),
            listOf(
                "Settings → Battery → App launch → Daysum → switch to “Manage manually” and turn on all three.",
                "Open Recent apps, pull Daysum down to lock it.",
            ),
            hasAutoStart = true,
        )
        else -> Guide(
            "your phone",
            listOf(
                "App info → Battery → “Unrestricted” (or “Don't optimise”).",
                "If your phone has Auto-start or Background activity settings, turn them on for Daysum.",
            ),
            hasAutoStart = false,
        )
    }

    /** Daysum's App info page — every brand's battery and auto-start options start here. */
    fun openAppInfo(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
        start(context, intent) || start(context, Intent(Settings.ACTION_SETTINGS))
    }

    /** The brand's Auto-start screen when it exists, otherwise App info. */
    fun openAutoStart(context: Context) {
        val candidates = listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        )
        for (c in candidates) {
            if (start(context, Intent().setComponent(c))) return
        }
        openAppInfo(context)
    }

    /** Android's list of apps under battery optimisation (no special permission needed). */
    fun openBatteryList(context: Context) {
        start(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) || run { openAppInfo(context); true }
    }

    private fun start(context: Context, intent: Intent): Boolean = runCatching {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)
}
