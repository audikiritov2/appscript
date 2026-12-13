package com.scriptlauncher.app

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import java.net.HttpURLConnection
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.net.URL
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.browser.customtabs.CustomTabsIntent
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

class MainActivity : AppCompatActivity() {

    private lateinit var store: LinkStore
    private lateinit var adapter: LinkAdapter
    private lateinit var etUrl: TextInputEditText
    private lateinit var etSearch: EditText
    private lateinit var emptyView: View
    private lateinit var tvEmptyIcon: TextView
    private lateinit var tvEmptyTitle: TextView
    private lateinit var tvEmptyBody: TextView
    private lateinit var recentAdapter: RecentAdapter
    private lateinit var tvMode: TextView
    private lateinit var tvGreeting: TextView
    private lateinit var tvStatApps: TextView
    private lateinit var tvStatGroups: TextView
    private lateinit var tvStatSync: TextView
    private lateinit var tvHint: TextView
    private lateinit var btnSave: View
    private lateinit var sectionRecent: View
    private var bounce: ObjectAnimator? = null
    private val pushExecutor = Executors.newSingleThreadExecutor()
    private val deletedUrls = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = LinkStore(this)
        etUrl = findViewById(R.id.etUrl)
        etSearch = findViewById(R.id.etSearch)
        emptyView = findViewById(R.id.emptyView)
        tvEmptyIcon = findViewById(R.id.tvEmptyIcon)
        tvEmptyTitle = findViewById(R.id.tvEmptyTitle)
        tvEmptyBody = findViewById(R.id.tvEmptyBody)
        tvMode = findViewById(R.id.tvMode)
        tvGreeting = findViewById(R.id.tvGreeting)
        tvStatApps = findViewById(R.id.tvStatApps)
        tvStatGroups = findViewById(R.id.tvStatGroups)
        tvStatSync = findViewById(R.id.tvStatSync)
        tvHint = findViewById(R.id.tvHint)
        btnSave = findViewById(R.id.btnSave)
        sectionRecent = findViewById(R.id.sectionRecent)

