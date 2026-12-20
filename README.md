# ChadPlus

Plugin moderasi chat dan kontrol command untuk **Paper 26.2** dengan **Java 25**. ChadPlus tidak membutuhkan plugin tambahan.

## Instalasi

1. Build dengan `mvn clean verify` atau pakai JAR yang sudah diuji. [Unduh ChadPlus-1.0.0.jar](https://raw.githubusercontent.com/RashaRabu/Chadplus/ee7c22b72738c863fc0aea93c411c553360d8047/ChadPlus-1.0.0.jar)
2. Salin `ChadPlus-1.0.0.jar` ke folder `plugins/` server, lalu jalankan ulang server.
3. Edit `plugins/ChadPlus/config.yml` sesuai aturan server. Jalankan `/chadplus reload` untuk menerapkannya.

Maven menaruh JAR di `target/ChadPlus-1.0.0.jar`. Preferensi chat, status chat server, dan shadowmute yang masih aktif disimpan di `plugins/ChadPlus/state.yml`. Perubahan otomatis disimpan tiap dua detik saat ada data baru dan saat shutdown normal.

## Command

| Command | Akses bawaan | Fungsi |
| --- | --- | --- |
| `/shadowmute <nama> <menit> <alasan>` | OP dan console | Selama durasi mute, chat normal pemain itu dikirim kembali hanya ke dirinya. Bisa menargetkan pemain online atau profil offline yang masih ada di cache. |
| `/shadowunmute <nama>` | OP dan console | Cabut shadowmute. |
| `/chattoggle` | Semua pemain | Sembunyikan atau tampilkan chat dari pemain lain. Pemain masih bisa mengirim chat dan melihat pesannya sendiri. |
| `/serverchat <on\|off>` | OP dan console | Buka atau tutup pengiriman chat pemain di seluruh server. |
| `/chadplus reload` | OP dan console | Muat ulang konfigurasi dan refresh tab completion. |

Chat toggle berlaku pada chat pemain standar Paper. Broadcast, notifikasi server, dan pesan privat dari command atau plugin lain tetap tampil. Saat chat server ditutup, pemain dengan `chadplus.chat.bypass` masih bisa mengirim chat.

## Kontrol command

Secara bawaan, pemain biasa tidak dapat memakai atau melihat command discovery seperti `/plugins`, `/pl`, `/version`, dan `/help`, termasuk alias namespaced seperti `/bukkit:plugins`. ChadPlus juga menyembunyikan namespace `chadplus:` bagi pemain biasa. Console, log, dan daftar plugin server tetap memuat ChadPlus. `chadplus.plugins.see` mengizinkan discovery.

Contoh di bawah memblokir `/msg` secara global dan menerapkan daftar izin berbeda di dua world. `whitelist-enabled: true` juga mewajibkan command ada di `allowed` secara global. Daftar kosong untuk suatu world menutup semua command pemain di world itu.

```yaml
commands:
  hide-plugin: true
  blocked: [msg, tell, w]
  whitelist-enabled: false
  allowed: [spawn, leave, chattoggle]
  worlds:
    lobby: [spawn, chattoggle]
    arena: [leave, chattoggle]
```

Label dapat berupa nama polos seperti `spawn` atau namespace seperti `essentials:spawn`. Alias dari command yang sama dapat ikut diizinkan bila labelnya menunjuk ke command terdaftar yang sama. `chadplus.commands.bypass` memberikan bypass blocker dan whitelist. Aturan berlaku pada command yang diketik pemain dan saran tab. Command yang plugin lain dispatch langsung serta daftar plugin yang ditampilkan plugin eksternal perlu dikelola di plugin tersebut.

## Moderasi dan broadcast

- Filter kata mengganti setiap kecocokan dengan `*`. Huruf besar, pengulangan karakter, spasi atau tanda baca di antara huruf, beberapa penggantian angka/simbol, dan beberapa karakter Unicode serupa ikut diperiksa. `toxic.allowed` melindungi kata atau frasa yang cocok dari sensor.
- Secara bawaan, tiga pesan yang cocok dengan filter dalam lima menit memberi shadowmute selama 60 menit. Percobaan yang tertahan anti-spam tetap dihitung. Durasi, alasan, ambang, dan jendela waktu bisa diubah.
- Anti-spam memeriksa laju chat dan pesan duplikat berurutan. Anti-caps mengubah pesan yang melewati batas menjadi huruf kecil. Anti-iklan memblokir link, domain bersufiks yang dikonfigurasi, dan IP. `advertising.allowed-hosts` mengizinkan host dan subdomainnya.
- Broadcast berputar sesuai isi `broadcast.messages`. Gunakan warna klasik seperti `&a` atau hex seperti `&#F4C15D`. Awali baris dengan `[center]` untuk menengahkan teks berdasarkan font default Minecraft. Sesuaikan `broadcast.center-width` jika diperlukan. Pemain dengan `chadplus.chat.colors` juga bisa memakai format warna di chat.
- `chadplus.filter.bypass` melewati filter kata, spam, caps, dan iklan. Semua izin bypass bawaan hanya untuk OP.
