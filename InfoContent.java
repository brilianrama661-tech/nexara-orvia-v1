package com.nightwatch.app;

/** Isi layar informasi: alat tambahan, kebijakan privasi, dan syarat penggunaan. */
public final class InfoContent {
    private InfoContent() { }

    public static final int GEAR = 1, PRIVACY = 2, TERMS = 3;
    /** Isi dua baris ini dengan data pengembang yang sebenarnya sebelum mengunggah ke Play Store. */
    public static final String DEV_NAME = "Rama Brilian Ramadhan";
    public static final String DEV_EMAIL = "ramabrilian91@gmail.com";
    public static final String POLICY_DATE = "10 Desember 2026";

    /** Mengganti {{NAMA}}, {{EMAIL}}, {{TGL}} di teks dengan tiga konstanta di atas. */
    public static String fill(String s) {
        return s.replace("{{NAMA}}", DEV_NAME).replace("{{EMAIL}}", DEV_EMAIL).replace("{{TGL}}", POLICY_DATE);
    }

    public static class Sec {
        public final String tag, title, body;
        public final int color;
        public Sec(String tag, String title, int color, String body) {
            this.tag = tag; this.title = title; this.color = color; this.body = body;
        }
    }

    private static final Sec[] GEAR_SECS = {
        new Sec("PILIH RAKITAN", "Mau dirakit dari apa?", 0xFF2DD4FF,
            "NIGHTWATCH bisa memakai beberapa jenis perangkat sebagai \"kamera\". Semuanya harus berada di Wi-Fi atau LAN yang sama dengan HP Monitor.\n\n• HP Android bekas: paling lengkap. Camera Mode bawaan memberi video, suara, bicara dua arah, volume remote, baterai, serta EMF, EVP, dan ORB.\n• PC, mini PC, laptop bekas, atau Raspberry Pi: lewat program pendamping NIGHTWATCH Node. Dapat video, kotak objek bergerak, suara mikrofon, bicara dua arah lewat speaker, volume remote, dan baterai laptop. Tidak ada EMF dan ORB.\n• ESP32-CAM: video saja. Murah dan kecil.\n• Arduino Uno, Nano, atau Mega: belum bisa dipakai langsung karena tidak punya Wi-Fi dan kamera. Pakai ESP32 atau komputer.\n• Kamera IP atau CCTV komersial (RTSP, Hikvision, Dahua): belum didukung.\n\nProgram NIGHTWATCH Node dan sketch ESP32-CAM ada di paket terpisah (NIGHTWATCH_NODE.zip)."),
        new Sec("RAKIT PC", "CCTV dari PC atau Raspberry Pi, lengkap dengan suara", 0xFFD16BFF,
            "Bahan:\n• Komputer: PC atau laptop bekas, mini PC, atau Raspberry Pi 3, 4, atau 5 (RAM 2 GB cukup).\n• Webcam USB 720p sampai 1080p.\n• Suara, pilih salah satu: speakerphone USB (mikrofon dan speaker dalam satu alat, paling praktis), atau mikrofon USB ditambah speaker aktif AUX 3,5 mm, speaker USB, atau speaker Bluetooth yang sudah dipasangkan ke komputer.\n• Catu daya yang stabil, dan kabel LAN bila bisa. LAN lebih stabil dari Wi-Fi.\n\nLangkah:\n1. Pasang Python 3.9 atau lebih baru.\n2. Jalankan: pip install numpy opencv-python sounddevice psutil\n   Linux dan Raspberry Pi: tambahkan sudo apt install libportaudio2 pulseaudio-utils\n   Windows: tambahkan pip install pycaw comtypes (agar volume bisa diatur dari Monitor).\n3. Jalankan: python nightwatch_node.py\n4. Program mencetak IP dan PIN. Di HP, buka Monitor Mode, isi IP dan PIN, lalu Hubungkan.\n\nDi layar siaran, tombol bicara memutar suara HP-mu di speaker komputer, dan ikon speaker mengatur volume komputer. Agar menyala sendiri saat komputer hidup, buat layanan systemd (Linux, Raspberry Pi) atau Task Scheduler (Windows), dan matikan mode sleep komputer."),
        new Sec("ESP32 / ARDUINO", "Kamera mikro murah", 0xFF34F5A0,
            "ESP32-CAM (AI Thinker):\n• Bahan: modul ESP32-CAM, adaptor USB-serial (FTDI) untuk upload, catu daya 5V 2A yang bagus. Daya lemah adalah penyebab paling umum kamera gagal start.\n• Buka nightwatch_esp32cam.ino di Arduino IDE, isi nama Wi-Fi, kata sandi Wi-Fi, dan PIN, lalu upload.\n• Hasil: video ke Monitor dengan login PIN. Belum ada suara, kotak gerak, baterai, dan volume.\n\nMenambah suara di ESP32 (belum ada programnya):\n• Mikrofon I2S INMP441, amplifier I2S MAX98357A, dan speaker 4 sampai 8 ohm 3 watt. Ini butuh ESP32 biasa atau ESP32-S3 yang punya pin I2S bebas, bukan ESP32-CAM standar.\n\nArduino Uno, Nano, atau Mega:\n• Tidak punya Wi-Fi dan tidak sanggup memproses video, jadi tidak bisa jadi kamera NIGHTWATCH. Cocok sebagai pembaca sensor (PIR, suhu, kontak pintu), tetapi sensor itu belum tersambung ke aplikasi."),
        new Sec("KOMPONEN SUARA", "Mikrofon, amplifier, dan speaker", 0xFFFFC66D,
            "Mikrofon:\n• USB: paling mudah, tinggal colok.\n• INMP441 (I2S, digital): jernih, untuk ESP32 atau Raspberry Pi.\n• MAX9814 (analog dengan AGC): murah, perlu pembaca analog.\n\nAmplifier:\n• PAM8403: analog 2 x 3 watt, daya 5V. Murah dan cukup untuk ruangan.\n• MAX98357A: I2S 3 watt, pasangan INMP441 pada ESP32.\n• TPA3116: lebih keras (12 sampai 24V) untuk ruangan besar.\n\nSpeaker:\n• Speaker 4 atau 8 ohm 3 sampai 5 watt, speaker aktif, atau speakerphone USB.\n\nTips:\n• Jauhkan mikrofon dari speaker supaya tidak berdengung. NIGHTWATCH membisukan mikrofon otomatis saat Monitor sedang bicara.\n• Speaker mengandung magnet. Jauhkan dari HP kamera saat investigasi EMF.\n• Amplifier besar butuh catu daya sendiri; jangan ambil dari pin 5V mikrokontroler."),
        new Sec("PENYANGGA", "Tripod dan dudukan", 0xFF34F5A0,
            "• Tripod mini, holder leher angsa (gooseneck), atau bracket dinding. Pilih yang kokoh: kamera yang bergeser memicu deteksi gerakan palsu.\n• Untuk investigasi EMF, HP kamera harus benar-benar diam dan jauh dari logam besar, speaker, dan kabel listrik.\n• Lensa tambahan clip-on (wide) memperluas sudut pandang ruangan.\n• Jaga lensa tetap bersih; sidik jari menyebabkan flare dan bercak terang."),
        new Sec("DAYA", "Listrik 24 jam", 0xFFFFC66D,
            "• Charger 5V 2A dengan kabel panjang 2 sampai 3 meter supaya kamera bisa dipasang jauh dari stopkontak.\n• Perangkat yang menyala terus menjadi panas. Beri ventilasi, jangan ditutup kain, dan hindari sinar matahari langsung.\n• Baterai HP yang selalu penuh dan panas menua lebih cepat dan bisa menggembung. Jika HP punya fitur batas pengisian (misalnya 80%), aktifkan.\n• Persentase dan status pengisian baterai kamera (HP atau laptop) tampil real-time di layar siaran Monitor. Saat tersisa 15% dan tidak mengisi, HP Monitor bergetar dan menampilkan peringatan.\n• Ketuk ikon baterai untuk melihat detail dan suhu baterai HP kamera."),
        new Sec("SPEAKER HP", "Bicara dua arah dengan HP kamera", 0xFFD16BFF,
            "Tahan tombol Tahan untuk bicara di Monitor. Suara dari mikrofon HP Monitor langsung keluar dari speaker kamera. Suara dari sekitar kamera bisa didengarkan lewat tombol suara.\n\nSpeaker yang bisa dipasang di HP kamera:\n• Speaker HP bawaan: paling mudah, tetapi kecil.\n• Speaker Bluetooth: ada jeda sekitar 0,2 sampai 0,5 detik.\n• Speaker aktif lewat kabel AUX 3,5 mm (atau adaptor USB-C ke 3,5 mm): jeda paling kecil dan stabil.\n• Speaker USB lewat adaptor OTG.\n\nVolume jarak jauh: ketuk ikon speaker di kiri atas layar siaran, lalu geser slider. Volume kamera ikut berubah saat itu juga. Kalau tombol volume fisik ditekan di kamera, slider di Monitor ikut bergerak. Ikon speaker mencoret merah berarti volume 0. Rute suara kamera (HP, KABEL, BT, atau USB) ditampilkan di bawah slider."),
        new Sec("CAHAYA MALAM", "Night vision dan lampu", 0xFFFFC66D,
            "• Kamera HP umumnya punya filter IR, sehingga lampu infrared murah (850 nm) nyaris tidak membantu.\n• Lebih efektif: lampu LED redup berwarna hangat atau lampu tidur yang tetap menyala, atau kamera dengan sensor yang bagus di cahaya rendah.\n• Webcam USB dan ESP32-CAM sebagian punya mode malam sendiri. Hasilnya berbeda-beda.\n• Ingat: debu dan serangga dekat lampu IR menghasilkan orb. Lihat panduan Mengenal Anomali Visual."),
        new Sec("JARINGAN", "Wi-Fi yang stabil", 0xFF34F5A0,
            "• Pasang router dekat atau pakai access point tambahan. Wi-Fi lemah menurunkan FPS. Untuk komputer dan Raspberry Pi, kabel LAN paling stabil.\n• Di router, beri kamera alamat IP tetap (DHCP reservation) supaya IP tidak berubah-ubah.\n• Jangan membuka port ke internet (port forwarding). Video dan suara belum dienkripsi, jadi pakai hanya di Wi-Fi rumah tepercaya.\n• Hindari Wi-Fi publik atau jaringan bersama yang tidak kamu kontrol."),
        new Sec("PEMBANDING", "Alat kedua untuk verifikasi", 0xFF3B82F6,
            "• EMF meter terpisah (misalnya jenis tri-axis) sebagai pembanding sensor magnet HP.\n• Termometer inframerah dan perekam suara terpisah bila ingin menguatkan data.\n• Cocokkan waktu CSV dari alat kedua dengan laporan NIGHTWATCH. Anomali yang hanya muncul di satu alat biasanya gangguan alat itu sendiri."),
        new Sec("ETIKA", "Pasang dengan bertanggung jawab", 0xFFFF4D6A,
            "• Pasang kamera hanya di properti milikmu atau dengan izin pemiliknya.\n• Beri tahu penghuni, tamu, dan pekerja bahwa ada kamera dan perekam suara. Jangan pasang di kamar mandi, ruang ganti, atau kamar orang lain.\n• Di banyak negara, merekam percakapan orang diam-diam melanggar hukum. Kamu bertanggung jawab atas penggunaannya.\n• HP kamera menampilkan indikator saat ada monitor yang terhubung. NIGHTWATCH tidak dirancang untuk berjalan tersembunyi."),
    };

