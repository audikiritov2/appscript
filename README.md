# SPX Script

Aplikasi Android sederhana (WebView) untuk membuka link Apps Script web app
(`script.google.com/macros/s/.../exec`) seperti aplikasi biasa.

## Fitur

- Tempel link, simpan ke daftar, tap untuk membuka.
- Bisa menerima link lewat menu **Bagikan** (WhatsApp, Chrome, dll).
- Bisa jadi aplikasi bawaan untuk link `script.google.com` (lihat bawah).
- Pencarian, kelompok per divisi, warna dan emoji per aplikasi (tahan lama pada item untuk mengubah).
- Menu ⋮ -> Bagikan APK ke tim (kirim link unduh ke grup WhatsApp).
- Ekspor/Impor daftar lewat menu ⋮: kirim daftar ke grup WhatsApp, anggota lain tinggal Impor.
- Upload foto dan kamera berfungsi di dalam halaman (form laporan, dll).
- Halaman yang meminta login Google otomatis dibuka di Chrome
  (Google memblokir login di WebView).

## Build APK lewat GitHub (bisa dari HP)

1. Buat repo baru di GitHub.
2. Add file -> Upload files -> upload `ScriptLauncher.zip` apa adanya (jangan diekstrak).
3. Add file -> Create new file -> nama file `.github/workflows/build.yml`,
   tempel isi `build-apk.yml`, lalu Commit.
4. Buka tab Actions -> tunggu build Build APK hijau (3-6 menit).
5. Unduh APK di: `https://github.com/<user>/<repo>/releases/latest/download/ScriptLauncher.apk`
6. Install APK (izinkan install dari sumber tidak dikenal).

Jika folder proyek diupload langsung (bukan zip), workflow tetap jalan.

## Daftar link bawaan untuk tim

Edit `app/src/main/java/com/scriptlauncher/app/DefaultLinks.kt`, isi daftar
`DEFAULT_LINKS`, build ulang, lalu bagikan APK ke anggota tim.

## Buka link WhatsApp otomatis di aplikasi ini

Di aplikasi, tekan **Atur buka link otomatis**, pilih **Tambahkan tautan**,
centang `script.google.com`. Cukup sekali per HP (aturan Android 12+).
Tanpa itu, tetap bisa lewat tombol **Bagikan** atau tombol **Tempel**.

## Sinkron daftar tim lewat GitHub (tanpa token)

- Daftar tim ada di `links.json` di repo ini (PUBLIK).
- Menu ⋮ -> **Tarik dari GitHub**: ambil daftar terbaru. Aplikasi juga menarik otomatis saat dibuka.
- Menu ⋮ -> **Simpan ke GitHub**: daftar disalin, halaman edit `links.json` terbuka di Chrome.
  Hapus isi lama, tempel, lalu Commit (perlu login GitHub di Chrome).

## Mode admin (simpan otomatis ke GitHub)

Menu ⋮ -> **Login admin GitHub** -> tempel token fine-grained (hanya repo `appscript`, izin
*Contents: Read and write*). Token disimpan terenkripsi (Android Keystore), tidak masuk APK.
Setelah login, tambah/ubah/hapus link langsung tersimpan ke `links.json`.
