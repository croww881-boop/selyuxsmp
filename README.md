# SelyuXSmpCore 1.0.0 — Paper 1.21.11

Sumber plugin Java untuk server Paper 1.21.11 (Java 21). Project ini adalah implementasi awal mandiri, bukan hasil rename binary DonutSMP dan bukan salinan kode internal DonutSMP.

## Fitur yang benar-benar diimplementasikan

- `/selyu`, `/selyu reload`, `/selyu setspawn`
- `/balance` (`/bal`, `/money`) dan `/pay`
- `/sethome`, `/home`, `/delhome` dengan batas home
- `/spawn` dengan lokasi yang diset admin
- `/tpa` dan `/tpaccept` dengan timeout serta warmup teleport
- `/shop` dengan kategori dan item yang diatur di `config.yml`
- Penyimpanan saldo dan home per UUID dalam file YAML
- Pesan prefix dan warna `&` serta warna hex `&#RRGGBB`

## Yang belum diimplementasikan

Arsip `legacy-configs/` menyimpan 129 file konfigurasi hasil penyesuaian untuk referensi/migrasi. File-file tersebut berasal dari format konfigurasi plugin lain; tidak otomatis aktif pada implementasi Java ini. Fitur lanjutan seperti auction house, friends, teams, crates, shards, scoreboard/tab custom, leaderboard, cross-server sync, Redis, MySQL/MongoDB, dan dialog Paper native masih memerlukan modul kode masing-masing. Jangan menganggap semua fitur konfigurasi lama sudah berjalan hanya karena file YAML-nya ada.

Tidak ada license key komersial yang disertakan. Jika ingin sistem lisensi online, perlu server License API milik penerbit dan endpoint/secret publik yang dirancang aman; jangan menaruh private signing key di dalam plugin.

## Build menjadi JAR

Persyaratan: JDK 21 dan Maven 3.9+.

Windows:
```powershell
mvn clean package
```

Linux:
```bash
mvn clean package
```

Hasil build berada di `target/SelyuXSmpCore-1.1.0.jar`.

Dependensi Paper API diambil dari repositori resmi PaperMC saat build. Build tidak dapat dijalankan offline tanpa Paper API dan plugin Maven yang sudah tersimpan di cache.

## Instalasi

1. Build project dengan Maven.
2. Salin `target/SelyuXSmpCore-1.1.0.jar` ke folder `plugins/` server Paper 1.21.11.
3. Jalankan server sekali untuk membuat `plugins/SelyuXSmpCore/config.yml`.
4. Atur `config.yml`, lalu gunakan `/selyu setspawn` sebagai OP.
5. Restart server atau jalankan `/selyu reload`.

## Catatan kompatibilitas

- Gunakan Java 21.
- Target API: Paper 1.21.11.
- Tidak perlu Vault untuk ekonomi internal sederhana ini.
- Data disimpan di `plugins/SelyuXSmpCore/players/<uuid>.yml`.
- Backup folder plugin sebelum update atau menghapus data pemain.


## Added modules (v1.1.0 source update)

### Auction House
- `/ah` opens a read-only listing browser.
- `/ah sell <price>` lists the item in your main hand.
- `/ah buy <listing-id>` purchases a listing.
- `/ah cancel <listing-id>` returns your own listing.
- Listings are stored in `plugins/SelyuXSmpCore/auction.yml`.

### Friends
- `/friend list`
- `/friend add <online-player>`
- `/friend accept <player>`
- `/friend remove <player>`
- Data is stored in `social.yml`.

### Teams
- `/team create <name>`
- `/team invite <online-player>`
- `/team accept`
- `/team leave`
- `/team info`
- Teams support up to 10 members. Invites are session-only and expire on restart.

### Shards and Crates
- `/shards` displays your shard count.
- `/shards give <player> <amount>` (admin permission).
- `/crate open` consumes one shard and grants a random reward.
- `/crate give <player>` (admin permission) grants one shard/key.
- Shard balances are stored in `crates.yml`.

## Build
Requires JDK 21 and Maven 3.9+. Run `mvn clean package`.
The resulting plugin JAR is created in `target/`.
