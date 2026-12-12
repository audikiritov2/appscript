package com.scriptlauncher.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * group  = nama divisi/kelompok (kosong = Umum)
 * color  = warna avatar (0 = otomatis)
 * emoji  = emoji pengganti huruf awal di avatar (kosong = huruf awal)
 * chrome = true: buka di Chrome (pakai akun Google yang login di Chrome)
 * account= nomor akun Google di Chrome (0 = Akun 1, dst; -1 = otomatis)
 */
data class SavedLink(
    val name: String,
    val url: String,
    val group: String = "",
    val color: Int = 0,
    val emoji: String = "",
    val chrome: Boolean = false,
    val account: Int = -1,
    val desktop: Boolean = false
)

class LinkStore(context: Context) {

    private val prefs = context.getSharedPreferences("links", Context.MODE_PRIVATE)

    var apkUrl: String
        get() = prefs.getString(KEY_APK, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_APK, value).apply()
        }

    /** Token admin GitHub, terenkripsi (Android Keystore). null = belum login. */
    var adminToken: String?
        get() = prefs.getString(KEY_TOKEN, null)?.let { SecureStore.decrypt(it) }
        set(value) {
            prefs.edit().apply {
                if (value == null) remove(KEY_TOKEN) else putString(KEY_TOKEN, SecureStore.encrypt(value))
            }.apply()
        }

    /** Waktu sinkron terakhir dengan GitHub (ms), 0 = belum pernah. */
    var lastSync: Long
        get() = prefs.getLong(KEY_SYNC, 0L)
        set(value) {
            prefs.edit().putLong(KEY_SYNC, value).apply()
        }

    fun recent(): List<String> =
        prefs.getString(KEY_RECENT, "").orEmpty().split('\n').filter { it.isNotBlank() }

    fun pushRecent(url: String) {
        val list = (listOf(url) + recent().filter { it != url }).take(8)
        prefs.edit().putString(KEY_RECENT, list.joinToString("\n")).apply()
    }

    /** Penyesuaian layar (pas lebar) pada halaman web. */
    var fitMode: Boolean
        get() = prefs.getBoolean(KEY_FIT, true)
        set(value) {
            prefs.edit().putBoolean(KEY_FIT, value).apply()
        }

    /** Ingat pilihan tampilan (desktop/mobile) untuk aplikasi dengan URL ini. */
    fun setDesktop(url: String, desktop: Boolean) {
        val base = UrlUtils.stripAccount(url)
        save(load().map { if (UrlUtils.stripAccount(it.url) == base) it.copy(desktop = desktop) else it })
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
                        emoji = o.optString("emoji", ""),
                        chrome = o.optBoolean("chrome", false),
                        account = o.optInt("account", -1),
                        desktop = o.optBoolean("desktop", false)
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
                    .put("chrome", it.chrome)
                    .put("account", it.account)
                    .put("desktop", it.desktop)
            )
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    private companion object {
        const val KEY = "items"
        const val KEY_APK = "apk_url"
        const val KEY_TOKEN = "admin_token"
        const val KEY_SYNC = "last_sync"
        const val KEY_FIT = "fit_mode"
        const val KEY_RECENT = "recent"
    }
}
