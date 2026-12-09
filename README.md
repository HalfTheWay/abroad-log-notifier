# Abroad Log Notifier & TORN TamperMonkey Bridge

Aplikasi Android pendamping **Torn Abroad Purchase Log (`torn-abroad-log.user.js`)** untuk alarm mendarat tepat waktu & pemanggil data baru Torn API v2.

## 1. Instalasi Aplikasi Android (`.apk`)
1. Download `AbroadLogNotifier.apk`: https://github.com/HalfTheWay/abroad-log-notifier/releases/latest/download/AbroadLogNotifier.apk
2. Install APK (izinkan *Install unknown apps* jika diminta). Mulai v2.0+ update bisa langsung timpa tanpa uninstall.
3. Buka aplikasi → aktifkan **Izin Notifikasi** & **Izin Alarm Tepat**.
4. **HP Xiaomi / HyperOS:** tahan ikon app → Info aplikasi → Penghemat baterai pilih **Tidak ada pembatasan** & aktifkan **Autostart**.
5. Tekan **Salin Token**. *(Opsional: pasang Widget **Abroad Log Notifier** di layar utama).*

## 2. Instalasi Script TamperMonkey
1. Pakai browser yang mendukung TamperMonkey (Kiwi / Lemur / Edge / Firefox).
2. Buka https://github.com/HalfTheWay/abroad-log-notifier/blob/main/torn-abroad-log.user.js → ketuk **`Raw`** → **Install / Update**.
3. Di `https://www.torn.com`, buka panel pesawat **Abroad Log → Setelan**:
   - Isi Custom API Key Torn (`basic, log, travel, items`).
   - Di **Aplikasi Android**, centang aktif, pastikan alamat `http://127.0.0.1:8765`, tempel **Token**, lalu tekan **Tes koneksi** & **Tes notifikasi di HP**.
