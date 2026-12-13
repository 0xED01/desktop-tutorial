package com.trailrec.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

data class PermStatus(
    val fine: Boolean = false,
    val background: Boolean = false,
    val notification: Boolean = false,
    val batteryIgnored: Boolean = false,
    val locationOn: Boolean = false,
) {
    val allGood get() = fine && background && notification && batteryIgnored && locationOn
}

object Perms {
    private fun has(ctx: Context, p: String) =
        ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun fine(ctx: Context) = has(ctx, Manifest.permission.ACCESS_FINE_LOCATION)

    fun background(ctx: Context) =
        if (Build.VERSION.SDK_INT >= 29) has(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) else fine(ctx)

    fun notification(ctx: Context): Boolean {
        val granted = if (Build.VERSION.SDK_INT >= 33) has(ctx, Manifest.permission.POST_NOTIFICATIONS) else true
        return granted && NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    }

    fun batteryIgnored(ctx: Context) =
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

    fun locationOn(ctx: Context): Boolean {
        val lm = ctx.getSystemService(LocationManager::class.java)
        return LocationManagerCompat.isLocationEnabled(lm) &&
            runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
    }

    fun status(ctx: Context) = PermStatus(
        fine = fine(ctx),
        background = background(ctx),
        notification = notification(ctx),
        batteryIgnored = batteryIgnored(ctx),
        locationOn = locationOn(ctx),
    )

    // ---------- 跳转设置 ----------

    fun appDetails(ctx: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        .setData(Uri.parse("package:${ctx.packageName}"))

    fun locationSettings() = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)

    fun notificationSettings(ctx: Context) = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)

    @SuppressLint("BatteryLife")
    fun batteryRequest(ctx: Context) = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        .setData(Uri.parse("package:${ctx.packageName}"))

    fun batteryList() = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    /** 依次尝试，打开第一个可用的界面 */
    fun open(ctx: Context, vararg intents: Intent): Boolean {
        for (i in intents) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    // ---------- 国产手机 ----------

    enum class Brand { XIAOMI, HUAWEI, OPPO, VIVO, OTHER }

    fun brand(): Brand {
        val m = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
        return when {
            "xiaomi" in m || "redmi" in m || "poco" in m -> Brand.XIAOMI
            "huawei" in m || "honor" in m -> Brand.HUAWEI
            "oppo" in m || "oneplus" in m || "realme" in m -> Brand.OPPO
            "vivo" in m || "iqoo" in m -> Brand.VIVO
            else -> Brand.OTHER
        }
    }

    fun brandTips(b: Brand): String = when (b) {
        Brand.XIAOMI -> "小米/红米：\n1. 设置 → 应用设置 → 应用管理 → 山野轨迹 → 自启动：打开\n" +
            "2. 同一页 → 省电策略：选「无限制」\n3. 多任务界面长按本 App 卡片（或下拉）→ 点「锁」图标"
        Brand.HUAWEI -> "华为/荣耀：\n1. 设置 → 电池 → 启动管理（应用启动管理）→ 山野轨迹：关闭「自动管理」，" +
            "在弹窗里把「允许自启动」「允许关联启动」「允许后台活动」全部打开\n2. 多任务界面把本 App 卡片往下拉，出现「锁」即可"
        Brand.OPPO -> "OPPO/一加/真我：\n1. 设置 → 应用 → 自启动管理（或 应用管理 → 山野轨迹 → 耗电管理）→ 允许自启动、允许后台运行\n" +
            "2. 多任务界面点本 App 卡片右上角「⋮」→ 锁定"
        Brand.VIVO -> "vivo/iQOO：\n1. i管家 → 应用管理 → 权限管理 → 自启动：打开山野轨迹\n" +
            "2. 设置 → 电池 → 后台耗电管理 → 山野轨迹：选「允许后台高耗电」\n3. 多任务界面下拉本 App 卡片 → 锁定"
        Brand.OTHER -> "请在系统设置里为本 App 打开「自启动」「允许后台活动/后台运行」，" +
            "电池策略选「无限制」，并在多任务（最近任务）界面锁定本 App。"
    }

    /** 尝试打开各品牌的自启动管理页（不同系统版本路径不同，失败则打开应用详情） */
    fun autoStartIntents(ctx: Context): List<Intent> {
        fun c(pkg: String, cls: String) = Intent().setComponent(ComponentName(pkg, cls))
        val list = when (brand()) {
            Brand.XIAOMI -> listOf(
                c("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            )
            Brand.HUAWEI -> listOf(
                c("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                c("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
                c("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            )
            Brand.OPPO -> listOf(
                c("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                c("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                c("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
                c("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            )
            Brand.VIVO -> listOf(
                c("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                c("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
                c("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            )
            Brand.OTHER -> emptyList()
        }
        return list + appDetails(ctx)
    }
}