    private static final Sec[] PRIVACY_SECS = {
        new Sec("RINGKASAN", "Ringkasan kebijakan", 0xFF34F5A0,
            "Berlaku sejak: {{TGL}}.\n\nDokumen ini menjelaskan bagaimana aplikasi NIGHTWATCH memproses data di perangkat Anda. Ringkasannya:\n• Aplikasi tidak memerlukan akun atau pendaftaran.\n• Video, suara, dan data sensor dikirim langsung antarperangkat milik Anda melalui jaringan Wi-Fi lokal. Data tidak dikirim ke server pengembang.\n• Fitur opsional (mati secara bawaan): jika Anda menyalakan Simpan otomatis ke Google Drive, potongan rekaman video diunggah ke akun Google Drive milik Anda sendiri.\n• Aplikasi tidak memuat iklan, pelacak, analitik, maupun SDK pihak ketiga.\n• Rekaman, log, dan laporan disimpan di perangkat Anda (dan di Google Drive Anda sendiri bila Anda menyalakan fitur opsional itu). Anda yang menentukan apakah berkas tersebut dibagikan.\n• Video dan suara belum dienkripsi selama transmisi. Gunakan hanya pada jaringan Wi-Fi tepercaya.\n\nPenjelasan lengkap tersedia pada bagian berikut."),
        new Sec("1", "Identitas pengembang", 0xFF2DD4FF,
            "Aplikasi NIGHTWATCH dikembangkan dan dikelola oleh {{NAMA}} (\"kami\"). Kebijakan ini menjelaskan data apa yang diproses aplikasi, untuk apa, di mana disimpan, dan hak Anda atas data tersebut.\n\nPertanyaan tentang privasi dapat dikirim ke: {{EMAIL}}."),
        new Sec("2", "Data yang diproses aplikasi", 0xFF2DD4FF,
            "Aplikasi memproses data berikut hanya di perangkat Anda dan di jaringan lokal Anda:\n\na) Gambar dari kamera HP. Dipakai untuk pratinjau, siaran langsung ke HP monitor, deteksi gerakan, dan deteksi cahaya (ORB). Gambar dikirim ke HP monitor sebagai rangkaian foto JPEG.\n\nb) Suara dari mikrofon. Dipakai untuk (1) siaran suara ke monitor jika Anda menyalakannya, (2) analisis anomali suara (EVP) berupa pengukuran level, dan (3) rekaman video jika Anda menekan tombol rekam. Pada mode bicara, suara mikrofon HP monitor dikirim ke speaker HP kamera. Aplikasi tidak mengubah suara menjadi teks dan tidak mengenali pembicara.\n\nc) Sensor medan magnet (EMF). Dipakai untuk membaca perubahan medan magnet di sekitar HP.\n\nd) Status HP kamera: persentase baterai, status pengisian, suhu baterai, volume media, dan jenis speaker yang aktif (speaker HP, kabel, Bluetooth, atau USB). Dikirim ke HP monitor agar Anda bisa memantau dan mengatur volume dari jauh.\n\ne) Informasi koneksi: alamat IP perangkat di Wi-Fi dan PIN enam digit. PIN dibuat acak oleh HP kamera setiap Camera Mode dibuka.\n\nf) Berkas buatan Anda: rekaman video, log EMF (CSV), dan laporan investigasi (teks).\n\ng) Pengaturan: kualitas video, sensitivitas deteksi, pengaturan tampilan, serta alamat IP dan PIN kamera terakhir yang Anda masukkan di Monitor agar tidak perlu mengetik ulang.\n\nh) NIGHTWATCH Node. Program pendamping untuk komputer, Raspberry Pi, atau ESP32 yang Anda jalankan sendiri memakai protokol dan pengamanan PIN yang sama dengan HP kamera. Data yang diproses serupa (video, suara, status baterai dan volume) dan tetap hanya berpindah di jaringan lokal Anda.\n\nAplikasi tidak meminta dan tidak memproses lokasi, kontak, pesan, daftar aplikasi, nomor telepon, atau identitas iklan."),
        new Sec("3", "Cara data dipakai", 0xFF2DD4FF,
            "Data dipakai hanya untuk menjalankan fitur yang Anda pilih: menampilkan siaran, mengirim dan memutar suara, mendeteksi gerakan, EMF, EVP, dan ORB, menampilkan baterai dan volume, menyimpan rekaman, log, dan laporan, serta menjaga koneksi aman dengan PIN.\n\nKami tidak memakai data untuk iklan, pembuatan profil, pelatihan model, atau tujuan lain di luar fitur tersebut."),
        new Sec("4", "Apakah data dikirim ke kami atau pihak lain?", 0xFF34F5A0,
            "Ke pengembang: tidak. Aplikasi tidak memiliki server milik pengembang, tidak memerlukan akun, dan tidak mengirim video, suara, data sensor, maupun status baterai ke pengembang. Ke pihak ketiga hanya bila Anda sendiri menyalakan fitur opsional Google Drive (dijelaskan di bawah).\n\nSecara bawaan, satu-satunya perpindahan data terjadi langsung antara perangkat kamera (HP atau NIGHTWATCH Node) dan HP monitor melalui koneksi TCP di jaringan Wi-Fi yang sama. Izin INTERNET dipakai untuk koneksi jaringan lokal tersebut dan, hanya jika Anda menyalakannya, untuk mengunggah video ke Google Drive Anda sendiri.\n\nPengecualian opsional: Simpan otomatis ke Google Drive. Jika Anda menyalakannya dan masuk dengan akun Google, potongan rekaman video diunggah langsung dari HP kamera ke Google Drive Anda lewat HTTPS, ke folder NightWatch yang dibuat aplikasi. Aplikasi hanya meminta izin drive.file, sehingga hanya bisa melihat dan menghapus berkas yang dibuatnya sendiri. Aplikasi juga menghapus video lama di folder itu setelah batas hari yang Anda pilih. Token izin disimpan di penyimpanan privat aplikasi dan dihapus saat Anda memutuskan Google Drive. Setelah sampai di Drive, data itu tunduk pada kebijakan privasi Google. Pengembang tidak menerima salinan apa pun.\n\nKami tidak menjual data pribadi dan tidak membagikannya untuk iklan. Aplikasi tidak memuat SDK iklan, analitik, atau pelaporan kerusakan dari pihak ketiga."),
        new Sec("5", "Izin yang diminta dan alasannya", 0xFF2DD4FF,
            "• Kamera (CAMERA): menampilkan pratinjau, menyiarkan gambar, dan merekam video di Camera Mode.\n• Mikrofon (RECORD_AUDIO): siaran suara kamera, analisis EVP, rekaman video, dan bicara dari HP monitor ke kamera.\n• Internet (INTERNET) dan status jaringan (ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE): koneksi antar-HP di jaringan lokal, menampilkan alamat IP, dan (jika Anda menyalakannya) mengunggah ke Google Drive serta memeriksa apakah sedang memakai Wi-Fi.\n• Pengaturan audio (MODIFY_AUDIO_SETTINGS): mengatur volume HP kamera dari monitor dan membaca jenis speaker yang aktif.\n• Tetap menyala (WAKE_LOCK): menjaga layar dan koneksi tetap aktif saat menjadi kamera atau monitor.\n• Getar (VIBRATE): getaran saat ada kejadian terdeteksi atau baterai kamera rendah.\n\nIzin kamera dan mikrofon diminta saat dibutuhkan. Anda dapat mencabutnya kapan saja di Setelan Android; fitur yang bergantung padanya akan berhenti bekerja."),
        new Sec("6", "Penyimpanan dan penghapusan data", 0xFF2DD4FF,
            "Rekaman video, log CSV, dan laporan disimpan di folder khusus aplikasi di penyimpanan Anda, yaitu Android/data/com.nightwatch.app/files/ (subfolder Movies dan Documents). Aplikasi tidak menulis ke galeri atau folder umum.\n\nPengaturan disimpan di penyimpanan privat aplikasi. Termasuk alamat IP dan PIN kamera terakhir yang Anda masukkan di Monitor; data ini tidak keluar dari HP.\n\nAnda dapat menghapus berkas kapan saja lewat pengelola berkas. Menghapus data aplikasi atau mencopot pemasangan menghapus pengaturan dan berkas di folder tersebut. Tombol Hapus di EMF LOG membersihkan log yang tampil di layar. Kami tidak punya salinan apa pun, jadi berkas yang Anda hapus tidak dapat kami pulihkan.\n\nBila Simpan otomatis ke Google Drive aktif, potongan video ditampung sementara di folder Movies/NightWatch pada folder tersebut, diunggah, lalu dihapus dari HP (bisa diubah di Setelan). Salinan di Drive Anda kelola sendiri."),
        new Sec("7", "Keamanan", 0xFFFFC66D,
            "• Login PIN: HP monitor tidak mengirim PIN langsung. Aplikasi memakai tantangan acak dan hash SHA-256. Setelah lima kali salah, koneksi dikunci 30 detik.\n• Satu monitor aktif dalam satu waktu.\n• Video, suara, dan data sensor belum dienkripsi saat melewati Wi-Fi. Orang lain yang berada di jaringan yang sama dan memiliki kemampuan teknis berpotensi menyadapnya.\n• Karena itu: gunakan hanya di Wi-Fi rumah tepercaya dengan kata sandi kuat, jangan membuka port ke internet, dan jangan memakai Wi-Fi publik.\n• Anda bertanggung jawab menjaga kerahasiaan PIN dan keamanan HP serta jaringan Anda.\n\nTidak ada sistem yang sepenuhnya aman. Kami berupaya menjaga aplikasi sederhana dan minim data justru untuk mengurangi risiko."),
        new Sec("8", "Privasi orang lain dan penggunaan yang bertanggung jawab", 0xFFFF4D6A,
            "Kamera dan mikrofon dapat menangkap orang lain, seperti keluarga, tamu, pekerja, dan tetangga. Anda bertanggung jawab untuk:\n• memasang kamera hanya di properti milik Anda atau dengan izin pemiliknya;\n• memberi tahu orang yang mungkin terekam, termasuk adanya perekaman suara;\n• tidak merekam di tempat yang sangat pribadi, seperti kamar mandi dan ruang ganti;\n• mematuhi hukum yang berlaku tentang perekaman dan pengawasan.\n\nNIGHTWATCH tidak dirancang untuk memata-matai. HP kamera menampilkan layar Camera Mode dan indikator saat monitor terhubung, dan aplikasi tidak berjalan tersembunyi. Penggunaan untuk mengawasi orang tanpa sepengetahuan dan persetujuannya dilarang."),
        new Sec("9", "Anak-anak", 0xFF2DD4FF,
            "NIGHTWATCH bukan aplikasi untuk anak di bawah 13 tahun, dan kami tidak dengan sengaja mengumpulkan data dari anak-anak. Karena aplikasi tidak mengumpulkan data pengguna ke server mana pun, tidak ada profil anak yang kami simpan. Jika Anda menyimpan rekaman anak-anak di HP Anda, Anda sendiri yang menjadi pengendali rekaman tersebut."),
        new Sec("10", "Hak dan kendali Anda", 0xFF34F5A0,
            "Karena semua data berada di perangkat Anda, kendali penuh ada pada Anda:\n• melihat dan membagikan berkas rekaman, CSV, dan laporan;\n• menghapus berkas dan data aplikasi kapan saja;\n• mencabut izin kamera, mikrofon, dan lainnya di Setelan Android;\n• berhenti memakai aplikasi kapan saja dengan mencopotnya.\n\nKami berupaya menyelaraskan praktik ini dengan prinsip pelindungan data pribadi, termasuk Undang-Undang Nomor 27 Tahun 2022 tentang Pelindungan Data Pribadi (Indonesia). Jika Anda berada di wilayah lain, hak yang Anda miliki menurut hukum setempat tetap berlaku. Hubungi kami di {{EMAIL}} untuk pertanyaan atau permintaan apa pun."),
        new Sec("11", "Berbagi laporan dan rekaman", 0xFFFFC66D,
            "Laporan investigasi, CSV, dan rekaman tidak dibagikan otomatis. Jika Anda mengirimkannya ke orang lain (misalnya lewat aplikasi pesan atau surel), data itu tunduk pada kebijakan layanan yang Anda pilih dan menjadi tanggung jawab Anda. Periksa isi berkas sebelum membagikan, karena rekaman dapat memuat wajah dan suara orang."),
        new Sec("12", "Layanan pihak ketiga", 0xFF2DD4FF,
            "Aplikasi ini berjalan di Android dan didistribusikan lewat toko aplikasi (misalnya Google Play). Sistem Android dan toko aplikasi mungkin mengumpulkan data menurut kebijakan mereka sendiri, di luar kendali kami. Jika Anda menyalakan fitur Google Drive, video Anda disimpan oleh Google di akun Anda menurut syarat dan kebijakan privasi Google. Aplikasi tidak memuat layanan pihak ketiga lainnya."),
        new Sec("13", "Retensi data", 0xFF2DD4FF,
            "Kami tidak menyimpan data pengguna. Berkas dan pengaturan di perangkat Anda bertahan sampai Anda menghapusnya atau mencopot aplikasi. Log EMF yang tampil di layar Monitor hanya ada di memori aplikasi dan hilang saat aplikasi ditutup, kecuali Anda menyimpannya sebagai CSV."),
        new Sec("14", "Perubahan kebijakan", 0xFF2DD4FF,
            "Kami dapat memperbarui kebijakan ini bila fitur aplikasi berubah atau hukum mengharuskan. Tanggal berlaku di bagian atas akan diperbarui. Perubahan penting akan diberitahukan lewat pembaruan aplikasi. Dengan terus memakai aplikasi setelah perubahan berlaku, Anda menyetujui kebijakan yang baru."),
        new Sec("15", "Kontak", 0xFF34F5A0,
            "Pengembang: {{NAMA}}\nSurel: {{EMAIL}}\n\nJika Anda memiliki pertanyaan, keberatan, atau laporan terkait privasi, hubungi alamat di atas."),
    };

