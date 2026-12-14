# NEAXARA ORVIA

Aplikasi Android untuk monitoring dan investigasi, dikembangkan dengan Java, layout XML, dan AIDE Pro.

- Package: `com.nightwatch.app`
- Android 6.0 ke atas (API 23)
- Backend: Firebase

## Fitur

- Camera Mode dan Monitor Mode (HP kamera dan HP monitor lewat Wi-Fi)
- Koneksi aman: pertukaran kunci ECDH, PIN sesi, dan enkripsi AES-GCM
- Pengaturan aplikasi
- Log EMF, EVP, dan ORB
- Baseline dan ekspor CSV
- Investigasi sensor

## Dalam pengembangan (V2)

- Kamera HP ke HP dengan pairing BLE dan streaming Wi-Fi
- Dukungan CCTV eksternal (ONVIF, RTSP, IP manual)
- Dasar untuk perangkat NIGHTWATCH CAM V-1 (perangkat keras belum tersedia)
- Device Management untuk perangkat IoT

## Catatan keamanan

File berikut sengaja tidak diunggah: `google-services.json`, keystore, dan folder `build`.
Siapa pun yang menjalankan proyek ini harus menambahkan konfigurasi Firebase sendiri.

## Credits

- **Rama Brilian Ramadhan**: pembuat dan pengembang utama NIGHTWATCH

## Status

Proyek pribadi yang masih aktif dikembangkan.

## Kamera yang diuji

- TP-Link Tapo C200 (uji koneksi CCTV lewat RTSP dan ONVIF, port 554 dan 2020)

## Batasan yang diketahui

- Audio dua arah (bicara dari HP ke speaker kamera) tidak tersedia untuk kamera Tapo lewat RTSP/ONVIF, karena kamera hanya mendukung ONVIF Profile S. Fitur bicara tetap memakai aplikasi Tapo.
- Akses dari luar jaringan rumah belum tersedia di NIGHTWATCH. Untuk saat ini RTSP dipakai di Wi-Fi yang sama. Akses jarak jauh yang direncanakan memakai VPN, bukan port forwarding.
- Kontrol PTZ lewat ONVIF belum terverifikasi di semua model dan firmware Tapo.
