/* ==========================================================================
 * Nova Hotspot Pro — إدارة الهوتسبوت والكروت واستوديو البطاقات (ملف مستقل كامل)
 * الثيم: Obsidian Matte + Liquid Champagne Gold — أداء 60fps مع آلاف الكروت
 * المسار داخل المشروع: app/src/main/assets/hotspot_pro.js
 * الواجهة العامة: window.NovaHotspotPro = { open(opts), close(), refresh() }
 * ========================================================================== */
(function (w, d) {
  'use strict';

  const LS_PREFS = 'nova_hotspot_prefs_v1';
  const BYPASS_TAG = 'NOVA_HS_BYPASS';
  const P_USERS = '.id,name,password,profile,server,disabled,dynamic,default,uptime,limit-uptime,limit-bytes-total,bytes-in,bytes-out,comment';
  const P_ACTIVE = '.id,user,address,mac-address,uptime,session-time-left,bytes-in,bytes-out,server';
  const P_HOSTS = '.id,address,to-address,mac-address,authorized,bypassed,uptime,idle-time,bytes-in,bytes-out,server,comment';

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
  const q = (sel) => (S.root ? S.root.querySelector(sel) : null);

  function secs(v) {
    let s = String(v || '').trim(), t = 0, m;
    if (!s) return 0;
    const clk = s.match(/(\d+):(\d+):(\d+)/);
    if (clk) {
      t += Number(clk[1]) * 3600 + Number(clk[2]) * 60 + Number(clk[3]);
      s = s.replace(clk[0], '');
    }
    const unit = { w: 604800, d: 86400, h: 3600, m: 60, s: 1, ms: 0.001, us: 0.000001 };
    const re = /(\d+)(ms|us|w|d|h|m|s)/gi;
    while ((m = re.exec(s))) t += Number(m[1]) * unit[m[2].toLowerCase()];
    return t;
  }

  function fmtUptime(raw) {
    const s = String(raw || '').trim();
    if (!s || s === '0s') return '0 د';
    const parts = [];
    const wM = s.match(/(\d+)w/), dM = s.match(/(\d+)d/), hM = s.match(/(\d+)h/), mM = s.match(/(\d+)m/);
    if (wM) parts.push(`${wM[1]} أ`);
    if (dM) parts.push(`${dM[1]} ي`);
    if (hM) parts.push(`${hM[1]} س`);
    if (mM && parts.length < 2) parts.push(`${mM[1]} د`);
    return parts.length ? parts.join(' ') : 'أقل من دقيقة';
  }

  function fmtBytes(b) {
    let v = num(b), i = 0;
    const u = ['B', 'KB', 'MB', 'GB', 'TB'];
    while (v >= 1024 && i < u.length - 1) { v /= 1024; i++; }
    return (i ? v.toFixed(1) : Math.round(v)) + ' ' + u[i];
  }

  function readPrefs() {
    const def = {
      netName: 'SAIF.NET',
      prefix: '',
      len: 6,
      charset: 'num',
      pwdMode: 'none',
      count: 1,
      limitUptime: '',
      limitBytesVal: '',
      limitBytesUnit: 'GB',
      comment: ''
    };
    try {
      const raw = w.localStorage.getItem(LS_PREFS);
      return raw ? Object.assign(def, JSON.parse(raw)) : def;
    } catch (_) { return def; }
  }

  function savePrefs(patch) {
    S.prefs = Object.assign({}, S.prefs, patch);
    try { w.localStorage.setItem(LS_PREFS, JSON.stringify(S.prefs)); } catch (_) {}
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

  /* -------------------- الحالة العامة وطابور بورت 8728 -------------------- */
  const S = {
    opts: {},
    root: null,
    open: false,
    busy: false,
    opStop: false,
    paused: 0,
    queue: Promise.resolve(),
    loaded: false,
    loading: false,
    error: '',
    tab: 'users', // افتح مباشرة على بطاقات المستخدمين بدلاً من الجلسات النشطة
    actives: [],
    users: [],
    profiles: [],
    servers: [],
    hosts: [],
    bindings: [],
    cards: [],
    // filters & pagination
    search: '',
    activeSort: 'bytes', // bytes | uptime | name
    userFilter: 'all',   // all | ready | used | expired | disabled
    userProfile: '',
    hostFilter: 'all',   // all | auth | bypass | unauth
    // generation state
    prefs: readPrefs(),
    genResults: [],
    // overlays
    sheet: null,   // { kind: 'active'|'user'|'host', id }
    modal: null,   // { type, ... }
    toastTimer: 0,
    searchTimer: 0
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
    const job = S.queue.then(() => invokeBridge(fullPath, params || {}, ms || 25000));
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
    const el = q('#nhs-toast');
    if (!el) return;
    el.textContent = msg;
    el.className = `nhs-toast show ${tone === 'err' ? 'bad' : 'ok'}`;
    clearTimeout(S.toastTimer);
    S.toastTimer = setTimeout(() => { el.classList.remove('show'); }, 2800);
  }

  /* -------------------- تصنيف الكروت ودمج الحالة -------------------- */
  function isSystemCard(u) {
    return !u || !u['.id'] || yes(u.dynamic) || yes(u['default']) || u.name === 'default-trial';
  }

  function rebuildCards() {
    const activeNames = new Set(S.actives.map((a) => a.user).filter(Boolean));
    const list = [];

    for (const u of S.users) {
      if (isSystemCard(u)) continue;
      const name = String(u.name || '').trim();
      if (!name) continue;
      const disabled = yes(u.disabled);
      const upSec = secs(u.uptime);
      const limSec = secs(u['limit-uptime']);
      const dlBytes = num(u['bytes-out']); // الخارج من الراوتر = تحميل المشترك
      const ulBytes = num(u['bytes-in']);  // الداخل للراوتر = رفع المشترك
      const totBytes = dlBytes + ulBytes;
      const limBytes = num(u['limit-bytes-total']);
      const online = activeNames.has(name);

      const timeExpired = limSec > 0 && (limSec <= 1 || upSec >= limSec);
      const byteExpired = limBytes > 0 && totBytes >= limBytes;
      const expired = timeExpired || byteExpired;

      let state = 'ready';
      if (expired) state = 'expired';
      else if (disabled) state = 'disabled';
      else if (online || upSec > 0 || totBytes > 0) state = 'used';

      // حساب نسبة الاستهلاك الأعلى (وقت أو حجم)
      let pct = 0;
      if (limSec > 0) pct = Math.max(pct, Math.min(100, Math.round((upSec / limSec) * 100)));
      if (limBytes > 0) pct = Math.max(pct, Math.min(100, Math.round((totBytes / limBytes) * 100)));
      if (expired) pct = 100;

      list.push({
        id: u['.id'],
        name,
        password: u.password || '',
        profile: u.profile || 'default',
        server: u.server || 'all',
        disabled,
        online,
        state,
        uptime: u.uptime || '',
        upSec,
        limitUptime: u['limit-uptime'] || '',
        limSec,
        dlBytes,
        ulBytes,
        totBytes,
        limBytes,
        pct,
        comment: u.comment || ''
      });
    }

    S.cards = list;
  }

  /* -------------------- جلب البيانات -------------------- */
  async function refresh(silent = false) {
    if (S.busy) return;
    S.busy = true;
    if (!silent) S.loading = true;
    S.error = '';
    syncBusyUI();
    if (!S.loaded) renderMain();

    try {
      await withLive(async () => {
        let actRes = await api('/ip/hotspot/active/print', { '.proplist': P_ACTIVE }, 25000);
        if (!actRes.ok) actRes = await api('/ip/hotspot/active/print', {}, 25000);
        if (!actRes.ok) throw new Error('تعذرت قراءة الجلسات النشطة (/ip/hotspot/active/print): ' + actRes.error);
        S.actives = actRes.data;

        let usrRes = await api('/ip/hotspot/user/print', { '.proplist': P_USERS }, 45000);
        if (!usrRes.ok) usrRes = await api('/ip/hotspot/user/print', {}, 45000);
        // لا نعتبر فشل قراءة البطاقات نجاحاً مع قائمة فارغة؛ هذا كان يخفي خطأ الراوتر
        // ويحوّل فشل الأمر إلى شاشة تبدو وكأنها لا تحتوي على أي حسابات.
        if (!usrRes.ok) throw new Error('تعذرت قراءة بطاقات الهوتسبوت (/ip/hotspot/user/print): ' + usrRes.error);
        S.users = usrRes.data;

        const profRes = await api('/ip/hotspot/user/profile/print', {}, 20000);
        if (profRes.ok) S.profiles = profRes.data;

        const srvRes = await api('/ip/hotspot/print', {}, 15000);
        if (srvRes.ok) S.servers = srvRes.data;

        let hostRes = await api('/ip/hotspot/host/print', { '.proplist': P_HOSTS }, 25000);
        if (!hostRes.ok) hostRes = await api('/ip/hotspot/host/print', {}, 25000);
        if (hostRes.ok) S.hosts = hostRes.data;

        const bindRes = await api('/ip/hotspot/ip-binding/print', {}, 15000);
        if (bindRes.ok) S.bindings = bindRes.data;
      });
      S.loaded = true;
      rebuildCards();
    } catch (e) {
      S.error = errText(e);
    } finally {
      S.busy = false;
      S.loading = false;
      renderAll();
    }
  }

  async function runAction(fn) {
    if (S.busy) { toast('انتظر انتهاء العملية الحالية', 'err'); return false; }
    S.busy = true;
    S.opStop = false;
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
    }
  }

  /* -------------------- أوامر التحكم بالمتصلين والكروت والأجهزة -------------------- */
  async function kickActive(id, alsoDisableUser) {
    const a = S.actives.find((x) => x['.id'] === id);
    if (!a) return;
    const ok = await runAction(async () => {
      await must('/ip/hotspot/active/remove', { '.id': id });
      if (alsoDisableUser && a.user) {
        const card = S.cards.find((c) => c.name === a.user);
        if (card) await must('/ip/hotspot/user/set', { '.id': card.id, disabled: 'yes' });
      }
      S.sheet = null;
      S.modal = null;
      toast(alsoDisableUser ? `تم فصل وتعطيل الكرت ${a.user} ✓` : `تم فصل الجلسة ${a.user} ✓`, 'ok');
    });
    if (ok) await refresh(true);
  }

  async function toggleCard(id, disableFlag) {
    const c = S.cards.find((x) => x.id === id);
    if (!c) return;
    const ok = await runAction(async () => {
      await must('/ip/hotspot/user/set', { '.id': id, disabled: disableFlag ? 'yes' : 'no' });
      if (disableFlag) {
        const a = S.actives.find((x) => x.user === c.name);
        if (a) await api('/ip/hotspot/active/remove', { '.id': a['.id'] });
      }
      S.sheet = null;
      toast(disableFlag ? `تم تعطيل الكرت ${c.name} ✓` : `تم تفعيل الكرت ${c.name} ✓`, 'ok');
    });
    if (ok) await refresh(true);
  }

  async function resetCardCounters(id) {
    const c = S.cards.find((x) => x.id === id);
    if (!c) return;
    const ok = await runAction(async () => {
      await must('/ip/hotspot/user/reset-counters', { numbers: id }).catch(() =>
        must('/ip/hotspot/user/reset-counters', { '.id': id })
      );
      S.sheet = null;
      toast(`تم تصفير عدّادات الكرت ${c.name} ✓`, 'ok');
    });
    if (ok) await refresh(true);
  }

  async function deleteCard(id) {
    const c = S.cards.find((x) => x.id === id);
    if (!c) return;
    const ok = await runAction(async () => {
      const a = S.actives.find((x) => x.user === c.name);
      if (a) await api('/ip/hotspot/active/remove', { '.id': a['.id'] });
      await must('/ip/hotspot/user/remove', { '.id': id });
      S.sheet = null;
      S.modal = null;
      toast(`تم حذف الكرت ${c.name} نهائياً ✓`, 'ok');
    });
    if (ok) await refresh(true);
  }

  async function bulkCleanupCards(includeExpired, includeDisabled) {
    const targets = S.cards.filter((c) => {
      if (c.online) return false;
      if (includeExpired && c.state === 'expired') return true;
      if (includeDisabled && c.state === 'disabled') return true;
      return false;
    });
    if (!targets.length) { toast('لا توجد كروت مطابقة للحذف', 'err'); return; }

    let done = 0, fail = 0;
    S.modal = { type: 'progress', title: 'تنظيف الكروت', done: 0, total: targets.length };
    renderModal();

    await runAction(async () => {
      for (let i = 0; i < targets.length; i++) {
        if (S.opStop || !S.open) break;
        const r = await api('/ip/hotspot/user/remove', { '.id': targets[i].id });
        if (r.ok) done++; else fail++;
        S.modal = { type: 'progress', title: 'تنظيف الكروت', done: i + 1, total: targets.length };
        updateProgressUI(i + 1, targets.length);
        if (i % 8 === 0) await sleep(0);
      }
    });

    S.modal = null;
    renderModal();
    toast(`حُذف ${done} من ${targets.length} كرت${fail ? ' (فشل ' + fail + ')' : ' ✓'}`, fail && !done ? 'err' : 'ok');
    await refresh(true);
  }

  async function addProfile(form) {
    const name = String(form.name || '').trim();
    if (!name) { toast('أدخل اسم الباقة', 'err'); return; }
    const ok = await runAction(async () => {
      const p = { name, 'shared-users': String(form.shared || '1') };
      if (form.rate) p['rate-limit'] = form.rate.trim();
      if (form.timeout) p['session-timeout'] = form.timeout.trim();
      await must('/ip/hotspot/user/profile/add', p);
      S.modal = null;
      toast(`تمت إضافة الباقة ${name} ✓`, 'ok');
    });
    if (ok) await refresh(true);
  }

  async function bypassHost(id) {
    const h = S.hosts.find((x) => x['.id'] === id);
    if (!h || !h['mac-address']) { toast('تعذر قراءة MAC الجهاز', 'err'); return; }
    const ok = await runAction(async () => {
      const params = {
        'mac-address': up(h['mac-address']),
        type: 'bypassed',
        comment: BYPASS_TAG + (h.address ? ' ' + h.address : '')
      };
      if (h.server) params.server = h.server;
      await must('/ip/hotspot/ip-binding/add', params);
      S.sheet = null;
      toast(`تم عمل Bypass للجهاز ${h['mac-address']} ✓`, 'ok');
    });
    if (ok) await refresh(true);
  }

  async function removeHost(id) {
    const ok = await runAction(async () => {
      await must('/ip/hotspot/host/remove', { '.id': id });
      S.sheet = null;
      toast('تم طرد الجهاز من البوابة ✓', 'ok');
    });
    if (ok) await refresh(true);
  }

  async function removeBinding(id) {
    const ok = await runAction(async () => {
      await must('/ip/hotspot/ip-binding/remove', { '.id': id });
      toast('تم إلغاء التجاوز (Bypass) ✓', 'ok');
    });
    if (ok) await refresh(true);
  }

  /* -------------------- توليد الكروت واستوديو البطاقة (Canvas + A4) -------------------- */
  function randomCode(len, mode) {
    const chars = mode === 'alnum' ? '23456789ABCDEFGHJKLMNPQRSTUVWXYZ' : '0123456789';
    let out = '';
    for (let i = 0; i < len; i++) {
      out += chars.charAt(Math.floor(Math.random() * chars.length));
    }
    return out;
  }

  async function generateCards(form) {
    const count = Math.max(1, Math.min(50, Math.round(num(form.count) || 1)));
    const len = Math.max(4, Math.min(12, Math.round(num(form.len) || 6)));
    const prefix = String(form.prefix || '').trim();
    const profile = form.profile || (S.profiles[0] && S.profiles[0].name) || 'default';
    const server = form.server || 'all';
    const limitUptime = String(form.limitUptime || '').trim();
    const byteVal = num(form.limitBytesVal);
    const limitBytes = byteVal > 0
      ? String(Math.round(byteVal * (form.limitBytesUnit === 'GB' ? 1073741824 : 1048576)))
      : '';
    const comment = String(form.comment || '').trim();

    savePrefs({
      netName: String(form.netName || 'SAIF.NET').trim() || 'SAIF.NET',
      prefix, len, charset: form.charset, pwdMode: form.pwdMode, count,
      limitUptime, limitBytesVal: form.limitBytesVal, limitBytesUnit: form.limitBytesUnit, comment
    });

    const existing = new Set(S.users.map((u) => String(u.name || '').toLowerCase()));
    const created = [];
    let failed = 0;

    if (count > 1) {
      S.modal = { type: 'progress', title: 'جاري توليد الكروت', done: 0, total: count };
      renderModal();
    }

    await runAction(async () => {
      for (let i = 0; i < count; i++) {
        if (S.opStop || !S.open) break;
        let code = '', guard = 0;
        do {
          code = prefix + randomCode(len, form.charset);
          guard++;
        } while (existing.has(code.toLowerCase()) && guard < 30);
        existing.add(code.toLowerCase());

        let password = '';
        if (form.pwdMode === 'same') password = code;
        else if (form.pwdMode === 'rand') password = randomCode(Math.max(4, Math.min(8, len)), form.charset);

        const params = { name: code, profile };
        if (password) params.password = password;
        if (server && server !== 'all') params.server = server;
        if (limitUptime) params['limit-uptime'] = limitUptime;
        if (limitBytes) params['limit-bytes-total'] = limitBytes;
        if (comment) params.comment = comment;

        const r = await api('/ip/hotspot/user/add', params);
        if (r.ok) {
          created.push({
            name: code,
            password,
            profile,
            limitUptime,
            limitBytesText: byteVal > 0 ? `${byteVal} ${form.limitBytesUnit}` : '',
            comment
          });
        } else {
          failed++;
        }
        if (count > 1) updateProgressUI(i + 1, count);
        if (i % 6 === 0) await sleep(0);
      }
    });

    S.modal = null;
    renderModal();
    if (created.length) {
      S.genResults = created;
      toast(`تم توليد ${created.length} كرت بنجاح${failed ? ' (فشل ' + failed + ')' : ' ✓'}`, 'ok');
      await refresh(true);
    } else {
      toast('تعذر توليد الكروت — راجع اتصال الراوتر أو الإعدادات', 'err');
    }
  }

  function formatWhatsAppVoucher(c) {
    const net = S.prefs.netName || 'SAIF.NET';
    return [
      `📶 *${net}* — بطاقة إنترنت`,
      `🔑 الكود: *${c.name}*`,
      c.password && c.password !== c.name ? `🔒 كلمة المرور: *${c.password}*` : '',
      `📦 الباقة: ${c.profile}`,
      c.limitUptime ? `⏱ الصلاحية: ${c.limitUptime}` : '',
      c.limitBytesText || (c.limBytes > 0 ? `📊 الرصيد: ${fmtBytes(c.limBytes)}` : ''),
      'نتمنى لكم تصفحاً ممتعاً 🌟'
    ].filter(Boolean).join('\n');
  }

  function formatWhatsAppBatch(list) {
    const net = S.prefs.netName || 'SAIF.NET';
    const lines = [`📶 *${net}* — دفعة كروت (${list.length})`];
    if (list[0]) {
      lines.push(`📦 الباقة: ${list[0].profile}` +
        (list[0].limitUptime ? ` • ⏱ ${list[0].limitUptime}` : '') +
        (list[0].limitBytesText ? ` • 📊 ${list[0].limitBytesText}` : ''));
    }
    lines.push('──────────────');
    list.forEach((c, idx) => {
      lines.push(`${idx + 1}. \`${c.name}\`${c.password && c.password !== c.name ? ' / ' + c.password : ''}`);
    });
    return lines.join('\n');
  }

  /* رسم بطاقة فاخرة بالأسود الفحمي والذهب السائل بدقة عالية على Canvas */
  function drawVoucherCanvas(canvas, card) {
    const W = 900, H = 520;
    canvas.width = W;
    canvas.height = H;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    // الخلفية الفحمية بتوهج ذهبي علوي
    const bg = ctx.createLinearGradient(0, 0, W, H);
    bg.addColorStop(0, '#0E1320');
    bg.addColorStop(0.55, '#070910');
    bg.addColorStop(1, '#12100B');
    ctx.fillStyle = bg;
    ctx.fillRect(0, 0, W, H);

    const glow = ctx.createRadialGradient(W * 0.5, 40, 20, W * 0.5, 40, 460);
    glow.addColorStop(0, 'rgba(212,175,55,0.22)');
    glow.addColorStop(1, 'rgba(212,175,55,0)');
    ctx.fillStyle = glow;
    ctx.fillRect(0, 0, W, H);

    // إطار ذهبي مزدوج أنيق
    const goldGrad = ctx.createLinearGradient(0, 0, W, H);
    goldGrad.addColorStop(0, '#F7E199');
    goldGrad.addColorStop(0.5, '#D4AF37');
    goldGrad.addColorStop(1, '#9A7214');

    roundRect(ctx, 22, 22, W - 44, H - 44, 28);
    ctx.strokeStyle = goldGrad;
    ctx.lineWidth = 3;
    ctx.stroke();

    roundRect(ctx, 34, 34, W - 68, H - 68, 22);
    ctx.strokeStyle = 'rgba(243,214,119,0.22)';
    ctx.lineWidth = 1.2;
    ctx.stroke();

    // اسم الشبكة بالأعلى
    ctx.textAlign = 'center';
    ctx.fillStyle = '#F3D677';
    ctx.font = '800 38px system-ui, "Noto Sans Arabic", sans-serif';
    ctx.fillText(S.prefs.netName || 'SAIF.NET', W / 2, 102);

    ctx.fillStyle = '#94A3B8';
    ctx.font = '600 20px system-ui, "Noto Sans Arabic", sans-serif';
    ctx.fillText('بطاقة دخول الإنترنت • HOTSPOT VOUCHER', W / 2, 140);

    // صندوق الكود الرئيسي
    roundRect(ctx, 110, 178, W - 220, 144, 22);
    ctx.fillStyle = 'rgba(212,175,55,0.09)';
    ctx.fill();
    ctx.strokeStyle = 'rgba(243,214,119,0.55)';
    ctx.lineWidth = 2;
    ctx.stroke();

    ctx.fillStyle = '#CBD5E1';
    ctx.font = '700 18px system-ui, "Noto Sans Arabic", sans-serif';
    ctx.fillText('رمز الدخول (CODE)', W / 2, 214);

    ctx.fillStyle = '#FFFFFF';
    ctx.font = '900 58px monospace, system-ui, sans-serif';
    ctx.fillText(String(card.name || ''), W / 2, 286);

    if (card.password && card.password !== card.name) {
      ctx.fillStyle = '#F3D677';
      ctx.font = '700 22px system-ui, sans-serif';
      ctx.fillText('كلمة المرور: ' + card.password, W / 2, 358);
    }

    // شارات الباقة والمدة والحجم بالأسفل
    const meta = [];
    if (card.profile) meta.push('الباقة: ' + card.profile);
    if (card.limitUptime) meta.push('المدة: ' + card.limitUptime);
    const bytesTxt = card.limitBytesText || (card.limBytes > 0 ? fmtBytes(card.limBytes) : '');
    if (bytesTxt) meta.push('الرصيد: ' + bytesTxt);

    ctx.fillStyle = '#E2E8F0';
    ctx.font = '700 24px system-ui, "Noto Sans Arabic", sans-serif';
    ctx.fillText(meta.join('   •   ') || 'بطاقة مسبقة الدفع', W / 2, 424);

    ctx.fillStyle = '#64748B';
    ctx.font = '600 17px system-ui, "Noto Sans Arabic", sans-serif';
    ctx.fillText('أدخل الرمز في صفحة تسجيل الدخول للاتصال الفوري', W / 2, 464);
  }

  function roundRect(ctx, x, y, width, height, r) {
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.arcTo(x + width, y, x + width, y + height, r);
    ctx.arcTo(x + width, y + height, x, y + height, r);
    ctx.arcTo(x, y + height, x, y, r);
    ctx.arcTo(x, y, x + width, y, r);
    ctx.closePath();
  }

  function openCanvasModal(card) {
    S.sheet = null;
    renderSheet();
    S.modal = { type: 'canvas', card };
    renderModal();
    const cv = q('#nhs-canvas');
    if (cv) drawVoucherCanvas(cv, card);
  }

  async function saveOrShareCanvas(mode) {
    const cv = q('#nhs-canvas');
    const card = S.modal && S.modal.card;
    if (!cv || !card) return;
    const fname = `voucher_${card.name}.png`;

    if (mode === 'share' && w.navigator && w.navigator.share && cv.toBlob) {
      cv.toBlob(async (blob) => {
        if (!blob) { downloadCanvas(cv, fname); return; }
        try {
          const file = new File([blob], fname, { type: 'image/png' });
          if (w.navigator.canShare && w.navigator.canShare({ files: [file] })) {
            await w.navigator.share({ files: [file], title: S.prefs.netName || 'Voucher' });
            toast('تمت المشاركة ✓', 'ok');
            return;
          }
        } catch (_) {}
        downloadCanvas(cv, fname);
      }, 'image/png');
    } else {
      downloadCanvas(cv, fname);
    }
  }

  function downloadCanvas(cv, fname) {
    try {
      const url = cv.toDataURL('image/png');
      const a = d.createElement('a');
      a.href = url;
      a.download = fname;
      d.body.appendChild(a);
      a.click();
      a.remove();
      toast('تم حفظ صورة البطاقة ✓', 'ok');
    } catch (_) {
      toast('تعذر الحفظ التلقائي — اضغط مطولاً على الصورة لحفظها', 'err');
    }
  }

  function openPrintA4(list) {
    if (!list || !list.length) return;
    S.modal = { type: 'printA4', list };
    renderModal();
  }

  /* -------------------- الفلاتر والفرز -------------------- */
  function getFilteredActives() {
    const needle = S.search.trim().toLowerCase();
    let list = S.actives.filter((a) => {
      if (!needle) return true;
      const hay = `${a.user || ''} ${a.address || ''} ${a['mac-address'] || ''} ${a.server || ''}`.toLowerCase();
      return hay.includes(needle);
    });
    if (S.activeSort === 'bytes') {
      list = list.slice().sort((a, b) => (num(b['bytes-out']) + num(b['bytes-in'])) - (num(a['bytes-out']) + num(a['bytes-in'])));
    } else if (S.activeSort === 'uptime') {
      list = list.slice().sort((a, b) => secs(b.uptime) - secs(a.uptime));
    } else {
      list = list.slice().sort((a, b) => String(a.user || '').localeCompare(String(b.user || ''), 'ar'));
    }
    return list;
  }

  function getFilteredCards() {
    const needle = S.search.trim().toLowerCase();
    return S.cards.filter((c) => {
      if (S.userProfile && c.profile !== S.userProfile) return false;
      if (S.userFilter !== 'all' && c.state !== S.userFilter) return false;
      if (needle) {
        const hay = `${c.name} ${c.profile} ${c.comment}`.toLowerCase();
        if (!hay.includes(needle)) return false;
      }
      return true;
    });
  }

  function getFilteredHosts() {
    const needle = S.search.trim().toLowerCase();
    return S.hosts.filter((h) => {
      const bypass = yes(h.bypassed), auth = yes(h.authorized);
      if (S.hostFilter === 'bypass' && !bypass) return false;
      if (S.hostFilter === 'auth' && (!auth || bypass)) return false;
      if (S.hostFilter === 'unauth' && (auth || bypass)) return false;
      if (needle) {
        const hay = `${h.address || ''} ${h['to-address'] || ''} ${h['mac-address'] || ''} ${h.comment || ''}`.toLowerCase();
        if (!hay.includes(needle)) return false;
      }
      return true;
    });
  }

  /* -------------------- التصميم الفاخر (Obsidian Matte + Liquid Gold) -------------------- */
  const CSS = `
.nhs-root{
  --bg:#05070C;--sf:#0D111B;--sf2:#131A29;--ln:rgba(255,255,255,.075);
  --tx:#F8FAFC;--mu:#94A3B8;--dim:#64748B;--g1:#F3D677;--g2:#D4AF37;--g3:#A67F1B;
  --ok:#22C55E;--wn:#F59E0B;--er:#EF4444;--bl:#38BDF8;
  position:fixed;inset:0;z-index:2147483000;display:flex;flex-direction:column;
  background:radial-gradient(560px 300px at 50% -8%,rgba(212,175,55,.11),transparent 65%),#05070C;
  color:var(--tx);direction:rtl;text-align:right;font:13.5px/1.5 -apple-system,BlinkMacSystemFont,"Segoe UI","Noto Sans Arabic",system-ui,sans-serif;
  padding-bottom:env(safe-area-inset-bottom,0px);overflow:hidden;-webkit-user-select:none;user-select:none
}
.nhs-root[hidden],.nhs-root [hidden]{display:none!important}
.nhs-root *{box-sizing:border-box;margin:0;-webkit-tap-highlight-color:transparent;scrollbar-width:none}
.nhs-root ::-webkit-scrollbar{display:none}
.nhs-root button,.nhs-root input,.nhs-root select{font:inherit;color:inherit}
.nhs-root button{border:0;background:none;cursor:pointer;transition:transform .14s ease,opacity .14s ease}
.nhs-root button:active{transform:scale(.965)}
.nhs-root button:disabled{opacity:.42;cursor:not-allowed}
.nhs-root input,.nhs-root select{-webkit-user-select:text;user-select:text}
.nhs-root bdi{unicode-bidi:isolate;font-variant-numeric:tabular-nums}
.nhs-root .num{font-variant-numeric:tabular-nums;direction:ltr;display:inline-block}

/* Sticky Header */
.nhs-top{flex:none;padding:calc(10px + env(safe-area-inset-top,0px)) 12px 9px;
  background:rgba(5,7,12,.92);backdrop-filter:blur(16px);-webkit-backdrop-filter:blur(16px);
  border-bottom:1px solid rgba(212,175,55,.16);z-index:2}
.nhs-bar{display:flex;align-items:center;justify-content:space-between;gap:8px;margin-bottom:9px}
.nhs-brand{display:flex;align-items:center;gap:9px;min-width:0}
.nhs-logo{width:34px;height:34px;border-radius:11px;display:grid;place-items:center;flex:none;
  background:linear-gradient(135deg,rgba(243,214,119,.22),rgba(166,127,27,.07));
  border:1px solid rgba(243,214,119,.35);color:var(--g1);font-weight:900;font-size:15px}
.nhs-h1{font-size:17px;font-weight:800;color:var(--g1);line-height:1.15}
.nhs-hsub{font-size:11px;color:var(--mu)}
.nhs-acts{display:flex;align-items:center;gap:6px}
.nhs-ico{height:34px;min-width:34px;padding:0 9px;border-radius:11px;background:#111725;
  border:1px solid var(--ln);color:#E2E8F0;display:inline-flex;align-items:center;justify-content:center;gap:4px;font-size:13px;font-weight:800}
.nhs-ico.gold{background:linear-gradient(135deg,#E5C45A,#A67F1B);color:#090C12;border-color:var(--g1);font-size:12px}

/* Stats */
.nhs-stats{display:grid;grid-template-columns:repeat(4,1fr);gap:6px;margin-bottom:9px}
.nhs-st{background:linear-gradient(160deg,#121826,#0D111B);border:1px solid var(--ln);border-radius:12px;padding:6px 4px;text-align:center}
.nhs-st b{display:block;font-size:15px;font-weight:900;font-variant-numeric:tabular-nums;line-height:1.2}
.nhs-st span{font-size:10px;color:var(--mu)}
.nhs-st.ok b{color:var(--ok)}.nhs-st.gd b{color:var(--g1)}.nhs-st.er b{color:var(--er)}

/* Segmented Tabs */
.nhs-tabs{display:grid;grid-template-columns:repeat(4,1fr);gap:4px;padding:4px;border-radius:14px;
  background:#090D16;border:1px solid var(--ln);margin-bottom:8px}
.nhs-tab{padding:7px 4px;border-radius:10px;font-size:11.5px;font-weight:800;color:var(--mu);text-align:center}
.nhs-tab.on{background:linear-gradient(135deg,#E5C45A,#A67F1B);color:#090C12;box-shadow:0 4px 12px rgba(212,175,55,.2)}

/* Search & Filters */
.nhs-srow{display:flex;gap:6px;margin-bottom:7px}
.nhs-search{flex:1;height:38px;border-radius:11px;background:#090D16;border:1px solid rgba(255,255,255,.1);
  padding:0 12px;color:#FFF;font-size:13px;outline:none}
.nhs-search:focus{border-color:var(--g2)}
.nhs-search::placeholder{color:var(--dim)}
.nhs-sel-sm{height:38px;max-width:130px;border-radius:11px;background:#090D16;border:1px solid rgba(255,255,255,.1);
  padding:0 8px;color:var(--g1);font-size:11.5px;font-weight:700;outline:none}
.nhs-pills{display:flex;gap:6px;overflow-x:auto;padding-bottom:2px}
.nhs-pill{flex:none;padding:5px 11px;border-radius:999px;background:rgba(255,255,255,.04);
  border:1px solid var(--ln);color:var(--mu);font-size:11.5px;font-weight:700}
.nhs-pill.on{background:linear-gradient(135deg,#E5C45A,#A67F1B);border-color:var(--g1);color:#090C12;font-weight:800}
.nhs-pill.danger{border-color:rgba(239,68,68,.35);color:#FCA5A5;background:rgba(239,68,68,.09)}

/* Main Body */
.nhs-body{flex:1;overflow-y:auto;padding:10px 12px calc(22px + env(safe-area-inset-bottom,0px));-webkit-overflow-scrolling:touch}

/* Cards */
.nhs-card{position:relative;display:flex;align-items:center;gap:10px;padding:11px 13px 11px 10px;
  margin-bottom:8px;border-radius:16px;background:linear-gradient(160deg,#121826,#0D111B);
  border:1px solid var(--ln);box-shadow:inset 0 1px 0 rgba(255,255,255,.05);overflow:hidden}
.nhs-card::before{content:'';position:absolute;top:0;bottom:0;inset-inline-start:0;width:3.5px;background:#475569}
.nhs-card.on::before,.nhs-card.ready::before{background:var(--ok)}
.nhs-card.used::before,.nhs-card.bypass::before{background:var(--bl)}
.nhs-card.exp::before,.nhs-card.dis::before{background:var(--er)}

.nhs-cmain{flex:1;min-width:0;cursor:pointer}
.nhs-crow1{display:flex;align-items:center;gap:6px;flex-wrap:wrap}
.nhs-code{display:inline-flex;align-items:center;gap:5px;padding:2px 9px;border-radius:8px;
  background:rgba(212,175,55,.12);border:1px solid rgba(212,175,55,.32);color:var(--g1);
  font-size:14.5px;font-weight:900;font-family:monospace,system-ui}
.nhs-subtxt{font-size:11.5px;color:var(--mu);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;max-width:100%}
.nhs-tags{display:flex;flex-wrap:wrap;gap:5px;margin-top:6px}
.nhs-tag{display:inline-flex;align-items:center;gap:3px;padding:2px 7px;border-radius:999px;
  background:rgba(255,255,255,.045);border:1px solid rgba(255,255,255,.07);font-size:10.5px;color:#CBD5E1;font-weight:700}
.nhs-tag.gold{background:rgba(212,175,55,.12);border-color:rgba(212,175,55,.28);color:var(--g1)}
.nhs-tag.ok{background:rgba(34,197,94,.12);border-color:rgba(34,197,94,.28);color:#4ADE80}
.nhs-tag.warn{background:rgba(245,158,11,.13);border-color:rgba(245,158,11,.3);color:#FBBF24}
.nhs-tag.err{background:rgba(239,68,68,.14);border-color:rgba(239,68,68,.32);color:#FCA5A5}
.nhs-tag.sky{background:rgba(56,189,248,.12);border-color:rgba(56,189,248,.28);color:#7DD3FC}

/* Progress line inside voucher card */
.nhs-pbar{height:4px;border-radius:99px;background:rgba(255,255,255,.08);overflow:hidden;margin-top:7px}
.nhs-pbar i{display:block;height:100%;border-radius:99px;background:linear-gradient(90deg,#A67F1B,#F3D677)}
.nhs-pbar.exp i{background:var(--er)}

/* Quick side buttons */
.nhs-cside{flex:none;display:flex;align-items:center;gap:5px}
.nhs-qbtn{width:34px;height:34px;border-radius:10px;background:rgba(255,255,255,.05);
  border:1px solid var(--ln);color:#CBD5E1;font-size:14px;display:grid;place-items:center}

/* Generator & Sections */
.nhs-panel{background:linear-gradient(160deg,#121826,#0D111B);border:1px solid var(--ln);
  border-radius:18px;padding:13px;margin-bottom:10px}
.nhs-sec{font-size:12px;font-weight:800;color:var(--g1);margin:4px 2px 9px;display:flex;align-items:center;justify-content:space-between}
.nhs-grid2{display:grid;grid-template-columns:1fr 1fr;gap:8px}
.nhs-grid3{display:grid;grid-template-columns:repeat(3,1fr);gap:6px}
.nhs-field{margin-bottom:9px}
.nhs-field label{display:block;font-size:11px;color:var(--mu);margin-bottom:4px;font-weight:700}
.nhs-in{width:100%;height:40px;border-radius:11px;background:#070A12;border:1px solid rgba(255,255,255,.12);
  padding:0 11px;color:#FFF;font-size:13px;outline:none}
.nhs-in:focus{border-color:var(--g2)}
.nhs-quick-row{display:flex;gap:5px;flex-wrap:wrap;margin-top:5px}
.nhs-chip{padding:4px 9px;border-radius:8px;background:rgba(255,255,255,.05);border:1px solid var(--ln);
  color:#CBD5E1;font-size:11px;font-weight:700}
.nhs-chip.on{background:rgba(212,175,55,.18);border-color:var(--g2);color:var(--g1)}

/* Buttons */
.nhs-btn{width:100%;min-height:43px;padding:10px 14px;border-radius:13px;font-size:13px;font-weight:800;
  display:inline-flex;align-items:center;justify-content:center;gap:7px;margin-bottom:8px}
.nhs-btn-gold{background:linear-gradient(135deg,#F0D06B,#A67F1B);color:#090C12;box-shadow:0 6px 18px rgba(212,175,55,.2)}
.nhs-btn-ok{background:linear-gradient(135deg,#22C55E,#15803D);color:#041E0E}
.nhs-btn-red{background:linear-gradient(135deg,#DC2626,#991B1B);color:#FFF}
.nhs-btn-ghost{background:rgba(255,255,255,.05);border:1px solid var(--ln);color:#E2E8F0}
.nhs-btn-sm{width:auto;min-height:33px;padding:5px 11px;font-size:11.5px;margin:0}

.nhs-box{background:var(--sf);border:1px dashed var(--ln);border-radius:16px;padding:18px;text-align:center;color:var(--mu);margin-top:8px;font-size:12.5px}
.nhs-box.err{border-style:solid;border-color:rgba(239,68,68,.4);background:rgba(239,68,68,.08);color:#FCA5A5}

/* Bottom Sheets & Modals */
.nhs-ov{position:fixed;inset:0;z-index:2147483010;background:rgba(0,0,0,.74);backdrop-filter:blur(8px);
  -webkit-backdrop-filter:blur(8px);display:flex;align-items:flex-end;justify-content:center}
.nhs-sh{width:100%;max-width:560px;max-height:90vh;overflow-y:auto;background:linear-gradient(180deg,#121826,#090D16);
  border-top:1.5px solid rgba(212,175,55,.42);border-radius:22px 22px 0 0;
  padding:12px 15px calc(18px + env(safe-area-inset-bottom,0px));box-shadow:0 -18px 46px rgba(0,0,0,.72)}
.nhs-grab{width:40px;height:4px;border-radius:99px;background:rgba(255,255,255,.18);margin:0 auto 12px}
.nhs-sh-head{display:flex;align-items:flex-start;justify-content:space-between;gap:10px;margin-bottom:12px}
.nhs-sh-title{font-size:17px;font-weight:900;color:#FFF}
.nhs-sh-meta{font-size:11.5px;color:var(--mu);margin-top:2px;display:flex;flex-wrap:wrap;gap:6px}
.nhs-info{display:grid;grid-template-columns:1fr 1fr;gap:6px;margin-bottom:12px}
.nhs-info>div{padding:8px 10px;border-radius:12px;background:rgba(255,255,255,.03);border:1px solid var(--ln);min-width:0}
.nhs-info dt{font-size:10px;color:var(--dim)}
.nhs-info dd{font-size:12px;color:#FFF;font-weight:700;margin-top:2px;overflow-wrap:anywhere}

/* Check rows & Canvas & A4 */
.nhs-chk{display:flex;align-items:center;gap:10px;width:100%;min-height:44px;padding:8px 10px;border-radius:12px;
  background:rgba(255,255,255,.03);border:1px solid var(--ln);margin-bottom:7px;text-align:right}
.nhs-chk i{width:20px;height:20px;border-radius:6px;border:2px solid #64748B;flex:none}
.nhs-chk.on i{border-color:var(--g2);background:var(--g2);box-shadow:inset 0 0 0 3px #090D16}
.nhs-chk span{flex:1;font-weight:700}
.nhs-chk em{font-style:normal;color:var(--g1);font-weight:800}

.nhs-canvas-wrap{border-radius:16px;overflow:hidden;border:1px solid rgba(243,214,119,.3);margin-bottom:12px;background:#05070C}
.nhs-canvas-wrap canvas{display:block;width:100%;height:auto}

.nhs-a4-grid{display:grid;grid-template-columns:repeat(3,1fr);gap:8px;background:#FFF;color:#111;padding:10px;border-radius:12px;margin-bottom:12px}
.nhs-a4-card{border:1.5px dashed #333;border-radius:8px;padding:8px 6px;text-align:center;break-inside:avoid}
.nhs-a4-card h4{font-size:11px;font-weight:800;color:#111;margin-bottom:3px}
.nhs-a4-card b{display:block;font-size:15px;font-family:monospace;letter-spacing:.5px;padding:3px 0;border-top:1px solid #DDD;border-bottom:1px solid #DDD;margin:3px 0}
.nhs-a4-card small{display:block;font-size:9.5px;color:#444}

/* Toast */
.nhs-toast{position:fixed;bottom:calc(20px + env(safe-area-inset-bottom,0px));left:50%;transform:translate(-50%,16px);
  z-index:2147483020;padding:10px 16px;border-radius:999px;font-size:12px;font-weight:800;max-width:90vw;
  text-align:center;box-shadow:0 10px 28px rgba(0,0,0,.65);pointer-events:none;opacity:0;transition:opacity .2s,transform .2s}
.nhs-toast.show{opacity:1;transform:translate(-50%,0)}
.nhs-toast.ok{background:#14532D;color:#DCFCE7;border:1px solid #22C55E}
.nhs-toast.bad{background:#7F1D1D;color:#FEE2E2;border:1px solid #EF4444}

/* Readability pass aligned with PPPoE Pro. */
.nhs-root{font-size:14.5px}
.nhs-h1{font-size:18px}
.nhs-st b{font-size:17px}.nhs-st span{font-size:11.5px}
.nhs-tab{font-size:13px;padding:9px 5px}
.nhs-search,.nhs-in{font-size:14.5px;height:44px}
.nhs-sel-sm{font-size:13px;height:42px}
.nhs-pill{font-size:13px;padding:7px 12px}
.nhs-code{font-size:16px}.nhs-tag{font-size:11.5px;padding:3px 8px}
.nhs-qbtn{width:38px;height:38px;font-size:16px}
.nhs-btn{min-height:48px;font-size:14.5px}
.nhs-field label{font-size:12.5px}
.nhs-sh-title{font-size:18px}.nhs-info dt{font-size:11px}.nhs-info dd{font-size:13.5px}

@media print{
  body *{visibility:hidden!important}
  .nhs-a4-grid,.nhs-a4-grid *{visibility:visible!important}
  .nhs-a4-grid{position:fixed!important;inset:0!important;border-radius:0!important;margin:0!important;padding:10mm!important;grid-template-columns:repeat(3,1fr)!important}
}
`;

  const SHELL = `
    <header class="nhs-top">
      <div class="nhs-bar">
        <div class="nhs-brand">
          <div class="nhs-logo">H</div>
          <div>
            <div class="nhs-h1">إدارة الهوتسبوت</div>
            <div class="nhs-hsub" id="nhs-sub">جاري الاتصال...</div>
          </div>
        </div>
        <div class="nhs-acts">
          <button type="button" class="nhs-ico gold" data-act="go-gen">+ كرت</button>
          <button type="button" class="nhs-ico" id="nhs-ref-btn" data-act="refresh" title="تحديث">↻</button>
          <button type="button" class="nhs-ico" data-act="close" aria-label="إغلاق">×</button>
        </div>
      </div>
      <div class="nhs-stats" id="nhs-stats"></div>
      <nav class="nhs-tabs" id="nhs-tabs"></nav>
      <div id="nhs-controls"></div>
    </header>
    <main class="nhs-body" id="nhs-main"></main>
    <div id="nhs-sheet-host"></div>
    <div id="nhs-modal-host"></div>
    <div class="nhs-toast" id="nhs-toast" role="status"></div>
  `;

  /* -------------------- التحديث الجزئي الذكي للواجهة -------------------- */
  function syncBusyUI() {
    const btn = q('#nhs-ref-btn');
    if (btn) btn.disabled = S.busy;
  }

  function renderStats() {
    const subEl = q('#nhs-sub');
    const stEl = q('#nhs-stats');
    if (!stEl) return;
    const readyCnt = S.cards.filter((c) => c.state === 'ready').length;
    const expCnt = S.cards.filter((c) => c.state === 'expired').length;
    if (subEl) {
      subEl.textContent = S.loaded
        ? `${S.servers.length || 1} خادم • ${S.profiles.length} باقة • ${S.hosts.length} جهاز بالبوابة`
        : 'جاري جلب بيانات الهوتسبوت...';
    }
    stEl.innerHTML = `
      <div class="nhs-st ok"><b>${S.actives.length}</b><span>متصل الآن</span></div>
      <div class="nhs-st gd"><b>${readyCnt}</b><span>كروت جاهزة</span></div>
      <div class="nhs-st er"><b>${expCnt}</b><span>منتهية</span></div>
      <div class="nhs-st"><b>${S.cards.length}</b><span>كل الكروت</span></div>`;
  }

  function renderTabs() {
    const el = q('#nhs-tabs');
    if (!el) return;
    const tabs = [
      ['active', `المتصلون (${S.actives.length})`],
      ['users', 'الكروت'],
      ['generate', 'توليد كرت'],
      ['profiles', 'الباقات والأجهزة']
    ];
    el.innerHTML = tabs.map(([k, lbl]) =>
      `<button type="button" class="nhs-tab ${S.tab === k ? 'on' : ''}" data-act="tab" data-t="${k}">${lbl}</button>`
    ).join('');
  }

  function renderControls() {
    const el = q('#nhs-controls');
    if (!el) return;

    if (S.tab === 'generate') { el.innerHTML = ''; return; }

    if (S.tab === 'active') {
      el.innerHTML = `
        <div class="nhs-srow">
          <input id="nhs-q" class="nhs-search" type="search" autocomplete="off" value="${esc(S.search)}" placeholder="ابحث بالكود، IP، أو MAC...">
          <select id="nhs-asort" class="nhs-sel-sm" data-chg="asort">
            <option value="bytes" ${S.activeSort === 'bytes' ? 'selected' : ''}>الأعلى استهلاكاً</option>
            <option value="uptime" ${S.activeSort === 'uptime' ? 'selected' : ''}>الأطول اتصالاً</option>
            <option value="name" ${S.activeSort === 'name' ? 'selected' : ''}>حسب الكود</option>
          </select>
        </div>`;
      return;
    }

    if (S.tab === 'users') {
      const readyCnt = S.cards.filter((c) => c.state === 'ready').length;
      const usedCnt = S.cards.filter((c) => c.state === 'used').length;
      const expCnt = S.cards.filter((c) => c.state === 'expired').length;
      const disCnt = S.cards.filter((c) => c.state === 'disabled').length;
      const deadCnt = S.cards.filter((c) => !c.online && (c.state === 'expired' || c.state === 'disabled')).length;
      const profOpts = S.profiles.map((p) => `<option value="${esc(p.name)}" ${S.userProfile === p.name ? 'selected' : ''}>${esc(p.name)}</option>`).join('');

      el.innerHTML = `
        <div class="nhs-srow">
          <input id="nhs-q" class="nhs-search" type="search" autocomplete="off" value="${esc(S.search)}" placeholder="ابحث بالكود أو التعليق...">
          <select id="nhs-uprof" class="nhs-sel-sm" data-chg="uprof">
            <option value="">كل الباقات</option>
            ${profOpts}
          </select>
        </div>
        <div class="nhs-pills">
          <button type="button" class="nhs-pill ${S.userFilter === 'all' ? 'on' : ''}" data-act="uflt" data-f="all">الكل (${S.cards.length})</button>
          <button type="button" class="nhs-pill ${S.userFilter === 'ready' ? 'on' : ''}" data-act="uflt" data-f="ready">جاهز (${readyCnt})</button>
          <button type="button" class="nhs-pill ${S.userFilter === 'used' ? 'on' : ''}" data-act="uflt" data-f="used">شغّال (${usedCnt})</button>
          <button type="button" class="nhs-pill ${S.userFilter === 'expired' ? 'on' : ''}" data-act="uflt" data-f="expired">منتهي (${expCnt})</button>
          <button type="button" class="nhs-pill ${S.userFilter === 'disabled' ? 'on' : ''}" data-act="uflt" data-f="disabled">معطّل (${disCnt})</button>
          ${deadCnt ? `<button type="button" class="nhs-pill danger" data-act="open-clean">🧹 تنظيف المنتهي (${deadCnt})</button>` : ''}
        </div>`;
      return;
    }

    if (S.tab === 'profiles') {
      el.innerHTML = `
        <div class="nhs-srow">
          <input id="nhs-q" class="nhs-search" type="search" autocomplete="off" value="${esc(S.search)}" placeholder="ابحث في الأجهزة المتصلة بالبوابة (IP / MAC)...">
          <button type="button" class="nhs-ico gold" style="height:38px" data-act="open-add-prof">+ باقة</button>
        </div>
        <div class="nhs-pills">
          <button type="button" class="nhs-pill ${S.hostFilter === 'all' ? 'on' : ''}" data-act="hflt" data-f="all">كل الأجهزة (${S.hosts.length})</button>
          <button type="button" class="nhs-pill ${S.hostFilter === 'auth' ? 'on' : ''}" data-act="hflt" data-f="auth">مصرّح</button>
          <button type="button" class="nhs-pill ${S.hostFilter === 'bypass' ? 'on' : ''}" data-act="hflt" data-f="bypass">تجاوز Bypass</button>
          <button type="button" class="nhs-pill ${S.hostFilter === 'unauth' ? 'on' : ''}" data-act="hflt" data-f="unauth">بانتظار الدخول</button>
        </div>`;
    }
  }

  function renderMain() {
    const el = q('#nhs-main');
    if (!el) return;

    if (S.error) {
      el.innerHTML = `<div class="nhs-box err">${esc(S.error)}<div style="margin-top:10px"><button type="button" class="nhs-btn nhs-btn-gold nhs-btn-sm" data-act="refresh">إعادة المحاولة</button></div></div>`;
      return;
    }
    if (S.loading && !S.loaded) {
      el.innerHTML = `<div class="nhs-box">جاري جلب بيانات الهوتسبوت من الراوتر...</div>`;
      return;
    }

    if (S.tab === 'active') {
      const list = getFilteredActives();
      const vis = list;
      if (!vis.length) { el.innerHTML = `<div class="nhs-box">لا يوجد متصلون على الهوتسبوت حالياً.</div>`; return; }
      el.innerHTML = vis.map((a) => {
        const dl = fmtBytes(a['bytes-out']);
        const ul = fmtBytes(a['bytes-in']);
        return `
          <article class="nhs-card on">
            <div class="nhs-cmain" data-act="sheet-active" data-id="${esc(a['.id'])}">
              <div class="nhs-crow1">
                <span class="nhs-code"><bdi>${esc(a.user || '—')}</bdi></span>
                <span class="nhs-tag ok">متصل</span>
                ${a['session-time-left'] ? `<span class="nhs-tag gold">⏳ <bdi>${esc(fmtUptime(a['session-time-left']))}</bdi></span>` : ''}
              </div>
              <div class="nhs-tags">
                ${a.address ? `<span class="nhs-tag"><bdi class="num">${esc(a.address)}</bdi></span>` : ''}
                ${a['mac-address'] ? `<span class="nhs-tag"><bdi class="num">${esc(a['mac-address'])}</bdi></span>` : ''}
                <span class="nhs-tag sky">↓ <bdi class="num">${esc(dl)}</bdi> • ↑ <bdi class="num">${esc(ul)}</bdi></span>
                ${a.uptime ? `<span class="nhs-tag">⏱ ${esc(fmtUptime(a.uptime))}</span>` : ''}
              </div>
            </div>
            <div class="nhs-cside">
              <button type="button" class="nhs-qbtn" data-act="sheet-active" data-id="${esc(a['.id'])}" title="تحكم">⋮</button>
            </div>
          </article>`;
      }).join('');
      return;
    }

    if (S.tab === 'users') {
      const list = getFilteredCards();
      const vis = list;
      if (!vis.length) { el.innerHTML = `<div class="nhs-box">لا توجد كروت مطابقة للبحث أو الفلتر الحالي.</div>`; return; }
      const stLabels = { ready: ['جاهز', 'ok'], used: ['شغّال', 'sky'], expired: ['منتهي', 'err'], disabled: ['معطّل', 'err'] };
      el.innerHTML = vis.map((c) => {
        const [lbl, tone] = stLabels[c.state] || ['—', ''];
        return `
          <article class="nhs-card ${c.state === 'expired' ? 'exp' : c.state}">
            <div class="nhs-cmain" data-act="sheet-user" data-id="${esc(c.id)}">
              <div class="nhs-crow1">
                <span class="nhs-code" data-act="copy-code" data-code="${esc(c.name)}" title="نسخ الكود"><bdi>${esc(c.name)}</bdi></span>
                <span class="nhs-tag ${tone}">${c.online ? '🟢 متصل الآن' : lbl}</span>
                <span class="nhs-tag gold"><bdi>${esc(c.profile)}</bdi></span>
              </div>
              <div class="nhs-tags">
                ${c.limitUptime ? `<span class="nhs-tag">⏱ <bdi>${esc(c.uptime || '0s')} / ${esc(c.limitUptime)}</bdi></span>` : (c.upSec ? `<span class="nhs-tag">⏱ ${esc(fmtUptime(c.uptime))}</span>` : '')}
                ${c.limBytes > 0 ? `<span class="nhs-tag sky">📊 <bdi>${esc(fmtBytes(c.totBytes))} / ${esc(fmtBytes(c.limBytes))}</bdi></span>` : (c.totBytes > 0 ? `<span class="nhs-tag sky">↓ <bdi>${esc(fmtBytes(c.dlBytes))}</bdi></span>` : '')}
                ${c.comment ? `<span class="nhs-tag">💬 ${esc(c.comment)}</span>` : ''}
              </div>
              ${(c.limSec > 0 || c.limBytes > 0) ? `<div class="nhs-pbar ${c.state === 'expired' ? 'exp' : ''}"><i style="width:${c.pct}%"></i></div>` : ''}
            </div>
            <div class="nhs-cside">
              <button type="button" class="nhs-qbtn" data-act="card-canvas" data-id="${esc(c.id)}" title="صورة بطاقة">🎨</button>
              <button type="button" class="nhs-qbtn" data-act="sheet-user" data-id="${esc(c.id)}" title="خيارات">⋮</button>
            </div>
          </article>`;
      }).join('');
      return;
    }

    if (S.tab === 'generate') {
      const p = S.prefs;
      const profOpts = S.profiles.map((x) => `<option value="${esc(x.name)}">${esc(x.name)}${x['rate-limit'] ? ' (' + esc(x['rate-limit']) + ')' : ''}</option>`).join('');
      const srvOpts = `<option value="all">كل الخوادم (all)</option>` + S.servers.map((s) => `<option value="${esc(s.name)}">${esc(s.name)}</option>`).join('');
      el.innerHTML = `
        <section class="nhs-panel">
          <div class="nhs-sec"><span>⚡ توليد كروت فورية</span><span style="font-size:11px;color:var(--mu)">استوديو البطاقات</span></div>
          <div class="nhs-grid2">
            <div class="nhs-field"><label>اسم الشبكة على البطاقة</label><input id="nhs-g-net" class="nhs-in" value="${esc(p.netName)}"></div>
            <div class="nhs-field"><label>الباقة (Profile)</label><select id="nhs-g-prof" class="nhs-in">${profOpts || '<option value="default">default</option>'}</select></div>
          </div>
          <div class="nhs-grid2">
            <div class="nhs-field"><label>العدد (1 إلى 50)</label><input id="nhs-g-cnt" class="nhs-in" type="number" min="1" max="50" value="${esc(p.count)}">
              <div class="nhs-quick-row">
                ${[1, 5, 10, 20, 50].map((n) => `<button type="button" class="nhs-chip" data-act="set-in" data-t="nhs-g-cnt" data-v="${n}">${n}</button>`).join('')}
              </div>
            </div>
            <div class="nhs-field"><label>الخادم (Server)</label><select id="nhs-g-srv" class="nhs-in">${srvOpts}</select></div>
          </div>
          <div class="nhs-grid3">
            <div class="nhs-field"><label>نوع الكود</label>
              <select id="nhs-g-set" class="nhs-in">
                <option value="num" ${p.charset === 'num' ? 'selected' : ''}>أرقام فقط</option>
                <option value="alnum" ${p.charset === 'alnum' ? 'selected' : ''}>أرقام وحروف</option>
              </select>
            </div>
            <div class="nhs-field"><label>طول الكود</label>
              <select id="nhs-g-len" class="nhs-in">
                ${[6, 7, 8, 9, 10].map((n) => `<option value="${n}" ${Number(p.len) === n ? 'selected' : ''}>${n} خانات</option>`).join('')}
              </select>
            </div>
            <div class="nhs-field"><label>بادئة (اختياري)</label><input id="nhs-g-pre" class="nhs-in" dir="ltr" placeholder="S-" value="${esc(p.prefix)}"></div>
          </div>
          <div class="nhs-grid2">
            <div class="nhs-field"><label>كلمة المرور</label>
              <select id="nhs-g-pwd" class="nhs-in">
                <option value="none" ${p.pwdMode === 'none' ? 'selected' : ''}>بدون كلمة مرور</option>
                <option value="same" ${p.pwdMode === 'same' ? 'selected' : ''}>نفس الكود</option>
                <option value="rand" ${p.pwdMode === 'rand' ? 'selected' : ''}>عشوائية</option>
              </select>
            </div>
            <div class="nhs-field"><label>حد الوقت (اختياري)</label><input id="nhs-g-time" class="nhs-in" dir="ltr" placeholder="مثال: 1d أو 3h" value="${esc(p.limitUptime)}">
              <div class="nhs-quick-row">
                ${['', '3h', '1d', '7d', '30d'].map((v) => `<button type="button" class="nhs-chip" data-act="set-in" data-t="nhs-g-time" data-v="${v}">${v || 'مفتوح'}</button>`).join('')}
              </div>
            </div>
          </div>
          <div class="nhs-grid2">
            <div class="nhs-field"><label>حد البيانات (اختياري)</label>
              <div style="display:flex;gap:5px">
                <input id="nhs-g-bval" class="nhs-in" type="number" step="0.5" placeholder="مفتوح" value="${esc(p.limitBytesVal)}">
                <select id="nhs-g-bunit" class="nhs-in" style="width:74px;flex:none">
                  <option value="GB" ${p.limitBytesUnit === 'GB' ? 'selected' : ''}>GB</option>
                  <option value="MB" ${p.limitBytesUnit === 'MB' ? 'selected' : ''}>MB</option>
                </select>
              </div>
            </div>
            <div class="nhs-field"><label>تعليق / اسم البائع</label><input id="nhs-g-cmt" class="nhs-in" placeholder="دفعة أبو علي" value="${esc(p.comment)}"></div>
          </div>
          <button type="button" class="nhs-btn nhs-btn-gold" style="margin-top:4px;margin-bottom:0" data-act="do-gen">⚡ توليد الكروت الآن</button>
        </section>

        ${S.genResults.length ? `
          <section class="nhs-panel">
            <div class="nhs-sec"><span>✅ الكروت المولّدة (${S.genResults.length})</span></div>
            <div class="nhs-grid2" style="margin-bottom:8px">
              <button type="button" class="nhs-btn nhs-btn-ok" style="margin:0" data-act="copy-gen">📤 نسخ للواتساب</button>
              <button type="button" class="nhs-btn nhs-btn-gold" style="margin:0" data-act="gen-canvas">🎨 صورة بطاقة</button>
            </div>
            <button type="button" class="nhs-btn nhs-btn-ghost" data-act="gen-print">🖨 معاينة وطباعة A4 (${S.genResults.length} بطاقة)</button>
            <div style="display:flex;flex-wrap:wrap;gap:6px;margin-top:6px">
              ${S.genResults.map((c, idx) => `<button type="button" class="nhs-code" data-act="gen-canvas-idx" data-idx="${idx}"><bdi>${esc(c.name)}</bdi></button>`).join('')}
            </div>
          </section>` : ''}
      `;
      return;
    }

    if (S.tab === 'profiles') {
      const profCounts = {};
      S.cards.forEach((c) => { profCounts[c.profile] = (profCounts[c.profile] || 0) + 1; });
      const hosts = getFilteredHosts();
      const bypassBindings = S.bindings.filter((b) => b.type === 'bypassed');

      el.innerHTML = `
        <div class="nhs-sec"><span>📦 الباقات (${S.profiles.length})</span></div>
        ${S.profiles.length ? S.profiles.map((p) => `
          <article class="nhs-card">
            <div class="nhs-cmain">
              <div class="nhs-crow1">
                <strong style="font-size:14.5px;color:#FFF"><bdi>${esc(p.name)}</bdi></strong>
                <span class="nhs-tag gold">${profCounts[p.name] || 0} كرت</span>
              </div>
              <div class="nhs-tags">
                ${p['rate-limit'] ? `<span class="nhs-tag sky">⚡ <bdi class="num">${esc(p['rate-limit'])}</bdi></span>` : '<span class="nhs-tag">سرعة مفتوحة</span>'}
                <span class="nhs-tag">👥 أجهزة: <bdi class="num">${esc(p['shared-users'] || '1')}</bdi></span>
                ${p['session-timeout'] ? `<span class="nhs-tag">⏱ <bdi>${esc(p['session-timeout'])}</bdi></span>` : ''}
              </div>
            </div>
          </article>`).join('') : '<div class="nhs-box">لا توجد باقات.</div>'}

        ${bypassBindings.length ? `
          <div class="nhs-sec" style="margin-top:14px"><span>🛡 أجهزة التجاوز النشطة — Bypass (${bypassBindings.length})</span></div>
          ${bypassBindings.map((b) => `
            <article class="nhs-card bypass">
              <div class="nhs-cmain">
                <div class="nhs-crow1">
                  <strong style="color:#7DD3FC"><bdi class="num">${esc(b['mac-address'] || b.address || '—')}</bdi></strong>
                  <span class="nhs-tag sky">Bypassed</span>
                </div>
                ${b.comment ? `<div class="nhs-subtxt" style="margin-top:3px">${esc(b.comment)}</div>` : ''}
              </div>
              <button type="button" class="nhs-btn nhs-btn-red nhs-btn-sm" data-act="rm-bind" data-id="${esc(b['.id'])}">إلغاء</button>
            </article>`).join('')}` : ''}

        <div class="nhs-sec" style="margin-top:14px"><span>📡 الأجهزة المتصلة بالبوابة — Hosts (${hosts.length})</span></div>
        ${hosts.length ? hosts.map((h) => {
          const isBy = yes(h.bypassed), isAu = yes(h.authorized);
          const stCls = isBy ? 'bypass' : (isAu ? 'on' : '');
          const stLbl = isBy ? ['Bypass', 'sky'] : (isAu ? ['مصرّح', 'ok'] : ['بانتظار الدخول', 'warn']);
          return `
            <article class="nhs-card ${stCls}">
              <div class="nhs-cmain" data-act="sheet-host" data-id="${esc(h['.id'])}">
                <div class="nhs-crow1">
                  <strong style="color:#FFF"><bdi class="num">${esc(h['to-address'] || h.address || '—')}</bdi></strong>
                  <span class="nhs-tag ${stLbl[1]}">${stLbl[0]}</span>
                </div>
                <div class="nhs-tags">
                  ${h['mac-address'] ? `<span class="nhs-tag"><bdi class="num">${esc(h['mac-address'])}</bdi></span>` : ''}
                  ${h.uptime ? `<span class="nhs-tag">⏱ ${esc(fmtUptime(h.uptime))}</span>` : ''}
                  ${h['bytes-out'] ? `<span class="nhs-tag sky">↓ <bdi class="num">${esc(fmtBytes(h['bytes-out']))}</bdi></span>` : ''}
                </div>
              </div>
              <button type="button" class="nhs-qbtn" data-act="sheet-host" data-id="${esc(h['.id'])}">⋮</button>
            </article>`;
        }).join('') : '<div class="nhs-box">لا توجد أجهزة مطابقة.</div>'}
      `;
    }
  }

  function renderSheet() {
    const host = q('#nhs-sheet-host');
    if (!host) return;
    if (!S.sheet) { host.innerHTML = ''; return; }

    if (S.sheet.kind === 'active') {
      const a = S.actives.find((x) => x['.id'] === S.sheet.id);
      if (!a) { host.innerHTML = ''; S.sheet = null; return; }
      host.innerHTML = `
        <div class="nhs-ov" data-act="close-sheet">
          <div class="nhs-sh" data-stop="1">
            <div class="nhs-grab"></div>
            <div class="nhs-sh-head">
              <div>
                <div class="nhs-sh-title">جلسة <bdi class="num">${esc(a.user)}</bdi></div>
                <div class="nhs-sh-meta"><bdi class="num">${esc(a.address || '—')}</bdi> • <bdi class="num">${esc(a['mac-address'] || '—')}</bdi></div>
              </div>
              <span class="nhs-tag ok">متصل الآن</span>
            </div>
            <dl class="nhs-info">
              <div><dt>مدة الاتصال</dt><dd>${esc(fmtUptime(a.uptime))}</dd></div>
              <div><dt>الوقت المتبقي</dt><dd>${esc(a['session-time-left'] ? fmtUptime(a['session-time-left']) : 'مفتوح')}</dd></div>
              <div><dt>تحميل المشترك</dt><dd><bdi class="num">${esc(fmtBytes(a['bytes-out']))}</bdi></dd></div>
              <div><dt>رفع المشترك</dt><dd><bdi class="num">${esc(fmtBytes(a['bytes-in']))}</bdi></dd></div>
            </dl>
            <button type="button" class="nhs-btn nhs-btn-gold" data-act="confirm-kick" data-id="${esc(a['.id'])}" data-dis="0">🔌 فصل الجلسة فقط</button>
            <button type="button" class="nhs-btn nhs-btn-red" data-act="confirm-kick" data-id="${esc(a['.id'])}" data-dis="1">⛔ فصل وتعطيل الكرت نهائياً</button>
            <button type="button" class="nhs-btn nhs-btn-ghost" data-act="close-sheet">إغلاق</button>
          </div>
        </div>`;
      return;
    }

    if (S.sheet.kind === 'user') {
      const c = S.cards.find((x) => x.id === S.sheet.id);
      if (!c) { host.innerHTML = ''; S.sheet = null; return; }
      host.innerHTML = `
        <div class="nhs-ov" data-act="close-sheet">
          <div class="nhs-sh" data-stop="1">
            <div class="nhs-grab"></div>
            <div class="nhs-sh-head">
              <div>
                <div class="nhs-sh-title">كرت <bdi class="num">${esc(c.name)}</bdi></div>
                <div class="nhs-sh-meta"><bdi>${esc(c.profile)}</bdi>${c.comment ? ` • ${esc(c.comment)}` : ''}</div>
              </div>
              <button type="button" class="nhs-ico" data-act="copy-code" data-code="${esc(c.name)}">نسخ</button>
            </div>
            <dl class="nhs-info">
              <div><dt>كلمة المرور</dt><dd><bdi class="num">${esc(c.password || 'بدون')}</bdi></dd></div>
              <div><dt>الاستهلاك</dt><dd><bdi class="num">↓ ${esc(fmtBytes(c.dlBytes))} • ↑ ${esc(fmtBytes(c.ulBytes))}</bdi></dd></div>
              <div><dt>الوقت</dt><dd><bdi>${esc(c.uptime || '0s')}${c.limitUptime ? ' / ' + esc(c.limitUptime) : ''}</bdi></dd></div>
              <div><dt>حد البيانات</dt><dd><bdi>${c.limBytes > 0 ? esc(fmtBytes(c.limBytes)) : 'مفتوح'}</bdi></dd></div>
            </dl>
            <div class="nhs-grid2" style="margin-bottom:8px">
              <button type="button" class="nhs-btn nhs-btn-ok" style="margin:0" data-act="card-wa" data-id="${esc(c.id)}">📤 نسخ للواتساب</button>
              <button type="button" class="nhs-btn nhs-btn-gold" style="margin:0" data-act="card-canvas" data-id="${esc(c.id)}">🎨 صورة بطاقة</button>
            </div>
            <div class="nhs-grid2" style="margin-bottom:8px">
              <button type="button" class="nhs-btn nhs-btn-ghost" style="margin:0" data-act="card-toggle" data-id="${esc(c.id)}" data-dis="${c.disabled ? '0' : '1'}">${c.disabled ? '✅ تفعيل الكرت' : '⏸ تعطيل الكرت'}</button>
              <button type="button" class="nhs-btn nhs-btn-ghost" style="margin:0" data-act="card-reset" data-id="${esc(c.id)}">🔄 تصفير العدّاد</button>
            </div>
            <button type="button" class="nhs-btn nhs-btn-red" data-act="confirm-del" data-id="${esc(c.id)}">🗑 حذف الكرت نهائياً</button>
          </div>
        </div>`;
      return;
    }

    if (S.sheet.kind === 'host') {
      const h = S.hosts.find((x) => x['.id'] === S.sheet.id);
      if (!h) { host.innerHTML = ''; S.sheet = null; return; }
      const isBy = yes(h.bypassed);
      host.innerHTML = `
        <div class="nhs-ov" data-act="close-sheet">
          <div class="nhs-sh" data-stop="1">
            <div class="nhs-grab"></div>
            <div class="nhs-sh-head">
              <div>
                <div class="nhs-sh-title">جهاز على البوابة</div>
                <div class="nhs-sh-meta"><bdi class="num">${esc(h['to-address'] || h.address || '—')}</bdi> • <bdi class="num">${esc(h['mac-address'] || '—')}</bdi></div>
              </div>
              <button type="button" class="nhs-ico" data-act="close-sheet">×</button>
            </div>
            ${!isBy ? `<button type="button" class="nhs-btn nhs-btn-gold" data-act="do-bypass" data-id="${esc(h['.id'])}">🛡 تجاوز صفحة الدخول (Bypass)</button>` : ''}
            <button type="button" class="nhs-btn nhs-btn-red" data-act="do-rmhost" data-id="${esc(h['.id'])}">🔌 طرد الجهاز من البوابة</button>
            <button type="button" class="nhs-btn nhs-btn-ghost" data-act="close-sheet">إغلاق</button>
          </div>
        </div>`;
    }
  }

  function updateProgressUI(done, total) {
    const fill = q('#nhs-pfill');
    const txt = q('#nhs-ptxt');
    if (fill) fill.style.width = Math.round((done / Math.max(1, total)) * 100) + '%';
    if (txt) txt.textContent = `${done} من ${total}`;
  }

  function renderModal() {
    const host = q('#nhs-modal-host');
    if (!host) return;
    if (!S.modal) { host.innerHTML = ''; return; }
    const m = S.modal;

    if (m.type === 'progress') {
      host.innerHTML = `
        <div class="nhs-ov">
          <div class="nhs-sh" data-stop="1">
            <div class="nhs-grab"></div>
            <div class="nhs-sh-title" style="margin-bottom:10px">${esc(m.title)}</div>
            <div class="nhs-pbar" style="height:8px;margin-bottom:8px"><i id="nhs-pfill" style="width:${Math.round((m.done / Math.max(1, m.total)) * 100)}%"></i></div>
            <div id="nhs-ptxt" style="text-align:center;color:var(--mu);font-size:12.5px;margin-bottom:12px">${m.done} من ${m.total}</div>
            <button type="button" class="nhs-btn nhs-btn-red" data-act="op-stop">إيقاف العملية</button>
          </div>
        </div>`;
      return;
    }

    if (m.type === 'confirm') {
      host.innerHTML = `
        <div class="nhs-ov" data-act="close-modal">
          <div class="nhs-sh" data-stop="1">
            <div class="nhs-grab"></div>
            <div class="nhs-sh-title" style="margin-bottom:6px">${esc(m.title)}</div>
            <p style="font-size:12.5px;color:var(--mu);margin-bottom:14px">${esc(m.body)}</p>
            <button type="button" class="nhs-btn ${m.danger ? 'nhs-btn-red' : 'nhs-btn-gold'}" data-act="confirm-ok">${esc(m.okText || 'تأكيد')}</button>
            <button type="button" class="nhs-btn nhs-btn-ghost" data-act="close-modal">إلغاء</button>
          </div>
        </div>`;
      return;
    }

    if (m.type === 'clean') {
      const expCnt = S.cards.filter((c) => !c.online && c.state === 'expired').length;
      const disCnt = S.cards.filter((c) => !c.online && c.state === 'disabled').length;
      host.innerHTML = `
        <div class="nhs-ov" data-act="close-modal">
          <div class="nhs-sh" data-stop="1">
            <div class="nhs-grab"></div>
            <div class="nhs-sh-title" style="margin-bottom:6px">🧹 تنظيف الكروت المتراكمة</div>
            <p style="font-size:12px;color:var(--mu);margin-bottom:12px">الحذف نهائي ويستثني الكروت المتصلة حالياً. الكروت المعطّلة غير محددة افتراضياً لاحتمال أنها غير مباعة.</p>
            <button type="button" class="nhs-chk on" id="nhs-chk-exp" data-act="chk"><i></i><span>الكروت المنتهية</span><em>${expCnt}</em></button>
            <button type="button" class="nhs-chk" id="nhs-chk-dis" data-act="chk"><i></i><span>الكروت المعطّلة</span><em>${disCnt}</em></button>
            <button type="button" class="nhs-btn nhs-btn-red" style="margin-top:8px" data-act="do-clean">حذف المحدد الآن</button>
            <button type="button" class="nhs-btn nhs-btn-ghost" data-act="close-modal">إلغاء</button>
          </div>
        </div>`;
      return;
    }

    if (m.type === 'canvas') {
      host.innerHTML = `
        <div class="nhs-ov" data-act="close-modal">
          <div class="nhs-sh" data-stop="1">
            <div class="nhs-grab"></div>
            <div class="nhs-sh-head">
              <div>
                <div class="nhs-sh-title">استوديو البطاقة</div>
                <div class="nhs-sh-meta">جاهزة للإرسال للواتساب بدقة عالية</div>
              </div>
              <button type="button" class="nhs-ico" data-act="close-modal">×</button>
            </div>
            <div class="nhs-canvas-wrap"><canvas id="nhs-canvas"></canvas></div>
            <div class="nhs-grid2" style="margin-bottom:8px">
              <button type="button" class="nhs-btn nhs-btn-gold" style="margin:0" data-act="canvas-share">📤 مشاركة الصورة</button>
              <button type="button" class="nhs-btn nhs-btn-ok" style="margin:0" data-act="canvas-save">💾 حفظ PNG</button>
            </div>
            <button type="button" class="nhs-btn nhs-btn-ghost" data-act="canvas-wa-txt">نسخ نص الكرت للواتساب</button>
          </div>
        </div>`;
      return;
    }

    if (m.type === 'printA4') {
      const net = S.prefs.netName || 'SAIF.NET';
      host.innerHTML = `
        <div class="nhs-ov" data-act="close-modal">
          <div class="nhs-sh" data-stop="1" style="max-width:680px">
            <div class="nhs-grab"></div>
            <div class="nhs-sh-head">
              <div>
                <div class="nhs-sh-title">معاينة طباعة A4 (${m.list.length} بطاقة)</div>
                <div class="nhs-sh-meta">تصميم اقتصادي للحبر بدون تداخل خطوط</div>
              </div>
              <button type="button" class="nhs-ico" data-act="close-modal">×</button>
            </div>
            <div class="nhs-a4-grid">
              ${m.list.map((c) => `
                <div class="nhs-a4-card">
                  <h4>${esc(net)}</h4>
                  <b>${esc(c.name)}</b>
                  ${c.password && c.password !== c.name ? `<small>Pass: ${esc(c.password)}</small>` : ''}
                  <small>${esc(c.profile)}${c.limitUptime ? ' • ' + esc(c.limitUptime) : ''}${c.limitBytesText ? ' • ' + esc(c.limitBytesText) : ''}</small>
                </div>`).join('')}
            </div>
            <button type="button" class="nhs-btn nhs-btn-gold" data-act="do-print">🖨 طباعة الصفحة الآن</button>
            <button type="button" class="nhs-btn nhs-btn-ghost" data-act="close-modal">إغلاق</button>
          </div>
        </div>`;
      return;
    }

    if (m.type === 'addProfile') {
      host.innerHTML = `
        <div class="nhs-ov" data-act="close-modal">
          <div class="nhs-sh" data-stop="1">
            <div class="nhs-grab"></div>
            <div class="nhs-sh-title" style="margin-bottom:10px">+ إضافة باقة هوتسبوت جديدة</div>
            <div class="nhs-field"><label>اسم الباقة</label><input id="nhs-p-name" class="nhs-in" placeholder="مثال: 2M-Daily"></div>
            <div class="nhs-field"><label>السرعة (Rate Limit — رفع/تنزيل)</label><input id="nhs-p-rate" class="nhs-in" dir="ltr" placeholder="512k/2M"></div>
            <div class="nhs-grid2">
              <div class="nhs-field"><label>عدد الأجهزة (Shared Users)</label><input id="nhs-p-shared" class="nhs-in" type="number" min="1" value="1"></div>
              <div class="nhs-field"><label>مهلة الجلسة (اختياري)</label><input id="nhs-p-to" class="nhs-in" dir="ltr" placeholder="1d أو 12h"></div>
            </div>
            <button type="button" class="nhs-btn nhs-btn-gold" data-act="submit-prof">✓ حفظ الباقة على الراوتر</button>
            <button type="button" class="nhs-btn nhs-btn-ghost" data-act="close-modal">إلغاء</button>
          </div>
        </div>`;
    }
  }

  function renderAll() {
    if (!S.root || !S.open) return;
    syncBusyUI();
    renderStats();
    renderTabs();
    renderControls();
    renderMain();
    renderSheet();
    if (!S.modal || S.modal.type !== 'canvas') renderModal();
  }

  /* -------------------- تفويض الأحداث -------------------- */
  function onInput(e) {
    if (e.target && e.target.id === 'nhs-q') {
      const val = e.target.value;
      clearTimeout(S.searchTimer);
      S.searchTimer = setTimeout(() => {
        S.search = val;
            renderMain();
      }, 150);
    }
  }

  function onChange(e) {
    const chg = e.target && e.target.dataset && e.target.dataset.chg;
    if (!chg) return;
    if (chg === 'asort') { S.activeSort = e.target.value; renderMain(); }
    else if (chg === 'uprof') { S.userProfile = e.target.value; renderMain(); }
  }

  function onClick(e) {
    const stopEl = e.target.closest('[data-stop]');
    const btn = e.target.closest('[data-act]');
    if (!btn || btn.disabled) return;
    if (stopEl && !stopEl.contains(btn)) return;

    const act = btn.dataset.act;
    const id = btn.dataset.id || '';

    if (act === 'close') close();
    else if (act === 'refresh') refresh(false);
    else if (act === 'go-gen') { S.tab = 'generate'; renderTabs(); renderControls(); renderMain(); }
    else if (act === 'tab') { S.tab = btn.dataset.t; S.search = ''; renderTabs(); renderControls(); renderMain(); }
    else if (act === 'uflt') { S.userFilter = btn.dataset.f; renderControls(); renderMain(); }
    else if (act === 'hflt') { S.hostFilter = btn.dataset.f; renderControls(); renderMain(); }
    else if (act === 'copy-code') {
      e.stopPropagation();
      copyText(btn.dataset.code || '').then(() => toast(`تم نسخ الكود ${btn.dataset.code} ✓`, 'ok'));
    }
    else if (act === 'sheet-active') { S.sheet = { kind: 'active', id }; renderSheet(); }
    else if (act === 'sheet-user') { S.sheet = { kind: 'user', id }; renderSheet(); }
    else if (act === 'sheet-host') { S.sheet = { kind: 'host', id }; renderSheet(); }
    else if (act === 'close-sheet') { S.sheet = null; renderSheet(); }
    else if (act === 'close-modal') { S.modal = null; renderModal(); }
    else if (act === 'op-stop') { S.opStop = true; btn.textContent = 'جاري الإيقاف...'; }
    else if (act === 'chk') { btn.classList.toggle('on'); }
    else if (act === 'set-in') {
      const inp = q('#' + btn.dataset.t);
      if (inp) inp.value = btn.dataset.v;
    }
    else if (act === 'confirm-kick') {
      const dis = btn.dataset.dis === '1';
      S.modal = {
        type: 'confirm',
        title: dis ? 'فصل وتعطيل الكرت' : 'فصل الجلسة',
        body: dis ? 'سيُطرد المتصل الآن ويُعطّل الكرت لمنع إعادة الدخول.' : 'سيُقطع اتصال المتصل الحالي من الهوتسبوت.',
        okText: dis ? 'فصل وتعطيل' : 'فصل الآن',
        danger: true,
        onOk: () => kickActive(id, dis)
      };
      renderModal();
    }
    else if (act === 'confirm-del') {
      S.modal = {
        type: 'confirm',
        title: 'حذف الكرت نهائياً',
        body: 'سيُحذف الكرت من الراوتر ولا يمكن استعادته.',
        okText: 'حذف نهائي',
        danger: true,
        onOk: () => deleteCard(id)
      };
      renderModal();
    }
    else if (act === 'confirm-ok') {
      const fn = S.modal && S.modal.onOk;
      S.modal = null; renderModal();
      if (fn) fn();
    }
    else if (act === 'card-wa') {
      const c = S.cards.find((x) => x.id === id);
      if (c) copyText(formatWhatsAppVoucher(c)).then(() => toast('تم نسخ رسالة الكرت للواتساب ✓', 'ok'));
    }
    else if (act === 'card-canvas') {
      const c = S.cards.find((x) => x.id === id);
      if (c) openCanvasModal(c);
    }
    else if (act === 'card-toggle') { toggleCard(id, btn.dataset.dis === '1'); }
    else if (act === 'card-reset') { resetCardCounters(id); }
    else if (act === 'open-clean') { S.modal = { type: 'clean' }; renderModal(); }
    else if (act === 'do-clean') {
      const exp = q('#nhs-chk-exp') && q('#nhs-chk-exp').classList.contains('on');
      const dis = q('#nhs-chk-dis') && q('#nhs-chk-dis').classList.contains('on');
      bulkCleanupCards(exp, dis);
    }
    else if (act === 'do-gen') {
      generateCards({
        netName: (q('#nhs-g-net') || {}).value || 'SAIF.NET',
        profile: (q('#nhs-g-prof') || {}).value || 'default',
        count: (q('#nhs-g-cnt') || {}).value || '1',
        server: (q('#nhs-g-srv') || {}).value || 'all',
        charset: (q('#nhs-g-set') || {}).value || 'num',
        len: (q('#nhs-g-len') || {}).value || '6',
        prefix: (q('#nhs-g-pre') || {}).value || '',
        pwdMode: (q('#nhs-g-pwd') || {}).value || 'none',
        limitUptime: (q('#nhs-g-time') || {}).value || '',
        limitBytesVal: (q('#nhs-g-bval') || {}).value || '',
        limitBytesUnit: (q('#nhs-g-bunit') || {}).value || 'GB',
        comment: (q('#nhs-g-cmt') || {}).value || ''
      });
    }
    else if (act === 'copy-gen') {
      if (!S.genResults.length) return;
      const txt = S.genResults.length === 1 ? formatWhatsAppVoucher(S.genResults[0]) : formatWhatsAppBatch(S.genResults);
      copyText(txt).then(() => toast('تم نسخ الكروت للواتساب ✓', 'ok'));
    }
    else if (act === 'gen-canvas') { if (S.genResults[0]) openCanvasModal(S.genResults[0]); }
    else if (act === 'gen-canvas-idx') {
      const c = S.genResults[Number(btn.dataset.idx)];
      if (c) openCanvasModal(c);
    }
    else if (act === 'gen-print') { openPrintA4(S.genResults); }
    else if (act === 'do-print') { try { w.print(); } catch (_) { toast('الطباعة غير مدعومة في هذا المتصفح', 'err'); } }
    else if (act === 'canvas-save') { saveOrShareCanvas('save'); }
    else if (act === 'canvas-share') { saveOrShareCanvas('share'); }
    else if (act === 'canvas-wa-txt') {
      const c = S.modal && S.modal.card;
      if (c) copyText(formatWhatsAppVoucher(c)).then(() => toast('تم نسخ النص للواتساب ✓', 'ok'));
    }
    else if (act === 'open-add-prof') { S.modal = { type: 'addProfile' }; renderModal(); }
    else if (act === 'submit-prof') {
      addProfile({
        name: (q('#nhs-p-name') || {}).value || '',
        rate: (q('#nhs-p-rate') || {}).value || '',
        shared: (q('#nhs-p-shared') || {}).value || '1',
        timeout: (q('#nhs-p-to') || {}).value || ''
      });
    }
    else if (act === 'do-bypass') { bypassHost(id); }
    else if (act === 'do-rmhost') { removeHost(id); }
    else if (act === 'rm-bind') { removeBinding(id); }
  }

  function ensureDom() {
    if (!d.getElementById('nhs-css-v1')) {
      const st = d.createElement('style');
      st.id = 'nhs-css-v1';
      st.textContent = CSS;
      d.head.appendChild(st);
    }
    if (!S.root) {
      S.root = d.createElement('div');
      S.root.id = 'nhs-root';
      S.root.className = 'nhs-root';
      S.root.hidden = true;
      S.root.innerHTML = SHELL;
      S.root.addEventListener('click', onClick);
      S.root.addEventListener('input', onInput);
      S.root.addEventListener('change', onChange);
      d.body.appendChild(S.root);
    }
  }

  /* -------------------- الواجهة العامة -------------------- */
  async function open(opts) {
    if (opts) S.opts = opts;
    ensureDom();
    S.open = true;
    S.sheet = null;
    S.modal = null;
    S.tab = 'users';
    S.search = '';
    S.userFilter = 'all';
    S.userProfile = '';
    S.root.hidden = false;
    renderAll();
    await refresh(false);
  }

  function handleBack() {
    if (S.modal) { S.modal = null; renderModal(); return true; }
    if (S.sheet) { S.sheet = null; renderSheet(); return true; }
    if (S.open) { close(); return true; }
    return false;
  }

  function close() {
    S.open = false;
    S.opStop = true;
    S.sheet = null;
    S.modal = null;
    clearTimeout(S.toastTimer);
    clearTimeout(S.searchTimer);
    if (S.root) {
      renderSheet();
      renderModal();
      S.root.hidden = true;
    }
    if (typeof S.opts.onClose === 'function') {
      try { S.opts.onClose(); } catch (_) {}
    }
  }

  w.NovaHotspotPro = { open, close, refresh, handleBack };
})(window, document);
