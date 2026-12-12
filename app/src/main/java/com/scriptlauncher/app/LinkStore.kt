package com.scriptlauncher.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * group  = nama divisi/kelompok (kosong = Umum)
 * color  = warna avatar (0 = otomatis)
 * emoji  = emoji pengganti huruf awal di avatar (kosong = huruf awal)
 */
data class SavedLink(
    val name: String,
    val url: String,
    val group: String = "",
    val color: Int = 0,
    val emoji: String = ""
)

class LinkStore(context: Context) {

    private val prefs = context.getSharedPreferences("links", Context.MODE_PRIVATE)

    var apkUrl: String
        get() = prefs.getString(KEY_APK, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_APK, value).apply()
        }

    fun load(): List<SavedLink> {
        // Pertama kali dibuka: isi daftar dengan link bawaan (DefaultLinks.kt)
        if (!prefs.contains(KEY)) {
            save(DEFAULT_LINKS)
            return DEFAULT_LINKS
        }
        val arr = try {
            JSONArray(prefs.getString(KEY, "[]"))
        } catch (e: JSONException) {
            JSONArray()
        }
        val result = mutableListOf<SavedLink>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url")
            if (url.isNotBlank()) {
                result.add(
                    SavedLink(
                        name = o.optString("name", url),
                        url = url,
                        group = o.optString("group", ""),
                        color = o.optInt("color", 0),
                        emoji = o.optString("emoji", "")
                    )
                )
            }
        }
        return result
    }

    fun save(items: List<SavedLink>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("name", it.name)
                    .put("url", it.url)
                    .put("group", it.group)
                    .put("color", it.color)
                    .put("emoji", it.emoji)
            )
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    private companion object {
        const val KEY = "items"
        const val KEY_APK = "apk_url"
    }
}
