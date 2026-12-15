package dev.console.launcher.i18n

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * The app's words for JVM unit tests, which have no Android resources: reads the same
 * res/values (English) and res/values-ar (Arabic) files the app is built from, and matches each
 * name to its R id. [Strings] finds this class by name when I18n was never started.
 */
class TestStrings : StringSource {
    class Table(val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>)

    private val english = load("values")
    private val arabic = load("values-ar")
    private val stringNames: Map<Int, String> = names("string")
    private val pluralNames: Map<Int, String> = names("plurals")

    override fun text(id: Int, arabic: Boolean): String {
        val name = stringNames[id] ?: error("no string with id $id")
        return (if (arabic) this.arabic else english).strings[name] ?: english.strings.getValue(name)
    }

    override fun plural(id: Int, n: Int, arabic: Boolean): String {
        val name = pluralNames[id] ?: error("no plurals with id $id")
        val forms = (if (arabic) this.arabic else english).plurals.getValue(name)
        return forms[Words.quantity(n, arabic)] ?: forms.getValue("other")
    }

    companion object {
        val resDir: File = listOf("src/main/res", "app/src/main/res").map(::File).first { it.isDirectory }

        fun load(folder: String): Table {
            val file = File(resDir, "$folder/strings.xml")
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val strings = LinkedHashMap<String, String>()
            val plurals = LinkedHashMap<String, Map<String, String>>()
            val s = doc.getElementsByTagName("string")
            for (i in 0 until s.length) (s.item(i) as Element).let { strings[it.getAttribute("name")] = unescape(it.textContent) }
            val p = doc.getElementsByTagName("plurals")
            for (i in 0 until p.length) {
                val e = p.item(i) as Element
                val items = e.getElementsByTagName("item")
                plurals[e.getAttribute("name")] = (0 until items.length).associate {
                    (items.item(it) as Element).let { item -> item.getAttribute("quantity") to unescape(item.textContent) }
                }
            }
            return Table(strings, plurals)
        }

        /** The escapes aapt undoes when it builds the app: \\ \" \' \n \t \@ \? \uXXXX and "quoted" text. */
        fun unescape(raw: String): String {
            val s = if (raw.length >= 2 && raw.startsWith("\"") && raw.endsWith("\"")) raw.substring(1, raw.length - 1) else raw
            val out = StringBuilder()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\' && i + 1 < s.length) {
                    when (val n = s[i + 1]) {
                        'n' -> out.append('\n')
                        't' -> out.append('\t')
                        'u' -> { out.append(s.substring(i + 2, i + 6).toInt(16).toChar()); i += 4 }
                        else -> out.append(n)
                    }
                    i += 2
                } else { out.append(c); i++ }
            }
            return out.toString()
        }

        private fun names(type: String): Map<Int, String> =
            Class.forName("dev.console.launcher.R\$$type").fields.associate { it.getInt(null) to it.name }
    }
}
