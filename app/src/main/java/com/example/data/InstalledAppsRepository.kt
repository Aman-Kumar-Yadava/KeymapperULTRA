package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import com.example.data.model.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class InstalledAppsRepository(private val context: Context) {

    private val knownShooterPackages = setOf(
        "com.tencent.ig",
        "com.pubg.imobile",
        "com.pubg.krmobile",
        "com.vng.pubgmobile",
        "com.rekoo.pubgm",
        "com.activision.callofduty.shooter",
        "com.garena.game.codm",
        "com.dts.freefireth",
        "com.dts.freefiremax",
        "com.dts.freefireindia",
        "com.ea.gp.apexlegendsmobilefps",
        "com.netease.bloodstrike",
        "com.criticalforceentertainment.criticalops",
        "com.axlebolt.standoff2",
        "com.gameloft.android.ANMP.GloftM5HM",
        "com.farlightgames.farlight84",
        "com.supercell.brawlstars",
        "com.mobile.legends",
        "com.miHoYo.GenshinImpact",
        "com.epicgames.fortnite",
        "com.roblox.client",
        "com.mojang.minecraftpe"
    )

    private val iconCache = mutableMapOf<String, Drawable?>()

    suspend fun loadInstalledApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val selfPkg = context.packageName
        resolved
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != selfPkg }
            .map { appInfo ->
                val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                    .getOrDefault(appInfo.packageName)
                val icon = runCatching { pm.getApplicationIcon(appInfo) }.getOrNull()
                iconCache[appInfo.packageName] = icon
                val isKnown = appInfo.packageName in knownShooterPackages ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        appInfo.category == ApplicationInfo.CATEGORY_GAME) ||
                    label.contains("game", ignoreCase = true) ||
                    label.contains("pubg", ignoreCase = true) ||
                    label.contains("bgmi", ignoreCase = true) ||
                    label.contains("free fire", ignoreCase = true) ||
                    label.contains("call of duty", ignoreCase = true) ||
                    label.contains("cod", ignoreCase = true)
                val hint = when {
                    appInfo.packageName.contains("pubg") || appInfo.packageName.contains("tencent.ig") -> "Battle Royale • FPS"
                    appInfo.packageName.contains("freefire") -> "Battle Royale • Shooter"
                    appInfo.packageName.contains("callofduty") || appInfo.packageName.contains("codm") -> "FPS • Multiplayer"
                    isKnown -> "Detected Game"
                    else -> "Installed App"
                }
                InstalledAppInfo(
                    packageName = appInfo.packageName,
                    label = label,
                    icon = icon,
                    isKnownGame = isKnown,
                    categoryHint = hint
                )
            }
            .sortedWith(
                compareByDescending<InstalledAppInfo> { it.isKnownGame }
                    .thenBy { it.label.lowercase() }
            )
    }

    fun getAppIcon(packageName: String): Drawable? {
        iconCache[packageName]?.let { return it }
        return runCatching {
            context.packageManager.getApplicationIcon(packageName).also {
                iconCache[packageName] = it
            }
        }.getOrNull()
    }

    fun getLaunchIntent(packageName: String): Intent? {
        return context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
    }
}
