// ==UserScript==
// @name         Torn Abroad Purchase Log
// @namespace    calvin.torn.abroadlog
// @version      2.6.1
// @description  Mencatat riwayat beli & jual item di luar negeri dari log Torn API (digabung per penerbangan), lengkap dengan negara, quick travel, dan sinkronisasi penuh ke aplikasi Android Abroad Log Notifier.
// @match        https://www.torn.com/*
// @run-at       document-idle
// @noframes
// @grant        GM_getValue
// @grant        GM_setValue
// @grant        GM_deleteValue
// @grant        GM_xmlhttpRequest
// @grant        GM_registerMenuCommand
// @connect      api.torn.com
// @connect      127.0.0.1
// @connect      localhost
// @connect      *
// ==/UserScript==

(function () {
  'use strict';

  if (window.top !== window.self) return;
  if (window.__ablLoaded) return;
  window.__ablLoaded = true;
  
  var LOG_BUY = 4201, LOG_SELL = 4211, LOG_DEP = 6000, LOG_ARR = 6003, HOME_ID = 1;
  var IDS_ALL = [LOG_BUY, LOG_SELL, LOG_DEP, LOG_ARR], IDS_FULL = [LOG_BUY, LOG_SELL, LOG_DEP], IDS_EXT = [LOG_SELL, LOG_DEP];
  var VERSION = '2.6.1', API = 'https://api.torn.com/v2', PAGE = 100, MAX_PAGES = 300;
  var OVERLAP_DEEP = 72 * 3600, OVERLAP_QUICK = 15 * 60, DEEP_EVERY = 6 * 3600, RAW_KEEP = 7 * 86400, ITEM_TTL = 6 * 3600;
  var STALE_AUTO = 5 * 60, STALE_OPEN = 60, ROWS_STEP = 60, LONGPRESS = 450;
  var K = { key: 'abl_key', data: 'abl_data', meta: 'abl_meta', bucket: 'abl_b_', halt: 'abl_halt', lock: 'abl_lock', areas: 'abl_areas', areasAuto: 'abl_areas_auto', visit: 'abl_visit', items: 'abl_items', cfg: 'abl_cfg', travel: 'abl_travel', trips: 'abl_trips', bridged: 'abl_bridged' };
  var K_AREA = ['area', 'area_id'];
  var TRAVEL_URL = 'https://www.torn.com/page.php?sid=travel';
  var KEY_URL = 'https://www.torn.com/preferences.php#tab=api?step=addNewKey&title=AbroadLog&user=basic,log,travel&torn=items';
  var APK_URL = 'https://github.com/HalfTheWay/abroad-log-notifier/releases/latest/download/AbroadLogNotifier.apk';
  
  function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }
  function nowTs() { return Math.floor(Date.now() / 1000); }
  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]; }); }
  function pad(n) { return (n < 10 ? '0' : '') + n; }
  function money(n) { return n == null || !isFinite(n) ? '—' : '$' + Math.round(n).toLocaleString('en-US'); }
  function qtyFmt(n) { return n == null || !isFinite(n) ? '?' : Math.round(n).toLocaleString('en-US'); }
  function hash(str) { var h = 5381; for (var i = 0; i < str.length; i++) h = ((h << 5) + h + str.charCodeAt(i)) | 0; return (h >>> 0).toString(36); }
  function toNum(v) { if (v == null || v === '' || typeof v === 'boolean') return null; if (typeof v === 'number') return isFinite(v) ? v : null; var n = Number(String(v).replace(/[$,\s]/g, '')); return isFinite(n) ? n : null; }
  
  var I18N = {
    id: {
      close: 'Tutup', sync: 'Sinkron', syncing: 'Menyinkron…', tabLog: 'Riwayat', tabSum: 'Ringkasan', tabSet: 'Setelan', tabs: 'Tab',
      fabLabel: 'Abroad Log dan quick travel', fabFly: ' · Terbang', fabLand: ', mendarat {t}', fabAbroad: ' · Di luar negeri', fabHosp: ' (rumah sakit)', fabHome: ' · Di Torn City', fabTapTravel: ' · ketuk = quick travel, tekan lama = panel',
      errNotJson: 'Respons bukan JSON (HTTP {s}).', errNet: 'Tidak bisa menghubungi api.torn.com. Cek koneksi.', errTimeout: 'Permintaan ke api.torn.com timeout.',
      e1: 'API key kosong.', e2: 'API key salah. Salin ulang dari pengaturan API Torn.', e5: 'Terlalu banyak request (maks 100/menit). Coba lagi sebentar lagi.', e8: 'IP kamu diblokir sementara oleh Torn karena terlalu banyak error key.', e9: 'API Torn sedang dinonaktifkan.', e10: 'Pemilik key sedang di federal jail.', e13: 'Key dinonaktifkan sementara (pemilik tidak online lebih dari 7 hari).', e14: 'Batas baca harian key tercapai.', e16: 'Akses key kurang untuk data ini. Pakai Custom key yang mencentang user → log dan user → basic (atau key Full Access).', e17: 'Backend Torn error. Coba lagi nanti.', e18: 'Key sedang di-pause oleh pemiliknya.', e24: 'API Torn ditutup sementara.', eGeneric: 'Torn API error {code}{text}.',
      rateWait: 'Kena limit Torn, menunggu 15 detik…', haltKey: 'API key ditolak Torn, jadi sinkron otomatis dijeda. Tempel key baru di Setelan.', haltAccess: 'Akses key kurang, jadi sinkron otomatis dijeda. Buat key baru lewat Setelan.', haltOther: 'Torn menolak sementara (kode {code}), sinkron otomatis dijeda.', needKey: 'Isi API key dulu di Setelan.',
      syncFull: 'Mengambil seluruh riwayat dari log Torn…', syncQuick: 'Memeriksa transaksi baru…', syncExt: 'Melengkapi riwayat jual & penerbangan…', syncPage: 'Mengambil log… halaman {p} · {n} catatan baru', syncNew: '{n} catatan baru · ', syncNone: 'Sudah terbaru · ', syncTotal: '{n} total',
      testBadKey: 'Key Torn berisi 16 karakter huruf/angka.', testing: 'Menguji key…', testOk: 'Key bisa membaca log. Mulai sinkron…', testTravelFail: 'Log terbaca, tapi status pesawat gagal: {e}',
      trQuick: 'Quick travel', trNoKey: 'Isi API key supaya warna pesawat mengikuti status', trAgency: 'Travel Agency', trUnk: 'Status belum diketahui', trWaiting: 'Menunggu status dari Torn…', trFly: 'Sedang terbang', trLandsAt: 'mendarat {t}', trLeft: 'sisa {cd}', trLanding: 'mendarat…', trNeedPerm: 'Waktu mendarat butuh izin <b>user → travel</b> di API key. Buat key baru lewat Setelan.', trEtaErr: 'Waktu mendarat belum terbaca: {e}', trCalc: 'menghitung waktu mendarat…', trFlightBtn: 'Penerbangan', trHosp: 'Di rumah sakit luar negeri', trAbroad: 'Sedang di luar negeri', trIn: 'Di {x}', trPage: 'Terdeteksi dari halaman Torn', trAbroadSub: 'Di luar negeri', trShop: 'Toko / pulang', trHome: 'Di Torn City', trReady: 'Siap berangkat', trErrNoState: 'Respons status dari Torn tidak terbaca.', trErrNoEta: 'respons perjalanan tidak memuat waktu mendarat', trErrNoRead: 'respons perjalanan tidak terbaca', trErrNoDest: 'respons perjalanan tidak memuat tujuan',
      agoNever: 'belum pernah sinkron', agoNow: 'baru saja', agoMin: '{n} mnt lalu', agoHr: '{n} jam lalu', agoDay: '{n} hari lalu',
      itemUnknown: 'Item tidak dikenal', itemNum: 'Item #{n}', statusLine: 'Sinkron {ago} · {n} catatan', noKeyStatus: 'Belum ada API key', loadingHist: 'Memuat riwayat…',
      pToday: 'Hari ini', pYest: 'Kemarin', p7: '7 hari', p30: '30 hari', pAll: 'Semua', pCustom: 'Custom', allItems: 'Semua item', filterItem: 'Filter item', filter: 'Filter', filterMin: 'Ciutkan filter', filterMax: 'Bentangkan filter',
      kAll: 'Semua', kBuy: 'Beli', kSell: 'Jual', kindLabel: 'Jenis transaksi', from: 'Dari', to: 'Sampai', rangeSwap: 'Tanggal mulai lebih akhir dari tanggal akhir, jadi urutannya ditukar.', rangeHint: 'Kosongkan salah satu untuk rentang terbuka. Tanggal mengikuti zona waktu di Setelan ({z}).', zoneTct: 'TCT', zoneLocal: 'lokal',
      emptyKeyT: 'Mulai dengan API key', emptyKeyB: 'Buka tab Setelan, tempel key Torn kamu, lalu riwayat pembelian luar negeri akan ditarik dari log Torn.', emptyNoneT: 'Belum ada transaksi tercatat', emptyNoneB: 'Tekan Sinkron. Kalau sudah pernah belanja di luar negeri tapi tetap kosong, cek Setelan → Diagnostik.', emptyFilterT: 'Tidak ada data di filter ini', emptyFilterB: 'Coba periode yang lebih panjang atau pilih Semua item.',
      unitItem: 'item', sellWord: 'jual', sellTag: 'Jual', moreBtn: 'Tampilkan lagi ({n} tersisa)', kinds: '{n} jenis item', rowUnreadable: 'Entri log tidak terbaca', rowPartial: '• belum terbaca penuh', detailId: 'ID log {id} · {iso}', detailRaw: '(data mentah hanya disimpan untuk catatan 7 hari terakhir)', tripFlight: 'Penerbangan', tripTx: '{n} transaksi', tripMore: '+{n} lagi',
      sumSpent: 'Total belanja', sumSold: 'Total penjualan', sumQtyBuy: 'Jumlah item dibeli', sumQtySell: 'Jumlah item dijual', sumTx: 'Jumlah transaksi', sumAvg: 'Rata-rata per item', sumUnread: '+{n} tak terbaca', itemMarket: ' · nilai pasar {m}', itemBuy: '{q} pcs · rata-rata {a} · {n}x beli{d}', itemSell: 'Jual {q} pcs · rata-rata {a} · {n}x · total {t}', sumNote: 'Nilai pasar adalah market value dari Torn, bukan harga jual aktual dan sebelum biaya jual.',
      sAndroid: 'Aplikasi Android',
      aIntro: 'Kirim waktu mendarat dan data status ke aplikasi Abroad Log Notifier di HP/tablet ini. Alarm dipasang langsung oleh sistem Android sehingga tetap tepat waktu walau tab ditutup. Script hanya menghubungi alamat lokal (127.0.0.1), tanpa mengirim key Torn.',
      aChk: 'Kirim jadwal & sinkron ke aplikasi Android', aUrlLabel: 'Alamat aplikasi', aTokenLabel: 'Token (dari aplikasi)', aUrlPh: 'http://127.0.0.1:8765', aTokenPh: 'Tempel token dari aplikasi', aTokenNew: 'Tempel token baru untuk mengganti', aSaveTok: 'Simpan Token', aDelTok: 'Hapus token', aTokDelConfirm: 'Hapus token aplikasi Android?', aTokDeleted: 'Token dihapus.', aTokBad: 'Token minimal 16 karakter huruf/angka.',
      aLeadLabel: 'Pengingat sebelum mendarat', aLead30: '30 dtk', aLead60: '1 mnt', aLead120: '2 mnt', aLead300: '5 mnt',
      aHospChk: 'Notif saat masuk rumah sakit luar negeri', aNewTxChk: 'Notif saat ada transaksi luar negeri baru',
      aHospTitle: 'TORN: Rumah Sakit Luar Negeri', aNewTxTitle: 'TORN: Transaksi Baru', aNewTxBody: '{n} transaksi luar negeri baru tercatat (total {t}).',
      aTest: 'Tes koneksi', aTestPhone: 'Tes notifikasi di HP', aApkBtn: 'Download APK Android', aTesting: 'Menghubungi aplikasi…', aConnected: 'Terhubung ke aplikasi.',
      aPhoneSent: 'Tes terkirim. Kunci layar atau pindah aplikasi: notifikasi muncul 5 detik lagi, mendarat 35 detik lagi.',
      aSaved: 'Pengaturan aplikasi tersimpan.', aBadUrl: 'Alamat harus http://127.0.0.1:PORT atau IP Wi-Fi lokal HP (mis. 192.168.x.x:PORT).', aErrConfig: 'Isi alamat dan token dulu.', aErrUnreach: 'Aplikasi tidak terjangkau. Pastikan server di aplikasi menyala dan alamat/port benar.', aErrTimeout: 'Aplikasi tidak menjawab (timeout).', aErrToken: 'Token salah. Salin ulang dari aplikasi.', aErrOther: 'Aplikasi menolak ({c}).',
      aLastOk: 'Terakhir: jadwal terkirim jam {t} (mendarat {e}).', aLastFail: 'Terakhir gagal jam {t}: {m}', aPingInfo: 'Aplikasi terhubung. Izin notifikasi: {n}, alarm tepat: {x}.', aYes: 'ya', aNo: 'belum',
      aWarnExact: 'Aplikasi belum diberi izin alarm tepat, jadi notifikasi bisa telat.', aWarnNotif: 'Aplikasi belum diberi izin notifikasi.', nHome: 'Torn City',
      sApi: 'API key', sLook: 'Tampilan', sDev: 'Perangkat lain', sBackup: 'Cadangan', sArea: 'Area → negara', sDiag: 'Diagnostik', hKeyOn: 'Tersimpan', hKeyOff: 'Belum diisi', hOn: 'Aktif', hOff: 'Mati', hAreas: '{n} area', hRecords: '{n} catatan',
      apiSaved: 'Key tersimpan di perangkat ini. ', apiIntro: 'Skrip ini cukup memakai Custom key dengan empat izin: <b>user → log</b> (riwayat beli), <b>user → basic</b> (status pesawat), <b>user → travel</b> (waktu mendarat), dan <b>torn → items</b> (nama item). Key hanya dikirim ke api.torn.com.', apiBtn: 'Buat Custom key otomatis', apiStep1: 'Tekan tombol di atas. Torn membuka Custom Key Builder dengan nama AbroadLog dan izin yang sudah terisi.', apiStep2: 'Pastikan <b>log</b>, <b>basic</b>, <b>travel</b>, dan <b>items</b> tercentang, lalu buat key-nya.', apiStep3: 'Salin key, kembali ke sini, tempel di kolom di bawah.', apiPhNew: 'Tempel key baru untuk mengganti', apiPh: 'Tempel API key (16 karakter)', apiSave: 'Simpan & Reload', apiDel: 'Hapus key',
      tzLabel: 'Zona waktu', tzLocal: 'Waktu lokal', thLabel: 'Tema', thDark: 'Gelap', thLight: 'Terang', hintLocal: 'Lokal {h} jam', langLabel: 'Bahasa / Language', hfLabel: 'Format jam', hfAuto: 'Otomatis', hf12: '12 jam', hf24: '24 jam', hfNote: 'Otomatis mengikuti yang dilaporkan browser-mu (sekarang {v} jam).', tctNote: 'TCT selalu 24 jam, dan waktu mendarat diberi label "TCT".', posLabel: 'Posisi tombol', posLeft: 'Kiri bawah', posRight: 'Kanan bawah', posNote: 'Seret tombol pesawat untuk memindahkannya ke mana saja.', tapLabel: 'Aksi ketuk tombol pesawat', tapPanel: 'Ketuk = panel', tapTravel: 'Ketuk = quick travel', tapNote: 'Tekan lama tombol pesawat untuk membuka panel.', autoChk: 'Sinkron otomatis saat halaman Torn dibuka',
      devText: 'Riwayat diambil dari log Torn. Di perangkat lain cukup pasang skrip ini, isi key yang sama, lalu tekan Sinkron.', devFull: 'Sinkron ulang penuh', devReparse: 'Baca ulang data mentah',
      bkExpJson: 'Ekspor JSON', bkCopyJson: 'Salin JSON', bkExpCsv: 'Ekspor CSV', bkPaste: 'Atau tempel isi JSON cadangan di sini', bkMerge: 'Gabungkan JSON', bkWipe: 'Hapus data lokal',
      areaText: 'Torn hanya menyimpan nomor area di tiap pembelian. Nama negara dipelajari otomatis dari kunjungan dan item khas negara.', areaNone: 'Belum ada catatan dengan data area.', areaDetected: 'Terdeteksi otomatis', areaManual: 'Diatur manual', areaPending: 'Belum terdeteksi', areaPendingSub: 'Menunggu kunjungan', areaN: 'Area {a}', areaOld: '{n} catatan lama belum punya data area. Tekan <b>Sinkron ulang penuh</b> untuk melengkapinya.',
      diagText: '{n} catatan tersimpan, {b} belum terbaca penuh{l}.', diagLoaded: ' (dari {n} yang sedang dimuat)', diagSample: 'Salin 3 sampel mentah', diagStatus: 'Salin data status pesawat',
      delConfirm: 'Hapus API key dari perangkat ini? Riwayat lokal tetap ada.', keyDeleted: 'Key dihapus.', fullConfirm: 'Ambil ulang seluruh riwayat dari log Torn?', wipeConfirm: 'Hapus semua riwayat lokal di perangkat ini?', wiped: 'Data lokal dihapus.',
      jsonCopied: 'JSON disalin ke clipboard.', copyFail: 'Gagal menyalin. Pakai Ekspor JSON.', downloading: 'Mengunduh {n}', fileFail: 'Gagal membaca file.', reparsed: '{n} catatan dibaca ulang.', jsonBad: 'JSON tidak valid.', formatBad: 'Format cadangan tidak dikenali.', imported: 'Impor selesai: {a} baru{s}.', importSkipped: ', {n} dilewati', sampleCopied: 'Sampel disalin.', sampleNone: 'Belum ada data untuk disalin.', statusCopied: 'Data status disalin.', menuOpen: 'Buka Abroad Log', menuTravel: 'Quick travel (Travel Agency)'
    },
    en: {
      close: 'Close', sync: 'Sync', syncing: 'Syncing…', tabLog: 'History', tabSum: 'Summary', tabSet: 'Settings', tabs: 'Tabs',
      fabLabel: 'Abroad Log and quick travel', fabFly: ' · Flying', fabLand: ', lands {t}', fabAbroad: ' · Abroad', fabHosp: ' (hospital)', fabHome: ' · In Torn City', fabTapTravel: ' · tap = quick travel, long-press = panel',
      errNotJson: "Response isn't JSON (HTTP {s}).", errNet: "Can't reach api.torn.com. Check your connection.", errTimeout: 'The request to api.torn.com timed out.',
      e1: 'The API key is empty.', e2: 'That API key is wrong.', e5: 'Too many requests (max 100/min).', e8: 'IP temporarily blocked by Torn.', e9: 'Torn API switched off.', e10: 'Key owner in federal jail.', e13: 'Key temporarily disabled.', e14: 'Daily read limit reached.', e16: 'Key lacks user → log / user → basic permission.', e17: 'Torn backend error.', e18: 'Key is paused.', e24: 'Torn API closed.', eGeneric: 'Torn API error {code}{text}.',
      rateWait: 'Hit rate limit, waiting 15 seconds…', haltKey: 'API key rejected, auto-sync paused.', haltAccess: 'Insufficient key access, auto-sync paused.', haltOther: 'Torn refused (code {code}), auto-sync paused.', needKey: 'Add your API key in Settings first.',
      syncFull: 'Pulling full history from Torn log…', syncQuick: 'Checking for new transactions…', syncExt: 'Filling in sells & flights…', syncPage: 'Pulling log… page {p} · {n} new records', syncNew: '{n} new records · ', syncNone: 'Up to date · ', syncTotal: '{n} total',
      testBadKey: 'A Torn key is 16 letters/digits.', testing: 'Testing key…', testOk: 'Key can read the log. Starting sync…', testTravelFail: 'Log readable, flight status failed: {e}',
      trQuick: 'Quick travel', trNoKey: 'Add an API key for live status colors', trAgency: 'Travel Agency', trUnk: 'Status unknown', trWaiting: 'Waiting for status…', trFly: 'Flying', trLandsAt: 'lands {t}', trLeft: '{cd} left', trLanding: 'landing…', trNeedPerm: 'Landing time needs <b>user → travel</b> permission.', trEtaErr: "Can't read landing time: {e}", trCalc: 'calculating landing time…', trFlightBtn: 'Flight', trHosp: 'In hospital abroad', trAbroad: 'Abroad', trIn: 'In {x}', trPage: 'Detected from page', trAbroadSub: 'Abroad', trShop: 'Shop / go home', trHome: 'In Torn City', trReady: 'Ready to fly', trErrNoState: 'Unreadable status response.', trErrNoEta: 'no landing time', trErrNoRead: 'unreadable travel response', trErrNoDest: 'no destination',
      agoNever: 'never synced', agoNow: 'just now', agoMin: '{n} min ago', agoHr: '{n} h ago', agoDay: '{n} d ago',
      itemUnknown: 'Unknown item', itemNum: 'Item #{n}', statusLine: 'Synced {ago} · {n} records', noKeyStatus: 'No API key yet', loadingHist: 'Loading history…',
      pToday: 'Today', pYest: 'Yesterday', p7: '7 days', p30: '30 days', pAll: 'All', pCustom: 'Custom', allItems: 'All items', filterItem: 'Filter by item', filter: 'Filters', filterMin: 'Collapse filters', filterMax: 'Expand filters',
      kAll: 'All', kBuy: 'Buy', kSell: 'Sell', kindLabel: 'Transaction type', from: 'From', to: 'To', rangeSwap: 'Start date is after end date, swapped.', rangeHint: 'Dates follow time zone in Settings ({z}).', zoneTct: 'TCT', zoneLocal: 'local',
      emptyKeyT: 'Start with an API key', emptyKeyB: 'Open Settings and paste your Torn key.', emptyNoneT: 'No transactions yet', emptyNoneB: 'Hit Sync to load history.', emptyFilterT: 'Nothing under this filter', emptyFilterB: 'Try a longer period or All items.',
      unitItem: 'items', sellWord: 'sold', sellTag: 'Sell', moreBtn: 'Show more ({n} left)', kinds: '{n} kinds of items', rowUnreadable: 'Unreadable log entry', rowPartial: '• partial', detailId: 'Log ID {id} · {iso}', detailRaw: '(raw data kept for last 7 days)', tripFlight: 'Flight', tripTx: '{n} transactions', tripMore: '+{n} more',
      sumSpent: 'Total spent', sumSold: 'Total sold', sumQtyBuy: 'Items bought', sumQtySell: 'Items sold', sumTx: 'Transactions', sumAvg: 'Average per item', sumUnread: '+{n} unread', itemMarket: ' · market value {m}', itemBuy: '{q} pcs · avg {a} · bought {n}x{d}', itemSell: 'Sold {q} pcs · avg {a} · {n}x · total {t}', sumNote: "Market value is Torn's market value before selling fees.",
      sAndroid: 'Android app',
      aIntro: 'Send landing times and status to the Abroad Log Notifier Android app on this device. System alarms fire accurately even if the tab is closed.',
      aChk: 'Send landing schedule & sync to Android app', aUrlLabel: 'App address', aTokenLabel: 'Token (from app)', aUrlPh: 'http://127.0.0.1:8765', aTokenPh: 'Paste token from app', aTokenNew: 'Paste a new token to replace it', aSaveTok: 'Save Token', aDelTok: 'Delete token', aTokDelConfirm: 'Delete Android app token?', aTokDeleted: 'Token deleted.', aTokBad: 'Token must be at least 16 letters/digits.',
      aLeadLabel: 'Reminder before landing', aLead30: '30 s', aLead60: '1 min', aLead120: '2 min', aLead300: '5 min',
      aHospChk: 'Notify when hospitalized abroad', aNewTxChk: 'Notify on new abroad transactions',
      aHospTitle: 'TORN: Hospital Abroad', aNewTxTitle: 'TORN: New Transaction', aNewTxBody: '{n} new abroad transactions logged (total {t}).',
      aTest: 'Test connection', aTestPhone: 'Test phone notification', aApkBtn: 'Download Android APK', aTesting: 'Contacting app…', aConnected: 'Connected to the app.',
      aPhoneSent: 'Test sent: preview in 5s, landing in 35s.',
      aSaved: 'App settings saved.', aBadUrl: 'Address must be http://127.0.0.1:PORT or phone LAN IP (e.g. 192.168.x.x:PORT).', aErrConfig: 'Fill in address and token first.', aErrUnreach: "Can't reach the app.", aErrTimeout: 'App timed out.', aErrToken: 'Wrong token.', aErrOther: 'App refused ({c}).',
      aLastOk: 'Last: sent at {t} (landing {e}).', aLastFail: 'Last failed at {t}: {m}', aPingInfo: 'Connected. Notifications: {n}, exact alarm: {x}.', aYes: 'yes', aNo: 'not yet',
      aWarnExact: 'Exact-alarm permission missing.', aWarnNotif: 'Notification permission missing.', nHome: 'Torn City',
      sApi: 'API key', sLook: 'Display', sDev: 'Other devices', sBackup: 'Backup', sArea: 'Area → country', sDiag: 'Diagnostics', hKeyOn: 'Saved', hKeyOff: 'Not set', hOn: 'On', hOff: 'Off', hAreas: '{n} areas', hRecords: '{n} records',
      apiSaved: 'Key saved on this device. ', apiIntro: 'Needs Custom key with <b>user → log</b>, <b>user → basic</b>, <b>user → travel</b>, and <b>torn → items</b>.', apiBtn: 'Create Custom key automatically', apiStep1: 'Tap button above.', apiStep2: 'Ensure log, basic, travel, items are checked.', apiStep3: 'Copy key and paste below.', apiPhNew: 'Paste new key', apiPh: 'Paste API key (16 chars)', apiSave: 'Save & Reload', apiDel: 'Delete key',
      tzLabel: 'Time zone', tzLocal: 'Local time', thLabel: 'Theme', thDark: 'Dark', thLight: 'Light', hintLocal: 'Local {h}h', langLabel: 'Bahasa / Language', hfLabel: 'Clock format', hfAuto: 'Auto', hf12: '12-hour', hf24: '24-hour', hfNote: 'Auto follows browser ({v}h).', tctNote: 'TCT is always 24h.', posLabel: 'Button position', posLeft: 'Bottom left', posRight: 'Bottom right', posNote: 'Drag the plane button anywhere.', tapLabel: 'Plane tap action', tapPanel: 'Tap = panel', tapTravel: 'Tap = quick travel', tapNote: 'Long-press opens panel.', autoChk: 'Auto-sync when Torn opens',
      devText: 'History is synced from Torn logs.', devFull: 'Full re-sync', devReparse: 'Re-read raw data',
      bkExpJson: 'Export JSON', bkCopyJson: 'Copy JSON', bkExpCsv: 'Export CSV', bkPaste: 'Paste backup JSON here', bkMerge: 'Merge JSON', bkWipe: 'Delete local data',
      areaText: 'Country names are detected automatically from trips & items.', areaNone: 'No records with area data yet.', areaDetected: 'Auto-detected', areaManual: 'Manual', areaPending: 'Pending', areaPendingSub: 'Waiting for trip', areaN: 'Area {a}', areaOld: '{n} older records lack area data.',
      diagText: '{n} records stored, {b} not fully read{l}.', diagLoaded: ' (of {n} loaded)', diagSample: 'Copy 3 raw samples', diagStatus: 'Copy status data',
      delConfirm: 'Delete API key?', keyDeleted: 'Key deleted.', fullConfirm: 'Full re-sync from Torn log?', wipeConfirm: 'Delete all local history?', wiped: 'Local data deleted.',
      jsonCopied: 'JSON copied.', copyFail: 'Copy failed.', downloading: 'Downloading {n}', fileFail: 'Failed reading file.', reparsed: '{n} records re-read.', jsonBad: 'Invalid JSON.', formatBad: 'Unknown format.', imported: 'Imported: {a} new{s}.', importSkipped: ', {n} skipped', sampleCopied: 'Samples copied.', sampleNone: 'Nothing to copy.', statusCopied: 'Status copied.', menuOpen: 'Open Abroad Log', menuTravel: 'Quick travel (Travel Agency)'
    }
  };
  var DAY_NAMES = { id: ['Min', 'Sen', 'Sel', 'Rab', 'Kam', 'Jum', 'Sab'], en: ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'] };
  var MON_NAMES = { id: ['Jan', 'Feb', 'Mar', 'Apr', 'Mei', 'Jun', 'Jul', 'Agu', 'Sep', 'Okt', 'Nov', 'Des'], en: ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'] };
  var langAuto = null;
  function detectLang() { if (langAuto) return langAuto; var l = ''; try { l = (navigator.languages && navigator.languages[0]) || navigator.language || ''; } catch (e) {} langAuto = /^(id|in)(\b|-|_|$)/i.test(String(l)) ? 'id' : 'en'; return langAuto; }
  function lang() { var l = S.cfg && S.cfg.lang; return l === 'id' || l === 'en' ? l : detectLang(); }
  function T(key, v) { var s = I18N[lang()][key]; if (s == null) s = I18N.id[key]; if (s == null) return key; if (v) s = s.replace(/\{(\w+)\}/g, function (m, k) { return v[k] != null ? v[k] : m; }); return s; }

  var store = {
    get: function (k, d) { try { var v = typeof GM_getValue === 'function' ? GM_getValue(k) : localStorage.getItem(k); if (v == null || v === '') return d; return JSON.parse(v); } catch (e) { return d; } },
    set: function (k, v) { var s = JSON.stringify(v); if (typeof GM_setValue === 'function') GM_setValue(k, s); else localStorage.setItem(k, s); },
    del: function (k) { if (typeof GM_deleteValue === 'function') GM_deleteValue(k); else localStorage.removeItem(k); }
  };
  
  var S = {
    meta: readMeta(), bk: {}, dirty: {}, loaded: false, rev: 0, newIds: {},
    cfg: Object.assign({ tz: 'tct', auto: true, side: 'left', fabTap: 'panel', bridge: false, bridgeUrl: 'http://127.0.0.1:8765', bridgeToken: '', bridgeLead: 30, bridgeHosp: true, bridgeNewTx: true }, store.get(K.cfg, {}) || {}),
    travel: store.get(K.travel, null), travelErr: '', tab: 'log', period: '7', from: '', to: '', item: '', kind: 'all', limit: ROWS_STEP, open: {}, openTrip: {}, grp: {}, busy: false, importText: ''
  };
  var TAB_ID = Math.random().toString(36).slice(2), itemsCache = null;
  Object.defineProperty(S, 'items', { get: function () { if (itemsCache === null) itemsCache = store.get(K.items, {}) || {}; return itemsCache; } });
  function emptyMeta() { return { v: 2, syncedUntil: 0, lastSync: 0, deepAt: 0, ext: 0, months: {} }; }
  function readMeta() { var m = store.get(K.meta, null); if (m && typeof m === 'object' && m.months && typeof m.months === 'object') { m.syncedUntil = m.syncedUntil || 0; m.lastSync = m.lastSync || 0; m.deepAt = m.deepAt || 0; m.ext = m.ext || 0; return m; } return null; }
  function getKey() { return store.get(K.key, ''); }
  function saveCfg() { store.set(K.cfg, S.cfg); }
  function saveItems() { store.set(K.items, S.items); }

  function monthOf(ts) { var d = new Date(ts * 1000); return d.getUTCFullYear() + '-' + pad(d.getUTCMonth() + 1); }
  function pack(r, now) {
    var a = [r.id, r.t, r.tt, r.c, r.it.map(function (x) { return [x.i, x.q, x.e, x.t]; })];
    var keep = !rowOk(r) || r.t > now - RAW_KEEP;
    a.push(keep && r.d && typeof r.d === 'object' && Object.keys(r.d).length ? r.d : 0, r.a == null ? null : r.a, r.k === 's' ? 's' : 0);
    return a;
  }
  function unpack(a) {
    if (!Array.isArray(a) || a.length < 5 || !Array.isArray(a[4])) return null;
    return { id: String(a[0]), t: a[1], tt: a[2], c: a[3], it: a[4].map(function (x) { return { i: x[0], q: x[1], e: x[2], t: x[3] }; }), d: a[5] && typeof a[5] === 'object' ? a[5] : {}, a: a[6] == null ? null : a[6], k: a[7] === 's' ? 's' : 'b' };
  }
  function sameRow(a, b) {
    if (a.tt !== b.tt || a.it.length !== b.it.length || a.c !== b.c || (a.k || 'b') !== (b.k || 'b') || (a.a == null ? null : a.a) !== (b.a == null ? null : b.a)) return false;
    for (var i = 0; i < a.it.length; i++) { var x = a.it[i], y = b.it[i]; if (x.i !== y.i || x.q !== y.q || x.e !== y.e || x.t !== y.t) return false; }
    return true;
  }
  function readBucket(m) { var arr = store.get(K.bucket + m, null), map = {}; if (Array.isArray(arr)) for (var i = 0; i < arr.length; i++) { var r = unpack(arr[i]); if (r) map[r.id] = r; } return map; }
  function bucket(m) { return S.bk[m] || (S.bk[m] = readBucket(m)); }
  function ensureFrom(minTs) { var minM = minTs > 0 ? monthOf(minTs) : '', changed = false; Object.keys(S.meta.months).forEach(function (m) { if ((!minM || m >= minM) && !S.bk[m]) { bucket(m); changed = true; } }); if (!minM) S.loaded = true; if (changed) S.rev++; }
  function ensureRows() { ensureFrom(0); }
  function needsLoad(minTs) { var minM = minTs > 0 ? monthOf(minTs) : ''; return Object.keys(S.meta.months).some(function (m) { return (!minM || m >= minM) && !S.bk[m]; }); }
  function bump() { S.rev++; }
  function mergeRows(list) {
    var added = 0;
    for (var i = 0; i < list.length; i++) {
      var r = list[i], m = monthOf(r.t), b = bucket(m), ex = b[r.id];
      if (ex && sameRow(ex, r)) continue;
      if (!ex) added++;
      b[r.id] = r; S.dirty[m] = 1;
      for (var j = 0; j < r.it.length; j++) if (r.it[j].i != null) S.newIds[r.it[j].i] = 1;
    }
    if (added || Object.keys(S.dirty).length) bump();
    return added;
  }
  function saveMeta() {
    var cur = store.get(K.meta, null);
    if (cur && cur.months) {
      S.meta.syncedUntil = Math.max(S.meta.syncedUntil || 0, cur.syncedUntil || 0); S.meta.lastSync = Math.max(S.meta.lastSync || 0, cur.lastSync || 0);
      S.meta.deepAt = Math.max(S.meta.deepAt || 0, cur.deepAt || 0); S.meta.ext = Math.max(S.meta.ext || 0, cur.ext || 0);
      for (var m in cur.months) S.meta.months[m] = Math.max(S.meta.months[m] || 0, cur.months[m] || 0);
      var u = {}; (S.meta.ids || []).concat(cur.ids || []).forEach(function (i) { u[i] = 1; }); S.meta.ids = Object.keys(u).map(Number);
    }
    store.set(K.meta, S.meta);
  }
  function flush() {
    var now = nowTs();
    Object.keys(S.dirty).forEach(function (m) {
      var mem = bucket(m), stored = store.get(K.bucket + m, null);
      if (Array.isArray(stored)) for (var i = 0; i < stored.length; i++) { var r = unpack(stored[i]); if (r && !mem[r.id]) mem[r.id] = r; }
      var arr = Object.keys(mem).map(function (id) { return pack(mem[id], now); });
      store.set(K.bucket + m, arr); S.meta.months[m] = arr.length;
    });
    S.dirty = {};
    var ids = {}; (S.meta.ids || []).forEach(function (i) { ids[i] = 1; }); Object.keys(S.newIds).forEach(function (i) { ids[i] = 1; }); S.newIds = {}; S.meta.ids = Object.keys(ids).map(Number);
    saveMeta();
  }
  var cntRev = -1, cntVal = 0;
  function rowCount() {
    if (cntRev === S.rev) return cntVal;
    var n = 0, seen = {}; Object.keys(S.bk).forEach(function (m) { seen[m] = 1; n += Object.keys(S.bk[m]).length; });
    Object.keys(S.meta.months).forEach(function (m) { if (!seen[m]) n += S.meta.months[m] || 0; });
    cntRev = S.rev; cntVal = n; return n;
  }
  function migrateLegacy() {
    var old = store.get(K.data, null); S.meta = emptyMeta();
    if (!old || !old.rows || typeof old.rows !== 'object') return;
    Object.keys(old.rows).forEach(function (id) { var c = cleanRow(old.rows[id]); if (!c) return; var m = monthOf(c.t); (S.bk[m] = S.bk[m] || {})[c.id] = c; S.dirty[m] = 1; c.it.forEach(function (x) { if (x.i != null) S.newIds[x.i] = 1; }); });
    S.meta.syncedUntil = old.syncedUntil || 0; S.meta.lastSync = old.lastSync || 0; flush(); store.del(K.data); S.bk = {}; S.dirty = {}; S.loaded = false; S.rev++;
  }
  if (!S.meta) migrateLegacy();
  
  var HALT_SECS = { 2: 365 * 86400, 8: 600, 9: 1800, 13: 3600, 14: 3600, 16: 3600, 18: 3600, 24: 1800 };
  function getHalt() { var h = store.get(K.halt, null); return h && h.until > nowTs() ? h : null; }
  function isHalted() { return !!getHalt(); }
  function setHalt(code) { var secs = HALT_SECS[code]; if (secs) store.set(K.halt, { code: code, at: nowTs(), until: nowTs() + secs }); }
  function clearHalt() { if (getHalt()) store.del(K.halt); }
  function haltText(h) { return h.code === 2 ? T('haltKey') : h.code === 16 ? T('haltAccess') : T('haltOther', { code: h.code }); }
  function lockedByOther() { var l = store.get(K.lock, null); return !!(l && l.id !== TAB_ID && nowTs() - l.at < 90); }
  function takeLock() { store.set(K.lock, { id: TAB_ID, at: nowTs() }); }
  function releaseLock() { var l = store.get(K.lock, null); if (l && l.id === TAB_ID) store.del(K.lock); }

  function http(url) {
    return new Promise(function (resolve, reject) {
      if (typeof GM_xmlhttpRequest === 'function') {
        GM_xmlhttpRequest({ method: 'GET', url: url, timeout: 25000, headers: { Accept: 'application/json' },
          onload: function (r) { try { resolve(JSON.parse(r.responseText)); } catch (e) { reject(new Error(T('errNotJson', { s: r.status }))); } },
          onerror: function () { reject(new Error(T('errNet'))); }, ontimeout: function () { reject(new Error(T('errTimeout'))); }
        });
      } else fetch(url).then(function (r) { return r.json(); }).then(resolve, reject);
    });
  }
  function ApiError(code, msg) { this.name = 'ApiError'; this.code = code; this.message = msg; }
  ApiError.prototype = Object.create(Error.prototype);
  var ERR_CODES = { 1: 1, 2: 1, 5: 1, 8: 1, 9: 1, 10: 1, 13: 1, 14: 1, 16: 1, 17: 1, 18: 1, 24: 1 };
  function errMsg(code, text) { return ERR_CODES[code] ? T('e' + code) : T('eGeneric', { code: code, text: text ? ': ' + text : '' }); }
  async function api(path, params, retry) {
    var key = getKey(); if (!key) throw new ApiError(1, errMsg(1));
    var q = new URLSearchParams(Object.assign({}, params || {}, { key: key, comment: 'AbroadLog' }));
    var res = await http(API + path + '?' + q.toString());
    if (res && res.error) {
      var code = typeof res.error === 'object' ? res.error.code : res.error, text = typeof res.error === 'object' ? res.error.error : '';
      if (code === 5 && retry !== false) { setStatus(T('rateWait'), 'warn'); await sleep(15000); return api(path, params, false); }
      if (HALT_SECS[code] && code !== 16) setHalt(code);
      throw new ApiError(code, errMsg(code, text));
    }
    clearHalt(); return res;
  }
  
  var K_ID = ['id', 'item_id', 'itemid', 'item'], K_QTY = ['qty', 'quantity', 'amount', 'count'];
  var K_EACH = ['cost_each', 'cost_per_item', 'price_each', 'unit_cost', 'value_each', 'cost_per', 'each', 'price'];
  var K_TOTAL = ['cost_total', 'total_cost', 'total_price', 'total_value', 'total', 'cost', 'spent'], K_COUNTRY = ['country', 'destination', 'location', 'country_name'];
  function first(o, keys) { if (!o || typeof o !== 'object') return null; for (var i = 0; i < keys.length; i++) { var v = o[keys[i]]; if (v != null && v !== '') return v; } return null; }
  function extract(d, params) {
    var src = [d, params];
    function get(keys) { for (var i = 0; i < src.length; i++) { var v = first(src[i], keys); if (v != null) return v; } return null; }
    var rawItems = get(['items', 'item', 'item_id', 'itemid']), topQty = toNum(get(K_QTY)), topEach = toNum(get(K_EACH)), topTotal = toNum(get(K_TOTAL)), items = [];
    function pushObj(o, idHint) { var id = toNum(first(o, K_ID)); if (id == null) id = idHint; items.push({ i: id, q: toNum(first(o, K_QTY)), e: toNum(first(o, K_EACH)), t: toNum(first(o, K_TOTAL)) }); }
    if (Array.isArray(rawItems)) rawItems.forEach(function (x) { if (x && typeof x === 'object') pushObj(x, null); else items.push({ i: toNum(x), q: null, e: null, t: null }); });
    else if (rawItems && typeof rawItems === 'object') {
      if (first(rawItems, ['id', 'item_id', 'itemid']) != null) pushObj(rawItems, null);
      else Object.keys(rawItems).forEach(function (k) { var v = rawItems[k]; if (v && typeof v === 'object') pushObj(v, toNum(k)); else items.push({ i: toNum(k), q: toNum(v), e: null, t: null }); });
    } else if (rawItems != null) items.push({ i: toNum(rawItems), q: null, e: null, t: null });
    var single = items.length === 1;
    items.forEach(function (x) {
      if (x.q == null) { if (single && topQty != null) x.q = topQty; else if (single && topTotal != null && topEach) x.q = Math.round(topTotal / topEach); }
      if (x.e == null) { if (single && topEach != null) x.e = topEach; else if (x.t != null && x.q) x.e = x.t / x.q; else if (single && topTotal != null && x.q) x.e = topTotal / x.q; }
      if (x.t == null) { if (single && topTotal != null) x.t = topTotal; else if (x.e != null && x.q != null) x.t = x.e * x.q; }
    });
  var total = topTotal; if (total == null && items.length && items.every(function (x) { return x.t != null; })) total = items.reduce(function (a, x) { return a + x.t; }, 0);
    var cRaw = get(K_COUNTRY), country = typeof cRaw === 'string' && isNaN(Number(cRaw)) ? cRaw : null, aRaw = get(K_AREA), areaNum = toNum(aRaw);
    if (!country && typeof aRaw === 'string' && areaNum == null) { var nm = aRaw.replace(/^\s*in\s+(?:the\s+)?/i, '').trim(); country = canonCountry(nm) || (nm ? nm.slice(0, 40) : null); }
    return { items: items, total: total, country: country, area: areaNum };
  }
  function parseEntry(keyHint, e) {
    if (!e || typeof e !== 'object') return null;
    var type = typeOf(e); if (type != null && type !== LOG_BUY && type !== LOG_SELL) return null;
    var ts = toNum(e.timestamp != null ? e.timestamp : e.time); if (!ts) return null;
    var d = e.data && typeof e.data === 'object' ? e.data : {};
    var idRaw = e.id != null ? e.id : keyHint, id = idRaw != null ? String(idRaw) : ts + '-' + hash(JSON.stringify(d));
    var p = extract(d, e.params && typeof e.params === 'object' ? e.params : null);
    return { id: id, t: ts, it: p.items, tt: p.total, c: p.country, a: p.area, d: d, k: type === LOG_SELL ? 's' : 'b' };
  }
  function entriesOf(res) { var l = res && res.log; if (Array.isArray(l)) return l.map(function (e) { return [null, e]; }); if (l && typeof l === 'object') return Object.keys(l).map(function (k) { return [k, l[k]]; }); return []; }
  function rowOk(r) { return r.it.length > 0 && r.it.every(function (x) { return x.i != null && x.q != null; }) && r.tt != null; }
  
  var tripEv = null, tripSeen = null, tripDirty = false, tripCache = null, tripCacheRev = -1;
  function evKey(e) { return e[0] + '|' + e[1] + '|' + (e[2] == null ? '' : e[2]) + '|' + (e[3] == null ? '' : e[3]); }
  function tripStore() {
    if (tripEv === null) {
      var s = store.get(K.trips, null);
      tripEv = s && Array.isArray(s.ev) ? s.ev.filter(function (e) { return Array.isArray(e) && e[0] > 0; }) : [];
      tripSeen = {}; tripEv.forEach(function (e) { tripSeen[evKey(e)] = 1; }); tripEv.sort(function (a, b) { return a[0] - b[0]; });
    }
    return tripEv;
  }
  function parseTripEv(type, ts, e) { if (!ts) return null; var d = e.data && typeof e.data === 'object' ? e.data : {}; return type === LOG_ARR ? [ts, 'a', toNum(d.destination)] : [ts, 'd', toNum(d.origin), toNum(d.destination), toNum(d.duration)]; }
  function addTripEvents(list) { if (!list.length) return 0; var ev = tripStore(), added = 0; list.forEach(function (x) { var k = evKey(x); if (!tripSeen[k]) { tripSeen[k] = 1; ev.push(x); added++; } }); if (added) { ev.sort(function (a, b) { return a[0] - b[0]; }); tripDirty = true; S.tripRev = (S.tripRev || 0) + 1; } return added; }
  function flushTrips() { if (!tripDirty) return; var ev = tripStore(), cur = store.get(K.trips, null); if (cur && Array.isArray(cur.ev)) cur.ev.forEach(function (x) { if (Array.isArray(x) && x[0] > 0 && !tripSeen[evKey(x)]) { tripSeen[evKey(x)] = 1; ev.push(x); } }); ev.sort(function (a, b) { return a[0] - b[0]; }); store.set(K.trips, { v: 1, ev: ev }); tripDirty = false; S.tripRev = (S.tripRev || 0) + 1; }
  function trips() {
    var rev = S.tripRev || 0; if (tripCache && tripCacheRev === rev) return tripCache;
    var ev = tripStore(), seq = [], real = {}, i, e;
    for (i = 0; i < ev.length; i++) { e = ev[i]; if (e[1] === 'a' && e[2] != null) real[e[2] + ':' + Math.floor(e[0] / 60)] = 1; }
    for (i = 0; i < ev.length; i++) {
      e = ev[i]; if (e[1] === 'a') { seq.push([e[0], 'a', e[2]]); continue; } seq.push([e[0], 'd', null]);
      if (e[2] === HOME_ID && e[3] != null && e[3] !== HOME_ID && e[4] > 0) { var at = e[0] + e[4], b = Math.floor(at / 60), k = e[3] + ':'; if (!real[k + (b - 1)] && !real[k + b] && !real[k + (b + 1)]) seq.push([at, 'a', e[3]]); }
      }
    seq.sort(function (x, y) { return x[0] - y[0]; });
    var out = [], cur = null;
    for (i = 0; i < seq.length; i++) { e = seq[i]; if (cur) { cur.e = e[0]; out.push(cur); cur = null; } if (e[1] === 'a' && e[2] != null && e[2] !== HOME_ID) cur = { s: e[0], e: Infinity, d: e[2] }; }
    if (cur) out.push(cur);
    tripCache = out; tripCacheRev = rev; return out;
  }
  function tripAt(t) { var L = trips(), lo = 0, hi = L.length - 1, f = -1; while (lo <= hi) { var mid = (lo + hi) >> 1; if (L[mid].s - 2 <= t) { f = mid; lo = mid + 1; } else hi = mid - 1; } return f < 0 ? null : (t <= L[f].e + 5 ? L[f] : null); }

  function typeOf(e) { return toNum((e.details && e.details.id) != null ? e.details.id : (e.log != null ? e.log : (e.log_id != null ? e.log_id : e.type))); }
  var BAD_LOGLIST = { 4: 1, 21: 1, 28: 1 };
  async function pullStream(ids, from, full, st) {
    var to = null, pages = 0;
    while (pages < MAX_PAGES) {
      var params = { log: ids.join(','), limit: PAGE, sort: 'desc' }; if (from) params.from = from; if (to) params.to = to;
      var res = await api('/user/log', params), list = entriesOf(res); pages++; st.pages++;
      if (!list.length) break;
      var oldest = Infinity, rows = [], ev = [];
      for (var i = 0; i < list.length; i++) {
        var e = list[i][1]; if (!e || typeof e !== 'object') continue;
        var ty = typeOf(e), ts = toNum(e.timestamp != null ? e.timestamp : e.time);
        if (ts && ts < oldest) oldest = ts;
        if (ty === LOG_DEP || ty === LOG_ARR) { var tv = parseTripEv(ty, ts, e); if (tv) ev.push(tv); continue; }
        var row = parseEntry(list[i][0], e); if (row) rows.push(row);
      }
      learnAreas(rows); var fresh = mergeRows(rows); st.added += fresh; var evNew = addTripEvents(ev);
      setStatus(T('syncPage', { p: st.pages, n: st.added }));
      if (list.length < PAGE || !isFinite(oldest) || (from && oldest <= from)) break;
      to = (to !== null && oldest >= to && fresh + evNew === 0) ? oldest - 1 : oldest;
      if (full) { flush(); flushTrips(); takeLock(); }
      await sleep(850);
    }
  }
  async function pullLogs(ids, from, full, st) {
    if (ids.length > 1 && S.cfg.multi !== false) {
      var before = st.pages;
      try { await pullStream(ids, from, full, st); return; } catch (e) { if (!(e && BAD_LOGLIST[e.code]) || st.pages !== before) throw e; S.cfg.multi = false; saveCfg(); }
    }
    for (var i = 0; i < ids.length; i++) {
      try { await pullStream([ids[i]], from, full, st); } catch (e2) { if (ids[i] === LOG_BUY || !(e2 && BAD_LOGLIST[e2.code])) throw e2; st.soft = e2.message || String(e2); }
    }
  }
  async function runSync(opts) {
    opts = opts || {}; if (S.busy) return;
    var auto = !!opts.silent;
    if (!getKey()) { setStatus(T('needKey'), 'warn'); if (!auto) { S.tab = 'set'; render(); } return; }
    if (auto && (isHalted() || lockedByOther())) return;
    S.busy = true; paintBusy(); takeLock();
    var startedAt = nowTs(), full = !!opts.full || !S.meta.syncedUntil, needExt = !full && !S.meta.ext;
    var deep = full || !auto || (startedAt - (S.meta.deepAt || 0) > DEEP_EVERY);
    var from = full ? 0 : Math.max(0, S.meta.syncedUntil - (deep ? OVERLAP_DEEP : OVERLAP_QUICK));
    var st = { pages: 0, added: 0, soft: '' }, ok = false;
    setStatus(full ? T('syncFull') : T('syncQuick'));
    try {
      if (needExt) { setStatus(T('syncExt')); await pullLogs(IDS_EXT, 0, true, st); if (!st.soft) S.meta.ext = startedAt; }
      await pullLogs(full ? IDS_FULL : IDS_ALL, from, full, st);
      if (full && !st.soft) S.meta.ext = startedAt;
      S.meta.syncedUntil = startedAt; S.meta.lastSync = startedAt; if (deep) S.meta.deepAt = startedAt; ok = true;
    } catch (err) { if (err && err.code === 16) setHalt(16); setStatus(err.message || String(err), 'bad'); }
    finally { flush(); flushTrips(); releaseLock(); }
    if (ok) {
      try { await refreshItems(); } catch (e) {}
      setStatus((st.added ? T('syncNew', { n: st.added }) : T('syncNone')) + T('syncTotal', { n: rowCount() }), 'ok');
      if (bridgeReady()) {
        bridgePushState(true);
        if (!full && st.added > 0 && S.cfg.bridgeNewTx !== false) {
          bridgeReq('POST', '/v1/notify', { id: 'tx-' + startedAt + '-' + st.added, title: T('aNewTxTitle'), body: T('aNewTxBody', { n: st.added, t: rowCount() }) }, function () {});
        }
      }
    }
    S.busy = false; paintBusy(); if (isOpen()) renderBg();
  }

  function itemsOf(res) {
    var it = res && res.items; if (Array.isArray(it)) return it;
    if (it && typeof it === 'object') return Object.keys(it).map(function (k) { var v = it[k]; return v && typeof v === 'object' ? Object.assign({ id: k }, v) : null; }).filter(Boolean);
    return [];
  }
  async function refreshItems() {
    var ids = {}; itemIds().forEach(function (i) { ids[i] = 1; });
    var t = nowTs(), need = Object.keys(ids).map(Number).filter(function (i) { var c = S.items[i]; return !c || (t - c.u) > ITEM_TTL; });
    if (!need.length) return;
    function absorb(list) { list.forEach(function (x) { var id = toNum(x.id); if (id == null || !x.name) return; var mp = x.value && typeof x.value === 'object' ? toNum(x.value.market_price) : toNum(x.market_value); S.items[id] = { n: String(x.name), m: mp, u: t }; }); }
    var gotCatalog = false;
    for (var k = 0; k < need.length && !gotCatalog; k += 30) {
      var chunk = need.slice(k, k + 30), list = [];
      try { list = itemsOf(await api('/torn/' + chunk.join(',') + '/items')); } catch (e) { if (e.code === 2 || e.code === 16 || e.code === 1) throw e; }
      if (!list.length) { try { list = itemsOf(await api('/torn/items')); gotCatalog = true; } catch (e2) { list = []; } }
      absorb(list); if (!gotCatalog && k + 30 < need.length) await sleep(500);
    }
    saveItems(); S.itemsVer = (S.itemsVer || 0) + 1;
  }
  async function testKey() {
    var inp = S.root.querySelector('#keyInput'), v = (inp && inp.value || '').trim();
    if (!/^[A-Za-z0-9]{16}$/.test(v)) { setStatus(T('testBadKey'), 'warn'); return; }
    store.set(K.key, v); setStatus(T('testing'));
    try {
      await api('/user/log', { log: LOG_BUY, limit: 1 });
      setStatus(T('testOk'), 'ok'); if (inp) inp.value = '';
      S.noTravelPerm = false; S.travelEtaErr = '';
      await refreshTravel(0, true);
      await runSync({ full: !S.meta.syncedUntil });
      if (S.travelErr) setStatus(T('testTravelFail', { e: S.travelErr }), 'warn');
    } catch (err) { setStatus(err.message, 'bad'); }
  }
  
  var travelTimer = null, tickTimer = null, longT = null, drag = null;
  function normTs(v) { var n = toNum(v); if (!n || n <= 0) return 0; return n > 1e12 ? Math.floor(n / 1000) : n; }
  function parseStatus(res) { var st = res && ((res.profile && res.profile.status) || res.status); if (!st || typeof st !== 'object' || typeof st.state !== 'string') return null; var now = nowTs(), until = normTs(st.until); return { state: st.state, desc: typeof st.description === 'string' ? st.description : '', until: until, eta: until > now ? until : 0, at: now, rawStatus: st }; }
  function parseTravel(res) { var tr = res && (res.travel && typeof res.travel === 'object' ? res.travel : res); if (!tr || typeof tr !== 'object') return null; var now = nowTs(), arr = normTs(first(tr, ['arrival_at', 'timestamp', 'arrival'])), left = toNum(first(tr, ['time_left', 'timeleft'])), eta = arr > 0 ? arr : (left && left > 0 ? now + left : 0), dest = first(tr, ['destination']); return { eta: eta, dest: typeof dest === 'string' ? dest : '', raw: tr }; }
  var COUNTRY_RE = /^\s*in\s+(?:the\s+)?(mexico|cayman islands|canada|hawaii|united kingdom|argentina|switzerland|japan|china|uae|united arab emirates|south africa)\b/i;
  var HOSP_ABROAD_RE = /^\s*in\s+an?\s+(?!torn\b)(?!city\b)[a-z][a-z .'-]*?\s+hospital\b/i;
  function descAbroad(desc) { var d = String(desc || ''); return COUNTRY_RE.test(d) || HOSP_ABROAD_RE.test(d); }
  function domAbroad() { try { return !!(document.body && document.body.dataset && document.body.dataset.abroad === 'true'); } catch (e) { return false; } }
  function etaOf(t) { return t ? (t.eta != null ? t.eta : (t.until || 0)) : 0; }
  function travelKind(t) { if (!t) return 'unk'; var s = String(t.state).toLowerCase(); if (s === 'traveling') return 'fly'; if (s === 'abroad' || t.loc === 'abroad') return 'abroad'; return 'home'; }
  function travelDelay(t, now) { if (travelKind(t) === 'fly') { var left = etaOf(t) - now; return left > 0 ? Math.min(60, Math.max(3, left + 2)) : 10; } return 60; }
  
  async function refreshTravel(maxAge, manual) {
    if (!getKey()) { setTravel(null); return; }
    var now = nowTs(); if (!manual && (isHalted() || now < (S.travelHaltUntil || 0))) return;
    var cached = store.get(K.travel, null);
    if (cached && maxAge > 0 && now - cached.at < maxAge) { setTravel(cached); scheduleTravel(); return; }
    if (S.travelBusy) return;
    S.travelBusy = true;
    try {
      var st = parseStatus(await api('/user/basic'));
      if (st && travelKind(st) === 'fly') { S.sawFly = true; await fillEta(st, cached); }
      else { S.travelEtaErr = ''; if (st && /^(okay|hospital)$/.test(String(st.state).toLowerCase())) await fillLoc(st, cached); }
      if (st) { store.set(K.travel, st); S.travelErr = ''; S.travelFails = 0; setTravel(st); }
      else { S.travelErr = T('trErrNoState'); paintTravel(); }
    } catch (e) {
      S.travelErr = e.message || String(e);
      if (e && e.code === 16) S.travelHaltUntil = nowTs() + 3600;
      else if (!(e && e.code)) S.travelFails = Math.min(5, (S.travelFails || 0) + 1);
      setTravel(S.travel && nowTs() - S.travel.at < 300 ? S.travel : null);
    } finally { S.travelBusy = false; scheduleTravel(); }
  }
  async function fillLoc(st, prev) {
    var now = nowTs();
    if (descAbroad(st.desc)) { st.loc = 'abroad'; st.src = 'status'; return; }
    if (prev && /^(okay|hospital)$/.test(String(prev.state).toLowerCase()) && prev.src === 'travel' && prev.locAt && now - prev.locAt < 300) { st.loc = prev.loc; st.dest = prev.dest; st.locAt = prev.locAt; st.src = 'travel'; st.rawTravel = prev.rawTravel || null; return; }
    if (!S.noTravelPerm) {
      try {
        var tr = parseTravel(await api('/user/travel')); st.rawTravel = tr ? tr.raw : null;
        if (tr && tr.dest) { st.dest = tr.dest; st.locAt = now; st.src = 'travel'; st.loc = (tr.dest.toLowerCase() !== 'torn' && !(tr.eta > now)) ? 'abroad' : 'torn'; S.locErr = ''; return; }
        S.locErr = T('trErrNoDest');
      } catch (e) { if (e.code === 16 || e.code === 2) S.noTravelPerm = true; S.locErr = e.message || String(e); }
    }
    if (!S.sawFly && domAbroad()) { st.loc = 'abroad'; st.src = 'page'; return; }
    st.loc = 'torn'; st.src = 'status';
  }
  async function fillEta(st, prev) {
    var now = nowTs(); if (st.eta > now) { S.travelEtaErr = ''; return; }
    if (prev && travelKind(prev) === 'fly' && etaOf(prev) > now) { st.eta = etaOf(prev); st.rawTravel = prev.rawTravel || null; return; }
    if (S.noTravelPerm) return;
    try {
      var tr = parseTravel(await api('/user/travel')); st.rawTravel = tr ? tr.raw : null;
      if (tr && tr.eta > now) { st.eta = tr.eta; S.travelEtaErr = ''; } else S.travelEtaErr = tr ? T('trErrNoEta') : T('trErrNoRead');
    } catch (e) { if (e.code === 16 || e.code === 2) S.noTravelPerm = true; S.travelEtaErr = e.message || String(e); }
  }
  function setTravel(t) {
    var prev = S.travel; S.travel = t;
    try { trackVisit(prev, t); } catch (e) {}
    paintFab(); paintTravel(); bridgeSync(); setTimeout(function () { bridgePushState(false); }, 300);
    if (prev && travelKind(prev) === 'abroad' && t && travelKind(t) !== 'abroad' && S.cfg.auto && getKey() && !S.busy) setTimeout(function () { runSync({ silent: true }); }, 4000);
  }
  function scheduleTravel() {
    clearTimeout(travelTimer); if (!getKey() || isHalted()) return;
    var wait = travelDelay(S.travel, nowTs()); if (S.travelFails) wait = Math.max(wait, Math.min(300, 60 * Math.pow(2, S.travelFails)));
    travelTimer = setTimeout(function () { if (document.hidden) { scheduleTravel(); return; } refreshTravel(Math.max(1, Math.min(25, wait - 1))); }, wait * 1000);
  }
  function fmtCd(sec) { sec = Math.max(0, Math.floor(sec)); var h = Math.floor(sec / 3600), m = Math.floor((sec % 3600) / 60), s = sec % 60; return h ? h + ':' + pad(m) + ':' + pad(s) : m + ':' + pad(s); }
  var WIND = '<span class="wind" aria-hidden="true"><i></i><i></i><i></i><i></i></span>';
  function paintTravel() {
    if (!S.travelEl) return;
    var t = S.travel, k = travelKind(t), now = nowTs(), title, sub, sub2 = '', label, cls = 'btn pri';
    if (!getKey()) { title = T('trQuick'); sub = T('trNoKey'); label = T('trAgency'); }
    else if (k === 'unk') { title = T('trUnk'); sub = S.travelErr || T('trWaiting'); label = T('trAgency'); }
    else if (k === 'fly') {
      title = T('trFly'); sub = esc(t.desc || ''); var eta = etaOf(t);
      if (eta > now) sub2 = '<span class="nw">' + T('trLandsAt', { t: fmtClock(eta) }) + '</span> · <span class="nw">' + T('trLeft', { cd: '<span id="cd">' + fmtCd(eta - now) + '</span>' }) + '</span>';
      else if (eta > 0) sub2 = T('trLanding');
      else if (S.noTravelPerm) sub2 = '<span class="w">' + T('trNeedPerm') + '</span>';
      else if (S.travelEtaErr) sub2 = '<span class="w">' + T('trEtaErr', { e: esc(S.travelEtaErr) }) + '</span>';
      else sub2 = T('trCalc');
      label = T('trFlightBtn'); cls = 'btn';
    } else if (k === 'abroad') {
      var hosp = String(t.state).toLowerCase() === 'hospital'; title = hosp ? T('trHosp') : T('trAbroad');
      if (hosp) sub = (t.dest ? T('trIn', { x: esc(t.dest) }) + ' · ' : '') + esc(t.desc || '');
      else sub = t.dest ? T('trIn', { x: esc(t.dest) }) : (t.desc && String(t.desc).toLowerCase() !== 'okay' ? esc(t.desc) : (t.src === 'page' ? T('trPage') : T('trAbroadSub')));
      label = T('trShop');
    } else {
      var ok = /^(okay|hospital)$/i.test(String(t.state)); title = ok ? T('trHome') : esc(t.state); sub = ok ? T('trReady') : esc(t.desc || ''); label = ok ? T('trQuick') : T('trAgency');
    }
    S.travelEl.className = 'travel st-' + k;
    S.travelEl.innerHTML = '<span class="pl">' + (k === 'fly' ? WIND : '') + plane(18) + '</span><div class="tx"><b>' + title + '</b>' + (sub ? '<small class="mq-host flat"><span class="sxt">' + sub + '</span></small>' : '') + (sub2 ? '<small class="cdl">' + sub2 + '</small>' : '') + '</div><a class="' + cls + ' col go" href="' + TRAVEL_URL + '" rel="noopener"><span class="mq-host flat"><span class="sxt">' + label + '</span></span></a>';
    fitMq();
  }
  function notifyDest(t) { var m = /^\s*traveling\s+from\s+(.+?)\s+to\s+(.+?)\s*$/i.exec(t && t.desc || ''); if (!m) return ''; return /^torn(\s+city)?$/i.test(m[2].trim()) ? T('nHome') : m[2].trim(); }
  
  var BRIDGE_DEFAULT = 'http://127.0.0.1:8765', bridgeBusy = false, bridgeNextTry = 0, bridgeBackoff = 15, bridgeStateAt = 0, bridgeStateSig = '', bridgeHospSig = '';
  function bridgeBase() { var u = String(S.cfg.bridgeUrl || BRIDGE_DEFAULT).trim().replace(/\/+$/, ''); return /^http:\/\/(127\.0\.0\.1|localhost|192\.168\.\d{1,3}\.\d{1,3}|10\.\d{1,3}\.\d{1,3}\.\d{1,3}|172\.(1[6-9]|2\d|3[01])\.\d{1,3}\.\d{1,3}|100\.\d{1,3}\.\d{1,3}\.\d{1,3})(:\d{2,5})?$/i.test(u) ? u : ''; }
  function bridgeReady() { return !!(S.cfg.bridge && S.cfg.bridgeToken && bridgeBase()); }
  function bridgeLeadSec() { var l = Number(S.cfg.bridgeLead); return [30, 60, 120, 300].indexOf(l) >= 0 ? l : 30; }
  function bridgeReq(method, path, payload, cb) {
    var base = bridgeBase(); if (!base || !S.cfg.bridgeToken) { cb('config'); return; }
    var body = payload == null ? undefined : JSON.stringify(payload), headers = { 'X-Abroad-Token': S.cfg.bridgeToken };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (typeof GM_xmlhttpRequest !== 'function') { cb('unreachable'); return; }
    GM_xmlhttpRequest({
      method: method, url: base + path, headers: headers, data: body, timeout: 8000,
      onload: function (r) {
        var j = null; try { j = JSON.parse(r.responseText); } catch (e) {}
        if (r.status >= 200 && r.status < 300 && j && j.ok) { bridgeBackoff = 15; bridgeNextTry = 0; cb(null, j); }
        else cb((j && j.error) || ('http_' + r.status), j);
      },
      onerror: function () { bridgeNextTry = nowTs() + bridgeBackoff; bridgeBackoff = Math.min(120, bridgeBackoff * 2); cb('unreachable'); },
      ontimeout: function () { bridgeNextTry = nowTs() + bridgeBackoff; bridgeBackoff = Math.min(120, bridgeBackoff * 2); cb('timeout'); }
    });
  }
  function bridgeErrText(err) { return err === 'config' ? T('aErrConfig') : err === 'unreachable' ? T('aErrUnreach') : err === 'timeout' ? T('aErrTimeout') : err === 'bad_token' ? T('aErrToken') : T('aErrOther', { c: err }); }
  function bridgeStat(o) { S.bridgeStat = o; if (isOpen() && S.tab === 'set') renderBg(); }
  function bridgeSync() {
    if (!bridgeReady() || bridgeBusy) return;
    var t = S.travel, rec = store.get(K.bridged, null), now = nowTs(), lead = bridgeLeadSec();
    if (travelKind(t) === 'fly' && etaOf(t) > now) {
      var eta = etaOf(t);
      if (rec && rec.ok && Math.abs(rec.eta - eta) <= 3 && (rec.lead || 30) === lead) return;
      if (now < bridgeNextTry) return;
      bridgeBusy = true;
      bridgeReq('POST', '/v1/schedule', { eta: eta, dest: notifyDest(t), lead: lead, lang: lang(), demo: false }, function (err, j) {
        bridgeBusy = false;
        if (!err) { store.set(K.bridged, { eta: eta, lead: lead, ok: 1 }); bridgeStat({ ok: true, at: nowTs(), eta: eta, exact: !(j && j.exact === false), notif: !(j && j.notifications === false) }); }
        else bridgeStat({ ok: false, at: nowTs(), err: err });
      });
    } else if (rec && rec.ok && rec.eta > now + 30) {
      bridgeBusy = true; bridgeReq('POST', '/v1/cancel', {}, function (err) { bridgeBusy = false; if (!err) store.del(K.bridged); });
    } else if (rec && rec.eta <= now) store.del(K.bridged);
  }
  function bridgePushState(force) {
    if (!bridgeReady()) return;
    var now = nowTs(); if (!force && now < bridgeNextTry) return;
    var t = S.travel; if (!t) return;
    var kind = travelKind(t), dest = t.dest || notifyDest(t) || '', sig = kind + '|' + t.state + '|' + dest + '|' + etaOf(t) + '|' + rowCount();
    if (!force && sig === bridgeStateSig && now - bridgeStateAt < 45) return;
    bridgeStateSig = sig; bridgeStateAt = now;
    var logs = loadedRows().slice(0, 5).map(function (r) {
      var lbl = r.it.length === 1 ? itemName(r.it[0].i) + ' ×' + qtyFmt(r.it[0].q) : T('kinds', { n: r.it.length });
      return { id: r.id, t: r.t, k: r.k || 'b', text: (r.k === 's' ? 'Jual ' : '') + lbl, total: r.tt != null ? r.tt : -1 };
    });
    bridgeReq('POST', '/v1/sync-state', { kind: kind, state: t.state || '-', dest: dest, desc: t.desc || '', eta: etaOf(t), recentLogs: logs }, function () {});
    if (S.cfg.bridgeHosp !== false && kind === 'abroad' && String(t.state).toLowerCase() === 'hospital') {
      var hKey = (t.dest || '') + ':' + Math.floor((t.at || now) / 1800);
      if (bridgeHospSig !== hKey) { bridgeHospSig = hKey; bridgeReq('POST', '/v1/notify', { id: 'hosp-' + hKey, title: T('aHospTitle'), body: (dest ? dest + ' · ' : '') + (t.desc || '') }, function () {}); }
    }
  }
  function bridgePing() {
    bridgeBackoff = 15; bridgeNextTry = 0; setStatus(T('aTesting'));
    bridgeReq('GET', '/v1/ping', null, function (err, j) {
      if (err) { bridgeStat({ ok: false, at: nowTs(), err: err }); setStatus(bridgeErrText(err), 'warn'); return; }
      bridgeStat({ ok: true, at: nowTs(), ping: { exact: !!j.exactAlarm, notif: !!j.notifications } }); setStatus(T('aConnected'), 'ok');
    });
  }
  function bridgePhoneTest() {
    bridgeBackoff = 15; bridgeNextTry = 0; setStatus(T('aTesting'));
    bridgeReq('POST', '/v1/schedule', { eta: nowTs() + 35, dest: T('nHome'), lead: 30, lang: lang(), demo: true }, function (err, j) {
      if (err) { bridgeStat({ ok: false, at: nowTs(), err: err }); setStatus(bridgeErrText(err), 'warn'); return; }
      bridgeStat({ ok: true, at: nowTs(), exact: !(j && j.exact === false), notif: !(j && j.notifications === false), test: true }); setStatus(T('aPhoneSent'), 'ok');
    });
  }
  function bridgeSetEnabled(on) {
    S.cfg.bridge = !!on; saveCfg(); bridgeBackoff = 15; bridgeNextTry = 0;
    var rec = store.get(K.bridged, null);
    if (on) { store.del(K.bridged); bridgeSync(); bridgePushState(true); }
    else if (rec && rec.ok && rec.eta > nowTs() + 30 && S.cfg.bridgeToken && bridgeBase()) bridgeReq('POST', '/v1/cancel', {}, function () {});
    if (!on) store.del(K.bridged);
    render();
  }
  function bridgeSaveUrl(v) {
    var u = String(v || '').trim().replace(/\/+$/, '') || BRIDGE_DEFAULT;
    if (!/^http:\/\/(127\.0\.0\.1|localhost|192\.168\.\d{1,3}\.\d{1,3}|10\.\d{1,3}\.\d{1,3}\.\d{1,3}|172\.(1[6-9]|2\d|3[01])\.\d{1,3}\.\d{1,3}|100\.\d{1,3}\.\d{1,3}\.\d{1,3})(:\d{2,5})?$/i.test(u)) { render(); setStatus(T('aBadUrl'), 'warn'); return; }
    S.cfg.bridgeUrl = u; saveCfg(); store.del(K.bridged); bridgeBackoff = 15; bridgeNextTry = 0; render(); setStatus(T('aSaved'), 'ok'); bridgeSync(); bridgePushState(true);
  }
  function bridgeSaveToken(v) {
    S.cfg.bridgeToken = String(v || '').replace(/[\s-]/g, '').toUpperCase().slice(0, 64);
    saveCfg(); store.del(K.bridged); bridgeBackoff = 15; bridgeNextTry = 0; render(); setStatus(T('aSaved'), 'ok'); bridgeSync(); bridgePushState(true);
  }
  function bridgeInfoText() {
    var b = S.bridgeStat, out = []; if (!b) return '';
    if (b.ok) {
      if (b.ping) out.push(T('aPingInfo', { n: T(b.ping.notif ? 'aYes' : 'aNo'), x: T(b.ping.exact ? 'aYes' : 'aNo') }));
      else out.push(T('aLastOk', { t: fmtTime(b.at), e: fmtTime(b.eta || b.at) }));
      if (b.exact === false || (b.ping && !b.ping.exact)) out.push(T('aWarnExact'));
      if (b.notif === false || (b.ping && !b.ping.notif)) out.push(T('aWarnNotif'));
    } else out.push(T('aLastFail', { t: fmtTime(b.at), m: bridgeErrText(b.err) }));
    return out.join(' ');
  }
  function tickTravel() { var t = S.travel; if (travelKind(t) !== 'fly') return; var left = etaOf(t) - nowTs(), el = S.root.getElementById('cd'); if (left > 0 && el) el.textContent = fmtCd(left); else if (left <= 0 && el) paintTravel(); }
  var FAB_EDGE = 4;
  function fabBounds() { var sz = S.fab.offsetWidth || 40; return { maxX: Math.max(FAB_EDGE, S.wrap.clientWidth - sz - FAB_EDGE), maxY: Math.max(FAB_EDGE, S.wrap.clientHeight - sz - FAB_EDGE) }; }
  function placeFab(x, y) { var b = fabBounds(); x = Math.min(b.maxX, Math.max(FAB_EDGE, x)); y = Math.min(b.maxY, Math.max(FAB_EDGE, y)); var st = S.fab.style; st.left = x + 'px'; st.top = y + 'px'; st.right = 'auto'; st.bottom = 'auto'; }
  function applyPos() { var p = S.cfg.pos, st = S.fab.style; if (!p || typeof p.x !== 'number' || typeof p.y !== 'number') { st.left = st.top = st.right = st.bottom = ''; return; } var b = fabBounds(); placeFab(FAB_EDGE + p.x * (b.maxX - FAB_EDGE), FAB_EDGE + p.y * (b.maxY - FAB_EDGE)); }
  function savePos() { var r = S.fab.getBoundingClientRect(), b = fabBounds(), x = parseFloat(S.fab.style.left), y = parseFloat(S.fab.style.top); if (!isFinite(x)) x = r.left; if (!isFinite(y)) y = r.top; function ratio(v, m) { return m > FAB_EDGE ? Math.min(1, Math.max(0, (v - FAB_EDGE) / (m - FAB_EDGE))) : 0; } S.cfg.pos = { x: ratio(x, b.maxX), y: ratio(y, b.maxY) }; saveCfg(); }
  function onPointerDown(e) { var f = e.target.closest ? e.target.closest('#fab') : null; if (!f) return; clearTimeout(longT); S.fabLong = false; S.fabMoved = false; var r = S.fab.getBoundingClientRect(); drag = { id: e.pointerId, sx: e.clientX, sy: e.clientY, ox: r.left, oy: r.top, moved: false }; try { S.fab.setPointerCapture(e.pointerId); } catch (x) {} if (S.cfg.fabTap === 'travel') longT = setTimeout(function () { if (drag && !drag.moved) { S.fabLong = true; if (!isOpen()) openPanel(); } }, LONGPRESS); }
  function onPointerMove(e) { if (!drag || e.pointerId !== drag.id) return; var dx = e.clientX - drag.sx, dy = e.clientY - drag.sy; if (!drag.moved) { if (Math.hypot(dx, dy) < 8) return; drag.moved = true; S.fabMoved = true; clearTimeout(longT); paintFab(); } placeFab(drag.ox + dx, drag.oy + dy); e.preventDefault(); }
  function onPointerUp() { clearTimeout(longT); var moved = drag && drag.moved; drag = null; if (moved) { savePos(); paintFab(); } }
  
  function parts(ts) { var d = new Date(ts * 1000); return S.cfg.tz === 'tct' ? { y: d.getUTCFullYear(), m: d.getUTCMonth(), d: d.getUTCDate(), h: d.getUTCHours(), i: d.getUTCMinutes(), w: d.getUTCDay() } : { y: d.getFullYear(), m: d.getMonth(), d: d.getDate(), h: d.getHours(), i: d.getMinutes(), w: d.getDay() }; }
  var h12Auto = null;
  function autoHour12() { if (h12Auto === null) { try { var o = new Intl.DateTimeFormat(undefined, { hour: 'numeric' }).resolvedOptions(); h12Auto = o.hour12 === true || o.hourCycle === 'h12' || o.hourCycle === 'h11'; } catch (e) { h12Auto = false; } } return h12Auto; }
  function useHour12() { if (S.cfg.tz === 'tct') return false; return S.cfg.hfmt === '12' ? true : S.cfg.hfmt === '24' ? false : autoHour12(); }
  function fmtTime(ts) { var p = parts(ts); return !useHour12() ? pad(p.h) + ':' + pad(p.i) : (p.h % 12 || 12) + ':' + pad(p.i) + ' ' + (p.h < 12 ? 'AM' : 'PM'); }
  function fmtClock(ts) { return fmtTime(ts) + (S.cfg.tz === 'tct' ? ' TCT' : ''); }
  function dayLabel(ts) { var p = parts(ts), l = lang(); return l === 'id' ? DAY_NAMES.id[p.w] + ', ' + p.d + ' ' + MON_NAMES.id[p.m] + ' ' + p.y : DAY_NAMES.en[p.w] + ', ' + MON_NAMES.en[p.m] + ' ' + p.d + ', ' + p.y; }
  function dayKey(ts) { var p = parts(ts); return p.y + '-' + p.m + '-' + p.d; }
  function dayStart(ts) { if (S.cfg.tz === 'tct') return Math.floor(ts / 86400) * 86400; var d = new Date(ts * 1000); d.setHours(0, 0, 0, 0); return d.getTime() / 1000; }
  function ymd(ts) { var p = parts(ts); return p.y + '-' + pad(p.m + 1) + '-' + pad(p.d); }
  function dateToTs(str) { var m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(str || ''); if (!m) return null; var t = S.cfg.tz === 'tct' ? Date.UTC(+m[1], +m[2] - 1, +m[3]) / 1000 : new Date(+m[1], +m[2] - 1, +m[3]).getTime() / 1000; return isFinite(t) ? t : null; }
  function nextDayStart(s) { if (S.cfg.tz === 'tct') return s + 86400; var d = new Date(s * 1000); d.setDate(d.getDate() + 1); d.setHours(0, 0, 0, 0); return d.getTime() / 1000; }
  function prevDayStart(s) { if (S.cfg.tz === 'tct') return s - 86400; var d = new Date(s * 1000); d.setDate(d.getDate() - 1); d.setHours(0, 0, 0, 0); return d.getTime() / 1000; }
  function ago(ts) { if (!ts) return T('agoNever'); var s = nowTs() - ts; return s < 60 ? T('agoNow') : s < 3600 ? T('agoMin', { n: Math.floor(s / 60) }) : s < 86400 ? T('agoHr', { n: Math.floor(s / 3600) }) : T('agoDay', { n: Math.floor(s / 86400) }); }
  function isoUtc(ts) { return new Date(ts * 1000).toISOString().replace('.000Z', 'Z'); }
  
  var COUNTRIES = ['Mexico', 'Cayman Islands', 'Canada', 'Hawaii', 'United Kingdom', 'Argentina', 'Switzerland', 'Japan', 'China', 'United Arab Emirates', 'South Africa'];
  var COUNTRY_ALIAS = { 'uk': 'United Kingdom', 'uae': 'United Arab Emirates', 'cayman': 'Cayman Islands' };
  function canonCountry(s) { if (typeof s !== 'string') return null; var k = s.trim().toLowerCase().replace(/\s+/g, ' '); if (COUNTRY_ALIAS[k]) return COUNTRY_ALIAS[k]; for (var i = 0; i < COUNTRIES.length; i++) if (COUNTRIES[i].toLowerCase() === k) return COUNTRIES[i]; return null; }
  var SIG_ITEMS = { 'dahlia': 'Mexico', 'jaguar plushie': 'Mexico', 'banana orchid': 'Cayman Islands', 'stingray plushie': 'Cayman Islands', 'crocus': 'Canada', 'wolverine plushie': 'Canada', 'orchid': 'Hawaii', 'heather': 'United Kingdom', 'red fox plushie': 'United Kingdom', 'nessie plushie': 'United Kingdom', 'ceibo flower': 'Argentina', 'monkey plushie': 'Argentina', 'edelweiss': 'Switzerland', 'chamois plushie': 'Switzerland', 'cherry blossom': 'Japan', 'peony': 'China', 'panda plushie': 'China', 'tribulus omanense': 'United Arab Emirates', 'camel plushie': 'United Arab Emirates', 'african violet': 'South Africa', 'lion plushie': 'South Africa' };
  var amCache = null, aaCache = null, infCache = null, infKey = '', statCache = null, statKey = '';
  function manualAreas() { return amCache || (amCache = store.get(K.areas, {}) || {}); }
  function autoAreas() { return aaCache || (aaCache = store.get(K.areasAuto, {}) || {}); }
  function inferredAreas() {
    var key = S.rev + ':' + (S.itemsVer || 0); if (infCache && infKey === key) return infCache;
    var votes = {}; loadedRows().forEach(function (r) { if (r.a == null) return; for (var j = 0; j < r.it.length; j++) { var c = S.items[r.it[j].i], cn = c && c.n ? SIG_ITEMS[String(c.n).toLowerCase()] : null; if (cn) { var v = votes[r.a] || (votes[r.a] = {}); v[cn] = (v[cn] || 0) + 1; } } });
    var out = {}; Object.keys(votes).forEach(function (a) { var cs = Object.keys(votes[a]); if (cs.length === 1) out[a] = cs[0]; });
    infCache = out; infKey = key; return out;
  }
  function areaName(a) { return a == null ? null : (manualAreas()[a] || autoAreas()[a] || inferredAreas()[a] || null); }
  function getVisit() { return store.get(K.visit, null); }
  function setVisit(v) { store.set(K.visit, v); }
  function countryOfStatus(t) { if (!t) return null; var m = COUNTRY_RE.exec(String(t.desc || '')); return canonCountry(m ? m[1] : '') || canonCountry(t.dest || ''); }
  function trackVisit(prev, t) {
    if (!t) return; var kp = travelKind(prev), kn = travelKind(t), v = getVisit(), at = t.at || nowTs();
    if (kp === 'abroad' && kn !== 'abroad' && v && v.phase === 'abroad') { v.until = at; v.phase = 'done'; setVisit(v); v = null; }
    if (kn === 'fly') { var m = /^\s*traveling\s+from\s+(.+?)\s+to\s+(.+?)\s*$/i.exec(t.desc || ''), to = m && /^torn(\s+city)?$/i.test(m[1].trim()) ? canonCountry(m[2]) : null, cur = v || getVisit(); if (to && (!cur || cur.phase !== 'out' || cur.country !== to)) setVisit({ country: to, since: null, until: null, phase: 'out' }); }
    else if (kn === 'abroad') { var c = countryOfStatus(t), cv = getVisit(); if (cv && cv.phase === 'out') { cv.phase = 'abroad'; cv.since = at; if (c) cv.country = c; setVisit(cv); } else if (!cv || cv.phase === 'done') setVisit({ country: c, since: at, until: null, phase: 'abroad' }); else if (cv.phase === 'abroad' && !cv.country && c) { cv.country = c; setVisit(cv); } }
  }
  function learnAreas(rows) {
    var v = getVisit(); if (!v || !v.country || !v.since || (v.until && nowTs() - v.until > 6 * 3600)) return;
    var auto = autoAreas(), changed = false;
    rows.forEach(function (r) { if (r.a == null || r.t < v.since - 120 || (v.until && r.t > v.until + 120)) return; if (!auto[r.a]) { auto[r.a] = v.country; changed = true; } });
    if (changed) store.set(K.areasAuto, auto);
  }
  function areaStats() {
    var key = S.rev + ':' + (S.itemsVer || 0); if (statCache && statKey === key) return statCache;
    var areas = {}, none = 0;
    allRows().forEach(function (r) { if (r.a == null) { if (r.k !== 's') none++; return; } var st = areas[r.a] || (areas[r.a] = { n: 0, it: {} }); st.n++; r.it.forEach(function (x) { var nm = itemName(x.i); st.it[nm] = (st.it[nm] || 0) + 1; }); });
    statCache = { areas: areas, none: none }; statKey = key; return statCache;
  }

  function itemName(i) { if (i == null) return T('itemUnknown'); var c = S.items[i]; return c && c.n ? c.n : T('itemNum', { n: i }); }
  var allCache = null, allRev = -1, idsCache = null, idsRev = -1;
  function loadedRows() {
    if (allCache && allRev === S.rev) return allCache;
    var out = [], map = {}; Object.keys(S.bk).forEach(function (m) { var b = S.bk[m]; for (var id in b) { out.push(b[id]); map[id] = b[id]; } });
    out.sort(function (a, b) { return b.t - a.t || (a.id < b.id ? 1 : -1); }); allCache = out; allRev = S.rev; S.rowMap = map; return out;
  }
  function allRows() { ensureRows(); return loadedRows(); }
  function itemIds() {
    if (idsCache && idsRev === S.rev) return idsCache;
    if (!S.meta.ids && rowCount()) { ensureRows(); loadedRows().forEach(function (r) { r.it.forEach(function (x) { if (x.i != null) S.newIds[x.i] = 1; }); }); }
    var seen = {}; (S.meta.ids || []).forEach(function (i) { seen[i] = 1; }); Object.keys(S.newIds).forEach(function (i) { seen[i] = 1; }); loadedRows().forEach(function (r) { r.it.forEach(function (x) { if (x.i != null) seen[x.i] = 1; }); });
    idsCache = Object.keys(seen).map(Number); idsRev = S.rev; return idsCache;
  }
  function periodBounds() {
    var now = nowTs(), min = 0, max = Infinity;
    if (S.period === 'today') min = dayStart(now);
    else if (S.period === 'yest') { max = dayStart(now); min = prevDayStart(max); }
    else if (S.period === 'custom') { var a = dateToTs(S.from), b = dateToTs(S.to); if (a != null && b != null && a > b) { var t = a; a = b; b = t; } if (a != null) min = a; if (b != null) max = nextDayStart(b); }
    else if (S.period === '7') min = dayStart(now) - 6 * 86400;
    else if (S.period === '30') min = dayStart(now) - 29 * 86400;
    return { min: min, max: max };
  }
  function filteredRows() {
    var pb = periodBounds(), min = pb.min, max = pb.max; ensureFrom(min);
    var want = S.item === '' ? null : Number(S.item);
    return loadedRows().filter(function (r) { if (r.t < min || r.t >= max) return false; if (S.kind !== 'all' && (r.k || 'b') !== S.kind) return false; if (want != null && !r.it.some(function (x) { return x.i === want; })) return false; return true; });
  }
  function rowTotal(r) { if (r.tt != null) return r.tt; var s = 0; for (var i = 0; i < r.it.length; i++) { if (r.it[i].t == null) return null; s += r.it[i].t; } return r.it.length ? s : null; }
  function rowQty(r) { var s = 0; for (var i = 0; i < r.it.length; i++) { if (r.it[i].q == null) return null; s += r.it[i].q; } return s; }
  function summarize(rows) {
    var by = {}, spent = 0, sold = 0, bq = 0, sq = 0, bTx = 0, sTx = 0, unknown = 0;
    function side() { return { q: 0, t: 0, tOk: true, n: 0 }; }
    rows.forEach(function (r) {
      var sell = r.k === 's', rt = rowTotal(r); if (sell) sTx++; else bTx++; if (rt != null) { if (sell) sold += rt; else spent += rt; } else unknown++;
      r.it.forEach(function (x) { var k = x.i == null ? 'x' : x.i, a = by[k] || (by[k] = { i: x.i, b: side(), s: side() }), sd = sell ? a.s : a.b; sd.n++; if (x.q != null) { sd.q += x.q; if (sell) sq += x.q; else bq += x.q; } if (x.t != null) sd.t += x.t; else sd.tOk = false; });
    });
    var list = Object.keys(by).map(function (k) { return by[k]; }); list.sort(function (a, b) { return (b.b.t + b.s.t) - (a.b.t + a.s.t); });
    return { spent: spent, sold: sold, bq: bq, sq: sq, bTx: bTx, sTx: sTx, count: rows.length, unknown: unknown, items: list };
  }
  
  var CSS = [
    ':host{all:initial}*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}',
    '.wrap{position:fixed;inset:0;pointer-events:none;z-index:2147483000;font:14px/1.4 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;color:#e8ebf0;font-variant-numeric:tabular-nums}',
    '.fab{position:fixed;bottom:calc(72px + env(safe-area-inset-bottom,0px));width:44px;height:44px;border-radius:50%;border:1px solid #2c3645;background:#181e27;color:#5bb6d6;display:grid;place-items:center;pointer-events:auto;cursor:grab;box-shadow:0 2px 10px rgba(0,0,0,.45);padding:0;overflow:hidden;touch-action:none;-webkit-touch-callout:none;user-select:none}',
    '.fab.left{left:10px}.fab.right{right:10px}.fab.drag{cursor:grabbing;transform:scale(1.1);box-shadow:0 6px 18px rgba(0,0,0,.6)}',
    '.fab.st-fly{color:#3ddc84;border-color:#3ddc84}.fab.st-abroad{color:#4f9dff;border-color:#4f9dff}.fab.st-home{color:#8a94a3;border-color:#3a4453}.fab.st-unk{color:#8a94a3;border-color:#2c3645;opacity:.75}',
    '.fab.busy svg{animation:flyby 1.35s infinite}.fab svg,.travel .pl svg{position:relative;z-index:1}',
    '.scrim{position:fixed;inset:0;background:rgba(10,12,16,.78);pointer-events:auto;display:none;touch-action:none}',
    '.sheet{position:fixed;left:0;right:0;bottom:0;height:90vh;height:90dvh;background:#181e27;border:1px solid #2c3645;border-bottom:0;border-radius:16px 16px 0 0;display:none;flex-direction:column;pointer-events:auto;overflow:hidden}',
    '.show .scrim{display:block}.show .sheet{display:flex}',
    '@media(min-width:700px){.sheet{top:0;left:0;right:0;bottom:0;margin:auto;width:min(620px,calc(100vw - 32px));height:min(82vh,780px);height:min(82dvh,780px);border-radius:16px;border-bottom:1px solid #2c3645;box-shadow:0 10px 30px rgba(0,0,0,.5)}}',
    '.head{display:flex;align-items:center;gap:8px;padding:12px 12px 8px 16px}.ttl{flex:1;min-width:0}.ttl b{display:block;font-size:16px}.ttl small{display:block;color:#93a0b3;font-size:12px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;min-height:16px}.ttl small.ok{color:#7bc47f}.ttl small.warn{color:#e5b45a}.ttl small.bad{color:#e57373;white-space:normal}',
    '.btn{font:inherit;color:#e8ebf0;background:#1f2733;border:1px solid #2c3645;border-radius:8px;padding:8px 12px;cursor:pointer;min-height:36px}.btn.pri{background:#5bb6d6;border-color:#5bb6d6;color:#0c1a21;font-weight:600}.btn.bad{color:#e57373}.btn[disabled]{opacity:.5;cursor:default}',
    'a.btn{text-decoration:none;display:inline-flex;align-items:center;justify-content:center;white-space:nowrap}.btn.col{width:auto;min-width:84px;max-width:118px;padding:8px 12px;display:inline-flex;align-items:center;justify-content:center;text-align:center;white-space:nowrap}.btn.col .mq-host{flex:1;text-align:center}',
    '.icon{font:inherit;width:40px;height:40px;border-radius:8px;border:0;background:transparent;color:#93a0b3;cursor:pointer;font-size:16px}',
    '.tabs{display:flex;border-bottom:1px solid #2c3645;padding:0 8px}.tab{font:inherit;flex:1;background:none;border:0;border-bottom:2px solid transparent;color:#93a0b3;padding:10px 4px;cursor:pointer}.tab.on{color:#e8ebf0;border-bottom-color:#5bb6d6}',
    '.body{flex:1;overflow:auto;overscroll-behavior:contain;padding-bottom:calc(16px + env(safe-area-inset-bottom,0px))}',
    '.filters{display:flex;flex-wrap:wrap;gap:6px;padding:12px 16px 4px;align-items:center}.chip{font:inherit;font-size:13px;color:#93a0b3;background:transparent;border:1px solid #2c3645;border-radius:999px;padding:8px 13px;min-height:36px;cursor:pointer}.chip.on{color:#0c1a21;background:#5bb6d6;border-color:#5bb6d6;font-weight:600}',
    'select,input[type=text],textarea{font:inherit;font-size:16px;color:#e8ebf0;background:#12161d;border:1px solid #2c3645;border-radius:8px;padding:8px 10px;width:100%}textarea{min-height:84px;resize:vertical;font-size:13px}',
    '.tear{border-top:1.5px dashed #2c3645;margin:14px 16px 0}.day{display:flex;justify-content:space-between;align-items:baseline;padding:10px 16px 4px;gap:8px}.day b{font-size:13px}.day span{color:#93a0b3;font-size:12px}',
    '.row{display:grid;grid-template-columns:var(--tmw,44px) 1fr auto;gap:2px 10px;padding:9px 16px;cursor:pointer;border:0;background:none;color:inherit;text-align:left;font:inherit;width:100%}.row .tm{color:#93a0b3;font-size:12px;padding-top:2px}.row .nm{min-width:0;overflow-wrap:anywhere}.row .sub{display:block;color:#93a0b3;font-size:12px}.row .tot{text-align:right;font-weight:600;white-space:nowrap}.row .tot small{display:block;font-size:12px;font-weight:600}.row .tot.in{color:#7bc47f}',
    '.warnTag{color:#e5b45a;font-size:12px}.detail{padding:4px 16px 12px calc(26px + var(--tmw,44px));color:#93a0b3;font-size:12px}.detail pre{margin:6px 0;white-space:pre-wrap;word-break:break-all;background:#12161d;border:1px solid #2c3645;border-radius:8px;padding:8px;color:#c4cdda;max-height:200px;overflow:auto;font:12px/1.4 ui-monospace,Menlo,Consolas,monospace}',
    '.more{display:block;margin:14px auto 0}.empty{padding:28px 20px;color:#93a0b3;text-align:center}.empty b{display:block;color:#e8ebf0;margin-bottom:6px;font-size:15px}',
    '.kv{display:grid;grid-template-columns:1fr auto;gap:6px 12px;padding:14px 16px 4px}.kv dt{color:#93a0b3}.kv dd{margin:0;text-align:right;font-weight:600}',
    '.it{padding:10px 16px;border-top:1px solid #232c3a}.it .l1{display:flex;justify-content:space-between;gap:10px}.it .l1 b{font-weight:600;overflow-wrap:anywhere}.it .l2{color:#93a0b3;font-size:12px;margin-top:2px}.pos{color:#7bc47f}.neg{color:#e57373}',
    '.sec{padding:2px 16px 6px;border-top:1px solid #232c3a}.sec:first-child{border-top:0}.sec p{margin:0 0 10px;color:#93a0b3;font-size:13px}.btns{display:flex;flex-wrap:wrap;gap:8px;margin:8px 0}',
    '.seg{display:inline-flex;border:1px solid #2c3645;border-radius:8px;overflow:hidden}.seg button{font:inherit;font-size:13px;background:none;border:0;color:#93a0b3;padding:7px 12px;cursor:pointer}.seg button.on{background:#5bb6d6;color:#0c1a21;font-weight:600}',
    '.chk{display:flex;gap:10px;align-items:center;margin:10px 0}.chk input{width:18px;height:18px}.fld{margin:8px 0}',
    '.area{display:inline-block;margin-left:8px;padding:1px 8px;border:1px solid #2c3645;border-radius:999px;color:#9fb3c8;font-size:11px;line-height:16px;vertical-align:1px;white-space:nowrap}.area.unk{color:#6f7b8d;border-style:dashed}',
    '.arow{display:grid;grid-template-columns:minmax(0,1fr) 172px;align-items:center;gap:10px;margin:8px 0}.arow .al{min-width:0}.arow .al b{display:block}.arow .al small{display:block;color:#93a0b3;font-size:12px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}',
    '.range{display:flex;gap:10px;padding:8px 16px 2px;flex-wrap:wrap}.range label{display:flex;flex-direction:column;gap:4px;color:#93a0b3;font-size:12px;flex:1;min-width:140px}.range input{font:inherit;font-size:16px;color:#e8ebf0;background:#12161d;border:1px solid #2c3645;border-radius:8px;padding:8px 10px;color-scheme:dark;width:100%;min-height:40px}.rangeNote{padding:4px 16px 0;color:#e5b45a;font-size:12px}',
    'input[type=file]{font:inherit;font-size:13px;color:#93a0b3;width:100%}input[type=file]::file-selector-button{font:inherit;color:#e8ebf0;background:#1f2733;border:1px solid #2c3645;border-radius:8px;padding:8px 12px;margin-right:10px;cursor:pointer}',
    '.travel{display:flex;align-items:center;gap:10px;padding:10px 14px;border-bottom:1px solid #2c3645}.travel .pl{display:grid;place-items:center;width:34px;height:34px;border-radius:50%;border:1.5px solid currentColor;flex:none;position:relative;overflow:hidden}',
    '.travel.st-fly .pl{color:#3ddc84}.travel.st-abroad .pl{color:#4f9dff}.travel.st-home .pl,.travel.st-unk .pl{color:#8a94a3}.travel .tx{flex:1;min-width:0}.travel .tx b{display:block;font-size:14px}.travel .tx small{display:block;color:#93a0b3;font-size:12px;overflow-wrap:anywhere}.travel .tx small.cdl{color:#3ddc84;font-weight:600}.travel .tx small.cdl .w{color:#e5b45a;font-weight:400}.travel .go{flex:none}',
    '.steps{margin:6px 0 10px;padding-left:20px;color:#93a0b3;font-size:13px}.steps li{margin:3px 0}',
    '.wind{position:absolute;left:50%;top:50%;width:0;height:0;transform:rotate(-45deg);pointer-events:none}.fab:not(.st-fly) .wind{display:none}.wind i{position:absolute;left:0;height:2px;border-radius:2px;background:currentColor;opacity:0;animation:wind .95s linear infinite}',
    '.wind i:nth-child(1){top:-15px;width:15px;animation-delay:-.15s}.wind i:nth-child(2){top:-8px;width:9px;animation-duration:.8s;animation-delay:-.55s}.wind i:nth-child(3){top:8px;width:11px;animation-duration:1.1s;animation-delay:-.3s}.wind i:nth-child(4){top:15px;width:16px;animation-duration:.85s;animation-delay:-.7s}',
    '@keyframes wind{0%{transform:translateX(28px);opacity:0}15%{opacity:.8}85%{opacity:.8}100%{transform:translateX(-40px);opacity:0}}',
    '.row.trip .nm{font-weight:600}.row.trip .sub{font-weight:400}.trip .chev{display:inline-block;width:16px;margin-right:2px;color:#93a0b3;vertical-align:-2px}.trip .chev svg{width:12px;height:12px;transition:transform .15s}.trip[aria-expanded=true] .chev svg{transform:rotate(90deg)}',
    '.kids{margin:0 0 6px 24px;border-left:2px solid #2c3645}.kids .row{padding-left:10px}.kids .detail{padding-left:calc(20px + var(--tmw,44px))}.nw{white-space:nowrap}',
    '.sell{display:inline-block;margin-left:8px;padding:1px 7px;border-radius:999px;background:rgba(123,196,127,.14);color:#7bc47f;font-size:11px;line-height:16px;vertical-align:1px}',
    '.sech{display:flex;align-items:center;gap:8px;width:100%;min-height:44px;padding:0;background:none;border:0;color:#e8ebf0;font:inherit;font-size:14px;font-weight:600;text-align:left;cursor:pointer}.sech .st{flex:none}.sech .sh{flex:1;min-width:0;text-align:right;color:#93a0b3;font-size:12px;font-weight:400;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.sech svg{flex:none;margin-left:auto;color:#93a0b3;transition:transform .15s;transform:rotate(90deg)}.sech .sh+svg{margin-left:0}.sec.fold .sech svg{transform:none}.sec.fold .secb{display:none}',
    '.fbar{flex:none;max-height:46vh;max-height:46dvh;overflow-y:auto;border-bottom:1px solid #232c3a;background:#181e27}.fbar[hidden]{display:none}',
    '.fhead{display:flex;align-items:center;gap:8px;width:100%;min-height:40px;padding:0 16px;background:none;border:0;color:#93a0b3;font:inherit;font-size:13px;text-align:left;cursor:pointer}.fhead .ft{flex:none;color:#e8ebf0;font-weight:600}.fhead .fs{display:none;flex:1;min-width:0;text-align:right;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.fbar.min .fhead .fs{display:block}.fhead svg{flex:none;margin-left:auto;transform:rotate(90deg);transition:transform .15s}.fbar.min .fhead .fs+svg{margin-left:0}.fbar.min .fhead svg{transform:none}',
    '.fwrap{display:grid;grid-template-rows:1fr;transition:grid-template-rows .22s ease,visibility 0s}.finner{overflow:hidden;min-height:0}.fbar.min .fwrap{grid-template-rows:0fr;visibility:hidden;transition:grid-template-rows .22s ease,visibility 0s .22s}.fbar .filters{padding-top:2px}.kinds{padding:6px 16px 10px}',
    '#keyInput,#bridgeToken{-webkit-text-security:disc;text-security:disc}',
    '.mq-host{--mqp:12px;position:relative;display:block;min-width:0;overflow:hidden;white-space:nowrap}.mq-host .sxt{display:inline-block;padding:0 var(--mqp)}.mq-host.flat{--mqp:8px;margin:0 -8px}',
    '.mq-host.mq{-webkit-mask-image:linear-gradient(90deg,transparent 0,#000 var(--mqp),#000 calc(100% - var(--mqp)),transparent 100%);mask-image:linear-gradient(90deg,transparent 0,#000 var(--mqp),#000 calc(100% - var(--mqp)),transparent 100%)}.mq-host.mq .sxt{animation:mq var(--mqd,7s) ease-in-out var(--mqdl,0s) infinite alternate}',
    '@keyframes mq{0%,20%{transform:translateX(0)}80%,100%{transform:translateX(calc(var(--mq,0px) * -1))}}',
    '.sx{position:relative;height:36px;min-width:0;border:1px solid #2c3645;border-radius:8px;background:#12161d}.sx .sxv{position:absolute;left:0;right:26px;top:0;bottom:0;display:flex;align-items:center;font-size:14px;pointer-events:none}.sx .sxv>.mq-host{flex:1 1 auto}.sx .sxt{flex:none}.sx>svg{position:absolute;right:9px;top:50%;margin-top:-7px;color:#93a0b3;transform:rotate(90deg);pointer-events:none}.sx select{position:absolute;inset:0;z-index:2;width:100%;height:100%;margin:0;padding:0;border:0;opacity:0;font-size:16px;cursor:pointer;-webkit-appearance:none;appearance:none}',
    '.det{display:flex;align-items:center;gap:8px;width:172px;height:44px;padding:0 10px;border:1px solid rgba(61,220,132,.28);border-radius:8px;background:rgba(61,220,132,.07)}.det .dk{flex:none;display:grid;place-items:center;color:#3ddc84}.det .dtx{flex:1;min-width:0;display:flex;flex-direction:column;justify-content:center;line-height:1.3}.det .mq-host{font-size:14px;font-weight:600}.det small{font-size:11px;color:#7fbf9a;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.det.no{border:1px dashed #2c3645;background:transparent}.det.no .dk,.det.no small{color:#93a0b3}.det.no .mq-host{font-weight:400;color:#93a0b3}',
    '.filters .isel{flex:1 1 150px;min-width:150px}@keyframes flyby{0%{transform:translate(0,0);opacity:1}38%{transform:translate(22px,-22px);opacity:0}39%{transform:translate(-22px,22px);opacity:0}100%{transform:translate(0,0);opacity:1}}'
    ,'.scrim{animation:ablFade .22s ease both}',
    '.sheet{animation:ablSlide .28s cubic-bezier(.16,1,.3,1) both}',
    '@keyframes ablFade{from{opacity:0}to{opacity:1}}',
    '@keyframes ablSlide{from{opacity:0;transform:translateY(24px) scale(.985)}to{opacity:1;transform:translateY(0) scale(1)}}',
    '.fab{transition:transform .18s cubic-bezier(.2,.8,.2,1),box-shadow .2s ease,border-color .2s ease}.fab:active{transform:scale(.92)}',
    '.fab.st-fly{box-shadow:0 0 0 3px rgba(61,220,132,.18),0 4px 14px rgba(0,0,0,.5)}.fab.st-abroad{box-shadow:0 0 0 3px rgba(79,157,255,.18),0 4px 14px rgba(0,0,0,.5)}',
    '.btn,.chip,.tab,.row,.sech,.fhead{transition:transform .1s ease,background-color .15s ease,opacity .15s ease,border-color .15s ease}',
    '.btn:active,.chip:active{transform:scale(.96)}.row{border-radius:10px;margin:1px 8px;width:calc(100% - 16px)}.row:active{background:#232c3a;transform:scale(.99)}',
    '.kids,.detail{animation:ablFade .2s ease both}'
    ,'.seg{max-width:100%;flex-wrap:wrap}.fld .seg{margin-top:2px}',
    '@media(max-width:440px){.head{padding:10px 10px 8px 14px}.travel{padding:10px 12px;gap:8px}.btn.col{min-width:78px;padding:8px 10px;font-size:13px}.seg button{padding:7px 9px;font-size:12.5px}.arow{grid-template-columns:minmax(0,1fr) 136px}.det{width:136px}}',
    '@media(min-width:700px){.scrim{backdrop-filter:blur(4px);-webkit-backdrop-filter:blur(4px)}.sheet{width:min(680px,calc(100vw - 40px));height:min(84vh,820px);height:min(84dvh,820px)}}',
    '.wrap.light{color:#0f172a}.wrap.light .sheet,.wrap.light .fbar{background:#f8fafc;border-color:#cbd5e1}.wrap.light .fab{background:#ffffff;border-color:#cbd5e1;color:#0284c7}.wrap.light .btn{background:#e2e8f0;border-color:#cbd5e1;color:#0f172a}.wrap.light .btn.pri,.wrap.light .chip.on,.wrap.light .seg button.on{background:#0284c7;border-color:#0284c7;color:#ffffff}.wrap.light .tab,.wrap.light .ttl small,.wrap.light .day span,.wrap.light .row .tm,.wrap.light .row .sub,.wrap.light .sec p,.wrap.light .kv dt,.wrap.light .it .l2,.wrap.light .empty,.wrap.light .fhead,.wrap.light .sech .sh{color:#475569}.wrap.light .tab.on,.wrap.light .sech,.wrap.light .fhead .ft,.wrap.light .empty b{color:#0f172a}.wrap.light .tabs,.wrap.light .travel,.wrap.light .sec,.wrap.light .it,.wrap.light .fbar{border-color:#e2e8f0}.wrap.light .tear{border-top-color:#cbd5e1}.wrap.light input,.wrap.light textarea,.wrap.light select,.wrap.light .sx,.wrap.light .detail pre{background:#ffffff;border-color:#cbd5e1;color:#0f172a}.wrap.light .chip,.wrap.light .seg{border-color:#cbd5e1}.wrap.light .chip,.wrap.light .seg button{color:#475569}.wrap.light .row:active{background:#e2e8f0}'
  ].join('\n');
  
  function plane(size) { return '<svg width="' + size + '" height="' + size + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M17.8 19.2 16 11l3.5-3.5C21 6 21.5 4 21 3c-1-.5-3 0-4.5 1.5L13 8 4.8 6.2c-.5-.1-.9.1-1.1.5l-.3.5c-.2.5-.1 1 .3 1.3L9 12l-2 3H4l-1 1 3 2 2 3 1-1v-3l3-2 3.5 5.3c.3.4.8.5 1.3.3l.5-.2c.4-.3.6-.7.5-1.2z"/></svg>'; }
  function mount() {
    var host = document.createElement('div'); host.id = 'abl-host'; document.documentElement.appendChild(host);
    var root = host.attachShadow({ mode: 'open' });
    root.innerHTML = '<style>' + CSS + '</style><div class="wrap" id="wrap"><button class="fab left" id="fab" aria-label="' + T('fabLabel') + '" title="Abroad Log">' + WIND + plane(20) + '</button><div class="scrim" data-act="close"></div><section class="sheet" role="dialog" aria-modal="true" aria-label="Abroad Log" tabindex="-1"><div class="head"><div class="ttl"><b>Abroad Log</b><small id="status" role="status" aria-live="polite"></small></div><button class="btn pri col" id="syncBtn" data-act="sync">' + T('sync') + '</button><button class="icon" data-act="close" aria-label="' + T('close') + '">✕</button></div><div class="travel st-unk" id="travel"></div><nav class="tabs" role="tablist" aria-label="' + T('tabs') + '"><button class="tab" role="tab" aria-selected="true" data-tab="log">' + T('tabLog') + '</button><button class="tab" role="tab" aria-selected="false" data-tab="sum">' + T('tabSum') + '</button><button class="tab" role="tab" aria-selected="false" data-tab="set">' + T('tabSet') + '</button></nav><div class="fbar" id="fbar" hidden></div><div class="body" id="body" role="tabpanel"></div></section></div>';
    S.root = root; S.wrap = root.getElementById('wrap'); S.body = root.getElementById('body'); S.fbarEl = root.getElementById('fbar'); S.sheet = root.querySelector('.sheet'); S.fab = root.getElementById('fab'); S.statusEl = root.getElementById('status'); S.travelEl = root.getElementById('travel');
    host.setAttribute('lang', lang()); host.style.setProperty('--tmw', useHour12() ? '68px' : '44px');
    root.querySelector('.scrim').addEventListener('wheel', function (e) { e.preventDefault(); }, { passive: false });
    root.addEventListener('click', onClick); root.addEventListener('pointerdown', onPointerDown); root.addEventListener('pointermove', onPointerMove); root.addEventListener('pointerup', onPointerUp); root.addEventListener('pointercancel', onPointerUp);
    root.addEventListener('contextmenu', function (e) { if (e.target.closest && e.target.closest('#fab')) e.preventDefault(); });
    window.addEventListener('resize', function () { if (S.cfg.pos) applyPos(); clearTimeout(S.mqTimer); S.mqTimer = setTimeout(fitMq, 150); });
    document.addEventListener('visibilitychange', function () { if (!document.hidden) refreshTravel(25); });
    root.addEventListener('change', onChange);
    root.addEventListener('focusout', function () { if (S.renderLater) setTimeout(function () { if (S.renderLater && isOpen()) renderBg(); }, 250); });
    document.addEventListener('keydown', function (e) { if (e.key === 'Escape' && isOpen()) closePanel(); });
    applyPos(); paintFab(); paintTravel();
  }
  
  function isOpen() { return S.wrap.classList.contains('show'); }
  function paintFab() {
    var k = travelKind(S.travel); S.fab.className = 'fab ' + (S.cfg.side === 'right' ? 'right' : 'left') + ' st-' + k + (S.busy ? ' busy' : '') + (drag && drag.moved ? ' drag' : '');
    var t = S.travel, tip = 'Abroad Log';
    if (k === 'fly') tip += T('fabFly') + (etaOf(t) > nowTs() ? T('fabLand', { t: fmtClock(etaOf(t)) }) : '');
    else if (k === 'abroad') tip += T('fabAbroad') + (t && String(t.state).toLowerCase() === 'hospital' ? T('fabHosp') : '');
    else if (k === 'home') tip += T('fabHome');
    if (S.cfg.fabTap === 'travel') tip += T('fabTapTravel');
    S.fab.title = tip; S.fab.setAttribute('aria-label', tip);
  }
  function paintBusy() { paintFab(); var b = S.root.getElementById('syncBtn'); if (b) { b.disabled = S.busy; b.textContent = S.busy ? T('syncing') : T('sync'); } }
  function setStatus(msg, kind) { if (!S.statusEl) return; S.statusEl.textContent = msg; S.statusEl.className = kind || ''; }
  function idleStatus() { if (S.busy) return; var h = getHalt(); if (!getKey()) setStatus(T('noKeyStatus'), 'warn'); else if (h) setStatus(haltText(h), 'warn'); else setStatus(T('statusLine', { ago: ago(S.meta.lastSync), n: rowCount() })); }
  function timeVars() { if (S.root) S.root.host.style.setProperty('--tmw', useHour12() ? '68px' : '44px'); }
  function applyTime() { timeVars(); paintFab(); paintTravel(); render(); }
  function applyLang() {
    if (!S.root) return; S.root.host.setAttribute('lang', lang());
    var map = { log: 'tabLog', sum: 'tabSum', set: 'tabSet' };
    Object.keys(map).forEach(function (k) { var el = S.root.querySelector('[data-tab="' + k + '"]'); if (el) el.textContent = T(map[k]); });
    var c = S.root.querySelector('.icon[data-act="close"]'); if (c) c.setAttribute('aria-label', T('close'));
    var nav = S.root.querySelector('.tabs'); if (nav) nav.setAttribute('aria-label', T('tabs'));
    paintBusy(); paintTravel(); render(); idleStatus();
  }
  function openPanel() {
    S.wrap.classList.add('show'); paintTravel(); clearInterval(tickTimer); tickTimer = setInterval(tickTravel, 1000);
    if (!needsLoad(periodBounds().min)) afterRows();
    else { paintFbar(); S.body.innerHTML = '<div class="empty">' + T('loadingHist') + '</div>'; requestAnimationFrame(function () { setTimeout(function () { if (isOpen()) afterRows(); }, 0); }); }
    try { S.sheet.focus({ preventScroll: true }); } catch (e) {}
  }
  function afterRows() {
    render(); idleStatus();
    if (getKey()) refreshTravel(25);
    if (getKey() && !S.busy && nowTs() - S.meta.lastSync > STALE_OPEN) runSync({ silent: true });
    else if (getKey()) refreshItems().then(function () { if (isOpen()) renderBg(); }, function () {});
  }
  function renderSoon() { if (!needsLoad(periodBounds().min)) { render(); return; } paintFbar(); S.body.innerHTML = '<div class="empty">' + T('loadingHist') + '</div>'; requestAnimationFrame(function () { setTimeout(render, 0); }); }
  function closePanel() { S.wrap.classList.remove('show'); clearInterval(tickTimer); try { S.fab.focus({ preventScroll: true }); } catch (e) {} }
  function renderBg() { var ae = S.root && S.root.activeElement; if (S.tab === 'set' && ae && S.body.contains(ae) && /^(INPUT|TEXTAREA|SELECT)$/.test(ae.tagName)) { S.renderLater = true; return; } render(); }
  function render() {
    if (!S.root) return; S.renderLater = false;
    var tabs = S.root.querySelectorAll('.tab'); for (var i = 0; i < tabs.length; i++) { var on = tabs[i].getAttribute('data-tab') === S.tab; tabs[i].classList.toggle('on', on); tabs[i].setAttribute('aria-selected', on ? 'true' : 'false'); }
    paintFbar();
    var top = S.body.scrollTop, keep = {}; ['keyInput', 'impText', 'bridgeToken'].forEach(function (id) { var e = S.root.getElementById(id); if (e && e.value) keep[id] = e.value; });
    S.body.innerHTML = S.tab === 'log' ? viewLog() : S.tab === 'sum' ? viewSum() : viewSet();
    Object.keys(keep).forEach(function (id) { var e = S.root.getElementById(id); if (e) e.value = keep[id]; });
    S.body.scrollTop = top; if (!S.busy) idleStatus(); fitMq();
  }
  
  var CHEV = '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 6l6 6-6 6"/></svg>';
  function sxBox(label, selectHtml, cls) { return '<div class="sx' + (cls ? ' ' + cls : '') + '"><span class="sxv"><span class="mq-host"><span class="sxt">' + esc(label) + '</span></span></span>' + CHEV + selectHtml + '</div>'; }
  var ICON_OK = '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>';
  var ICON_WAIT = '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 1.8"/></svg>';
  function detChip(name, manual) { return name ? '<div class="det"><span class="dk">' + ICON_OK + '</span><span class="dtx"><span class="mq-host flat"><span class="sxt">' + esc(name) + '</span></span><small>' + T(manual ? 'areaManual' : 'areaDetected') + '</small></span></div>' : '<div class="det no"><span class="dk">' + ICON_WAIT + '</span><span class="dtx"><span class="mq-host flat"><span class="sxt">' + T('areaPending') + '</span></span><small>' + T('areaPendingSub') + '</small></span></div>'; }
  function fitMq() {
    if (!S.root || !isOpen()) return;
    var hs = S.root.querySelectorAll('.mq-host'), w = [], i;
    for (i = 0; i < hs.length; i++) { var t = hs[i].firstElementChild; w.push(t ? t.offsetWidth - hs[i].clientWidth : 0); }
    for (i = 0; i < hs.length; i++) { var h = hs[i], over = w[i]; if (over > 1) { var dur = Math.max(6, 3.5 + over / 18); h.style.setProperty('--mq', over + 'px'); h.style.setProperty('--mqd', dur.toFixed(2) + 's'); h.style.setProperty('--mqdl', '-' + ((i * 1.7) % dur).toFixed(2) + 's'); h.classList.add('mq'); } else h.classList.remove('mq'); }
  }
  
  function filterBar() {
    var P = [['today', 'pToday'], ['yest', 'pYest'], ['7', 'p7'], ['30', 'p30'], ['all', 'pAll'], ['custom', 'pCustom']], h = '<div class="filters">';
    P.forEach(function (p) { h += '<button class="chip' + (S.period === p[0] ? ' on' : '') + '" data-period="' + p[0] + '">' + T(p[1]) + '</button>'; });
    var ids = itemIds().slice().sort(function (a, b) { return itemName(a).localeCompare(itemName(b)); });
    if (ids.length) {
      var sel = '<select id="itemSel" aria-label="' + T('filterItem') + '"><option value="">' + T('allItems') + '</option>';
      ids.forEach(function (i) { sel += '<option value="' + i + '"' + (String(i) === String(S.item) ? ' selected' : '') + '>' + esc(itemName(i)) + '</option>'; });
      h += sxBox(S.item === '' ? T('allItems') : itemName(Number(S.item)), sel + '</select>', 'isel');
    }
    h += '</div><div class="kinds"><div class="seg" role="group" aria-label="' + T('kindLabel') + '">' + [['all', 'kAll'], ['b', 'kBuy'], ['s', 'kSell']].map(function (k) { return '<button data-kind="' + k[0] + '" class="' + (S.kind === k[0] ? 'on' : '') + '">' + T(k[1]) + '</button>'; }).join('') + '</div></div>';
    if (S.period === 'custom') {
      var maxD = ymd(nowTs());
      h += '<div class="range"><label>' + T('from') + '<input type="date" id="fromD" value="' + esc(S.from) + '" max="' + maxD + '"></label><label>' + T('to') + '<input type="date" id="toD" value="' + esc(S.to) + '" max="' + maxD + '"></label></div>';
      if (S.from && S.to && S.from > S.to) h += '<div class="rangeNote">' + T('rangeSwap') + '</div>';
      h += '<div class="rangeNote" style="color:#93a0b3">' + T('rangeHint', { z: S.cfg.tz === 'tct' ? T('zoneTct') : T('zoneLocal') }) + '</div>';
    }
    return h;
  }
  function filterSummary() { var per = { today: 'pToday', yest: 'pYest', '7': 'p7', '30': 'p30', all: 'pAll' }[S.period]; return (per ? T(per) : (S.from || S.to ? (S.from || '…') + ' → ' + (S.to || '…') : T('pCustom'))) + ' · ' + T(S.kind === 'b' ? 'kBuy' : S.kind === 's' ? 'kSell' : 'kAll') + ' · ' + (S.item === '' ? T('allItems') : itemName(Number(S.item))); }
  function paintFbar() {
    var el = S.fbarEl; if (!el) return;
    if (S.tab === 'set') { el.hidden = true; el.innerHTML = ''; S.fbarHtml = ''; return; }
    var min = !!S.cfg.fmin, html = '<button class="fhead" data-fmin="1" aria-expanded="' + (!min) + '" aria-label="' + T(min ? 'filterMax' : 'filterMin') + '"><span class="ft">' + T('filter') + '</span><span class="fs">' + esc(filterSummary()) + '</span>' + CHEV + '</button><div class="fwrap"><div class="finner">' + filterBar() + '</div></div>';
    if (!el.hidden && S.fbarHtml === html) return;
    S.fbarHtml = html; el.hidden = false; el.className = 'fbar' + (min ? ' min' : ''); el.innerHTML = html;
  }
  function emptyState() { return !getKey() ? '<div class="empty"><b>' + T('emptyKeyT') + '</b>' + T('emptyKeyB') + '</div>' : !rowCount() ? '<div class="empty"><b>' + T('emptyNoneT') + '</b>' + T('emptyNoneB') + '</div>' : '<div class="empty"><b>' + T('emptyFilterT') + '</b>' + T('emptyFilterB') + '</div>'; }
  function chipName(r) { return r.a != null ? (areaName(r.a) || T('areaN', { a: r.a })) : (r.c || null); }
  function tripName(rows) { var fb = null; for (var i = 0; i < rows.length; i++) { var r = rows[i]; if (r.a != null && areaName(r.a)) return areaName(r.a); if (r.c) return r.c; if (r.a != null && !fb) fb = T('areaN', { a: r.a }); } return fb; }
  function sameTrip(a, b) { var x = tripAt(a.t); return !!x && x === tripAt(b.t); }
  function dayHeaderHtml(g) {
    var bq = 0, bt = 0, btK = true, sq = 0, st = 0, stK = true, nb = 0, ns = 0;
    g.rows.forEach(function (r) { var t = rowTotal(r), q = rowQty(r); if (r.k === 's') { ns++; if (t == null) stK = false; else st += t; if (q != null) sq += q; } else { nb++; if (t == null) btK = false; else bt += t; if (q != null) bq += q; } });
    var parts = []; if (nb) parts.push(qtyFmt(bq) + ' ' + T('unitItem') + ' · ' + money(btK ? bt : null)); if (ns) parts.push(T('sellWord') + ' ' + qtyFmt(sq) + ' · <span class="pos">' + money(stK ? st : null) + '</span>');
    return '<div class="day"><b>' + esc(dayLabel(g.ts)) + '</b><span>' + parts.join(' · ') + '</span></div>';
  }
  function viewLog() {
    var rows = filteredRows(), h = ''; if (!rows.length) return emptyState();
    var n = Math.min(S.limit, rows.length); while (n < rows.length && sameTrip(rows[n - 1], rows[n])) n++;
    var shown = rows.slice(0, n), groups = [], cur = null;
    shown.forEach(function (r) { var k = dayKey(r.t); if (!cur || cur.k !== k) { cur = { k: k, ts: r.t, rows: [] }; groups.push(cur); } cur.rows.push(r); });
    S.grp = {};
    groups.forEach(function (g, gi) {
      if (gi > 0) h += '<div class="tear"></div>';
      h += dayHeaderHtml(g); var rs = g.rows, i = 0;
      while (i < rs.length) { var tr = tripAt(rs[i].t), j = i + 1; if (tr) while (j < rs.length && tripAt(rs[j].t) === tr) j++; if (tr && j - i > 1) h += tripHtml(tr, rs.slice(i, j), g.k); else for (var q = i; q < j; q++) h += rowHtml(rs[q]); i = j; }
    });
    if (rows.length > n) h += '<button class="btn more" data-act="more">' + T('moreBtn', { n: rows.length - n }) + '</button>';
    return h;
  }
  function tripHtml(tr, rows, dk) {
    var key = tr.s + ':' + dk, open = !!S.openTrip[key]; S.grp[key] = rows.map(function (r) { return r.id; });
    var bt = 0, btK = true, st = 0, stK = true, nb = 0, ns = 0, agg = {}, order = [];
    rows.forEach(function (r) { var sell = r.k === 's', t = rowTotal(r); if (sell) ns++; else nb++; if (t == null) { if (sell) stK = false; else btK = false; } else if (sell) st += t; else bt += t; r.it.forEach(function (x) { var id = (sell ? 's' : 'b') + (x.i == null ? 'x' : x.i), a = agg[id]; if (!a) { a = agg[id] = { i: x.i, q: 0, sell: sell }; order.push(a); } if (x.q != null) a.q += x.q; }); });
    order.sort(function (a, b) { return (a.sell ? 1 : 0) - (b.sell ? 1 : 0); });
    var prev = order.slice(0, 3).map(function (a) { return (a.sell ? T('sellWord') + ' ' : '') + esc(itemName(a.i)) + ' ×' + qtyFmt(a.q); }).join(', ');
    if (order.length > 3) prev += ', ' + T('tripMore', { n: order.length - 3 });
    return '<button class="row trip" data-trip="' + esc(key) + '" aria-expanded="' + open + '"><span class="tm">' + fmtTime(rows[0].t) + '</span><span class="nm"><span class="chev">' + CHEV + '</span>' + esc(tripName(rows) || T('tripFlight')) + '<span class="sub">' + T('tripTx', { n: rows.length }) + ' · ' + prev + '</span></span><span class="tot' + (nb ? '' : ' in') + '">' + (nb ? money(btK ? bt : null) : '+' + money(stK ? st : null)) + (nb && ns ? '<small class="pos">+' + money(stK ? st : null) + '</small>' : '') + '</span></button>' + (open ? kidsHtml(key) : '');
  }
  function kidsHtml(key) { var ids = S.grp && S.grp[key] || [], h = '<div class="kids">'; ids.forEach(function (id) { var r = S.rowMap && S.rowMap[id]; if (r) h += rowHtml(r, true); }); return h + '</div>'; }
  function toggleTrip(key, btn) { var next = btn.nextElementSibling; if (S.openTrip[key]) { delete S.openTrip[key]; btn.setAttribute('aria-expanded', 'false'); if (next && next.classList.contains('kids')) next.remove(); return; } S.openTrip[key] = 1; btn.setAttribute('aria-expanded', 'true'); btn.insertAdjacentHTML('afterend', kidsHtml(key)); }
  function rowHtml(r, inGrp) {
    var open = !!S.open[r.id], sell = r.k === 's', name, sub;
    if (r.it.length === 1) { var x = r.it[0]; name = esc(itemName(x.i)) + ' × ' + qtyFmt(x.q); sub = x.e != null ? money(x.e) + ' / pcs' : ''; }
    else if (r.it.length > 1) { name = T('kinds', { n: r.it.length }); sub = r.it.map(function (x) { return esc(itemName(x.i)) + ' ×' + qtyFmt(x.q); }).join(', '); }
    else { name = T('rowUnreadable'); sub = ''; }
    var cn = chipName(r); if (cn && !inGrp) name += '<span class="area' + (r.a != null && !areaName(r.a) ? ' unk' : '') + '">' + esc(cn) + '</span>';
    if (sell) name += '<span class="sell">' + T('sellTag') + '</span>';
    var tot = rowTotal(r), h = '<button class="row" data-row="' + esc(r.id) + '" aria-expanded="' + open + '"><span class="tm">' + fmtTime(r.t) + '</span><span class="nm">' + name + (rowOk(r) ? '' : ' <span class="warnTag">' + T('rowPartial') + '</span>') + (sub ? '<span class="sub">' + sub + '</span>' : '') + '</span><span class="tot' + (sell ? ' in' : '') + '">' + (sell && tot != null ? '+' : '') + money(tot) + '</span></button>';
    return open ? h + detailHtml(r) : h;
  }
  function hasRaw(r) { return !!(r.d && typeof r.d === 'object' && Object.keys(r.d).length); }
  function detailHtml(r) { var body = hasRaw(r) ? JSON.stringify(r.d, null, 1) : JSON.stringify({ items: r.it, total: r.tt }, null, 1) + '\n' + T('detailRaw'); return '<div class="detail">' + esc(T('detailId', { id: r.id, iso: isoUtc(r.t) })) + '<pre>' + esc(body) + '</pre></div>'; }
  function toggleRow(rid, btn) { var next = btn.nextElementSibling; if (S.open[rid]) { delete S.open[rid]; btn.setAttribute('aria-expanded', 'false'); if (next && next.classList.contains('detail')) next.remove(); return; } var r = S.rowMap && S.rowMap[rid]; if (!r) { S.open[rid] = 1; render(); return; } S.open[rid] = 1; btn.setAttribute('aria-expanded', 'true'); btn.insertAdjacentHTML('afterend', detailHtml(r)); }
  
  function viewSum() {
    var rows = filteredRows(), h = ''; if (!rows.length) return emptyState();
    var s = summarize(rows), avg = s.bq ? s.spent / s.bq : null;
    h += '<dl class="kv">';
    if (s.bTx) h += '<dt>' + T('sumSpent') + '</dt><dd>' + money(s.spent) + (s.unknown ? ' <span class="warnTag">' + T('sumUnread', { n: s.unknown }) + '</span>' : '') + '</dd>';
    if (s.sTx) h += '<dt>' + T('sumSold') + '</dt><dd class="pos">' + money(s.sold) + '</dd>';
    if (s.bTx) h += '<dt>' + T('sumQtyBuy') + '</dt><dd>' + qtyFmt(s.bq) + '</dd>';
    if (s.sTx) h += '<dt>' + T('sumQtySell') + '</dt><dd>' + qtyFmt(s.sq) + '</dd>';
    h += '<dt>' + T('sumTx') + '</dt><dd>' + s.count + '</dd>';
    if (s.bTx) h += '<dt>' + T('sumAvg') + '</dt><dd>' + money(avg) + '</dd>';
    h += '</dl><div class="tear"></div>';
    s.items.forEach(function (a) {
      var b = a.b, sl = a.s, avgI = b.tOk && b.q ? b.t / b.q : null, c = a.i != null ? S.items[a.i] : null, mp = c && c.m != null ? c.m : null;
      h += '<div class="it"><div class="l1"><b>' + esc(itemName(a.i)) + '</b><span>' + (b.n ? (b.tOk ? money(b.t) : '—') : '<span class="pos">+' + (sl.tOk ? money(sl.t) : '—') + '</span>') + '</span></div>';
      if (b.n) {
        var diff = ''; if (mp != null && avgI != null) { var d = mp - avgI; diff = T('itemMarket', { m: money(mp) + ' (<span class="' + (d >= 0 ? 'pos' : 'neg') + '">' + (d >= 0 ? '+' : '−') + money(Math.abs(d)) + '</span>/pcs)' }); } else if (mp != null) diff = T('itemMarket', { m: money(mp) });
        h += '<div class="l2">' + T('itemBuy', { q: qtyFmt(b.q), a: money(avgI), n: b.n, d: diff }) + '</div>';
      }
      if (sl.n) h += '<div class="l2">' + T('itemSell', { q: qtyFmt(sl.q), a: money(sl.tOk && sl.q ? sl.t / sl.q : null), n: sl.n, t: '<span class="pos">' + (sl.tOk ? money(sl.t) : '—') + '</span>' }) + '</div>';
      h += '</div>';
    });
    return h + '<div class="empty" style="padding-top:14px;font-size:12px">' + T('sumNote') + '</div>';
  }
  
  var badCache = null, badRev = -1;
  function badRows() { if (badCache && badRev === S.rev) return badCache; badCache = loadedRows().filter(function (r) { return !rowOk(r); }); badRev = S.rev; return badCache; }
  function isFolded(k) { var f = S.cfg.fold && S.cfg.fold[k]; if (typeof f === 'boolean') return f; return !(k === 'api' && !getKey()); }
  function sec(key, title, hint, body) { var f = isFolded(key); return '<div class="sec' + (f ? ' fold' : '') + '"><button class="sech" data-fold="' + key + '" aria-expanded="' + (!f) + '"><span class="st">' + esc(title) + '</span>' + (hint ? '<span class="sh">' + esc(hint) + '</span>' : '') + CHEV + '</button><div class="secb">' + body + '</div></div>'; }

  function viewSet() {
    var hasKey = !!getKey(), rows = loadedRows(), bad = badRows(), h = '';
    h += sec('api', T('sApi'), hasKey ? T('hKeyOn') : T('hKeyOff'), '<p>' + (hasKey ? T('apiSaved') : '') + T('apiIntro') + '</p><div class="btns"><a class="btn pri" href="' + KEY_URL + '" target="_blank" rel="noopener">' + T('apiBtn') + '</a></div><ol class="steps"><li>' + T('apiStep1') + '</li><li>' + T('apiStep2') + '</li><li>' + T('apiStep3') + '</li></ol><div class="fld"><input type="text" id="keyInput" name="abl-apikey" autocomplete="off" autocapitalize="off" autocorrect="off" spellcheck="false" data-lpignore="true" placeholder="' + (hasKey ? T('apiPhNew') : T('apiPh')) + '"></div><div class="btns"><button class="btn pri" data-act="savekey">' + T('apiSave') + '</button>' + (hasKey ? '<button class="btn bad" data-act="delkey">' + T('apiDel') + '</button>' : '') + '</div>');
    
    var fmtSeg = S.cfg.tz === 'tct' ? '<p style="margin:6px 0 0">' + T('tctNote') + '</p>' : '<div style="margin-top:8px"><div class="seg" role="group" aria-label="' + T('hfLabel') + '">' + [['auto', 'hfAuto'], ['12', 'hf12'], ['24', 'hf24']].map(function (o) { return '<button data-hfmt="' + o[0] + '" class="' + ((S.cfg.hfmt || 'auto') === o[0] ? 'on' : '') + '">' + T(o[1]) + '</button>'; }).join('') + '</div></div><p style="margin:6px 0 0">' + T('hfNote', { v: autoHour12() ? 12 : 24 }) + '</p>';
    h += sec('look', T('sLook'), (S.cfg.tz === 'tct' ? 'TCT' : T('hintLocal', { h: useHour12() ? 12 : 24 })) + ' · ' + (lang() === 'id' ? 'Indonesia' : 'English'),
      '<div class="fld"><div class="seg" role="group" aria-label="' + T('tzLabel') + '"><button data-tz="tct" class="' + (S.cfg.tz === 'tct' ? 'on' : '') + '">TCT</button><button data-tz="local" class="' + (S.cfg.tz === 'local' ? 'on' : '') + '">' + T('tzLocal') + '</button></div>' + fmtSeg + '</div>' +
      '<div class="fld"><div class="seg" role="group" aria-label="' + T('langLabel') + '"><button data-lang="id" class="' + (lang() === 'id' ? 'on' : '') + '">Indonesia</button><button data-lang="en" class="' + (lang() === 'en' ? 'on' : '') + '">English</button></div></div>' +
      '<div class="fld"><div class="seg" role="group" aria-label="' + T('posLabel') + '"><button data-side="left" class="' + (!S.cfg.pos && S.cfg.side === 'left' ? 'on' : '') + '">' + T('posLeft') + '</button><button data-side="right" class="' + (!S.cfg.pos && S.cfg.side === 'right' ? 'on' : '') + '">' + T('posRight') + '</button></div><p style="margin:6px 0 0">' + T('posNote') + '</p></div>' +
      '<div class="fld"><div class="seg" role="group" aria-label="' + T('tapLabel') + '"><button data-fabtap="panel" class="' + (S.cfg.fabTap !== 'travel' ? 'on' : '') + '">' + T('tapPanel') + '</button><button data-fabtap="travel" class="' + (S.cfg.fabTap === 'travel' ? 'on' : '') + '">' + T('tapTravel') + '</button></div>' + (S.cfg.fabTap === 'travel' ? '<p style="margin:6px 0 0">' + T('tapNote') + '</p>' : '') + '</div>' +
      '<div class="fld"><div class="seg" role="group" aria-label="' + T('thLabel') + '"><button data-theme="dark" class="' + (S.cfg.theme !== 'light' ? 'on' : '') + '">' + T('thDark') + '</button><button data-theme="light" class="' + (S.cfg.theme === 'light' ? 'on' : '') + '">' + T('thLight') + '</button></div></div>' + '<label class="chk"><input type="checkbox" id="autoChk"' + (S.cfg.auto ? ' checked' : '') + '> ' + T('autoChk') + '</label>');
      
      var bInfo = bridgeInfoText(), lead = bridgeLeadSec();
    h += sec('android', T('sAndroid'), S.cfg.bridge ? T('hOn') : T('hOff'),
      '<p>' + T('aIntro') + '</p>' +
      '<div class="btns"><a class="btn pri" href="' + APK_URL + '" target="_blank" rel="noopener">' + T('aApkBtn') + '</a></div>' +
      '<p style="font-size:11.5px;word-break:break-all">' + esc(APK_URL) + '</p>' +
      '<label class="chk"><input type="checkbox" id="bridgeChk"' + (S.cfg.bridge ? ' checked' : '') + '> ' + T('aChk') + '</label>' +
      '<div class="fld"><small style="display:block;color:#93a0b3;margin-bottom:4px">' + T('aLeadLabel') + '</small><div class="seg">' +
      [[30, 'aLead30'], [60, 'aLead60'], [120, 'aLead120'], [300, 'aLead300']].map(function (x) { return '<button data-blead="' + x[0] + '" class="' + (lead === x[0] ? 'on' : '') + '">' + T(x[1]) + '</button>'; }).join('') +
      '</div></div>' +
      '<label class="chk"><input type="checkbox" id="bridgeHospChk"' + (S.cfg.bridgeHosp !== false ? ' checked' : '') + '> ' + T('aHospChk') + '</label>' +
      '<label class="chk"><input type="checkbox" id="bridgeNewTxChk"' + (S.cfg.bridgeNewTx !== false ? ' checked' : '') + '> ' + T('aNewTxChk') + '</label>' +
      '<div class="fld"><input type="text" id="bridgeUrl" name="abl-bridge-url" autocomplete="off" autocapitalize="off" spellcheck="false" aria-label="' + T('aUrlLabel') + '" placeholder="' + T('aUrlPh') + '" value="' + esc(S.cfg.bridgeUrl || '') + '"></div>' +
      '<div class="fld"><input type="text" id="bridgeToken" name="abl-bridge-token" autocomplete="off" autocapitalize="off" autocorrect="off" spellcheck="false" data-lpignore="true" data-1p-ignore="true" data-bwignore="true" data-form-type="other" aria-label="' + T('aTokenLabel') + '" placeholder="' + (S.cfg.bridgeToken ? T('aTokenNew') : T('aTokenPh')) + '"></div><div class="btns"><button class="btn pri" data-act="bsavetok">' + T('aSaveTok') + '</button>' + (S.cfg.bridgeToken ? '<button class="btn bad" data-act="bdeltok">' + T('aDelTok') + '</button>' : '') + '</div>' +
      '<div class="btns"><button class="btn" data-act="btest">' + T('aTest') + '</button><button class="btn" data-act="bphone">' + T('aTestPhone') + '</button></div>' +
      (bInfo ? '<p>' + esc(bInfo) + '</p>' : ''));
      
      h += sec('dev', T('sDev'), '', '<p>' + T('devText') + '</p><div class="btns"><button class="btn" data-act="full">' + T('devFull') + '</button><button class="btn" data-act="reparse">' + T('devReparse') + '</button></div>');
    h += sec('backup', T('sBackup'), '', '<div class="btns"><button class="btn" data-act="expjson">' + T('bkExpJson') + '</button><button class="btn" data-act="copyjson">' + T('bkCopyJson') + '</button><button class="btn" data-act="expcsv">' + T('bkExpCsv') + '</button></div><div class="fld"><input type="file" id="fileIn" accept=".json,application/json"></div><div class="fld"><textarea id="impText" placeholder="' + T('bkPaste') + '" spellcheck="false">' + esc(S.importText) + '</textarea></div><div class="btns"><button class="btn" data-act="impjson">' + T('bkMerge') + '</button><button class="btn bad" data-act="wipe">' + T('bkWipe') + '</button></div>');

    var as = areaStats(), aids = Object.keys(as.areas).map(Number).sort(function (a, b) { return a - b; }), ab = '<p>' + T('areaText') + '</p>';
    if (!aids.length) ab += '<p>' + T('areaNone') + '</p>';
    aids.forEach(function (a) { var st = as.areas[a], top = Object.keys(st.it).sort(function (x, y) { return st.it[y] - st.it[x]; }).slice(0, 3).map(esc).join(', '), man = manualAreas()[a] || '', auto = autoAreas()[a] || inferredAreas()[a] || ''; ab += '<div class="arow"><div class="al"><b>' + T('areaN', { a: a }) + '</b><small>' + st.n + '× · ' + top + '</small></div>' + detChip(man || auto, !!man) + '</div>'; });
    if (as.none && aids.length) ab += '<p>' + T('areaOld', { n: as.none }) + '</p>';
    h += sec('area', T('sArea'), T('hAreas', { n: aids.length }), ab);
    h += sec('diag', T('sDiag'), T('hRecords', { n: rowCount() }), '<p>' + T('diagText', { n: rowCount(), b: bad.length, l: rows.length < rowCount() ? T('diagLoaded', { n: rows.length }) : '' }) + '</p><p>Abroad Log v' + VERSION + '</p><div class="btns"><button class="btn" data-act="copysample">' + T('diagSample') + '</button><button class="btn" data-act="copystatus">' + T('diagStatus') + '</button></div>');
    return h;
  }
    function onClick(e) {
    var t = e.target.closest ? e.target.closest('[data-act],[data-tab],[data-period],[data-row],[data-trip],[data-fold],[data-fmin],[data-kind],[data-lang],[data-tz],[data-hfmt],[data-theme],[data-blead],[data-side],[data-fabtap],#fab') : null;
    if (!t) return;
    if (t.id === 'fab') { if (S.fabMoved) { S.fabMoved = false; return; } if (S.fabLong) { S.fabLong = false; return; } if (S.cfg.fabTap === 'travel' && !isOpen()) { location.assign(TRAVEL_URL); return; } isOpen() ? closePanel() : openPanel(); return; }
    var tab = t.getAttribute('data-tab'); if (tab) { S.tab = tab; S.limit = ROWS_STEP; render(); S.body.scrollTop = 0; return; }
    var per = t.getAttribute('data-period'); if (per) { S.period = per; S.limit = ROWS_STEP; if (per === 'custom' && !S.from && !S.to) { var n = nowTs(); S.to = ymd(n); S.from = ymd(dayStart(n) - 6 * 86400); } renderSoon(); return; }
    var kd = t.getAttribute('data-kind'); if (kd) { S.kind = kd; S.limit = ROWS_STEP; render(); return; }
    if (t.getAttribute('data-fmin')) { S.cfg.fmin = !S.cfg.fmin; saveCfg(); S.fbarEl.classList.toggle('min', S.cfg.fmin); t.setAttribute('aria-expanded', String(!S.cfg.fmin)); t.setAttribute('aria-label', T(S.cfg.fmin ? 'filterMax' : 'filterMin')); return; }
    var fk = t.getAttribute('data-fold'); if (fk) { var box = t.closest('.sec'), folded = box.classList.toggle('fold'); t.setAttribute('aria-expanded', String(!folded)); S.cfg.fold = S.cfg.fold || {}; S.cfg.fold[fk] = folded; saveCfg(); if (!folded) fitMq(); return; }
    var tk = t.getAttribute('data-trip'); if (tk != null) { toggleTrip(tk, t); return; }
    var rid = t.getAttribute('data-row'); if (rid != null) { toggleRow(rid, t); return; }
    var th = t.getAttribute('data-theme'); if (th) { S.cfg.theme = th; saveCfg(); if (S.wrap) S.wrap.classList.toggle('light', th === 'light'); render(); return; } var lg = t.getAttribute('data-lang'); if (lg) { S.cfg.lang = lg; saveCfg(); applyLang(); return; }
    var tz = t.getAttribute('data-tz'); if (tz) { S.cfg.tz = tz; saveCfg(); applyTime(); return; }
    var hf = t.getAttribute('data-hfmt'); if (hf) { S.cfg.hfmt = hf; saveCfg(); applyTime(); return; }
    var bl = t.getAttribute('data-blead'); if (bl) { S.cfg.bridgeLead = Number(bl); saveCfg(); store.del(K.bridged); bridgeBackoff = 15; bridgeNextTry = 0; bridgeSync(); render(); return; }
    var ft = t.getAttribute('data-fabtap'); if (ft) { S.cfg.fabTap = ft; saveCfg(); paintFab(); render(); return; }
    var side = t.getAttribute('data-side'); if (side) { S.cfg.side = side; S.cfg.pos = null; saveCfg(); applyPos(); paintFab(); render(); return; }
    var act = t.getAttribute('data-act'); if (!act) return;
    if (act === 'close') closePanel();
    else if (act === 'sync') runSync({});
    else if (act === 'more') { S.limit += ROWS_STEP; render(); }
    else if (act === 'savekey') testKey();
    else if (act === 'btest') bridgePing();
    else if (act === 'bphone') bridgePhoneTest();
    else if (act === 'bsavetok') { var bt = S.root.getElementById('bridgeToken'), clean = String((bt && bt.value) || '').replace(/[\s-]/g, '').toUpperCase(); if (!/^[A-Z0-9]{16,64}$/.test(clean)) { setStatus(T('aTokBad'), 'warn'); return; } bridgeSaveToken(clean); if (bt) bt.value = ''; bridgePing(); }
    else if (act === 'bdeltok') { if (confirm(T('aTokDelConfirm'))) { S.cfg.bridgeToken = ''; saveCfg(); store.del(K.bridged); S.bridgeStat = null; setStatus(T('aTokDeleted'), 'warn'); render(); } }
    else if (act === 'delkey') { if (confirm(T('delConfirm'))) { store.del(K.key); setStatus(T('keyDeleted'), 'warn'); render(); } }
    else if (act === 'full') { if (confirm(T('fullConfirm'))) runSync({ full: true }); }
    else if (act === 'reparse') reparse();
    else if (act === 'expjson') download('abroad-log-' + dateStamp() + '.json', exportJson(), 'application/json');
    else if (act === 'copyjson') copyText(exportJson(), T('jsonCopied'));
    else if (act === 'expcsv') download('abroad-log-' + dateStamp() + '.csv', exportCsv(), 'text/csv');
    else if (act === 'impjson') { var ta = S.root.getElementById('impText'); importJson(ta ? ta.value : ''); }
    else if (act === 'wipe') { if (confirm(T('wipeConfirm'))) { Object.keys(S.meta.months).forEach(function (m) { store.del(K.bucket + m); }); S.bk = {}; S.dirty = {}; S.meta = emptyMeta(); S.loaded = true; bump(); store.del(K.trips); tripEv = null; tripSeen = null; tripDirty = false; S.tripRev = (S.tripRev || 0) + 1; store.set(K.meta, S.meta); setStatus(T('wiped'), 'warn'); render(); } }
    else if (act === 'copystatus') { var tv = S.travel || {}; copyText(JSON.stringify({ now: nowTs(), kind: travelKind(S.travel), loc: tv.loc || null, locSource: tv.src || null, dest: tv.dest || null, domAbroad: domAbroad(), sawFlyThisPage: !!S.sawFly, eta: etaOf(S.travel), status: tv.rawStatus || null, travel: tv.rawTravel || null }, null, 1), T('statusCopied')); }
    else if (act === 'copysample') { var s = loadedRows().slice(0, 3).map(function (r) { return { t: r.t, kind: r.k, parsed: r.it, total: r.tt, data: r.d }; }); copyText(JSON.stringify(s, null, 1), s.length ? T('sampleCopied') : T('sampleNone')); }
  }
  function onChange(e) {
    var t = e.target;
    if (t.id === 'itemSel') { S.item = t.value; S.limit = ROWS_STEP; render(); }
    else if (t.id === 'fromD' || t.id === 'toD') { if (t.id === 'fromD') S.from = t.value; else S.to = t.value; S.limit = ROWS_STEP; renderSoon(); }
    else if (t.id === 'autoChk') { S.cfg.auto = !!t.checked; saveCfg(); }
    else if (t.id === 'bridgeChk') bridgeSetEnabled(!!t.checked);
    else if (t.id === 'bridgeHospChk') { S.cfg.bridgeHosp = !!t.checked; saveCfg(); }
    else if (t.id === 'bridgeNewTxChk') { S.cfg.bridgeNewTx = !!t.checked; saveCfg(); }
    else if (t.id === 'bridgeUrl') bridgeSaveUrl(t.value);
    else if (t.id === 'fileIn' && t.files && t.files[0]) { var rd = new FileReader(); rd.onload = function () { importJson(String(rd.result)); }; rd.onerror = function () { setStatus(T('fileFail'), 'bad'); }; rd.readAsText(t.files[0]); }
  }
  
  function reparse() { var n = 0, list = []; allRows().forEach(function (r) { if (!hasRaw(r)) return; var p = parseEntry(r.id, { id: r.id, timestamp: r.t, data: r.d, log: r.k === 's' ? LOG_SELL : LOG_BUY }); if (p) { list.push(p); n++; } }); mergeRows(list); flush(); render(); setStatus(T('reparsed', { n: n }), 'ok'); }
  function dateStamp() { return isoUtc(nowTs()).slice(0, 10); }
  function exportJson() { return JSON.stringify({ app: 'torn-abroad-log', v: 1, exportedAt: isoUtc(nowTs()), rows: allRows() }); }
  function exportCsv() {
    var lines = ['log_id,time_utc,item_id,item_name,qty,cost_each,cost_total,country,area_id,area_name,type'];
    function q(s) { s = String(s == null ? '' : s); return /[",\n]/.test(s) ? '"' + s.replace(/"/g, '""') + '"' : s; }
    allRows().forEach(function (r) { var items = r.it.length ? r.it : [{ i: null, q: null, e: null, t: null }]; items.forEach(function (x) { var t = x.t != null ? x.t : (items.length === 1 ? r.tt : null); lines.push([q(r.id), isoUtc(r.t), x.i == null ? '' : x.i, q(x.i == null ? '' : itemName(x.i)), x.q == null ? '' : x.q, x.e == null ? '' : Math.round(x.e * 100) / 100, t == null ? '' : t, q(r.c || ''), r.a == null ? '' : r.a, q(areaName(r.a) || ''), r.k === 's' ? 'sell' : 'buy'].join(',')); }); });
    return lines.join('\n');
  }
  function download(name, text, type) { var b = new Blob([text], { type: type + ';charset=utf-8' }), u = URL.createObjectURL(b), a = document.createElement('a'); a.href = u; a.download = name; document.body.appendChild(a); a.click(); setTimeout(function () { a.remove(); URL.revokeObjectURL(u); }, 1500); setStatus(T('downloading', { n: name }), 'ok'); }
  function copyText(text, okMsg) {
    function fallback() { var ta = document.createElement('textarea'); ta.value = text; ta.style.cssText = 'position:fixed;top:0;left:0;opacity:0'; document.body.appendChild(ta); ta.select(); var ok = false; try { ok = document.execCommand('copy'); } catch (e) {} ta.remove(); setStatus(ok ? okMsg : T('copyFail'), ok ? 'ok' : 'bad'); }
    if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(text).then(function () { setStatus(okMsg, 'ok'); }, fallback); else fallback();
  }
  function cleanRow(r) {
    if (!r || typeof r !== 'object') return null; var t = toNum(r.t), id = r.id == null ? null : String(r.id); if (!t || !id || !Array.isArray(r.it)) return null;
    var d = r.d && typeof r.d === 'object' ? r.d : {}, area = toNum(r.a); if (area == null) area = toNum(first(d, K_AREA));
    var out = { id: id, t: t, it: [], tt: toNum(r.tt), c: typeof r.c === 'string' ? r.c.slice(0, 40) : null, a: area, d: d, k: r.k === 's' ? 's' : 'b' };
    r.it.forEach(function (x) { if (x && typeof x === 'object') out.it.push({ i: toNum(x.i), q: toNum(x.q), e: toNum(x.e), t: toNum(x.t) }); });
    return out;
  }
  function importJson(text) {
    var obj; try { obj = JSON.parse(String(text).trim()); } catch (e) { setStatus(T('jsonBad'), 'bad'); return; }
    var rows = obj && Array.isArray(obj.rows) ? obj.rows : (Array.isArray(obj) ? obj : null); if (!rows) { setStatus(T('formatBad'), 'bad'); return; }
    var skipped = 0, clean = []; rows.forEach(function (r) { var c = cleanRow(r); if (c) clean.push(c); else skipped++; });
    var fresh = clean.filter(function (c) { return !bucket(monthOf(c.t))[c.id]; }), added = mergeRows(fresh);
    flush(); S.importText = ''; render(); setStatus(T('imported', { a: added, s: skipped ? T('importSkipped', { n: skipped }) : '' }), 'ok'); refreshItems().then(render, function () {});
  }
  
  function idle(fn, ms) { if (typeof requestIdleCallback === 'function') requestIdleCallback(fn, { timeout: ms }); else setTimeout(fn, Math.min(ms, 1500)); }
  function init() {
    mount();
    if (typeof GM_registerMenuCommand === 'function') {
      GM_registerMenuCommand(T('menuOpen'), function () { if (!isOpen()) openPanel(); });
      GM_registerMenuCommand(T('menuTravel'), function () { location.assign(TRAVEL_URL); });
    }
    bridgeSync(); setTimeout(function () { bridgePushState(false); }, 300);
    idle(function () { if (getKey() && !isHalted()) refreshTravel(25); }, 1500);
    if (S.cfg.auto && getKey() && !isHalted() && nowTs() - S.meta.lastSync > STALE_AUTO) idle(function () { runSync({ silent: true }); }, 4000);
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init); else init();
})();
