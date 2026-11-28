package dev.console.launcher.data

/**
 * System-setting shortcuts reachable by typing in the drawer ("bluetooth", "wifi", "سطوع").
 * Pure data + matching (unit-tested); the intents live in ui/SystemShortcuts.
 *
 * [label] is an English tr() key. Keywords are matched after [Search.normalize], so case,
 * hyphens and Arabic letter forms don't matter. "settings" itself is deliberately absent:
 * the Settings app already answers that.
 */
data class SysAction(val id: String, val label: String, val keywords: List<String>)

object SystemActions {
    val all: List<SysAction> = listOf(
        SysAction("bluetooth", "BLUETOOTH", listOf("bluetooth", "bt", "بلوتوث")),
        SysAction("wifi", "WI-FI", listOf("wifi", "wi-fi", "wlan", "wireless", "واي فاي", "وايفاي")),
        SysAction("data", "MOBILE DATA", listOf("mobile data", "data usage", "cellular", "sim", "بيانات الهاتف", "باقة")),
        SysAction("internet", "INTERNET", listOf("internet", "network", "انترنت", "شبكة")),
        SysAction("hotspot", "HOTSPOT & TETHERING", listOf("hotspot", "tethering", "نقطة اتصال")),
        SysAction("airplane", "AIRPLANE MODE", listOf("airplane", "aeroplane", "flight mode", "وضع الطيران")),
        SysAction("nfc", "NFC", listOf("nfc")),
        SysAction("battery", "BATTERY", listOf("battery", "power usage", "بطارية")),
        SysAction("display", "DISPLAY", listOf("display", "brightness", "screen", "dark mode", "شاشة", "سطوع")),
        SysAction("sound", "SOUND & VOLUME", listOf("sound", "volume", "ringtone", "vibration", "صوت", "نغمة", "اهتزاز")),
        SysAction("location", "LOCATION", listOf("location", "gps", "الموقع")),
        SysAction("apps", "APPS", listOf("apps", "applications", "app manager", "التطبيقات")),
        SysAction("defaults", "DEFAULT APPS", listOf("default apps", "home app", "التطبيقات الافتراضية")),
        SysAction("date", "DATE & TIME", listOf("date", "time", "timezone", "time zone", "التاريخ", "الوقت")),
        SysAction("language", "LANGUAGE", listOf("language", "locale", "اللغة")),
        SysAction("keyboard", "KEYBOARD", listOf("keyboard", "input method", "لوحة المفاتيح")),
        SysAction("storage", "STORAGE", listOf("storage", "التخزين")),
        SysAction("security", "SECURITY & LOCK", listOf("security", "fingerprint", "lock screen", "password", "الامان", "بصمة")),
        SysAction("accessibility", "ACCESSIBILITY", listOf("accessibility", "talkback", "امكانية الوصول")),
        SysAction("developer", "DEVELOPER OPTIONS", listOf("developer options", "usb debugging", "adb", "خيارات المطور")),
        SysAction("vpn", "VPN", listOf("vpn")),
        SysAction("alarms", "ALARMS", listOf("alarm", "alarms", "منبه")),
        SysAction("about", "ABOUT PHONE", listOf("about phone", "device info", "android version", "حول الهاتف")),
        SysAction("console", "CONSOLE SETTINGS", listOf("console", "sys", "launcher settings", "اعدادات المشغل")),
        SysAction("all", "ALL SETTINGS", listOf("android settings", "phone settings", "system settings", "اعدادات الهاتف")),
    )

    private class Indexed(val action: SysAction, val keys: List<Pair<String, String>>)

    private val indexed: List<Indexed> = all.map { a ->
        Indexed(a, a.keywords.map { k -> Search.normalize(k).let { n -> n to Search.initials(k, n) } })
    }

    /**
     * Actions for [rawQuery], best first, at most [limit]. A keyword must match exactly,
     * by prefix or by word prefix ("wi" → Wi-Fi, "debug" → developer options); queries of
     * one or two characters only match exactly ("bt"), so a stray letter offers nothing.
     */
    fun match(rawQuery: String, limit: Int = 3): List<SysAction> {
        val q = Search.normalize(rawQuery)
        if (q.isEmpty()) return emptyList()
        val maxTier = if (q.length < 3) Search.EXACT else Search.WORD_PREFIX
        return indexed.mapNotNull { ix ->
            val best = ix.keys.minOfOrNull { (key, ini) ->
                Search.scoreKey(key, ini, q).let { if (it < 0) Int.MAX_VALUE else it }
            } ?: Int.MAX_VALUE
            if (best <= maxTier) best to ix.action else null
        }.sortedBy { it.first }.take(limit).map { it.second }
    }
}
