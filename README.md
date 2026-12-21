# ChadPlus

Plugin moderasi chat dan kontrol command untuk **Paper 26.2** dengan **Java 25**. ChadPlus tidak membutuhkan plugin tambahan.

## Instalasi

1. Build dengan `mvn clean verify` atau pakai JAR yang sudah diuji. [Unduh ChadPlus-1.2.1.jar](https://raw.githubusercontent.com/RashaRabu/Chadplus/download-v1.2.1/ChadPlus-1.2.1.jar)
2. Salin `ChadPlus-1.2.1.jar` ke folder `plugins/` server, lalu jalankan ulang server. Kalau update dari versi lama, ganti JAR lamanya.
3. Edit file yang dibutuhkan di `plugins/ChadPlus/`, lalu jalankan `/chadplus reload`.

Maven menaruh JAR di `target/ChadPlus-1.2.1.jar`. Saat upgrade dari v1.0, ChadPlus memindahkan pengaturan lama ke file terpisah, termasuk aturan world yang sudah aktif. Salinan config lama disimpan sebagai `config-v1.yml.bak`. File terpisah yang sudah ada tetap dipakai. Preferensi chat, status chat server, dan shadowmute yang masih aktif tetap tersimpan di `state.yml`.

## File konfigurasi

| File | Isi |
| --- | --- |
| `config.yml` | Panjang maksimum chat dan izin format warna. |
| `badwords.yml` | Kata terlarang, karakter pengganti, dan auto-shadowmute. |
| `word-whitelist.yml` | Kata atau frasa yang dikecualikan dari sensor. |
| `command-whitelist.yml` | Daftar command global yang diizinkan saat whitelist aktif. |
| `command-blocklist.yml` | Daftar command yang diblokir di semua world. |
| `hide-plugin.yml` | Daftar command discovery plugin yang disembunyikan dan diblokir. |
| `worlds/world.yml` | Contoh whitelist Overworld dengan nama bawaan `world`. |
| `worlds/world_nether.yml` | Contoh whitelist Nether. |
| `worlds/world_the_end.yml` | Contoh whitelist End. |
| `anti-spam.yml`, `anti-caps.yml`, `anti-advertising.yml` | Pengaturan tiap filter chat. |
| `broadcast.yml` | Rotasi pesan, interval, dan lebar teks tengah. |
| `messages.yml` | Pesan dan notifikasi plugin. |

## Command

| Command | Akses bawaan | Fungsi |
| --- | --- | --- |
| `/shadowmute <nama> <menit> <alasan>` | OP dan console | Selama durasi mute, chat normal pemain itu dikirim kembali hanya ke dirinya. Bisa menargetkan pemain online atau profil offline yang masih ada di cache. |
| `/shadowunmute <nama>` | OP dan console | Cabut shadowmute. |
| `/chattoggle` | Semua pemain | Sembunyikan atau tampilkan chat dari pemain lain. Pemain masih bisa mengirim chat dan melihat pesannya sendiri. |
| `/serverchat <on\|off>` | OP dan console | Buka atau tutup pengiriman chat pemain di seluruh server. |
| `/chadplus reload` | OP dan console | Muat ulang seluruh file konfigurasi dan refresh tab completion. |

Chat toggle berlaku pada chat pemain standar Paper. Broadcast, notifikasi server, dan pesan privat dari command atau plugin lain tetap tampil. Saat chat server ditutup, pemain dengan `chadplus.chat.bypass` masih bisa mengirim chat.

## Whitelist command per world

Contoh isi `worlds/world.yml` untuk mengizinkan `/spawn` dan `/chattoggle` di Overworld.

```yaml
enabled: true
allowed: [spawn, chattoggle]
```

Contoh isi `worlds/world_nether.yml` untuk menutup semua command pemain biasa di Nether.

```yaml
enabled: true
allowed: []
```

Contoh bawaan dimulai dengan `enabled: false`. Untuk world tambahan seperti `lobby`, buat `worlds/lobby.yml`. Kalau nama file berbeda dari nama world di server, isi `world: nama_world` di file itu. Saat whitelist global juga aktif, command harus lolos aturan global dan aturan world.

Tambahkan subcommand ke entri whitelist untuk mengizinkan satu penggunaan saja. Misalnya, `allowed: ['duel leave']` hanya mengizinkan `/duel leave` dengan argumen yang ditulis persis. Entri dengan argumen berlaku untuk label yang ditulis. [Contoh duels.yml](examples/worlds/duels.yml)

Label dapat berupa nama polos seperti `spawn` atau namespace seperti `essentials:spawn`. Tuliskan setiap alias atau label namespaced yang ingin diizinkan. Console menampilkan status whitelist global, jumlah entri aktif, dan world yang memiliki aturan setelah startup dan reload. Izin `chadplus.commands.bypass` melewati blocklist dan whitelist. Aturan berlaku pada command yang diketik pemain dan saran tab. Command yang di-dispatch langsung oleh plugin lain mengikuti aturan plugin tersebut.

Secara bawaan, pemain biasa tidak dapat memakai atau melihat command discovery seperti `/plugins`, `/pl`, `/version`, dan `/help`, termasuk alias namespaced seperti `/bukkit:plugins`. ChadPlus juga menyembunyikan namespace `chadplus:` bagi pemain biasa. Izin `chadplus.plugins.see` mengizinkan discovery. Console, log, dan daftar plugin server tetap memuat ChadPlus.

## Moderasi dan broadcast

- Filter kata mengganti setiap kecocokan dengan `*`. Huruf besar, pengulangan karakter, spasi atau tanda baca di antara huruf, beberapa penggantian angka dan simbol, serta beberapa karakter Unicode serupa ikut diperiksa. Daftar di `word-whitelist.yml` melindungi kata atau frasa yang cocok dari sensor.
- Secara bawaan, tiga pesan yang cocok dengan filter dalam lima menit memberi shadowmute selama 60 menit. Percobaan yang tertahan anti-spam tetap dihitung. Durasi, alasan, ambang, dan jendela waktu bisa diubah di `badwords.yml`.
- Anti-spam memeriksa laju chat dan pesan duplikat berurutan. Anti-caps mengubah pesan yang melewati batas menjadi huruf kecil. Anti-iklan memblokir link, domain bersufiks yang dikonfigurasi, dan IP. Daftar `allowed-hosts` di `anti-advertising.yml` mengizinkan host dan subdomainnya.
- Broadcast berputar sesuai daftar `messages` di `broadcast.yml`. Gunakan warna klasik seperti `&a` atau hex seperti `&#F4C15D`. Awali baris dengan `[center]` untuk menengahkan teks berdasarkan font default Minecraft. Sesuaikan `center-width` jika diperlukan. Pemain dengan `chadplus.chat.colors` juga bisa memakai format warna di chat.
- Izin `chadplus.filter.bypass` melewati filter kata, spam, caps, dan iklan. Semua izin bypass bawaan hanya untuk OP.
