/* ====== Nova v6.0 Flagship — Core Protocol, Intelligence Analyzers, Charts, Scripts & Simulator ====== */
(function (g) {
  function words(m, p0, b, x) {
    var s = p0.split('?'), p = s[0], qs = s[1], a = '/' + p, w, o = b || {};
    var kv = Object.keys(o).map(function (k) { return '=' + k + '=' + o[k]; });
    if (m == 'GET') w = [a + '/print'];
    else if (m == 'PUT') w = [a + '/add'].concat(kv);
    else if (m == 'PATCH' || m == 'DELETE') {
      var i = a.lastIndexOf('/');
      w = [a.slice(0, i) + (m == 'PATCH' ? '/set' : '/remove'), '=.id=' + a.slice(i + 1)].concat(kv);
    } else w = [a].concat(kv);
    if (qs) qs.split('&').forEach(function (q) { w.push(q[0] == '?' ? q : '=' + q); });
    return w.concat(x || []);
  }

  function parseCli(line) {
    var clean = String(line || '').trim();
    if (!clean) return [];
    var tokens = clean.match(/(?:[^\s"]+|"[^"]*")+/g) || [];
    var pathParts = [], args = [], inWhere = false;
    for (var i = 0; i < tokens.length; i++) {
      var tk = tokens[i].replace(/^"|"$/g, '');
      if (tk === 'where') { inWhere = true; continue; }
      if (tk.indexOf('=') > 0) args.push((inWhere ? '?' : '=') + tk);
      else if (tk === 'once' || tk === 'count-only' || tk === 'detail') args.push('=' + tk + '=');
      else if (args.length === 0 && !inWhere) pathParts.push(tk.replace(/^\/+/, ''));
      else args.push(tk);
    }
    return ['/' + pathParts.join('/')].concat(args);
  }

  var TR = [
    [/invalid user name or password|cannot log in|unauthorized|401/i, 'اسم المستخدم أو كلمة المرور غير صحيحة'],
    [/not enough permissions|no permission|403/i, 'صلاحيات الحساب ناقصة — استخدم مستخدماً من مجموعة full'],
    [/already have|already exists/i, 'العنصر موجود مسبقاً في الراوتر'],
    [/no such command|unknown command|no such item|404/i, 'الأمر أو العنصر غير موجود في هذا الإصدار'],
    [/refused/i, 'رفض الراوتر الاتصال — فعّل خدمة api أو www من IP ← Services وتأكد من المنفذ'],
    [/timed? ?out/i, 'انتهت المهلة — الراوتر لا يستجيب على هذا العنوان'],
    [/unreachable|no route|unknownhost|unable to resolve/i, 'تعذّر الوصول للراوتر — تأكد من IP وأنك على نفس الشبكة'],
    [/ssl|handshake|certificate/i, 'تعذّر الاتصال المشفّر — جرّب المنفذ 8728 بدون TLS'],
    [/eof|reset|broken pipe|closed|fatal/i, 'انقطع الاتصال بالراوتر — جاري إعادة المحاولة']
  ];
  function errAr(m) {
    m = String(m || '');
    for (var i = 0; i < TR.length; i++) if (TR[i][0].test(m)) return TR[i][1];
    return m || 'خطأ غير معروف';
  }

  var nb = function (v) { v = String(v); return v == 'yes' ? 'true' : v == 'no' ? 'false' : v; };
  function same(want, got) {
    return Object.keys(want).every(function (k) { return nb(got[k] == null ? '' : got[k]) === nb(want[k]); });
  }
  function exp(x) {
    var m = String((x && x.comment) || '').match(/(\d{4}-\d{2}-\d{2})/);
    return m ? m[1] : '';
  }
  var fb = function (n) {
    n = Number(n) || 0;
    return n >= 1e9 ? (n / 1e9).toFixed(2) + ' Gbps' : n >= 1e6 ? (n / 1e6).toFixed(1) + ' Mbps' : n >= 1e3 ? (n / 1e3).toFixed(0) + ' Kbps' : Math.round(n) + ' bps';
  };
  var fy = function (n) {
    n = Number(n) || 0;
    return n >= 1e9 ? (n / 1e9).toFixed(2) + ' GB' : n >= 1e6 ? (n / 1e6).toFixed(0) + ' MB' : (n / 1e3).toFixed(0) + ' KB';
  };
  function fu(s) {
    var m = { w: 'أسبوع', d: 'يوم', h: 'ساعة', m: 'د' };
    return String(s || '').replace(/(\d+)([wdhm])/g, function (a, n, u) { return n + ' ' + m[u] + ' '; }).replace(/\d+s/, '').trim() || '—';
  }
  function fuh(s) {
    var m = {}; String(s || '').replace(/(\d+)([wdhm])/g, function (a, n, u) { m[u] = +n; return a; });
    var d = (m.w || 0) * 7 + (m.d || 0);
    return d ? d + ' يوم و ' + (m.h || 0) + ' ساعة' : (m.h || 0) + ' ساعة و ' + (m.m || 0) + ' د';
  }

  /* ====== 1. Sham Cash / Transfer SMS Smart Parser ====== */
  function normalizeDigits(str) {
    return String(str || '').replace(/[٠-٩]/g, function (d) { return String('٠١٢٣٤٥٦٧٨٩'.indexOf(d)); });
  }

  function parsePaymentText(rawText, subscribers, phonesMap) {
    var txt = normalizeDigits(rawText || '').trim();
    var phoneMatch = txt.match(/(?:\+?963|00963|0)?(9\d{8})/);
    var phone = phoneMatch ? ('0' + phoneMatch[1]) : '';

    // Extract amount (ignore phone numbers and dates)
    var stripped = txt.replace(/(?:\+?963|00963|0)?9\d{8}/g, ' ').replace(/\d{4}[-\/]\d{2}[-\/]\d{2}/g, ' ');
    var amtMatches = stripped.match(/\d[\d,\.]{2,}/g) || [];
    var amount = 0;
    for (var i = 0; i < amtMatches.length; i++) {
      var val = parseFloat(amtMatches[i].replace(/,/g, ''));
      if (val >= 500 && val <= 50000000 && val > amount) amount = val;
    }

    // Score subscribers by phone match, username match, or Arabic name/comment token match
    var lower = txt.toLowerCase();
    var tokens = lower.split(/[\s,،.\-_:;()]+/).filter(function (w) { return w.length >= 3; });
    var scored = [];
    (subscribers || []).forEach(function (s) {
      var score = 0;
      var sPh = normalizeDigits((phonesMap && phonesMap[s.name]) || '').replace(/\D/g, '');
      if (phone && sPh && sPh.slice(-9) === phone.slice(-9)) score += 100;
      if (lower.indexOf(String(s.name || '').toLowerCase()) >= 0) score += 70;
      var cm = String(s.comment || '').toLowerCase();
      for (var t = 0; t < tokens.length; t++) {
        if (cm.indexOf(tokens[t]) >= 0) score += 25;
      }
      if (score > 0) scored.push({ sub: s, score: score });
    });
    scored.sort(function (a, b) { return b.score - a.score; });

    return {
      amount: amount,
      phone: phone,
      matches: scored.slice(0, 5).map(function (x) { return x.sub; })
    };
  }

  /* ====== 2. Silent Faults Intelligence Analyzers ====== */
  function analyzeFlappingLogs(logs) {
    var counts = {};
    var lastTime = {};
    (logs || []).forEach(function (l) {
      var tp = String(l.topics || '').toLowerCase();
      var msg = String(l.message || '');
      if (tp.indexOf('ppp') < 0 && msg.indexOf('pppoe') < 0) return;
      var m = msg.match(/(?:<pppoe-([^>]+)>|(\S+)\s+(?:disconnected|terminated|logged out|connected))/i);
      var user = m ? (m[1] || m[2] || '').replace(/:$/, '') : '';
      if (!user || user === 'pppoe' || user === 'user') return;
      if (/disconnect|terminat|logged out/i.test(msg)) {
        counts[user] = (counts[user] || 0) + 1;
        if (!lastTime[user]) lastTime[user] = l.time || '';
      }
    });
    return Object.keys(counts)
      .filter(function (u) { return counts[u] >= 2; })
      .map(function (u) {
        var c = counts[u];
        return {
          user: u,
          drops: c,
          lastTime: lastTime[u],
          severity: c >= 5 ? 'critical' : 'warn',
          hint: c >= 5 ? 'تذبذب حاد — تحقق من فيشة RJ45 أو الإشارة أو محول الكهرباء' : 'انقطاعات متكررة — راقب جودة الربط'
        };
      })
      .sort(function (a, b) { return b.drops - a.drops; });
  }

  function analyzeSecurityAudit(secrets, actives, logs) {
    var issues = [];
    // Duplicate caller-id (MAC) across different PPPoE accounts
    var macMap = {};
    (actives || []).forEach(function (a) {
      var mac = String(a['caller-id'] || '').toUpperCase().trim();
      if (!mac) return;
      if (!macMap[mac]) macMap[mac] = [];
      if (macMap[mac].indexOf(a.name) < 0) macMap[mac].push(a.name);
    });
    Object.keys(macMap).forEach(function (mac) {
      if (macMap[mac].length > 1) {
        issues.push({
          type: 'mac',
          title: 'تطابق MAC بين حسابين (' + mac + ')',
          detail: 'الحسابات: ' + macMap[mac].join(' و ')
        });
      }
    });

    // Brute-force / auth failure spikes in /log
    var authFails = 0;
    var badIps = {};
    (logs || []).forEach(function (l) {
      var msg = String(l.message || '');
      if (/login failure|authentication failed/i.test(msg)) {
        authFails++;
        var ipM = msg.match(/from\s+(\d+\.\d+\.\d+\.\d+)/i);
        if (ipM) badIps[ipM[1]] = (badIps[ipM[1]] || 0) + 1;
      }
    });
    if (authFails >= 3) {
      var topIp = Object.keys(badIps).sort(function (a, b) { return badIps[b] - badIps[a]; })[0] || '';
      issues.push({
        type: 'brute',
        title: 'محاولات دخول فاشلة متكررة (' + authFails + ' محاولة)',
        detail: topIp ? ('المصدر الأبرز: ' + topIp) : 'تحقق من حماية منافذ WinBox/API/SSH',
        ip: topIp
      });
    }

    // Secrets without password or weak password
    var weak = (secrets || []).filter(function (s) { return !s.password || String(s.password).length <= 1; }).length;
    if (weak > 0) {
      issues.push({
        type: 'weak',
        title: weak + ' حساب PPPoE بكلمة مرور فارغة أو من خانة واحدة',
        detail: 'يُفضّل ربط MAC (caller-id) لمنع مشاركة الحساب'
      });
    }
    return issues;
  }

  /* ====== 3. Autonomous On-Router Script Builders ====== */
  function rosEsc(v) {
    return String(v == null ? '' : v).replace(/\\/g, '\\\\').replace(/"/g, '\\"').replace(/\$/g, '\\$');
  }

  function buildBatchVoucherChunks(cards) {
    var chunks = [];
    var cur = [];
    for (var i = 0; i < cards.length; i++) {
      var c = cards[i];
      var line = '/ip hotspot user add name="' + rosEsc(c.name) + '" password="' + rosEsc(c.password) + '" profile="' + rosEsc(c.profile || 'default') + '"';
      if (c['limit-uptime']) line += ' limit-uptime=' + c['limit-uptime'];
      if (c['limit-bytes-total']) line += ' limit-bytes-total=' + c['limit-bytes-total'];
      if (c.comment) line += ' comment="' + rosEsc(c.comment) + '"';
      cur.push(line);
      if (cur.length >= 25) {
        chunks.push(cur.join('\n'));
        cur = [];
      }
    }
    if (cur.length) chunks.push(cur.join('\n'));
    return chunks;
  }

  function buildAutoExpiryScript(mode) {
    // Runs natively inside RouterOS every 10 minutes — works 24/7 even when the phone is off!
    var actionLine = mode === 'profile'
      ? ':if ($curProf != "NOVA_EXPIRED") do={ /ppp secret set $i profile="NOVA_EXPIRED"; /ppp active remove [find name=$uname] }'
      : ':if ([/ppp secret get $i disabled] = false) do={ /ppp secret set $i disabled=yes; /ppp active remove [find name=$uname] }';
    return [
      ':local d [/system clock get date];',
      ':local todayNum 0;',
      ':if ([:find $d "-"] = 4) do={',
      '  :set todayNum ([:tonum ([:pick $d 0 4] . [:pick $d 5 7] . [:pick $d 8 10])]);',
      '} else={',
      '  :local mArr {"jan"="01";"feb"="02";"mar"="03";"apr"="04";"may"="05";"jun"="06";"jul"="07";"aug"="08";"sep"="09";"oct"="10";"nov"="11";"dec"="12"};',
      '  :local mm ($mArr->[:pick $d 0 3]);',
      '  :set todayNum ([:tonum ([:pick $d 7 11] . $mm . [:pick $d 4 6])]);',
      '};',
      ':if ($todayNum > 20200101) do={',
      '  :foreach i in=[/ppp secret find where comment~"^[0-9]{4}-[0-9]{2}-[0-9]{2}"] do={',
      '    :local cm [/ppp secret get $i comment];',
      '    :local expNum [:tonum ([:pick $cm 0 4] . [:pick $cm 5 7] . [:pick $cm 8 10])];',
      '    :local uname [/ppp secret get $i name];',
      '    :local curProf [/ppp secret get $i profile];',
      '    :if ($expNum < $todayNum) do={',
      '      ' + actionLine,
      '    };',
      '  };',
      '};'
    ].join('\n');
  }

  function buildGrace48hSchedulerOnEvent(username) {
    var u = rosEsc(username);
    var sch = 'NOVA_GRACE_' + username.replace(/[^a-zA-Z0-9_-]/g, '_');
    return '/ppp secret set [find name="' + u + '"] disabled=yes; /ppp active remove [find name="' + u + '"]; /log warning "Nova 48h Grace expired for ' + u + '"; /system scheduler remove [find name="' + rosEsc(sch) + '"]';
  }

  /* ====== 4. HiDPI Dual-Line Traffic & Battery Voltage Charts ====== */
  function drawDualChart(canvas, rxArr, txArr, goldColor, blueColor) {
    if (!canvas) return;
    var dpr = Math.min(window.devicePixelRatio || 1, 2.5);
    var rect = canvas.getBoundingClientRect();
    if (!rect.width || !rect.height) return;
    canvas.width = Math.round(rect.width * dpr);
    canvas.height = Math.round(rect.height * dpr);
    var ctx = canvas.getContext('2d');
    ctx.scale(dpr, dpr);

    var w = rect.width, h = rect.height, padT = 12, padB = 10;
    ctx.clearRect(0, 0, w, h);

    var maxV = Math.max(5, Math.max.apply(null, rxArr), Math.max.apply(null, txArr)) * 1.15;
    ctx.strokeStyle = 'rgba(255,255,255,0.06)';
    ctx.lineWidth = 1;
    for (var gl = 0; gl < 4; gl++) {
      var gy = padT + ((h - padT - padB) * gl / 3);
      ctx.beginPath(); ctx.moveTo(0, gy); ctx.lineTo(w, gy); ctx.stroke();
    }

    function drawSeries(arr, color, alphaTop) {
      if (!arr || arr.length < 2) return;
      var stepX = w / (arr.length - 1);
      var pts = arr.map(function (v, idx) {
        var norm = Math.max(0, Math.min(1, v / maxV));
        return { x: idx * stepX, y: h - padB - norm * (h - padT - padB) };
      });
      ctx.beginPath();
      ctx.moveTo(pts[0].x, pts[0].y);
      for (var i = 0; i < pts.length - 1; i++) {
        var midX = (pts[i].x + pts[i + 1].x) / 2;
        var midY = (pts[i].y + pts[i + 1].y) / 2;
        ctx.quadraticCurveTo(pts[i].x, pts[i].y, midX, midY);
      }
      var last = pts[pts.length - 1];
      ctx.lineTo(last.x, last.y);
      ctx.strokeStyle = color; ctx.lineWidth = 2.4; ctx.lineJoin = 'round'; ctx.lineCap = 'round';
      ctx.stroke();
      ctx.lineTo(last.x, h); ctx.lineTo(pts[0].x, h); ctx.closePath();
      var grad = ctx.createLinearGradient(0, padT, 0, h);
      grad.addColorStop(0, alphaTop); grad.addColorStop(1, 'rgba(0,0,0,0)');
      ctx.fillStyle = grad; ctx.fill();
      ctx.beginPath(); ctx.arc(last.x - 2, last.y, 4, 0, Math.PI * 2); ctx.fillStyle = color; ctx.fill();
    }

    drawSeries(rxArr, goldColor || '#d4af6a', 'rgba(212,175,106,0.28)');
    drawSeries(txArr, blueColor || '#38bdf8', 'rgba(56,189,248,0.20)');
  }

  function drawVoltageChart(canvas, points) {
    if (!canvas || !points || points.length < 2) return;
    var vals = points.map(function (p) { return p.v; });
    var minV = Math.min.apply(null, vals) - 0.5;
    var maxV = Math.max.apply(null, vals) + 0.5;
    var dpr = Math.min(window.devicePixelRatio || 1, 2);
    var rect = canvas.getBoundingClientRect();
    if (!rect.width || !rect.height) return;
    canvas.width = Math.round(rect.width * dpr);
    canvas.height = Math.round(rect.height * dpr);
    var ctx = canvas.getContext('2d');
    ctx.scale(dpr, dpr);
    var w = rect.width, h = rect.height;
    ctx.clearRect(0, 0, w, h);

    var stepX = w / (vals.length - 1);
    ctx.beginPath();
    vals.forEach(function (v, i) {
      var x = i * stepX;
      var y = h - 10 - ((v - minV) / Math.max(0.5, maxV - minV)) * (h - 22);
      if (i === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    });
    ctx.strokeStyle = '#3fbf8a'; ctx.lineWidth = 2.5; ctx.stroke();
    ctx.lineTo(w, h); ctx.lineTo(0, h); ctx.closePath();
    var grad = ctx.createLinearGradient(0, 0, 0, h);
    grad.addColorStop(0, 'rgba(63,191,138,0.3)'); grad.addColorStop(1, 'rgba(0,0,0,0)');
    ctx.fillStyle = grad; ctx.fill();
  }

  /* ====== 5. Luxury PNG Payment Receipt ====== */
  function renderReceiptPng(opts) {
    var c = document.createElement('canvas');
    c.width = 900; c.height = 1120;
    var ctx = c.getContext('2d');

    var bg = ctx.createLinearGradient(0, 0, 900, 1120);
    bg.addColorStop(0, '#0e1118'); bg.addColorStop(0.5, '#06070b'); bg.addColorStop(1, '#12100a');
    ctx.fillStyle = bg; ctx.fillRect(0, 0, 900, 1120);

    var rg = ctx.createRadialGradient(450, 100, 10, 450, 100, 420);
    rg.addColorStop(0, 'rgba(212,175,106,0.26)'); rg.addColorStop(1, 'rgba(0,0,0,0)');
    ctx.fillStyle = rg; ctx.fillRect(0, 0, 900, 600);

    var gb = ctx.createLinearGradient(0, 0, 900, 1120);
    gb.addColorStop(0, '#f7e7b8'); gb.addColorStop(0.5, '#d4af6a'); gb.addColorStop(1, '#9a7428');
    ctx.strokeStyle = gb; ctx.lineWidth = 4; ctx.strokeRect(36, 36, 828, 1048);
    ctx.lineWidth = 1.5; ctx.strokeStyle = 'rgba(247,231,184,0.35)'; ctx.strokeRect(50, 50, 800, 1020);

    ctx.textAlign = 'center'; ctx.direction = 'rtl';
    ctx.fillStyle = '#f7e7b8'; ctx.font = 'bold 44px sans-serif';
    ctx.fillText(opts.brand || 'شبكة سيف نت - SAIF.NET', 450, 138);
    ctx.fillStyle = '#d4af6a'; ctx.font = '600 28px sans-serif';
    ctx.fillText('إيصال دفع وتجديد اشتراك إنترنت', 450, 192);

    ctx.fillStyle = 'rgba(212,175,106,0.14)'; ctx.fillRect(290, 224, 320, 48);
    ctx.fillStyle = '#f7e7b8'; ctx.font = 'bold 24px monospace';
    ctx.fillText('#' + (opts.receiptNo || Date.now().toString().slice(-6)), 450, 257);

    ctx.strokeStyle = 'rgba(247,231,184,0.25)';
    ctx.beginPath(); ctx.moveTo(95, 305); ctx.lineTo(805, 305); ctx.stroke();

    var rows = [
      ['اسم المشترك', opts.subscriber || '—'],
      ['الباقة / السرعة', opts.profile || '—'],
      ['المبلغ المدفوع', opts.paidAmount || '—'],
      ['الدين المتبقي', opts.remainingDebt || '0'],
      ['تاريخ انتهاء الاشتراك', opts.expiryDate || '—'],
      ['المحصل / التاريخ', (opts.actor ? opts.actor + ' • ' : '') + (opts.issueDate || new Date().toLocaleDateString('ar-SY'))]
    ];
    var y = 378;
    for (var i = 0; i < rows.length; i++) {
      ctx.fillStyle = i % 2 === 0 ? 'rgba(255,255,255,0.035)' : 'rgba(255,255,255,0.015)';
      ctx.fillRect(88, y - 42, 724, 68);
      ctx.textAlign = 'right'; ctx.fillStyle = '#9ca3af'; ctx.font = '500 26px sans-serif';
      ctx.fillText(rows[i][0], 785, y);
      ctx.textAlign = 'left';
      ctx.fillStyle = i === 2 ? '#3fbf8a' : (i === 3 && opts.hasDebt ? '#ef6a5a' : '#f5f0e6');
      ctx.font = 'bold 28px sans-serif';
      ctx.fillText(rows[i][1], 115, y);
      y += 84;
    }

    ctx.textAlign = 'center'; ctx.strokeStyle = '#3fbf8a'; ctx.lineWidth = 3;
    ctx.strokeRect(305, 895, 290, 62);
    ctx.fillStyle = '#3fbf8a'; ctx.font = 'bold 28px sans-serif';
    ctx.fillText('✓ تم الدفع والتفعيل', 450, 936);
    ctx.fillStyle = '#d4af6a'; ctx.font = '500 22px sans-serif';
    ctx.fillText(opts.paymentNote || 'الدفع متاح عبر شام كاش أو المعتمد', 450, 1008);
    ctx.fillStyle = '#6b7280'; ctx.font = '400 18px sans-serif';
    ctx.fillText('Nova v6.0 Flagship • Verified Receipt', 450, 1048);

    return c.toDataURL('image/png');
  }

  /* ====== 6. Interactive Demo Simulator ====== */
  var today = function () { return new Date().toISOString().slice(0, 10); };
  var addd = function (d, n) { var x = new Date(d); x.setDate(x.getDate() + n); return x.toISOString().slice(0, 10); };
  var rnd = function (a, b) { return a + Math.random() * (b - a); };
  var NM = ['أحمد العلي', 'خالد المحمد', 'عمر الحسن', 'سامر الديب', 'أبو ليل', 'يوسف الخلف', 'حسن العبد', 'باسل الجاسم', 'فادي السالم', 'سعد الطابية'];

  var DM = {
    sec: Array.from({ length: 40 }, function (_, i) {
      return {
        '.id': '*S' + i, name: 'saif_' + (i + 1), password: i % 15 == 0 ? '1' : '1234',
        profile: ['2M', '3M', '4M', '5M', '7M'][i % 5],
        disabled: i % 13 == 9 ? 'true' : 'false',
        comment: addd(today(), (i % 10) - 3) + ';' + NM[i % NM.length],
        'last-logged-out': 'dec/13/2026 08:14:05',
        'caller-id': i % 2 ? 'AA:BB:CC:10:20:' + (10 + i) : ''
      };
    }),
    hu: Array.from({ length: 48 }, function (_, i) {
      var u = 'SF-' + (10000 + (i * 373) % 89000), us = i % 4 == 0;
      return {
        '.id': '*H' + i, name: u, password: u, profile: ['1M', '2M', '750', '1500k'][i % 4],
        uptime: us ? '1d' : '0s', 'bytes-in': us ? '420000000' : '0', 'bytes-out': us ? '1890000000' : '0',
        'limit-uptime': '1d', 'limit-bytes-total': '2147483648', disabled: 'false',
        'mac-address': us ? 'DC:A6:32:11:22:' + (10 + i) : ''
      };
    }),
    ifs: [
      ['ether1-WAN-Fiber', 'ether', 'الخط الأرضي 220M'],
      ['ether2', 'ether', 'التوزيع الرئيسي'],
      ['ether3-Starlink', 'ether', 'ستارلنك ستاندرد'],
      ['ether4-StarlinkMini', 'ether', 'ستارلنك ميني'],
      ['ether5-Baniyas', 'ether', 'لينك ميموزا C5c بانياس']
    ].map(function (it, i) {
      return {
        '.id': '*I' + i, name: it[0], type: it[1], running: i == 4 ? 'false' : 'true', disabled: 'false',
        'rx-byte': 22e9 * (i + 1), 'tx-byte': 4e9 * (i + 1), 'link-downs': String(i % 2), comment: it[2]
      };
    }).concat([
      { '.id': '*P1', name: '<pppoe-saif_1>', type: 'pppoe-in', running: 'true', disabled: 'false', 'rx-byte': 950e6, 'tx-byte': 4200e6 },
      { '.id': '*P2', name: '<pppoe-saif_3>', type: 'pppoe-in', running: 'true', disabled: 'false', 'rx-byte': 620e6, 'tx-byte': 3100e6 },
      { '.id': '*P3', name: '<pppoe-saif_5>', type: 'pppoe-in', running: 'true', disabled: 'false', 'rx-byte': 410e6, 'tx-byte': 2200e6 },
      { '.id': '*P4', name: '<pppoe-saif_7>', type: 'pppoe-in', running: 'true', disabled: 'false', 'rx-byte': 210e6, 'tx-byte': 1400e6 }
    ]),
    qtree: [
      { '.id': '*QT1', name: 'WAN_UL_GUARD', parent: 'ether3-Starlink', 'max-limit': '25M', rate: '18.4M', bytes: '14280000000', disabled: 'false' },
      { '.id': '*QT2', name: 'GAMING_PRIO', parent: 'global', 'max-limit': '40M', rate: '6.8M', bytes: '5120000000', disabled: 'false' },
      { '.id': '*QT3', name: 'WHATSAPP_FAST', parent: 'ether1-WAN-Fiber', 'max-limit': '15M', rate: '2.1M', bytes: '1840000000', disabled: 'false' }
    ],
    mangle: [
      { '.id': '*M1', chain: 'prerouting', action: 'mark-routing', 'new-routing-mark': 'to_ether3', bytes: '18400000000', packets: '14200000', comment: 'WhatsApp + Gaming -> Fiber', disabled: 'false' },
      { '.id': '*M2', chain: 'prerouting', action: 'mark-connection', 'new-connection-mark': 'PCC_NEW_1', bytes: '92400000000', packets: '78500000', comment: 'PCC Load Balance Line 1', disabled: 'false' },
      { '.id': '*M3', chain: 'prerouting', action: 'mark-connection', 'new-connection-mark': 'PCC_NEW_2', bytes: '64100000000', packets: '51200000', comment: 'PCC Load Balance Starlink', disabled: 'false' }
    ],
    ls: Array.from({ length: 14 }, function (_, i) {
      return {
        '.id': '*L' + i, address: '192.168.88.' + (10 + i), 'mac-address': 'DC:A6:32:0A:' + (10 + i) + ':22',
        'host-name': ['Mimosa-C5c', 'Rocket-5AC', 'LiteBeam-M5', 'Galaxy-S24'][i % 4] + '-' + (i + 1),
        status: i % 5 ? 'bound' : 'waiting', dynamic: i % 3 ? 'true' : 'false'
      };
    }),
    wg: [1, 2].map(function (i) { return { name: 'WireGuard-Tower-' + i, 'allowed-address': '10.99.0.' + (i + 1) + '/32', 'last-handshake': i + 'm12s', rx: String(2.4e8 * i), tx: String(6e7 * i) }; }),
    q: [
      { '.id': '*Q1', name: 'Starlink-VIP', target: '10.10.50.0/24', 'max-limit': '40M/80M', rate: '8.2M/34.5M', disabled: 'false' },
      { '.id': '*Q2', name: 'Tower-Baniyas', target: '10.10.60.0/24', 'max-limit': '25M/65M', rate: '4.1M/28.2M', disabled: 'false' }
    ],
    fw: [
      { '.id': '*FW1', list: 'NOVA_BLOCKED', address: '10.10.20.99', comment: 'تجاوز استهلاك' },
      { '.id': '*FW2', list: 'VIP_STARLINK', address: '10.10.20.14', comment: 'توجيه ستارلنك مباشر' }
    ],
    nbr: Array.from({ length: 8 }, function (_, i) {
      return {
        '.id': '*N' + i, address: '192.168.5.' + (40 + i), 'mac-address': '0C:EA:14:94:0D:' + (10 + i),
        identity: ['AL-MORABAA-C5c', 'Sector-North-5AC', 'Tower-Baniyas', 'AP-Tabiya'][i % 4] + '-' + (i + 1),
        board: ['Mimosa C5c', 'Rocket 5AC Prism', 'LiteBeam 5AC', 'PowerBeam M5 400'][i % 4],
        version: 'v8.7.11', interface: 'ether' + (2 + i % 3)
      };
    }),
    um: Array.from({ length: 5 }, function (_, i) { return { '.id': '*U' + i, name: 'um_vip_' + (i + 1), group: 'Gold-10M', state: 'enabled' }; }),
    files: [
      { '.id': '*F1', name: 'nova-saif-2026-12-13.backup', size: '1450000', 'creation-time': 'dec/13/2026 09:00:00' },
      { '.id': '*F2', name: 'nova-saif-2026-12-01.rsc', size: '94000', 'creation-time': 'dec/01/2026 12:00:00' }
    ],
    scripts: [{ name: 'Auto-Backup-Daily' }, { name: 'Starlink-Failover' }],
    sched: [],
    log: [
      { time: '09:20:51', topics: 'pppoe,info', message: '<pppoe-saif_4>: disconnected' },
      { time: '09:18:10', topics: 'pppoe,info', message: '<pppoe-saif_4>: disconnected' },
      { time: '09:14:22', topics: 'pppoe,info', message: '<pppoe-saif_4>: disconnected' },
      { time: '09:09:41', topics: 'pppoe,info', message: '<pppoe-saif_4>: disconnected' },
      { time: '09:04:19', topics: 'pppoe,info', message: '<pppoe-saif_4>: disconnected' },
      { time: '09:03:11', topics: 'pppoe,info', message: '<pppoe-saif_12>: disconnected' },
      { time: '08:59:02', topics: 'pppoe,info', message: '<pppoe-saif_12>: disconnected' },
      { time: '08:55:44', topics: 'pppoe,info', message: '<pppoe-saif_12>: disconnected' },
      { time: '08:51:10', topics: 'system,error', message: 'login failure for user admin from 185.220.101.4 via winbox' },
      { time: '08:51:06', topics: 'system,error', message: 'login failure for user admin from 185.220.101.4 via winbox' },
      { time: '08:51:01', topics: 'system,error', message: 'login failure for user admin from 185.220.101.4 via winbox' },
      { time: '08:48:04', topics: 'interface,warning', message: 'ether5-Baniyas link down' }
    ]
  };

  function DD(m, p0, b) {
    var p = p0.split('?')[0], a = p.split('/'), id = a[a.length - 1];
    if (p == 'system/resource') return { 'cpu-load': String(Math.round(rnd(4, 12))), 'cpu-count': '16', 'cpu-frequency': '2000', 'total-memory': '17179869184', 'free-memory': '13958643712', uptime: '6h51m', version: '7.24.5 (stable)', 'board-name': 'CCR2116-12G-4S+', 'total-hdd-space': '134217728', 'free-hdd-space': '29360128' };
    if (p == 'system/identity') return { name: 'سيف' };
    if (p == 'system/health') return [{ name: 'cpu-temperature', value: '44' }, { name: 'voltage', value: '25.4' }, { name: 'psu1-state', value: 'ok' }];
    if (p == 'system/clock') { var d = new Date(); return { time: d.toTimeString().slice(0, 8), date: d.toISOString().slice(0, 10) }; }
    if (p == 'ping') return [1, 2, 3, 4].map(function (s) { return { seq: String(s), host: (b && b.address) || '8.8.8.8', time: Math.round(rnd(20, 42)) + 'ms', ttl: '57' }; });
    if (p == 'interface/monitor-traffic') {
      var nm = (b && b.interface) || 'ether2';
      var base = nm.indexOf('ether2') >= 0 ? 178e6 : nm.indexOf('Fiber') >= 0 ? 155e6 : nm.indexOf('Starlink') >= 0 ? 91e6 : 38e6;
      return [{ name: nm, 'rx-bits-per-second': String(Math.round(base + rnd(-16e6, 20e6))), 'tx-bits-per-second': String(Math.round(base * 0.14 + rnd(-3e6, 4e6))) }];
    }
    if (p == 'tool/torch') return [
      { 'src-address': '10.10.0.14', 'dst-address': '142.250.185.78', 'ip-protocol': 'udp', rx: '24600000', tx: '2300000' },
      { 'src-address': '10.10.0.29', 'dst-address': '157.240.22.35', 'ip-protocol': 'tcp', rx: '15100000', tx: '1250000' },
      { 'src-address': '10.10.0.44', 'dst-address': '104.18.21.226', 'ip-protocol': 'udp', rx: '9800000', tx: '820000' }
    ];
    if (p.endsWith('/print')) {
      var k = p.slice(0, -6);
      var map = { 'ppp/secret': DM.sec.length, 'ip/hotspot/user': DM.hu.length, 'ip/neighbor': DM.nbr.length };
      return [{ ret: String(map[k] != null ? map[k] : 0) }];
    }
    if (p == 'interface' && m == 'GET') {
      DM.ifs.forEach(function (i) {
        if (i.running == 'true' && i.disabled != 'true') {
          var mult = i.type == 'pppoe-in' ? rnd(1.5e6, 7.5e6) : rnd(35e6, 65e6);
          i['rx-byte'] += Math.round(mult * 3 / 8);
          i['tx-byte'] += Math.round(mult * 0.6 * 3 / 8);
        }
      });
      return DM.ifs.map(function (x) { return Object.assign({}, x); });
    }
    if (a[0] == 'interface' && m == 'PATCH') { var ii = DM.ifs.find(function (x) { return x['.id'] == id; }); if (ii) { ii.disabled = b.disabled; ii.running = b.disabled == 'true' ? 'false' : 'true'; } return {}; }
    if (p == 'queue/tree' && m == 'GET') return DM.qtree.map(function (x) { return Object.assign({}, x); });
    if (a[0] == 'queue' && a[1] == 'tree' && m == 'PATCH') { var qt = DM.qtree.find(function (x) { return x['.id'] == id; }); if (qt) qt.disabled = b.disabled; return {}; }
    if (p == 'ip/firewall/mangle' && m == 'GET') return DM.mangle.map(function (x) { return Object.assign({}, x); });
    if (a[0] == 'ip' && a[2] == 'mangle' && m == 'PATCH') { var mg = DM.mangle.find(function (x) { return x['.id'] == id; }); if (mg) mg.disabled = b.disabled; return {}; }
    if (p == 'ppp/active') return DM.sec.filter(function (s, i) { return i % 4 != 1 && s.disabled != 'true'; }).map(function (s, i) { return { '.id': '*A' + s['.id'].slice(1), name: s.name, address: '10.10.0.' + (i + 2), uptime: (i + 1) + 'h' + ((i * 7) % 60) + 'm', 'caller-id': i === 2 ? 'AA:BB:CC:10:20:11' : (s['caller-id'] || '') }; });
    if (p == 'ppp/secret' && m == 'GET') return DM.sec.map(function (x) { return Object.assign({}, x); });
    if (p == 'ppp/secret' && m == 'PUT') { var sid = '*S' + Date.now(); DM.sec.unshift(Object.assign({ '.id': sid, disabled: 'false' }, b)); return [{ ret: sid }]; }
    if (a[0] == 'ppp' && a[1] == 'secret') { var idx = DM.sec.findIndex(function (x) { return x['.id'] == id; }); if (idx >= 0) { if (m == 'PATCH') Object.assign(DM.sec[idx], b); if (m == 'DELETE') DM.sec.splice(idx, 1); } return {}; }
    if (a[0] == 'ppp' && a[1] == 'active') return {};
    if (p == 'ppp/profile') return [{ name: '2M' }, { name: '3M' }, { name: '4M' }, { name: '5M' }, { name: '7M' }, { name: '10M' }, { name: 'NOVA_EXPIRED' }];
    if (p == 'ip/hotspot/user' && m == 'GET') return DM.hu.map(function (x) { return Object.assign({}, x); });
    if (p == 'ip/hotspot/user' && m == 'PUT') { var nid = '*HN' + Math.random().toString(36).slice(2, 7); DM.hu.unshift(Object.assign({ '.id': nid, uptime: '0s', 'bytes-in': '0', 'bytes-out': '0', disabled: 'false', 'mac-address': '' }, b)); return [{ ret: nid }]; }
    if (a[0] == 'ip' && a[2] == 'user' && m == 'DELETE') { DM.hu = DM.hu.filter(function (x) { return x['.id'] != id; }); return {}; }
    if (p == 'ip/hotspot/user/profile') return [{ name: '1M' }, { name: '2M' }, { name: '750' }, { name: '1500k' }];
    if (p == 'ip/hotspot/active') return [1, 2, 3, 4].map(function (i) { return { '.id': '*HS' + i, user: DM.hu[i].name, address: '172.16.0.' + (20 + i), 'mac-address': 'DC:A6:32:0' + i + ':11:22', uptime: (i * 14) + 'm', 'bytes-in': String(i * 6e6), 'bytes-out': String(i * 45e6) }; });
    if (p == 'ip/dhcp-server/lease') return DM.ls;
    if (p == 'ip/dhcp-server/lease/make-static') { var l = DM.ls.find(function (x) { return x['.id'] == (b && b['.id']); }); if (l) l.dynamic = 'false'; return {}; }
    if (p == 'interface/wireguard/peers') return DM.wg;
    if (p == 'queue/simple') return DM.q;
    if (a[0] == 'queue' && m == 'PATCH') { var qx = DM.q.find(function (z) { return z['.id'] == id; }); if (qx) qx.disabled = b.disabled; return {}; }
    if (p == 'ip/firewall/address-list' && m == 'GET') return DM.fw;
    if (p == 'ip/firewall/address-list' && m == 'PUT') { var fid = '*FW' + Date.now(); DM.fw.unshift(Object.assign({ '.id': fid }, b)); return [{ ret: fid }]; }
    if (a[0] == 'ip' && a[1] == 'firewall' && m == 'DELETE') { DM.fw = DM.fw.filter(function (x) { return x['.id'] != id; }); return {}; }
    if (p == 'ip/neighbor') return DM.nbr;
    if (p == 'ip/route') return [{ active: 'true' }];
    if (p == 'ip/address') return [{ address: '2.2.2.2/24', interface: 'ether2' }, { address: '192.168.100.2/24', interface: 'ether3-Starlink' }];
    if (p == 'file' && m == 'GET') return DM.files;
    if (p == 'system/backup/save') { DM.files.unshift({ '.id': '*F' + Date.now(), name: ((b && b.name) || 'nova') + '.backup', size: '1480000', 'creation-time': today() }); return {}; }
    if (p == 'export') { DM.files.unshift({ '.id': '*F' + Date.now(), name: ((b && b.file) || 'nova') + '.rsc', size: '92000', 'creation-time': today() }); return {}; }
    if (p.startsWith('file/') && m == 'DELETE') { DM.files = DM.files.filter(function (f) { return f['.id'] != p.slice(5); }); return {}; }
    if (p == 'user-manager/user' && m == 'GET') return DM.um;
    if (p == 'user-manager/user' && m == 'PUT') { var uid = '*U' + Date.now(); DM.um.unshift(Object.assign({ '.id': uid, state: 'enabled' }, b)); return [{ ret: uid }]; }
    if (p.startsWith('user-manager/user/') && m == 'DELETE') { DM.um = DM.um.filter(function (x) { return x['.id'] != id; }); return {}; }
    if (p == 'system/script' && m == 'GET') return DM.scripts;
    if (p == 'system/script' && m == 'PUT') { DM.scripts.push(Object.assign({ '.id': '*SC' + Date.now() }, b)); return [{ ret: '*SC1' }]; }
    if (p == 'system/scheduler' && m == 'GET') return DM.sched;
    if (p == 'system/scheduler' && m == 'PUT') { DM.sched.push(Object.assign({ '.id': '*SH' + Date.now() }, b)); return [{ ret: '*SH1' }]; }
    if (p == 'log') return DM.log;
    return {};
  }

  g.Core = {
    words: words, parseCli: parseCli, errAr: errAr, same: same, exp: exp,
    fb: fb, fy: fy, fu: fu, fuh: fuh,
    parsePaymentText: parsePaymentText,
    analyzeFlappingLogs: analyzeFlappingLogs,
    analyzeSecurityAudit: analyzeSecurityAudit,
    buildBatchVoucherChunks: buildBatchVoucherChunks,
    buildAutoExpiryScript: buildAutoExpiryScript,
    buildGrace48hSchedulerOnEvent: buildGrace48hSchedulerOnEvent,
    drawDualChart: drawDualChart,
    drawVoltageChart: drawVoltageChart,
    renderReceiptPng: renderReceiptPng,
    DD: DD
  };
})(this);