    private static final Sec[] TERMS_SECS = {
        new Sec("RINGKASAN", "Ringkasan ketentuan", 0xFF34F5A0,
            "Berlaku sejak: {{TGL}}.\n\nDengan memasang atau menggunakan NIGHTWATCH, Anda menyetujui syarat dan ketentuan ini. Aplikasi ini adalah alat bantu pengawasan properti dan pengamatan sensor. Ketentuan pokoknya:\n• Gunakan aplikasi hanya pada properti milik Anda atau dengan izin pemiliknya.\n• Beri tahu orang yang mungkin terekam, termasuk adanya perekaman suara.\n• Hasil pembacaan sensor (EMF, EVP, ORB) bukan bukti ilmiah maupun paranormal.\n• Aplikasi tidak dimaksudkan sebagai satu-satunya sarana pengamanan jiwa atau properti.\n• Anda bertanggung jawab atas kepatuhan terhadap hukum yang berlaku."),
        new Sec("1", "Layanan", 0xFF2DD4FF,
            "NIGHTWATCH menjadikan satu HP Android sebagai kamera dan HP lain sebagai monitor di jaringan Wi-Fi yang sama. Fitur mencakup siaran video dan suara, bicara dua arah, deteksi gerakan, pembacaan EMF, analisis anomali suara (EVP), deteksi cahaya melayang (ORB), pemantauan baterai dan volume HP kamera, rekaman lokal, serta laporan investigasi. Aplikasi juga dapat tersambung ke NIGHTWATCH Node, program pendamping yang dijalankan pengguna sendiri pada komputer, Raspberry Pi, atau ESP32-CAM."),
        new Sec("2", "Penggunaan yang diizinkan", 0xFF34F5A0,
            "Anda boleh memakai aplikasi untuk mengawasi rumah, usaha, atau properti milik Anda, atau properti yang pemiliknya telah mengizinkan, serta untuk pengamatan hobi dan investigasi sesuai hukum yang berlaku."),
        new Sec("3", "Larangan", 0xFFFF4D6A,
            "Anda dilarang:\n• memasang kamera atau merekam suara di properti atau ruang pribadi orang lain tanpa izin;\n• memata-matai, membuntuti, atau mengawasi seseorang tanpa sepengetahuan dan persetujuannya;\n• merekam di tempat yang sangat pribadi, seperti kamar mandi, ruang ganti, atau kamar tidur orang lain;\n• menyebarkan rekaman yang melanggar privasi, martabat, atau hak orang lain;\n• memakai aplikasi untuk tindakan melawan hukum, atau untuk mengakali pengamanan perangkat dan jaringan orang lain;\n• membuka akses kamera ke internet umum tanpa pengamanan tambahan."),
        new Sec("4", "Tanggung jawab pengguna", 0xFFFFC66D,
            "Anda bertanggung jawab atas: izin dan pemberitahuan kepada orang yang mungkin terekam; kepatuhan pada hukum perekaman dan pengawasan di tempat Anda; keamanan Wi-Fi, PIN, dan perangkat Anda; serta penyimpanan dan penyebaran rekaman yang Anda buat."),
        new Sec("5", "Sifat fitur EMF, EVP, dan ORB", 0xFFD16BFF,
            "EMF dibaca dari sensor magnet HP, EVP dari perubahan level suara mikrofon, dan ORB dari bintik cahaya di gambar. Ini pembacaan sensor biasa untuk hobi dan investigasi. Hasilnya bukan alat ukur ilmiah atau medis, bukan bukti aktivitas paranormal, dan dapat dipicu oleh kabel listrik, logam, speaker, debu, serangga, pantulan cahaya IR, dan noise mikrofon. Laporan investigasi hanya menyatakan ada atau tidaknya perubahan yang belum dijelaskan."),
        new Sec("6", "Bukan sistem keselamatan", 0xFFFF4D6A,
            "NIGHTWATCH tidak boleh dijadikan satu-satunya sarana untuk keamanan jiwa atau properti, pengawasan medis, atau pemantauan bayi dan orang sakit. Koneksi dapat terputus, baterai dapat habis, dan deteksi dapat meleset atau salah. Selalu sediakan cadangan pengamanan lain."),
        new Sec("7", "Keselamatan perangkat", 0xFFFFC66D,
            "Menyalakan kamera, layar, dan Wi-Fi terus-menerus membuat HP panas dan menguras baterai. Pasang HP di tempat berventilasi, jangan ditutup, jauhkan dari bahan mudah terbakar, dan pantau suhu serta baterai. Kami tidak bertanggung jawab atas kerusakan baterai atau perangkat akibat pemakaian terus-menerus."),
        new Sec("8", "Tanpa jaminan", 0xFF2DD4FF,
            "Aplikasi diberikan sebagaimana adanya dan sebagaimana tersedia, tanpa jaminan apa pun, tersurat maupun tersirat, termasuk kecocokan untuk tujuan tertentu, keakuratan deteksi, dan ketersediaan tanpa gangguan. Perilaku dapat berbeda antar-HP dan versi Android."),
        new Sec("9", "Batas tanggung jawab", 0xFF2DD4FF,
            "Sejauh diizinkan hukum, pengembang tidak bertanggung jawab atas kerugian tidak langsung, kehilangan data, kerusakan perangkat, atau akibat dari pemakaian yang melanggar syarat ini atau hukum. Tidak ada yang dalam syarat ini membatasi hak yang tidak dapat dikesampingkan menurut hukum yang berlaku."),
        new Sec("10", "Kekayaan intelektual", 0xFF2DD4FF,
            "Aplikasi, tampilan, dan kodenya dimiliki pengembang. Anda mendapat hak pakai pribadi yang tidak eksklusif dan tidak dapat dipindahtangankan. Rekaman dan berkas yang Anda buat tetap milik Anda."),
        new Sec("11", "Perubahan dan penghentian", 0xFF2DD4FF,
            "Kami dapat memperbarui aplikasi dan syarat ini dari waktu ke waktu. Anda dapat berhenti memakai aplikasi kapan saja dengan mencopotnya. Pelanggaran syarat ini dapat membuat kami menghentikan dukungan terhadap Anda."),
        new Sec("12", "Hukum yang berlaku dan kontak", 0xFF34F5A0,
            "Syarat ini tunduk pada hukum Republik Indonesia. Pertanyaan: {{NAMA}}, {{EMAIL}}."),
    };

