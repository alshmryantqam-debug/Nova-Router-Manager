/* Minimal Pure-JS Offline ISO/IEC 18004 QR Code Generator (Versions 1-6, Level L, Byte Mode) */
(function (g) {
  var GF_EXP = new Uint8Array(512), GF_LOG = new Uint8Array(256);
  (function () {
    var x = 1;
    for (var i = 0; i < 255; i++) {
      GF_EXP[i] = x; GF_LOG[x] = i;
      x <<= 1; if (x & 0x100) x ^= 0x11d;
    }
    for (var j = 255; j < 512; j++) GF_EXP[j] = GF_EXP[j - 255];
  })();

  function gfMul(a, b) { return (a === 0 || b === 0) ? 0 : GF_EXP[GF_LOG[a] + GF_LOG[b]]; }
  function rsPoly(ecLen) {
    var poly = [1];
    for (var i = 0; i < ecLen; i++) {
      var next = new Array(poly.length + 1).fill(0);
      var factor = GF_EXP[i];
      for (var j = 0; j < poly.length; j++) {
        next[j] ^= poly[j];
        next[j + 1] ^= gfMul(poly[j], factor);
      }
      poly = next;
    }
    return poly;
  }
  function rsEncode(data, ecLen) {
    var gen = rsPoly(ecLen);
    var res = data.concat(new Array(ecLen).fill(0));
    for (var i = 0; i < data.length; i++) {
      var coef = res[i];
      if (coef !== 0) {
        for (var j = 1; j < gen.length; j++) res[i + j] ^= gfMul(gen[j], coef);
      }
    }
    return res.slice(data.length);
  }

  // Version specs for ECC Level L: [version, dataCodewords, ecCodewordsPerBlock, blocks, alignPositions]
  var SPECS = [
    [1, 19, 7, 1, []],
    [2, 34, 10, 1, [6, 18]],
    [3, 55, 15, 1, [6, 22]],
    [4, 80, 20, 1, [6, 26]],
    [5, 108, 26, 1, [6, 30]],
    [6, 136, 18, 2, [6, 34]]
  ];

  function toUtf8Bytes(str) {
    var out = [];
    for (var i = 0; i < str.length; i++) {
      var c = str.charCodeAt(i);
      if (c < 128) out.push(c);
      else if (c < 2048) { out.push(0xc0 | (c >> 6), 0x80 | (c & 63)); }
      else { out.push(0xe0 | (c >> 12), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63)); }
    }
    return out;
  }

  function makeMatrix(text) {
    var bytes = toUtf8Bytes(String(text || ''));
    var spec = null;
    for (var s = 0; s < SPECS.length; s++) {
      if (bytes.length + 2 <= SPECS[s][1]) { spec = SPECS[s]; break; }
    }
    if (!spec) { bytes = bytes.slice(0, 132); spec = SPECS[SPECS.length - 1]; }

    var ver = spec[0], dataCap = spec[1], ecLen = spec[2], blocks = spec[3], align = spec[4];
    var size = ver * 4 + 17;

    // Build bit stream: Mode 0100 (Byte), 8-bit length, payload, terminator, pad
    var bits = [];
    function pushBits(val, len) { for (var b = len - 1; b >= 0; b--) bits.push((val >> b) & 1); }
    pushBits(4, 4);
    pushBits(bytes.length, 8);
    for (var i = 0; i < bytes.length; i++) pushBits(bytes[i], 8);
    var maxBits = dataCap * 8;
    for (var t = 0; t < 4 && bits.length < maxBits; t++) bits.push(0);
    while (bits.length % 8 !== 0) bits.push(0);
    var padBytes = [0xec, 0x11], pi = 0;
    while (bits.length < maxBits) { pushBits(padBytes[pi % 2], 8); pi++; }

    var dataCw = [];
    for (var k = 0; k < bits.length; k += 8) {
      var v = 0; for (var b = 0; b < 8; b++) v = (v << 1) | bits[k + b];
      dataCw.push(v);
    }

    // Split into blocks & interleave
    var blkSize = Math.floor(dataCap / blocks);
    var dBlocks = [], eBlocks = [];
    for (var bl = 0; bl < blocks; bl++) {
      var chunk = dataCw.slice(bl * blkSize, (bl + 1) * blkSize);
      dBlocks.push(chunk);
      eBlocks.push(rsEncode(chunk, ecLen));
    }
    var finalCw = [];
    for (var c = 0; c < blkSize; c++) for (var bl2 = 0; bl2 < blocks; bl2++) finalCw.push(dBlocks[bl2][c]);
    for (var e = 0; e < ecLen; e++) for (var bl3 = 0; bl3 < blocks; bl3++) finalCw.push(eBlocks[bl3][e]);

    // Initialize matrix: 0=empty, 1=white(func), 2=black(func), 3=white(data), 4=black(data)
    var m = Array.from({ length: size }, function () { return new Uint8Array(size); });
    function setF(r, c, dark) { if (r >= 0 && r < size && c >= 0 && c < size) m[r][c] = dark ? 2 : 1; }

    function drawFinder(r0, c0) {
      for (var dr = -1; dr <= 7; dr++) {
        for (var dc = -1; dc <= 7; dc++) {
          var r = r0 + dr, c = c0 + dc;
          if (r < 0 || r >= size || c < 0 || c >= size) continue;
          var dark = (dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6) &&
            (dr === 0 || dr === 6 || dc === 0 || dc === 6 || (dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4));
          setF(r, c, dark);
        }
      }
    }
    drawFinder(0, 0); drawFinder(0, size - 7); drawFinder(size - 7, 0);

    // Alignment patterns
    for (var ai = 0; ai < align.length; ai++) {
      for (var aj = 0; aj < align.length; aj++) {
        var ar = align[ai], ac = align[aj];
        if ((ar === 6 && ac === 6) || (ar === 6 && ac === size - 7) || (ar === size - 7 && ac === 6)) continue;
        for (var dr = -2; dr <= 2; dr++) {
          for (var dc = -2; dc <= 2; dc++) {
            setF(ar + dr, ac + dc, Math.max(Math.abs(dr), Math.abs(dc)) !== 1);
          }
        }
      }
    }

    // Timing patterns
    for (var ti = 8; ti < size - 8; ti++) {
      if (m[6][ti] === 0) setF(6, ti, ti % 2 === 0);
      if (m[ti][6] === 0) setF(ti, 6, ti % 2 === 0);
    }

    // Dark module & reserve format info areas
    setF(size - 8, 8, true);
    for (var fi = 0; fi < 9; fi++) {
      if (m[8][fi] === 0) setF(8, fi, false);
      if (m[fi][8] === 0) setF(fi, 8, false);
    }
    for (var fj = size - 8; fj < size; fj++) {
      if (m[8][fj] === 0) setF(8, fj, false);
      if (m[fj][8] === 0) setF(fj, 8, false);
    }

    // Place data bits (Mask 0: (r + c) % 2 === 0)
    var bitIdx = 0, totalBits = finalCw.length * 8, up = true;
    for (var col = size - 1; col > 0; col -= 2) {
      if (col === 6) col--;
      for (var step = 0; step < size; step++) {
        var row = up ? (size - 1 - step) : step;
        for (var dx = 0; dx < 2; dx++) {
          var cc = col - dx;
          if (m[row][cc] !== 0) continue;
          var bit = 0;
          if (bitIdx < totalBits) {
            bit = (finalCw[bitIdx >> 3] >> (7 - (bitIdx & 7))) & 1;
            bitIdx++;
          }
          if (((row + cc) & 1) === 0) bit ^= 1; // Mask pattern 0
          m[row][cc] = bit ? 4 : 3;
        }
      }
      up = !up;
    }

    // Format string for ECC Level L (01) + Mask 0 (000) -> 15-bit BCH + XOR 0x5412 = 0x77C4 (111011111000100)
    var fmt = 0x77c4;
    var fCoords1 = [[8,0],[8,1],[8,2],[8,3],[8,4],[8,5],[8,7],[8,8],[7,8],[5,8],[4,8],[3,8],[2,8],[1,8],[0,8]];
    var fCoords2 = [[size-1,8],[size-2,8],[size-3,8],[size-4,8],[size-5,8],[size-6,8],[size-7,8],[8,size-8],[8,size-7],[8,size-6],[8,size-5],[8,size-4],[8,size-3],[8,size-2],[8,size-1]];
    for (var fb = 0; fb < 15; fb++) {
      var isDark = ((fmt >> (14 - fb)) & 1) === 1;
      setF(fCoords1[fb][0], fCoords1[fb][1], isDark);
      setF(fCoords2[fb][0], fCoords2[fb][1], isDark);
    }

    return { size: size, m: m };
  }

  function toSvg(text, px) {
    var qr = makeMatrix(text), s = qr.size, q = 2, tot = s + q * 2;
    var d = '';
    for (var r = 0; r < s; r++) {
      for (var c = 0; c < s; c++) {
        if (qr.m[r][c] === 2 || qr.m[r][c] === 4) {
          d += 'M' + (c + q) + ',' + (r + q) + 'h1v1h-1z';
        }
      }
    }
    var wh = px || 86;
    return '<svg xmlns="http://www.w3.org/2000/svg" width="' + wh + '" height="' + wh + '" viewBox="0 0 ' + tot + ' ' + tot + '" shape-rendering="crispEdges"><rect width="' + tot + '" height="' + tot + '" fill="#fff"/><path d="' + d + '" fill="#000"/></svg>';
  }

  g.QR = { toSvg: toSvg };
})(this);
