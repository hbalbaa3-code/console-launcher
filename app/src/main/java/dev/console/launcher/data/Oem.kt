package dev.console.launcher.data

/**
 * Phone makers whose own battery managers stop apps that haven't been given "autostart"
 * (Xiaomi, OPPO and its brands, vivo, Huawei, Honor). On those phones an athan armed for the
 * morning can be dropped after a restart or a clean-up, whatever Android's battery setting
 * says. Samsung and Pixel don't have the switch, so nothing extra shows there.
 */
object Oem {
    enum class Brand { XIAOMI, OPPO, VIVO, HUAWEI, HONOR }

    fun autostartBrand(manufacturer: String, brand: String = ""): Brand? {
        val m = (manufacturer + " " + brand).lowercase(java.util.Locale.ROOT)
        return when {
            listOf("xiaomi", "redmi", "poco").any { it in m } -> Brand.XIAOMI
            listOf("oppo", "realme", "oneplus").any { it in m } -> Brand.OPPO
            listOf("vivo", "iqoo").any { it in m } -> Brand.VIVO
            "honor" in m -> Brand.HONOR
            "huawei" in m -> Brand.HUAWEI
            else -> null
        }
    }

    /** The maker's autostart screens, newest first (package to activity). */
    fun autostartScreens(brand: Brand): List<Pair<String, String>> = when (brand) {
        Brand.XIAOMI -> listOf(
            "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
        )
        Brand.OPPO -> listOf(
            "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
            "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
        )
        Brand.VIVO -> listOf(
            "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
        )
        Brand.HUAWEI -> listOf(
            "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
        )
        Brand.HONOR -> listOf(
            "com.hihonor.systemmanager" to "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        )
    }
}
