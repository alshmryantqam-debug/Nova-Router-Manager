/* ====== Nova v8.0 Ultimate — Claude Micro-Craft UI + Sovereign Native WISP Engine ====== */
(() => {
  const $ = s => document.querySelector(s);
  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const sleep = ms => new Promise(r => setTimeout(r, ms));
  const {
    words, parseCli, errAr, same, exp, fb, fy, fu, fuh,
    parsePaymentText, analyzeFlappingLogs, analyzeSecurityAudit,
    buildBatchVoucherChunks, buildAutoExpiryScript, buildGrace48hSchedulerOnEvent,
    drawVoltageChart, renderReceiptPng, DD
  } = Core;
  const NA = window.Android;

  /* ====== 1. Persistent State (Android SQLite + Local Fallback) ====== */
  let C = {
    routers: [],
    cur: -1,
    wan: '',
    theme: 'gold',
    lastDarkTheme: 'gold',
    brand: 'شبكة سيف نت - SAIF.NET',
    hotspotHost: 'login.saif.net',
    payNote: 'الدفع متاح عبر شام كاش أو عند المعتمد',
    currency: 'ل.س',
    ph: {},
    debt: {},
    price: { '2M': 35000, '3M': 50000, '4M': 65000, '5M': 80000, '6M': 95000, '7M': 110000, '10M': 140000, '1M': 5000, '750': 3000 },
    sales: [],
    agents: [
      { id: 'ag1', name: 'معتمد المركز', phone: '0991000001', owed: 150000, paid: 100000, note: 'دفعات كروت أسبوعية' }
    ],
    towers: [
      { id: 'tw1', name: 'لينك AL-MORABAA (Mimosa C5c)', ip: '192.168.5.40', vendor: 'mimosa', community: 'public', note: '19.5 كم — 34dBi' },
      { id: 'tw2', name: 'بوابة ستارلنك (Starlink)', ip: '192.168.100.1', vendor: 'starlink', community: 'public', note: 'Starlink Dishy' },
      { id: 'tw3', name: 'سكتور الشمال (Rocket 5AC)', ip: '192.168.5.41', vendor: 'ubiquiti', community: 'public', note: 'قطاع 1 — airMAX AC' }
    ],
    pins: [
      { id: 'p1', name: 'البرج الرئيسي — سيف', area: 'جديد عكيدات', port: 'ether2', lat: '35.3359', lng: '40.1408', note: 'CCR2116 + 3 قطاعات' },
      { id: 'p2', name: 'برج الشمال — ميموزا', area: 'بانياس', port: 'ether5', lat: '35.3510', lng: '40.1620', note: 'Mimosa C5c Link' }
    ],
    tpl: 'السلام عليكم {name}، اشتراك الإنترنت ({profile}) ينتهي بتاريخ {date}. قيمة الاشتراك: {price}. المتبقي: {debt}. الدفع متاح عبر شام كاش أو المعتمد.',
    watch: { enabled: true, cpuMax: 85, tempMax: 68, voltMin: 22.0, tgToken: '', tgChat: '' },
    rbac: { enabled: false, bio: true, ownerPin: '1234', collectorPin: '', techPin: '' },
    autoExpMode: 'profile'
  };

  function loadPersistentState() {
    let raw = '';
    try {
      if (NA && NA.dbLoadState) raw = NA.dbLoadState();
      if (!raw || raw === '{}') raw = localStorage.getItem('nova_v8_state') || localStorage.getItem('nova_v6_state') || '{}';
      Object.assign(C, JSON.parse(raw));
    } catch (_) {}
    if (!Array.isArray(C.routers)) C.routers = [];
    if (!Array.isArray(C.sales)) C.sales = [];
    if (!Array.isArray(C.agents)) C.agents = [];
    if (!Array.isArray(C.towers)) C.towers = [];
    if (!Array.isArray(C.pins)) C.pins = [];
    if (!C.ph) C.ph = {};
    if (!C.debt) C.debt = {};
    if (!C.price) C.price = {};
    if (!C.watch) C.watch = { enabled: true, cpuMax: 85, tempMax: 68, voltMin: 22.0, tgToken: '', tgChat: '' };
    if (!C.rbac) C.rbac = { enabled: false, bio: true, ownerPin: '1234', collectorPin: '', techPin: '' };
  }
  loadPersistentState();

  const sv = () => {
    const str = JSON.stringify(C);
    try { localStorage.setItem('nova_v8_state', str); } catch (_) {}
    if (NA && NA.dbSaveState) try { NA.dbSaveState(str); } catch (_) {}
  };

  const THEME_BARS = { gold: ['#07080c', false], titanium: ['#050608', false], cyber: ['#03060f', false], daylight: ['#f2f5fa', true] };
  const applyTheme = t => {
    C.theme = THEME_BARS[t] ? t : 'gold';
    document.body.setAttribute('data-theme', C.theme);
    const meta = THEME_BARS[C.theme];
    const mt = document.querySelector('meta[name="theme-color"]');
    if (mt) mt.setAttribute('content', meta[0]);
    if (NA && NA.setSystemBars) try { NA.setSystemBars(meta[0], meta[1]); } catch (_) {}
    sv();
  };
  applyTheme(C.theme);

  /* ====== 2. RBAC Role Management ====== */
  let currentRole = 'owner';
  const ROLE_AR = { owner: 'المالك', collector: 'الجابي', tech: 'الفني' };
  const canFinance = () => currentRole === 'owner' || currentRole === 'collector';
  const isOwner = () => currentRole === 'owner';
  const canTech = () => currentRole === 'owner' || currentRole === 'tech';

  const audit = action => {
    if (NA && NA.dbAudit) try { NA.dbAudit(ROLE_AR[currentRole], currentRole, action); } catch (_) {}
    if (currentRole !== 'owner' && C.watch.tgToken && C.watch.tgChat && NA && NA.sendTelegram) {
      try { NA.sendTelegram('tg_aud_' + Date.now(), C.watch.tgToken, C.watch.tgChat, `👤 <b>نشاط [${ROLE_AR[currentRole]}]</b>\n${action}`); } catch (_) {}
    }
  };

  const syncMonitor = () => {
    const r = C.routers[C.cur];
    if (NA && NA.saveMonitorConfig && r && !useDemo) {
      try {
        NA.saveMonitorConfig(JSON.stringify({
          enabled: !!C.watch.enabled, name: r.name, host: r.host, port: +r.port,
          user: r.user, pass: r.pass || '', mode: r.mode || (r.tls ? 'api-ssl' : 'api'),
          cpuMax: +C.watch.cpuMax || 85, tempMax: +C.watch.tempMax || 68, voltMin: +C.watch.voltMin || 22.0,
          tgToken: C.watch.tgToken || '', tgChat: C.watch.tgChat || ''
        }));
      } catch (_) {}
    }
  };

  /* ====== 3. Full Phosphor 256x256 Filled Icons ====== */
  const I = {"wifi": "<path d=\"M140,204a12,12,0,1,1-12-12A12,12,0,0,1,140,204ZM237.08,87A172,172,0,0,0,18.92,87,8,8,0,0,0,29.08,99.37a156,156,0,0,1,197.84,0A8,8,0,0,0,237.08,87ZM205,122.77a124,124,0,0,0-153.94,0A8,8,0,0,0,61,135.31a108,108,0,0,1,134.06,0,8,8,0,0,0,11.24-1.3A8,8,0,0,0,205,122.77Zm-32.26,35.76a76.05,76.05,0,0,0-89.42,0,8,8,0,0,0,9.42,12.94,60,60,0,0,1,70.58,0,8,8,0,1,0,9.42-12.94Z\"/>", "users": "<path d=\"M244.8,150.4a8,8,0,0,1-11.2-1.6A51.6,51.6,0,0,0,192,128a8,8,0,0,1-7.37-4.89,8,8,0,0,1,0-6.22A8,8,0,0,1,192,112a24,24,0,1,0-23.24-30,8,8,0,1,1-15.5-4A40,40,0,1,1,219,117.51a67.94,67.94,0,0,1,27.43,21.68A8,8,0,0,1,244.8,150.4ZM190.92,212a8,8,0,1,1-13.84,8,57,57,0,0,0-98.16,0,8,8,0,1,1-13.84-8,72.06,72.06,0,0,1,33.74-29.92,48,48,0,1,1,58.36,0A72.06,72.06,0,0,1,190.92,212ZM128,176a32,32,0,1,0-32-32A32,32,0,0,0,128,176ZM72,120a8,8,0,0,0-8-8A24,24,0,1,1,87.24,82a8,8,0,1,0,15.5-4A40,40,0,1,0,37,117.51,67.94,67.94,0,0,0,9.6,139.19a8,8,0,1,0,12.8,9.61A51.6,51.6,0,0,1,64,128,8,8,0,0,0,72,120Z\"/>", "ticket": "<path d=\"M232,104a8,8,0,0,0,8-8V64a16,16,0,0,0-16-16H32A16,16,0,0,0,16,64V96a8,8,0,0,0,8,8,24,24,0,0,1,0,48,8,8,0,0,0-8,8v32a16,16,0,0,0,16,16H224a16,16,0,0,0,16-16V160a8,8,0,0,0-8-8,24,24,0,0,1,0-48ZM32,167.2a40,40,0,0,0,0-78.4V64H88V192H32Zm192,0V192H104V64H224V88.8a40,40,0,0,0,0,78.4Z\"/>", "port": "<path d=\"M237.66,18.34a8,8,0,0,0-11.32,0l-52.4,52.41-5.37-5.38a32.05,32.05,0,0,0-45.26,0L100,88.69l-6.34-6.35A8,8,0,0,0,82.34,93.66L88.69,100,65.37,123.31a32,32,0,0,0,0,45.26l5.38,5.37-52.41,52.4a8,8,0,0,0,11.32,11.32l52.4-52.41,5.37,5.38a32,32,0,0,0,45.26,0L156,167.31l6.34,6.35a8,8,0,0,0,11.32-11.32L167.31,156l23.32-23.31a32,32,0,0,0,0-45.26l-5.38-5.37,52.41-52.4A8,8,0,0,0,237.66,18.34Zm-116.29,161a16,16,0,0,1-22.62,0L76.69,157.25a16,16,0,0,1,0-22.62L100,111.31,144.69,156Zm57.94-57.94L156,144.69,111.31,100l23.32-23.31a16,16,0,0,1,22.62,0l22.06,22A16,16,0,0,1,179.31,121.37ZM88.57,35A8,8,0,0,1,103.43,29l8,20A8,8,0,0,1,96.57,55ZM24.57,93A8,8,0,0,1,35,88.57l20,8A8,8,0,0,1,49,111.43l-20-8A8,8,0,0,1,24.57,93ZM231.43,163a8,8,0,0,1-10.4,4.46l-20-8A8,8,0,1,1,207,144.57l20,8A8,8,0,0,1,231.43,163Zm-64,58.06A8,8,0,0,1,152.57,227l-8-20A8,8,0,0,1,159.43,201Z\"/>", "radar": "<path d=\"M128,88a40,40,0,1,0,40,40A40,40,0,0,0,128,88Zm0,64a24,24,0,1,1,24-24A24,24,0,0,1,128,152Zm73.71,7.14a80,80,0,0,1-14.08,22.2,8,8,0,0,1-11.92-10.67,63.95,63.95,0,0,0,0-85.33,8,8,0,1,1,11.92-10.67,80.08,80.08,0,0,1,14.08,84.47ZM69,103.09a64,64,0,0,0,11.26,67.58,8,8,0,0,1-11.92,10.67,79.93,79.93,0,0,1,0-106.67A8,8,0,1,1,80.29,85.34,63.77,63.77,0,0,0,69,103.09ZM248,128a119.58,119.58,0,0,1-34.29,84,8,8,0,1,1-11.42-11.2,103.9,103.9,0,0,0,0-145.56A8,8,0,1,1,213.71,44,119.58,119.58,0,0,1,248,128ZM53.71,200.78A8,8,0,1,1,42.29,212a119.87,119.87,0,0,1,0-168,8,8,0,1,1,11.42,11.2,103.9,103.9,0,0,0,0,145.56Z\"/>", "chat": "<path d=\"M140,128a12,12,0,1,1-12-12A12,12,0,0,1,140,128ZM84,116a12,12,0,1,0,12,12A12,12,0,0,0,84,116Zm88,0a12,12,0,1,0,12,12A12,12,0,0,0,172,116Zm60,12A104,104,0,0,1,79.12,219.82L45.07,231.17a16,16,0,0,1-20.24-20.24l11.35-34.05A104,104,0,1,1,232,128Zm-16,0A88,88,0,1,0,51.81,172.06a8,8,0,0,1,.66,6.54L40,216,77.4,203.53a7.85,7.85,0,0,1,2.53-.42,8,8,0,0,1,4,1.08A88,88,0,0,0,216,128Z\"/>", "grid": "<path d=\"M104,40H56A16,16,0,0,0,40,56v48a16,16,0,0,0,16,16h48a16,16,0,0,0,16-16V56A16,16,0,0,0,104,40Zm0,64H56V56h48v48Zm96-64H152a16,16,0,0,0-16,16v48a16,16,0,0,0,16,16h48a16,16,0,0,0,16-16V56A16,16,0,0,0,200,40Zm0,64H152V56h48v48Zm-96,32H56a16,16,0,0,0-16,16v48a16,16,0,0,0,16,16h48a16,16,0,0,0,16-16V152A16,16,0,0,0,104,136Zm0,64H56V152h48v48Zm96-64H152a16,16,0,0,0-16,16v48a16,16,0,0,0,16,16h48a16,16,0,0,0,16-16V152A16,16,0,0,0,200,136Zm0,64H152V152h48v48Z\"/>", "back": "<path d=\"M221.66,133.66l-72,72a8,8,0,0,1-11.32-11.32L196.69,136H40a8,8,0,0,1,0-16H196.69L138.34,61.66a8,8,0,0,1,11.32-11.32l72,72A8,8,0,0,1,221.66,133.66Z\"/>", "bell": "<path d=\"M221.8,175.94C216.25,166.38,208,139.33,208,104a80,80,0,1,0-160,0c0,35.34-8.26,62.38-13.81,71.94A16,16,0,0,0,48,200H88.81a40,40,0,0,0,78.38,0H208a16,16,0,0,0,13.8-24.06ZM128,216a24,24,0,0,1-22.62-16h45.24A24,24,0,0,1,128,216ZM48,184c7.7-13.24,16-43.92,16-80a64,64,0,1,1,128,0c0,36.05,8.28,66.73,16,80Z\"/>", "set": "<path d=\"M40,88H73a32,32,0,0,0,62,0h81a8,8,0,0,0,0-16H135a32,32,0,0,0-62,0H40a8,8,0,0,0,0,16Zm64-24A16,16,0,1,1,88,80,16,16,0,0,1,104,64ZM216,168H199a32,32,0,0,0-62,0H40a8,8,0,0,0,0,16h97a32,32,0,0,0,62,0h17a8,8,0,0,0,0-16Zm-48,24a16,16,0,1,1,16-16A16,16,0,0,1,168,192Z\"/>", "moon": "<path d=\"M233.54,142.23a8,8,0,0,0-8-2,88.08,88.08,0,0,1-109.8-109.8,8,8,0,0,0-10-10,104.84,104.84,0,0,0-52.91,37A104,104,0,0,0,136,224a103.09,103.09,0,0,0,62.52-20.88,104.84,104.84,0,0,0,37-52.91A8,8,0,0,0,233.54,142.23ZM188.9,190.34A88,88,0,0,1,65.66,6