    public static Sec[] sections(int kind) {
        return kind == GEAR ? GEAR_SECS : kind == PRIVACY ? PRIVACY_SECS : TERMS_SECS;
    }

    public static String title(int kind) {
        return kind == GEAR ? "Alat & Perangkat" : kind == PRIVACY ? "Kebijakan Privasi" : "Syarat & Ketentuan";
    }

    public static String subtitle(int kind) {
        return kind == GEAR ? "Merakit HP, PC, Raspberry Pi, atau ESP32 jadi CCTV"
             : kind == PRIVACY ? "NIGHTWATCH • berlaku sejak " + POLICY_DATE
             : "NIGHTWATCH • berlaku sejak " + POLICY_DATE;
    }

    /** Seluruh isi sebagai teks biasa, untuk dibagikan. */
    public static String asText(int kind) {
        StringBuilder b = new StringBuilder();
        b.append(title(kind).toUpperCase()).append("\n").append(subtitle(kind)).append("\n\n");
        Sec[] s = sections(kind);
        for (int i = 0; i < s.length; i++) {
            b.append(s[i].tag).append(". ").append(s[i].title).append("\n").append(fill(s[i].body)).append("\n\n");
        }
        return b.toString();
    }

    /** Dipakai laporan investigasi. */
    public static String reportFactors() {
        return "FAKTOR PENJELAS BIASA YANG HARUS DIPERIKSA DULU\n 1. Infrared/night vision: debu, serangga, atau tetesan dekat lensa memantulkan cahaya IR jadi bola terang (orb).\n 2. Deteksi gerakan: gorden, bayangan kendaraan, lampu kendaraan, dan pantulan di dinding/lantai terbaca sebagai gerakan.\n 3. Kompresi video: ghosting dan artefak membuat orang tampak transparan, berbayang, atau menembus benda.\n 4. FPS rendah: gerakan tampak patah-patah atau melayang karena sebagian tahapan gerak tidak terekam.\n 5. Sensor CMOS: lens flare dan cahaya berlebih bisa membentuk bayangan mirip sosok, apalagi pada gambar hitam-putih.\n";
    }
}
