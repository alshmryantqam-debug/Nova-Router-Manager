/*!
 * network_doctor.js — طبيب الشبكة (NovaNetworkDoctor)
 * MikroTik RouterOS v7 عبر Binary API — ملف مستقل بلا أي مكتبات خارجية
 *
 * NovaNetworkDoctor.open({ runCmd, onPauseLive, onResumeLive, onClose })
 * NovaNetworkDoctor.runFullScan()
 * NovaNetworkDoctor.close()
 *
 * عقد الجسر: cmd(path, {key: value}) ويعيد (أو يعد بإعادة) مصفوفة صفوف أو {ok,data,error} أو نص JSON.
 * الأعلام مثل once و stats تُرسل بقيمة فارغة.
 */
(function (w, d) {
  'use strict';

  const STOP = { stop: true };
  const FULL = '/FF:FF:FF:FF:FF:FF';
  const TAG = 'NOVA_DOC_BLOCK:';
  const LS_PORTS = 'ndoc_excluded_ports';
  const LS_SNOOP = 'ndoc_snoop_backup';
  const ROGUE_IPS = ['192.168.0.1', '192.168.1.1', '192.168.100.1', '192.168.31.1'];
  const MAC_ONE = /^([0-9A-F]{2}:){5}[0-9A-F]{2}$/;
  const RANK = { crit: 0, warn: 1, info: 2, ok: 3 };
  const SEV_NAME = { crit: 'حرج', warn: 'تحذير', info: 'ملاحظة', ok: 'سليم' };
  const RING = 326.73;

  const S = {
    opts: {}, root: null, busy: false, run: 0, tok: 0, opStop: false, paused: 0, queue: Promise.resolve(),
    findings: [], seq: 0, filter: 'all', tiles: [], pct: 0, score: null, scanning: false, scanned: false,
    partial: false, blocks: [], history: [], logCache: null, meta: {}, modal: null, running: null,
    shown: 0, raf: 0, toastTimer: 0
  };

  /* ───────────── أدوات عامة ───────────── */
  const sleep = ms => new Promise(r => setTimeout(r, ms));
  const esc = v => String(v == null ? '' : v).replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
  const yes = v => v === true || v === 'true' || v === 'yes';
  const num = v => { const n = parseFloat(v); return isFinite(n) ? n : 0; };
  const pc = (a, b) => (b > 0 ? Math.round(a / b * 100) : 0);
  const up = v => String(v || '').toUpperCase();
  const noop = () => {};

  function size(v) {
    let b = num(v), i = 0;
    const u = ['B', 'KB', 'MB', 'GB'];
    while (b >= 1024 && i < 3) { b /= 1024; i++; }
    return (i ? b.toFixed(1) : b) + ' ' + u[i];
  }

  /* مدد RouterOS: ‏1w2d3h4m5s أو 00:00:01 أو 23ms456us ← ثوانٍ */
  function secs(v) {
    let s = String(v || ''), t = 0, m;
    const clock = s.match(/(\d+):(\d+):(\d+)/);
    if (clock) { t += clock[1] * 3600 + clock[2] * 60 + Number(clock[3]); s = s.replace(clock[0], ''); }
    const unit = { w: 604800, d: 86400, h: 3600, m: 60, s: 1, ms: 0.001, us: 0.000001 };
    const re = /(\d+)(ms|us|w|d|h|m|s)/g;
    while ((m = re.exec(s))) t += m[1] * unit[m[2]];
    return t;
  }

  function ip2n(ip) {
    const p = String(ip || '').split('.');
    if (p.length !== 4) return null;
    let n = 0;
    for (let i = 0; i < 4; i++) {
      const x = Number(p[i]);
      if (p[i] === '' || !(x >= 0 && x <= 255)) return null;
      n = n * 256 + x;
    }
    return n;
  }

  function cidrRange(text) {
    const a = String(text).trim().split('/');
    const base = ip2n(a[0]);
    if (base === null) return null;
    const block = Math.pow(2, 32 - (a[1] === undefined ? 32 : Number(a[1])));
    const start = Math.floor(base / block) * block;
    return [start, start + block - 1];
  }

  function poolSize(ranges) {
    const list = String(ranges || '').split(',').map(part => {
      if (part.indexOf('-') < 0) return cidrRange(part);
      const e = part.split('-').map(x => ip2n(x.trim()));
      return e[0] === null || e[1] === null ? null : [e[0], e[1]];
    }).filter(Boolean).sort((a, b) => a[0] - b[0]);
    let total = 0, end = -1;
    list.forEach(r => {
      const from = Math.max(r[0], end + 1);
      if (r[1] >= from) total += r[1] - from + 1;
      end = Math.max(end, r[1]);
    });
    return total;
  }

  const inNet = (ip, cidr) => {
    const r = cidrRange(cidr), x = ip2n(ip);
    return !!r && x !== null && x >= r[0] && x <= r[1];
  };

  function lsGet(k) { try { return w.localStorage.getItem(k) || ''; } catch (e) { return ''; } }
  function lsSet(k, v) { try { w.localStorage.setItem(k, v); return true; } catch (e) { return false; } }
  const excluded = () => new Set(lsGet(LS_PORTS).split('\n').filter(Boolean));

  /* نسخ تراجع Snooping: سطر لكل بردج  id~name~prev~portId=prev,portId=prev */
  function snoopBackups() {
    return lsGet(LS_SNOOP).split('\n').filter(Boolean).map(line => {
      const p = line.split('~');
      return {
        id: p[0], name: p[1], prev: p[2],
        ports: (p[3] || '').split(',').filter(Boolean).map(x => { const k = x.split('='); return { id: k[0], prev: k[1] }; })
      };
    });
  }
  const saveBackups = list => lsSet(LS_SNOOP, list.map(b =>
    [b.id, b.name, b.prev, b.ports.map(p => p.id + '=' + p.prev).join(',')].join('~')).join('\n'));

  /* ───────────── طبقة الأوامر ───────────── */
  const good = data => ({ ok: true, data: data, error: '' });
  const bad = error => ({ ok: false, data: [], error: error });

  function errText(e) {
    let s = typeof e === 'string' ? e : (e && (e.message || e.error || e['!trap'])) || '';
    s = String(s).replace(/[{}\[\]"]/g, '').trim();
    if (!s || /object Object/.test(s)) return 'خطأ غير معروف';
    if (/timeout|timed out/i.test(s)) return 'انتهت مهلة الرد';
    if (/permission|not allowed|policy/i.test(s)) return 'صلاحيات المستخدم لا تكفي';
    if (/no such command/i.test(s)) return 'الأمر غير متوفر على هذا الجهاز';
    if (/refused|closed|reset by|broken pipe|socket|not connected/i.test(s)) return 'انقطع الاتصال بالراوتر';
    return s.slice(0, 140);
  }

  function normalize(r) {
    if (typeof r === 'string') {
      const t = r.trim();
      if (!t || /^(ok|done|!done|success)$/i.test(t)) return good([]);
      if (t.charAt(0) !== '[' && t.charAt(0) !== '{') return bad(errText(t));
      try { r = JSON.parse(t); } catch (e) { return bad('رد غير مفهوم من الجسر'); }
    }
    if (r === null || r === undefined) return bad('لا يوجد رد من الجسر');
    if (Array.isArray(r)) {
      const trap = r.filter(x => x && (x['!trap'] !== undefined || x['!fatal'] !== undefined || x.type === '!trap'))[0];
      return trap ? bad(errText(trap)) : good(r.filter(x => x && typeof x === 'object'));
    }
    if (typeof r !== 'object') return bad('رد غير مفهوم من الجسر');
    if (r.ok === false || r.success === false || r.error || r['!trap'] !== undefined) return bad(errText(r.error || r.message || r));
    const data = r.data !== undefined ? r.data : r.result;
    if (Array.isArray(data) || typeof data === 'string') return normalize(data);
    if (data && typeof data === 'object') return good([data]);
    return good(r.ok === true || r.success === true ? [] : [r]);
  }

  function invoke(path, params, ms) {
    return new Promise(resolve => {
      let done = false;
      const finish = r => { if (!done) { done = true; clearTimeout(timer); resolve(r); } };
      const timer = setTimeout(() => finish(bad('انتهت مهلة الرد')), ms);
      try {
        const runner = S.opts.runCmd || (w.NA && w.NA.cmd ? w.NA.cmd.bind(w.NA) : null);
        if (!runner) return finish(bad('جسر RouterOS غير متاح'));
        Promise.resolve(runner(path, params)).then(r => finish(normalize(r)), e => finish(bad(errText(e))));
      } catch (e) { finish(bad(errText(e))); }
    });
  }

  /* أمر واحد في كل مرة على منفذ 8728 */
  function api(path, params, ms) {
    const p = path.charAt(0) === '/' ? path : '/' + path;
    const job = S.queue.then(() => invoke(p, params || {}, ms || 15000));
    S.queue = job.then(noop, noop);
    return job;
  }

  async function must(path, params, ms) {
    const r = await api(path, params, ms);
    if (!r.ok) throw new Error(r.error);
    return r.data;
  }

  const stopCheck = () => { if (S.tok !== S.run) throw STOP; };

  async function need(path, params, ms) {
    stopCheck();
    await sleep(15);
    const r = await api(path, params, ms);
    stopCheck();
    if (!r.ok) throw new Error(r.error);
    return r.data;
  }

  async function withLive(job) {
    const o = S.opts;
    try {
      if (S.paused++ === 0 && o.onPauseLive) await o.onPauseLive();
      return await job();
    } finally {
      if (--S.paused === 0 && o.onResumeLive) {
        try { await o.onResumeLive(); } catch (e) { toast('تعذّر استئناف البث الحي'); }
      }
    }
  }

  async function getLog() {
    if (!S.logCache) S.logCache = (await need('/log/print', {}, 30000)).slice(-150);
    return S.logCache;
  }

  /* ═════════════ 1) العتاد ═════════════ */
  const SENSOR = { 'cpu-temperature': 'المعالج', 'switch-temperature': 'السويتش', 'sfp-temperature': 'وحدة SFP', temperature: 'الجهاز' };

  async function scanHardware(c) {
    const r = (await need('/system/resource/print'))[0];
    if (!r) throw new Error('الراوتر لم يُرجع بيانات الموارد');
    S.meta = { board: r['board-name'] || '', version: r.version || '', uptime: r.uptime || '' };

    let cpu = num(r['cpu-load']);
    if (cpu > 75) {
      await sleep(1200);
      const again = await c.opt('حمل المعالج', '/system/resource/print');
      if (again && again[0]) cpu = Math.round((cpu + num(again[0]['cpu-load'])) / 2);
    }
    if (cpu > 75) c.add(cpu > 90 ? 'crit' : 'warn', 'حمل مرتفع على المعالج', 'المعالج مرتفع في قراءتين متتاليتين.',
      'بطء التصفح وتأخر استجابة الخدمات.', [['المعالج', cpu + '%']], { tip: 'راجع قواعد الجدار الناري والطوابير.' });

    const memTotal = num(r['total-memory']), memFree = pc(num(r['free-memory']), memTotal);
    if (memTotal && memFree < 15) c.add('warn', 'الذاكرة الحرة منخفضة', 'المتاح أقل من 15% من الذاكرة.',
      'احتمال توقف خدمات أو إعادة تشغيل مفاجئة.', [['المتاح', memFree + '%']], { tip: 'قلّل الكاش والسكربتات وراقب تسرّب الذاكرة.' });

    const hdd = num(r['total-hdd-space']);
    const used = hdd ? pc(hdd - num(r['free-hdd-space']), hdd) : 0;
    if (used > 75) c.add(used > 88 ? 'crit' : 'warn', 'التخزين الداخلي يكاد يمتلئ', 'تراكم ملفات وسجلات على ذاكرة الجهاز.',
      'قد يفشل حفظ الإعدادات أو تتلف بيانات الهوتسبوت.', [['الامتلاء', used + '%'], ['المتبقي', size(r['free-hdd-space'])]],
      { fix: { type: 'disk' }, tip: 'احذف ملفات supout والنسخ الاحتياطية القديمة.' });

    const health = await c.opt('الحساسات', '/system/health/print');
    const sensors = [];
    (health || []).forEach(x => {
      if (x.name !== undefined && x.value !== undefined) sensors.push([x.name, x.value]);
      else Object.keys(x).forEach(k => { if (k.charAt(0) !== '.') sensors.push([k, x[k]]); });
    });
    let hottest = 0;
    sensors.forEach(pair => {
      const name = pair[0], val = num(pair[1]);
      if (/temperature/.test(name)) {
        const sfp = /sfp/.test(name); /* وحدات SFP تتحمل حرارة أعلى من اللوحة */
        const hi = sfp ? 80 : 65, max = sfp ? 90 : 75;
        hottest = Math.max(hottest, val);
        if (val > hi) c.add(val > max ? 'crit' : 'warn', 'حرارة مرتفعة', 'تهوية ضعيفة أو غبار أو مروحة متعبة.',
          'خنق الأداء وتقصير عمر العتاد.', [['الحساس', SENSOR[name] || 'اللوحة'], ['القيمة', val + '°C']], { tip: 'حسّن التهوية ونظّف الجهاز.' });
      } else if (/voltage/.test(name) && val > 0 && val < 11) {
        c.add('warn', 'فولتية منخفضة', 'مصدر الطاقة ضعيف أو الكيبل طويل.', 'إعادة تشغيل عشوائية.', [['الفولتية', val + 'V']], { tip: 'افحص المحوّل وخط الطاقة.' });
      } else if (/^psu\d*-state$/.test(name) && String(pair[1]).toLowerCase() === 'fail') {
        c.add('warn', 'مزوّد طاقة لا يعمل', 'عطل في المزوّد أو كيبله غير موصول.', 'لا توجد طاقة احتياطية.', [['المزوّد', name.replace('-state', '')]], { tip: 'افحص كيبل المزوّد.' });
      }
    });
    return 'المعالج ' + cpu + '%، التخزين ' + used + '%' + (hottest ? '، أعلى حرارة ' + hottest + '°C' : '');
  }

  /* ═════════════ 2) الإنترنت و DNS ═════════════ */
  async function scanWan(c) {
    const routes = await need('/ip/route/print', {}, 25000);
    const defs = routes.filter(r => r['dst-address'] === '0.0.0.0/0');
    const active = defs.filter(r => yes(r.active) && !yes(r.disabled));
    if (!active.length) c.add('crit', 'لا يوجد مسار إنترنت فعّال', 'المسار الافتراضي مفقود أو معطّل أو بوابته لا ترد.',
      'انقطاع الإنترنت عن المشتركين.', [['المسارات الافتراضية', defs.length]], { tip: 'افحص خط المصدر وبوابة المسار 0.0.0.0/0.' });
    defs.filter(r => !yes(r.disabled) && !yes(r.active) && (yes(r.inactive) || yes(r.unreachable) || /unreachable/.test(r['gateway-status'] || '')))
      .forEach(r => c.add('warn', 'خط مصدر لا يمكن الوصول إليه', 'بوابة أحد المسارات الافتراضية غير متاحة.',
        'فقدان خط أساسي أو احتياطي.', [['البوابة', r.gateway || '—']], { tip: 'افحص المنفذ والمودم لهذا الخط.' }));
    const off = defs.filter(r => yes(r.disabled));
    if (off.length) c.add('info', 'مسارات افتراضية معطّلة', 'عُطّلت يدوياً أو بواسطة سكربت.', 'لن تعمل كخط احتياطي.',
      off.slice(0, 4).map(r => ['البوابة', r.gateway || '—']));

    const dnsRows = await c.opt('إعدادات DNS', '/ip/dns/print');
    const dns = dnsRows && dnsRows[0];
    if (dns) {
      if (![dns.servers, dns['dynamic-servers'], dns['use-doh-server']].filter(Boolean).length)
        c.add('crit', 'لا يوجد خادم DNS', 'قائمة الخوادم فارغة.', 'المواقع لا تفتح رغم وجود الإنترنت.', [], { tip: 'أضف خوادم DNS موثوقة.' });
      const fill = pc(num(dns['cache-used']), num(dns['cache-size']));
      if (fill > 90) c.add('warn', 'ذاكرة DNS ممتلئة تقريباً', 'الكاش بلغ حدّه الأقصى.', 'تأخر في فتح المواقع.',
        [['الامتلاء', fill + '%']], { fix: { type: 'dns' }, tip: 'فرّغ الكاش أو ارفع cache-size.' });
    }

    const rows = await c.opt('اختبار البنغ', '/ping', { address: '8.8.8.8', count: '3' }, 15000);
    let note = 'المسار الافتراضي فعّال';
    if (rows && !rows.length) c.miss.push('اختبار البنغ (بلا نتيجة)');
    if (rows && rows.length) {
      const last = rows[rows.length - 1];
      const sent = num(last.sent) || rows.length;
      const times = rows.filter(r => r.time && !r.status).map(r => secs(r.time) * 1000);
      const received = last.received !== undefined ? num(last.received) : times.length;
      const loss = Math.max(0, pc(sent - received, sent));
      const avg = last['avg-rtt'] ? Math.round(secs(last['avg-rtt']) * 1000)
        : times.length ? Math.round(times.reduce((a, b) => a + b, 0) / times.length) : 0;
      if (!received) c.add('crit', 'الإنترنت لا يستجيب', 'فُقدت جميع حزم الاختبار إلى 8.8.8.8.', 'انقطاع كامل أو حجب ICMP من المزوّد.',
        [['الفقدان', '100%']], { tip: 'افحص خط المصدر والمودم.' });
      else {
        if (loss > 0) c.add('warn', 'فقدان في الحزم', 'بعض حزم الاختبار لم تعد.', 'تقطّع في الألعاب والمكالمات.',
          [['الفقدان', loss + '%']], { tip: 'افحص الكيبلات وإشبع خط المصدر.' });
        if (avg > 95) c.add('warn', 'استجابة بطيئة', 'زمن الوصول أعلى من 95ms.', 'بطء ملحوظ. تفريغ DNS يفيد فتح المواقع فقط ولا يخفض البنغ.',
          [['متوسط البنغ', avg + 'ms']], { fix: { type: 'dns' }, tip: 'راجع حمل خط المصدر مع المزوّد.' });
        note += '، البنغ ' + avg + 'ms بلا فقدان';
      }
    }
    return note;
  }

  /* ═════════════ 3) الهوتسبوت ومخزون العناوين ═════════════ */
  function classifyCards(list) {
    const expired = [], disabled = [];
    list.forEach(u => {
      if (!u['.id'] || yes(u.dynamic) || yes(u['default']) || u.name === 'default-trial') return;
      const limit = secs(u['limit-uptime']), bytes = num(u['limit-bytes-total']);
      if ((limit > 0 && (limit <= 1 || secs(u.uptime) >= limit)) || (bytes > 0 && num(u['bytes-in']) + num(u['bytes-out']) >= bytes)) expired.push(u);
      else if (yes(u.disabled)) disabled.push(u);
    });
    return { expired: expired, disabled: disabled };
  }
  const CARD_FIELDS = { '.proplist': '.id,name,disabled,dynamic,default,uptime,limit-uptime,limit-bytes-total,bytes-in,bytes-out' };

  async function scanHotspot(c) {
    const pools = await need('/ip/pool/print');
    const usedRows = await need('/ip/pool/used/print', {}, 30000);
    const servers = await c.opt('خوادم الهوتسبوت', '/ip/hotspot/print');
    const hsPools = new Set((servers || []).map(s => s['address-pool']));
    let worst = 0;
    pools.forEach(p => {
      const total = poolSize(p.ranges);
      if (!total) return;
      const used = new Set(usedRows.filter(u => u.pool === p.name).map(u => u.address)).size;
      const fill = pc(used, total);
      worst = Math.max(worst, fill);
      if (fill <= 80) return;
      const next = p['next-pool'] && p['next-pool'] !== 'none' ? p['next-pool'] : '';
      c.add(fill > 92 && !next ? 'crit' : 'warn', hsPools.has(p.name) ? 'عناوين الهوتسبوت توشك على النفاد' : 'مخزون عناوين يوشك على النفاد',
        'العناوين المحجوزة قاربت سعة المخزون.', 'الأجهزة الجديدة لا تحصل على عنوان ولا تظهر صفحة الدخول.',
        [['المخزون', p.name], ['الامتلاء', fill + '%'], ['المستخدم', used + ' من ' + total]].concat(next ? [['التالي', next]] : []),
        { tip: 'وسّع نطاق المخزون أو قلّل مدة الإيجار.' });
    });

    (servers || []).forEach(s => {
      if (yes(s.invalid)) c.add('crit', 'خادم هوتسبوت غير صالح', 'منفذه أو مخزونه أو ملفه مفقود.', 'صفحة الدخول متوقفة.',
        [['الخادم', s.name], ['المنفذ', s['interface'] || '—']], { tip: 'راجع واجهة الخادم ومخزون العناوين.' });
      else if (yes(s.disabled)) c.add('warn', 'خادم هوتسبوت معطّل', 'الخادم موقوف.', 'لا دخول للمشتركين عبره.',
        [['الخادم', s.name], ['المنفذ', s['interface'] || '—']], { tip: 'فعّله إن لم يكن التعطيل مقصوداً.' });
    });

    const users = await c.opt('كروت الهوتسبوت', '/ip/hotspot/user/print', CARD_FIELDS, 45000);
    let count = 0;
    if (users) {
      const k = classifyCards(users);
      const dead = k.expired.length + k.disabled.length;
      count = users.length;
      if (dead) c.add(dead > 150 ? 'warn' : 'info', 'كروت منتهية أو معطّلة متراكمة', 'كروت لم تعد مستخدمة بقيت في قاعدة البيانات.',
        dead > 150 ? 'تثقل قاعدة البيانات وتبطئ الدخول.' : 'العدد ما زال مقبولاً.',
        [['منتهية', k.expired.length], ['معطّلة', k.disabled.length]], { fix: { type: 'cards' }, tip: 'نظّف الكروت المنتهية.' });
    }
    return 'أعلى امتلاء للمخازن ' + worst + '%، الكروت ' + count;
  }

  /* ═════════════ 4) PPPoE ═════════════ */
  async function scanPppoe(c) {
    const servers = await need('/interface/pppoe-server/server/print');
    const active = await c.opt('جلسات PPP', '/ppp/active/print', {}, 25000) || [];
    const secrets = await c.opt('حسابات PPP', '/ppp/secret/print', { '.proplist': '.id,name,disabled,service' }, 30000) || [];
    const users = secrets.filter(s => !s.service || /pppoe|any/.test(s.service));

    servers.filter(s => yes(s.invalid)).forEach(s => c.add('crit', 'خادم PPPoE غير صالح', 'المنفذ المرتبط به غير موجود أو غير مناسب.',
      'المشتركون لا يستطيعون الاتصال.', [['المنفذ', s['interface'] || '—']], { tip: 'راجع واجهة الخادم.' }));
    const disabled = servers.filter(s => yes(s.disabled));
    if (disabled.length) {
      const all = disabled.length === servers.length && users.length > 0;
      c.add(all ? 'crit' : 'warn', all ? 'كل خوادم PPPoE متوقفة' : 'خادم PPPoE معطّل', 'الخادم موقوف.', 'لا اتصال برودباند عبره.',
        disabled.slice(0, 4).map(s => ['المنفذ', s['interface'] || s['service-name']]), { tip: 'فعّل الخادم إن لم يكن التعطيل مقصوداً.' });
    }

    const byName = {}, byCaller = {};
    active.filter(a => a.service === 'pppoe').forEach(a => {
      byName[a.name] = (byName[a.name] || 0) + 1;
      if (a['caller-id']) (byCaller[a['caller-id']] = byCaller[a['caller-id']] || new Set()).add(a.name);
    });
    const dup = Object.keys(byName).filter(n => byName[n] > 1);
    if (dup.length) c.add('warn', 'حسابات مستخدمة في أكثر من جلسة', 'الحساب نفسه متصل من أكثر من مكان.', 'مشاركة اشتراك أو جلسات عالقة.',
      dup.slice(0, 6).map(n => ['الحساب', n + ' ×' + byName[n]]), { tip: 'فعّل one-session-per-host وراجع هذه الحسابات.' });
    Object.keys(byCaller).filter(m => byCaller[m].size > 1).slice(0, 3).forEach(m =>
      c.add('info', 'جهاز واحد يتصل بعدة حسابات', 'عنوان MAC نفسه يظهر في جلسات مختلفة.', 'قد يكون موزّعاً أو إعادة بيع.',
        [['الماك', m], ['الحسابات', Array.from(byCaller[m]).slice(0, 4).join('، ')]]));

    const flap = {};
    let silent = 0, auth = 0;
    (await getLog()).forEach(l => {
      const msg = String(l.message || '');
      const gone = msg.match(/<pppoe-([^>]+)>:.*\bdisconnected/i);
      if (gone) flap[gone[1]] = (flap[gone[1]] || 0) + 1;
      if (/peer is not responding/i.test(msg)) silent++;
      if (/authentication failed/i.test(msg) && /ppp/i.test(l.topics || '')) auth++;
    });
    const shaky = Object.keys(flap).filter(n => flap[n] >= 4).sort((a, b) => flap[b] - flap[a]);
    if (shaky.length) c.add('warn', 'حسابات متقطعة بكثرة', 'انفصلت مراراً ضمن آخر السجل.', 'مشترك متضرر أو وصلة ضعيفة.',
      shaky.slice(0, 6).map(n => ['الحساب', n + ' ×' + flap[n]]), { tip: 'افحص إشارة المشترك وكيبله.' });
    if (silent >= 8) c.add('warn', 'أجهزة لا ترد على الخادم', 'تكررت رسالة peer is not responding.', 'غالباً ضعف وصلة أو انقطاع كهرباء.',
      [['التكرار', silent]], { tip: 'افحص الأبراج والمنافذ المشتركة.' });
    if (auth >= 5) c.add('warn', 'فشل متكرر في مصادقة PPPoE', 'كلمة مرور خاطئة أو حساب موقوف.', 'مشتركون لا يتصلون.',
      [['التكرار', auth]], { tip: 'راجع كلمات المرور وحالة الحسابات.' });

    if (!servers.length) return 'لا يوجد خادم PPPoE على هذا الراوتر';
    return 'الخوادم ' + servers.length + '، الجلسات النشطة ' + active.length + '، الحسابات ' + secrets.length;
  }

  /* ═════════════ 5) الطبقة الثانية ═════════════ */
  const junkArp = a => !!a['.id'] && a.dynamic !== 'false' && a.dynamic !== false &&
    (yes(a.invalid) || a.complete === 'false' || a.complete === false || /^(failed|incomplete)$/.test(a.status || ''));
  const hostPort = h => h['on-interface'] || h['interface'] || '';
  const hostKey = h => up(h['mac-address']) + '|' + (h.bridge || '') + '|' + (h.vid || '');

  async function snapshot() {
    const hosts = await need('/interface/bridge/host/print', {}, 30000);
    const ifs = await need('/interface/print', {}, 20000);
    const at = Date.now();
    const map = {};
    hosts.forEach(h => { if (!yes(h.local) && h['mac-address']) map[hostKey(h)] = hostPort(h); });
    return { at: at, ifs: ifs, map: map, hosts: hosts };
  }

  async function scanL2(c) {
    const skip = excluded();
    const alerts = await c.opt('تنبيهات DHCP', '/ip/dhcp-server/alert/print') || [];
    const addresses = await need('/ip/address/print');
    const arp = await need('/ip/arp/print', {}, 30000);
    const bridges = await need('/interface/bridge/print');
    const ports = await need('/interface/bridge/port/print');
    const ethers = await c.opt('منافذ الإيثرنت', '/interface/ethernet/print') || [];
    c.step(0.3);

    await loadBlocks();
    const blocked = new Set(S.blocks.map(x => x.mac));
    let rogueDhcp = false;
    const seen = new Set();
    const blockFix = m => ({ type: 'block', mac: m });
    alerts.filter(a => !yes(a.disabled)).forEach(a => {
      (String(a['unknown-server'] || '').match(/(?:[0-9a-f]{2}:){5}[0-9a-f]{2}/ig) || []).forEach(raw => {
        const m = up(raw);
        if (seen.has(m) || skip.has(a['interface'])) return;
        seen.add(m);
        /* سجل التنبيه يبقى بعد الحظر، فلا نعدّه خطراً قائماً */
        if (blocked.has(m)) { c.add('info', 'خادم DHCP دخيل محظور', 'قاعدة الحظر مفعّلة.', 'افصل الجهاز من مصدره.', [['الماك', m]]); return; }
        rogueDhcp = true;
        c.add('crit', 'خادم DHCP دخيل على الشبكة', 'راوتر آخر يوزّع العناوين.', 'ترجيع آيبي وانقطاع عند المشتركين.',
          [['الماك', m], ['المنفذ', a['interface'] || '—']], { fix: blockFix(m), tip: 'احظر الماك وافصل الجهاز وفعّل DHCP Snooping.' });
      });
    });

    const nets = addresses.filter(a => !yes(a.disabled) && !yes(a.invalid)).map(a => a.address);
    arp.forEach(a => {
      const m = up(a['mac-address']);
      if (ROGUE_IPS.indexOf(a.address) < 0 || !m || junkArp(a) || seen.has(m) || skip.has(a['interface'])) return;
      if (nets.some(n => inNet(a.address, n))) return;
      seen.add(m);
      if (blocked.has(m)) { c.add('info', 'راوتر دخيل محظور', 'قاعدة الحظر مفعّلة.', 'صحّح توصيله ثم فك الحظر.', [['الماك', m]]); return; }
      c.add('crit', 'راوتر منزلي مقلوب محتمل', 'بوابة منزلية تظهر خارج شبكات الراوتر.', 'ترجيع آيبي وتعارض لدى المشتركين.',
        [['العنوان', a.address], ['الماك', m], ['المنفذ', a['interface'] || '—']], { fix: blockFix(m), tip: 'حدّد المشترك وصحّح توصيل راوتره على منفذ WAN.' });
    });

    const junk = arp.filter(junkArp).length;
    if (junk >= 5) c.add(junk >= 20 ? 'warn' : 'info', 'إدخالات ARP معلّقة', 'عناوين لم يكتمل التعرف عليها.',
      junk >= 20 ? 'قد تدل على مسح شبكة أو أجهزة ضائعة.' : 'عدد قليل وطبيعي غالباً.', [['العدد', junk]], { fix: { type: 'arp' }, tip: 'نظّف الإدخالات المعلّقة.' });

    bridges.forEach(b => {
      const members = ports.filter(p => p.bridge === b.name && !yes(p.disabled));
      if (members.length < 2) return;
      if (!yes(b['dhcp-snooping'])) c.add(rogueDhcp ? 'warn' : 'info', 'DHCP Snooping غير مفعّل', 'البردج يقبل ردود DHCP من أي منفذ.',
        'أي راوتر مقلوب يستطيع توزيع العناوين.', [['البردج', b.name]], { fix: { type: 'snoop', bridge: b.name }, tip: 'فعّله مع تحديد المنافذ الموثوقة.' });
      if (b['protocol-mode'] === 'none') c.add('warn', 'البردج بلا STP', 'بروتوكول منع الحلقات موقوف.', 'أي لوب قد يشلّ الشبكة.',
        [['البردج', b.name]], { tip: 'فعّل RSTP على البردج بعد مراجعة التصميم.' });
    });

    /* قيمة RouterOS الفعلية disable وتعني أن الحماية أوقفت المنفذ */
    ethers.filter(e => /^disable/.test(e['loop-protect-status'] || '') && !skip.has(e.name)).forEach(e =>
      c.add('crit', 'لوب مكتشف والمنفذ موقوف', 'Loop Protect استقبل حزمته فأوقف المنفذ.', 'كل ما خلف المنفذ مقطوع.',
        [['المنفذ', e.name]], { tip: 'أزل الحلقة الفيزيائية خلف هذا المنفذ.' }));

    let roles = ports;
    if (ports.length && !ports.some(p => p.role)) {
      stopCheck();
      const mon = await api('/interface/bridge/port/monitor', { '.id': ports.map(p => p['.id']).join(','), once: '' });
      if (mon.ok) roles = mon.data.map((m, i) => ({ role: m.role, interface: m['interface'] || (ports[i] || {})['interface'] }));
    }
    roles.filter(p => /backup|alternate/.test(p.role || '') && !skip.has(p['interface'])).forEach(p => {
      const backup = /backup/.test(p.role);
      c.add(backup ? 'warn' : 'info', backup ? 'منفذان على المقطع نفسه' : 'مسار بديل يحجبه STP', 'STP يحجب المنفذ لمنع حلقة.',
        backup ? 'يوجد لوب فيزيائي خلف هذا المنفذ.' : 'طبيعي إن كان المسار الاحتياطي مقصوداً.', [['المنفذ', p['interface']]], { tip: 'تأكد من تمديد الكيبلات.' });
    });
    c.step(0.45);

    const a = await snapshot();
    c.step(0.6);
    await sleep(1800);
    const b = await snapshot();
    c.step(0.8);
    const own = new Set(b.ifs.map(i => up(i['mac-address'])));
    let movers = Object.keys(a.map).filter(k => b.map[k] && a.map[k] !== b.map[k] && !own.has(k.split('|')[0]) && !skip.has(a.map[k]) && !skip.has(b.map[k]))
      .map(k => ({ key: k, mac: k.split('|')[0], from: a.map[k], to: b.map[k] }));
    if (movers.length) {
      await sleep(1800);
      const third = await snapshot();
      const pairs = {};
      movers.forEach(m => { m.pair = [m.from, m.to].sort().join(' ⇄ '); pairs[m.pair] = (pairs[m.pair] || 0) + 1; });
      movers.forEach(m => { m.flap = third.map[m.key] === m.from || pairs[m.pair] >= 3; });
      const flapping = movers.filter(m => m.flap);
      flapping.slice(0, 4).forEach(m => c.add('crit', 'قفز ماك بين منفذين', 'العنوان يتنقل ذهاباً وإياباً.', 'لوب مخفي يقطّع الشبكة.',
        [['الماك', m.mac], ['المنفذان', m.pair]], { fix: blockFix(m.mac), tip: 'تتبّع الحلقة بين المنفذين.' }));
      const roam = movers.length - flapping.length;
      if (roam) c.add('info', 'أجهزة غيّرت منفذها', 'انتقال لمرة واحدة.', 'غالباً عميل لاسلكي انتقل بين برجين.', [['العدد', roam]]);
    }

    const dt = Math.max(0.5, (b.at - a.at) / 1000);
    b.ifs.forEach(now => {
      const before = a.ifs.filter(x => x.name === now.name)[0];
      if (!before || skip.has(now.name) || !/^(ether|wlan|wifi)/.test(now.type || '')) return;
      const diff = k => Math.max(0, num(now[k]) - num(before[k]));
      const drop = diff('rx-drop'), packets = diff('rx-packet'), rx = diff('rx-byte'), tx = diff('tx-byte');
      const pps = Math.round(packets / dt), avg = packets ? Math.round(rx / packets) : 0;
      if (drop >= 25) c.add(drop >= 250 ? 'crit' : 'warn', 'إسقاط حزم حي', 'العداد يرتفع أثناء الفحص.', 'تقطّع فعلي على هذا المنفذ.',
        [['المنفذ', now.name], ['المُسقط', drop]], { tip: 'افحص الكيبل وسرعة التفاوض والحمل.' });
      /* رفع كثير من حزم ACK يقابل تحميلاً كبيراً ليس عاصفة */
      if (pps >= 450 && avg <= 175 && tx <= rx * 4) {
        const macs = Object.keys(b.map).filter(k => b.map[k] === now.name).map(k => k.split('|')[0]);
        c.add('crit', 'عاصفة حزم صغيرة', 'سيل حزم صغيرة داخل إلى المنفذ.', 'ارتفاع المعالج وبطء عام.',
          [['المنفذ', now.name], ['حزمة/ثانية', pps], ['متوسط الحجم', avg + ' بايت']],
          { fix: macs.length === 1 ? blockFix(macs[0]) : null, tip: 'افصل المنفذ مؤقتاً وتتبّع المصدر.' });
      }
    });

    return 'لا ترجيع ولا لوب ظاهر، البردجات ' + bridges.length;
  }

  /* ═════════════ 6) الأبراج والصحون ═════════════ */
  async function scanNeighbors(c) {
    const rows = await need('/ip/neighbor/print', {}, 25000);
    const arp = await c.opt('جدول ARP', '/ip/arp/print', {}, 30000) || [];
    const devices = {};
    rows.forEach(n => {
      const m = up(n['mac-address']);
      const direct = [n.address4, n.address].filter(x => ip2n(x) !== null && x !== '0.0.0.0')[0];
      const learned = arp.filter(a => up(a['mac-address']) === m && ip2n(a.address) !== null)[0];
      const ip = direct || (learned && learned.address) || '';
      const key = m || n.identity;
      if (!devices[key] || (!devices[key].ip && ip)) devices[key] = { mac: m, ip: ip, name: n.identity || '', port: n['interface'] || '—' };
    });
    const list = Object.keys(devices).map(k => devices[k]);
    const lost = list.filter(x => !x.ip);
    if (lost.length) c.add('warn', 'أجهزة بلا عنوان IPv4', 'تظهر بالاكتشاف دون عنوان.', 'لا يمكن الدخول إليها للصيانة.',
      [['العدد', lost.length]].concat(lost.slice(0, 6).map(x => [x.name || 'جهاز', x.mac + ' • ' + x.port])), { tip: 'اضبط عنواناً ثابتاً لكل صحن.' });
    const names = {};
    list.forEach(x => { if (x.name) (names[x.name] = names[x.name] || new Set()).add(x.ip || x.mac); });
    const dup = Object.keys(names).filter(n => names[n].size > 1);
    if (dup.length) c.add('warn', 'أسماء أجهزة مكررة', 'أكثر من جهاز يحمل الاسم نفسه.', 'إرباك أثناء الصيانة وتعديل الجهاز الخطأ.',
      dup.slice(0, 6).map(n => ['الاسم', n + ' ×' + names[n].size]), { tip: 'سمِّ كل صحن باسم موقعه.' });
    if (!list.length) c.add('info', 'لم يُكتشف أي جهاز مجاور', 'ربما اكتشاف الجيران موقوف.', 'لا يمكن متابعة الأبراج من هنا.', []);
    return 'المكتشف ' + list.length + ' جهاز';
  }

  /* ═════════════ 7) تحليل السجل ═════════════ */
  const LOG_RULES = [
    ['login', /login failure|denied (winbox|dude)/i],
    ['link', /\blink down\b/i],
    ['dhcpalert', /unknown (dhcp )?server|dhcp.*alert|discovered unknown/i],
    ['dhcp', /without success|no more (free )?addresses|pool .*(empty|exhausted)|failed to give out/i],
    ['loop', /own address as source|probably (a )?loop|loop.?protect|excessive broadcast/i],
    ['ppp', /peer is not responding|ppp.*authentication failed|<pppoe-.*terminating/i],
    ['disk', /not enough space|disk (is )?full|no space|out of disk/i],
    ['crash', /without proper shutdown|power (failure|outage)|watchdog|out of memory|kernel failure/i]
  ];
  const LOG_INFO = {
    login: ['محاولات دخول فاشلة', 'تخمين كلمات مرور أو مدير أخطأ.', 'خطر اختراق الراوتر.', 'قيّد الخدمات بعناوين الإدارة فقط.', 5],
    dhcpalert: ['تنبيهات DHCP دخيل', 'رصد الراوتر خادماً غريباً سابقاً.', 'قد يعود ترجيع الآيبي.', 'فعّل DHCP Snooping.', 1],
    dhcp: ['أخطاء توزيع العناوين', 'فشل في منح عنوان.', 'أجهزة لا تتصل.', 'راجع المخزون ومدة الإيجار.', 3],
    loop: ['مؤشرات لوب في السجل', 'حزم تعود إلى مصدرها.', 'انهيار محتمل للشبكة.', 'افحص التوصيلات الحلقية.', 1],
    ppp: ['أخطاء PPPoE', 'انقطاع أو رفض مصادقة.', 'مشتركون متضررون.', 'افحص الوصلات وبيانات الحسابات.', 5],
    disk: ['أخطاء مساحة القرص', 'تعذّرت الكتابة على الذاكرة.', 'ضياع إعدادات أو بيانات.', 'نظّف التخزين.', 1],
    crash: ['إعادة تشغيل أو انهيار غير طبيعي', 'انقطاع كهرباء أو عطل نظام.', 'توقف الخدمة وتلف محتمل.', 'استخدم UPS وافحص المحوّل.', 1]
  };

  async function scanLogs(c) {
    const skip = excluded();
    const lines = await getLog();
    const hits = {}, links = {}, sources = {}, via = {}, other = {};
    let otherCount = 0;
    lines.forEach(l => {
      const msg = String(l.message || '');
      const rule = LOG_RULES.filter(r => r[1].test(msg))[0];
      if (!rule) {
        if (/error|critical/.test(l.topics || '')) {
          const k = msg.replace(/[0-9a-f]{2}(:[0-9a-f]{2}){5}/ig, 'MAC').replace(/\d+/g, '#').replace(/[{}\[\]"]/g, '').slice(0, 70);
          other[k] = (other[k] || 0) + 1;
          otherCount++;
        }
        return;
      }
      if (rule[0] === 'link') {
        const m = msg.match(/^(.+?):? link down/i);
        const port = m ? m[1].trim() : 'غير معروف';
        if (!skip.has(port)) links[port] = (links[port] || 0) + 1;
        return;
      }
      hits[rule[0]] = (hits[rule[0]] || 0) + 1;
      if (rule[0] === 'login') {
        const from = msg.match(/from ([0-9a-f:.]+)/i), how = msg.match(/via (\w+)/i), denied = msg.match(/denied (\w+)/i);
        if (from) sources[from[1]] = (sources[from[1]] || 0) + 1;
        const service = up(how ? how[1] : denied ? denied[1] : 'أخرى');
        via[service] = (via[service] || 0) + 1;
      }
    });
    const top = o => Object.keys(o).sort((a, b) => o[b] - o[a]);
    Object.keys(hits).forEach(k => {
      const t = LOG_INFO[k], n = hits[k];
      let sev = n >= t[4] ? 'warn' : 'info';
      if ((k === 'login' && n >= 25) || k === 'disk') sev = 'crit';
      const tags = [['التكرار', n]];
      if (k === 'login') {
        top(via).slice(0, 3).forEach(s => tags.push([s, via[s]]));
        top(sources).slice(0, 3).forEach(s => tags.push(['المصدر', s + ' ×' + sources[s]]));
      }
      c.add(sev, t[0] + ' (×' + n + ')', t[1], t[2], tags, { tip: t[3], fix: k === 'disk' ? { type: 'disk' } : null });
    });
    top(links).filter(p => links[p] >= 3).forEach(p => c.add('warn', 'سقوط متكرر لمنفذ (×' + links[p] + ')', 'الرابط ينقطع ويعود.',
      'تقطّع لكل من خلف المنفذ.', [['المنفذ', p], ['التكرار', links[p]]], { tip: 'بدّل الكيبل أو القابس وافحص طاقة الجهاز المقابل.' }));
    if (otherCount) {
      const first = top(other)[0];
      c.add(otherCount >= 10 ? 'warn' : 'info', 'أخطاء أخرى في السجل (×' + otherCount + ')', 'رسائل خطأ غير مصنّفة.', 'راجعها إن تكررت.',
        [['الأكثر تكراراً', first], ['مرّاته', other[first]]], { tip: 'افتح سجل الراوتر للتفاصيل.' });
    }
    return 'فُحص ' + lines.length + ' سطراً بلا أخطاء مؤثرة';
  }

  /* ───────────── محرك الفحص ───────────── */
  const MODULES = [
    ['العتاد', scanHardware, '<rect x="7" y="7" width="10" height="10" rx="2"/><path d="M10 3v4M14 3v4M10 17v4M14 17v4M3 10h4M3 14h4M17 10h4M17 14h4"/>'],
    ['الإنترنت', scanWan, '<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18"/>'],
    ['الهوتسبوت', scanHotspot, '<path d="M3 9a13 13 0 0118 0M6 13a9 9 0 0112 0M9.5 16.5a4 4 0 015 0M12 20h.01"/>'],
    ['البرودباند', scanPppoe, '<path d="M9 3v5M15 3v5M6 8h12v3a6 6 0 01-12 0zM12 17v4"/>'],
    ['اللوب', scanL2, '<path d="M12 3l9 5-9 5-9-5zM3 13l9 5 9-5"/>'],
    ['الأبراج', scanNeighbors, '<path d="M12 11v10M8 21h8M7 5a7 7 0 000 9M17 5a7 7 0 010 9M12 9h.01"/>'],
    ['السجل', scanLogs, '<path d="M6 3h9l4 4v14H6zM9 8h4M9 12h7M9 16h7"/>']
  ];

  function context(i) {
    const c = {
      miss: [],
      add(sev, title, why, impact, tags, extra) {
        const f = Object.assign({ id: 'f' + (++S.seq), mod: i, sev: sev, title: title, why: why, impact: impact, tags: tags || [] }, extra || {});
        S.findings.push(f);
        return f;
      },
      async opt(label, path, params, ms) {
        try { return await need(path, params, ms); } catch (e) {
          if (e === STOP) throw e;
          c.miss.push(label + ' (' + errText(e) + ')');
          return null;
        }
      },
      step(part) { setProgress((i + part) / MODULES.length * 100); }
    };
    return c;
  }

  function computeScore() {
    const per = {};
    let crit = false, warn = false;
    S.findings.forEach(f => {
      if (f.noScore || f.fixed) return;
      if (f.sev === 'crit') crit = true;
      if (f.sev === 'warn') warn = true;
      per[f.mod] = Math.min(36, (per[f.mod] || 0) + (f.sev === 'crit' ? 18 : f.sev === 'warn' ? 6 : 0));
    });
    let score = 100 - Object.keys(per).reduce((a, k) => a + per[k], 0);
    if (crit) score = Math.min(score, 79); else if (warn) score = Math.min(score, 96);
    return Math.max(0, score);
  }

  function runFullScan() {
    if (!S.root) open();
    if (S.busy) {
      if (!S.scanning) toast('انتظر انتهاء العملية الحالية');
      return S.running || Promise.resolve(summary());
    }
    S.busy = S.scanning = true;
    S.tok = ++S.run;
    Object.assign(S, { findings: [], tiles: [], logCache: null, score: null, partial: false, scanned: true, filter: 'all', meta: {} });
    paint();
    setProgress(0);
    S.running = (async () => {
      let passed = 0;
      try {
        await withLive(async () => {
          for (let i = 0; i < MODULES.length; i++) {
            stopCheck();
            S.tiles[i] = 'run';
            paintTiles();
            const c = context(i);
            try {
              const note = await MODULES[i][1](c);
              passed++;
              if (!c.miss.length && !S.findings.some(f => f.mod === i && (f.sev === 'crit' || f.sev === 'warn')))
                c.add('ok', MODULES[i][0] + ': سليم', note, '', []);
            } catch (e) {
              if (e === STOP) throw e;
              c.add('warn', 'تعذّر فحص ' + MODULES[i][0], errText(e), 'هذه الوحدة خارج التقييم.', [], { noScore: true });
            }
            if (c.miss.length) c.add('info', 'بيانات لم تُقرأ', c.miss.join('، '), 'هذا الجزء لم يدخل في التقييم.', [], { noScore: true });
            const own = S.findings.filter(f => f.mod === i);
            S.tiles[i] = own.some(f => f.sev === 'crit') ? 'crit' : own.some(f => f.sev === 'warn') || c.miss.length ? 'warn' : 'ok';
            S.score = passed ? computeScore() : null;
            setProgress((i + 1) / MODULES.length * 100);
            paint();
          }
        });
      } catch (e) {
        S.partial = true;
        if (e !== STOP) toast(errText(e));
        S.tiles = S.tiles.map(t => (t === 'run' ? undefined : t));
      } finally {
        S.busy = S.scanning = false;
        S.score = passed ? computeScore() : null;
        S.running = null;
        paint();
      }
      return summary();
    })();
    return S.running;
  }

  const counts = () => S.findings.reduce((a, f) => { a[f.sev]++; return a; }, { crit: 0, warn: 0, info: 0, ok: 0 });
  const summary = () => Object.assign({ score: S.score, partial: S.partial }, counts());

  /* ───────────── الإصلاحات ───────────── */
  async function operate(title, job, finding) {
    if (S.busy) return toast('انتظر انتهاء العملية الحالية');
    S.busy = true;
    S.opStop = false;
    paintControls();
    let result = null;
    try { result = await withLive(job); }
    catch (e) { result = { ok: false, text: 'فشل التنفيذ: ' + errText(e) }; }
    finally { S.busy = false; }
    closeModal(false);
    if (result) {
      S.history.unshift({ title: title, ok: result.ok, text: result.text, at: new Date().toLocaleTimeString('ar-IQ') });
      if (finding) { finding.done = result.text; finding.fixed = !!result.resolved; }
      if (S.scanned && S.score !== null) S.score = computeScore();
      paint();
      await modal({ title: result.ok ? 'نتيجة التنفيذ' : 'لم يكتمل الإصلاح', text: result.text });
    }
    paint();
    return result;
  }

  async function removeEach(path, list, title) {
    const tick = progressBox(title);
    let ok = 0, fail = 0, streak = 0, error = '';
    for (let i = 0; i < list.length; i++) {
      if (S.opStop || !S.root) break;
      const r = await api(path, { '.id': list[i]['.id'] });
      if (r.ok) { ok++; streak = 0; } else { fail++; error = r.error; streak++; }
      tick(i + 1, list.length);
      if (streak >= 5) break;
      if (i % 10 === 0) await sleep(0);
    }
    return { ok: ok, fail: fail, stopped: ok + fail < list.length, text: 'حُذف ' + ok + ' من ' + list.length + (fail ? '، فشل ' + fail + ' (' + error + ')' : '') };
  }

  const checkRow = (value, on, label, side) => '<button class="ndoc-chk' + (on ? ' ndoc-on' : '') + '" data-act="chk" data-v="' + esc(value) + '">' +
    '<i></i><span><bdi>' + esc(label) + '</bdi></span><em>' + esc(side || '') + '</em></button>';

  const fileTime = f => Date.parse(String(f['last-modified'] || f['creation-time'] || '').replace(/\//g, ' ').replace(/^(\d{4}-\d\d-\d\d) /, '$1T')) || 0;

  async function diskUsage() {
    const r = (await must('/system/resource/print'))[0] || {};
    return pc(num(r['total-hdd-space']) - num(r['free-hdd-space']), num(r['total-hdd-space']));
  }

  async function fixDisk() {
    const before = await diskUsage();
    const files = (await must('/file/print', {}, 30000)).filter(f => {
      const n = String(f.name || '').toLowerCase();
      return f['.id'] && /\.(rif|backup)$/.test(n) && !/(^|\/)(hotspot|um5files|user-manager|userman|skins)\//.test(n);
    }).sort((a, b) => num(b.size) - num(a.size));
    if (!files.length) return { ok: false, text: 'لا توجد ملفات دعم أو نسخ احتياطية قابلة للحذف. الامتلاء من ملفات أخرى تحتاج مراجعة يدوية.' };
    const newest = files.filter(f => /\.backup$/i.test(f.name)).sort((a, b) => fileTime(b) - fileTime(a))[0];
    const answer = await modal({
      title: 'تنظيف التخزين', text: 'أحدث نسخة احتياطية غير محددة. الحذف نهائي.', ok: 'حذف المحدد', cancel: 'إلغاء',
      html: '<div class="ndoc-checks">' + files.map(f => checkRow(f['.id'], f !== newest, f.name, size(f.size))).join('') + '</div>'
    });
    const picked = files.filter(f => answer.sel.indexOf(f['.id']) >= 0);
    if (!answer.ok || !picked.length) return null;
    const res = await removeEach('/file/remove', picked, 'حذف الملفات');
    await sleep(800);
    const after = await diskUsage();
    return { ok: res.ok > 0, resolved: after <= 75, text: res.text + '. امتلاء التخزين: ' + before + '% ← ' + after + '%.' };
  }

  async function fixDns() {
    const read = async () => num(((await must('/ip/dns/print'))[0] || {})['cache-used']);
    const before = await read();
    const answer = await modal({ title: 'تفريغ ذاكرة DNS', text: 'سيُعاد بناء الكاش تلقائياً خلال دقائق.', ok: 'تفريغ', cancel: 'إلغاء' });
    if (!answer.ok) return null;
    await must('/ip/dns/cache/flush');
    await sleep(600);
    const after = await read();
    return { ok: true, resolved: true, text: 'تم التفريغ. حجم الكاش: ' + before + ' KiB ← ' + after + ' KiB.' };
  }

  async function fixArp() {
    const list = (await must('/ip/arp/print', {}, 30000)).filter(junkArp);
    if (!list.length) return { ok: true, resolved: true, text: 'لا توجد إدخالات معلّقة الآن.' };
    const answer = await modal({ title: 'تنظيف ARP', text: 'سيُحذف ' + list.length + ' إدخالاً معلّقاً أو فاسداً. الإدخالات الثابتة لا تُمس.', ok: 'تنظيف', cancel: 'إلغاء' });
    if (!answer.ok) return null;
    const res = await removeEach('/ip/arp/remove', list, 'تنظيف ARP');
    const left = (await must('/ip/arp/print', {}, 30000)).filter(junkArp).length;
    return { ok: res.ok > 0, resolved: left < 20, text: res.text + '. المتبقي المعلّق: ' + left + '.' };
  }

  async function fixCards() {
    const users = await must('/ip/hotspot/user/print', CARD_FIELDS, 45000);
    const online = new Set((await must('/ip/hotspot/active/print', {}, 25000)).map(a => a.user));
    const k = classifyCards(users);
    const expired = k.expired.filter(u => !online.has(u.name)), disabled = k.disabled.filter(u => !online.has(u.name));
    if (!expired.length && !disabled.length) return { ok: true, resolved: true, text: 'لا توجد كروت منتهية أو معطّلة قابلة للحذف.' };
    const answer = await modal({
      title: 'تنظيف الكروت', text: 'الحذف نهائي ولا يمكن التراجع عنه. الكروت المعطّلة قد تكون غير مباعة، لذلك لم تُحدَّد.',
      ok: 'أوافق، احذف المحدد', cancel: 'إلغاء',
      html: '<div class="ndoc-checks">' + checkRow('expired', true, 'الكروت المنتهية', expired.length) + checkRow('disabled', false, 'الكروت المعطّلة', disabled.length) + '</div>'
    });
    const list = [].concat(answer.sel.indexOf('expired') >= 0 ? expired : [], answer.sel.indexOf('disabled') >= 0 ? disabled : []);
    if (!answer.ok || !list.length) return null;
    const res = await removeEach('/ip/hotspot/user/remove', list, 'حذف الكروت');
    const after = await must('/ip/hotspot/user/print', CARD_FIELDS, 45000);
    const rest = classifyCards(after);
    return {
      ok: res.ok > 0, resolved: rest.expired.length + rest.disabled.length <= 150,
      text: res.text + (res.stopped ? ' (توقفت العملية)' : '') + '. عدد الكروت: ' + users.length + ' ← ' + after.length + '.'
    };
  }

  /* أجهزة لا يجوز حظرها: الراوتر نفسه، البوابة، وأجهزة المديرين المتصلين */
  async function protectedMacs() {
    const macs = new Set((await must('/interface/print')).map(i => up(i['mac-address'])));
    const ips = new Set();
    (await must('/ip/route/print', {}, 25000)).forEach(r => {
      if (r['dst-address'] === '0.0.0.0/0' && yes(r.active)) [r.gateway, r['immediate-gw']].forEach(g => { if (g) ips.add(String(g).split('%')[0]); });
    });
    (await must('/user/active/print')).forEach(u => { if (u.address) ips.add(u.address); });
    (await must('/ip/arp/print', {}, 30000)).forEach(a => { if (ips.has(a.address)) macs.add(up(a['mac-address'])); });
    return macs;
  }

  async function loadBlocks() {
    const map = {};
    const paths = ['/interface/bridge/filter/print', '/interface/ethernet/switch/rule/print'];
    for (let i = 0; i < paths.length; i++) {
      const r = await api(paths[i]);
      if (!r.ok) { if (i === 0) return; continue; }
      r.data.forEach(x => {
        const note = String(x.comment || '');
        if (note.indexOf(TAG) !== 0) return;
        const m = note.slice(TAG.length);
        const item = map[m] || (map[m] = { mac: m, rules: 0, packets: 0 });
        item.rules++;
        item.packets += num(x.packets);
      });
    }
    S.blocks = Object.keys(map).map(k => map[k]);
  }

  async function fixBlock(raw) {
    const mac = up(raw), note = TAG + mac;
    if (!MAC_ONE.test(mac) || (parseInt(mac.slice(0, 2), 16) & 1)) return { ok: false, text: 'عنوان MAC غير صالح للحظر.' };
    if ((await protectedMacs()).has(mac)) return { ok: false, text: 'رُفض الحظر: العنوان يخص الراوتر أو البوابة أو جهاز مدير متصل الآن.' };
    const rules = await must('/interface/bridge/filter/print');
    if (rules.some(r => r.comment === note)) { await loadBlocks(); return { ok: true, text: 'هذا العنوان محظور مسبقاً.' }; }

    const ports = await must('/interface/bridge/port/print');
    const ethers = (await api('/interface/ethernet/print')).data;
    const chips = {};
    ports.filter(p => !yes(p.disabled) && yes(p['hw-offload'] !== undefined ? p['hw-offload'] : p.hw)).forEach(p => {
      const e = ethers.filter(x => x.name === p['interface'])[0];
      if (e && e['switch']) (chips[e['switch']] = chips[e['switch']] || []).push(e.name);
    });
    const hardware = Object.keys(chips).length > 0;
    const answer = await modal({
      title: 'حظر الجهاز', ok: 'حظر الآن', cancel: 'إلغاء',
      text: 'سيُقطع ' + mac + ' بقاعدتي input و forward. تأكد أنه ليس جهازاً شرعياً قبل المتابعة.',
      html: hardware ? '<p class="ndoc-note">المنافذ تعمل بالتسريع العتادي، وفلتر البردج وحده لا يرى المرور بينها.</p><div class="ndoc-checks">' +
        checkRow('hw', true, 'حظر عتادي أيضاً على شريحة السويتش') + '</div>' : ''
    });
    if (!answer.ok) return null;

    const first = rules.filter(r => !yes(r.dynamic))[0];
    for (const chain of ['input', 'forward']) {
      const p = { chain: chain, 'src-mac-address': mac + FULL, action: 'drop', comment: note };
      if (first) p['place-before'] = first['.id'];
      let r = await api('/interface/bridge/filter/add', p);
      if (!r.ok && first) { delete p['place-before']; r = await api('/interface/bridge/filter/add', p); }
      if (!r.ok) { await loadBlocks(); throw new Error(r.error); }
    }

    let chipText = '';
    if (hardware && answer.sel.indexOf('hw') >= 0) {
      let error = '';
      for (const chip of Object.keys(chips)) {
        const r = await api('/interface/ethernet/switch/rule/add',
          { switch: chip, ports: chips[chip].join(','), 'src-mac-address': mac + FULL, 'new-dst-ports': '', comment: note });
        if (!r.ok) error = r.error;
      }
      chipText = error ? ' تعذّر الحظر العتادي: ' + error + '.' : ' وأُضيف الحظر العتادي في شريحة السويتش.';
    }

    await sleep(2000);
    let stats = await api('/interface/bridge/filter/print', { stats: '' });
    if (!stats.ok) stats = await api('/interface/bridge/filter/print');
    const mine = stats.data.filter(r => r.comment === note);
    const packets = mine.reduce((a, r) => a + num(r.packets), 0);
    await loadBlocks();
    let proof;
    if (mine.length < 2) proof = 'تعذّر التحقق من وجود القاعدتين.';
    else if (packets > 0) proof = 'الصدّ مثبت: أُسقطت ' + packets + ' حزمة خلال ثانيتين.';
    else proof = 'القاعدتان موجودتان لكن العداد صفر: الجهاز صامت الآن' + (hardware ? ' أو أن مروره يُعالج عتادياً.' : '.');
    return { ok: mine.length >= 2, resolved: packets > 0, text: proof + chipText };
  }

  async function unblock(mac) {
    const answer = await modal({ title: 'فك الحظر', text: 'سيعود الجهاز ' + mac + ' إلى الشبكة.', ok: 'فك الحظر', cancel: 'إلغاء' });
    if (!answer.ok) return null;
    let removed = 0;
    const paths = ['/interface/bridge/filter', '/interface/ethernet/switch/rule'];
    for (let i = 0; i < paths.length; i++) {
      const r = await api(paths[i] + '/print');
      if (!r.ok) { if (i === 0) throw new Error(r.error); continue; }
      for (const x of r.data.filter(y => y.comment === TAG + mac)) {
        await must(paths[i] + '/remove', { '.id': x['.id'] });
        removed++;
      }
    }
    await loadBlocks();
    return { ok: true, text: 'فُك الحظر وأُزيلت ' + removed + ' قاعدة.' };
  }

  async function fixSnoop(name) {
    const bridge = (await must('/interface/bridge/print')).filter(b => b.name === name)[0];
    if (!bridge) return { ok: false, text: 'البردج لم يعد موجوداً.' };
    if (yes(bridge['dhcp-snooping'])) return { ok: true, resolved: true, text: 'DHCP Snooping مفعّل مسبقاً.' };
    const ports = (await must('/interface/bridge/port/print')).filter(p => p.bridge === name && !yes(p.disabled));
    const skip = excluded();
    const answer = await modal({
      title: 'تفعيل DHCP Snooping', ok: 'تفعيل', cancel: 'إلغاء',
      text: 'حدّد المنافذ الموثوقة: التي يأتي منها خادم DHCP الشرعي أو سويتش رئيسي. قد يتوقف المرور لحظياً.',
      html: '<div class="ndoc-checks">' + ports.map(p => checkRow(p['.id'], yes(p.trusted) || skip.has(p['interface']), p['interface'])).join('') + '</div>'
    });
    if (!answer.ok) return null;
    if (!answer.sel.length) {
      const sure = await modal({ title: 'لا يوجد منفذ موثوق', text: 'تابع فقط إذا كان خادم DHCP هو هذا الراوتر نفسه.', ok: 'متابعة', cancel: 'إلغاء' });
      if (!sure.ok) return null;
    }
    const backups = snoopBackups();
    if (!backups.some(b => b.id === bridge['.id'])) {
      backups.push({ id: bridge['.id'], name: name, prev: 'no', ports: ports.map(p => ({ id: p['.id'], prev: yes(p.trusted) ? 'yes' : 'no' })) });
      if (!saveBackups(backups)) return { ok: false, text: 'لم يُنفذ شيء: تعذّر حفظ نسخة التراجع. فعّل DOM Storage في WebView.' };
    }
    try {
      for (const p of ports) {
        const want = answer.sel.indexOf(p['.id']) >= 0;
        if (want !== yes(p.trusted)) await must('/interface/bridge/port/set', { '.id': p['.id'], trusted: want ? 'yes' : 'no' });
      }
      await must('/interface/bridge/set', { '.id': bridge['.id'], 'dhcp-snooping': 'yes' });
    } catch (e) {
      for (const p of ports) await api('/interface/bridge/port/set', { '.id': p['.id'], trusted: yes(p.trusted) ? 'yes' : 'no' });
      throw e;
    }
    const check = (await must('/interface/bridge/print')).filter(b => b.name === name)[0];
    const on = check && yes(check['dhcp-snooping']);
    return { ok: on, resolved: on, text: on ? 'تأكد التفعيل على ' + name + ' مع ' + answer.sel.length + ' منفذ موثوق. التراجع متاح في تبويب الإصلاحات.' : 'أُرسل الأمر لكن الحالة لم تتغير.' };
  }

  async function rollback(id) {
    const backup = snoopBackups().filter(b => b.id === id)[0];
    if (!backup) return { ok: false, text: 'لا توجد نسخة تراجع.' };
    const answer = await modal({ title: 'التراجع عن Snooping', text: 'ستعود إعدادات ' + backup.name + ' السابقة.', ok: 'تراجع', cancel: 'إلغاء' });
    if (!answer.ok) return null;
    await must('/interface/bridge/set', { '.id': backup.id, 'dhcp-snooping': backup.prev });
    let failed = 0;
    for (const p of backup.ports) if (!(await api('/interface/bridge/port/set', { '.id': p.id, trusted: p.prev })).ok) failed++;
    if (!failed) saveBackups(snoopBackups().filter(b => b.id !== id));
    return { ok: !failed, text: failed ? 'أُوقف Snooping، وتعذّرت استعادة ' + failed + ' منفذ.' : 'استُعيدت الإعدادات السابقة.' };
  }

  function startFix(id) {
    const f = S.findings.filter(x => x.id === id)[0];
    if (!f || !f.fix) return;
    const x = f.fix;
    const jobs = {
      disk: fixDisk, dns: fixDns, arp: fixArp, cards: fixCards,
      block: () => fixBlock(x.mac), snoop: () => fixSnoop(x.bridge)
    };
    operate(f.title, jobs[x.type], f);
  }

  async function choosePorts() {
    if (S.busy) return toast('انتظر انتهاء العملية الحالية');
    S.busy = true;
    let list = null;
    try { list = await withLive(() => must('/interface/print', {}, 20000)); }
    catch (e) { toast(errText(e)); }
    finally { S.busy = false; }
    if (!list) return;
    const skip = excluded();
    const answer = await modal({
      title: 'المنافذ المستثناة', text: 'المنافذ المحددة لا تدخل في فحص اللوب والعواصف وسقوط الرابط.', ok: 'حفظ', cancel: 'إلغاء',
      html: '<div class="ndoc-checks">' + list.filter(i => /^(ether|wlan|wifi|bond|vlan)/.test(i.type || ''))
        .map(i => checkRow(i.name, skip.has(i.name), i.name, i.comment || '')).join('') + '</div>'
    });
    if (answer.ok) toast(lsSet(LS_PORTS, answer.sel.join('\n')) ? 'حُفظ الاستثناء، ويسري على الفحص القادم' : 'تعذّر الحفظ على هذا الجهاز');
  }

  /* ───────────── التقرير ───────────── */
  function report() {
    const n = counts();
    const out = ['🩺 *تقرير طبيب الشبكة*', '🗓 ' + new Date().toLocaleString('ar-IQ')];
    if (S.meta.board) out.push('🖥 ' + S.meta.board + ' — RouterOS ' + S.meta.version);
    out.push('📊 الدرجة: ' + (S.score === null ? 'غير متاحة' : S.score + '% (' + statusText() + ')') + (S.partial ? ' — فحص غير مكتمل' : ''));
    out.push('🔴 حرج: ' + n.crit + '  🟠 تحذير: ' + n.warn + '  🟢 سليم: ' + n.ok);
    [['crit', '🔴 *أعطال حرجة*'], ['warn', '🟠 *تحذيرات*']].forEach(g => {
      const list = S.findings.filter(f => f.sev === g[0] && !f.fixed);
      if (!list.length) return;
      out.push('', g[1]);
      list.forEach((f, i) => {
        out.push((i + 1) + '. ' + f.title + (f.tags.length ? ' [' + f.tags.slice(0, 3).map(t => t[0] + ': ' + t[1]).join('، ') + ']' : ''));
        out.push('   الأثر: ' + (f.impact || f.why));
        if (f.tip) out.push('   ✅ الحل: ' + f.tip);
      });
    });
    if (!n.crit && !n.warn) out.push('', '✅ لم تُرصد أعطال.');
    if (S.history.length) {
      out.push('', '🛠 *إجراءات نُفذت*');
      S.history.slice(0, 8).forEach(h => out.push((h.ok ? '• ' : '• (لم يكتمل) ') + h.title + ': ' + h.text));
    }
    return out.join('\n');
  }

  function legacyCopy(text) {
    const area = d.createElement('textarea');
    area.value = text;
    area.style.cssText = 'position:fixed;opacity:0;top:0';
    S.root.appendChild(area);
    area.select();
    let ok = false;
    try { ok = d.execCommand('copy'); } catch (e) { ok = false; }
    area.remove();
    return ok;
  }

  async function copyReport() {
    if (!S.scanned || S.scanning) return toast('أكمل الفحص أولاً');
    const text = report();
    let ok = false;
    try {
      if (w.navigator.clipboard && w.isSecureContext) { await w.navigator.clipboard.writeText(text); ok = true; }
    } catch (e) { ok = false; }
    if (!ok) ok = legacyCopy(text);
    if (ok) toast('نُسخ التقرير، الصقه في واتساب');
    else modal({ title: 'انسخ التقرير يدوياً', html: '<textarea class="ndoc-report" readonly>' + esc(text) + '</textarea>' });
  }

  /* ───────────── الواجهة ───────────── */
  const CSS = `
.ndoc-app{--bg:#0c0d10;--sf:#14161b;--sf2:#1b1e25;--ln:#2a2d36;--tx:#f1eee6;--mu:#9d988c;--gd:#d9b45f;--gd2:#f7e3a6;--em:#2fc58b;--am:#f29b38;--cr:#ef4f5c;
position:fixed;top:0;right:0;bottom:0;left:0;z-index:2147483000;display:flex;flex-direction:column;background:var(--bg);color:var(--tx);color-scheme:dark;direction:rtl;text-align:right;
font:14px/1.6 system-ui,"Noto Sans Arabic","Segoe UI",Tahoma,sans-serif;padding-top:env(safe-area-inset-top,0px);padding-bottom:env(safe-area-inset-bottom,0px)}
.ndoc-app *{box-sizing:border-box;margin:0;padding:0;letter-spacing:0;-webkit-tap-highlight-color:transparent}
.ndoc-app button{font:inherit;color:inherit;background:none;border:0;cursor:pointer;text-align:inherit}
.ndoc-app button:focus-visible{outline:2px solid var(--gd2);outline-offset:2px}
.ndoc-app bdi{unicode-bidi:isolate}
.ndoc-app .ndoc-head{display:flex;align-items:center;gap:14px;padding:12px 14px;background:linear-gradient(160deg,#1c1a15,#101115 70%);border-bottom:1px solid #3a3222}
.ndoc-app .ndoc-gauge{position:relative;width:96px;height:96px;flex:none}
.ndoc-app .ndoc-gauge svg{width:100%;height:100%;transform:rotate(-90deg)}
.ndoc-app .ndoc-gauge circle{fill:none;stroke-width:9}
.ndoc-app .ndoc-track{stroke:#252830}
.ndoc-app .ndoc-arc{stroke:var(--gd);stroke-linecap:round;stroke-dasharray:${RING};stroke-dashoffset:${RING};transition:stroke-dashoffset .8s cubic-bezier(.2,.8,.2,1),stroke .4s}
.ndoc-app .ndoc-score{position:absolute;top:0;right:0;bottom:0;left:0;display:flex;align-items:center;justify-content:center;font-size:25px;font-weight:800;direction:ltr}
.ndoc-app .ndoc-info{flex:1;min-width:0}
.ndoc-app .ndoc-info h1{font-size:18px;font-weight:800;color:var(--gd2)}
.ndoc-app .ndoc-state{color:var(--mu);font-size:12.5px;margin-bottom:7px}
.ndoc-app .ndoc-badges{display:flex;flex-wrap:wrap;gap:6px}
.ndoc-app .ndoc-badge{font-size:11.5px;padding:2px 9px;border-radius:99px;border:1px solid var(--c);color:var(--c)}
.ndoc-app .ndoc-x{align-self:flex-start;width:36px;height:36px;border-radius:12px;background:var(--sf2);font-size:22px;line-height:36px;text-align:center}
.ndoc-app .ndoc-body{flex:1;overflow-y:auto;-webkit-overflow-scrolling:touch;overscroll-behavior:contain}
.ndoc-app .ndoc-grid{display:grid;grid-template-columns:repeat(7,1fr);gap:5px;padding:12px 10px 10px}
.ndoc-app .ndoc-tile{display:flex;flex-direction:column;align-items:center;gap:3px;padding:7px 0 4px;border:1px solid var(--ln);border-radius:11px;background:var(--sf);color:#65635d;min-width:0}
.ndoc-app .ndoc-tile svg{width:19px;height:19px;fill:none;stroke:currentColor;stroke-width:1.7;stroke-linecap:round;stroke-linejoin:round}
.ndoc-app .ndoc-tile small{font-size:9px;white-space:nowrap}
.ndoc-app .ndoc-t-run{color:var(--gd2);border-color:var(--gd);animation:ndoc-glow 1s ease-in-out infinite alternate}
.ndoc-app .ndoc-t-ok{color:var(--em);border-color:#1f5a44}
.ndoc-app .ndoc-t-warn{color:var(--am);border-color:#6b481f}
.ndoc-app .ndoc-t-crit{color:var(--cr);border-color:#6e2a31}
@keyframes ndoc-glow{from{box-shadow:0 0 0 0 rgba(217,180,95,0)}to{box-shadow:0 0 14px 0 rgba(217,180,95,.45)}}
.ndoc-app .ndoc-bar{height:6px;margin:0 12px;border-radius:9px;background:#22252d;overflow:hidden}
.ndoc-app .ndoc-bar i{display:block;height:100%;width:0;border-radius:9px;background:linear-gradient(270deg,#a67c2e,var(--gd2));transition:width .35s}
.ndoc-app .ndoc-controls{display:flex;align-items:center;gap:8px;padding:10px 12px}
.ndoc-app .ndoc-pct{flex:1;color:var(--mu);font-size:12px}
.ndoc-app .ndoc-btn{min-height:40px;padding:7px 15px;border-radius:12px;border:1px solid var(--ln);background:var(--sf2);text-align:center;font-weight:700;font-size:13px}
.ndoc-app .ndoc-gold{border-color:#f1d68b;background:linear-gradient(135deg,var(--gd2),var(--gd) 55%,#b98d35);color:#1c1606}
.ndoc-app .ndoc-btn:disabled{opacity:.45}
.ndoc-app .ndoc-filters{position:sticky;top:0;z-index:2;display:flex;gap:6px;overflow-x:auto;padding:8px 12px;background:rgba(12,13,16,.97)}
.ndoc-app .ndoc-filter{flex:none;padding:5px 13px;border-radius:99px;border:1px solid var(--ln);color:var(--mu);font-size:12.5px}
.ndoc-app .ndoc-filter.ndoc-on{background:var(--gd);border-color:var(--gd);color:#1c1606;font-weight:800}
.ndoc-app .ndoc-list{padding:4px 12px 16px}
.ndoc-app .ndoc-card{--c:var(--mu);position:relative;margin-bottom:9px;padding:12px 16px 12px 12px;border-radius:14px;background:var(--sf);border:1px solid var(--ln);overflow:hidden}
.ndoc-app .ndoc-card:before{content:"";position:absolute;top:0;bottom:0;right:0;width:4px;background:var(--c)}
.ndoc-app .ndoc-crit{--c:var(--cr)}.ndoc-app .ndoc-warn{--c:var(--am)}.ndoc-app .ndoc-ok{--c:var(--em)}.ndoc-app .ndoc-info-sev{--c:#8a93a8}
.ndoc-app .ndoc-card h3{display:flex;justify-content:space-between;gap:8px;font-size:14.5px;font-weight:800}
.ndoc-app .ndoc-card h3 em{flex:none;font-style:normal;font-size:11px;color:var(--c)}
.ndoc-app .ndoc-card p{font-size:12.5px;color:var(--mu)}
.ndoc-app .ndoc-card p.ndoc-impact{color:#cfcabd}
.ndoc-app .ndoc-tags{display:flex;flex-wrap:wrap;gap:5px;margin-top:7px}
.ndoc-app .ndoc-tags span{max-width:100%;padding:1px 8px;border-radius:7px;background:var(--sf2);font-size:11.5px;overflow-wrap:anywhere}
.ndoc-app .ndoc-tags em{font-style:normal;color:var(--mu);margin-left:5px}
.ndoc-app .ndoc-card .ndoc-btn{margin-top:9px;width:100%}
.ndoc-app .ndoc-card p.ndoc-done{margin-top:8px;padding-top:7px;border-top:1px dashed var(--ln);color:var(--gd2)}
.ndoc-app .ndoc-empty{text-align:center;color:var(--mu);padding:38px 24px}
.ndoc-app .ndoc-foot{padding:9px 12px;border-top:1px solid var(--ln);background:var(--sf)}
.ndoc-app .ndoc-foot .ndoc-btn{width:100%}
.ndoc-app .ndoc-layer{display:none;position:absolute;top:0;right:0;bottom:0;left:0;z-index:5;align-items:flex-end;background:rgba(3,4,6,.74)}
.ndoc-app .ndoc-layer.ndoc-on{display:flex}
.ndoc-app .ndoc-sheet{width:100%;max-height:86%;display:flex;flex-direction:column;gap:11px;padding:18px 16px calc(16px + env(safe-area-inset-bottom,0px));border-radius:22px 22px 0 0;background:#181a20;border-top:2px solid var(--gd)}
.ndoc-app .ndoc-sheet h2{font-size:16px;color:var(--gd2)}
.ndoc-app .ndoc-sheet p{color:#d6d2c7;font-size:13px}
.ndoc-app .ndoc-sheet p.ndoc-note{color:var(--am)}
.ndoc-app .ndoc-sheet .ndoc-bar{margin:0;flex:none}
.ndoc-app .ndoc-checks{overflow-y:auto;min-height:44px}
.ndoc-app .ndoc-chk{display:flex;align-items:center;gap:10px;width:100%;min-height:44px;border-bottom:1px solid var(--ln)}
.ndoc-app .ndoc-chk i{flex:none;width:20px;height:20px;border-radius:6px;border:2px solid #5b5e68}
.ndoc-app .ndoc-chk.ndoc-on i{border-color:var(--gd);background:var(--gd);box-shadow:inset 0 0 0 3px #181a20}
.ndoc-app .ndoc-chk span{flex:1;min-width:0;overflow-wrap:anywhere}
.ndoc-app .ndoc-chk em{font-style:normal;color:var(--mu);font-size:12px}
.ndoc-app .ndoc-row{display:flex;gap:8px;flex:none}
.ndoc-app .ndoc-row .ndoc-btn{flex:1}
.ndoc-app .ndoc-report{width:100%;height:240px;background:var(--bg);color:var(--tx);border:1px solid var(--ln);border-radius:10px;padding:8px;font-size:12px;line-height:1.7;font-family:inherit}
.ndoc-app .ndoc-toast{position:absolute;bottom:76px;right:16px;left:16px;z-index:6;padding:10px 14px;border-radius:12px;background:#262a33;border:1px solid var(--gd);text-align:center;opacity:0;pointer-events:none;transition:opacity .25s}
.ndoc-app .ndoc-toast.ndoc-on{opacity:1}
@media (max-width:360px){.ndoc-app .ndoc-tile small{display:none}.ndoc-app .ndoc-gauge{width:80px;height:80px}}
@media (prefers-reduced-motion:reduce){.ndoc-app *{animation:none!important;transition:none!important}}`;

  const q = sel => (S.root ? S.root.querySelector(sel) : null);

  function shell() {
    return '<header class="ndoc-head"><div class="ndoc-gauge"><svg viewBox="0 0 120 120"><circle class="ndoc-track" cx="60" cy="60" r="52"/>' +
      '<circle class="ndoc-arc" cx="60" cy="60" r="52"/></svg><div class="ndoc-score">—</div></div>' +
      '<div class="ndoc-info"><h1>طبيب الشبكة</h1><div class="ndoc-state"></div><div class="ndoc-badges"></div></div>' +
      '<button class="ndoc-x" data-act="close" aria-label="إغلاق">×</button></header>' +
      '<div class="ndoc-body"><div class="ndoc-grid"></div><div class="ndoc-bar"><i class="ndoc-fill"></i></div>' +
      '<div class="ndoc-controls"><span class="ndoc-pct">0%</span><button class="ndoc-btn" data-act="ports">المنافذ المستثناة</button>' +
      '<button class="ndoc-btn ndoc-gold ndoc-go" data-act="scan">بدء الفحص</button></div>' +
      '<nav class="ndoc-filters"></nav><main class="ndoc-list"></main></div>' +
      '<footer class="ndoc-foot"><button class="ndoc-btn" data-act="report">نسخ تقرير التشخيص للواتساب</button></footer>' +
      '<div class="ndoc-layer"></div><div class="ndoc-toast" role="status"></div>';
  }

  function statusText() {
    if (S.score === null) return S.scanned ? 'تعذّر الاتصال بالراوتر' : 'جاهز للفحص';
    if (S.score < 60) return 'حالة حرجة، تدخّل الآن';
    if (counts().crit) return 'يوجد عطل حرج';
    return S.score >= 85 ? 'الشبكة بصحة ممتازة' : 'تحتاج إلى متابعة';
  }

  function paintHead() {
    if (!S.root) return;
    const n = counts(), score = S.score;
    const arc = q('.ndoc-arc'), label = q('.ndoc-score');
    arc.style.strokeDashoffset = RING * (1 - (score || 0) / 100);
    arc.style.stroke = score === null ? '#d9b45f' : score >= 85 ? '#2fc58b' : score >= 60 ? '#d9b45f' : '#ef4f5c';
    cancelAnimationFrame(S.raf);
    if (score === null) { S.shown = 0; label.textContent = '—'; }
    else {
      const from = S.shown, start = Date.now();
      const tick = () => {
        const k = Math.min(1, (Date.now() - start) / 600);
        S.shown = Math.round(from + (score - from) * k);
        label.textContent = S.shown + '%';
        if (k < 1 && S.root) S.raf = requestAnimationFrame(tick);
      };
      tick();
    }
    q('.ndoc-state').textContent = S.scanning ? 'جارٍ الفحص…' : S.partial ? 'فحص غير مكتمل' : statusText();
    q('.ndoc-badges').innerHTML = [['crit', 'حرج', '#ef4f5c'], ['warn', 'تحذيرات', '#f29b38'], ['ok', 'سليم', '#2fc58b']]
      .map(b => '<button class="ndoc-badge" style="--c:' + b[2] + '" data-act="filter" data-f="' + b[0] + '">' + b[1] + ' ' + n[b[0]] + '</button>').join('');
  }

  function paintTiles() {
    const grid = q('.ndoc-grid');
    if (grid) grid.innerHTML = MODULES.map((m, i) => '<div class="ndoc-tile' + (S.tiles[i] ? ' ndoc-t-' + S.tiles[i] : '') + '">' +
      '<svg viewBox="0 0 24 24">' + m[2] + '</svg><small>' + m[0] + '</small></div>').join('');
  }

  function setProgress(value) {
    S.pct = Math.round(value);
    const fill = q('.ndoc-fill');
    if (!fill) return;
    fill.style.width = S.pct + '%';
    q('.ndoc-pct').textContent = S.pct + '%';
  }

  function paintControls() {
    const go = q('.ndoc-go');
    if (!go) return;
    go.textContent = S.scanning ? 'إيقاف' : S.scanned ? 'إعادة الفحص' : 'بدء الفحص';
    go.setAttribute('data-act', S.scanning ? 'stop' : 'scan');
  }

  function card(f) {
    return '<article class="ndoc-card ndoc-' + (f.sev === 'info' ? 'info-sev' : f.sev) + '"><h3><span>' + esc(f.title) + '</span><em>' +
      (f.fixed ? 'تم الإصلاح' : SEV_NAME[f.sev]) + '</em></h3><p>' + esc(f.why) + '</p>' + (f.impact ? '<p class="ndoc-impact">' + esc(f.impact) + '</p>' : '') +
      (f.tags.length ? '<div class="ndoc-tags">' + f.tags.map(t => '<span><em>' + esc(t[0]) + '</em><bdi>' + esc(t[1]) + '</bdi></span>').join('') + '</div>' : '') +
      (f.done ? '<p class="ndoc-done">' + esc(f.done) + '</p>' : '') +
      (f.fix && !f.fixed && !S.scanning ? '<button class="ndoc-btn ndoc-gold" data-act="fix" data-id="' + f.id + '">⚡ إصلاح فوري</button>' : '') + '</article>';
  }

  function paintList() {
    const list = q('.ndoc-list');
    if (!list) return;
    const n = counts(), fixable = S.findings.filter(f => f.fix || f.done);
    const tabs = [['all', 'الكل', S.findings.length], ['crit', 'حرج', n.crit], ['warn', 'تحذير', n.warn], ['ok', 'سليم', n.ok],
      ['fix', 'الإصلاحات', fixable.length + S.blocks.length]];
    q('.ndoc-filters').innerHTML = tabs.map(t => '<button class="ndoc-filter' + (S.filter === t[0] ? ' ndoc-on' : '') +
      '" data-act="filter" data-f="' + t[0] + '">' + t[1] + ' ' + t[2] + '</button>').join('');

    const shown = (S.filter === 'all' ? S.findings : S.filter === 'fix' ? fixable : S.findings.filter(f => f.sev === S.filter))
      .slice().sort((a, b) => RANK[a.sev] - RANK[b.sev] || a.mod - b.mod);
    let html = shown.map(card).join('');
    if (S.filter === 'fix') {
      html += S.blocks.map(b => '<article class="ndoc-card ndoc-warn"><h3><span>جهاز محظور</span><em>نشط</em></h3><div class="ndoc-tags">' +
        '<span><em>الماك</em><bdi>' + esc(b.mac) + '</bdi></span><span><em>القواعد</em>' + b.rules + '</span><span><em>الحزم المصدودة</em>' + b.packets + '</span></div>' +
        '<button class="ndoc-btn" data-act="unblock" data-mac="' + esc(b.mac) + '">فك الحظر</button></article>').join('');
      html += snoopBackups().map(b => '<article class="ndoc-card"><h3><span>تراجع DHCP Snooping</span></h3><div class="ndoc-tags"><span><em>البردج</em><bdi>' +
        esc(b.name) + '</bdi></span></div><button class="ndoc-btn" data-act="rollback" data-id="' + esc(b.id) + '">استعادة الإعداد السابق</button></article>').join('');
      html += S.history.map(h => '<article class="ndoc-card ndoc-' + (h.ok ? 'ok' : 'warn') + '"><h3><span>' + esc(h.title) + '</span><em>' + esc(h.at) +
        '</em></h3><p>' + esc(h.text) + '</p></article>').join('');
    }
    list.innerHTML = html || '<div class="ndoc-empty">' + (S.scanned ? 'لا توجد عناصر في هذا القسم.'
      : 'سبعة فحوص للعتاد والإنترنت والهوتسبوت والبرودباند واللوب والأبراج والسجل. اضغط «بدء الفحص».') + '</div>';
  }

  function paint() {
    if (!S.root) return;
    paintHead();
    paintTiles();
    paintList();
    paintControls();
    setProgress(S.pct);
  }

  function modal(o) {
    return new Promise(resolve => {
      const layer = q('.ndoc-layer');
      if (!layer) return resolve({ ok: false, sel: [] });
      closeModal(false);
      S.modal = resolve;
      layer.innerHTML = '<div class="ndoc-sheet" role="dialog"><h2>' + esc(o.title) + '</h2>' + (o.text ? '<p>' + esc(o.text) + '</p>' : '') + (o.html || '') +
        '<div class="ndoc-row"><button class="ndoc-btn ndoc-gold" data-act="m-ok">' + esc(o.ok || 'حسناً') + '</button>' +
        (o.cancel ? '<button class="ndoc-btn" data-act="m-cancel">' + esc(o.cancel) + '</button>' : '') + '</div></div>';
      layer.classList.add('ndoc-on');
    });
  }

  function closeModal(ok) {
    const layer = q('.ndoc-layer'), resolve = S.modal;
    let sel = [];
    S.modal = null;
    if (layer) {
      sel = Array.from(layer.querySelectorAll('.ndoc-chk.ndoc-on')).map(e => e.getAttribute('data-v'));
      layer.innerHTML = '';
      layer.classList.remove('ndoc-on');
    }
    if (resolve) resolve({ ok: !!ok, sel: sel });
  }

  function progressBox(title) {
    closeModal(false);
    const layer = q('.ndoc-layer');
    if (!layer) return noop;
    layer.innerHTML = '<div class="ndoc-sheet"><h2>' + esc(title) + '</h2><div class="ndoc-bar"><i class="ndoc-opfill"></i></div><p class="ndoc-opn">…</p>' +
      '<div class="ndoc-row"><button class="ndoc-btn" data-act="op-stop">إيقاف</button></div></div>';
    layer.classList.add('ndoc-on');
    return (done, total) => {
      const fill = q('.ndoc-opfill'), text = q('.ndoc-opn');
      if (fill) fill.style.width = pc(done, total) + '%';
      if (text) text.textContent = done + ' من ' + total;
    };
  }

  function toast(message) {
    const t = q('.ndoc-toast');
    if (!t) return;
    t.textContent = message;
    t.classList.add('ndoc-on');
    clearTimeout(S.toastTimer);
    S.toastTimer = setTimeout(() => t.classList.remove('ndoc-on'), 2800);
  }

  /* مستمع واحد على الجذر: لا تتعطل الأزرار بعد إعادة الرسم */
  function onClick(event) {
    const el = event.target.closest('[data-act]');
    if (!el || el.disabled) return;
    const attr = name => el.getAttribute(name);
    switch (attr('data-act')) {
      case 'close': close(); break;
      case 'scan': runFullScan(); break;
      case 'stop': S.run++; el.textContent = 'جارٍ الإيقاف…'; break;
      case 'ports': choosePorts(); break;
      case 'filter':
        S.filter = attr('data-f');
        paintList();
        if (S.filter === 'fix' && !S.busy) {
          S.busy = true;
          withLive(loadBlocks).catch(e => toast(errText(e))).then(() => { S.busy = false; paintList(); });
        }
        break;
      case 'fix': startFix(attr('data-id')); break;
      case 'unblock': operate('فك حظر ' + attr('data-mac'), () => unblock(attr('data-mac'))); break;
      case 'rollback': operate('التراجع عن Snooping', () => rollback(attr('data-id'))); break;
      case 'report': copyReport(); break;
      case 'chk': el.classList.toggle('ndoc-on'); break;
      case 'm-ok': closeModal(true); break;
      case 'm-cancel': closeModal(false); break;
      case 'op-stop': S.opStop = true; el.textContent = 'جارٍ الإيقاف…'; break;
    }
  }

  function open(opts) {
    if (opts) S.opts = opts;
    if (S.root) return;
    if (!d.getElementById('ndoc-style')) {
      const style = d.createElement('style');
      style.id = 'ndoc-style';
      style.textContent = CSS;
      d.head.appendChild(style);
    }
    const root = d.createElement('div');
    root.className = 'ndoc-app';
    root.setAttribute('dir', 'rtl');
    root.setAttribute('lang', 'ar');
    root.innerHTML = shell();
    root.addEventListener('click', onClick);
    d.body.appendChild(root);
    S.root = root;
    S.shown = 0;
    paint();
  }

  function close() {
    if (!S.root) return;
    S.run++; /* يوقف الفحص، وكتلة finally تعيد البث الحي */
    S.opStop = true;
    closeModal(false);
    cancelAnimationFrame(S.raf);
    clearTimeout(S.toastTimer);
    S.root.remove();
    S.root = null;
    if (S.opts.onClose) {
      try { S.opts.onClose(); } catch (e) { w.console.warn('onClose', errText(e)); }
    }
  }

  w.NovaNetworkDoctor = { open: open, close: close, runFullScan: runFullScan };
})(window, document);
