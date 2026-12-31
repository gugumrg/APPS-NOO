# NOO Smart Mobile

Aplikasi Android NOO offline. Setiap perangkat Sales menyimpan database sendiri di penyimpanan internal HP.

## Fitur yang sudah diimplementasikan
- Form NOO dengan kode customer, divisi, nama toko, alamat, desa, kecamatan, jenis pembayaran, limit invoice, limit rupiah, nama pemilik, KTP/NPWP, dan nomor HP.
- Simpan, tampilkan, cari, edit, dan hapus data NOO.
- Database SQLite lokal; data tetap tersimpan setelah aplikasi ditutup.
- Ringkasan jumlah data total dan bulan berjalan.
- Tidak memerlukan login, server, Firebase, atau sinkronisasi cloud.
- GitHub Actions membangun APK debug otomatis setiap ada push ke main.

## Belum tersedia
OCR KTP offline, dropdown wilayah Indonesia berbasis data lokal, foto KTP/toko, tanda tangan digital, ekspor Excel/PDF sesuai template, dan backup/restore ZIP belum diimplementasikan. Dashboard saat ini menampilkan jumlah data, belum grafik historis. Template `FORM NOO TERBARU.xlsx` belum dimasukkan karena file sumber harus tersedia kembali untuk disalin tanpa mengubah layout.

## Build APK
Buka repo di Android Studio (JDK 17, Android SDK 35), lalu jalankan `assembleDebug`.
Atau buka tab **Actions** di GitHub dan unduh artifact **NOO-Smart-Mobile-debug** setelah workflow selesai.

APK debug berada di `app/build/outputs/apk/debug/app-debug.apk`.


## Fondasi Supabase dan GPS (branch pengembangan)

Branch `feature/supabase-hybrid-foundation` menambahkan:
- Skema Supabase awal pada `supabase/migrations/001_srs_noo_schema.sql`.
- Panduan setup dan kontrak sinkronisasi pada `docs/SUPABASE_SETUP.md`.
- Helper pengambilan satu kali GPS pada `GpsCapture.kt`, dengan koordinat, akurasi, dan timestamp.
- Deklarasi izin lokasi Android. Izin tetap harus diminta saat runtime sebelum helper dipanggil.

Tidak ada fitur foto toko atau upload gambar. Formulir NOO kini meminta izin lokasi saat runtime, mengambil titik GPS, menampilkan koordinat/akurasi/waktu, dan menolak penyimpanan bila titik belum tersedia, akurasi lebih dari 100 meter, atau hasil capture lebih lama dari 10 menit. Koordinat, akurasi, dan timestamp disimpan di SQLite serta disertakan dalam backup lokal.
