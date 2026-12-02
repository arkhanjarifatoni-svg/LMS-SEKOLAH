# EXAM CBT

**Browser ujian Android untuk aplikasi CBT berbasis web.** Cocok dipakai bersama Moodle, Google Form, maupun aplikasi CBT sekolah lainnya, selama ujiannya dibuka lewat alamat web (HTTPS/HTTP).

*English summary: EXAM CBT is a lightweight Android exam browser for any web-based CBT or quiz platform. It opens one exam address, blocks navigation to other sites, locks the screen (Home/Recents disabled via screen pinning), and lets students exit on their own right after they submit. Built with Kotlin, Jetpack Compose and Android WebView. Apache-2.0.*

Gratis, tanpa iklan, dan kodenya terbuka agar bisa disesuaikan oleh sekolah lain.

## Fitur
- Satu kolom alamat ujian. Cukup masukkan alamat dari sekolah, lalu tekan **MULAI UJIAN**.
- Penguncian layar (*screen pinning*): tombol Home dan Recents nonaktif selama ujian. Jika kunci terlepas, halaman ujian ditutup layar peringatan sampai dikunci lagi.
- Tombol Kembali dinonaktifkan selama ujian.
- Hanya domain ujian beserta subdomainnya (misalnya halaman login SSO sekolah) yang bisa dibuka. Halaman lain diblokir.
- Blokir screenshot dan perekaman layar biasa, jendela popup, akses file, konten campuran HTTP/HTTPS, dan sertifikat HTTPS tidak valid.
- **Siswa keluar sendiri setelah mengirim jawaban**, tanpa menunggu pengawas. Layar "Ujian selesai" muncul dan penguncian terlepas.
- PIN pengawas untuk keadaan darurat (4 angka, berbeda tiap hari dalam seminggu).

## Cara pakai

**Siswa**
1. Buka aplikasi, masukkan alamat ujian, tekan **MULAI UJIAN**.
2. Saat muncul kotak konfirmasi Android (sematkan layar), pilih **Mulai/OK**.
3. Kerjakan ujian. Setelah menekan kirim/selesai, layar **Ujian selesai** muncul. Tekan **TUTUP APLIKASI**.

**Pengawas (hanya jika darurat)**
1. Ketuk tulisan **EXAM CBT** di bilah atas 7 kali dengan cepat.
2. Masukkan PIN hari itu (lihat `pin-pengawas.html`, buka di komputer pengawas).
3. Lima kali salah memasukkan PIN mengunci dialog selama 5 menit.

## Menyesuaikan untuk sekolah Anda
Semua pengaturan ada di bagian atas `app/src/main/java/id/sekolah/cbt/MainActivity.kt`:

| Pengaturan | Fungsi |
|---|---|
| `RAHASIA_PIN` | Kunci acak untuk menghitung PIN. **Wajib diganti** dengan teks acak milik sekolah Anda, dan harus sama dengan `RAHASIA` di `pin-pengawas.html`. |
| `ZONA_WAKTU` | Zona waktu untuk menentukan hari: `Asia/Jakarta` (WIB), `Asia/Makassar` (WITA), `Asia/Jayapura` (WIT). Samakan dengan `ZONA` di `pin-pengawas.html`. |
| `POLA_SELESAI` | Daftar potongan alamat halaman yang menandakan jawaban sudah dikirim. |
| `WAJIB_KUNCI_LAYAR` | `true` = ujian hanya tampil saat layar terkunci. `false` = tetap tampil walau kunci tidak aktif. |

Nama yang tampil di HP diatur lewat `android:label` di `app/src/main/AndroidManifest.xml`.

### Mengenali "jawaban sudah dikirim"
- **Moodle:** dikenali otomatis, yaitu saat halaman hasil dari percobaan kuis yang sedang dikerjakan terbuka (termasuk saat waktu habis dan terkirim otomatis).
- **Google Form:** dikenali otomatis lewat `/formResponse`.
- **Aplikasi CBT lain:** lihat alamat halaman yang muncul tepat setelah tombol kirim, lalu tambahkan potongannya ke `POLA_SELESAI`, misalnya:
  ```kotlin
  private val POLA_SELESAI = listOf("/formResponse", "/ujian/selesai")
  ```
  Pilih potongan yang hanya muncul setelah kirim, supaya siswa tidak ter-keluar di tengah ujian.
- Aplikasi yang **tidak mengubah alamat** saat kirim (halaman satu muka) tidak bisa dikenali. Untuk itu gunakan PIN pengawas.

Selalu uji dengan satu ujian percobaan sebelum dipakai ujian sungguhan.

## Batasan keamanan
Ini adalah browser ujian, bukan lingkungan ujian bersertifikat.
- Penguncian layar bisa dilepas siswa dengan menahan tombol Kembali + Recents (atau gestur setara). Ujian lalu tertutup, tetapi aplikasi tidak bisa mencegahnya sepenuhnya. Penguncian penuh memerlukan HP kiosk milik sekolah (Device Owner/MDM).
- Aplikasi tidak bisa mencegah kamera kedua atau perangkat lain.
- PIN pengawas hanya 7 nilai yang berulang tiap minggu, dan kunci rahasia tertanam di APK. Ganti `RAHASIA_PIN` secara berkala (misalnya tiap semester) dan bangun ulang APK.
- JavaScript diaktifkan karena platform ujian membutuhkannya. Tidak ada jembatan JavaScript ke kode aplikasi.
- Jumlah kali aplikasi masuk ke latar belakang dicatat lokal di perangkat dan tidak dikirim ke server mana pun.

## Build
Workflow `../.github/workflows/build-apk.yml` membangun proyek ini dari folder `CBT-Sekolah` (Java 17, Gradle 8.13).
Hasil: `app/build/outputs/apk/debug/app-debug.apk`.

## Privasi
Aplikasi hanya menyimpan alamat ujian terakhir di penyimpanan privat aplikasi. Tidak ada data yang dikirim ke server pengembang. Kata sandi dan jawaban ujian ditangani sepenuhnya oleh platform ujian sekolah.

## Lisensi
Apache-2.0. Lihat `LICENSE`.
