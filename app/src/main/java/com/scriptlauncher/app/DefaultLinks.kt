package com.scriptlauncher.app

/**
 * Daftar link bawaan yang langsung muncul saat aplikasi pertama kali dibuka.
 * Isi sesuai kebutuhan tim lalu build ulang APK. Contoh:
 *
 *   SavedLink("Report Issue Golden Hour", "https://script.google.com/macros/s/XXXX/exec", group = "Outbound", emoji = "📸"),
 *
 * Catatan: daftar ini hanya dipakai saat instalasi pertama. HP yang sudah
 * menyimpan daftar tidak akan ditimpa saat update APK.
 */
val DEFAULT_LINKS: List<SavedLink> = listOf(
)

// Sumber daftar tim di GitHub (publik, tanpa token)
const val SYNC_RAW_URL = "https://raw.githubusercontent.com/audikiritov2/appscript/main/links.json"
const val SYNC_EDIT_URL = "https://github.com/audikiritov2/appscript/edit/main/links.json"
