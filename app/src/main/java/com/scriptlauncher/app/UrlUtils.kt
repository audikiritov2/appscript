package com.scriptlauncher.app

import android.net.Uri

object UrlUtils {

    private val urlRegex = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

    /**
     * Ambil link pertama dari teks (misalnya pesan WhatsApp). Mengembalikan null
     * jika tidak ada link yang valid. Link http dipaksa menjadi https.
     */
    fun extract(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val trimmed = text.trim()

        val raw: String = urlRegex.find(trimmed)?.value
            ?: if (!trimmed.contains(' ') && trimmed.contains('.')) "https://$trimmed" else return null

        val cleaned = raw.trimEnd('.', ',', ')', ']', '>', '"', '\'')
        val https = if (cleaned.startsWith("http://", ignoreCase = true)) {
            "https://" + cleaned.substring(7)
        } else {
            cleaned
        }
        return if (Uri.parse(https).host.isNullOrBlank()) null else https
    }

    /** Buang parameter authuser (untuk membandingkan URL). */
    fun stripAccount(url: String): String {
        val uri = Uri.parse(url)
        if (!uri.queryParameterNames.contains("authuser")) return url
        val builder = uri.buildUpon().clearQuery()
        uri.queryParameterNames.filter { it != "authuser" }.forEach { name ->
            uri.getQueryParameters(name).forEach { builder.appendQueryParameter(name, it) }
        }
        return builder.build().toString()
    }

    /** Tambahkan authuser=N (pilih akun Google di Chrome). account < 0 = tidak diubah. */
    fun withAccount(url: String, account: Int): String {
        if (account < 0) return url
        val uri = Uri.parse(url)
        val builder = uri.buildUpon().clearQuery()
        uri.queryParameterNames.filter { it != "authuser" }.forEach { name ->
            uri.getQueryParameters(name).forEach { builder.appendQueryParameter(name, it) }
        }
        return builder.appendQueryParameter("authuser", account.toString()).build().toString()
    }
}
