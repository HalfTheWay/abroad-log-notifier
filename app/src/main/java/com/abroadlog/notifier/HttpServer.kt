package com.abroadlog.notifier

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

class HttpServer(private val ctx: android.content.Context, private val port: Int = 8765) {
    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()

    fun start() {
        if (running) return
        running = true
        Thread {
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 50)
                }
                serverSocket = ss
                while (running) {
                    val client = ss.accept()
                    pool.execute { handle(client) }
                }
            } catch (_: Exception) {
                running = false
            }
        }.start()
    }

    fun stop() {
        running = false
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
    }

    private fun handle(socket: Socket) {
        socket.use { sock ->


Aplikasi Notifikasi Torn Tampermonkey
142,073 tokens

Model 12:48 PM

Thought
Berikut adalah rancangan dan kode lengkap aplikasi Torn Push Notifier & Bridge, yang terdiri dari:
Aplikasi Backend & Dashboard (Node.js + Express + Web Push):
Memanggil data baru dari Torn API (bars, newevents, newmessages, notifications, travel, cooldowns) baik secara berkala maupun atas perintah langsung (on-demand) dari TamperMonkey.
Mengirim Push Notification langsung ke browser/OS Anda (via Service Worker & VAPID Web Push API), bahkan saat tab Torn ditutup atau diminimize.
Menyediakan endpoint API agar script TamperMonkey bisa terhubung, memicu pengambilan data baru, membaca data terbaru, maupun mengirim pemicu notifikasi dari halaman game.
Script TamperMonkey (torn-bridge.user.js):
Berjalan di https://www.torn.com/* menggunakan GM_xmlhttpRequest (sehingga aman dari blokir CORS saat menghubungi aplikasi lokal http://localhost:3000).
Menampilkan widget HUD mini di dalam game TORN untuk melihat status koneksi, menarik data baru, dan memicu push-notifikasi.
1. Struktur Folder Proyek
Buat folder baru bernama torn-push-app dengan struktur seperti berikut:
Text
2. Kode Aplikasi Backend & Web Push
A. package.json
JSON
Catatan: Pastikan Anda menggunakan Node.js versi 18 ke atas (karena server.js memakai fetch bawaan Node.js).
B. server.js
JavaScript
3. Kode Frontend Dashboard & Service Worker
A. public/sw.js
JavaScript
self.addEventListener('push', (event) => {
  let payload = {
    title: 'TORN Notifikasi',
    body: 'Ada pembaruan data baru.',
    url: 'https://www.torn.com',
    tag: 'torn-push'
  };

  if (event.data) {
    try {
      payload = { ...payload, ...event.data.json() };
    } catch (e) {
      payload.body = event.data.text();
    }
  }

  event.waitUntil(
    self.registration.showNotification(payload.title, {
      body: payload.body,
      tag: payload.tag,
      renotify: true,
      data: { url: payload.url }
    })
  );
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const targetUrl = event.notification.data?.url || 'https://www.torn.com';

  event.waitUntil(
    clients.matchAll({ type: 'window', includeUncontrolled: true }).then((clientList) => {
      for (const client of clientList) {
        if (client.url.includes('torn.com') && 'focus' in client) {
          return client.focus();
        }
      }
      if (clients.openWindow) {
        return clients.openWindow(targetUrl);
      }
    })
  );
});
B. public/index.html
Html
<!DOCTYPE html>
<html lang="id">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>TORN Push Notifier Dashboard</title>
  <style>
    body { font-family: system-ui, -apple-system, sans-serif; background: #141414; color: #eaeaea; margin: 0; padding: 24px; }
    .container { max-width: 780px; margin: 0 auto; }
    .card { background: #1f1f1f; border: 1px solid #333; border-radius: 10px; padding: 18px; margin-bottom: 16px; }
    h1 { margin-top: 0; font-size: 22px; color: #7cc576; }
    h2 { margin-top: 0; font-size: 16px; color: #ccc; }
    label { display: block; font-size: 13px; color: #aaa; margin-bottom: 6px; }
    input { width: 100%; box-sizing: border-box; padding: 10px; border-radius: 6px; border: 1px solid #444; background: #121212; color: #fff; margin-bottom: 12px; }
    button { background: #4a8f43; color: #fff; border: none; padding: 10px 14px; border-radius: 6px; cursor: pointer; font-weight: 600; margin-right: 8px; margin-bottom: 8px; }
    button:hover { background: #5aa852; }
    button.secondary { background: #3a3a3a; }
    button.secondary:hover { background: #4a4a4a; }
    .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 10px; }
    .stat { background: #151515; padding: 12px; border-radius: 8px; border: 1px solid #2b2b2b; }
    .stat small { color: #888; display: block; }
    .stat strong { font-size: 18px; }
    .badge { display: inline-block; padding: 3px 8px; border-radius: 99px; font-size: 12px; background: #2c2c2c; }
    .ok { color: #7cc576; }
    .err { color: #ff6b6b; }
    pre { background: #111; padding: 12px; border-radius: 8px; overflow-x: auto; font-size: 12px; max-height: 280px; }
  </style>
</head>
<body>
  <div class="container">
    <h1>TORN Push Notifier & TamperMonkey Bridge</h1>

    <div class="card">
      <h2>1. Pengaturan Torn API Key</h2>
      <label>Torn API Key (Disarankan akses <strong>Limited Access</strong> agar bisa membaca newevents & newmessages)</label>
      <input type="password" id="apiKeyInput" placeholder="Masukkan 16-karakter Torn API Key..." />
      <label>Interval Cek Otomatis (detik, minimal 30)</label>
      <input type="number" id="intervalInput" value="45" min="30" />
      <button id="saveConfigBtn">Simpan Konfigurasi</button>
      <span id="configStatus" class="badge"></span>
    </div>

    <div class="card">
      <h2>2. Push Notification (Browser / Perangkat)</h2>
      <p style="font-size: 13px; color: #aaa;">Aktifkan izin notifikasi agar aplikasi bisa mengirim peringatan saat ada event, pesan, energy penuh, atau sinyal dari TamperMonkey.</p>
      <button id="enablePushBtn">Aktifkan Push Notifikasi</button>
      <button id="testPushBtn" class="secondary">Kirim Test Notifikasi</button>
      <span id="pushStatus" class="badge">Belum aktif</span>
    </div>

    <div class="card">
      <h2>3. Data Terbaru & Koneksi TamperMonkey</h2>
      <div style="margin-bottom: 12px;">
        <button id="fetchNowBtn">Ambil Data Baru Sekarang</button>
        <span id="tmStatus" class="badge">TamperMonkey: Menunggu koneksi...</span>
      </div>
      <div class="grid" id="barsGrid">
        <div class="stat"><small>Energy</small><strong id="valEnergy">-</strong></div>
        <div class="stat"><small>Nerve</small><strong id="valNerve">-</strong></div>
        <div class="stat"><small>Unread Events</small><strong id="valEvents">-</strong></div>
        <div class="stat"><small>Unread Messages</small><strong id="valMessages">-</strong></div>
      </div>
      <p style="font-size: 12px; color: #888; margin-top: 12px;">Log JSON Terbaru:</p>
      <pre id="jsonOutput">Belum ada data.</pre>
    </div>
  </div>

  <script src="/app.js"></script>
</body>
</html>
C. public/app.js
JavaScript
const apiKeyInput = document.getElementById('apiKeyInput');
const intervalInput = document.getElementById('intervalInput');
const configStatus = document.getElementById('configStatus');
const pushStatus = document.getElementById('pushStatus');
const tmStatus = document.getElementById('tmStatus');
const jsonOutput = document.getElementById('jsonOutput');

function urlBase64ToUint8Array(base64String) {
  const padding = '='.repeat((4 - (base64String.length % 4)) % 4);
  const base64 = (base64String + padding).replace(/-/g, '+').replace(/_/g, '/');
  const rawData = window.atob(base64);
  const outputArray = new Uint8Array(rawData.length);
  for (let i = 0; i < rawData.length; ++i) {
    outputArray[i] = rawData.charCodeAt(i);
  }
  return outputArray;
}

async function initPushState() {
  if (!('serviceWorker' in navigator) || !('PushManager' in window)) {
    pushStatus.textContent = 'Browser tidak mendukung Web Push';
    pushStatus.className = 'badge err';
    return;
  }

  const reg = await navigator.serviceWorker.register('/sw.js');
  const existingSub = await reg.pushManager.getSubscription();
  if (existingSub && Notification.permission === 'granted') {
    pushStatus.textContent = 'Push Aktif';
    pushStatus.className = 'badge ok';
  }
}

document.getElementById('enablePushBtn').addEventListener('click', async () => {
  try {
    const permission = await Notification.requestPermission();
    if (permission !== 'granted') {
      pushStatus.textContent = 'Izin ditolak';
      pushStatus.className = 'badge err';
      return;
    }

    const reg = await navigator.serviceWorker.ready;
    const keyRes = await fetch('/api/push/vapid-public-key');
    const { publicKey } = await keyRes.json();

    const subscription = await reg.pushManager.subscribe({
      userVisibleOnly: true,
      applicationServerKey: urlBase64ToUint8Array(publicKey)
    });

    await fetch('/api/push/subscribe', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(subscription)
    });

    pushStatus.textContent = 'Push Aktif & Terdaftar!';
    pushStatus.className = 'badge ok';
  } catch (err) {
    pushStatus.textContent = 'Error: ' + err.message;
    pushStatus.className = 'badge err';
  }
});

document.getElementById('testPushBtn').addEventListener('click', async () => {
  const res = await fetch('/api/push/test', { method: 'POST' });
  const data = await res.json();
  alert(`Notifikasi test dikirim ke ${data.sent} perangkat.`);
});

document.getElementById('saveConfigBtn').addEventListener('click', async () => {
  const tornApiKey = apiKeyInput.value.trim();
  const pollIntervalSec = Number(intervalInput.value);

  const res = await fetch('/api/torn/config', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ tornApiKey, pollIntervalSec })
  });
  const result = await res.json();
  configStatus.textContent = result.hasApiKey ? 'Tersimpan!' : 'API Key kosong';
  configStatus.className = result.hasApiKey ? 'badge ok' : 'badge err';
  if (result.hasApiKey) fetchNow();
});

async function fetchNow() {
  const res = await fetch('/api/torn/fetch', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ source: 'dashboard' })
  });
  const result = await res.json();
  renderLatest(result.data || null, result.error);
}

document.getElementById('fetchNowBtn').addEventListener('click', fetchNow);

function renderLatest(data, error) {
  if (error) {
    jsonOutput.textContent = 'Error: ' + error;
    return;
  }
  if (!data) return;

  document.getElementById('valEnergy').textContent = data.energy
    ? `${data.energy.current} / ${data.energy.maximum}` : '-';
  document.getElementById('valNerve').textContent = data.nerve
    ? `${data.nerve.current} / ${data.nerve.maximum}` : '-';
  document.getElementById('valEvents').textContent = data.notifications
    ? data.notifications.events : '-';
  document.getElementById('valMessages').textContent = data.notifications
    ? data.notifications.messages : '-';

  jsonOutput.textContent = JSON.stringify(data, null, 2);
}

async function refreshDashboard() {
  const [statusRes, latestRes] = await Promise.all([
    fetch('/api/status'),
    fetch('/api/torn/latest')
  ]);
  const status = await statusRes.json();
  const latest = await latestRes.json();

  intervalInput.value = status.pollIntervalSec || 45;
  configStatus.textContent = status.hasApiKey ? 'API Key Aktif' : 'API Key Belum Diatur';
  configStatus.className = status.hasApiKey ? 'badge ok' : 'badge err';

  if (status.lastTampermonkeyPing && Date.now() - status.lastTampermonkeyPing < 120000) {
    tmStatus.textContent = 'TamperMonkey: Terhubung';
    tmStatus.className = 'badge ok';
  } else {
    tmStatus.textContent = 'TamperMonkey: Belum terdeteksi baru-baru ini';
    tmStatus.className = 'badge';
  }

  renderLatest(latest.data, latest.lastError);
}

initPushState();
refreshDashboard();
setInterval(refreshDashboard, 10000);
4. Script TamperMonkey (tampermonkey/torn-bridge.user.js)
Salin script berikut ke ekstensi TamperMonkey Anda (Create a new script):
JavaScript
// ==UserScript==
// @name         Torn Push Notifier Bridge
// @namespace    http://tampermonkey.net/
// @version      1.0.0
// @description  Menghubungkan Game TORN dengan aplikasi Node.js untuk mengambil data baru & push-notifikasi
// @author       TornBridge
// @match        https://www.torn.com/*
// @grant        GM_xmlhttpRequest
// @grant        GM_addStyle
// @connect      localhost
// @connect      127.0.0.1
// ==/UserScript==

(function () {
  'use strict';

  const APP_BASE_URL = 'http://localhost:3000';

  // Tambahkan CSS untuk HUD mengambang di game TORN
  GM_addStyle(`
    #torn-bridge-hud {
      position: fixed;
      bottom: 16px;
      right: 16px;
      z-index: 999999;
      background: rgba(20, 20, 20, 0.94);
      color: #eee;
      border: 1px solid #3c3c3c;
      border-radius: 8px;
      padding: 10px 12px;
      font-family: Arial, sans-serif;
      font-size: 12px;
      width: 230px;
      box-shadow: 0 4px 14px rgba(0,0,0,0.5);
    }
    #torn-bridge-hud .header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      font-weight: bold;
      margin-bottom: 6px;
      border-bottom: 1px solid #333;
      padding-bottom: 4px;
    }
    #torn-bridge-hud .dot {
      width: 8px;
      height: 8px;
      border-radius: 50%;
      display: inline-block;
      background: #888;
    }
    #torn-bridge-hud .dot.online { background: #5cb85c; }
    #torn-bridge-hud .dot.offline { background: #d9534f; }
    #torn-bridge-hud .info {
      margin-bottom: 8px;
      line-height: 1.4;
      color: #ccc;
    }
    #torn-bridge-hud .btn-row {
      display: flex;
      gap: 6px;
    }
    #torn-bridge-hud button {
      flex: 1;
      background: #4a8f43;
      color: #fff;
      border: none;
      border-radius: 4px;
      padding: 5px 6px;
      cursor: pointer;
      font-size: 11px;
      font-weight: bold;
    }
    #torn-bridge-hud button.sec { background: #3b6998; }
    #torn-bridge-hud button:hover { opacity: 0.9; }
  `);

  // Buat elemen HUD
  const hud = document.createElement('div');
  hud.id = 'torn-bridge-hud';
  hud.innerHTML = `
    <div class="header">
      <span>TORN App Bridge</span>
      <span id="tb-dot" class="dot" title="Status Koneksi Aplikasi"></span>
    </div>
    <div class="info" id="tb-info">Menghubungkan ke aplikasi...</div>
    <div class="btn-row">
      <button id="tb-fetch-btn">Ambil Data</button>
      <button id="tb-push-btn" class="sec">Push Test</button>
    </div>
  `;
  document.body.appendChild(hud);

  const dotEl = document.getElementById('tb-dot');
  const infoEl = document.getElementById('tb-info');

  // Wrapper request ke aplikasi lokal (bypass CORS menggunakan GM_xmlhttpRequest)
  function requestApp(method, endpoint, bodyObj = null) {
    return new Promise((resolve, reject) => {
      GM_xmlhttpRequest({
        method,
        url: `${APP_BASE_URL}${endpoint}`,
        headers: { 'Content-Type': 'application/json' },
        data: bodyObj ? JSON.stringify(bodyObj) : null,
        timeout: 8000,
        onload: (res) => {
          try {
            resolve(JSON.parse(res.responseText));
          } catch (e) {
            reject(new Error('Respon bukan JSON valid'));
          }
        },
        onerror: () => reject(new Error('Aplikasi offline / tidak terjangkau')),
        ontimeout: () => reject(new Error('Koneksi timeout'))
      });
    });
  }

  function renderHud(res) {
    dotEl.className = 'dot online';
    if (!res || !res.data) {
      infoEl.textContent = res?.error || 'Terhubung. Belum ada data Torn.';
      return;
    }

    const d = res.data;
    const e = d.energy ? `${d.energy.current}/${d.energy.maximum}` : '-';
    const n = d.nerve ? `${d.nerve.current}/${d.nerve.maximum}` : '-';
    const evt = d.notifications?.events ?? 0;
    const msg = d.notifications?.messages ?? 0;

    infoEl.innerHTML = `
      Energy: <b>${e}</b> | Nerve: <b>${n}</b><br>
      New Events: <b>${evt}</b> | Msg: <b>${msg}</b>
    `;
  }

  // Ambil data terbaru yang sudah tersimpan di aplikasi
  async function syncFromApp() {
    try {
      const res = await requestApp('GET', '/api/torn/latest?from=tampermonkey');
      renderHud(res);
    } catch (err) {
      dotEl.className = 'dot offline';
      infoEl.textContent = 'App Offline (Jalankan node server.js)';
    }
  }

  // Tombol: Perintahkan aplikasi memanggil data baru dari Torn API
  document.getElementById('tb-fetch-btn').addEventListener('click', async () => {
    infoEl.textContent = 'Memanggil data baru...';
    try {
      const res = await requestApp('POST', '/api/torn/fetch', { source: 'tampermonkey' });
      renderHud(res);
    } catch (err) {
      dotEl.className = 'dot offline';
      infoEl.textContent = err.message;
    }
  });

  // Tombol: Kirim pemicu push notification langsung dari halaman Torn ke Aplikasi
  document.getElementById('tb-push-btn').addEventListener('click', async () => {
    try {
      await requestApp('POST', '/api/torn/notify-from-script', {
        title: 'Sinyal dari Halaman TORN',
        body: `Dipicu dari halaman: ${document.title}`,
        url: window.location.href,
        triggerFetch: true
      });
      infoEl.textContent = 'Push notifikasi terkirim!';
      setTimeout(syncFromApp, 2000);
    } catch (err) {
      dotEl.className = 'dot offline';
      infoEl.textContent = err.message;
    }
  });

  // Sinkronisasi awal & berkala setiap 20 detik (hanya membaca cache dari aplikasi lokal)
  syncFromApp();
  setInterval(syncFromApp, 20000);
})();
5. Cara Instalasi & Menjalankan
Install dependensi aplikasi:
Buka terminal di dalam folder torn-push-app, lalu jalankan:
Bash
npm install
npm start
Server akan berjalan di http://localhost:3000.
Konfigurasi Dashboard & Push Notification:
Buka browser (Chrome / Edge / Firefox) dan kunjungi http://localhost:3000 (gunakan localhost, bukan IP 127.0.0.1 agar izin Service Worker & Push Notification berjalan normal).
Masukkan Torn API Key Anda (buat di Torn: Settings -> API Keys, pilih minimal Limited Access agar fitur newevents dan newmessages bekerja) lalu klik Simpan Konfigurasi[1][2][3].
Klik Aktifkan Push Notifikasi, lalu klik Allow/Izinkan pada pop-up browser.
Coba klik Kirim Test Notifikasi untuk memastikan notifikasi muncul di sistem Anda.
(Catatan pengguna Brave Browser: pastikan opsi "Use Google services for push messaging" aktif di brave://settings/privacy jika push notification gagal mendaftar).
Pasang Script TamperMonkey:
Buka ekstensi TamperMonkey -> Create a new script...
Hapus isi default, tempel seluruh isi tampermonkey/torn-bridge.user.js, lalu tekan Ctrl + S untuk menyimpan.
Buka https://www.torn.com. Di pojok kanan bawah akan muncul panel TORN App Bridge dengan titik indikator hijau yang menandakan script sudah terhubung dengan aplikasi.
6. Catatan Kepatuhan Aturan TORN (ToS)
Read-Only & Aman: Aplikasi ini hanya menggunakan API resmi TORN yang bersifat read-only dan tidak melakukan tindakan otomatis di dalam game (auto-click, auto-buy, atau auto-attack) sehingga aman dari aturan anti-botting TORN[4][5].
Batas Rate-Limit API: TORN membatasi maksimal 100 request/menit per pengguna di semua API key Anda dengan cache API selama 30 detik[6][7]. Aplikasi di atas sudah diberi pengaman interval minimal 30 detik dan cooldown 15 detik pada tombol manual agar aman dari limit tersebut.
torn.com
torn.com
mixedanalytics.com
torn.com
reddit.com
tornplayground.eu
torn.com
Model 12:52 PM

Thought
Saya sudah memeriksa script torn-abroad-log.user.js (v2.1.0) yang Anda kirim.
Kabar baiknya: script tersebut sudah memiliki protokol bridge bawaan di bagian Setelan → Aplikasi Android, yaitu mengirim jadwal ke http://127.0.0.1:8765 menggunakan header X-Abroad-Token ke 3 endpoint:
GET /v1/ping (cek koneksi & status izin notifikasi)
POST /v1/schedule (mengirim eta, dest, lead, lang, demo untuk menjadwalkan notifikasi pra-mendarat dan saat mendarat)
POST /v1/cancel (membatalkan jadwal jika penerbangan berubah/batal)
Jadi, Anda tidak perlu mengubah script TamperMonkey tersebut sama sekali. Kita bisa langsung membuat aplikasi backend + web dashboard + Web Push yang menjalankan protokol /v1/* di port 8765, sekaligus memiliki fitur memanggil data baru langsung dari Torn API v2 (pakai API key yang sama: basic, log, travel) agar notifikasi tetap berjalan meskipun tab Torn sedang ditutup.
Fitur Aplikasi yang Dibuat
100% Kompatibel dengan torn-abroad-log.user.js:
Berjalan di http://127.0.0.1:8765 / http://localhost:8765.
Menghasilkan Token Bridge otomatis untuk langsung ditempel ke menu Setelan → Aplikasi Android di script TamperMonkey Anda.
Menjalankan timer untuk Push Notifikasi T - 30 detik (hampir mendarat) dan Push Notifikasi saat mendarat (termasuk mode Test notifikasi di HP selama 5 detik / 35 detik).
Memanggil Data Baru dari Torn API v2:
Bisa mengambil data terbaru (/v2/user/basic, /v2/user/travel, dan /v2/user/log?log=4201,4211) baik secara manual maupun otomatis di latar belakang, serta mengirim push notifikasi jika ada penerbangan atau transaksi baru.
Push Notifikasi Multi-Perangkat:
Menggunakan Web Push API + Service Worker (berjalan di Chrome/Edge/Firefox di PC maupun Android).
Bonus Termux Android: Jika aplikasi Node.js ini dijalankan di HP Android lewat Termux + paket termux-api, aplikasi otomatis bisa memicu notifikasi native Android (termux-notification) selain Web Push.
1. Struktur Folder Proyek
Buat folder bernama abroad-log-notifier dengan struktur berikut:
Text
abroad-log-notifier/
├── package.json
├── server.js
└── public/
    ├── index.html
    ├── app.js
    └── sw.js
2. Kode Backend (package.json & server.js)
A. package.json
JSON
{
  "name": "abroad-log-notifier",
  "version": "1.0.0",
  "description": "Aplikasi Bridge & Push Notifikasi untuk Torn Abroad Purchase Log (TamperMonkey)",
  "main": "server.js",
  "scripts": {
    "start": "node server.js"
  },
  "dependencies": {
    "cors": "^2.8.5",
    "express": "^4.21.1",
    "web-push": "^3.6.7"
  }
}
Catatan: Membutuhkan Node.js v18+.
B. server.js
JavaScript
const express = require('express');
const cors = require('cors');
const webpush = require('web-push');
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');
const { execFile } = require('child_process');

const app = express();
const PORT = 8765; // Sesuai BRIDGE_DEFAULT di torn-abroad-log.user.js
const API_V2 = 'https://api.torn.com/v2';

app.use(cors());
app.use(express.json());
app.use(express.static(path.join(__dirname, 'public')));

const DATA_DIR = path.join(__dirname, 'data');
const CONFIG_FILE = path.join(DATA_DIR, 'config.json');
if (!fs.existsSync(DATA_DIR)) fs.mkdirSync(DATA_DIR, { recursive: true });

function generateToken() {
  const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  let raw = '';
  const bytes = crypto.randomBytes(20);
  for (let i = 0; i < 20; i++) raw += chars[bytes[i] % chars.length];
  return raw;
}

function formatToken(raw) {
  return raw.match(/.{1,5}/g).join('-');
}

function normalizeToken(t) {
  return String(t || '').replace(/[\s-]/g, '').toUpperCase();
}

function loadConfig() {
  if (fs.existsSync(CONFIG_FILE)) {
    const parsed = JSON.parse(fs.readFileSync(CONFIG_FILE, 'utf-8'));
    if (!parsed.bridgeToken) parsed.bridgeToken = generateToken();
    if (!parsed.vapidKeys) parsed.vapidKeys = webpush.generateVAPIDKeys();
    if (!Array.isArray(parsed.subscriptions)) parsed.subscriptions = [];
    if (!parsed.pollIntervalSec) parsed.pollIntervalSec = 45;
    return parsed;
  }
  const initial = {
    bridgeToken: generateToken(),
    vapidKeys: webpush.generateVAPIDKeys(),
    tornApiKey: '',
    pollIntervalSec: 45,
    autoPoll: false,
    subscriptions: []
  };
  fs.writeFileSync(CONFIG_FILE, JSON.stringify(initial, null, 2));
  return initial;
}

function saveConfig() {
  fs.writeFileSync(CONFIG_FILE, JSON.stringify(config, null, 2));
}

const config = loadConfig();

webpush.setVapidDetails(
  'mailto:abroad-notifier@localhost.local',
  config.vapidKeys.publicKey,
  config.vapidKeys.privateKey
);

// Deteksi opsional apakah berjalan di Android Termux dengan termux-notification
let hasTermuxNotif = false;
if (process.env.PREFIX && process.env.PREFIX.includes('com.termux')) {
  execFile('which', ['termux-notification'], (err) => {
    hasTermuxNotif = !err;
    if (hasTermuxNotif) console.log('[Termux] termux-notification terdeteksi dan aktif.');
  });
}

function nowTs() {
  return Math.floor(Date.now() / 1000);
}

// State jadwal penerbangan & data terbaru
const state = {
  schedule: null, // { eta, dest, lead, lang, demo, scheduledAt, source }
  timers: { lead: null, land: null },
  lastBridgePing: null,
  lastFetchTime: 0,
  lastTornData: null,
  lastTornError: null,
  seenLogIds: new Set(),
  isFirstApiRun: true
};

// ==================== PENGIRIM PUSH NOTIFIKASI ====================

async function sendNotification(payload) {
  const title = payload.title || 'Abroad Log';
  const body = payload.body || '';
  const url = payload.url || 'https://www.torn.com/page.php?sid=travel';
  const tag = payload.tag || `abl-${Date.now()}`;

  // 1. Kirim ke Termux Android (jika tersedia)
  if (hasTermuxNotif) {
    execFile('termux-notification', [
      '--id', tag,
      '--title', title,
      '--content', body,
      '--priority', 'high',
      '--sound'
    ], () => {});
  }

  // 2. Kirim via Web Push ke semua browser/HP yang subscribe
  if (config.subscriptions.length === 0) {
    return { sent: 0, termux: hasTermuxNotif };
  }

  const dataStr = JSON.stringify({ title, body, url, tag });
  let sent = 0;
  const validSubs = [];

  for (const sub of config.subscriptions) {
    try {
      await webpush.sendNotification(sub, dataStr);
      validSubs.push(sub);
      sent++;
    } catch (err) {
      if (err.statusCode === 404 || err.statusCode === 410) {
        console.log('[Push] Menghapus subscription kadaluarsa.');
      } else {
        console.error('[Push] Error:', err.message);
        validSubs.push(sub);
      }
    }
  }

  if (validSubs.length !== config.subscriptions.length) {
    config.subscriptions = validSubs;
    saveConfig();
  }

  return { sent, termux: hasTermuxNotif };
}

// ==================== PENJADWALAN PENERBANGAN ====================

function clearScheduleTimers() {
  if (state.timers.lead) {
    clearTimeout(state.timers.lead);
    state.timers.lead = null;
  }
  if (state.timers.land) {
    clearTimeout(state.timers.land);
    state.timers.land = null;
  }
}

function buildNotifText(kind, sched) {
  const isEn = sched.lang === 'en';
  const dest = sched.dest || (isEn ? 'Torn City' : 'Torn City');
  const lead = sched.lead || 30;

  if (kind === 'lead') {
    if (sched.demo) {
      return {
        title: isEn ? 'Abroad Log test' : 'Tes Abroad Log',
        body: isEn
          ? `Landing in ${dest} in about ${lead} seconds (test).`
          : `Mendarat di ${dest} sekitar ${lead} detik lagi (tes).`
      };
    }
    return {
      title: isEn ? 'Almost landed ✈' : 'Hampir mendarat ✈',
      body: sched.dest
        ? (isEn ? `Landing in ${dest} in about ${lead} seconds.` : `Mendarat di ${dest} sekitar ${lead} detik lagi.`)
        : (isEn ? `Landing in about ${lead} seconds.` : `Mendarat sekitar ${lead} detik lagi.`)
    };
  }

  return {
    title: isEn ? 'Landed ✈' : 'Sudah mendarat ✈',
    body: sched.dest
      ? (isEn ? `Your plane has landed in ${dest}.` : `Pesawatmu sudah mendarat di ${dest}.`)
      : (isEn ? 'Your plane has landed.' : 'Pesawatmu sudah mendarat.')
  };
}

function setFlightSchedule({ eta, dest, lead = 30, lang = 'id', demo = false, source = 'tampermonkey' }) {
  const now = nowTs();
  if (!Number.isFinite(eta) || eta <= now) {
    return { ok: false, error: 'eta_in_past' };
  }

  // Jika jadwal sama persis (selisih <= 3 detik), jangan reset timer yang sudah jalan
  if (
    !demo &&
    state.schedule &&
    !state.schedule.demo &&
    Math.abs(state.schedule.eta - eta) <= 3 &&
    state.schedule.dest === (dest || '')
  ) {
    return { ok: true, exact: true, deduplicated: true };
  }

  clearScheduleTimers();

  const sched = {
    eta,
    dest: String(dest || '').trim(),
    lead: Number(lead) > 0 ? Number(lead) : 30,
    lang: lang === 'en' ? 'en' : 'id',
    demo: Boolean(demo),
    scheduledAt: now,
    source
  };
  state.schedule = sched;

  const msUntilLand = Math.max(100, (eta - now) * 1000);
  const msUntilLead = ((eta - sched.lead) - now) * 1000;

  if (msUntilLead > 0) {
    state.timers.lead = setTimeout(() => {
      const msg = buildNotifText('lead', sched);
      sendNotification({
        title: msg.title,
        body: msg.body,
        url: 'https://www.torn.com/page.php?sid=travel',
        tag: `abl-lead-${sched.eta}`
      });
    }, msUntilLead);
  } else if (eta - now >= 3) {
    // Jika waktu sudah masuk < 30 detik sebelum mendarat, langsung kirim notif pra-mendarat
    const msg = buildNotifText('lead', { ...sched, lead: eta - now });
    sendNotification({
      title: msg.title,
      body: msg.body,
      url: 'https://www.torn.com/page.php?sid=travel',
      tag: `abl-lead-${sched.eta}`
    });
  }

  state.timers.land = setTimeout(() => {
    const msg = buildNotifText('land', sched);
    sendNotification({
      title: msg.title,
      body: msg.body,
      url: 'https://www.torn.com/page.php?sid=travel',
      tag: `abl-land-${sched.eta}`
    });
    state.schedule = null;
    clearScheduleTimers();
  }, msUntilLand);

  console.log(`[Schedule] Sumber=${source} | Tujuan="${sched.dest || '-'}" | ETA=${new Date(eta * 1000).toLocaleTimeString()} | Demo=${sched.demo}`);
  return { ok: true, exact: true };
}

// ==================== PROTOKOL BRIDGE TORN-ABROAD-LOG (/v1/*) ====================

function requireBridgeToken(req, res, next) {
  const incoming = normalizeToken(req.get('X-Abroad-Token'));
  const expected = normalizeToken(config.bridgeToken);
  if (!incoming || incoming !== expected) {
    return res.status(401).json({ ok: false, error: 'bad_token' });
  }
  next();
}

// GET /v1/ping - Dipanggil tombol "Tes koneksi" di torn-abroad-log.user.js
app.get('/v1/ping', requireBridgeToken, (req, res) => {
  state.lastBridgePing = nowTs();
  const notifReady = config.subscriptions.length > 0 || hasTermuxNotif;
  res.json({
    ok: true,
    exactAlarm: true,
    notifications: notifReady
  });
});

// POST /v1/schedule - Dipanggil otomatis saat status "Traveling" atau tombol "Tes notifikasi di HP"
app.post('/v1/schedule', requireBridgeToken, (req, res) => {
  state.lastBridgePing = nowTs();
  const { eta, dest, lead, lang, demo } = req.body || {};
  const result = setFlightSchedule({
    eta: Number(eta),
    dest,
    lead: Number(lead) || 30,
    lang: lang || 'id',
    demo: Boolean(demo),
    source: 'tampermonkey'
  });

  if (!result.ok) {
    return res.status(400).json(result);
  }
  res.json(result);
});

// POST /v1/cancel - Dipanggil jika penerbangan batal/dimatikan
app.post('/v1/cancel', requireBridgeToken, (req, res) => {
  state.lastBridgePing = nowTs();
  clearScheduleTimers();
  state.schedule = null;
  console.log('[Schedule] Jadwal dibatalkan oleh script.');
  res.json({ ok: true });
});

// ==================== PEMANGGIL DATA BARU TORN API V2 ====================

async function fetchTornNewData(manual = false) {
  if (!config.tornApiKey) {
    return { ok: false, error: 'Torn API Key belum diisi di dashboard.' };
  }

  const now = nowTs();
  if (manual && state.lastFetchTime && now - state.lastFetchTime < 15 && state.lastTornData) {
    return {
      ok: true,
      cached: true,
      lastFetchTime: state.lastFetchTime,
      data: state.lastTornData
    };
  }

  const keyParam = `key=${encodeURIComponent(config.tornApiKey)}&comment=AbroadLogApp`;

  try {
    const [basicRes, travelRes, logRes] = await Promise.all([
      fetch(`${API_V2}/user/basic?${keyParam}`).then((r) => r.json()),
      fetch(`${API_V2}/user/travel?${keyParam}`).then((r) => r.json()),
      fetch(`${API_V2}/user/log?log=4201,4211&limit=15&sort=desc&${keyParam}`).then((r) => r.json())
    ]);

    for (const r of [basicRes, travelRes, logRes]) {
      if (r && r.error) {
        const msg = `Torn API Error ${r.error.code}: ${r.error.error}`;
        state.lastTornError = msg;
        if ([1, 2, 10, 18].includes(r.error.code)) {
          config.tornApiKey = '';
          config.autoPoll = false;
          saveConfig();
        }
        return { ok: false, error: msg };
      }
    }

    const status = basicRes?.profile?.status || null;
    const travel = travelRes?.travel || null;
    const logs = Array.isArray(logRes?.log)
      ? logRes.log
      : Object.values(logRes?.log || {});

    state.lastFetchTime = now;
    state.lastTornError = null;
    state.lastTornData = { status, travel, logs };

    // 1. Jika sedang terbang, otomatis jadwalkan alarm mendarat (berguna saat tab browser tertutup)
    if (status && String(status.state).toLowerCase() === 'traveling') {
      const eta = travel?.arrival_at || (travel?.time_left > 0 ? now + travel.time_left : status.until || 0);
      if (eta > now) {
        setFlightSchedule({
          eta,
          dest: travel?.destination || '',
          lead: 30,
          lang: 'id',
          demo: false,
          source: 'torn-api-poller'
        });
      }
    }

    // 2. Deteksi transaksi luar negeri baru (4201 = Beli, 4211 = Jual)
    for (const entry of logs) {
      const id = String(entry.id || `${entry.timestamp}-${JSON.stringify(entry.data || {})}`);
      if (!state.seenLogIds.has(id)) {
        state.seenLogIds.add(id);
        if (!state.isFirstApiRun) {
          const logType = entry.details?.id;
          const isSell = logType === 4211;
          const qty = entry.data?.quantity ?? entry.data?.qty ?? '';
          const total = entry.data?.cost_total ?? entry.data?.total ?? null;
          const totalStr = total != null ? `$${Number(total).toLocaleString('en-US')}` : '';
          await sendNotification({
            title: isSell ? 'TORN: Penjualan Luar Negeri Baru' : 'TORN: Pembelian Luar Negeri Baru',
            body: `Transaksi baru tercatat ${qty ? `(${qty}x) ` : ''}${totalStr}`.trim(),
            url: 'https://www.torn.com/page.php?sid=travel',
            tag: `abl-log-${id}`
          });
        }
      }
    }
    state.isFirstApiRun = false;

    return { ok: true, cached: false, lastFetchTime: state.lastFetchTime, data: state.lastTornData };
  } catch (err) {
    state.lastTornError = err.message;
    return { ok: false, error: err.message };
  }
}

// ==================== API DASHBOARD WEB ====================

app.get('/api/push/vapid-public-key', (req, res) => {
  res.json({ publicKey: config.vapidKeys.publicKey });
});

app.post('/api/push/subscribe', (req, res) => {
  const sub = req.body;
  if (!sub || !sub.endpoint) return res.status(400).json({ error: 'Subscription tidak valid' });
  if (!config.subscriptions.some((s) => s.endpoint === sub.endpoint)) {
    config.subscriptions.push(sub);
    saveConfig();
  }
  res.status(201).json({ ok: true, count: config.subscriptions.length });
});

app.post('/api/push/test', async (req, res) => {
  const result = await sendNotification({
    title: 'Tes Push Abroad Log',
    body: 'Push notifikasi berhasil terhubung ke perangkat ini!',
    url: 'https://www.torn.com/page.php?sid=travel'
  });
  res.json({ ok: true, ...result });
});

app.post('/api/token/regenerate', (req, res) => {
  config.bridgeToken = generateToken();
  saveConfig();
  res.json({ ok: true, bridgeToken: formatToken(config.bridgeToken) });
});

app.post('/api/torn/config', (req, res) => {
  const { tornApiKey, pollIntervalSec, autoPoll } = req.body || {};
  if (typeof tornApiKey === 'string') {
    config.tornApiKey = tornApiKey.trim();
    state.isFirstApiRun = true;
  }
  if (pollIntervalSec && Number(pollIntervalSec) >= 30) {
    config.pollIntervalSec = Number(pollIntervalSec);
  }
  if (typeof autoPoll === 'boolean') {
    config.autoPoll = autoPoll;
  }
  saveConfig();
  restartPoller();
  res.json({ ok: true });
});

app.post('/api/torn/fetch', async (req, res) => {
  const result = await fetchTornNewData(true);
  res.json(result);
});

app.get('/api/dashboard', (req, res) => {
  res.json({
    bridgeUrl: `http://127.0.0.1:${PORT}`,
    bridgeToken: formatToken(config.bridgeToken),
    subscribersCount: config.subscriptions.length,
    hasTermuxNotif,
    lastBridgePing: state.lastBridgePing,
    schedule: state.schedule,
    hasApiKey: Boolean(config.tornApiKey),
    pollIntervalSec: config.pollIntervalSec,
    autoPoll: config.autoPoll,
    lastFetchTime: state.lastFetchTime,
    lastTornError: state.lastTornError,
    lastTornData: state.lastTornData
  });
});

let pollerTimer = null;
function restartPoller() {
  if (pollerTimer) clearInterval(pollerTimer);
  if (config.autoPoll && config.tornApiKey) {
    pollerTimer = setInterval(() => fetchTornNewData(false), config.pollIntervalSec * 1000);
  }
}

app.listen(PORT, () => {
  console.log('====================================================');
  console.log(`Abroad Log Notifier Bridge berjalan di:`);
  console.log(`  Dashboard Web : http://localhost:${PORT}`);
  console.log(`  Alamat Script : http://127.0.0.1:${PORT}`);
  console.log(`  Token Bridge  : ${formatToken(config.bridgeToken)}`);
  console.log('====================================================');
  restartPoller();
});
3. Kode Frontend Dashboard & Service Worker
A. public/sw.js
JavaScript
self.addEventListener('push', (event) => {
  let data = {
    title: 'Abroad Log',
    body: 'Ada pemberitahuan baru dari TORN.',
    url: 'https://www.torn.com/page.php?sid=travel',
    tag: 'abroad-log'
  };

  if (event.data) {
    try {
      data = { ...data, ...event.data.json() };
    } catch (e) {
      data.body = event.data.text();
    }
  }

  event.waitUntil(
    self.registration.showNotification(data.title, {
      body: data.body,
      tag: data.tag,
      renotify: true,
      requireInteraction: true,
      data: { url: data.url }
    })
  );
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const targetUrl = event.notification.data?.url || 'https://www.torn.com/page.php?sid=travel';

  event.waitUntil(
    clients.matchAll({ type: 'window', includeUncontrolled: true }).then((list) => {
      for (const client of list) {
        if (client.url.includes('torn.com') && 'focus' in client) return client.focus();
      }
      if (clients.openWindow) return clients.openWindow(targetUrl);
    })
  );
});
B. public/index.html
Html
<!DOCTYPE html>
<html lang="id">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Abroad Log Notifier & Bridge</title>
  <style>
    body { font-family: system-ui, -apple-system, sans-serif; background: #12161d; color: #e8ebf0; margin: 0; padding: 16px; }
    .container { max-width: 720px; margin: 0 auto; }
    .card { background: #181e27; border: 1px solid #2c3645; border-radius: 12px; padding: 16px; margin-bottom: 14px; }
    h1 { font-size: 20px; margin: 0 0 14px; color: #5bb6d6; }
    h2 { font-size: 15px; margin: 0 0 10px; color: #e8ebf0; }
    p, label { font-size: 13px; color: #93a0b3; line-height: 1.45; }
    .token-box { display: flex; gap: 8px; align-items: center; background: #12161d; border: 1px solid #2c3645; padding: 10px 12px; border-radius: 8px; margin: 8px 0; flex-wrap: wrap; }
    .token-box code { font-family: ui-monospace, monospace; font-size: 15px; color: #3ddc84; flex: 1; word-break: break-all; }
    input[type="text"], input[type="password"], input[type="number"] {
      width: 100%; box-sizing: border-box; background: #12161d; border: 1px solid #2c3645; color: #e8ebf0;
      padding: 9px 10px; border-radius: 8px; margin: 6px 0 10px; font-size: 14px;
    }
    button {
      background: #5bb6d6; color: #0c1a21; border: none; padding: 9px 14px; border-radius: 8px;
      font-weight: 600; cursor: pointer; font-size: 13px; margin: 4px 6px 4px 0;
    }
    button.sec { background: #1f2733; color: #e8ebf0; border: 1px solid #2c3645; }
    .badge { display: inline-block; padding: 3px 9px; border-radius: 99px; font-size: 12px; background: #1f2733; color: #93a0b3; }
    .ok { color: #3ddc84; }
    .warn { color: #e5b45a; }
    .chk { display: flex; align-items: center; gap: 8px; margin: 8px 0; color: #e8ebf0; }
    pre { background: #12161d; border: 1px solid #2c3645; border-radius: 8px; padding: 10px; font-size: 12px; overflow-x: auto; max-height: 240px; }
  </style>
</head>
<body>
  <div class="container">
    <h1>Abroad Log Notifier & TamperMonkey Bridge</h1>

    <div class="card">
      <h2>1. Hubungkan ke Script TamperMonkey (torn-abroad-log)</h2>
      <p>Di halaman Torn, buka panel <b>Abroad Log → Setelan → Aplikasi Android</b>, aktifkan centangnya, lalu masukkan:</p>
      <p>Alamat aplikasi: <code style="color:#5bb6d6" id="bridgeUrlText">http://127.0.0.1:8765</code></p>
      <div class="token-box">
        <code id="tokenText">Memuat...</code>
        <button id="copyTokenBtn">Salin Token</button>
        <button id="regenTokenBtn" class="sec">Buat Token Baru</button>
      </div>
      <div style="margin-top:8px;">
        <span id="bridgeStatus" class="badge">Menunggu ping dari TamperMonkey...</span>
      </div>
      <div id="scheduleBox" style="margin-top:10px; font-size:13px;"></div>
    </div>

    <div class="card">
      <h2>2. Push Notifikasi</h2>
      <p>Aktifkan agar alarm dari TamperMonkey atau pemantauan Torn API muncul sebagai push notifikasi.</p>
      <button id="enablePushBtn">Aktifkan Push Notifikasi</button>
      <button id="testPushBtn" class="sec">Tes Push Notifikasi</button>
      <span id="pushStatus" class="badge">Memeriksa...</span>
    </div>

    <div class="card">
      <h2>3. Panggil Data Baru (Torn API v2)</h2>
      <p>Opsional: isi dengan API key yang sama (<code>basic, log, travel</code>) agar aplikasi tetap bisa menarik data baru dan mengirim alarm mendarat walau tab Torn ditutup.</p>
      <input type="password" id="apiKeyInput" placeholder="Masukkan Torn API Key (16 karakter)..." />
      <label>Interval auto-cek (detik, minimal 30):</label>
      <input type="number" id="intervalInput" value="45" min="30" />
      <label class="chk"><input type="checkbox" id="autoPollChk" /> Tarik data baru otomatis di latar belakang</label>
      <div>
        <button id="saveApiBtn">Simpan Pengaturan API</button>
        <button id="fetchNowBtn" class="sec">Ambil Data Baru Sekarang</button>
        <span id="apiStatus" class="badge"></span>
      </div>
      <pre id="tornOutput">Belum ada data Torn yang diambil oleh aplikasi.</pre>
    </div>
  </div>

  <script src="/app.js"></script>
</body>
</html>
C. public/app.js
JavaScript
const tokenText = document.getElementById('tokenText');
const bridgeStatus = document.getElementById('bridgeStatus');
const scheduleBox = document.getElementById('scheduleBox');
const pushStatus = document.getElementById('pushStatus');
const apiStatus = document.getElementById('apiStatus');
const tornOutput = document.getElementById('tornOutput');
const apiKeyInput = document.getElementById('apiKeyInput');
const intervalInput = document.getElementById('intervalInput');
const autoPollChk = document.getElementById('autoPollChk');

let currentState = null;

function urlBase64ToUint8Array(base64String) {
  const padding = '='.repeat((4 - (base64String.length % 4)) % 4);
  const base64 = (base64String + padding).replace(/-/g, '+').replace(/_/g, '/');
  const rawData = window.atob(base64);
  const outputArray = new Uint8Array(rawData.length);
  for (let i = 0; i < rawData.length; ++i) outputArray[i] = rawData.charCodeAt(i);
  return outputArray;
}

async function initPush() {
  if (!('serviceWorker' in navigator) || !('PushManager' in window)) {
    pushStatus.textContent = 'Browser tidak mendukung Web Push';
    pushStatus.className = 'badge warn';
    return;
  }
  const reg = await navigator.serviceWorker.register('/sw.js');
  const sub = await reg.pushManager.getSubscription();
  if (sub && Notification.permission === 'granted') {
    pushStatus.textContent = 'Push Aktif';
    pushStatus.className = 'badge ok';
  } else {
    pushStatus.textContent = 'Belum aktif (klik Aktifkan)';
    pushStatus.className = 'badge warn';
  }
}

document.getElementById('enablePushBtn').addEventListener('click', async () => {
  try {
    const perm = await Notification.requestPermission();
    if (perm !== 'granted') {
      pushStatus.textContent = 'Izin notifikasi ditolak';
      pushStatus.className = 'badge warn';
      return;
    }
    const reg = await navigator.serviceWorker.ready;
    const { publicKey } = await (await fetch('/api/push/vapid-public-key')).json();
    const sub = await reg.pushManager.subscribe({
      userVisibleOnly: true,
      applicationServerKey: urlBase64ToUint8Array(publicKey)
    });
    await fetch('/api/push/subscribe', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(sub)
    });
    pushStatus.textContent = 'Push Aktif & Terdaftar!';
    pushStatus.className = 'badge ok';
  } catch (e) {
    pushStatus.textContent = 'Gagal: ' + e.message;
    pushStatus.className = 'badge warn';
  }
});

document.getElementById('testPushBtn').addEventListener('click', async () => {
  const res = await (await fetch('/api/push/test', { method: 'POST' })).json();
  alert(`Tes push dikirim ke ${res.sent} browser${res.termux ? ' + Termux Android' : ''}.`);
});

document.getElementById('copyTokenBtn').addEventListener('click', async () => {
  await navigator.clipboard.writeText(tokenText.textContent);
  document.getElementById('copyTokenBtn').textContent = 'Tersalin!';
  setTimeout(() => { document.getElementById('copyTokenBtn').textContent = 'Salin Token'; }, 1500);
});

document.getElementById('regenTokenBtn').addEventListener('click', async () => {
  if (!confirm('Buat token baru? Anda harus menempel token baru ke script TamperMonkey.')) return;
  const res = await (await fetch('/api/token/regenerate', { method: 'POST' })).json();
  tokenText.textContent = res.bridgeToken;
});

document.getElementById('saveApiBtn').addEventListener('click', async () => {
  const body = {
    pollIntervalSec: Number(intervalInput.value),
    autoPoll: autoPollChk.checked
  };
  if (apiKeyInput.value.trim()) body.tornApiKey = apiKeyInput.value.trim();

  await fetch('/api/torn/config', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body)
  });
  apiKeyInput.value = '';
  loadDashboard();
});

document.getElementById('fetchNowBtn').addEventListener('click', async () => {
  apiStatus.textContent = 'Memanggil Torn API...';
  const res = await (await fetch('/api/torn/fetch', { method: 'POST' })).json();
  if (!res.ok) {
    apiStatus.textContent = res.error;
    apiStatus.className = 'badge warn';
  } else {
    loadDashboard();
  }
});

function renderSchedule() {
  const s = currentState?.schedule;
  if (!s) {
    scheduleBox.innerHTML = '<span style="color:#93a0b3">Tidak ada jadwal penerbangan aktif.</span>';
    return;
  }
  const left = Math.max(0, s.eta - Math.floor(Date.now() / 1000));
  const m = Math.floor(left / 60);
  const sec = left % 60;
  scheduleBox.innerHTML = `<span class="ok">✈ Jadwal aktif (${s.source}):</span> Tujuan <b>${s.dest || 'Torn/Luar Negeri'}</b> · Mendarat dalam <b>${m}m ${sec}s</b>${s.demo ? ' (Mode Tes)' : ''}`;
}

async function loadDashboard() {
  const d = await (await fetch('/api/dashboard')).json();
  currentState = d;

  tokenText.textContent = d.bridgeToken;
  document.getElementById('bridgeUrlText').textContent = d.bridgeUrl;

  if (d.lastBridgePing) {
    const ago = Math.floor(Date.now() / 1000) - d.lastBridgePing;
    bridgeStatus.textContent = `TamperMonkey Terhubung (${ago} detik lalu)`;
    bridgeStatus.className = 'badge ok';
  }

  intervalInput.value = d.pollIntervalSec;
  autoPollChk.checked = d.autoPoll;

  if (d.lastTornError) {
    apiStatus.textContent = d.lastTornError;
    apiStatus.className = 'badge warn';
  } else if (d.hasApiKey) {
    apiStatus.textContent = d.lastFetchTime
      ? `API Aktif · Sinkron ${new Date(d.lastFetchTime * 1000).toLocaleTimeString()}`
      : 'API Key Tersimpan';
    apiStatus.className = 'badge ok';
  } else {
    apiStatus.textContent = 'API Key belum diisi';
    apiStatus.className = 'badge';
  }

  if (d.lastTornData) {
    tornOutput.textContent = JSON.stringify(d.lastTornData, null, 2);
  }
  renderSchedule();
}

initPush();
loadDashboard();
setInterval(loadDashboard, 5000);
setInterval(renderSchedule, 1000);
4. Cara Menjalankan & Menghubungkan
Jalankan Aplikasi:
Bash
cd abroad-log-notifier
npm install
npm start
(Bisa dijalankan di PC maupun langsung di Android menggunakan Termux).
Aktifkan Push Notifikasi di Dashboard:
Buka browser dan akses http://localhost:8765.
Klik Aktifkan Push Notifikasi dan izinkan notifikasi browser.
Klik Salin Token yang tampil di dashboard.
Hubungkan Script torn-abroad-log.user.js:
Buka game Torn, lalu klik ikon pesawat script Anda untuk membuka panel Abroad Log.
Masuk ke tab Setelan → Aplikasi Android.
Centang Kirim jadwal mendarat ke aplikasi.
Pastikan Alamat aplikasi terisi http://127.0.0.1:8765.
Tempel token tadi ke kolom Token (dari aplikasi).
Klik Tes koneksi → akan muncul status terhubung dan informasi izin notifikasi.
Klik Tes notifikasi di HP → aplikasi akan memicu push notifikasi pertama dalam 5 detik ("Tes Abroad Log") dan notifikasi mendarat dalam 35 detik!
Pemakaian Harian:
Setiap kali Anda terbang di Torn, script torn-abroad-log.user.js otomatis mengirim eta ke aplikasi ini untuk memicu push notifikasi T - 30 detik dan saat mendarat.
Jika Anda juga mengisi Torn API Key di bagian 3 dashboard dan mencentang Tarik data baru otomatis, aplikasi akan tetap bisa memanggil data baru (basic, travel, dan log 4201/4211) serta mengirim push notifikasi meskipun tab game Torn Anda sudah ditutup.
Model 7:01 PM

Thought
JSON
(Tidak perlu gradlew atau gradle-wrapper.jar biner — GitHub Actions akan otomatis menyiapkan Gradle 8.10).
1. File GitHub Actions & Konfigurasi Gradle
.github/workflows/build-apk.yml
Yaml
settings.gradle.kts
Kotlin
build.gradle.kts
Kotlin
gradle.properties
Properties
app/build.gradle.kts
Kotlin
2. Manifest & Resources
app/src/main/AndroidManifest.xml
Xml
app/src/main/res/values/strings.xml
Xml
app/src/main/res/drawable/ic_plane.xml
Xml
3. Kode Aplikasi Kotlin (app/src/main/java/com/abroadlog/notifier/)
Prefs.kt
Kotlin
Notifier.kt
Kotlin
AlarmScheduler.kt
Kotlin
AlarmReceiver.kt
Kotlin
HttpServer.kt
Kotlin
TornClient.kt
Kotlin
BridgeService.kt
Kotlin
BootReceiver.kt
Kotlin
MainActivity.kt
Kotlin
4. Cara Build Menjadi .apk di GitHub
Buka GitHub, buat repository baru (misal: abroad-log-notifier-apk).
Buat/upload file-file di atas sesuai struktur foldernya (bisa langsung lewat web GitHub Add file → Create new file atau via git push).
Setelah semua file tersimpan di branch main:
Klik tab Actions di repository GitHub Anda.
Pilih workflow Build Abroad Log Notifier APK (jika belum jalan otomatis, klik Run workflow).
Tunggu ~1–2 menit sampai ikon centang hijau muncul.
Klik hasil run tersebut, gulir ke bagian Artifacts di paling bawah, lalu klik AbroadLogNotifier-APK untuk mengunduh file .apk!
Install APK di HP Android Anda, buka aplikasinya, berikan izin Notifikasi & Alarm Tepat, klik Salin Token, lalu tempel ke menu Setelan → Aplikasi Android di script torn-abroad-log.user.js.
Code
See branched conversations
Branch of Aplikasi Notifikasi Torn Tampermonkey
Model 7:11 PM

Thought
JSON
Daftar Lengkap 17 File (Path Persis)
Jika membuat file langsung dari web GitHub (Add file → Create new file), Anda cukup mengetik tanda garis miring / di kotak nama file, maka GitHub akan otomatis membuat foldernya:
.github/workflows/build-apk.yml
settings.gradle.kts
build.gradle.kts
gradle.properties
app/build.gradle.kts
app/src/main/AndroidManifest.xml
app/src/main/res/drawable/ic_plane.xml
app/src/main/res/values/strings.xml
app/src/main/java/com/abroadlog/notifier/AlarmReceiver.kt
app/src/main/java/com/abroadlog/notifier/AlarmScheduler.kt
app/src/main/java/com/abroadlog/notifier/BootReceiver.kt
app/src/main/java/com/abroadlog/notifier/BridgeService.kt
app/src/main/java/com/abroadlog/notifier/HttpServer.kt
app/src/main/java/com/abroadlog/notifier/MainActivity.kt
app/src/main/java/com/abroadlog/notifier/Notifier.kt
app/src/main/java/com/abroadlog/notifier/Prefs.kt
app/src/main/java/com/abroadlog/notifier/TornClient.kt
Catatan Penting Saat Membuat di GitHub:
Huruf besar/kecil berpengaruh (AndroidManifest.xml, MainActivity.kt, dll. harus sama persis).
Titik di depan .github: pastikan ada tanda titik di depan .github/workflows/build-apk.yml agar tab Actions mengenalinya sebagai workflow.
Jangan salah letak build.gradle.kts: ada 2 file bernama build.gradle.kts dengan isi berbeda—satu di root (build.gradle.kts), dan satu lagi di dalam folder app/ (app/build.gradle.kts).
Code
Model 7:29 PM

Thought
JSON
Saya **tidak bisa** melakukan upload langsung ke GitHub, karena saya tidak memiliki akses ke akun GitHub Anda maupun alat (*tool*) untuk mengunggah file atau menjalankan perintah Git ke repository Anda.

Supaya Anda **tidak perlu membuat 17 file satu per satu** di GitHub, ada cara yang jauh lebih cepat:

1. **Pakai 1 Script Pembuat Otomatis (Paling Cepat)**
   Saya bisa buatkan **satu skrip** yang jika Anda jalankan sekali saja, seluruh struktur folder dan ke-17 file tersebut langsung terbuat otomatis. Setelah itu Anda tinggal upload/push ke GitHub sekali jalan.

2. **Drag & Drop di Web GitHub**
   Setelah folder dan filenya terbuat di perangkat Anda, Anda cukup buka repository GitHub → klik **Add file → Upload files** → seret semua isinya sekaligus (termasuk folder `.github` dan `app`).

---

Biar saya buatkan skrip otomatisnya yang paling pas untuk Anda, saat ini Anda sedang pakai perangkat apa?
- **PC Windows** (nanti saya buatkan skrip PowerShell `.ps1` / `.bat`)
- **Mac / Linux / HP Android (Termux)** (nanti saya buatkan skrip Bash `.sh`)
Model 7:30 PM

Thought
JSON
Untuk **Android Tablet**, cara paling cepat dan tanpa ribet upload file satu per satu (karena browser tablet sering menyembunyikan folder `.github` dan tidak bisa upload folder) adalah memakai aplikasi **Termux** + **1 skrip otomatis** di bawah ini.

Sekali tempel dan jalankan, **17 file + foldernya langsung terbuat dan langsung ter-upload ke GitHub** dalam hitungan detik.

---

### Langkah 1: Pasang Termux
1. Install aplikasi **Termux** di tablet Anda (disarankan download dari **F-Droid** atau halaman GitHub resmi `termux/termux-app`, karena versi Play Store sudah lama tidak diperbarui).
2. Buka Termux, lalu jalankan perintah ini untuk menginstall `git` dan GitHub CLI (`gh`):
   ```bash
   pkg update -y && pkg install -y git gh
Langkah 2: Login ke Akun GitHub Anda (Sekali Saja)
Jalankan di Termux:
Bash
gh auth login
Pilih urutannya:
GitHub.com (tekan Enter)
HTTPS (tekan Enter)
Authenticate Git with your GitHub credentials? → ketik y lalu Enter
Login with a web browser (tekan Enter)
Salin kode 8 digit yang muncul, lalu buka browser tablet ke https://github.com/login/device, tempel kodenya, dan klik Authorize.
Langkah 3: Buat Semua 17 File Sekaligus & Upload ke GitHub
Salin seluruh blok perintah di bawah ini, tempel ke Termux, lalu tekan Enter:
Bash
Langkah 4: Download .apk dari Browser Tablet
Setelah perintah terakhir selesai (gh repo create ... --push), buka https://github.com/USERNAME_ANDA/abroad-log-notifier/actions di browser tablet.
Tunggu ~1–2 menit sampai build Build Abroad Log Notifier APK berikon centang hijau.
Klik build tersebut → gulir ke paling bawah ke bagian Artifacts → tap AbroadLogNotifier-APK.
Ekstrak file zip yang terdownload, lalu tap app-debug.apk untuk menginstall di tablet Anda!
Code
User 7:43 PM
Langkah ketiga susah, kodenya kepanjangan
Model 7:43 PM

Thought
JSON
Oke, supaya jauh lebih ringan dan anti-gagal saat copy-paste di tablet, semua kode Java/Kotlin saya gabung jadi **1 file saja (`Main.kt`)** dan saya pecah menjadi **3 blok pendek**.

Di Termux, Anda cukup tap tombol **Copy** di pojok kanan atas tiap blok, lalu tempel dan Enter secara berurutan (Blok 1 → Blok 2 → Blok 3).

---

### Blok 1: Siapkan Folder, Gradle & GitHub Actions
*(Salin blok ini → tempel di Termux → Enter)*

```bash
rm -rf ~/abroad-log-notifier
mkdir -p ~/abroad-log-notifier/.github/workflows \
  ~/abroad-log-notifier/app/src/main/res/drawable \
  ~/abroad-log-notifier/app/src/main/java/com/abroadlog/notifier
cd ~/abroad-log-notifier

cat << 'EOF' > .github/workflows/build-apk.yml
name: Build APK
on:
  push:
    branches: [ main, master ]
  workflow_dispatch:
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: 'temurin'
          java-version: '17'
      - uses: android-actions/setup-android@v3
      - uses: gradle/actions/setup-gradle@v6
        with:
          gradle-version: '8.10'
      - run: gradle assembleDebug --no-daemon
      - uses: actions/upload-artifact@v4
        with:
          name: AbroadLogNotifier-APK
          path: app/build/outputs/apk/debug/app-debug.apk
