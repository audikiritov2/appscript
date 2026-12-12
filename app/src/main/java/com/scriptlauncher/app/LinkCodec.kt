package com.scriptlauncher.app

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Format teks untuk ekspor/impor daftar aplikasi (bisa dikirim lewat WhatsApp). */
object LinkCodec {

    private const val MARK = "scriptlauncher"

    fun encode(items: List<SavedLink>, indent: Int = 0): String {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("name", it.name)
                    .put("url", it.url)
                    .put("group", it.group)
                    .put("color", it.color)
                    .put("emoji", it.emoji)
                    .put("chrome", it.chrome)
                    .put("account", it.account)
                    .put("desktop", it.desktop)
            )
        }
        val root = JSONObject().put("app", MARK).put("links", arr)
        return if (indent > 0) root.toString(indent) else root.toString()
    }

    /** null jika teks bukan daftar Script Launcher yang valid. */
    fun decode(text: String?): List<SavedLink>? {
        if (text.isNullOrBlank()) return null
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return try {
            val root = JSONObject(text.substring(start, end + 1))
            if (root.optString("app") != MARK) return null
            val arr = root.getJSONArray("links")
            val result = mutableListOf<SavedLink>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = UrlUtils.extract(o.optString("url")) ?: continue
                result.add(
                    SavedLink(
                        name = o.optString("name", url).ifBlank { url },
                        url = url,
                        group = o.optString("group", ""),
                        color = o.optInt("color", 0),
                        emoji = o.optString("emoji", ""),
                        chrome = o.optBoolean("chrome", false),
                        account = o.optInt("account", -1),
                        desktop = o.optBoolean("desktop", false)
                    )
                )
            }
            result
        } catch (e: JSONException) {
            null
        }
    }
}
