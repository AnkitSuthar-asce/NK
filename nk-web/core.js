/* NK Wood Work — Pure JS port of SizeCalculator, ItemClassifier, BillValidator & OcrLineParser */
(function (global) {
  "use strict";

  const FEET_INCH_ATOM = `(?:(\\d+(?:\\.\\d+)?)\\s*['’′](?:\\s*(\\d+(?:\\.\\d+)?)\\s*["”″]?)?|(\\d+(?:\\.\\d+)?)\\s*["”″]?)`;
  const RFT_REGEX = /^\s*(\d+(?:\.\d+)?)\s*(?:rft|r\.?\s*ft|lft|run\.?\s*ft|running\s*feet?)\s*$/i;
  const TWO_D_REGEX = new RegExp(`^\\s*${FEET_INCH_ATOM}\\s*[xX×*]\\s*${FEET_INCH_ATOM}\\s*$`);
  const SINGLE_FEET_REGEX = /^\s*(\d+(?:\.\d+)?)\s*['’′](?:\s*(\d+(?:\.\d+)?)\s*["”″]?)?\s*$/;
  const NOS_REGEX = /^\s*(?:nos\.?|pcs\.?|count|—|-)\s*$/i;

  const LEADING_SNO = /^\s*\d{1,3}\s*[.)]\s+|^\s*\d{1,3}\s+(?=[A-Za-z]{2,})/;
  const TRAILING_QTY = /(?:\s*[-–—:=]\s*|\s{2,})(\d+(?:\.\d+)?)\s*$/;
  const STRICT_SIZE_INLINE = new RegExp(
    `(${FEET_INCH_ATOM}\\s*[xX×*]\\s*${FEET_INCH_ATOM}|\\d+(?:\\.\\d+)?\\s*(?:rft|r\\.?\\s*ft|lft))`,
    "i"
  );
  const LOOSE_SIZE_INLINE = /(\d+(?:\.\d+)?['’′"”″]?(?:\s*\d+["”″]?)?\s*[xX×*]\s*\d+(?:\.\d+)?['’′"”″]?(?:\s*\d+["”″]?)?)/;
  const HEADER_NOISE_LINE = /^(date|page|page\s*\d+|s\.?\s*no|description|nk\s*wood\s*work|total\b.*|[_—\-=\s.]+)$/i;

  const ROOM_HEADING_KEYWORDS = [
    "ground floor", "first floor", "second floor", "living room", "master room",
    "master bedroom", "daughter room", "daughter bedroom", "kids room", "guest room",
    "pooja room", "puja room", "kitchen", "kichen", "outdoor", "terrace",
    "balcony", "rework", "hall", "dining", "bedroom", "bathroom", "utility", "store room"
  ];

  const COMMON_HEADINGS = [
    "Ground Floor",
    "Ground Floor - Living room",
    "Pooja Room",
    "Kitchen",
    "Master Bedroom",
    "Daughter Bedroom",
    "Terrace Living Room",
    "Outdoor",
    "Rework",
    "Store Room"
  ];

  const SPELLING_RULES = [
    [/\bkichen\b/gi, "Kitchen"],
    [/\bsoport\b|\bsuport\b/gi, "support"],
    [/\bdomy\b|\bdumy\b/gi, "dummy"],
    [/\bdor\b/gi, "door"],
    [/\bmengate\b|\bmen\s+gate\b/gi, "Main gate"],
    [/\bcrocry\b/gi, "Crockery"],
    [/\btendom\b/gi, "Tandem"],
    [/\btrolly\b/gi, "Trolley"],
    [/\bdrower\b/gi, "Drawer"],
    [/\bflor\b/gi, "Floor"],
    [/\bdaughtor\b/gi, "Daughter"],
    [/\bpolmet\b/gi, "Pelmet"],
    [/\bto\.?\s*v\.?\s*unit\b/gi, "TV unit"]
  ];

  const TYPE_RULES = [
    [/head\s*board.*panel/i, "Headboard Panelling"],
    [/mirror.*panel/i, "Mirror Panelling"],
    [/round.*panel.*cover/i, "Round Panelling (Cover)"],
    [/stair.*gauge.*panel/i, "Stair Gauge Panelling"],
    [/wall.*panel/i, "Wall Panelling"],
    [/round.*panel/i, "Round Panelling"],
    [/panel+ing/i, "Panelling"],
    [/door\s*frame\s*box/i, "Door Frame Box"],
    [/kitchen.*door\s*frame/i, "Door Frame"],
    [/door\s*frame/i, "Door Frame"],
    [/main\s*gate|men\s*gate/i, "Main Gate"],
    [/store\s*room\s*door|\bdoor\b/i, "Door"],
    [/round.*dummy\s*box/i, "Round Dummy Box"],
    [/panel.*dummy\s*box/i, "Panel Dummy Box"],
    [/dummy\s*box/i, "Dummy Box"],
    [/open\s*box/i, "Open Box"],
    [/tv\s*unit\s*box|t\.?\s*v\.?\s*unit/i, "TV Unit Box"],
    [/stair.*gauge.*box.*trol+ey|trol+ey/i, "Trolley"],
    [/tandem\s*box|tendom\s*box/i, "Tandem Box"],
    [/stair.*gauge.*box/i, "Stair Gauge Box"],
    [/crock?e?ry\s*unit/i, "Crockery Unit"],
    [/kitchen\s*counter/i, "Kitchen Counter"],
    [/round.*ceiling/i, "Round Ceiling"],
    [/ceiling\s*outdoor|outdoor\s*ceiling/i, "Ceiling Outdoor"],
    [/ceiling\s*support|ceiling.*soport/i, "Support"],
    [/ceiling/i, "Ceiling"],
    [/pelmet|polmet/i, "Pelmet"],
    [/drawer|drower/i, "Drawer"],
    [/round.*partition/i, "Round Partition"],
    [/partition/i, "Partition"],
    [/support|soport/i, "Support"],
    [/\bpanel\b/i, "Panel"]
  ];

  function uid() {
    if (global.crypto && crypto.randomUUID) return crypto.randomUUID();
    return "id_" + Math.random().toString(36).slice(2) + Date.now().toString(36);
  }

  /** True HALF_EVEN banker's rounding to 2 decimal places */
  function roundHalfEven2(num) {
    if (!Number.isFinite(num)) return 0;
    const sign = num < 0 ? -1 : 1;
    const scaled = Math.abs(num) * 100;
    const floor = Math.floor(scaled);
    const diff = scaled - floor;
    const eps = 1e-9;
    let rounded;
    if (diff > 0.5 + eps) rounded = floor + 1;
    else if (diff < 0.5 - eps) rounded = floor;
    else rounded = floor % 2 === 0 ? floor : floor + 1;
    return (sign * rounded) / 100;
  }

  function formatPdfDecimal(num) {
    const r = roundHalfEven2(num);
    const s = r.toFixed(2).replace(/0$/, "");
    return s;
  }

  function formatMoney(num) {
    const r = roundHalfEven2(num);
    try {
      return r.toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
    } catch (_) {
      return r.toFixed(2);
    }
  }

  function formatPlainNum(num) {
    if (!Number.isFinite(num)) return "0";
    return parseFloat(Number(num).toFixed(4)).toString();
  }

  function normalizeQuotes(raw) {
    return String(raw || "")
      .replace(/[’‘′]/g, "'")
      .replace(/[“”″]/g, '"')
      .replace(/''/g, '"')
      .replace(/×/g, "x");
  }

  function normalizeSpelling(input) {
    let text = String(input || "").trim();
    for (const [re, rep] of SPELLING_RULES) text = text.replace(re, rep);
    return text;
  }

  function classifyItem(description) {
    const cleaned = normalizeSpelling(description).trim();
    if (!cleaned) return "Uncategorized";
    for (const [re, label] of TYPE_RULES) {
      if (re.test(cleaned)) return label;
    }
    const base = cleaned.replace(/\([^)]*\)/g, "").trim() || cleaned;
    return base.split(/\s+/).map(w => w.charAt(0).toUpperCase() + w.slice(1).toLowerCase()).join(" ");
  }

  function unitLabel(unit) {
    if (unit === "RFT") return "Rft";
    if (unit === "NOS") return "Nos";
    return "Sft";
  }

  function formatInchesAsFeetInches(totalInches) {
    const rounded = roundHalfEven2(totalInches);
    const whole = Math.floor(rounded);
    const frac = roundHalfEven2(rounded - whole);
    const ft = Math.floor(whole / 12);
    const rem = whole % 12;
    const inchStr = frac === 0 ? String(rem) : formatPlainNum(rem + frac);
    return `${ft}'${inchStr}"`;
  }

  function extractInches(ftStr, inWithFtStr, pureInStr) {
    if (ftStr) {
      const ft = parseFloat(ftStr);
      const inch = inWithFtStr ? parseFloat(inWithFtStr) : 0;
      if (!Number.isFinite(ft) || !Number.isFinite(inch)) return null;
      return ft * 12 + inch;
    }
    if (pureInStr) {
      const v = parseFloat(pureInStr);
      return Number.isFinite(v) ? v : null;
    }
    return null;
  }

  function parseAndCalculate(rawSize, qty, unitOverride) {
    const q = Number.isFinite(Number(qty)) ? Number(qty) : 1;
    const cleaned = normalizeQuotes(rawSize).trim();
    if (q < 0) {
      return { isValid: false, unit: unitOverride || "NOS", areaPerUnit: 0, totalAreaRounded: 0, errorReason: "Quantity cannot be negative" };
    }
    if (!cleaned || NOS_REGEX.test(cleaned)) {
      return { isValid: true, unit: unitOverride || "NOS", areaPerUnit: 1, totalAreaRounded: roundHalfEven2(q), normalizedFeetInches: "" };
    }
    const rftM = cleaned.match(RFT_REGEX);
    if (rftM) {
      const len = parseFloat(rftM[1]);
      if (!Number.isFinite(len) || len <= 0) {
        return { isValid: false, unit: unitOverride || "RFT", areaPerUnit: 0, totalAreaRounded: 0, errorReason: `Could not read Rft value: "${rawSize}"` };
      }
      return { isValid: true, unit: unitOverride || "RFT", areaPerUnit: len, totalAreaRounded: roundHalfEven2(len * q), normalizedFeetInches: `${formatPlainNum(len)} rft` };
    }
    const twoM = cleaned.match(TWO_D_REGEX);
    if (twoM) {
      const w = extractInches(twoM[1], twoM[2], twoM[3]);
      const h = extractInches(twoM[4], twoM[5], twoM[6]);
      if (w === null || h === null) {
        return { isValid: false, unit: unitOverride || "SFT", areaPerUnit: 0, totalAreaRounded: 0, errorReason: `Could not read dimensions in "${rawSize}"` };
      }
      if (w <= 0 || h <= 0) {
        return { isValid: false, unit: unitOverride || "SFT", areaPerUnit: 0, totalAreaRounded: 0, errorReason: "Size must be greater than zero" };
      }
      const areaPerUnit = (w * h) / 144;
      const totalRounded = roundHalfEven2((w * h * q) / 144);
      const normText = `${formatInchesAsFeetInches(w)} x ${formatInchesAsFeetInches(h)}`;
      return { isValid: true, unit: unitOverride || "SFT", areaPerUnit, totalAreaRounded: totalRounded, normalizedFeetInches: normText };
    }
    const singleFtM = cleaned.match(SINGLE_FEET_REGEX);
    if (singleFtM) {
      const ft = parseFloat(singleFtM[1]);
      const inch = singleFtM[2] ? parseFloat(singleFtM[2]) : 0;
      const lenFt = ft + inch / 12;
      return { isValid: true, unit: unitOverride || "RFT", areaPerUnit: lenFt, totalAreaRounded: roundHalfEven2(lenFt * q), normalizedFeetInches: `${ft}'${inch}"` };
    }
    return {
      isValid: false,
      unit: unitOverride || "SFT",
      areaPerUnit: 0,
      totalAreaRounded: 0,
      errorReason: `Enter size in inches (e.g. 96 x 12), or leave blank for Nos. Could not read: "${rawSize}"`
    };
  }

  function convertSizeToFeetInches(rawSize) {
    const res = parseAndCalculate(rawSize, 1);
    return res.isValid && res.normalizedFeetInches ? res.normalizedFeetInches : rawSize;
  }

  function dupSig(description, sizeText, qty) {
    const d = String(description || "").trim().toLowerCase().replace(/\s+/g, " ");
    const s = normalizeQuotes(sizeText).trim().toLowerCase().replace(/\s+/g, "");
    const q = formatPlainNum(Number(qty || 1));
    return `${d}|${s}|${q}`;
  }

  function computeBill(bill) {
    const rows = bill.rows || [];
    const seen = new Map();
    const dupKeys = new Set();
    let tempDesc = "";
    for (const row of rows) {
      if (row.isHeading) { tempDesc = ""; continue; }
      const eff = row.isSubSize && !String(row.description || "").trim() ? tempDesc : String(row.description || "");
      if (!row.isSubSize || String(row.description || "").trim()) tempDesc = eff;
      if (eff.trim()) {
        const k = dupSig(eff, row.sizeText, row.qty);
        const c = (seen.get(k) || 0) + 1;
        seen.set(k, c);
        if (c > 1) dupKeys.add(k);
      }
    }

    let sNo = 0, lastDesc = "";
    let totalAmount = 0, totalSft = 0, totalRft = 0, totalNos = 0;
    let itemCount = 0, flaggedCount = 0, missingRateCount = 0;

    const computedRows = rows.map((row, idx) => {
      if (row.isHeading) {
        lastDesc = "";
        return {
          row, index: idx, displaySNo: null,
          effectiveDescription: row.description || "",
          displayDescription: row.description || "",
          itemType: "", unit: "SFT", areaRounded: 0,
          normalizedFeetInches: "", isSizeInvalid: false, sizeError: null,
          effectiveRate: null, amount: 0, isDuplicateHint: false
        };
      }
      const isCont = Boolean(row.isSubSize && sNo > 0);
      let displaySNo = null, effDesc = "", dispDesc = "";
      if (isCont) {
        effDesc = String(row.description || "").trim() || lastDesc;
        dispDesc = "";
      } else {
        sNo += 1;
        displaySNo = sNo;
        effDesc = String(row.description || "");
        dispDesc = effDesc;
        lastDesc = effDesc;
      }
      itemCount += 1;
      const qtyNum = row.qty === "" || row.qty === null || row.qty === undefined ? 1 : Number(row.qty);
      const parsed = parseAndCalculate(row.sizeText, qtyNum, row.unitOverride || null);
      const areaRounded = parsed.isValid ? parsed.totalAreaRounded : 0;
      const rateVal = row.rate === "" || row.rate === null || row.rate === undefined ? null : Number(row.rate);
      const effectiveRate = rateVal !== null && Number.isFinite(rateVal) ? rateVal : null;
      const amount = parsed.isValid && effectiveRate !== null && effectiveRate >= 0
        ? roundHalfEven2(areaRounded * effectiveRate)
        : 0;

      if (parsed.isValid) {
        if (parsed.unit === "SFT") totalSft += areaRounded;
        else if (parsed.unit === "RFT") totalRft += areaRounded;
        else totalNos += areaRounded;
      }
      totalAmount += amount;
      if (row.isFlagged || !parsed.isValid) flaggedCount += 1;
      if (effectiveRate === null || effectiveRate <= 0) missingRateCount += 1;

      const isDup = effDesc.trim().length > 0 && dupKeys.has(dupSig(effDesc, row.sizeText, qtyNum));
      return {
        row, index: idx, displaySNo,
        effectiveDescription: effDesc,
        displayDescription: dispDesc,
        itemType: classifyItem(effDesc),
        unit: parsed.unit,
        areaRounded,
        normalizedFeetInches: parsed.normalizedFeetInches || "",
        isSizeInvalid: !parsed.isValid,
        sizeError: parsed.errorReason || null,
        effectiveRate,
        amount,
        isDuplicateHint: isDup
      };
    });

    return {
      bill,
      rows: computedRows,
      totalAmount: roundHalfEven2(totalAmount),
      totalSft: roundHalfEven2(totalSft),
      totalRft: roundHalfEven2(totalRft),
      totalNos: roundHalfEven2(totalNos),
      itemCount,
      flaggedCount,
      missingRateCount
    };
  }

  function buildRateGroups(computed) {
    const map = new Map();
    for (const cr of computed.rows) {
      if (cr.row.isHeading) continue;
      const key = `${cr.itemType.toLowerCase()}|${cr.unit}`;
      if (!map.has(key)) map.set(key, []);
      map.get(key).push(cr);
    }
    const order = { SFT: 0, RFT: 1, NOS: 2 };
    return Array.from(map.entries()).map(([key, list]) => {
      const first = list[0];
      const counts = new Map();
      for (const cr of list) {
        if (!cr.row.isRateOverridden && cr.effectiveRate !== null) {
          counts.set(cr.effectiveRate, (counts.get(cr.effectiveRate) || 0) + 1);
        }
      }
      let commonRate = null, best = 0;
      for (const [r, c] of counts.entries()) {
        if (c > best) { best = c; commonRate = r; }
      }
      if (commonRate === null) {
        const any = list.find(cr => cr.effectiveRate !== null);
        commonRate = any ? any.effectiveRate : null;
      }
      return {
        key,
        itemType: first.itemType,
        unit: first.unit,
        lineCount: list.length,
        overriddenCount: list.filter(cr => cr.row.isRateOverridden).length,
        currentRate: commonRate
      };
    }).sort((a, b) => (order[a.unit] - order[b.unit]) || a.itemType.localeCompare(b.itemType));
  }

  function validateBill(computed) {
    const issues = [];
    const b = computed.bill;
    if (!String(b.clientName || "").trim()) issues.push({ category: "HEADER", severity: "warning", message: "Client name is blank.", rowId: null });
    if (!String(b.location || "").trim()) issues.push({ category: "HEADER", severity: "warning", message: "Location is blank.", rowId: null });
    if (!String(b.date || "").trim()) issues.push({ category: "HEADER", severity: "warning", message: "Bill date is blank.", rowId: null });

    const seen = new Map();
    for (const cr of computed.rows) {
      if (cr.row.isHeading) continue;
      const lbl = cr.displaySNo ? `#${cr.displaySNo}` : "Sub-row";
      const desc = cr.effectiveDescription.trim() || "(No description)";
      if (!cr.effectiveDescription.trim()) {
        issues.push({ category: "OCR_REVIEW", severity: "warning", message: `${lbl}: Description is empty.`, rowId: cr.row.id });
      }
      if (cr.row.isFlagged) {
        issues.push({ category: "OCR_REVIEW", severity: "warning", message: `${lbl} ${desc}: ${cr.row.flagReason || "Flagged for manual check"}`, rowId: cr.row.id });
      }
      if (cr.isSizeInvalid) {
        issues.push({ category: "SIZE", severity: "error", message: `${lbl} ${desc}: ${cr.sizeError || "Unreadable size"}`, rowId: cr.row.id });
      }
      if (cr.effectiveRate === null || cr.effectiveRate <= 0) {
        issues.push({ category: "RATE", severity: "warning", message: `${lbl} ${desc} (${cr.itemType} / ${unitLabel(cr.unit)}) has no rate set.`, rowId: cr.row.id });
      }
      if (cr.effectiveDescription.trim()) {
        const sig = dupSig(cr.effectiveDescription, cr.row.sizeText, cr.row.qty);
        if (seen.has(sig)) {
          issues.push({ category: "DUPLICATE", severity: "warning", message: `${lbl} ${desc} looks similar to row #${seen.get(sig)}.`, rowId: cr.row.id });
        } else {
          seen.set(sig, cr.displaySNo || cr.index + 1);
        }
      }
    }
    return issues;
  }

  function suggestQuotedInches(looseSize) {
    const m = String(looseSize || "").trim().match(/^(\d+(?:\.\d+)?)\s*['’′"”″]?\s*[xX×*]\s*(\d+(?:\.\d+)?)\s*['’′"”″]?\s*$/);
    if (!m) return null;
    return `${m[1]}" x ${m[2]}"`;
  }

  function isObviousOcrGarbage(raw) {
    const trimmed = String(raw || "").trim();
    if (trimmed.length <= 2) return !/[a-zA-Z]/.test(trimmed) && !/^\d+$/.test(trimmed);
    const nonSpace = trimmed.replace(/\s+/g, "");
    if (!nonSpace) return true;
    const alnum = (trimmed.match(/[a-zA-Z0-9]/g) || []).length;
    if (alnum === 0) return true;
    if (nonSpace.length >= 4 && alnum / nonSpace.length < 0.35) return true;
    if (new Set(trimmed).size <= 2 && !/^\d+$/.test(trimmed)) return true;
    return false;
  }

  function repairCommonOcrGlitches(text) {
    let s = String(text || "")
      .replace(/[»«‟„]/g, '"')
      .replace(/[`´]/g, "'");
    s = s.replace(/\b[lI](\d{1,3})\s*(["'xX×*])/g, "1$1$2");
    s = s.replace(/(\d)[lI]\s*(["'xX×*])/g, "$11$2");
    s = s.replace(/(\d)[oO]\s*(["'xX×*])/g, "$10$2");
    return s;
  }

  function isLikelyHeading(text) {
    const lower = normalizeSpelling(text).toLowerCase();
    const itemSignals = ["counter", "door frame", "dor frame", "unit", "box", "drawer", "drower", "trolley", "trolly", "panel", "support", "soport", "pelmet", "gate", "ceiling", "partition"];
    if (itemSignals.some(s => lower.includes(s))) return false;
    return ROOM_HEADING_KEYWORDS.some(k => lower.includes(k));
  }

  function parseOcrLinesDetailed(rawText, sourcePageLabel, initialLastDesc) {
    const lines = [];
    const noiseLines = [];
    let lastItemDesc = initialLastDesc || "";
    const rawLines = String(rawText || "").split(/\r?\n/).map(l => l.trim()).filter(Boolean);

    for (const raw of rawLines) {
      if (HEADER_NOISE_LINE.test(raw)) continue;
      if (isObviousOcrGarbage(raw)) {
        noiseLines.push(raw);
        continue;
      }
      const sanitized = repairCommonOcrGlitches(normalizeQuotes(raw));
      const cleanedLine = sanitized.replace(/^[|!_~`^.,;:\s]+/, "").trim();
      const hasSizeLike = STRICT_SIZE_INLINE.test(cleanedLine) || LOOSE_SIZE_INLINE.test(cleanedLine);
      const withoutLeading = cleanedLine.replace(LEADING_SNO, "").trim();

      if (!hasSizeLike && isLikelyHeading(withoutLeading)) {
        const normalized = normalizeSpelling(withoutLeading);
        lastItemDesc = "";
        lines.push({
          id: uid(), included: true, isHeading: true, isSubSize: false,
          description: normalized, sizeText: "", qtyText: "1", unit: null,
          rateText: "", rawText: raw, isFlagged: false, flagReason: null,
          sourcePageLabel: sourcePageLabel || ""
        });
        continue;
      }

      let qtyText = "1";
      let foundQty = false;
      const qtyM = withoutLeading.match(TRAILING_QTY);
      let working = withoutLeading;
      if (qtyM) {
        qtyText = qtyM[1];
        working = withoutLeading.slice(0, qtyM.index).trim().replace(/[-–—:]+$/, "").trim();
        foundQty = true;
      }
      working = working.replace(/^[-–•]\s*/, "").trim();

      const strictM = working.match(STRICT_SIZE_INLINE);
      if (strictM) {
        const sizeStr = strictM[0].trim();
        const descPart = (working.slice(0, strictM.index) + " " + working.slice(strictM.index + strictM[0].length))
          .replace(/\s*[-–—]+\s*/g, " ")
          .replace(/\s+/g, " ")
          .trim();
        const normDesc = normalizeSpelling(descPart);
        const finalDesc = normDesc ? (lastItemDesc = normDesc) : lastItemDesc;
        const parsed = parseAndCalculate(sizeStr, parseFloat(qtyText) || 1);
        lines.push({
          id: uid(), included: true, isHeading: false, isSubSize: false,
          description: finalDesc, sizeText: sizeStr, qtyText, unit: parsed.unit,
          rateText: "", rawText: raw,
          isFlagged: !parsed.isValid || !foundQty || !finalDesc,
          flagReason: !parsed.isValid ? parsed.errorReason
            : !finalDesc ? "Missing item description — please fill"
            : !foundQty ? "Qty not detected — defaulted to 1, please verify"
            : null,
          sourcePageLabel: sourcePageLabel || ""
        });
        continue;
      }

      const looseM = working.match(LOOSE_SIZE_INLINE);
      if (looseM) {
        const sizeStr = looseM[0].trim();
        const descPart = (working.slice(0, looseM.index) + " " + working.slice(looseM.index + looseM[0].length))
          .replace(/\s*[-–—]+\s*/g, " ")
          .replace(/\s+/g, " ")
          .trim();
        const normDesc = normalizeSpelling(descPart);
        const finalDesc = normDesc ? (lastItemDesc = normDesc) : lastItemDesc;
        const parsed = parseAndCalculate(sizeStr, parseFloat(qtyText) || 1);
        const sug = !parsed.isValid ? suggestQuotedInches(sizeStr) : null;
        lines.push({
          id: uid(), included: true, isHeading: false, isSubSize: false,
          description: finalDesc, sizeText: sizeStr, qtyText, unit: parsed.unit,
          rateText: "", rawText: raw,
          isFlagged: !parsed.isValid || !foundQty || !finalDesc,
          flagReason: sug ? `Check size — tap fix to use ${sug}`
            : !parsed.isValid ? parsed.errorReason
            : !finalDesc ? "Missing item description — please fill"
            : !foundQty ? "Qty not detected — defaulted to 1, please verify"
            : null,
          sourcePageLabel: sourcePageLabel || ""
        });
        continue;
      }

      const normDesc = normalizeSpelling(working);
      if (foundQty && normDesc && /[a-zA-Z]/.test(normDesc)) {
        lastItemDesc = normDesc;
        lines.push({
          id: uid(), included: true, isHeading: false, isSubSize: false,
          description: normDesc, sizeText: "", qtyText, unit: "NOS",
          rateText: "", rawText: raw, isFlagged: false, flagReason: null,
          sourcePageLabel: sourcePageLabel || ""
        });
      } else if (foundQty && !normDesc && lastItemDesc) {
        lines.push({
          id: uid(), included: true, isHeading: false, isSubSize: false,
          description: lastItemDesc, sizeText: "", qtyText, unit: "NOS",
          rateText: "", rawText: raw, isFlagged: false, flagReason: null,
          sourcePageLabel: sourcePageLabel || ""
        });
      } else {
        const finalDesc = normDesc || lastItemDesc;
        lines.push({
          id: uid(), included: true, isHeading: false, isSubSize: false,
          description: finalDesc, sizeText: "", qtyText, unit: "NOS",
          rateText: "", rawText: raw, isFlagged: true,
          flagReason: !finalDesc
            ? "Missing item description and size — please fill"
            : "Could not confidently read size or quantity — please verify",
          sourcePageLabel: sourcePageLabel || ""
        });
      }
    }

    return { lines, noiseLines, lastItemDesc };
  }

  function todayDdMmYyyy() {
    const d = new Date();
    const dd = String(d.getDate()).padStart(2, "0");
    const mm = String(d.getMonth() + 1).padStart(2, "0");
    return `${dd}-${mm}-${d.getFullYear()}`;
  }

  global.NKCore = {
    COMMON_HEADINGS,
    uid,
    roundHalfEven2,
    formatPdfDecimal,
    formatMoney,
    formatPlainNum,
    normalizeQuotes,
    normalizeSpelling,
    classifyItem,
    unitLabel,
    parseAndCalculate,
    convertSizeToFeetInches,
    computeBill,
    buildRateGroups,
    validateBill,
    suggestQuotedInches,
    parseOcrLinesDetailed,
    todayDdMmYyyy
  };
})(window);
