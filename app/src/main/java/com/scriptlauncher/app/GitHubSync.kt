package com.scriptlauncher.app

import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Tulis links.json ke repo GitHub lewat REST API (token admin, disimpan terenkripsi). */
object GitHubSync {

    private const val OWNER = "audikiritov2"
    private const val REPO = "appscript"
    private const val PATH = "links.json"
    private const val BRANCH = "main"
    private const val API = "https://api.github.com/repos/$OWNER/$REPO"

    class Result(val ok: Boolean, val message: String)
    private class Reply(val code: Int, val body: String)

    private fun call(method: String, url: String, token: String, body: String? = null): Reply {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            conn.setRequestProperty("User-Agent", "SPX-Script")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return Reply(code, text)
        } finally {
            conn.disconnect()
        }
    }

    fun verify(token: String): Result = try {
        val r = call("GET", API, token)
        when {
            r.code == 401 -> Result(false, "Token ditolak GitHub (salah atau kedaluwarsa)")
            r.code == 404 -> Result(false, "Token tidak punya akses ke repo $REPO")
            r.code != 200 -> Result(false, "Gagal memeriksa token (${r.code})")
            JSONObject(r.body).optJSONObject("permissions")?.optBoolean("push") == true ->
                Result(true, "OK")
            else -> Result(false, "Token hanya bisa membaca. Beri izin Contents: Read and write")
        }
    } catch (e: Exception) {
        Result(false, "Tidak bisa terhubung ke GitHub")
    }

    /**
     * build menerima isi links.json di GitHub saat ini (null jika belum ada) dan
     * mengembalikan isi baru yang akan ditulis.
     */
    fun push(token: String, build: (String?) -> String): Result {
        try {
            repeat(2) {
                val get = call("GET", "$API/contents/$PATH?ref=$BRANCH", token)
                if (get.code != 200 && get.code != 404) {
                    return Result(false, errorText(get.code))
                }
                var sha: String? = null
                var remoteText: String? = null
                if (get.code == 200) {
                    val o = JSONObject(get.body)
                    sha = o.optString("sha").ifEmpty { null }
                    remoteText = String(
                        Base64.decode(o.optString("content"), Base64.DEFAULT),
                        Charsets.UTF_8
                    )
                }
                val body = JSONObject()
                    .put("message", "Update daftar link (SPX Script)")
                    .put(
                        "content",
                        Base64.encodeToString(
                            build(remoteText).toByteArray(Charsets.UTF_8),
                            Base64.NO_WRAP
                        )
                    )
                    .put("branch", BRANCH)
                if (sha != null) body.put("sha", sha)
                val put = call("PUT", "$API/contents/$PATH", token, body.toString())
                if (put.code == 200 || put.code == 201) return Result(true, "OK")
                // 409/422: isi di GitHub berubah saat kita menulis -> ulangi sekali
                if (put.code != 409 && put.code != 422) return Result(false, errorText(put.code))
            }
            return Result(false, "Bentrok dengan perubahan lain, coba lagi")
        } catch (e: Exception) {
            return Result(false, "Tidak bisa terhubung ke GitHub")
        }
    }

    private fun errorText(code: Int): String = when (code) {
        401 -> "Token ditolak atau kedaluwarsa. Login ulang."
        403 -> "Token tidak punya izin tulis (Contents: Read and write)"
        404 -> "Repo tidak ditemukan untuk token ini"
        else -> "Gagal menyimpan ke GitHub ($code)"
    }
}
