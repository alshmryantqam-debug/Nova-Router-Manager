/* ==========================================================================
 * Nova PPPoE Pro v3 — إدارة البرودباند والتحصيل الاحترافية
 * ملف مستقل بالكامل (Obsidian Matte + Liquid Champagne Gold)
 * المسار داخل المشروع: app/src/main/assets/pppoe_pro.js
 * الواجهة العامة: window.NovaPppoePro = { open(opts), close(), refresh() }
 * ========================================================================== */
(function (w, d) {
  'use strict';

  const LS_META = 'nova_pppoe_meta_v3';
  const LS_META_OLD = 'nova_pppoe_meta_v2';
  const LS_PAY = 'nova_pppoe_payments_v3';
  const LS_PAY_OLD = 'nova_pppoe_payments_v2';
  const TURBO_TAG = 'NOVA_PPP_TURBO:';
  const RING_C = 113.1; // 2 * PI * 18

  const P_SECRET = '.id,name,password,profile,service,disabled,caller-id,remote-address,comment,last-logged-out';
  const P_ACTIVE = '.id,name,address,caller-id,uptime,service';

  const OUI = {
    '14:CC:20': 'TP-Link', '50:C7:BF': 'TP-Link', 'C0:25:E9': 'TP-Link', 'F4:F2:6D': 'TP-Link',
    'A0:F3:C1': 'TP-Link', 'B0:4E:26': 'TP-Link', 'E8:94:F6': 'TP-Link', '98:DA:C4': 'TP-Link',
    'C8:3A:35': 'Tenda', 'CC:2D:21': 'Tenda', 'D8:32:14': 'Tenda', '50:0F:F5': 'Tenda',
    '04:8D:38': 'Netis', '00:26:44': 'Netis', 'E4:BE:ED': 'Netis',
    '1C:61:B4': 'Mercusys', '54:AF:97': 'Mercusys', 'E4:C3:2A': 'Mercusys',
    '78:44:76': 'TOTOLINK', 'F4:28:53': 'TOTOLINK',
    '00:26:5A': 'D-Link', '1C:7E:E5': 'D-Link', 'B8:A3:86': 'D-Link',
    '00:E0:FC': 'Huawei', '48:46:FB': 'Huawei', '28:6E:D4': 'Huawei',
    '64:09:80': 'Xiaomi', '34:CE:00': 'Xiaomi', '28:6C:07': 'Xiaomi',
    '00:15:6D': 'Ubiquiti', '00:27:22': 'Ubiquiti', '24:A4:3C': 'Ubiquiti', '74:83:C2': 'Ubiquiti',
    '78:8A:20': 'Ubiquiti', '80:2A:A8': 'Ubiquiti', 'DC:9F:DB': 'Ubiquiti', 'F0:9F:C2': 'Ubiquiti',
    '00:0C:42': 'MikroTik', '4C:5E:0C': 'MikroTik', '64:D1:54': 'MikroTik', '6C:3B:6B': 'MikroTik',
    '74:4D:28': 'MikroTik', 'B8:69:F4': 'MikroTik', 'C4:AD:34': 'MikroTik', 'CC:2D:E0': 'MikroTik',
    'D4:CA:6D': 'MikroTik', 'DC:2C:6E': 'MikroTik', 'E4:8D:8C': 'MikroTik', '2C:C8:1B': 'MikroTik',
    '20:B5:C6': 'Mimosa'
  };

  /* -------------------- أدوات مساعدة -------------------- */
  const noop = () => {};
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const esc = (v) => String(v == null ? '' : v).replace(/[&<>"']/g, (c) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  }[c]));
  const yes = (v) => v === true || String(v).toLowerCase() === 'true' || String(v).toLowerCase() === 'yes';
  const num = (v) => {
    const n = parseFloat(String(v == null ? '' : v).replace(/[^\d.-]/g, ''));
    return Number.isFinite(n) ? n : 0;
  };
  const up = (v) => String(v || '').trim().toUpperCase();
  const vendorOf = (mac) => OUI[up(mac).slice(0, 8)] || 'جهاز غير معروف';
  const q = (sel) => (S.root ? S.root.querySelector(sel) : null);

  function fmtDateISO(dt) {
    const y = dt.getFullYear();
    const m = String(dt.getMonth() + 1).padStart(2, '0');
    const day = String(dt.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
  }

  function parseISODate(str) {
    const m = String(str || '').trim().match(/^(\d{4})-(\d{1,2})-(\d{1,2})$/);
    if (!m) return null;
    const dt = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]), 23, 59, 59);
    return Number.isNaN(dt.getTime()) ? null : dt;
  }

  function addDaysISO(baseISO, days) {
    let dt = baseISO ? parseISODate(baseISO) : new Date();
    const now = new Date();
    if (!dt || dt < now) dt = now;
    return fmtDateISO(new Date(dt.getTime() + days * 86400000));
  }

  function shortDate(iso) {
    if (!iso) return '';
    const p = iso.split('-');
    return p.length === 3 ? `${p[2]}-${p[1]}` : iso;
  }

  function fmtUptime(raw) {
    const s = String(raw || '').trim();
    if (!s) return '';
    const parts = [];
    const wM = s.match(/(\d+)w/), dM = s.match(/(\d+)d/), hM = s.match(/(\d+)h/), mM = s.match(/(\d+)m/);
    if (wM) parts.push(`${wM[1]} أ`);
    if (dM) parts.push(`${dM[1]} ي`);
    if (hM) parts.push(`${hM[1]} س`);
    if (mM && parts.length < 2) parts.push(`${mM[1]} د`);
    return parts.length ? parts.join(' ') : 'الآن';
  }

  function fmtBytes(b) {
    let v = num(b), i = 0;
    const u = ['B', 'KB', 'MB', 'GB', 'TB'];
    while (v >= 1024 && i < u.length - 1) { v /= 1024; i++; }
    return (i ? v.toFixed(1) : Math.round(v)) + ' ' + u[i];
  }

  function fmtSpeedParts(bps) {
    const mbps = bps / 1000000;
    if (mbps >= 1) {
      return { val: mbps >= 10 ? mbps.toFixed(1) : mbps.toFixed(2).replace(/\.?0+$/, ''), unit: 'Mbps' };
    }
    return { val: String(Math.round(bps / 1000)), unit: 'Kbps' };
  }

  function fmtMbps(bps) { return (bps / 1000000).toFixed(2) + ' Mbps'; }

  /* تحليل دقيق لأزمنة RouterOS v7 مثل 850us أو 1ms234us أو 12ms أو 00:00:01 */
  function pingMsFromRouter(v) {
    let s = String(v || '').trim();
    if (!s) return NaN;
    if (/^\d+(?:\.\d+)?$/.test(s)) return parseFloat(s);
    let ms = 0, matched = false;
    const clk = s.match(/(\d+):(\d+):(\d+(?:\.\d+)?)/);
    if (clk) {
      ms += (Number(clk[1]) * 3600 + Number(clk[2]) * 60 + Number(clk[3])) * 1000;
      s = s.replace(clk[0], '');
      matched = true;
    }
    const unit = { w: 604800000, d: 86400000, h: 3600000, m: 60000, s: 1000, ms: 1, us: 0.001, ns: 0.000001 };
    const re = /(\d+(?:\.\d+)?)(ms|us|ns|w|d|h|m|s)/gi;
    let m;
    while ((m = re.exec(s))) {
      ms += parseFloat(m[1]) * unit[m[2].toLowerCase()];
      matched = true;
    }
    return matched ? ms : NaN;
  }

  function copyText(text) {
    if (w.navigator && w.navigator.clipboard && w.isSecureContext) {
      return w.navigator.clipboard.writeText(text).then(() => true, () => legacyCopy(text));
    }
    return Promise.resolve(legacyCopy(text));
  }

  function legacyCopy(text) {
    const ta = d.createElement('textarea');
    ta.value = text;
    ta.setAttribute('readonly', '');
    ta.style.cssText = 'position:fixed;opacity:0;top:-999px';
    d.body.appendChild(ta);
    ta.select();
    let ok = false;
    try { ok = d.execCommand('copy'); } catch (_) {}
    ta.remove();
    return ok;
  }

  /* -------------------- التخزين المحلي الآمن (مرتبط باسم المستخدم وليس .id) -------------------- */
  function readJSON(key, fallback) {
    try {
      const raw = w.localStorage.getItem(key);
      return raw ? JSON.parse(raw) : fallback;
    } catch (_) { return fallback; }
  }

  function writeJSON(key, val) {
    try { w.localStorage.setItem(key, JSON.stringify(val)); return true; } catch (_) { return false; }
  }
  function scopedKey(base) {
    const scope = String((S && S.opts && S.opts.routerKey) || 'default');
    return base + '_' + encodeURIComponent(scope).slice(0, 180);
  }
  function readScopedJSON(base, fallback) { return readJSON(scopedKey(base), fallback); }
  function writeScopedJSON(base, value) { return writeJSON(scopedKey(base), value); }
  function getTowerRegistry() {
    const rows = readScopedJSON('nova_pppoe_towers_v1', []);
    return Array.isArray(rows) ? rows.filter((x) => x && x.name).map((x) => ({
      name: String(x.name).trim(), area: String(x.area || ''), note: String(x.note || ''), createdAt: Number(x.createdAt) || 0
    })).filter((x) => x.name) : [];
  }
  function parseRouterDate(raw) {
    const value = String(raw || '').trim();
    if (!value) return 0;
    let stamp = Date.parse(value);
    if (!Number.isFinite(stamp)) stamp = Date.parse(value.replace(/\s+/, 'T'));
    if (!Number.isFinite(stamp)) {
      const m = value.match(/^([a-z]{3})\/(\d{1,2})\/(\d{4})\s+(\d{1,2}):(\d{2})(?::(\d{2}))?/i);
      const months = { jan:0, feb:1, mar:2, apr:3, may:4, jun:5, jul:6, aug:7, sep:8, oct:9, nov:10, dec:11 };
      if (m && months[m[1].toLowerCase()] !== undefined) stamp = new Date(+m[3], months[m[1].toLowerCase()], +m[2], +m[4], +m[5], +(m[6] || 0)).getTime();
    }
    return Number.isFinite(stamp) && stamp > 0 ? stamp : 0;
  }
  function offlineDuration(stamp) {
    const ms = Date.now() - Number(stamp || 0);
    if (!Number.isFinite(ms) || ms < 0) return '';
    const mins = Math.floor(ms / 60000), days = Math.floor(mins / 1440), hours = Math.floor((mins % 1440) / 60), rest = mins % 60;
    if (days) return days + ' يوم' + (hours ? ' و' + hours + ' س' : '');
    if (hours) return hours + ' س' + (rest ? ' و' + rest + ' د' : '');
    return Math.max(1, rest) + ' دقيقة';
  }
  function towerOptions(selected) {
    const names = Array.from(new Set(S.towers.map((x) => x.name).concat(selected ? [selected] : []).filter(Boolean))).sort((a,b) => a.localeCompare(b,'ar'));
    return '<option value="">بدون برج</option>' + names.map((name) => '<option value="' + esc(name) + '" ' + (name === selected ? 'selected' : '') + '>' + esc(name) + '</option>').join('');
  }

  function getMetaMap() {
    const cur = readJSON(LS_META, null);
    if (cur !== null) return cur;
    const old = readJSON(LS_META_OLD, {});
    if (Object.keys(old).length) writeJSON(LS_META, old);
    return old;
  }

  function saveUserMeta(name, patch) {
    const map = getMetaMap();
    map[name] = Object.assign({}, map[name] || {}, patch);
    writeJSON(LS_META, map);
    return map[name];
  }

  function getPayments() {
    const cur = readJSON(LS_PAY, null);
    if (cur !== null) return cur;
    const old = readJSON(LS_PAY_OLD, []);
    if (old.length) writeJSON(LS_PAY, old);
    return old;
  }

  function addPaymentRecord(rec) {
    const list = getPayments();
    list.unshift(rec);
    writeJSON(LS_PAY, list.slice(0, 800));
  }

  /* -------------------- محلل تعليقات الراوتر الذكي -------------------- */
  function sanitizeName(value) {
    return String(value == null ? '' : value)
      .replace(/<[^>]*>/g, ' ')
      .replace(/(?:^|\s)\$(?=\s|$)/g, ' ')
      .replace(/^[\s;\/|]+|[\s;\/|]+$/g, '')
      .replace(/\s+/g, ' ')
      .trim();
  }

  function parseComment(raw, storedMeta) {
    let text = String(raw || '').trim();
    let tower = '', price = '', expiry = '', gps = '', scriptTail = '';
    const m = storedMeta || {};

    text = text.replace(/#tower\s*[=:]\s*([^\n#]+)/i, (_, val) => { tower = val.trim(); return ''; });
    text = text.replace(/#gps\s*[=:]\s*([-\d.]+\s*,\s*[-\d.]+)/i, (_, val) => { gps = val.replace(/\s+/g, ''); return ''; });
    text = text.replace(/#exp\s*[=:]\s*(20\d{2}-\d{1,2}-\d{1,2})(;(?:\d+;)?\d{1,2}:\d{2}(?::\d{2})?)?/i,
      (_, date, tail) => { expiry = date; if (tail) scriptTail = tail; return ' '; });

    if (!expiry) {
      const dateMatch = text.match(/\b(20\d{2}-\d{1,2}-\d{1,2})(;(?:\d+;)?\d{1,2}:\d{2}(?::\d{2})?)?/);
      if (dateMatch) {
        expiry = dateMatch[1];
        if (dateMatch[2]) scriptTail = dateMatch[2];
        text = text.replace(dateMatch[0], ' ');
      } else {
        const dmyM = text.match(/\b(\d{2})-(\d{2})-(20\d{2})\b/);
        if (dmyM) {
          expiry = dmyM[3] + '-' + dmyM[2] + '-' + dmyM[1];
          text = text.replace(dmyM[0], ' ');
        }
      }
    }

    text = text.replace(/;(?:\d+;)?\d{1,2}:\d{2}(?::\d{2})?/g, (tail) => {
      if (!scriptTail) scriptTail = tail;
      return ' ';
    });
    text = text.replace(/(\d+(?:\.\d+)?)\s*\$|\$\s*(\d+(?:\.\d+)?)/, (_, x, y) => {
      price = x || y || '';
      return ' ';
    });

    const cleanName = sanitizeName(text);
    return {
      fullName: cleanName || sanitizeName(m.fullName || ''),
      scriptTail: scriptTail || m.scriptTail || '',
      tower: tower || m.tower || '',
      price: price || (m.price !== undefined && m.price !== '' ? String(m.price) : ''),
      expiry: expiry || m.expiry || '',
      gps: gps || m.gps || '',
      phone: m.phone || '',
      routerPort: m.routerPort || '80',
      paidAt: m.paidAt || ''
    };
  }

  function composeComment(info) {
    const p1 = [];
    if (info.fullName) p1.push(info.fullName.trim());
    if (info.price) p1.push(String(info.price).replace(/\$/g, '').trim() + '$');
    if (info.expiry && info.scriptTail) p1.push(info.expiry.trim() + info.scriptTail);
    const tags = [];
    if (info.tower) tags.push('#tower=' + info.tower.trim());
    if (info.expiry && !info.scriptTail) tags.push('#exp=' + info.expiry.trim());
    if (info.gps) tags.push('#gps=' + info.gps.trim());
    return [p1.join(' '), tags.join(' ')].filter(Boolean).join('\n');
  }

  function expiryState(iso) {
    if (!iso) return { key: 'none', label: '', daysLeft: null };
    const dt = parseISODate(iso);
    if (!dt) return { key: 'none', label: '', daysLeft: null };
    const diffDays = Math.ceil((dt.getTime() - Date.now()) / 86400000);
    if (diffDays < 0) return { key: 'expired', label: `منتهي ${shortDate(iso)}`, daysLeft: diffDays };
    if (diffDays <= 3) return { key: 'soon', label: diffDays === 0 ? 'ينتهي اليوم' : `متبقي ${diffDays} ي`, daysLeft: diffDays };
    return { key: 'valid', label: `ينتهي ${shortDate(iso)}`, daysLeft: diffDays };
  }

  /* -------------------- الحالة العامة وطابور بورت 8728 -------------------- */
  const S = {
    opts: {},
    root: null,
    open: false,
    busy: false,
    measuring: false,
    paused: 0,
    queue: Promise.resolve(),
    loaded: false,
    loading: false,
    error: '',
    secrets: [],
    actives: [],
    profiles: [],
    turbos: {},
    speeds: {},
    totalDlBps: 0,
    totalUlBps: 0,
    items: [],
    towers: [],
    search: '',
    filter: 'all',
    towerFilter: '',
    sheetUser: null,
    detailUser: null,
    modal: null,
    toastTimer: 0,
    searchTimer: 0,
    liveTimer: null,
    liveRunning: false,
    liveInFlight: false,
    prevIfSnap: null,
    historyGuard: false,
    inPopState: false,
    ignoreNextPop: false,
    lastActivePoll: 0,
    scope: ''
  };

  function errText(e) {
    let s = typeof e === 'string' ? e : (e && (e.message || e.error || e['!trap'])) || '';
    s = String(s).replace(/[{}\[\]"]/g, '').trim();
    if (!s || /object Object/.test(s)) return 'تعذر تنفيذ الأمر على الراوتر';
    if (/timeout|timed out/i.test(s)) return 'انتهت مهلة الاتصال بالراوتر';
    if (/permission|not allowed|policy/i.test(s)) return 'صلاحيات الحساب غير كافية';
    if (/refused|closed|reset|broken pipe|socket|not connected/i.test(s)) return 'انقطع الاتصال بالراوتر';
    return s.slice(0, 140);
  }

  function normalizeRes(r) {
    if (typeof r === 'string') {
      const t = r.trim();
      if (!t || /^(ok|done|!done|success)$/i.test(t)) return { ok: true, data: [], error: '' };
      if (t[0] !== '[' && t[0] !== '{') return { ok: false, data: [], error: errText(t) };
      try { r = JSON.parse(t); } catch (_) { return { ok: false, data: [], error: 'رد غير مفهوم من الجسر' }; }
    }
    if (r == null) return { ok: false, data: [], error: 'لم يصل رد من الجسر' };
    if (Array.isArray(r)) {
      const trap = r.find((x) => x && (x['!trap'] !== undefined || x['!fatal'] !== undefined || x.type === '!trap'));
      return trap ? { ok: false, data: [], error: errText(trap) } : { ok: true, data: r.filter((x) => x && typeof x === 'object'), error: '' };
    }
    if (typeof r !== 'object') return { ok: false, data: [], error: 'رد غير مفهوم' };
    if (r.ok === false || r.success === false || r.error || r['!trap'] !== undefined) {
      return { ok: false, data: [], error: errText(r.error || r.message || r) };
    }
    const payload = r.data !== undefined ? r.data : (r.result !== undefined ? r.result : r.rows);
    if (Array.isArray(payload) || typeof payload === 'string') return normalizeRes(payload);
    if (payload && typeof payload === 'object') return { ok: true, data: [payload], error: '' };
    return { ok: true, data: (r.ok === true || r.success === true) ? [] : [r], error: '' };
  }

  function invokeBridge(path, params, ms) {
    return new Promise((resolve) => {
      let done = false;
      const finish = (res) => { if (!done) { done = true; clearTimeout(tm); resolve(res); } };
      const tm = setTimeout(() => finish({ ok: false, data: [], error: 'انتهت مهلة الرد من الراوتر' }), ms);
      try {
        const runner = typeof S.opts.runCmd === 'function'
          ? S.opts.runCmd
          : (w.NA && typeof w.NA.cmd === 'function' ? w.NA.cmd.bind(w.NA) : null);
        if (!runner) return finish({ ok: false, data: [], error: 'جسر الاتصال بالراوتر (NA.cmd) غير متاح' });
        Promise.resolve(runner(path, params)).then(
          (res) => finish(normalizeRes(res)),
          (err) => finish({ ok: false, data: [], error: errText(err) })
        );
      } catch (e) {
        finish({ ok: false, data: [], error: errText(e) });
      }
    });
  }

  function api(path, params, ms) {
    const clean = String(path || '').trim();
    const fullPath = clean.startsWith('/') ? clean : '/' + clean;
    const job = S.queue.then(() => invokeBridge(fullPath, params || {}, ms || 20000));
    S.queue = job.then(noop, noop);
    return job;
  }

  async function must(path, params, ms) {
    const r = await api(path, params, ms);
    if (!r.ok) throw new Error(r.error);
    return r.data;
  }

  async function withLive(job) {
    try {
      if (S.paused++ === 0 && typeof S.opts.onPauseLive === 'function') {
        await Promise.resolve(S.opts.onPauseLive()).catch(noop);
      }
      return await job();
    } finally {
      if (--S.paused === 0 && typeof S.opts.onResumeLive === 'function') {
        await Promise.resolve(S.opts.onResumeLive()).catch(noop);
      }
    }
  }

  function toast(msg, tone = 'ok') {
    const el = q('#nppp-toast');
    if (!el) return;
    el.textContent = msg;
    el.className = `nppp-toast show ${tone === 'err' ? 'bad' : 'ok'}`;
    clearTimeout(S.toastTimer);
    S.toastTimer = setTimeout(() => { el.classList.remove('show'); }, 2800);
  }

  /* -------------------- دمج وتجهيز البيانات -------------------- */
  function rebuildItems() {
    const previous = new Map(S.items.map((x) => [x.name, x]));
    const statusMap = readScopedJSON('nova_pppoe_status_v1', {});
    const activeMap = new Map();
    for (const a of S.actives) { if (a && a.name) activeMap.set(a.name, a); }
    const metaMap = getMetaMap();
    const towerCounts = new Map();
    const merged = [];

    for (const sec of S.secrets) {
      const svc = String(sec.service || 'any').toLowerCase();
      if (svc && svc !== 'any' && svc !== 'pppoe') continue;
      const name = String(sec.name || '').trim();
      if (!name) continue;

      const act = activeMap.get(name) || null;
      const info = parseComment(sec.comment, metaMap[name]);
      const exp = expiryState(info.expiry);
      const sp = S.speeds[name] || { dlBps: 0, ulBps: 0, rxTotal: 0, txTotal: 0 };
      const turbo = S.turbos[name] || null;
      const disabled = yes(sec.disabled);

      if (info.tower) towerCounts.set(info.tower, (towerCounts.get(info.tower) || 0) + 1);

      merged.push({
        id: sec['.id'],
        name,
        password: sec.password || '',
        profile: sec.profile || 'default',
        disabled,
        boundMac: up(sec['caller-id'] || ''),
        staticIp: sec['remote-address'] || '',
        lastOut: sec['last-logged-out'] || '',
        online: Boolean(act),
        activeId: act ? act['.id'] : '',
        ip: (act && act.address) || sec['remote-address'] || '',
        mac: up((act && act['caller-id']) || sec['caller-id'] || ''),
        uptime: act ? (act.uptime || '') : '',
        uptimeShort: act ? fmtUptime(act.uptime) : '',
        fullName: info.fullName,
        scriptTail: info.scriptTail || '',
        tower: info.tower,
        price: info.price,
        expiry: info.expiry,
        expState: exp,
        gps: info.gps,
        phone: info.phone,
        routerPort: info.routerPort,
        paidAt: info.paidAt,
        dlBps: sp.dlBps,
        ulBps: sp.ulBps,
        rxTotal: sp.rxTotal,
        txTotal: sp.txTotal,
        turbo
      });
    }

    for (const act of S.actives) {
      if (!act || !act.name || merged.some((x) => x.name === act.name)) continue;
      if (act.service && act.service !== 'pppoe') continue;
      const info = parseComment('', metaMap[act.name]);
      const sp = S.speeds[act.name] || { dlBps: 0, ulBps: 0, rxTotal: 0, txTotal: 0 };
      merged.push({
        id: '',
        name: act.name,
        password: '',
        profile: act.service || 'pppoe',
        disabled: false,
        boundMac: '',
        staticIp: '',
        lastOut: '',
        online: true,
        activeId: act['.id'],
        ip: act.address || '',
        mac: up(act['caller-id'] || ''),
        uptime: act.uptime || '',
        uptimeShort: fmtUptime(act.uptime),
        fullName: info.fullName,
        scriptTail: info.scriptTail || '',
        tower: info.tower,
        price: info.price,
        expiry: info.expiry,
        expState: expiryState(info.expiry),
        gps: info.gps,
        phone: info.phone,
        routerPort: info.routerPort,
        paidAt: info.paidAt,
        dlBps: sp.dlBps,
        ulBps: sp.ulBps,
        rxTotal: sp.rxTotal,
        txTotal: sp.txTotal,
        turbo: S.turbos[act.name] || null
      });
    }

    const now = Date.now();
    for (const item of merged) {
      const meta = metaMap[item.name] || {};
      const old = previous.get(item.name);
      const state = statusMap[item.name] || { everOnline: false, offlineSince: 0 };
      if (item.online) {
        state.everOnline = true;
        state.lastOnline = now;
        state.offlineSince = 0;
      } else if (old && old.online) {
        state.everOnline = true;
        state.flaps = Math.max(0, num(state.flaps)) + 1;
        state.offlineSince = now;
      } else if (!state.offlineSince && state.everOnline) {
        state.offlineSince = parseRouterDate(item.lastOut);
      }
      item.createdAt = Number(meta.createdAt) || 0;
      item.everOnline = Boolean(state.everOnline);
      item.offlineSince = Number(state.offlineSince) || 0;
      item.status = item.disabled ? 'disabled' : item.online ? 'online' : (!item.everOnline && item.createdAt ? 'new' : 'offline');
      statusMap[item.name] = state;
    }
    writeScopedJSON('nova_pppoe_status_v1', statusMap);
    S.items = merged;
    const towerMap = new Map();
    for (const [name] of towerCounts.entries()) towerMap.set(name, { name, count: 0, online: 0, offline: 0, disabled: 0, fresh: 0 });
    for (const item of merged) {
      if (!item.tower) continue;
      const row = towerMap.get(item.tower) || { name: item.tower, count: 0, online: 0, offline: 0, disabled: 0, fresh: 0 };
      row.count++;
      if (item.status === 'online') row.online++;
      else if (item.status === 'offline') row.offline++;
      else if (item.status === 'disabled') row.disabled++;
      else if (item.status === 'new') row.fresh++;
      towerMap.set(item.tower, row);
    }
    getTowerRegistry().forEach((t) => {
      if (!towerMap.has(t.name)) towerMap.set(t.name, { name: t.name, count: 0, online: 0, offline: 0, disabled: 0, fresh: 0, area: t.area, note: t.note });
    });
    S.towers = Array.from(towerMap.values())
      .sort((a, b) => b.count - a.count || a.name.localeCompare(b.name, 'ar'));
  }

  function findItem(name) { return S.items.find((x) => x.name === name) || null; }

  function paintLiveSpeeds() {
    if (!S.root || !S.open) return;
    const total = q('#nppp-live-total');
    if (total) total.textContent = (S.totalDlBps / 1000000).toFixed(1) + 'M';
    S.root.querySelectorAll('[data-speed-u]').forEach((wrap) => {
      const name = wrap.getAttribute('data-speed-u') || '';
      const speed = S.speeds[name] || { dlBps: 0, ulBps: 0 };
      const item = findItem(name);
      const dl = fmtSpeedParts(speed.dlBps), ul = fmtSpeedParts(speed.ulBps);
      const pct = Math.min(1, speed.dlBps / 6000000);
      const offset = (RING_C * (1 - (item && item.online ? Math.max(0.05, pct) : 0))).toFixed(1);
      const color = !item || !item.online ? '#334155' : (speed.dlBps >= 3500000 ? '#EF4444' : (speed.dlBps >= 1500000 ? '#F59E0B' : '#22C55E'));
      const value = wrap.querySelector('.nppp-rtxt b');
      const unit = wrap.querySelector('.nppp-rtxt small');
      const up = wrap.querySelector('.nppp-ul');
      const arc = wrap.querySelector('.nppp-ring .arc');
      if (value) value.textContent = dl.val;
      if (unit) unit.textContent = dl.unit;
      if (up) up.textContent = '↑ ' + ul.val + (ul.unit === 'Mbps' ? 'M' : 'K');
      if (arc) { arc.style.strokeDashoffset = offset; arc.style.stroke = color; }
    });
  }

  function stopLiveLoop() {
    S.liveRunning = false;
    if (S.liveTimer !== null) clearTimeout(S.liveTimer);
    S.liveTimer = null;
  }
  function scheduleLiveTick(delay) {
    if (!S.liveRunning || !S.open || S.liveTimer !== null) return;
    S.liveTimer = setTimeout(() => { S.liveTimer = null; liveLoopTick(); }, delay);
  }
  async function liveLoopTick() {
    if (!S.liveRunning || !S.open) return;
    if (S.busy || S.measuring || S.modal || S.sheetUser || S.detailUser || S.liveInFlight) {
      scheduleLiveTick(1000); return;
    }
    S.liveInFlight = true;
    let retryDelay = 1000;
    try {
      await withLive(async () => {
        const res = await api('/interface/print', { '.proplist': 'name,rx-byte,tx-byte' }, 10000);
        if (!res.ok) throw new Error(res.error);
        const now = Date.now(), prevSnap = S.prevIfSnap;
        const dt = prevSnap ? Math.max(0.4, (now - prevSnap.at) / 1000) : 0;
        const nextMap = new Map(), nextSpeeds = {};
        let sumDl = 0, sumUl = 0;
        for (const row of res.data) {
          const ifName = String(row.name || ''), rx = num(row['rx-byte']), tx = num(row['tx-byte']);
          nextMap.set(ifName, { rx, tx });
          const user = parsePppIfName(ifName);
          if (!user) continue;
          const prev = prevSnap && prevSnap.map ? prevSnap.map.get(ifName) : null;
          const dlBps = prev ? Math.round(Math.max(0, tx - prev.tx) * 8 / dt) : 0;
          const ulBps = prev ? Math.round(Math.max(0, rx - prev.rx) * 8 / dt) : 0;
          sumDl += dlBps; sumUl += ulBps;
          nextSpeeds[user] = { dlBps, ulBps, txTotal: tx, rxTotal: rx };
        }
        S.prevIfSnap = { at: now, map: nextMap };
        S.speeds = nextSpeeds; S.totalDlBps = sumDl; S.totalUlBps = sumUl;
        if (now - S.lastActivePoll >= 12000) {
          S.lastActivePoll = now;
          const activeRes = await api('/ppp/active/print', { '.proplist': P_ACTIVE }, 15000);
          if (activeRes.ok) {
            S.actives = activeRes.data;
            rebuildItems();
            renderStats(); renderFilters();
            const listEl = q('#nppp-list'), oldTop = listEl ? listEl.scrollTop : 0;
            renderList();
            if (listEl) listEl.scrollTop = oldTop;
          }
        }
        paintLiveSpeeds();
      });
    } catch (_) { retryDelay = 2000; }
    finally { S.liveInFlight = false; scheduleLiveTick(retryDelay); }
  }
  function startLiveLoop() {
    if (!S.open || S.liveRunning || S.busy || S.measuring || S.modal || S.sheetUser || S.detailUser) return;
    S.liveRunning = true; liveLoopTick();
  }

  /* -------------------- الجلب والسرعة الحية -------------------- */  async function refresh(silent = false) {
    if (S.busy) return;
    stopLiveLoop();
    S.busy = true;
    if (!silent) S.loading = true;
    S.error = '';
    syncBusyUI();
    if (!S.loaded) renderList();

    try {
      await withLive(async () => {
        let secRes = await api('/ppp/secret/print', { '.proplist': P_SECRET }, 30000);
        if (!secRes.ok) secRes = await api('/ppp/secret/print', {}, 30000);
        if (!secRes.ok) throw new Error(secRes.error);
        S.secrets = secRes.data;

        let actRes = await api('/ppp/active/print', { '.proplist': P_ACTIVE }, 25000);
        if (!actRes.ok) actRes = await api('/ppp/active/print', {}, 25000);
        if (actRes.ok) S.actives = actRes.data;

        const profRes = await api('/ppp/profile/print', {}, 20000);
        if (profRes.ok) S.profiles = profRes.data;

        const qRes = await api('/queue/simple/print', { '.proplist': '.id,max-limit,comment' }, 25000);
        const turbos = {};
        if (qRes.ok) {
          for (const row of qRes.data) {
            const c = String(row.comment || '');
            if (c.startsWith(TURBO_TAG)) {
              turbos[c.slice(TURBO_TAG.length).trim()] = { id: row['.id'], maxLimit: row['max-limit'] || '' };
            }
          }
        }
        S.turbos = turbos;
      });
      S.loaded = true;
      rebuildItems();
    } catch (e) {
      S.error = errText(e);
    } finally {
      S.busy = false;
      S.loading = false;
      renderAll();
      startLiveLoop();
    }
  }

  function parsePppIfName(ifName) {
    const m = String(ifName || '').match(/^<pppoe-(.+)>$/i);
    return m ? m[1] : '';
  }

  async function measureLiveSpeeds(silentToast = false) {
    if (S.busy || S.measuring) return;
    stopLiveLoop();
    S.measuring = true;
    syncBusyUI();
    try {
      await withLive(async () => {
        const s1 = await must('/interface/print', { '.proplist': 'name,rx-byte,tx-byte' }, 25000)
          .catch(() => must('/interface/print', {}, 25000));
        const t1 = Date.now();
        await sleep(1800);
        const s2 = await must('/interface/print', { '.proplist': 'name,rx-byte,tx-byte' }, 25000)
          .catch(() => must('/interface/print', {}, 25000));
        const dt = Math.max(0.6, (Date.now() - t1) / 1000);

        const m1 = new Map();
        for (const row of s1) {
          const uname = parsePppIfName(row.name);
          if (uname) m1.set(uname, row);
        }

        const nextSpeeds = {};
        let sumDl = 0, sumUl = 0;
        for (const row of s2) {
          const uname = parsePppIfName(row.name);
          if (!uname) continue;
          const prev = m1.get(uname);
          // على واجهة <pppoe-user>: tx-byte = تحميل المشترك، rx-byte = رفع المشترك
          const dTx = prev ? Math.max(0, num(row['tx-byte']) - num(prev['tx-byte'])) : 0;
          const dRx = prev ? Math.max(0, num(row['rx-byte']) - num(prev['rx-byte'])) : 0;
          const dlBps = Math.round((dTx * 8) / dt);
          const ulBps = Math.round((dRx * 8) / dt);
          sumDl += dlBps;
          sumUl += ulBps;
          nextSpeeds[uname] = { dlBps, ulBps, txTotal: num(row['tx-byte']), rxTotal: num(row['rx-byte']) };
        }
        S.speeds = nextSpeeds;
        S.totalDlBps = sumDl;
        S.totalUlBps = sumUl;
      });
      rebuildItems();
      if (!silentToast) toast(`السحب الحي الآن: ${fmtMbps(S.totalDlBps)} ✓`, 'ok');
    } catch (e) {
      if (!silentToast) toast('تعذر قياس السرعة: ' + errText(e), 'err');
    } finally {
      S.measuring = false;
      renderAll();
      startLiveLoop();
    }
  }

  /* -------------------- الإجراءات الفعلية على الراوتر -------------------- */
  async function runAction(fn) {
    if (S.busy) { toast('انتظر انتهاء العملية الحالية', 'err'); return false; }
    stopLiveLoop();
    S.busy = true;
    syncBusyUI();
    try {
      await withLive(fn);
      return true;
    } catch (e) {
      toast(errText(e), 'err');
      return false;
    } finally {
      S.busy = false;
      syncBusyUI();
      startLiveLoop();
    }
  }

  async function kickSession(user) {
    const item = findItem(user);
    if (!item || !item.activeId) { toast('المشترك غير متصل حالياً', 'err'); return; }
    const ok = await runAction(async () => {
      await must('/ppp/active/remove', { '.id': item.activeId });
      S.actives = S.actives.filter((a) => a['.id'] !== item.activeId);
      rebuildItems();
      toast(`تم قطع جلسة ${user} بنجاح ✓`, 'ok');
    });
    if (ok) renderAll();
  }

  async function toggleDisableUser(user, disableFlag) {
    const item = findItem(user);
    if (!item || !item.id) { toast('الحساب غير موجود في PPP Secrets', 'err'); return; }
    const ok = await runAction(async () => {
      await must('/ppp/secret/set', { '.id': item.id, disabled: disableFlag ? 'yes' : 'no' });
      if (disableFlag && item.activeId) await api('/ppp/active/remove', { '.id': item.activeId });
      S.sheetUser = null;
      toast(disableFlag ? `تم تعطيل وقطع ${user} ✓` : `تم تفعيل حساب ${user} ✓`, 'ok');
    });
    if (ok) await refresh(true);
  }

  async function applyPaymentAndRenew(user, amount, daysValue, enableIfDisabled) {
    const item = findItem(user);
    if (!item) return;
    const amtNum = parseFloat(String(amount == null ? '' : amount).replace(',', '.'));
    if (!Number.isFinite(amtNum) || amtNum <= 0) {
      if (S.modal) { S.modal.error = 'أدخل مبلغاً مستلماً صحيحاً أكبر من صفر.'; renderModal(); } return;
    }
    const rawDays = String(daysValue == null ? '' : daysValue).trim();
    const days = rawDays === '' ? 0 : Number(rawDays);
    if (!Number.isFinite(days) || days < 0 || !Number.isInteger(days)) {
      if (S.modal) { S.modal.error = 'عدد أيام التمديد يجب أن يكون صفراً أو عدداً صحيحاً موجباً.'; renderModal(); } return;
    }
    const payOnly = days === 0;
    const base = S.modal && S.modal.payBase === 'today' ? 'today' : 'expiry';
    const newExpiry = payOnly ? item.expiry : addDaysISO(base === 'today' ? '' : item.expiry, days);
    const shouldEnable = Boolean(enableIfDisabled && item.disabled);
    if (!payOnly && !item.id) {
      if (S.modal) { S.modal.error = 'لا يمكن تمديد الاشتراك: لم يصل معرّف PPP Secret (.id) من الراوتر لهذا الحساب.'; renderModal(); } return;
    }
    if (shouldEnable && !item.id) {
      if (S.modal) { S.modal.error = 'تعذّر تفعيل الحساب: معرّف PPP Secret (.id) غير متوفر.'; renderModal(); } return;
    }
    let operationError = '';
    const ok = await runAction(async () => {
      if (payOnly) {
        if (shouldEnable) {
          try { await must('/ppp/secret/set', { '.id': item.id, disabled: 'no' }); }
          catch (e) { operationError = errText(e); throw e; }
        }
      } else {
        const updatedInfo = {
          fullName: sanitizeName(item.fullName || user), scriptTail: item.scriptTail || '',
          price: String(amtNum), tower: item.tower || '', expiry: newExpiry,
          gps: item.gps || '', phone: item.phone || '', routerPort: item.routerPort || '80',
          paidAt: fmtDateISO(new Date())
        };
        const safeComment = composeComment(updatedInfo).replace(/[\r\n]+/g, ' ').replace(/\s+/g, ' ').trim();
        try {
          await must('/ppp/secret/set', { '.id': item.id, comment: safeComment, ...(shouldEnable ? { disabled: 'no' } : {}) });
        } catch (e) { operationError = errText(e); throw e; }
        saveUserMeta(user, updatedInfo);
        item.price = String(amtNum); item.expiry = newExpiry;
        item.scriptTail = updatedInfo.scriptTail; item.expState = expiryState(newExpiry);
      }
      if (payOnly && shouldEnable) item.disabled = false;
      const now = new Date(), date = fmtDateISO(now);
      const time = now.toLocaleTimeString('ar-SY', { hour: '2-digit', minute: '2-digit' });
      addPaymentRecord({
        user, fullName: item.fullName || user, amount: amtNum,
        expiry: payOnly ? (item.expiry || '') : newExpiry, date, time,
        type: payOnly ? 'pay-only' : 'renewal', days: payOnly ? 0 : days
      });
      const receipt = payOnly ? [
        '💵 *إيصال استلام دفعة إنترنت*',
        'المشترك: ' + (item.fullName || user) + ' (' + user + ')',
        'المبلغ المستلم: ' + amtNum + '$',
        'تم تسجيل الدفع فقط دون تغيير تاريخ الانتهاء.',
        'التاريخ: ' + date + ' • الوقت: ' + time
      ].join('\n') : [
        '✅ *إيصال دفع وتمديد اشتراك الإنترنت*',
        'المشترك: ' + (item.fullName || user) + ' (' + user + ')',
        'المبلغ المستلم: ' + amtNum + '$',
        'مدة التمديد: ' + days + ' يوم',
        'تاريخ الانتهاء الجديد: ' + newExpiry,
        'شكراً لثقتكم بنا 🌟'
      ].join('\n');
      await copyText(receipt);
      S.modal = null; renderAll();
      toast(payOnly ? 'تم تسجيل الدفعة ونسخ إيصال الواتساب ✓' : 'تم الدفع والتمديد حتى ' + newExpiry + ' ونسخ الإيصال ✓', 'ok');
    });
    if (!ok) {
      if (S.modal && S.modal.type === 'pay') {
        S.modal.error = operationError || 'فشل حفظ العملية على الراوتر. لم يتم تسجيل دفعة محلية.';
        renderModal();
      } return;
    }
    renderAll();
    if (!payOnly || shouldEnable) await refresh(true);
  }

  async function changeUserProfile(user, newProfile, reconnect) {
    const item = findItem(user);
    if (!item || !item.id) { toast('تعذر تعديل باقة هذا الحساب', 'err'); return; }
    const ok = await runAction(async () => {
      await must('/ppp/secret/set', { '.id': item.id, profile: newProfile });
      if (reconnect && item.activeId) await api('/ppp/active/remove', { '.id': item.activeId });
      S.modal = null;
      toast(`تم تغيير الباقة إلى ${newProfile} ✓`, 'ok');
    });
    if (ok) await refresh(true);
  }

  async function setTurboBoost(user, maxLimit) {
    const item = findItem(user);
    if (!item || !item.ip) { toast('يجب أن يكون المشترك متصلاً وله عنوان IP', 'err'); return; }
    const ok = await runAction(async () => {
      const existing = S.turbos[user];
      if (existing) await api('/queue/simple/remove', { '.id': existing.id });
      if (maxLimit) {
        const qList = await api('/queue/simple/print', { '.proplist': '.id,dynamic' });
        const firstStatic = qList.ok ? qList.data.find((x) => !yes(x.dynamic)) : null;
        const params = {
          name: `NOVA_TURBO_${user}`,
          target: `${item.ip}/32`,
          'max-limit': maxLimit,
          comment: TURBO_TAG + user
        };
        if (firstStatic) params['place-before'] = firstStatic['.id'];
        let res = await api('/queue/simple/add', params);
        if (!res.ok && firstStatic) { delete params['place-before']; res = await api('/queue/simple/add', params); }
        if (!res.ok) throw new Error(res.error);
      }
      S.modal = null;
      toast(maxLimit ? `تم تفعيل Turbo Boost (${maxLimit}) ⚡` : 'تم إيقاف Turbo Boost ✓', 'ok');
    });
    if (ok) await refresh(true);
  }

  async function runPingLab(user) {
    const item = findItem(user);
    if (!item || !item.ip) { toast('المشترك غير متصل ولا يملك عنوان IP', 'err'); return; }
    stopLiveLoop();
    while (S.liveInFlight) await sleep(25);
    S.modal = { type: 'ping', user, ip: item.ip, loading: true, result: null, error: '' };
    renderModal();
    try {
      await withLive(async () => {
        const deadline = Date.now() + 10000;
        const pingCall = async (params) => {
          const remaining = Math.max(1, deadline - Date.now());
          let timer;
          try {
            return await Promise.race([
              api('/ping', params, remaining),
              new Promise((_, reject) => { timer = setTimeout(() => reject(new Error('انتهت مهلة فحص البنج (10 ثوانٍ)')), remaining); })
            ]);
          } finally { clearTimeout(timer); }
        };
        let pingRes = await pingCall({ address: item.ip, count: '4', interval: '250ms' });
        if (!pingRes.ok && Date.now() < deadline && /interval|unknown|invalid|argument|expected end|bad command|syntax/i.test(pingRes.error || '')) {
          pingRes = await pingCall({ address: item.ip, count: '4' });
        }
        if (!pingRes.ok) throw new Error(pingRes.error || 'فشل فحص البنج');
        const rows = pingRes.data;
        if (!rows.length || !rows.some((r) => r && r.time !== undefined && !r.status)) throw new Error('لم يستجب عنوان المشترك خلال مهلة الفحص');
        const times = rows.filter((r) => r && r.time !== undefined && !r.status).map((r) => pingMsFromRouter(r.time)).filter((n) => Number.isFinite(n));
        const last = rows[rows.length - 1] || {};
        const sent = num(last.sent) || rows.length || 4;
        const recv = last.received !== undefined ? num(last.received) : times.length;
        const loss = Math.max(0, Math.round(((sent - recv) / Math.max(1, sent)) * 100));
        const fmtMs = (n) => (n < 10 ? Number(n.toFixed(1)) : Math.round(n));
        const min = times.length ? fmtMs(Math.min(...times)) : 0;
        const max = times.length ? fmtMs(Math.max(...times)) : 0;
        const avgRaw = times.length ? times.reduce((a, b) => a + b, 0) / times.length : 0;
        const avg = times.length ? fmtMs(avgRaw) : 0;
        let jitRaw = 0;
        for (let i = 1; i < times.length; i++) jitRaw += Math.abs(times[i] - times[i - 1]);
        const jitter = times.length > 1 ? fmtMs(jitRaw / (times.length - 1)) : 0;
        const quality = recv === 0 ? { label: 'منقطع لا يرد', cls: 'err' }
          : (loss > 0 || avgRaw > 65 || jitter > 22) ? { label: 'غير مستقر / ضعف إشارة', cls: 'warn' }
          : (avgRaw <= 15) ? { label: 'ممتاز جداً', cls: 'ok' }
          : { label: 'جيد ومستقر', cls: 'ok' };
        S.modal = { type: 'ping', user, ip: item.ip, loading: false, error: '', result: { sent, recv, loss, min, avg, max, jitter, times: times.map(fmtMs), timesRaw: rows.filter((r) => r && r.time !== undefined && !r.status).map((r) => String(r.time)), quality } };
      });
    } catch (e) {
      S.busy = false;
      S.measuring = false;
      S.modal = { type: 'ping', user, ip: item.ip, loading: false, result: null, error: errText(e) };
    } finally { renderModal(); }
  }

  async function saveEditAccount(user, form) {
    const item = findItem(user);
    if (!item || !item.id) { toast('لا يمكن تعديل هذا الحساب', 'err'); return; }
    const ok = await runAction(async () => {
      const meta = {
        fullName: form.fullName,
        scriptTail: item.scriptTail || '',
        price: form.price,
        tower: form.tower,
        expiry: form.expiry,
        gps: item.gps,
        phone: form.phone,
        routerPort: item.routerPort || '80',
        paidAt: item.paidAt
      };
      saveUserMeta(user, meta);
      const params = {
        '.id': item.id,
        profile: form.profile || item.profile,
        'caller-id': form.boundMac ? up(form.boundMac) : '',
        comment: composeComment(meta)
      };
      if (form.password) params.password = form.password;
      await must('/ppp/secret/set', params);
      S.modal = null;
      toast(`تم حفظ تعديلات ${user} ✓`, 'ok');
    });
    if (ok) await refresh(true);
  }

  async function addNewSubscriber(form) {
    const uname = String(form.name || '').trim();
    const pwd = String(form.password || '').trim();
    if (!uname || !pwd) { toast('أدخل اسم المستخدم وكلمة المرور', 'err'); return; }
    const ok = await runAction(async () => {
      const meta = {
        fullName: form.fullName,
        price: form.price,
        tower: form.tower,
        expiry: form.expiry,
        phone: form.phone,
        routerPort: '80',
        gps: '',
        paidAt: '',
        createdAt: Date.now()
      };
      await must('/ppp/secret/add', {
        name: uname,
        password: pwd,
        service: 'pppoe',
        profile: form.profile || 'default',
        comment: composeComment(meta)
      });
      saveUserMeta(uname, meta);
      const statusMap = readScopedJSON('nova_pppoe_status_v1', {});
      statusMap[uname] = Object.assign({}, statusMap[uname] || {}, { everOnline: false, offlineSince: 0, createdAt: meta.createdAt });
      writeScopedJSON('nova_pppoe_status_v1', statusMap);
      S.modal = null;
      toast(`تم إنشاء حساب ${uname} بنجاح ✓`, 'ok');
    });
    if (ok) await refresh(true);
  }

  async function deleteSubscriber(user) {
    const item = findItem(user);
    if (!item || !item.id) { toast('لا يوجد حساب PPPoE قابل للحذف على الراوتر', 'err'); return; }
    const ok = await runAction(async () => {
      if (item.activeId) await must('/ppp/active/remove', { '.id': item.activeId });
      await must('/ppp/secret/remove', { '.id': item.id });
      const check = await must('/ppp/secret/print', { '.proplist': 'name' }, 20000);
      if (check.some((row) => String(row.name || '') === user)) throw new Error('ما زال الحساب ظاهراً في الراوتر بعد طلب الحذف');
      const meta = getMetaMap();
      delete meta[user];
      writeJSON(LS_META, meta);
      const statuses = readScopedJSON('nova_pppoe_status_v1', {});
      delete statuses[user];
      writeScopedJSON('nova_pppoe_status_v1', statuses);
      S.modal = null; S.sheetUser = null; S.detailUser = null;
      toast('تم حذف الحساب من الراوتر ✓', 'ok');
    });
    if (ok) await refresh(true);
  }

  function saveTower(form) {
    const name = String(form.name || '').trim().replace(/[;#]/g, ' ');
    if (!name) { toast('اكتب اسم البرج أولاً', 'err'); return; }
    const rows = getTowerRegistry();
    if (rows.some((x) => x.name.toLowerCase() === name.toLowerCase())) { toast('هذا البرج مسجل مسبقاً', 'err'); return; }
    rows.push({ name, area: String(form.area || '').trim(), note: String(form.note || '').trim(), createdAt: Date.now() });
    if (!writeScopedJSON('nova_pppoe_towers_v1', rows)) { toast('تعذر حفظ البرج على هذا الهاتف', 'err'); return; }
    S.modal = null;
    rebuildItems(); renderAll();
    toast('تمت إضافة البرج إلى قائمة البرودباند ✓', 'ok');
  }

  function buildWhatsAppText(item, kind) {
    const title = item.fullName || item.name;
    if (kind === 'receipt') {
      return [
        '✅ *إيصال تجديد اشتراك الإنترنت*',
        `المشترك: ${title} (${item.name})`,
        `الباقة: ${item.profile}`,
        item.price ? `المبلغ المستلم: ${item.price}$` : '',
        item.expiry ? `صالح لغاية: ${item.expiry}` : '',
        'شكراً لثقتكم بنا 🌟'
      ].filter(Boolean).join('\n');
    }
    return [
      `👋 مرحباً ${title}`,
      `تذكير باشتراك الإنترنت للحساب (${item.name}) — باقة ${item.profile}.`,
      item.expiry ? `تاريخ الاستحقاق: ${item.expiry}` : '',
      item.price ? `قيمة الاشتراك: ${item.price}$` : '',
      'يرجى التجديد لضمان استمرار الخدمة بدون انقطاع.'
    ].filter(Boolean).join('\n');
  }

  function openExternalUrl(url) {
    const target = String(url || '').trim();
    if (!/^https?:\/\//i.test(target)) {
      toast('الرابط غير صالح أو غير مدعوم', 'err');
      return false;
    }

    const nativeBridge = w.NA || w.Android;
    try {
      if (nativeBridge && typeof nativeBridge.openExternal === 'function') {
        if (nativeBridge.openExternal(target) === true) return true;
      } else if (nativeBridge && typeof nativeBridge.openUrl === 'function') {
        nativeBridge.openUrl(target);
        return true;
      }
    } catch (_) {}

    try {
      const link = d.createElement('a');
      link.href = target;
      link.target = '_blank';
      link.rel = 'noopener';
      link.style.display = 'none';
      d.body.appendChild(link);
      link.click();
      link.remove();
    } catch (_) {}

    let opened = false;
    try { opened = !!w.open(target, '_blank'); } catch (_) {}
    if (!opened) {
      copyText(target).then((ok) => {
        toast(ok ? 'تعذر فتح الرابط؛ تم نسخه للحافظة' : 'تعذر فتح الرابط ونسخه', 'err');
      });
      return false;
    }
    return true;
  }

  function sendWhatsApp(item, kind) {
    const text = buildWhatsAppText(item, kind);
    const digits = String(item.phone || '').replace(/[^\d]/g, '');
    if (digits.length >= 8) {
      const url = `https://wa.me/${digits}?text=${encodeURIComponent(text)}`;
      openExternalUrl(url);
    } else {
      copyText(text).then((ok) => toast(ok ? 'تم نسخ رسالة الواتساب ✓' : 'تعذر النسخ', ok ? 'ok' : 'err'));
    }
  }

  /* -------------------- الفلترة والترتيب -------------------- */
  function getFilteredItems() {
    const needle = S.search.trim().toLowerCase();
    let list = S.items.filter((x) => {
      if (S.towerFilter && x.tower !== S.towerFilter) return false;
      if (S.filter === 'online' && !x.online) return false;
      if (S.filter === 'offline' && x.status !== 'offline') return false;
      if (S.filter === 'new' && x.status !== 'new') return false;
      if (S.filter === 'expired' && x.expState.key !== 'expired' && x.expState.key !== 'soon') return false;
      if (S.filter === 'disabled' && !x.disabled) return false;
      if (S.filter === 'turbo' && !x.turbo) return false;
      if (needle) {
        const hay = `${x.name} ${x.fullName} ${x.ip} ${x.mac} ${x.tower} ${x.profile}`.toLowerCase();
        if (!hay.includes(needle)) return false;
      }
      return true;
    });

    if (S.filter === 'top') {
      list = list.slice().sort((a, b) => (b.dlBps - a.dlBps) || (Number(b.online) - Number(a.online)));
    } else {
      list = list.slice().sort((a, b) => {
        if (a.online !== b.online) return a.online ? -1 : 1;
        if (b.dlBps !== a.dlBps) return b.dlBps - a.dlBps;
        return a.name.localeCompare(b.name, 'ar');
      });
    }
    return list;
  }

  /* -------------------- التصميم الفاخر والبسيط (60fps WebView) -------------------- */
  const CSS = `
#nppp-root {
  color-scheme:dark;
  --bg:#05070C;--sf:#0D111B;--sf2:#131A29;--ln:rgba(255,255,255,.075);
  --tx:#F8FAFC;--mu:#94A3B8;--dim:#64748B;--g1:#F3D677;--g2:#D4AF37;--g3:#A67F1B;
  --ok:#22C55E;--wn:#F59E0B;--er:#EF4444;--bl:#38BDF8;
  position:fixed;inset:0;z-index:2147483000;display:flex;flex-direction:column;
  background:radial-gradient(560px 300px at 50% -8%,rgba(212,175,55,.11),transparent 65%),#05070C;
  color:var(--tx);direction:rtl;text-align:right;font:13.5px/1.5 -apple-system,BlinkMacSystemFont,"Segoe UI","Noto Sans Arabic",system-ui,sans-serif;
  padding-bottom:env(safe-area-inset-bottom,0px);overflow:hidden;-webkit-user-select:none;user-select:none
}
#nppp-root[hidden], #nppp-root [hidden] {display:none!important}
#nppp-root * {box-sizing:border-box;margin:0;-webkit-tap-highlight-color:transparent;scrollbar-width:none}
#nppp-root ::-webkit-scrollbar {display:none}
#nppp-root button, #nppp-root input, #nppp-root select {font:inherit;color:inherit}
#nppp-root button {border:0;background:none;cursor:pointer;transition:transform .14s ease,opacity .14s ease,border-color .14s ease}
#nppp-root button:active {transform:scale(.965)}
#nppp-root button:disabled {opacity:.4;cursor:not-allowed}
#nppp-root input, #nppp-root select {-webkit-user-select:text;user-select:text;color-scheme:dark}
#nppp-root .nppp-btn-gold {background:linear-gradient(135deg,#FFF0A8 0%,#E5BD4D 42%,#A67F1B 100%);color:#090C12;border:1px solid rgba(255,226,143,.72);box-shadow:0 7px 22px rgba(212,175,55,.28),inset 0 1px 0 rgba(255,255,255,.55)}
#nppp-root .nppp-btn-ghost {background:rgba(255,255,255,.065);border:1px solid rgba(226,232,240,.34);color:#F1F5F9;box-shadow:inset 0 1px 0 rgba(255,255,255,.08)}
#nppp-root bdi {unicode-bidi:isolate;font-variant-numeric:tabular-nums}
#nppp-root .num {font-variant-numeric:tabular-nums;direction:ltr;display:inline-block}

/* Sticky Luxury Header */
#nppp-root .nppp-top {flex:none;padding:calc(10px + env(safe-area-inset-top,0px)) 12px 9px;
  background:rgba(5,7,12,.92);backdrop-filter:blur(16px);-webkit-backdrop-filter:blur(16px);
  border-bottom:1px solid rgba(212,175,55,.16);z-index:2}
#nppp-root .nppp-bar {display:flex;align-items:center;justify-content:space-between;gap:8px;margin-bottom:9px}
#nppp-root .nppp-brand {display:flex;align-items:center;gap:9px;min-width:0}
#nppp-root .nppp-logo {width:34px;height:34px;border-radius:11px;display:grid;place-items:center;flex:none;
  background:linear-gradient(135deg,rgba(243,214,119,.2),rgba(166,127,27,.07));
  border:1px solid rgba(243,214,119,.35);color:var(--g1);font-weight:900;font-size:15px}
#nppp-root .nppp-h1 {font-size:17px;font-weight:800;color:var(--g1);line-height:1.15}
#nppp-root .nppp-hsub {font-size:11px;color:var(--mu)}
#nppp-root .nppp-acts {display:flex;align-items:center;gap:6px}
#nppp-root .nppp-ico {height:34px;min-width:34px;padding:0 9px;border-radius:11px;background:#111725;
  border:1px solid var(--ln);color:#E2E8F0;display:inline-flex;align-items:center;justify-content:center;gap:4px;font-size:13px;font-weight:800}
#nppp-root .nppp-ico.gold {background:linear-gradient(135deg,#E5C45A,#A67F1B);color:#090C12;border-color:var(--g1);font-size:12px}

/* 4-tile Stats */
#nppp-root .nppp-stats {display:grid;grid-template-columns:repeat(4,1fr);gap:6px;margin-bottom:9px}
#nppp-root .nppp-st {background:linear-gradient(160deg,#121826,#0D111B);border:1px solid var(--ln);border-radius:12px;padding:6px 4px;text-align:center}
#nppp-root .nppp-st b {display:block;font-size:15px;font-weight:900;font-variant-numeric:tabular-nums;line-height:1.2}
#nppp-root .nppp-st span {font-size:10px;color:var(--mu)}
#nppp-root .nppp-st.ok b {color:var(--ok)}.nppp-st.er b{color:var(--er)}.nppp-st.gd b{color:var(--g1)}

/* Search Row */
#nppp-root .nppp-srow {display:flex;gap:6px;margin-bottom:8px}
#nppp-root .nppp-search {flex:1;height:39px;border-radius:12px;background:#090D16;border:1px solid rgba(255,255,255,.1);
  padding:0 12px;color:#FFF;font-size:13px;outline:none}
#nppp-root .nppp-search:focus {border-color:var(--g2)}
#nppp-root .nppp-search::placeholder {color:var(--dim)}
#nppp-root .nppp-livebtn {height:39px;padding:0 11px;border-radius:12px;background:rgba(212,175,55,.11);
  border:1px solid rgba(212,175,55,.32);color:var(--g1);font-size:11.5px;font-weight:800;white-space:nowrap}

/* Filter Pills */
#nppp-root .nppp-pills {display:flex;gap:6px;overflow-x:auto;padding-bottom:2px}
#nppp-root .nppp-pill {flex:none;padding:5px 11px;border-radius:999px;background:rgba(255,255,255,.04);
  border:1px solid var(--ln);color:var(--mu);font-size:11.5px;font-weight:700}
#nppp-root .nppp-pill.on {background:linear-gradient(135deg,#E5C45A,#A67F1B);border-color:var(--g1);color:#090C12;font-weight:800}
#nppp-root .nppp-towers {margin-top:6px}
#nppp-root .nppp-tpill {flex:none;padding:4px 10px;border-radius:999px;background:rgba(56,189,248,.07);
  border:1px solid rgba(56,189,248,.22);color:#93C5FD;font-size:11px;font-weight:700}
#nppp-root .nppp-tpill.on {background:#38BDF8;border-color:#7DD3FC;color:#07131D;font-weight:800}

/* List (60fps, opaque cards) */
#nppp-root .nppp-body {flex:1;overflow-y:auto;padding:10px 12px calc(22px + env(safe-area-inset-bottom,0px));-webkit-overflow-scrolling:touch}
#nppp-root .nppp-card {position:relative;display:flex;align-items:center;gap:10px;padding:11px 13px 11px 10px;
  margin-bottom:8px;border-radius:16px;background:linear-gradient(160deg,#121826,#0D111B);
  border:1px solid var(--ln);box-shadow:inset 0 1px 0 rgba(255,255,255,.05);overflow:hidden}
#nppp-root .nppp-card::before {content:'';position:absolute;top:0;bottom:0;inset-inline-start:0;width:3.5px;background:#475569}
#nppp-root .nppp-card.on::before {background:var(--ok)}
#nppp-root .nppp-card.exp::before {background:var(--er)}
#nppp-root .nppp-card.dis::before {background:#991B1B}
#nppp-root .nppp-card.trb::before {background:var(--bl)}
#nppp-root .nppp-card.state-online::before {background:#22C55E;box-shadow:0 0 12px rgba(34,197,94,.35)}
#nppp-root .nppp-card.state-offline::before {background:#EF4444;box-shadow:0 0 12px rgba(239,68,68,.28)}
#nppp-root .nppp-card.state-disabled::before {background:#64748B}
#nppp-root .nppp-card.state-new::before {background:#FACC15;box-shadow:0 0 12px rgba(250,204,21,.28)}
#nppp-root .nppp-dot.online {background:#22C55E;box-shadow:0 0 8px rgba(34,197,94,.65)}
#nppp-root .nppp-dot.offline {background:#EF4444;box-shadow:0 0 8px rgba(239,68,68,.55)}
#nppp-root .nppp-dot.disabled {background:#64748B}
#nppp-root .nppp-dot.new {background:#FACC15;box-shadow:0 0 8px rgba(250,204,21,.55)}
#nppp-root .nppp-tag.state-online {color:#4ADE80;background:rgba(34,197,94,.12);border-color:rgba(34,197,94,.28)}
#nppp-root .nppp-tag.state-offline {color:#FCA5A5;background:rgba(239,68,68,.13);border-color:rgba(239,68,68,.3)}
#nppp-root .nppp-tag.state-disabled {color:#CBD5E1;background:rgba(100,116,139,.16);border-color:rgba(148,163,184,.25)}
#nppp-root .nppp-tag.state-new {color:#FDE047;background:rgba(250,204,21,.12);border-color:rgba(250,204,21,.28)}
#nppp-root .nppp-tpill.alarm {border-color:#EF4444;background:rgba(239,68,68,.13);color:#FCA5A5}
#nppp-root .nppp-delete-account {margin-top:12px;background:rgba(239,68,68,.12);border:1px solid rgba(239,68,68,.42);color:#FCA5A5}

#nppp-root .nppp-cmain {flex:1;min-width:0;cursor:pointer}
#nppp-root .nppp-crow1 {display:flex;align-items:center;gap:6px;min-width:0}
#nppp-root .nppp-dot {width:7px;height:7px;border-radius:50%;background:#475569;flex:none}
#nppp-root .nppp-dot.on {background:var(--ok);box-shadow:0 0 8px rgba(34,197,94,.65)}
#nppp-root .nppp-user {font-size:14.5px;font-weight:900;color:#FFF;flex:none}
#nppp-root .nppp-name {font-size:12px;color:#CBD5E1;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;min-width:0}

#nppp-root .nppp-tags {display:flex;flex-wrap:wrap;gap:5px;margin-top:6px}
#nppp-root .nppp-tag {display:inline-flex;align-items:center;gap:3px;padding:2px 7px;border-radius:999px;
  background:rgba(255,255,255,.045);border:1px solid rgba(255,255,255,.07);font-size:10.5px;color:#CBD5E1;font-weight:700}
#nppp-root .nppp-tag.gold {background:rgba(212,175,55,.12);border-color:rgba(212,175,55,.28);color:var(--g1)}
#nppp-root .nppp-tag.ok {background:rgba(34,197,94,.12);border-color:rgba(34,197,94,.28);color:#4ADE80}
#nppp-root .nppp-tag.warn {background:rgba(245,158,11,.13);border-color:rgba(245,158,11,.3);color:#FBBF24}
#nppp-root .nppp-tag.err {background:rgba(239,68,68,.14);border-color:rgba(239,68,68,.32);color:#FCA5A5}
#nppp-root .nppp-tag.sky {background:rgba(56,189,248,.12);border-color:rgba(56,189,248,.28);color:#7DD3FC}

/* Speed Gauge + Action */
#nppp-root .nppp-cside {flex:none;display:flex;align-items:center;gap:6px}
#nppp-root .nppp-ringwrap {display:flex;flex-direction:column;align-items:center;width:50px;cursor:pointer}
#nppp-root .nppp-ring {position:relative;width:44px;height:44px}
#nppp-root .nppp-ring svg {width:100%;height:100%;transform:rotate(-90deg)}
#nppp-root .nppp-ring circle {fill:none;stroke-width:3.8}
#nppp-root .nppp-ring .trk {stroke:rgba(255,255,255,.08)}
#nppp-root .nppp-ring .arc {stroke-linecap:round;stroke-dasharray:${RING_C};transition:stroke-dashoffset .4s ease}
#nppp-root .nppp-rtxt {position:absolute;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center;line-height:1;direction:ltr}
#nppp-root .nppp-rtxt b {font-size:10.5px;font-weight:900;color:#FFF}
#nppp-root .nppp-rtxt small {font-size:7.5px;color:var(--mu);margin-top:1px}
#nppp-root .nppp-ul {font-size:9px;color:var(--dim);margin-top:2px;direction:ltr;font-variant-numeric:tabular-nums}
#nppp-root .nppp-more {width:32px;height:36px;border-radius:10px;background:rgba(255,255,255,.04);border:1px solid var(--ln);
  color:var(--mu);font-size:16px;display:grid;place-items:center}

#nppp-root .nppp-box {background:var(--sf);border:1px dashed var(--ln);border-radius:16px;padding:18px;text-align:center;color:var(--mu);margin-top:8px;font-size:12.5px}
#nppp-root .nppp-box.err {border-style:solid;border-color:rgba(239,68,68,.4);background:rgba(239,68,68,.08);color:#FCA5A5}

/* Bottom Sheets & Modals */
#nppp-root .nppp-ov {position:fixed;inset:0;z-index:2147483010;background:rgba(0,0,0,.74);backdrop-filter:blur(8px);
  -webkit-backdrop-filter:blur(8px);display:flex;align-items:flex-end;justify-content:center}
#nppp-root .nppp-sh {width:100%;max-width:560px;max-height:88vh;overflow-y:auto;background:linear-gradient(180deg,#121826,#090D16);
  border-top:1.5px solid rgba(212,175,55,.42);border-radius:22px 22px 0 0;
  padding:12px 15px calc(18px + env(safe-area-inset-bottom,0px));box-shadow:0 -18px 46px rgba(0,0,0,.72)}
#nppp-root .nppp-grab {width:40px;height:4px;border-radius:99px;background:rgba(255,255,255,.18);margin:0 auto 12px}
#nppp-root .nppp-sh-head {display:flex;align-items:flex-start;justify-content:space-between;gap:10px;margin-bottom:12px}
#nppp-root .nppp-sh-title {font-size:17px;font-weight:900;color:#FFF}
#nppp-root .nppp-sh-meta {font-size:11.5px;color:var(--mu);margin-top:3px;display:flex;flex-wrap:wrap;gap:6px;align-items:center}

#nppp-root .nppp-btn {width:100%;min-height:43px;padding:10px 14px;border-radius:13px;font-size:13px;font-weight:800;
  display:inline-flex;align-items:center;justify-content:center;gap:7px;margin-bottom:8px}
#nppp-root .nppp-btn-gold {background:linear-gradient(135deg,#F0D06B,#A67F1B);color:#090C12;box-shadow:0 6px 18px rgba(212,175,55,.2)}
#nppp-root .nppp-btn-ok {background:linear-gradient(135deg,#22C55E,#15803D);color:#041E0E}
#nppp-root .nppp-btn-red {background:linear-gradient(135deg,#DC2626,#991B1B);color:#FFF}
#nppp-root .nppp-btn-ghost {background:rgba(255,255,255,.05);border:1px solid var(--ln);color:#E2E8F0}
#nppp-root .nppp-btn-sm {width:auto;min-height:34px;padding:6px 12px;font-size:12px;margin:0}

#nppp-root .nppp-sec {font-size:11.5px;font-weight:800;color:var(--g1);margin:10px 2px 7px}
#nppp-root .nppp-grid2 {display:grid;grid-template-columns:1fr 1fr;gap:8px;margin-bottom:6px}
#nppp-root .nppp-grid4 {display:grid;grid-template-columns:repeat(4,1fr);gap:6px;margin-bottom:4px}
#nppp-root .nppp-tile {background:rgba(255,255,255,.04);border:1px solid var(--ln);border-radius:14px;padding:11px 6px;
  display:flex;flex-direction:column;align-items:center;justify-content:center;gap:4px;text-align:center}
#nppp-root .nppp-tile strong {font-size:12px;color:#F1F5F9}
#nppp-root .nppp-tile small {font-size:10px;color:var(--mu)}
#nppp-root .nppp-tile.danger {border-color:rgba(239,68,68,.35);background:rgba(239,68,68,.07)}
#nppp-root .nppp-tile.turbo {border-color:rgba(56,189,248,.4);background:rgba(56,189,248,.1)}
#nppp-root .nppp-util {background:rgba(255,255,255,.04);border:1px solid var(--ln);border-radius:12px;padding:9px 4px;
  display:flex;flex-direction:column;align-items:center;gap:3px;font-size:11px;font-weight:700;color:#CBD5E1}
#nppp-root .nppp-util span {font-size:16px;line-height:1}

/* Forms & Info Grid */
#nppp-root .nppp-field {margin-bottom:9px}
#nppp-root .nppp-field label {display:block;font-size:11px;color:var(--mu);margin-bottom:4px;font-weight:700}
#nppp-root .nppp-in {width:100%;height:40px;border-radius:11px;background:#070A12;border:1px solid rgba(255,255,255,.12);
  padding:0 11px;color:#FFF;font-size:13px;outline:none}
#nppp-root .nppp-in:focus {border-color:var(--g2)}
#nppp-root .nppp-info {display:grid;grid-template-columns:1fr 1fr;gap:6px;margin-bottom:10px}
#nppp-root .nppp-info>div {padding:8px 10px;border-radius:12px;background:rgba(255,255,255,.03);border:1px solid var(--ln);min-width:0}
#nppp-root .nppp-info dt {font-size:10px;color:var(--dim)}
#nppp-root .nppp-info dd {font-size:12px;color:#FFF;font-weight:700;margin-top:2px;overflow-wrap:anywhere}
#nppp-root .nppp-kv {display:flex;justify-content:space-between;align-items:center;gap:8px;padding:8px 0;
  border-bottom:1px solid rgba(255,255,255,.06);font-size:12px}
#nppp-root .nppp-kv:last-child {border-bottom:0}

/* Ping Stats */
#nppp-root .nppp-pingbox {display:grid;grid-template-columns:repeat(4,1fr);gap:6px;margin:10px 0}
#nppp-root .nppp-pstat {background:#090D16;border:1px solid var(--ln);border-radius:11px;padding:8px 4px;text-align:center}
#nppp-root .nppp-pstat b {display:block;font-size:14.5px;color:var(--g1);font-variant-numeric:tabular-nums}
#nppp-root .nppp-pstat span {font-size:10px;color:var(--mu)}

/* Toast */
#nppp-root .nppp-toast {position:fixed;bottom:calc(20px + env(safe-area-inset-bottom,0px));left:50%;transform:translate(-50%,16px);
  z-index:2147483020;padding:10px 16px;border-radius:999px;font-size:12px;font-weight:800;max-width:90vw;
  text-align:center;box-shadow:0 10px 28px rgba(0,0,0,.65);pointer-events:none;opacity:0;transition:opacity .2s,transform .2s}
#nppp-root .nppp-toast.show {opacity:1;transform:translate(-50%,0)}
#nppp-root .nppp-toast.ok {background:#14532D;color:#DCFCE7;border:1px solid #22C55E}
#nppp-root .nppp-toast.bad {background:#7F1D1D;color:#FEE2E2;border:1px solid #EF4444}

/* Clear inactive controls + refined mobile sizing */
#nppp-root .nppp-ico:not(.gold),
#nppp-root .nppp-livebtn,
#nppp-root .nppp-pill:not(.on),
#nppp-root .nppp-tpill:not(.on),
#nppp-root .nppp-more {
  background:#141B2B !important;
  border:1px solid rgba(255,255,255,0.16) !important;
  color:#F1F5F9 !important;
}
#nppp-root .nppp-h1{font-size:19px;font-weight:900}
#nppp-root .nppp-ico{height:40px;min-width:40px;font-size:16px}
#nppp-root .nppp-ico.gold{font-size:16px}
#nppp-root .nppp-st b{display:block !important;font-size:18px;font-weight:900;line-height:1.25;margin-bottom:2px;direction:ltr}
#nppp-root .nppp-st .num{display:block !important}
#nppp-root .nppp-st span{font-size:11.5px;color:#CBD5E1}
#nppp-root .nppp-search,#nppp-root .nppp-livebtn{height:44px;font-size:14px}
#nppp-root .nppp-pill,#nppp-root .nppp-tpill{padding:7px 14px;font-size:12.5px;font-weight:800}
#nppp-root .nppp-card{padding:14px 15px 14px 12px;margin-bottom:10px}
#nppp-root .nppp-user{font-size:16.5px;font-weight:900;color:#FFFFFF}
#nppp-root .nppp-name{font-size:14px;color:#E2E8F0}
#nppp-root .nppp-tag{padding:3px 10px;font-size:12px;font-weight:800}
#nppp-root .nppp-ringwrap{width:60px}
#nppp-root .nppp-ring{width:54px;height:54px}
#nppp-root .nppp-ring circle{stroke-width:4.8}
#nppp-root .nppp-rtxt b{font-size:12.5px;font-weight:900}
#nppp-root .nppp-rtxt small{font-size:8.5px}
#nppp-root .nppp-ul{font-size:10.5px;color:#CBD5E1}
#nppp-root .nppp-more{width:36px;height:42px;font-size:18px}
`;

  const SHELL = `
    <header class="nppp-top">
      <div class="nppp-bar">
        <div class="nppp-brand">
          <div class="nppp-logo">N</div>
          <div>
            <div class="nppp-h1">البرودباند</div>
            <div class="nppp-hsub" id="nppp-sub">جاري الاتصال...</div>
          </div>
        </div>
        <div class="nppp-acts">
          <button type="button" class="nppp-ico" data-act="cashbox" title="صندوق التحصيل">💰</button>
          <button type="button" class="nppp-ico" data-act="add-tower" title="إضافة برج مشتركين">＋ برج</button>
          <button type="button" class="nppp-ico gold" data-act="open-add">+ جديد</button>
          <button type="button" class="nppp-ico" id="nppp-ref-btn" data-act="refresh" title="تحديث">↻</button>
          <button type="button" class="nppp-ico" data-act="close" aria-label="إغلاق">×</button>
        </div>
      </div>
      <div class="nppp-stats" id="nppp-stats"></div>
      <div class="nppp-srow">
        <input id="nppp-q" class="nppp-search" type="search" autocomplete="off" placeholder="ابحث بالاسم، اليوزر، الآيبي، الماك أو البرج...">
        <button type="button" class="nppp-livebtn" id="nppp-live-btn" data-act="live">⚡ سرعة</button>
      </div>
      <div class="nppp-pills" id="nppp-filters"></div>
      <div class="nppp-pills nppp-towers" id="nppp-towers" hidden></div>
    </header>
    <main class="nppp-body" id="nppp-list"></main>
    <div id="nppp-sheet-host"></div>
    <div id="nppp-detail-host"></div>
    <div id="nppp-modal-host"></div>
    <div class="nppp-toast" id="nppp-toast" role="status"></div>
  `;

  /* -------------------- تحديث جزئي ذكي للواجهة (بدون كسر البحث أو التمرير) -------------------- */
  function syncBusyUI() {
    const refBtn = q('#nppp-ref-btn');
    const liveBtn = q('#nppp-live-btn');
    if (refBtn) refBtn.disabled = S.busy;
    if (liveBtn) {
      liveBtn.disabled = S.busy || S.measuring;
      liveBtn.textContent = S.measuring ? 'جاري القياس...' : '⚡ سرعة';
    }
  }

  function renderStats() {
    const subEl = q('#nppp-sub');
    const stEl = q('#nppp-stats');
    if (!stEl) return;
    const onlineCnt = S.items.filter((x) => x.online).length;
    const offlineCnt = S.items.filter((x) => x.status === 'offline').length;
    const expiredCnt = S.items.filter((x) => x.expState.key === 'expired').length;
    const totalSpeedTxt = (S.totalDlBps / 1000000).toFixed(1) + 'M';

    if (subEl) {
      subEl.textContent = S.loaded
        ? `الإجمالي: ${S.items.length}${S.towerFilter ? ' • برج ' + S.towerFilter : ''}`
        : 'جاري قراءة المشتركين...';
    }
    stEl.innerHTML = `
      <div class="nppp-st ok"><b>${onlineCnt}</b><span>متصل</span></div>
      <div class="nppp-st"><b>${offlineCnt}</b><span>مقطوع</span></div>
      <div class="nppp-st er"><b>${expiredCnt}</b><span>منتهي</span></div>
      <div class="nppp-st gd"><b class="num" id="nppp-live-total">${esc(totalSpeedTxt)}</b><span>السحب الحي</span></div>`;
  }

  function renderFilters() {
    const fEl = q('#nppp-filters');
    const tEl = q('#nppp-towers');
    if (!fEl || !tEl) return;
    const onlineCnt = S.items.filter((x) => x.online).length;
    const offlineCnt = S.items.filter((x) => x.status === 'offline').length;
    const newCnt = S.items.filter((x) => x.status === 'new').length;
    const expiredCnt = S.items.filter((x) => x.expState.key === 'expired' || x.expState.key === 'soon').length;
    const disabledCnt = S.items.filter((x) => x.disabled).length;
    const turboCnt = S.items.filter((x) => Boolean(x.turbo)).length;

    const pills = [
      ['all', `الكل (${S.items.length})`],
      ['online', `متصل (${onlineCnt})`],
      ['offline', `مقطوع (${offlineCnt})`],
      ['new', `جديد لم يتصل (${newCnt})`],
      ['expired', `منتهي (${expiredCnt})`],
      ['top', 'أعلى سحب']
    ];
    if (turboCnt) pills.push(['turbo', `تيربو (${turboCnt})`]);
    if (disabledCnt) pills.push(['disabled', `معطّل (${disabledCnt})`]);

    fEl.innerHTML = pills.map(([k, lbl]) =>
      `<button type="button" class="nppp-pill ${S.filter === k ? 'on' : ''}" data-act="flt" data-f="${k}">${lbl}</button>`
    ).join('');

    if (S.towers.length) {
      tEl.hidden = false;
      tEl.innerHTML = `<button type="button" class="nppp-tpill ${!S.towerFilter ? 'on' : ''}" data-act="twr" data-t="">كل الأبراج</button>` +
        S.towers.map((t) => {
          const base = Math.max(1, t.online + t.offline);
          const alarm = t.offline >= 2 && t.offline / base >= .4;
          return `<button type="button" class="nppp-tpill ${alarm ? 'alarm' : ''} ${S.towerFilter === t.name ? 'on' : ''}" data-act="twr" data-t="${esc(t.name)}">📡 <bdi>${esc(t.name)}</bdi> • ${t.online}/${t.count} ${alarm ? '⚠ انقطاع جماعي محتمل' : ''}</button>`;
        }).join('');
    } else {
      tEl.hidden = true;
      tEl.innerHTML = '';
    }
  }

  function cardHTML(x) {
    const sp = fmtSpeedParts(x.dlBps);
    const ulSp = fmtSpeedParts(x.ulBps);
    const pct = Math.min(1, x.dlBps / 6000000);
    const offset = (RING_C * (1 - (x.online ? Math.max(0.05, pct) : 0))).toFixed(1);
    const ringCol = x.status === 'online' ? (x.dlBps >= 3500000 ? '#EF4444' : (x.dlBps >= 1500000 ? '#F59E0B' : '#22C55E')) : x.status === 'new' ? '#FACC15' : x.status === 'disabled' ? '#64748B' : '#EF4444';
    const cardCls = 'state-' + x.status + (x.turbo ? ' trb' : '');
    const statusLabel = x.status === 'disabled' ? 'معطّل' : x.status === 'new' ? 'جديد • لم يتصل بعد' : x.status === 'online' ? 'يعمل الآن' : ('مقطوع' + (x.offlineSince ? ' منذ ' + offlineDuration(x.offlineSince) : ' • وقت الفصل غير مسجل'));

    return `
      <article class="nppp-card ${cardCls}">
        <div class="nppp-cmain" data-act="sheet" data-u="${esc(x.name)}">
          <div class="nppp-crow1">
            <span class="nppp-dot ${x.status}"></span>
            <span class="nppp-user"><bdi>${esc(x.name)}</bdi></span>
            ${x.fullName ? `<span class="nppp-name">• ${esc(x.fullName)}</span>` : ''}
          </div>
          <div class="nppp-tags">
            <span class="nppp-tag gold"><bdi>${esc(x.profile)}</bdi></span>
            ${x.tower ? `<span class="nppp-tag sky">📡 <bdi>${esc(x.tower)}</bdi></span>` : ''}
            ${x.price ? `<span class="nppp-tag"><bdi>${esc(x.price)}$</bdi></span>` : ''}
            <span class="nppp-tag state-${x.status}">${esc(statusLabel)}</span>
            ${x.turbo ? `<span class="nppp-tag sky">⚡ <bdi>${esc(x.turbo.maxLimit)}</bdi></span>` : ''}
            ${x.expState.label ? `<span class="nppp-tag ${x.expState.key === 'expired' ? 'err' : (x.expState.key === 'soon' ? 'warn' : 'ok')}"><bdi>${esc(x.expState.label)}</bdi></span>` : ''}
            ${x.online && x.uptimeShort ? `<span class="nppp-tag">⏱ ${esc(x.uptimeShort)}</span>` : ''}
          </div>
        </div>
        <div class="nppp-cside">
          <div class="nppp-ringwrap" data-speed-u="${esc(x.name)}" data-act="${x.online ? 'ping' : 'sheet'}" data-u="${esc(x.name)}" title="${x.online ? 'اضغط لفحص البنج' : 'خيارات'}">
            <div class="nppp-ring">
              <svg viewBox="0 0 44 44">
                <circle class="trk" cx="22" cy="22" r="18"/>
                <circle class="arc" cx="22" cy="22" r="18" style="stroke:${ringCol};stroke-dashoffset:${offset}"/>
              </svg>
              <div class="nppp-rtxt"><b>${esc(sp.val)}</b><small>${esc(sp.unit)}</small></div>
            </div>
            <div class="nppp-ul">↑ ${esc(ulSp.val)}${ulSp.unit === 'Mbps' ? 'M' : 'K'}</div>
          </div>
          <button type="button" class="nppp-more" data-act="sheet" data-u="${esc(x.name)}" aria-label="خيارات">⋮</button>
        </div>
      </article>`;
  }

  function renderList() {
    const el = q('#nppp-list');
    if (!el) return;
    if (S.error) {
      el.innerHTML = `<div class="nppp-box err">${esc(S.error)}<div style="margin-top:10px"><button type="button" class="nppp-btn nppp-btn-gold nppp-btn-sm" data-act="refresh">إعادة المحاولة</button></div></div>`;
      return;
    }
    if (S.loading && !S.loaded) {
      el.innerHTML = `<div class="nppp-box">جاري جلب بيانات المشتركين من الراوتر...</div>`;
      return;
    }
    const filtered = getFilteredItems();
    if (!filtered.length) {
      el.innerHTML = `<div class="nppp-box">لا توجد نتائج مطابقة للبحث أو الفلتر الحالي.</div>`;
      return;
    }
    el.innerHTML = filtered.map(cardHTML).join('');
  }


  const PROOF_BRAND_KEY='nova_pppoe_proof_brand_v1';
  function proofBrand(){try{return localStorage.getItem(PROOF_BRAND_KEY)||'SAIF.NET';}catch(_){return 'SAIF.NET';}}
  function proofStats(rows,count){const a=(rows||[]).filter(x=>x&&x.time!==undefined&&!x.status).map(x=>pingMsFromRouter(x.time)).filter(Number.isFinite),m=(rows||[]).find(x=>x&&(x.sent!==undefined||x.received!==undefined))||{},sent=Math.max(0,num(m.sent)||count),recv=Math.min(sent,m.received!==undefined?num(m.received):a.length);let j=0;for(let i=1;i<a.length;i++)j+=Math.abs(a[i]-a[i-1]);return {loss:sent?Math.round((sent-recv)*100/sent):100,avg:a.length?a.reduce((x,y)=>x+y,0)/a.length:0,jitter:a.length>1?j/(a.length-1):0};}
  async function proofPing(ip,count,interval){if(!ip)return {loss:100,avg:0,jitter:0};let r=await api('/ping',{address:ip,count:String(count),interval},12000);if(!r.ok&&/interval|unknown|invalid|argument|syntax/i.test(r.error||''))r=await api('/ping',{address:ip,count:String(count)},12000);if(!r.ok)throw new Error(r.error||'فشل فحص البنج');return proofStats(r.data,count);}
  function proofRate(p){const m=String(p||'').match(/(\d+(?:\.\d+)?)\s*([kmg])?/i);return m?Number(m[1])*({k:1e3,m:1e6,g:1e9}[(m[2]||'m').toLowerCase()]||1e6):0;}
  function proofVerdict(x,m,c){const pulling=x.dlBps>1000||x.ulBps>1000,cap=proofRate(x.profile);if(m.loss===0&&c.loss===0&&c.avg<=45)return cap&&x.dlBps>=cap*.78?['gold','⚡ السرعة واصلة كاملة لراوترك الآن — يوجد استهلاك عالٍ من أحد الأجهزة داخل المنزل','راجع الأجهزة المتصلة واستهلاكها داخل المنزل.']:['green','✅ خط الشبكة والإنترنت الرئيسي سليمان 100% — المشكلة داخل راوتر المنزل أو ضعف تغطية الواي فاي','افحص تغطية Wi‑Fi وإعدادات الراوتر المنزلي.'];if(x.online&&pulling&&c.loss===100&&m.loss===0)return ['green','✅ الاتصال شغّال والإنترنت الرئيسي سليم — راوترك المنزلي يحجب فحص الاستجابة (ICMP)','قد يحجب الراوتر المنزلي ICMP؛ وهذا لا يعني انقطاع الإنترنت.'];if(m.loss===0&&(c.loss>0||c.avg>45))return ['gold','⚠️ الإنترنت الرئيسي سليم — يوجد تذبذب في الإشارة أو الكيبل الواصل لراوترك ويحتاج فحصاً فنياً','يرجى فحص الكيبل والتوصيلات وجودة الإشارة.'];return ['gold','⚠️ يوجد ضغط مؤقت على خط المصدر الرئيسي وجارٍ المتابعة','نعمل على متابعة جودة المصدر الرئيسي.'];}
  function drawProofCanvas(cv,d){const c=cv.getContext('2d'),W=1080,H=1350;cv.width=W;cv.height=H;const g=c.createLinearGradient(0,0,W,H);g.addColorStop(0,'#070A12');g.addColorStop(1,'#111722');c.fillStyle=g;c.fillRect(0,0,W,H);const glow=c.createRadialGradient(540,0,10,540,0,700);glow.addColorStop(0,'rgba(245,218,130,.2)');glow.addColorStop(1,'rgba(245,218,130,0)');c.fillStyle=glow;c.fillRect(0,0,W,700);const gold=c.createLinearGradient(20,0,1060,1350);gold.addColorStop(0,'#F5DA82');gold.addColorStop(.5,'#D4AF37');gold.addColorStop(1,'#9A7214');c.strokeStyle=gold;c.lineWidth=4;c.strokeRect(24,24,1032,1302);c.lineWidth=1;c.strokeRect(38,38,1004,1274);function t(s,x,y,z,col,align){c.save();c.direction='rtl';c.textAlign=align||'right';c.font='700 '+z+'px sans-serif';c.fillStyle=col||'#F7F1DF';c.fillText(String(s||'—'),x,y);c.restore();}function b(x,y,w,h){c.fillStyle='rgba(255,255,255,.045)';c.strokeStyle='rgba(245,218,130,.28)';c.lineWidth=2;c.beginPath();c.roundRect(x,y,w,h,22);c.fill();c.stroke();}function wrap(s,x,y,max,line,z){c.save();c.direction='rtl';c.textAlign='right';c.font='600 '+z+'px sans-serif';c.fillStyle='#F8F4E8';let row='',n=0;for(const w of String(s||'').split(/\s+/)){const q=row?row+' '+w:w;if(c.measureText(q).width>max&&row){c.fillText(row,x,y+n*line);row=w;if(++n===3)break;}else row=q;}if(row&&n<3)c.fillText(row,x,y+n*line);c.restore();}t(d.brand,540,112,54,'#F5DA82','center');t('شهادة فحص جودة الاتصال',540,166,30,'#F7F1DF','center');t(d.date,540,207,18,'#AEB4C2','center');b(70,240,940,170);t(d.item.fullName||d.item.name,965,292,32,'#F5DA82');t('اسم المستخدم: '+d.item.name,965,335,22);t('الباقة: '+d.item.profile+' • مدة الاتصال: '+(fmtUptime(d.item.uptime)||'غير متصل'),965,375,20,'#C9CDD5');t('الراوتر: '+d.vendor,965,402,18,'#AEB4C2');const dl=fmtSpeedParts(d.item.dlBps),ul=fmtSpeedParts(d.item.ulBps),cards=[[70,435,'الإنترنت الرئيسي',d.main.avg.toFixed(1)+' ms','الفقدان '+d.main.loss+'%'],[550,435,'الخط لراوترك',d.client.loss===100?'يحجب ICMP':d.client.avg.toFixed(1)+' ms','اهتزاز '+d.client.jitter.toFixed(1)+' ms • فقدان '+d.client.loss+'%'],[70,648,'السحب الحي الآن','↓ '+dl.val+' '+dl.unit,'↑ '+ul.val+' '+ul.unit],[550,648,'استقرار الخط',d.flaps+' انقطاع','CPU '+(d.cpu==null?'—':d.cpu+'%')]];cards.forEach(a=>{b(a[0],a[1],460,185);t(a[2],a[0]+420,a[1]+43,22,'#D9BD70');t(a[3],a[0]+420,a[1]+105,35,'#FFF');t(a[4],a[0]+420,a[1]+151,18,'#B9C0CC');});b(70,875,940,290);t('الخلاصة الفنية',965,930,26,d.verdict[0]==='green'?'#54D69A':'#F5DA82');wrap(d.verdict[1],965,990,850,42,25);wrap(d.verdict[2],965,1125,850,35,20);t('تقرير مبني على قراءات الراوتر وقت الفحص • NOVA',540,1295,17,'#8E95A3','center');}
  function proofText(d){return '🛡 شهادة فحص جودة الاتصال — '+d.brand+'\n'+d.date+'\nالمشترك: '+(d.item.fullName||d.item.name)+'\nاليوزر: '+d.item.name+'\nالباقة: '+d.item.profile+'\nالإنترنت الرئيسي: '+d.main.avg.toFixed(1)+'ms • فقدان '+d.main.loss+'%\nالخط للمشترك: '+d.client.avg.toFixed(1)+'ms • اهتزاز '+d.client.jitter.toFixed(1)+'ms • فقدان '+d.client.loss+'%\nالانقطاعات: '+d.flaps+' • CPU: '+(d.cpu==null?'غير متاح':d.cpu+'%')+'\n'+d.verdict[1]+'\n'+d.verdict[2];}
  async function runProof(user){const item=findItem(user);if(!item){toast('تعذر العثور على المشترك','err');return;}stopLiveLoop();while(S.liveInFlight)await sleep(25);S.modal={type:'proof',user,step:0,stepLabel:'تهيئة الفحص',result:null,error:''};renderModal();try{const dta=await withLive(async()=>{S.modal.step=1;S.modal.stepLabel='فحص الخط الواصل للمشترك';renderModal();const client=await proofPing(item.ip,4,'500ms');S.modal.step=2;S.modal.stepLabel='فحص خط الإنترنت الرئيسي';renderModal();const main=await proofPing('8.8.8.8',3,'400ms');S.modal.step=3;S.modal.stepLabel='قراءة حالة السيرفر';renderModal();const rr=await api('/system/resource/print',{},10000),cpu=rr.ok&&rr.data[0]&&rr.data[0]['cpu-load']!==undefined?num(rr.data[0]['cpu-load']):null;S.modal.step=4;S.modal.stepLabel='تجميع السحب الحي والاستقرار';renderModal();const status=readScopedJSON('nova_pppoe_status_v1',{}),fresh=findItem(user)||item;return {item:Object.assign({},fresh),client,main,cpu,flaps:num(status[user]&&status[user].flaps),vendor:vendorOf(fresh.mac),verdict:proofVerdict(fresh,main,client),brand:proofBrand(),date:new Date().toLocaleString('ar',{dateStyle:'full',timeStyle:'medium'})};});if(!S.modal||S.modal.type!=='proof')return;S.modal.result=dta;S.modal.step=5;S.modal.stepLabel='اكتمل الفحص';renderModal();}catch(e){if(S.modal&&S.modal.type==='proof'){S.modal.error=errText(e);renderModal();}}}
  function redrawProof(){if(!S.modal||S.modal.type!=='proof'||!S.modal.result)return;const inp=q('#nppp-proof-brand'),dta=S.modal.result;if(inp){dta.brand=inp.value.trim()||'SAIF.NET';try{localStorage.setItem(PROOF_BRAND_KEY,dta.brand);}catch(_){}}const cv=q('#nppp-proof-canvas');if(cv)drawProofCanvas(cv,dta);}

  function renderSheet() {
    const host = q('#nppp-sheet-host');
    if (!host) return;
    if (!S.sheetUser) { host.innerHTML = ''; return; }
    const x = findItem(S.sheetUser);
    if (!x) { host.innerHTML = ''; S.sheetUser = null; return; }

    const badge = x.status === 'disabled' ? `<span class="nppp-tag state-disabled">معطّل</span>`
      : x.status === 'new' ? `<span class="nppp-tag state-new">جديد • لم يتصل بعد</span>`
      : x.status === 'offline' ? `<span class="nppp-tag state-offline">مقطوع${x.offlineSince ? ' منذ ' + offlineDuration(x.offlineSince) : ''}</span>`
      : (x.expState.key === 'expired' ? `<span class="nppp-tag err">منتهي</span>`
      : (x.expState.key === 'soon' ? `<span class="nppp-tag warn"><bdi>${esc(x.expState.label)}</bdi></span>`
      : `<span class="nppp-tag state-online">متصل</span>`));

    host.innerHTML = `
      <div class="nppp-ov" data-act="close-sheet">
        <div class="nppp-sh" data-stop="1">
          <div class="nppp-grab"></div>
          <div class="nppp-sh-head">
            <div>
              <div class="nppp-sh-title">${esc(x.fullName || x.name)}</div>
              <div class="nppp-sh-meta">
                <bdi class="num">${esc(x.name)}</bdi>
                <span>•</span><bdi>${esc(x.profile)}</bdi>
                ${x.ip ? `<span>•</span><bdi class="num">${esc(x.ip)}</bdi>` : ''}
                ${x.expiry ? `<span>•</span><bdi class="num">${esc(x.expiry)}</bdi>` : ''}
              </div>
            </div>
            ${badge}
          </div>

          <button type="button" class="nppp-btn nppp-btn-ok" data-act="open-pay" data-u="${esc(x.name)}">
            💵 تسجيل الدفع / التمديد
          </button>
          <button type="button" class="nppp-btn nppp-btn-gold" data-act="open-detail" data-u="${esc(x.name)}">
            📋 التفاصيل الكاملة وسجل الدفعات
          </button>

          <div class="nppp-sec">التحكم السريع</div>
          <div class="nppp-grid2">
            <button type="button" class="nppp-tile ${x.turbo ? 'turbo' : ''}" data-act="open-turbo" data-u="${esc(x.name)}">
              <strong>⚡ Turbo Boost</strong>
              <small>${x.turbo ? 'نشط: ' + esc(x.turbo.maxLimit) : 'رفع سرعة مؤقت'}</small>
            </button>
            <button type="button" class="nppp-tile" data-act="open-profile" data-u="${esc(x.name)}">
              <strong>📦 تغيير الباقة</strong>
              <small><bdi>${esc(x.profile)}</bdi></small>
            </button>
            <button type="button" class="nppp-tile" data-act="ping" data-u="${esc(x.name)}" ${!x.online ? 'disabled' : ''}>
              <strong>📡 مختبر البنج</strong>
              <small>${x.online ? 'Ping + Jitter + فقدان' : 'المشترك مقطوع'}</small>
            </button>
            <button type="button" class="nppp-tile danger" data-act="open-cut" data-u="${esc(x.name)}">
              <strong>${x.disabled ? '✅ تفعيل الحساب' : '🔌 قطع / تعطيل'}</strong>
              <small>${x.disabled ? 'إعادة تشغيل الاشتراك' : 'طرد جلسة أو إيقاف'}</small>
            </button>
          </div>

          <div class="nppp-sec">أدوات الفني</div>
          <div class="nppp-grid4">
            <button type="button" class="nppp-util" data-act="open-router" data-u="${esc(x.name)}" ${!x.ip ? 'disabled' : ''}><span>🌐</span>الراوتر</button>
            <button type="button" class="nppp-util" data-act="open-gps" data-u="${esc(x.name)}"><span>📍</span>GPS</button>
            <button type="button" class="nppp-util" data-act="open-edit" data-u="${esc(x.name)}"><span>✏️</span>تعديل</button>
            <button type="button" class="nppp-util" data-act="wa-remind" data-u="${esc(x.name)}"><span>💬</span>واتساب</button>
          </div>
          <button type="button" class="nppp-btn nppp-btn-gold" data-act="open-proof" data-u="${esc(x.name)}" style="font-weight:900;background:linear-gradient(110deg,#F5DA82,#D4AF37,#9A7214);color:#17130A">🛡 بطاقة إثبات البراءة</button>
          <button type="button" class="nppp-btn nppp-btn-red nppp-delete-account" data-act="open-delete" data-u="${esc(x.name)}">🗑 حذف الحساب نهائياً</button>
        </div>
      </div>`;
  }

  function renderDetail() {
    const host = q('#nppp-detail-host');
    if (!host) return;
    if (!S.detailUser) { host.innerHTML = ''; return; }
    const x = findItem(S.detailUser);
    if (!x) { host.innerHTML = ''; S.detailUser = null; return; }

    const payments = getPayments().filter((p) => p.user === x.name).slice(0, 8);
    const dl = fmtSpeedParts(x.dlBps), ul = fmtSpeedParts(x.ulBps);
    const infoPairs = [
      ['الحالة', x.online ? `متصل (${x.uptimeShort})` : (x.disabled ? 'معطّل' : 'مقطوع')],
      ['الباقة', x.profile],
      ['عنوان IP', x.ip || '—'],
      ['عنوان MAC', x.mac ? `${x.mac} (${vendorOf(x.mac)})` : '—'],
      ['البرج', x.tower || 'غير محدد'],
      ['الاشتراك', x.price ? `${x.price}$` : 'غير محدد'],
      ['الانتهاء', x.expiry || 'غير محدد'],
      ['ربط الماك', x.boundMac || 'مفتوح'],
      ['السرعة الحية', `↓ ${dl.val} ${dl.unit} • ↑ ${ul.val} ${ul.unit}`],
      ['استهلاك الجلسة', (x.txTotal || x.rxTotal) ? `↓ ${fmtBytes(x.txTotal)} • ↑ ${fmtBytes(x.rxTotal)}` : '—']
    ];

    host.innerHTML = `
      <div class="nppp-ov" data-act="close-detail">
        <div class="nppp-sh" data-stop="1" style="max-height:92vh">
          <div class="nppp-grab"></div>
          <div class="nppp-sh-head">
            <div>
              <div class="nppp-sh-title">${esc(x.fullName || x.name)}</div>
              <div class="nppp-sh-meta"><bdi class="num">${esc(x.name)}</bdi>${x.phone ? ` • <bdi class="num">${esc(x.phone)}</bdi>` : ''}</div>
            </div>
            <button type="button" class="nppp-ico" data-act="close-detail">×</button>
          </div>

          <dl class="nppp-info">
            ${infoPairs.map(([k, v]) => `<div><dt>${k}</dt><dd><bdi>${esc(v)}</bdi></dd></div>`).join('')}
          </dl>

          <div class="nppp-sec">سجل الدفعات المحلي (${payments.length})</div>
          ${payments.length
            ? payments.map((p) => `<div class="nppp-kv"><span><bdi class="num">${esc(p.date)}</bdi> • حتى <bdi class="num">${esc(p.expiry)}</bdi></span><strong style="color:#4ADE80"><bdi class="num">${esc(p.amount)}$</bdi></strong></div>`).join('')
            : `<div style="font-size:12px;color:var(--mu);padding:6px 0">لا توجد دفعات مسجلة محلياً بعد.</div>`}

          <div class="nppp-grid2" style="margin-top:12px">
            <button type="button" class="nppp-btn nppp-btn-ok" style="margin:0" data-act="wa-receipt" data-u="${esc(x.name)}">إيصال واتساب</button>
            <button type="button" class="nppp-btn nppp-btn-ghost" style="margin:0" data-act="wa-remind" data-u="${esc(x.name)}">تذكير واتساب</button>
          </div>
        </div>
      </div>`;
  }

  function renderModal() {
    const host = q('#nppp-modal-host');
    if (!host) return;
    if (!S.modal) { host.innerHTML = ''; return; }
    const m = S.modal;

    if (m.type === 'proof') {
      host.innerHTML = `
        <div class="nppp-ov" data-act="close-proof"><div class="nppp-sh" data-stop="1" style="max-height:94vh;overflow:auto">
          <div class="nppp-grab"></div><div class="nppp-sh-head"><div><div class="nppp-sh-title">🛡 بطاقة إثبات براءة الشبكة</div><div class="nppp-sh-meta">${esc(m.stepLabel||'جاري الفحص')}</div></div><button class="nppp-ico" data-act="close-proof">×</button></div>
          ${m.error?`<div class="nppp-box err">${esc(m.error)}</div>`:''}
          ${!m.result?`<div class="nppp-box">${['تهيئة الفحص','فحص الخط الواصل للمشترك','فحص خط الإنترنت الرئيسي','قراءة حالة السيرفر','تجميع السحب الحي والاستقرار','اكتمل الفحص'].map((v,i)=>`<div style="padding:7px;color:${i===m.step?'#F5DA82':i<m.step?'#4ADE80':'#89909E'}">${i<m.step?'✓':i===m.step?'◉':'○'} ${v}</div>`).join('')}</div>`: `
          <div class="nppp-field"><label>اسم الشبكة على البطاقة</label><input id="nppp-proof-brand" class="nppp-in" maxlength="32" value="${esc(m.result.brand)}"></div>
          <div style="background:#070A12;border:1px solid #D4AF37;border-radius:14px;padding:5px"><canvas id="nppp-proof-canvas" width="1080" height="1350" style="width:100%;height:auto;display:block"></canvas></div>
          <button class="nppp-btn nppp-btn-gold" data-act="share-proof">📤 إرسال الصورة للواتساب</button>
          <button class="nppp-btn nppp-btn-ghost" data-act="copy-proof">📋 نسخ التقرير كنص</button>
          <button class="nppp-btn nppp-btn-ghost" data-act="rerun-proof" data-u="${esc(m.user)}">🔄 إعادة الفحص</button>`}
          <button class="nppp-btn nppp-btn-ghost" data-act="close-proof">إغلاق</button>
        </div></div>`;
      if(m.result)setTimeout(redrawProof,0);return;
    }

    if (m.type === 'tower') {
      host.innerHTML = `
        <div class="nppp-ov" data-act="close-modal"><div class="nppp-sh" data-stop="1">
          <div class="nppp-grab"></div><div class="nppp-sh-title">＋ إضافة برج مشتركين</div>
          <div class="nppp-box">هذا يسجل اسم البرج لتجميع حسابات PPPoE وربط المشتركين به؛ لا يدّعي فحص جهاز البرج أو إشارته.</div>
          <div class="nppp-field"><label>اسم البرج</label><input id="nppp-tower-name" class="nppp-in" placeholder="مثال: برج الشمال"></div>
          <div class="nppp-field"><label>المنطقة (اختياري)</label><input id="nppp-tower-area" class="nppp-in" placeholder="اسم المنطقة أو القرية"></div>
          <div class="nppp-field"><label>ملاحظة (اختياري)</label><input id="nppp-tower-note" class="nppp-in" placeholder="القطاع أو نوع الربط"></div>
          <button type="button" class="nppp-btn nppp-btn-gold" data-act="submit-tower">حفظ البرج</button>
          <button type="button" class="nppp-btn nppp-btn-ghost" data-act="close-modal">إلغاء</button>
        </div></div>`;
      return;
    }

    if (m.type === 'delete') {
      const x = findItem(m.user);
      if (!x) { host.innerHTML = ''; return; }
      host.innerHTML = `
        <div class="nppp-ov" data-act="close-modal"><div class="nppp-sh" data-stop="1">
          <div class="nppp-grab"></div><div class="nppp-sh-title">تأكيد حذف الحساب</div>
          <div class="nppp-box err">سيُحذف حساب PPPoE <bdi class="num">${esc(x.name)}</bdi> نهائياً من الراوتر، وستُفصل جلسته إن كانت نشطة. سجل الدفعات المحلي سيبقى محفوظاً للمراجعة المحاسبية.</div>
          <button type="button" class="nppp-btn nppp-btn-red" data-act="confirm-delete" data-u="${esc(x.name)}">نعم، احذف الحساب نهائياً</button>
          <button type="button" class="nppp-btn nppp-btn-ghost" data-act="close-modal">تراجع</button>
        </div></div>`;
      return;
    }

    if (m.type === 'ping') {
      const r = m.result;
      host.innerHTML = `
        <div class="nppp-ov" data-act="close-modal">
          <div class="nppp-sh" data-stop="1">
            <div class="nppp-grab"></div>
            <div class="nppp-sh-head">
              <div>
                <div class="nppp-sh-title">مختبر الاستجابة</div>
                <div class="nppp-sh-meta"><bdi class="num">${esc(m.user)}</bdi> • <bdi class="num">${esc(m.ip)}</bdi></div>
              </div>
              <button type="button" class="nppp-ico" data-act="close-modal">×</button>
            </div>
            ${m.loading ? `<div class="nppp-box">جاري إرسال 4 حزم اختبار من الراوتر...</div>` : ''}
            ${m.error ? `<div class="nppp-box err">${esc(m.error)}</div><button type="button" class="nppp-btn nppp-btn-gold" data-act="ping" data-u="${esc(m.user)}">إعادة الفحص</button>` : ''}
            ${r ? `
              <div style="text-align:center;margin-bottom:8px">
                <span class="nppp-tag ${r.quality.cls}" style="font-size:12.5px;padding:4px 12px">${esc(r.quality.label)}</span>
              </div>
              <div class="nppp-pingbox">
                <div class="nppp-pstat"><b>${r.avg}ms</b><span>المتوسط</span></div>
                <div class="nppp-pstat"><b>${r.min}ms</b><span>الأدنى</span></div>
                <div class="nppp-pstat"><b>${r.jitter}ms</b><span>الاهتزاز</span></div>
                <div class="nppp-pstat"><b style="color:${r.loss ? '#F87171' : '#4ADE80'}">${r.loss}%</b><span>الفقدان</span></div>
              </div>
              <div style="font-size:11.5px;color:var(--mu);text-align:center;margin-bottom:10px">
                القراءات: <bdi class="num">${r.timesRaw && r.timesRaw.length ? r.timesRaw.map((t) => esc(t)).join(' • ') : (r.times.length ? r.times.map((t) => t + 'ms').join(' • ') : 'لا توجد استجابة')}</bdi>
              </div>
              <button type="button" class="nppp-btn nppp-btn-gold" data-act="ping" data-u="${esc(m.user)}">إعادة الفحص</button>
            ` : ''}
          </div>
        </div>`;
      return;
    }

    if (m.type === 'pay') {
      const x = findItem(m.user);
      if (!x) { host.innerHTML = ''; return; }
      const payBase = m.payBase || 'expiry';
      const days = Number(m.payDays == null ? 0 : m.payDays);
      const previewExpiry = days > 0 ? addDaysISO(payBase === 'today' ? '' : x.expiry, days) : '';
      host.innerHTML = `
        <div class="nppp-ov" data-act="close-modal"><div class="nppp-sh" data-stop="1">
          <div class="nppp-grab"></div>
          <div class="nppp-sh-title" style="margin-bottom:10px">💵 تسجيل الدفع / التمديد</div>
          <div class="nppp-field"><label>المشترك</label><div style="font-weight:800;color:var(--g1)"><bdi>${esc(x.name)}</bdi>${x.fullName ? ' — ' + esc(x.fullName) : ''}</div></div>
          ${m.error ? `<div class="nppp-box err" id="nppp-pay-error">${esc(m.error)}</div>` : ''}
          <div class="nppp-field"><label>المبلغ المستلم ($)</label><input id="nppp-pay-amt" class="nppp-in" type="number" min="0" step="0.01" value="${esc(m.payAmount != null ? m.payAmount : (x.price || ''))}" placeholder="المبلغ المستلم"></div>
          <div class="nppp-field"><label>عدد أيام التمديد</label>
            <input id="nppp-pay-days" class="nppp-in" type="number" min="0" step="1" inputmode="numeric" value="${esc(String(days))}">
            <div class="nppp-grid2" style="grid-template-columns:repeat(5,minmax(0,1fr));gap:6px;margin-top:8px">
              <button type="button" class="nppp-btn nppp-btn-ghost" style="margin:0;padding:8px 3px" data-act="pay-days" data-days="0">0 (دفع فقط)</button>
              <button type="button" class="nppp-btn nppp-btn-ghost" style="margin:0;padding:8px 3px" data-act="pay-days" data-days="7">7</button>
              <button type="button" class="nppp-btn nppp-btn-ghost" style="margin:0;padding:8px 3px" data-act="pay-days" data-days="15">15</button>
              <button type="button" class="nppp-btn nppp-btn-ghost" style="margin:0;padding:8px 3px" data-act="pay-days" data-days="30">30</button>
              <button type="button" class="nppp-btn nppp-btn-ghost" style="margin:0;padding:8px 3px" data-act="pay-days" data-days="60">60</button>
            </div>
          </div>
          <div id="nppp-pay-base-wrap" ${days > 0 ? '' : 'hidden'}>
            <label style="display:block;margin:6px 0 8px">بداية حساب التمديد</label>
            <div class="nppp-grid2">
              <button type="button" class="nppp-btn ${payBase === 'expiry' ? 'nppp-btn-gold' : 'nppp-btn-ghost'}" style="margin:0" data-act="pay-base" data-base="expiry">فوق الانتهاء الحالي</button>
              <button type="button" class="nppp-btn ${payBase === 'today' ? 'nppp-btn-gold' : 'nppp-btn-ghost'}" style="margin:0" data-act="pay-base" data-base="today">من اليوم</button>
            </div>
          </div>
          <div class="nppp-box" id="nppp-pay-preview" style="margin-top:10px">
            ${days > 0 ? 'تاريخ الانتهاء الجديد: <bdi class="num">' + esc(previewExpiry) + '</bdi>' : 'تسجيل دفع فقط — لن يتغير تاريخ الانتهاء'}
          </div>
          <label style="display:flex;align-items:center;gap:9px;margin:12px 0;color:#E2E8F0;font-size:13px">
            <input id="nppp-pay-enable" type="checkbox" style="width:18px;height:18px;accent-color:#D6B46A"> تفعيل الحساب إن كان معطّلاً
          </label>
          <button type="button" class="nppp-btn nppp-btn-ok" data-act="submit-pay" data-u="${esc(x.name)}">✓ تسجيل الدفع وحفظ التمديد</button>
          <button type="button" class="nppp-btn nppp-btn-ghost" data-act="close-modal">إلغاء</button>
        </div></div>`;
      return;
    }

    if (m.type === 'profile') {
      const x = findItem(m.user);
      if (!x) { host.innerHTML = ''; return; }
      const opts = S.profiles.map((p) => `<option value="${esc(p.name)}" ${p.name === x.profile ? 'selected' : ''}>${esc(p.name)}${p['rate-limit'] ? ' (' + esc(p['rate-limit']) + ')' : ''}</option>`).join('');
      host.innerHTML = `
        <div class="nppp-ov" data-act="close-modal">
          <div class="nppp-sh" data-stop="1">
            <div class="nppp-grab"></div>
            <div class="nppp-sh-title" style="margin-bottom:10px">تغيير باقة <bdi>${esc(x.name)}</bdi></div>
            <div class="nppp-field"><label>الباقة الجديدة</label><select id="nppp-prof-sel" class="nppp-in">${opts || `<option value="${esc(x.profile)}">${esc(x.profile)}</option>`}</select></div>
            <button type="button" class="nppp-btn nppp-btn-gold" data-act="submit-profile" data-u="${esc(x.name)}" data-kick="1">حفظ وإعادة ربط الجلسة فوراً</button>
            <button type="button" class="nppp-btn nppp-btn-ghost" data-act="submit-profile" data-u="${esc(x.name)}" data-kick="0">حفظ بدون قطع الجلسة</button>
          </div>
        </div>`;
      return;
    }

    if (m.type === 'turbo') {
      const x = findItem(m.user);
      if (!x) { host.innerHTML = ''; return; }
      host.innerHTML = `
        <div class="nppp-ov" data-act="close-modal">
          <div class="nppp-sh" data-stop="1">
            <div class="nppp-grab"></div>
            <div class="nppp-sh-title" style="margin-bottom:4px">⚡ Turbo Boost — <bdi>${esc(x.name)}</bdi></div>
            <div class="nppp-hsub" style="margin-bottom:12px">رفع سرعة فوري أعلى Simple Queue على <bdi class="num">${esc(x.ip || 'غير متصل')}</bdi></div>
            <div class="nppp-grid2">
              <button type="button" class="nppp-btn nppp-btn-gold" style="margin:0" data-act="apply-turbo" data-u="${esc(x.name)}" data-lim="4M/4M">4M / 4M</button>
              <button type="button" class="nppp-btn nppp-btn-gold" style="margin:0" data-act="apply-turbo" data-u="${esc(x.name)}" data-lim="8M/8M">8M / 8M</button>
              <button type="button" class="nppp-btn nppp-btn-gold" style="margin:0" data-act="apply-turbo" data-u="${esc(x.name)}" data-lim="15M/15M">15M / 15M</button>
              <button type="button" class="nppp-btn nppp-btn-gold" style="margin:0" data-act="apply-turbo" data-u="${esc(x.name)}" data-lim="30M/30M">30M / 30M</button>
            </div>
            ${x.turbo ? `<button type="button" class="nppp-btn nppp-btn-red" style="margin-top:10px" data-act="apply-turbo" data-u="${esc(x.name)}" data-lim="">إيقاف Turbo Boost</button>` : ''}
            <button type="button" class="nppp-btn nppp-btn-ghost" style="margin-top:8px" data-act="close-modal">إغلاق</button>
          </div>
        </div>`;
      return;
    }

    if (m.type === 'cut') {
      const x = findItem(m.user);
      if (!x) { host.innerHTML = ''; return; }
      host.innerHTML = `
        <div class="nppp-ov" data-act="close-modal">
          <div class="nppp-sh" data-stop="1">
            <div class="nppp-grab"></div>
            <div class="nppp-sh-title" style="margin-bottom:10px">إدارة اتصال <bdi>${esc(x.name)}</bdi></div>
            ${x.online ? `<button type="button" class="nppp-btn nppp-btn-gold" data-act="do-kick" data-u="${esc(x.name)}">🔄 قطع الجلسة الحالية فقط</button>` : ''}
            ${x.disabled
              ? `<button type="button" class="nppp-btn nppp-btn-ok" data-act="do-enable" data-u="${esc(x.name)}">✅ تفعيل الحساب</button>`
              : `<button type="button" class="nppp-btn nppp-btn-red" data-act="do-disable" data-u="${esc(x.name)}">⛔ تعطيل الحساب وقطع الاتصال</button>`}
            <button type="button" class="nppp-btn nppp-btn-ghost" data-act="close-modal">إلغاء</button>
          </div>
        </div>`;
      return;
    }

    if (m.type === 'router') {
      const x = findItem(m.user);
      if (!x) { host.innerHTML = ''; return; }
      host.innerHTML = `
        <div class="nppp-ov" data-act="close-modal">
          <div class="nppp-sh" data-stop="1">
            <div class="nppp-grab"></div>
            <div class="nppp-sh-title" style="margin-bottom:8px">راوتر المشترك</div>
            <div class="nppp-field"><label>عنوان IP</label><input class="nppp-in" dir="ltr" readonly value="${esc(x.ip)}"></div>
            <div class="nppp-field"><label>المنفذ (Port)</label><input id="nppp-rport" class="nppp-in" dir="ltr" value="${esc(x.routerPort || '80')}" placeholder="80 أو 8080"></div>
            <div class="nppp-grid2">
              <button type="button" class="nppp-btn nppp-btn-gold" style="margin:0" data-act="go-router" data-u="${esc(x.name)}">فتح بالمتصفح</button>
              <button type="button" class="nppp-btn nppp-btn-ghost" style="margin:0" data-act="copy-ip" data-ip="${esc(x.ip)}">نسخ IP</button>
            </div>
          </div>
        </div>`;
      return;
    }

    if (m.type === 'gps') {
      const x = findItem(m.user);
      if (!x) { host.innerHTML = ''; return; }
      host.innerHTML = `
        <div class="nppp-ov" data-act="close-modal">
          <div class="nppp-sh" data-stop="1">
            <div class="nppp-grab"></div>
            <div class="nppp-sh-title" style="margin-bottom:8px">موقع GPS — <bdi>${esc(x.name)}</bdi></div>
            <div class="nppp-field"><label>الإحداثيات (Lat,Lng)</label><input id="nppp-gps-in" class="nppp-in" dir="ltr" placeholder="35.3358,40.1408" value="${esc(x.gps || '')}"></div>
            <div class="nppp-grid2">
              <button type="button" class="nppp-btn nppp-btn-gold" style="margin:0" data-act="gps-here">📍 موقعي الآن</button>
              <button type="button" class="nppp-btn nppp-btn-ok" style="margin:0" data-act="save-gps" data-u="${esc(x.name)}">حفظ الموقع</button>
            </div>
            ${x.gps ? `<button type="button" class="nppp-btn nppp-btn-ghost" style="margin-top:8px" data-act="open-maps" data-gps="${esc(x.gps)}">🗺 فتح في خرائط جوجل</button>` : ''}
          </div>
        </div>`;
      return;
    }

    if (m.type === 'edit' || m.type === 'add') {
      const isAdd = m.type === 'add';
      const x = isAdd
        ? { name: '', password: '', profile: (S.profiles[0] && S.profiles[0].name) || 'default', fullName: '', price: '10', tower: '', expiry: addDaysISO('', 30), phone: '', boundMac: '' }
        : findItem(m.user);
      if (!x) { host.innerHTML = ''; return; }
      const opts = S.profiles.map((p) => `<option value="${esc(p.name)}" ${p.name === x.profile ? 'selected' : ''}>${esc(p.name)}</option>`).join('');
      host.innerHTML = `
        <div class="nppp-ov" data-act="close-modal">
          <div class="nppp-sh" data-stop="1">
            <div class="nppp-grab"></div>
            <div class="nppp-sh-title" style="margin-bottom:10px">${isAdd ? 'إضافة مشترك جديد' : 'تعديل حساب ' + esc(x.name)}</div>
            ${isAdd ? `<div class="nppp-field"><label>اسم المستخدم (PPPoE Username)</label><input id="nppp-f-name" class="nppp-in" dir="ltr" placeholder="AHMAD"></div>` : ''}
            <div class="nppp-grid2"><div class="nppp-field"><label>كلمة المرور</label><input id="nppp-f-pass" class="nppp-in" dir="ltr" value="${isAdd ? '' : esc(x.password)}"></div>
            <div class="nppp-field"><label>الباقة</label><select id="nppp-f-prof" class="nppp-in">${opts || `<option value="${esc(x.profile)}">${esc(x.profile)}</option>`}</select></div></div>
            <div class="nppp-field"><label>الاسم الكامل</label><input id="nppp-f-full" class="nppp-in" value="${esc(x.fullName)}"></div>
            <div class="nppp-grid2">
              <div class="nppp-field"><label>البرج / القطاع</label><select id="nppp-f-tower" class="nppp-in">${towerOptions(x.tower)}</select></div>
              <div class="nppp-field"><label>السعر ($)</label><input id="nppp-f-price" class="nppp-in" type="number" step="0.5" value="${esc(x.price)}"></div>
            </div>
            <div class="nppp-grid2">
              <div class="nppp-field"><label>تاريخ الانتهاء</label><input id="nppp-f-exp" class="nppp-in" type="date" value="${esc(x.expiry)}"></div>
              <div class="nppp-field"><label>رقم واتساب</label><input id="nppp-f-phone" class="nppp-in" dir="ltr" placeholder="9639..." value="${esc(x.phone)}"></div>
            </div>
            ${!isAdd ? `<div class="nppp-field"><label>ربط الماك (Caller-ID)</label><input id="nppp-f-mac" class="nppp-in" dir="ltr" placeholder="${esc(x.mac || 'AA:BB:CC:DD:EE:FF')}" value="${esc(x.boundMac)}"></div>` : ''}
            <button type="button" class="nppp-btn nppp-btn-gold" data-act="${isAdd ? 'submit-add' : 'submit-edit'}" data-u="${esc(x.name)}">✓ حفظ على الراوتر</button>
            <button type="button" class="nppp-btn nppp-btn-ghost" data-act="close-modal">إلغاء</button>
          </div>
        </div>`;
      return;
    }

    if (m.type === 'cashbox') {
      const ym = fmtDateISO(new Date()).slice(0, 7);
      const monthPays = getPayments().filter((p) => String(p.date || '').startsWith(ym));
      const monthTotal = monthPays.reduce((s, p) => s + num(p.amount), 0);
      const overdue = S.items.filter((x) => x.expState.key === 'expired');
      host.innerHTML = `
        <div class="nppp-ov" data-act="close-modal">
          <div class="nppp-sh" data-stop="1">
            <div class="nppp-grab"></div>
            <div class="nppp-sh-head">
              <div>
                <div class="nppp-sh-title">صندوق التحصيل الشهري</div>
                <div class="nppp-sh-meta">شهر <bdi class="num">${esc(ym)}</bdi></div>
              </div>
              <button type="button" class="nppp-ico" data-act="close-modal">×</button>
            </div>
            <div class="nppp-pingbox" style="grid-template-columns:repeat(3,1fr)">
              <div class="nppp-pstat"><b style="color:#4ADE80">${monthTotal}$</b><span>المحصّل</span></div>
              <div class="nppp-pstat"><b>${monthPays.length}</b><span>الدفعات</span></div>
              <div class="nppp-pstat"><b style="color:#F87171">${overdue.length}</b><span>متأخر</span></div>
            </div>
            <button type="button" class="nppp-btn nppp-btn-gold" data-act="copy-overdue">📤 نسخ كشف المتأخرين للواتساب (${overdue.length})</button>
            <div class="nppp-sec">آخر الدفعات</div>
            ${monthPays.length
              ? monthPays.slice(0, 12).map((p) => `<div class="nppp-kv"><span>${esc(p.fullName)} (<bdi class="num">${esc(p.user)}</bdi>) • <bdi class="num">${esc(p.date)}</bdi></span><strong style="color:#4ADE80"><bdi class="num">${esc(p.amount)}$</bdi></strong></div>`).join('')
              : `<div style="font-size:12px;color:var(--mu);text-align:center;padding:12px">لم تُسجل دفعات هذا الشهر بعد.</div>`}
          </div>
        </div>`;
    }
  }

  function renderAll() {
    if (!S.root || !S.open) return;
    syncBusyUI();
    renderStats();
    renderFilters();
    renderList();
    if (S.sheetUser) renderSheet();
    if (S.detailUser) renderDetail();
    if (S.modal) renderModal();
  }

  /* -------------------- تفويض الأحداث -------------------- */
  function updatePayPreview() {
    if (!S.modal || S.modal.type !== 'pay') return;
    const daysEl = q('#nppp-pay-days');
    const days = Math.max(0, Math.floor(Number(daysEl ? daysEl.value : 0) || 0));
    S.modal.payDays = days;
    const baseWrap = q('#nppp-pay-base-wrap');
    if (baseWrap) baseWrap.hidden = days <= 0;
    const x = findItem(S.modal.user), preview = q('#nppp-pay-preview');
    if (preview && x) {
      if (days <= 0) preview.textContent = 'تسجيل دفع فقط — لن يتغير تاريخ الانتهاء';
      else {
        const base = S.modal.payBase || 'expiry';
        const date = addDaysISO(base === 'today' ? '' : x.expiry, days);
        preview.innerHTML = 'تاريخ الانتهاء الجديد: <bdi class="num">' + esc(date) + '</bdi>';
      }
    }
  }
  function onInput(e) {
    if (e.target && e.target.id === 'nppp-q') {
      const val = e.target.value; clearTimeout(S.searchTimer);
      S.searchTimer = setTimeout(() => { S.search = val; renderList(); }, 150);
    } else if (e.target && e.target.id === 'nppp-pay-days') updatePayPreview();
    else if (e.target && e.target.id === 'nppp-pay-amt' && S.modal && S.modal.type === 'pay') S.modal.payAmount = e.target.value;
    else if (e.target && e.target.id === 'nppp-proof-brand') redrawProof();
  }

  function onClick(e) {
    const stopEl = e.target.closest('[data-stop]');
    const btn = e.target.closest('[data-act]');
    if (!btn || btn.disabled) return;
    if (stopEl && !stopEl.contains(btn)) return;

    const act = btn.dataset.act;
    const u = btn.dataset.u || '';
    if (['sheet','open-detail','ping','open-pay','open-profile','open-turbo','open-cut','open-router','open-gps','open-edit','open-add','open-delete','confirm-delete','add-tower','submit-tower','cashbox','submit-edit','submit-add','submit-pay','submit-profile','apply-turbo','do-kick','do-disable','do-enable','save-gps'].includes(act)) stopLiveLoop();

    if (act === 'close') close();
    else if (act === 'open-proof' || act === 'rerun-proof') runProof(u);
    else if (act === 'close-proof') { S.modal=null; renderModal(); startLiveLoop(); }
    else if (act === 'share-proof') { if(S.modal&&S.modal.result){redrawProof();const cv=q('#nppp-proof-canvas'),dta=S.modal.result,url=cv.toDataURL('image/png'),name='proof_'+dta.item.name.replace(/[^a-zA-Z0-9_-]/g,'_')+'.png',caption=proofText(dta);const nativeBridge=w.NA||w.Android;if(nativeBridge&&nativeBridge.shareImageBase64){try{if(nativeBridge.shareImageBase64(url,name,caption)===false)throw Error('share failed');}catch(_){const a=d.createElement('a');a.href=url;a.download=name;a.click();}}else{const a=d.createElement('a');a.href=url;a.download=name;a.click();}}}
    else if (act === 'copy-proof') { if(S.modal&&S.modal.result)copyText(proofText(S.modal.result)).then(()=>toast('تم نسخ التقرير ✓','ok')); }
    else if (act === 'refresh') refresh(false);
    else if (act === 'live') measureLiveSpeeds(false);
    else if (act === 'flt') { S.filter = btn.dataset.f; renderFilters(); renderList(); }
    else if (act === 'twr') { S.towerFilter = btn.dataset.t; renderStats(); renderFilters(); renderList(); }
    else if (act === 'sheet') { S.sheetUser = u; renderSheet(); }
    else if (act === 'close-sheet') { S.sheetUser = null; renderSheet(); startLiveLoop(); }
    else if (act === 'open-detail') { S.sheetUser = null; renderSheet(); S.detailUser = u; renderDetail(); }
    else if (act === 'close-detail') { S.detailUser = null; renderDetail(); startLiveLoop(); }
    else if (act === 'close-modal') { S.modal = null; renderModal(); startLiveLoop(); }
    else if (act === 'ping') { S.sheetUser = null; renderSheet(); runPingLab(u); }
    else if (act === 'open-pay') { S.sheetUser = null; renderSheet(); S.modal = { type: 'pay', user: u }; renderModal(); }
    else if (act === 'pay-days') {
      const days = Math.max(0, Math.floor(Number(btn.dataset.days || 0)));
      const input = q('#nppp-pay-days'); if (input) input.value = String(days);
      updatePayPreview();
    }
    else if (act === 'pay-base') {
      if (S.modal && S.modal.type === 'pay') { S.modal.payBase = btn.dataset.base === 'today' ? 'today' : 'expiry'; renderModal(); }
    }
    else if (act === 'submit-pay') {
      const amt = (q('#nppp-pay-amt') || {}).value || '';
      const days = (q('#nppp-pay-days') || {}).value;
      const enable = Boolean((q('#nppp-pay-enable') || {}).checked);
      if (S.modal && S.modal.type === 'pay') { S.modal.payAmount = amt; S.modal.payDays = days; S.modal.error = ''; }
      applyPaymentAndRenew(u, amt, days, enable);
    }
    else if (act === 'open-profile') { S.sheetUser = null; renderSheet(); S.modal = { type: 'profile', user: u }; renderModal(); }
    else if (act === 'submit-profile') {
      changeUserProfile(u, (q('#nppp-prof-sel') || {}).value || '', btn.dataset.kick === '1');
    }
    else if (act === 'open-turbo') { S.sheetUser = null; renderSheet(); S.modal = { type: 'turbo', user: u }; renderModal(); }
    else if (act === 'apply-turbo') { setTurboBoost(u, btn.dataset.lim || ''); }
    else if (act === 'open-cut') { S.sheetUser = null; renderSheet(); S.modal = { type: 'cut', user: u }; renderModal(); }
    else if (act === 'do-kick') { S.modal = null; renderModal(); kickSession(u); }
    else if (act === 'do-disable') { S.modal = null; renderModal(); toggleDisableUser(u, true); }
    else if (act === 'do-enable') { S.modal = null; renderModal(); toggleDisableUser(u, false); }
    else if (act === 'open-router') { S.sheetUser = null; renderSheet(); S.modal = { type: 'router', user: u }; renderModal(); }
    else if (act === 'go-router') {
      const item = findItem(u);
      const rawPort = ((q('#nppp-rport') || {}).value || '80').trim();
      const digits = rawPort.replace(/\D/g, '');
      const numericPort = Number(digits);
      const port = digits && numericPort >= 1 && numericPort <= 65535 ? String(numericPort) : '80';
      if (item && item.ip) {
        saveUserMeta(u, { routerPort: port });
        rebuildItems();
        const url = `http://${item.ip}${port !== '80' ? ':' + port : ''}`;
        toast('جارٍ فتح راوتر المشترك في المتصفح…', 'ok');
        if (openExternalUrl(url)) {
          S.modal = null;
          renderModal();
        }
      } else {
        toast('عنوان IP الخاص بالراوتر غير متاح', 'err');
      }
    }
    else if (act === 'copy-ip') { copyText(btn.dataset.ip || '').then(() => toast('تم نسخ عنوان IP ✓', 'ok')); }
    else if (act === 'open-gps') { S.sheetUser = null; renderSheet(); S.modal = { type: 'gps', user: u }; renderModal(); }
    else if (act === 'gps-here') {
      if (!w.navigator || !w.navigator.geolocation) { toast('GPS غير مدعوم هنا', 'err'); return; }
      toast('جاري التقاط موقعك...', 'ok');
      w.navigator.geolocation.getCurrentPosition(
        (pos) => {
          const inp = q('#nppp-gps-in');
          if (inp) inp.value = `${pos.coords.latitude.toFixed(6)},${pos.coords.longitude.toFixed(6)}`;
          toast('تم التقاط الإحداثيات ✓', 'ok');
        },
        () => toast('تعذر التقاط GPS — فعّل الموقع على الهاتف', 'err'),
        { enableHighAccuracy: true, timeout: 10000 }
      );
    }
    else if (act === 'save-gps') {
      const val = ((q('#nppp-gps-in') || {}).value || '').trim();
      saveUserMeta(u, { gps: val });
      rebuildItems();
      S.modal = null; renderModal();
      toast('تم حفظ موقع GPS ✓', 'ok');
    }
    else if (act === 'open-maps') {
      const coords = btn.dataset.gps || '';
      if (coords) openExternalUrl(`https://maps.google.com/?q=${encodeURIComponent(coords)}`);
      else toast('إحداثيات الموقع غير متوفرة', 'err');
    }
    else if (act === 'open-edit') { S.sheetUser = null; renderSheet(); S.modal = { type: 'edit', user: u }; renderModal(); }
    else if (act === 'open-add') { S.modal = { type: 'add' }; renderModal(); }
    else if (act === 'add-tower') { S.modal = { type: 'tower' }; renderModal(); }
    else if (act === 'submit-tower') {
      saveTower({
        name: (q('#nppp-tower-name') || {}).value || '',
        area: (q('#nppp-tower-area') || {}).value || '',
        note: (q('#nppp-tower-note') || {}).value || ''
      });
    }
    else if (act === 'open-delete') { S.modal = { type: 'delete', user: u }; renderModal(); }
    else if (act === 'confirm-delete') { deleteSubscriber(u); }
    else if (act === 'submit-edit') {
      saveEditAccount(u, {
        password: (q('#nppp-f-pass') || {}).value || '',
        profile: (q('#nppp-f-prof') || {}).value || '',
        fullName: (q('#nppp-f-full') || {}).value || '',
        tower: (q('#nppp-f-tower') || {}).value || '',
        price: (q('#nppp-f-price') || {}).value || '',
        expiry: (q('#nppp-f-exp') || {}).value || '',
        phone: (q('#nppp-f-phone') || {}).value || '',
        boundMac: (q('#nppp-f-mac') || {}).value || ''
      });
    }
    else if (act === 'submit-add') {
      addNewSubscriber({
        name: (q('#nppp-f-name') || {}).value || '',
        password: (q('#nppp-f-pass') || {}).value || '',
        profile: (q('#nppp-f-prof') || {}).value || '',
        fullName: (q('#nppp-f-full') || {}).value || '',
        tower: (q('#nppp-f-tower') || {}).value || '',
        price: (q('#nppp-f-price') || {}).value || '',
        expiry: (q('#nppp-f-exp') || {}).value || '',
        phone: (q('#nppp-f-phone') || {}).value || ''
      });
    }
    else if (act === 'wa-remind') { const x = findItem(u); if (x) sendWhatsApp(x, 'remind'); }
    else if (act === 'wa-receipt') { const x = findItem(u); if (x) sendWhatsApp(x, 'receipt'); }
    else if (act === 'cashbox') { S.modal = { type: 'cashbox' }; renderModal(); }
    else if (act === 'copy-overdue') {
      const overdue = S.items.filter((x) => x.expState.key === 'expired');
      const lines = [`📋 *كشف المشتركين المنتهية اشتراكاتهم (${overdue.length})*`];
      overdue.forEach((x, idx) => {
        lines.push(`${idx + 1}. ${x.fullName || x.name} (${x.name})${x.tower ? ' • برج ' + x.tower : ''}${x.price ? ' • ' + x.price + '$' : ''}${x.expiry ? ' • انتهى ' + x.expiry : ''}`);
      });
      copyText(lines.join('\n')).then(() => toast('تم نسخ كشف المتأخرين للواتساب ✓', 'ok'));
    }
  }

  function ensureDom() {
    if (!d.getElementById('nppp-css-v3')) {
      const st = d.createElement('style');
      st.id = 'nppp-css-v3';
      st.textContent = CSS;
      d.head.appendChild(st);
    }
    if (!S.root) {
      S.root = d.createElement('div');
      S.root.id = 'nppp-root';
      S.root.className = 'nppp-root';
      S.root.hidden = true;
      S.root.innerHTML = SHELL;
      S.root.addEventListener('click', onClick);
      S.root.addEventListener('input', onInput);
      d.body.appendChild(S.root);
    }
  }

  /* -------------------- الواجهة العامة -------------------- */
  async function open(opts) {
    if (opts) S.opts = opts;
    const nextScope = String(S.opts.routerKey || 'default');
    if (S.scope !== nextScope) { S.scope = nextScope; S.items = []; S.prevIfSnap = null; S.lastActivePoll = 0; }
    ensureDom();
    if (!S.historyGuard) {
      try {
        w.history.pushState(Object.assign({}, w.history.state || {}, { novaPppoePro: true }), '', w.location.href);
        S.historyGuard = true;
      } catch (_) {}
    }
    S.open = true;
    S.sheetUser = null;
    S.detailUser = null;
    S.modal = null;
    S.prevIfSnap = null;
    S.root.hidden = false;
    renderAll();
    await refresh(false);
    if (S.open) startLiveLoop();
  }

  function close() {
    stopLiveLoop();
    S.prevIfSnap = null;
    if (S.historyGuard && !S.inPopState) {
      S.ignoreNextPop = true;
      try { w.history.back(); } catch (_) { S.ignoreNextPop = false; }
    }
    S.historyGuard = false;
    S.open = false;
    S.sheetUser = null;
    S.detailUser = null;
    S.modal = null;
    clearTimeout(S.toastTimer);
    clearTimeout(S.searchTimer);
    if (S.root) {
      renderSheet(); renderDetail(); renderModal();
      S.root.hidden = true;
    }
    if (typeof S.opts.onClose === 'function') {
      try { S.opts.onClose(); } catch (_) {}
    }
  }

  function handleBack() {
    if (S.modal && S.modal.type === 'proof') { S.modal=null; renderModal(); startLiveLoop(); return true; }
    if (S.modal) { S.modal = null; renderModal(); startLiveLoop(); return true; }
    if (S.detailUser) { S.detailUser = null; renderDetail(); startLiveLoop(); return true; }
    if (S.sheetUser) { S.sheetUser = null; renderSheet(); startLiveLoop(); return true; }
    if (S.open) { close(); return true; }
    return false;
  }

  w.addEventListener('popstate', function () {
    if (S.ignoreNextPop) { S.ignoreNextPop = false; return; }
    if (!S.historyGuard || !S.open) return;
    S.inPopState = true;
    const handled = handleBack();
    S.inPopState = false;
    if (handled && S.open) {
      try { w.history.pushState(Object.assign({}, w.history.state || {}, { novaPppoePro: true }), '', w.location.href); } catch (_) {}
    } else if (!S.open) {
      S.historyGuard = false;
    }
  });

  w.NovaPppoePro = { open, close, refresh, handleBack };
})(window, document);