        adapter = LinkAdapter(
            all = store.load().toMutableList(),
            generalLabel = getString(R.string.umum),
            onOpen = { openLink(it) },
            onEdit = { if (store.adminToken != null) showItemMenu(it) }
        )
        val rv = findViewById<RecyclerView>(R.id.rvLinks)
        val grid = GridLayoutManager(this, 2)
        grid.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int =
                if (adapter.getItemViewType(position) == LinkAdapter.TYPE_HEADER) 2 else 1
        }
        rv.layoutManager = grid
        rv.adapter = adapter

        recentAdapter = RecentAdapter { openLink(it) }
        findViewById<RecyclerView>(R.id.rvRecent).adapter = recentAdapter

        findViewById<TextInputLayout>(R.id.tilUrl).setEndIconOnClickListener { pasteFromClipboard() }
        findViewById<View>(R.id.btnOpen).setOnClickListener { openFromField() }
        findViewById<View>(R.id.btnSave).setOnClickListener { saveCurrent() }
        findViewById<View>(R.id.btnMore).setOnClickListener { showMenu(it) }
        etUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                openFromField()
                true
            } else {
                false
            }
        }
        etSearch.doAfterTextChanged {
            adapter.query = it?.toString().orEmpty()
            refreshEmpty()
        }

        refreshEmpty()
        applyMode()
        refreshRecent()
        if (savedInstanceState == null) playEntrance(R.id.statsRow, R.id.sectionRecent, R.id.quickCard)
        if (savedInstanceState == null) {
            handleShare(intent)
            pullFromGithub(silent = true)
        }
    }

    override fun onDestroy() {
        bounce?.cancel()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    // Link yang dibagikan dari WhatsApp / Chrome lewat menu "Bagikan"
    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val imported = LinkCodec.decode(text)
        if (imported != null) {
            confirmImport(imported)
            return
        }
        val url = UrlUtils.extract(text)
        if (url == null) {
            toast(R.string.link_tidak_valid)
        } else {
            openUrl(url)
        }
    }

    private fun pasteFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = clipboard.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(this)
            ?.toString()
        val url = UrlUtils.extract(text)
        if (url == null) {
            toast(R.string.clipboard_kosong)
        } else {
            etUrl.setText(url)
            etUrl.setSelection(url.length)
        }
    }

    private fun openFromField() {
        val url = UrlUtils.extract(etUrl.text?.toString())
        if (url == null) toast(R.string.link_tidak_valid) else openUrl(url)
    }

    private fun openUrl(url: String, desktop: Boolean = false) {
        startActivity(
            Intent(this, WebActivity::class.java)
                .putExtra(WebActivity.EXTRA_URL, url)
                .putExtra(WebActivity.EXTRA_DESKTOP, desktop)
        )
    }

    // Buka aplikasi tersimpan: dalam aplikasi (WebView) atau Chrome dengan akun pilihan
    private fun openLink(link: SavedLink) {
        store.pushRecent(link.url)
        val url = UrlUtils.withAccount(link.url, link.account)
        if (link.chrome) {
            try {
                CustomTabsIntent.Builder().build().launchUrl(this, Uri.parse(url))
            } catch (e: ActivityNotFoundException) {
                toast(R.string.tidak_bisa_dibuka)
            }
        } else {
            openUrl(url, link.desktop)
        }
    }

    private fun saveCurrent() {
        val url = UrlUtils.extract(etUrl.text?.toString())
        if (url == null) {
            toast(R.string.link_tidak_valid)
            return
        }
        showLinkDialog(null, url)
    }

    // Dialog tambah (existing == null) atau ubah (tahan lama pada item)
    private fun showLinkDialog(existing: SavedLink?, url: String) {
        val view = layoutInflater.inflate(R.layout.dialog_link, null)
        val etName = view.findViewById<EditText>(R.id.etName)
        val etGroup = view.findViewById<EditText>(R.id.etGroup)
        val etEmoji = view.findViewById<EditText>(R.id.etEmoji)
        val groupChips = view.findViewById<LinearLayout>(R.id.groupChips)
        val colorRow = view.findViewById<LinearLayout>(R.id.colorRow)
        val dp = resources.displayMetrics.density

        etName.setText(existing?.name.orEmpty())
        etGroup.setText(existing?.group.orEmpty())
        etEmoji.setText(existing?.emoji.orEmpty())
        var selectedColor = existing?.color ?: 0

        val viewGroup = view.findViewById<ChipGroup>(R.id.viewGroup)
        val modeGroup = view.findViewById<ChipGroup>(R.id.modeGroup)
        val accountGroup = view.findViewById<ChipGroup>(R.id.accountGroup)
        fun addChoice(group: ChipGroup, label: String, value: Any, checked: Boolean) {
            val chip = layoutInflater.inflate(R.layout.chip_choice, group, false) as Chip
            chip.id = View.generateViewId()
            chip.text = label
            chip.tag = value
            group.addView(chip)
            if (checked) group.check(chip.id)
        }
        addChoice(viewGroup, getString(R.string.tampilan_mobile), false, existing?.desktop != true)
        addChoice(viewGroup, getString(R.string.tampilan_desktop), true, existing?.desktop == true)
        addChoice(modeGroup, getString(R.string.mode_app), false, existing?.chrome != true)
        addChoice(modeGroup, getString(R.string.mode_chrome), true, existing?.chrome == true)
        addChoice(accountGroup, getString(R.string.akun_otomatis), -1, (existing?.account ?: -1) < 0)
        for (i in 0..4) {
            addChoice(accountGroup, getString(R.string.akun_n, i + 1), i, existing?.account == i)
        }

        adapter.groups().forEach { g ->
            groupChips.addView(Chip(this).apply {
                text = g
                setOnClickListener { etGroup.setText(g) }
            })
        }

        val ringColor = MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurface)
        val dots = mutableListOf<Pair<TextView, Int>>()
        fun refreshDots() {
            dots.forEach { (dot, c) ->
                val ring = if (c == selectedColor) (3 * dp).toInt() else 0
                (dot.background as GradientDrawable).setStroke(ring, ringColor)
            }
        }
        for (c in listOf(0) + LinkAdapter.PALETTE.toList()) {
            val dot = TextView(this).apply {
                val size = (40 * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = (8 * dp).toInt()
                }
                gravity = Gravity.CENTER
                text = if (c == 0) "A" else ""
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (c == 0) Color.parseColor("#9E9E9E") else c)
                }
                setOnClickListener {
                    selectedColor = c
                    refreshDots()
                }
            }
            dots.add(dot to c)
            colorRow.addView(dot)
        }
        refreshDots()

        MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) R.string.simpan_link else R.string.ubah_link)
            .setView(view)
            .setPositiveButton(R.string.simpan) { _, _ ->
                val name = etName.text.toString().trim()
                    .ifEmpty { existing?.name ?: "Aplikasi ${adapter.all.size + 1}" }
                val link = SavedLink(
                    name = name,
                    url = url,
                    group = etGroup.text.toString().trim(),
                    color = selectedColor,
                    emoji = etEmoji.text.toString().trim(),
                    chrome = (view.findViewById<Chip>(modeGroup.checkedChipId)?.tag as? Boolean) ?: false,
                    account = (view.findViewById<Chip>(accountGroup.checkedChipId)?.tag as? Int) ?: -1,
                    desktop = (view.findViewById<Chip>(viewGroup.checkedChipId)?.tag as? Boolean) ?: false
                )
                deletedUrls.remove(link.url)
                if (existing == null) adapter.add(link) else adapter.replace(existing, link)
                saveAll()
                refreshEmpty()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // Tahan kartu (admin): ubah atau hapus
    private fun showItemMenu(link: SavedLink) {
        MaterialAlertDialogBuilder(this)
            .setTitle(link.name)
            .setItems(arrayOf(getString(R.string.ubah), getString(R.string.hapus))) { _, which ->
                if (which == 0) showLinkDialog(link, link.url) else deleteLink(link)
            }
            .show()
    }

    private fun deleteLink(link: SavedLink) {
        deletedUrls.add(link.url)
        val index = adapter.remove(link)
        saveAll()
        refreshEmpty()
        Snackbar.make(findViewById(R.id.root), R.string.dihapus, Snackbar.LENGTH_LONG)
            .setAction(R.string.urungkan) {
                deletedUrls.remove(link.url)
                adapter.insertAt(index, link)
                saveAll()
                refreshEmpty()
            }
            .show()
    }

    // Admin: bisa simpan/ubah/hapus. Anggota: hanya lihat dan buka (isi link untuk buka tetap ada).
    private fun applyMode() {
        val admin = store.adminToken != null
        tvMode.setText(if (admin) R.string.mode_admin else R.string.mode_anggota)
        btnSave.visibility = if (admin) View.VISIBLE else View.GONE
        tvHint.visibility = if (admin) View.VISIBLE else View.GONE
    }

    private fun refreshStats() {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val sapa = when {
            h < 11 -> "Selamat pagi"
            h < 15 -> "Selamat siang"
            h < 18 -> "Selamat sore"
            else -> "Selamat malam"
        }
        val tgl = SimpleDateFormat("EEE, d MMM", Locale("id", "ID")).format(Date())
        tvGreeting.text = "$sapa · $tgl"
        animateCount(tvStatApps, adapter.all.size)
        animateCount(tvStatGroups, adapter.groups().size)
        val sync = store.lastSync
        tvStatSync.text = if (sync == 0L) "–" else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(sync))
    }

    // Angka statistik naik pelan-pelan saat berubah
    private fun animateCount(tv: TextView, to: Int) {
        val from = tv.text.toString().toIntOrNull() ?: 0
        if (from == to) {
            tv.text = to.toString()
            return
        }
        ValueAnimator.ofInt(from, to).apply {
            duration = 600
            interpolator = DecelerateInterpolator()
            addUpdateListener { tv.text = (it.animatedValue as Int).toString() }
            start()
        }
    }

    // Bagian dashboard muncul bergantian dari bawah
    private fun playEntrance(vararg ids: Int) {
        val dist = 28 * resources.displayMetrics.density
        ids.forEachIndexed { i, id ->
            val v = findViewById<View>(id) ?: return@forEachIndexed
            v.alpha = 0f
            v.translationY = dist
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(90L * i + 80).setDuration(400)
                .setInterpolator(DecelerateInterpolator()).start()
        }
    }

    private fun refreshRecent() {
        val links = store.recent().mapNotNull { u -> adapter.all.firstOrNull { it.url == u } }
        recentAdapter.submit(links)
        sectionRecent.visibility = if (links.isEmpty()) View.GONE else View.VISIBLE
    }

    override fun onResume() {
        super.onResume()
        // Pilihan desktop/mobile bisa berubah dari layar web: muat ulang dari penyimpanan
        val fresh = store.load()
        if (fresh != adapter.all) {
            adapter.all.clear()
            adapter.all.addAll(fresh)
            adapter.rebuild()
        }
        applyMode()
        refreshRecent()
        refreshStats()
    }

    private fun showMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menuInflater.inflate(R.menu.main_menu, menu)
            val admin = store.adminToken != null
            menu.findItem(R.id.action_login).setTitle(
                if (admin) R.string.logout_admin else R.string.login_admin
            )
            menu.findItem(R.id.action_push).isVisible = admin
            menu.findItem(R.id.action_import).isVisible = admin
            setOnMenuItemClickListener {
                when (it.itemId) {
                    R.id.action_default -> openDefaultSettings()
                    R.id.action_share_apk -> shareApk()
                    R.id.action_pull -> pullFromGithub(silent = false)
                    R.id.action_push -> if (store.adminToken != null) autoPush() else pushToGithub()
                    R.id.action_login -> onLoginMenu()
                    R.id.action_export -> exportList()
                    R.id.action_import -> importList()
                }
                true
            }
            show()
        }
    }

    // Ekspor: kirim daftar sebagai teks (mis. ke grup WhatsApp tim)
    private fun exportList() {
        if (adapter.all.isEmpty()) {
            toast(R.string.ekspor_kosong)
            return
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, LinkCodec.encode(adapter.all))
        }
        startActivity(Intent.createChooser(send, null))
    }

    // Impor: tempel teks daftar (otomatis terisi jika clipboard berisi daftar)
    private fun importList() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(this)
            ?.toString()
        val input = EditText(this).apply {
            hint = getString(R.string.tempel_daftar_hint)
            minLines = 4
            maxLines = 8
            gravity = Gravity.TOP
            if (LinkCodec.decode(clip) != null) setText(clip)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.impor_daftar)
            .setView(padded(input))
            .setPositiveButton(R.string.impor) { _, _ ->
                val list = LinkCodec.decode(input.text.toString())
                if (list == null) toast(R.string.impor_gagal) else mergeImport(list)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmImport(list: List<SavedLink>) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.impor_daftar)
            .setMessage(getString(R.string.impor_konfirmasi, list.size))
            .setPositiveButton(R.string.impor) { _, _ -> mergeImport(list) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // Gabungkan ke daftar. Dari GitHub: link yang sudah ada diperbarui (nama, divisi, emoji, warna);
    // pengaturan lokal (mode Chrome, akun) tetap dipertahankan.
    private fun mergeImport(
        list: List<SavedLink>,
        fromGithub: Boolean = false,
        silent: Boolean = false
    ) {
        var added = 0
        var updated = 0
        for (n in list) {
            val old = adapter.all.firstOrNull { it.url == n.url }
            if (old == null) {
                deletedUrls.remove(n.url)
                adapter.add(n)
                added++
            } else if (fromGithub) {
                val merged = old.copy(name = n.name, group = n.group, color = n.color, emoji = n.emoji)
                if (merged != old) {
                    adapter.replace(old, merged)
                    updated++
                }
            }
        }
        if (added + updated > 0) {
            findViewById<RecyclerView>(R.id.rvLinks).scheduleLayoutAnimation()
            if (fromGithub) store.save(adapter.all) else saveAll()
            refreshEmpty()
        }
        if (silent && added + updated == 0) return
        val msg = when {
            !fromGithub -> getString(R.string.impor_selesai, added)
            added + updated == 0 -> getString(R.string.sudah_terbaru)
            else -> getString(R.string.tarik_selesai, added, updated)
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    // Tarik daftar tim dari GitHub (publik, tanpa token)
    private fun pullFromGithub(silent: Boolean) {
        Thread {
            val text = try {
                val conn = (URL(SYNC_RAW_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    useCaches = false
                }
                conn.inputStream.bufferedReader().use { it.readText() }
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val list = LinkCodec.decode(text)
                if (list == null) {
                    if (!silent) toast(R.string.tarik_gagal)
                } else {
                    store.lastSync = System.currentTimeMillis()
                    mergeImport(list, fromGithub = true, silent = silent)
                    refreshStats()
                }
            }
        }.start()
    }

    // Simpan ke GitHub tanpa token: daftar disalin, halaman edit file dibuka di Chrome
    private fun pushToGithub() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.simpan_github)
            .setMessage(R.string.simpan_github_info)
            .setPositiveButton(R.string.lanjut) { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("links", LinkCodec.encode(adapter.all, 2)))
                try {
                    CustomTabsIntent.Builder().build().launchUrl(this, Uri.parse(SYNC_EDIT_URL))
                } catch (e: ActivityNotFoundException) {
                    toast(R.string.tidak_bisa_dibuka)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // ---- Mode admin: simpan otomatis ke GitHub ----

    private fun onLoginMenu() {
        if (store.adminToken != null) {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.logout_admin)
                .setMessage(R.string.logout_info)
                .setPositiveButton(R.string.keluar) { _, _ ->
                    store.adminToken = null
                    applyMode()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            return
        }
        val input = EditText(this).apply {
            hint = getString(R.string.token_hint)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.login_admin)
            .setMessage(R.string.login_info)
            .setView(padded(input))
            .setPositiveButton(R.string.login) { _, _ ->
                val token = input.text.toString().filterNot { it.isWhitespace() || it == '"' || it == '\'' }
                if (token.isEmpty()) return@setPositiveButton
                Toast.makeText(this, R.string.memeriksa_token, Toast.LENGTH_SHORT).show()
                Thread {
                    val r = GitHubSync.verify(token)
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        if (r.ok) {
                            store.adminToken = token
                            applyMode()
                            Toast.makeText(this, R.string.login_berhasil, Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(this, r.message, Toast.LENGTH_LONG).show()
                        }
                    }
                }.start()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // Kirim daftar ke GitHub. Tambahan dari admin lain (belum ada di HP ini) ikut digabung,
    // kecuali yang sengaja dihapus di sesi ini.
    private fun saveAll() {
        store.save(adapter.all)
        autoPush()
    }

    private fun autoPush() {
        val token = store.adminToken ?: return
        val local = adapter.all.toList()
        val deleted = deletedUrls.toSet()
        pushExecutor.execute {
            var extra: List<SavedLink> = emptyList()
            val result = GitHubSync.push(token) { remoteText ->
                val remote = LinkCodec.decode(remoteText).orEmpty()
                extra = remote.filter { r -> local.none { it.url == r.url } && r.url !in deleted }
                LinkCodec.encode(local + extra, 2) + "\n"
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (result.ok && extra.isNotEmpty()) {
                    extra.forEach { adapter.add(it) }
                    store.save(adapter.all)
                    refreshEmpty()
                }
                if (result.ok) {
                    store.lastSync = System.currentTimeMillis()
                    refreshStats()
                }
                val msg = if (result.ok) getString(R.string.tersimpan_github) else result.message
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Kirim link unduh APK ke grup WhatsApp tim (link disimpan di HP)
    private fun shareApk() {
        val input = EditText(this).apply {
            hint = getString(R.string.link_apk_hint)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(store.apkUrl)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.bagikan_apk)
            .setView(padded(input))
            .setPositiveButton(R.string.bagikan) { _, _ ->
                val url = UrlUtils.extract(input.text.toString())
                if (url == null) {
                    toast(R.string.link_tidak_valid)
                } else {
                    store.apkUrl = url
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, getString(R.string.pesan_bagikan, url))
                    }
                    startActivity(Intent.createChooser(send, null))
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun padded(child: View): FrameLayout {
        val pad = (20 * resources.displayMetrics.density).toInt()
        return FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(child)
        }
    }

    private fun refreshEmpty() {
        val total = adapter.all.size
        etSearch.visibility = if (total > 0) View.VISIBLE else View.GONE
        if (adapter.visibleCount() == 0) {
            emptyView.visibility = View.VISIBLE
            if (bounce == null) {
                bounce = ObjectAnimator.ofFloat(
                    tvEmptyIcon, "translationY", 0f, -14 * resources.displayMetrics.density
                ).apply {
                    duration = 700
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.REVERSE
                    interpolator = AccelerateDecelerateInterpolator()
                    start()
                }
            }
            if (total == 0) {
                tvEmptyIcon.text = "🚀"
                tvEmptyTitle.setText(R.string.kosong_judul)
                tvEmptyBody.setText(R.string.kosong_isi)
            } else {
                tvEmptyIcon.text = "🔍"
                tvEmptyTitle.setText(R.string.tidak_ditemukan)
                tvEmptyBody.setText(R.string.coba_kata_lain)
            }
        } else {
            emptyView.visibility = View.GONE
            bounce?.cancel()
            bounce = null
            tvEmptyIcon.translationY = 0f
        }
        refreshStats()
    }

    // Android 12+ : link domain Google tidak bisa dibuka otomatis tanpa izin manual
    private fun openDefaultSettings() {
        val pkg = Uri.parse("package:$packageName")
        Toast.makeText(this, R.string.petunjuk_buka_default, Toast.LENGTH_LONG).show()
        val primary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, pkg)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        }
        try {
            startActivity(primary)
        } catch (e: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg))
            } catch (e2: ActivityNotFoundException) {
                toast(R.string.pengaturan_gagal)
            }
        }
    }

    private fun toast(resId: Int) = Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
}
