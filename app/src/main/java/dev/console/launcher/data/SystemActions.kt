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
        // Console's own compass screen, not an Android setting.
        SysAction("qibla", "QIBLA · COMPASS", listOf("qibla", "kibla", "qiblah", "قبلة", "القبلة", "اتجاه القبلة")),
        SysAction("console", "CONSOLE SETTINGS", listOf("console", "sys", "launcher settings", "اعدادات المشغل")),
        SysAction("all", "ALL SETTINGS", listOf("android settings", "phone settings", "system settings", "اعدادات الهاتف")),
        // Console's own settings: "console:<group>:<row>" opens [SYS] at that row.
        SysAction("console:look:accent", "CONSOLE · ACCENT COLOUR", listOf("accent", "colour", "color", "اللون", "لون")),
        SysAction("console:look:look", "CONSOLE · LOOK", listOf("look", "theme", "dark", "paper", "night", "ink", "المظهر", "ثيم")),
        SysAction("console:look:textsize", "CONSOLE · TEXT SIZE", listOf("text size", "font size", "font", "حجم الخط", "الخط")),
        SysAction("console:look:icons", "CONSOLE · ICONS", listOf("icons", "icon", "الايقونات", "ايقونة")),
        SysAction("console:look:clock", "CONSOLE · 12 OR 24-HOUR CLOCK", listOf("clock", "24h", "12h", "الساعة")),
        SysAction("console:general:language", "CONSOLE · LANGUAGE", listOf("console language", "arabic", "english", "عربي", "انجليزي")),
        SysAction("console:general:haptics", "CONSOLE · HAPTICS", listOf("haptics", "haptic", "vibrate", "الاهتزاز")),
        SysAction("console:general:hand", "CONSOLE · HAND", listOf("hand", "left hand", "right hand", "one hand", "thumb", "اليد", "يد واحدة", "الابهام")),
        SysAction("console:general:gestures", "CONSOLE · GESTURES", listOf("gestures", "controls", "long press", "الايماءات")),
        SysAction("console:prayer:athan", "CONSOLE · ATHAN", listOf("athan", "adhan", "azan", "اذان", "الاذان")),
        SysAction("console:prayer:location", "CONSOLE · PRAYER TIMES", listOf("prayer", "prayer times", "salah", "masjid", "الصلاة", "مواقيت", "صلاة")),
        SysAction("console:prayer:method", "CONSOLE · CALCULATION METHOD", listOf("method", "calculation", "fajr angle", "طريقة الحساب")),
        SysAction("console:prayer:hijri", "CONSOLE · HIJRI DATE", listOf("hijri", "هجري", "الهجري")),
        SysAction("console:weather:weatherplace", "CONSOLE · WEATHER", listOf("weather", "atmos", "الطقس", "طقس")),
        SysAction("console:home:autolaunch", "CONSOLE · AUTO-LAUNCH", listOf("auto launch", "autolaunch", "الفتح التلقائي")),
        SysAction("console:home:quiet", "CONSOLE · BATTERY, SPACE, NETWORK", listOf("status line", "battery on home", "quiet", "سطر الحالة", "البطارية في الرئيسية")),
        SysAction("console:home:layout", "CONSOLE · HOME LAYOUT", listOf("layout", "preset", "sections", "الترتيب", "الاقسام")),
        SysAction("console:home:hiddenapps", "CONSOLE · HIDDEN APPS", listOf("hidden apps", "hide app", "unhide", "التطبيقات المخفية", "اخفاء تطبيق")),
        SysAction("console:home:widget", "CONSOLE · WIDGET", listOf("widget", "الاداة")),
        SysAction("console:system:backup", "CONSOLE · BACKUP & EXPORT", listOf("backup", "export", "import", "restore", "نسخ احتياطي", "تصدير")),
        SysAction("console:system:report", "CONSOLE · BUG REPORT", listOf("bug", "report", "crash", "بلاغ", "عطل")),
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
