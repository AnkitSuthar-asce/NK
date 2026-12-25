/* NK Wood Work — Browser Storage, OCR (Tesseract + Optional Gemini Key), PDF & Excel IO */
(function (global) {
  "use strict";

  const STORAGE_BILLS_KEY = "nk_woodwork_bills_v1";
  const STORAGE_GEMINI_KEY = "nk_woodwork_gemini_api_key";

  function loadAllBills() {
    try {
      const raw = localStorage.getItem(STORAGE_BILLS_KEY);
      if (!raw) return [];
      const arr = JSON.parse(raw);
      return Array.isArray(arr) ? arr : [];
    } catch (_) {
      return [];
    }
  }

  function saveAllBills(bills) {
    try {
      localStorage.setItem(STORAGE_BILLS_KEY, JSON.stringify(bills));
    } catch (_) {}
  }

  function upsertBill(bill) {
    const bills = loadAllBills();
    const copy = Object.assign({}, bill, { updatedAt: Date.now() });
    const idx = bills.findIndex(b => b.id === copy.id);
    if (idx >= 0) bills[idx] = copy;
    else bills.unshift(copy);
    bills.sort((a, b) => (b.updatedAt || 0) - (a.updatedAt || 0));
    saveAllBills(bills);
    return copy;
  }

  function deleteBillById(billId) {
    const bills = loadAllBills().filter(b => b.id !== billId);
    saveAllBills(bills);
  }

  function getSavedGeminiKey() {
    try { return (localStorage.getItem(STORAGE_GEMINI_KEY) || "").trim(); } catch (_) { return ""; }
  }

  function setSavedGeminiKey(key) {
    try {
      const trimmed = String(key || "").trim();
      if (trimmed) localStorage.setItem(STORAGE_GEMINI_KEY, trimmed);
      else localStorage.removeItem(STORAGE_GEMINI_KEY);
    } catch (_) {}
  }

  /* ---- Image Enhancement on HTML5 Canvas ---- */
  function fileToImage(file) {
    return new Promise((resolve, reject) => {
      const url = URL.createObjectURL(file);
      const img = new Image();
      img.onload = () => { URL.revokeObjectURL(url); resolve(img); };
      img.onerror = () => { URL.revokeObjectURL(url); reject(new Error("Could not load image")); };
      img.src = url;
    });
  }

  function canvasToDataUrl(canvas, type, quality) {
    return canvas.toDataURL(type || "image/jpeg", quality || 0.85);
  }

  async function preparePhotoForOcr(file, maxDim) {
    const img = await fileToImage(file);
    const limit = maxDim || 1600;
    const scale = Math.min(1, limit / Math.max(img.width, img.height));
    const w = Math.max(1, Math.round(img.width * scale));
    const h = Math.max(1, Math.round(img.height * scale));

    // Original resized
    const origCanvas = document.createElement("canvas");
    origCanvas.width = w; origCanvas.height = h;
    const octx = origCanvas.getContext("2d");
    octx.drawImage(img, 0, 0, w, h);
    const originalUrl = canvasToDataUrl(origCanvas, "image/jpeg", 0.86);

    // Enhanced grayscale contrast-cleaned copy for OCR
    const cleanCanvas = document.createElement("canvas");
    cleanCanvas.width = w; cleanCanvas.height = h;
    const cctx = cleanCanvas.getContext("2d");
    cctx.drawImage(img, 0, 0, w, h);
    const imageData = cctx.getImageData(0, 0, w, h);
    const data = imageData.data;

    let sum = 0;
    const count = w * h;
    const gray = new Uint8Array(count);
    for (let i = 0, p = 0; i < data.length; i += 4, p++) {
      const g = Math.round(0.299 * data[i] + 0.587 * data[i + 1] + 0.114 * data[i + 2]);
      gray[p] = g;
      sum += g;
    }
    const mean = sum / Math.max(1, count);
    const darkCutoff = Math.max(70, mean * 0.72);
    const whiteCutoff = Math.min(235, mean * 0.94);

    for (let i = 0, p = 0; i < data.length; i += 4, p++) {
      let v = gray[p];
      if (v >= whiteCutoff) v = 255;
      else if (v <= darkCutoff) v = 20;
      else v = Math.round(((v - darkCutoff) / Math.max(1, whiteCutoff - darkCutoff)) * 255);
      data[i] = v; data[i + 1] = v; data[i + 2] = v; data[i + 3] = 255;
    }
    cctx.putImageData(imageData, 0, 0);
    const cleanedUrl = canvasToDataUrl(cleanCanvas, "image/jpeg", 0.9);
    return { originalUrl, cleanedUrl };
  }

  /* ---- Free Browser OCR via Tesseract.js (Zero Keys / Zero Tokens) ---- */
  async function runTesseractOcr(photoFiles, onProgress) {
    if (!global.Tesseract) throw new Error("OCR library did not load. Check your internet connection and refresh.");
    const previews = [];
    const allLines = [];
    const allNoise = [];
    let lastDesc = "";

    for (let i = 0; i < photoFiles.length; i++) {
      onProgress && onProgress(`Cleaning & reading photo ${i + 1} of ${photoFiles.length}…`);
      const prep = await preparePhotoForOcr(photoFiles[i], 1600);
      previews.push({ label: `P${i + 1}`, originalUrl: prep.originalUrl, cleanedUrl: prep.cleanedUrl });

      const workerRes = await global.Tesseract.recognize(prep.cleanedUrl, "eng", {
        logger: m => {
          if (m.status === "recognizing text" && typeof m.progress === "number") {
            onProgress && onProgress(`Scanning page ${i + 1}/${photoFiles.length} (${Math.round(m.progress * 100)}%)…`);
          }
        }
      });
      const text = (workerRes && workerRes.data && workerRes.data.text) || "";
      const parsed = global.NKCore.parseOcrLinesDetailed(text, `Page ${i + 1}`, lastDesc);
      lastDesc = parsed.lastItemDesc;
      allLines.push(...parsed.lines);
      allNoise.push(...parsed.noiseLines);
    }

    return {
      lines: allLines,
      noiseLines: allNoise,
      previews,
      engineLabel: "Free Offline OCR (Tesseract)",
      clientHint: "",
      dateHint: "",
      locationHint: "",
      errorMessage: null
    };
  }

  /* ---- Optional User-Supplied Gemini API Key Vision OCR ---- */
  async function runGeminiVisionOcr(photoFiles, apiKey, onProgress) {
    const key = String(apiKey || "").trim();
    if (!key) throw new Error("Please enter your Gemini API key first, or use Free Offline OCR.");
    const previews = [];
    const allLines = [];
    const failedPages = [];
    let lastDesc = "";
    let clientHint = "", dateHint = "", locationHint = "";

    const prompt = [
      "You are reading handwritten woodwork carpenter measurement notebook pages for NK Wood Work.",
      "Return ONLY valid JSON with this shape:",
      '{"clientName":"","date":"","location":"","rows":[{"isHeading":false,"description":"","sizeText":"","qtyText":"1","rawText":"","isFlagged":false,"flagReason":""}]}',
      "Rules:",
      "1. All sizes are in inches unless feet mark ' is clearly written (e.g. 60\" x 90\", 16'1\" x 43\").",
      "2. Room names (Outdoor, Kitchen, Daughter Bedroom, Master Bedroom, Living room, Pooja Room, Rework, Ground Floor) -> isHeading: true.",
      "3. NEVER leave description empty on any item row! If a line only has a size and qty under a previous item (like '- 63\" x 111\" - 1'), repeat the parent item's full description.",
      "4. Keep every item row separate with exact qty.",
      "5. Fix common spelling slips (kichen->Kitchen, soport->support, domy->dummy, dor->door, mengate->Main gate, crocry->Crockery, tendom->Tandem, trolly->Trolley)."
    ].join("\n");

    for (let i = 0; i < photoFiles.length; i++) {
      onProgress && onProgress(`Reading handwriting page ${i + 1} of ${photoFiles.length} with AI Vision…`);
      const prep = await preparePhotoForOcr(photoFiles[i], 1280);
      previews.push({ label: `P${i + 1}`, originalUrl: prep.originalUrl, cleanedUrl: prep.cleanedUrl });
      const base64 = prep.originalUrl.split(",")[1];

      try {
        const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${encodeURIComponent(key)}`;
        const resp = await fetch(endpoint, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            contents: [{
              parts: [
                { text: prompt },
                { inline_data: { mime_type: "image/jpeg", data: base64 } }
              ]
            }],
            generationConfig: { responseMimeType: "application/json", temperature: 0.1 }
          })
        });
        if (!resp.ok) {
          const errText = await resp.text();
          throw new Error(`HTTP ${resp.status}: ${errText.slice(0, 180)}`);
        }
        const payload = await resp.json();
        const rawJson = (((payload.candidates || [])[0] || {}).content || {}).parts?.[0]?.text || "{}";
        const cleanedJson = rawJson.replace(/^```json\s*/i, "").replace(/```\s*$/, "").trim();
        const data = JSON.parse(cleanedJson);

        if (!clientHint && data.clientName) clientHint = String(data.clientName).trim();
        if (!dateHint && data.date) dateHint = String(data.date).trim();
        if (!locationHint && data.location) locationHint = String(data.location).trim();

        const rows = Array.isArray(data.rows) ? data.rows : [];
        for (const r of rows) {
          const isHeading = Boolean(r.isHeading);
          const rawDesc = global.NKCore.normalizeSpelling(String(r.description || "").trim());
          let finalDesc = "";
          if (isHeading) {
            lastDesc = "";
            finalDesc = rawDesc || "Room";
          } else if (rawDesc) {
            lastDesc = rawDesc;
            finalDesc = rawDesc;
          } else {
            finalDesc = lastDesc;
          }
          const sizeText = isHeading ? "" : String(r.sizeText || "").trim();
          const qtyNum = parseFloat(r.qtyText);
          const qtyText = Number.isFinite(qtyNum) && qtyNum > 0 ? String(qtyNum) : "1";
          const parsed = isHeading ? { isValid: true, unit: null } : global.NKCore.parseAndCalculate(sizeText, parseFloat(qtyText));
          const missingDesc = !isHeading && !finalDesc;

          allLines.push({
            id: global.NKCore.uid(),
            included: true,
            isHeading,
            isSubSize: false,
            description: finalDesc,
            sizeText,
            qtyText,
            unit: isHeading ? null : parsed.unit,
            rateText: "",
            rawText: String(r.rawText || ""),
            isFlagged: Boolean(r.isFlagged) || !parsed.isValid || missingDesc,
            flagReason: r.flagReason
              ? String(r.flagReason)
              : (!parsed.isValid ? parsed.errorReason : (missingDesc ? "Missing item description — please fill" : null)),
            sourcePageLabel: `Page ${i + 1}`
          });
        }
      } catch (err) {
        failedPages.push(`Page ${i + 1}: ${err.message || err}`);
      }
    }

    return {
      lines: allLines,
      noiseLines: [],
      previews,
      engineLabel: "AI Vision (Gemini 2.5 Flash)",
      clientHint,
      dateHint,
      locationHint,
      errorMessage: failedPages.length > 0 ? `Some pages failed: ${failedPages.join("; ")}` : null
    };
  }

  /* ---- PDF Import (text extraction + scanned fallback to Tesseract) ---- */
  async function importPdfFile(file, onProgress) {
    if (!global.pdfjsLib) throw new Error("PDF library did not load. Check your connection and refresh.");
    global.pdfjsLib.GlobalWorkerOptions.workerSrc =
      "https://cdn.jsdelivr.net/npm/pdfjs-dist@3.11.174/build/pdf.worker.min.js";

    const buf = await file.arrayBuffer();
    const pdf = await global.pdfjsLib.getDocument({ data: buf }).promise;
    const allLines = [];
    const allNoise = [];
    const previews = [];
    let lastDesc = "";
    let extractedAnyText = false;

    for (let p = 1; p <= pdf.numPages; p++) {
      onProgress && onProgress(`Reading PDF page ${p} of ${pdf.numPages}…`);
      const page = await pdf.getPage(p);
      const textContent = await page.getTextContent();

      // Group text items by Y coordinate to reconstruct rows
      const rowBuckets = new Map();
      for (const item of textContent.items) {
        const y = Math.round(item.transform[5] / 4) * 4;
        if (!rowBuckets.has(y)) rowBuckets.set(y, []);
        rowBuckets.get(y).push({ x: item.transform[4], str: item.str });
      }
      const sortedRows = Array.from(rowBuckets.entries())
        .sort((a, b) => b[0] - a[0])
        .map(([, items]) => items.sort((a, b) => a.x - b.x).map(i => i.str).join(" ").replace(/\s+/g, " ").trim())
        .filter(Boolean);

      if (sortedRows.length > 2) {
        extractedAnyText = true;
        const parsed = global.NKCore.parseOcrLinesDetailed(sortedRows.join("\n"), `PDF P${p}`, lastDesc);
        lastDesc = parsed.lastItemDesc;
        allLines.push(...parsed.lines);
        allNoise.push(...parsed.noiseLines);
      } else {
        // Scanned page — render to canvas and run Tesseract
        const viewport = page.getViewport({ scale: 2.0 });
        const canvas = document.createElement("canvas");
        canvas.width = viewport.width;
        canvas.height = viewport.height;
        await page.render({ canvasContext: canvas.getContext("2d"), viewport }).promise;
        const url = canvas.toDataURL("image/jpeg", 0.9);
        previews.push({ label: `P${p}`, originalUrl: url, cleanedUrl: url });
        if (global.Tesseract) {
          onProgress && onProgress(`OCR scanning PDF page ${p} of ${pdf.numPages}…`);
          const res = await global.Tesseract.recognize(url, "eng");
          const txt = (res && res.data && res.data.text) || "";
          const parsed = global.NKCore.parseOcrLinesDetailed(txt, `PDF P${p}`, lastDesc);
          lastDesc = parsed.lastItemDesc;
          allLines.push(...parsed.lines);
          allNoise.push(...parsed.noiseLines);
        }
      }
    }

    return {
      lines: allLines,
      noiseLines: allNoise,
      previews,
      engineLabel: extractedAnyText ? "Imported PDF Text" : "Scanned PDF OCR (Tesseract)",
      errorMessage: null
    };
  }

  /* ---- Excel Import (.xlsx / .xls / .csv via SheetJS) ---- */
  async function importExcelFile(file) {
    if (!global.XLSX) throw new Error("Excel library did not load. Check your connection and refresh.");
    const buf = await file.arrayBuffer();
    const wb = global.XLSX.read(buf, { type: "array" });
    const ws = wb.Sheets[wb.SheetNames[0]];
    const rows = global.XLSX.utils.sheet_to_json(ws, { header: 1, defval: "" });

    let clientName = "", date = global.NKCore.todayDdMmYyyy(), location = "";
    const billRows = [];
    let headerFound = false;
    let colDesc = 1, colSize = 2, colQty = 3, colRate = 5;
    let lastDesc = "";

    for (const r of rows) {
      const cells = r.map(c => String(c || "").trim());
      const joined = cells.join(" ").trim();
      if (!joined) continue;

      if (/^client\s*name\s*:/i.test(joined)) { clientName = joined.replace(/^client\s*name\s*:/i, "").trim(); continue; }
      if (/^date\s*:/i.test(joined)) { date = joined.replace(/^date\s*:/i, "").trim(); continue; }
      if (/^location\s*:/i.test(joined)) { location = joined.replace(/^location\s*:/i, "").trim(); continue; }

      if (!headerFound && cells.some(c => /description/i.test(c))) {
        headerFound = true;
        cells.forEach((c, idx) => {
          if (/description/i.test(c)) colDesc = idx;
          else if (/size/i.test(c)) colSize = idx;
          else if (/qty/i.test(c)) colQty = idx;
          else if (/rate/i.test(c)) colRate = idx;
        });
        continue;
      }

      if (/^total\b/i.test(cells[0]) || cells.some(c => /^total$/i.test(c))) continue;
      if (/^nk\s*wood\s*work$/i.test(joined)) continue;

      const nonEmpty = cells.filter(Boolean);
      const desc = cells[colDesc] || "";
      const size = cells[colSize] || "";
      const qtyRaw = cells[colQty] || "";
      const rateRaw = cells[colRate] || "";

      // Detect merged room heading row (only 1 non-empty cell and no size)
      if (nonEmpty.length === 1 && !/\d+\s*[xX×*]/.test(nonEmpty[0])) {
        lastDesc = "";
        billRows.push({
          id: global.NKCore.uid(), isHeading: true, isSubSize: false,
          description: nonEmpty[0], sizeText: "", qty: 1, unitOverride: null, rate: null, isRateOverridden: false
        });
        continue;
      }

      const finalDesc = desc || lastDesc;
      if (desc) lastDesc = desc;
      const qtyNum = parseFloat(qtyRaw);
      const rateNum = parseFloat(rateRaw);

      billRows.push({
        id: global.NKCore.uid(),
        isHeading: false,
        isSubSize: false,
        description: finalDesc,
        sizeText: size,
        qty: Number.isFinite(qtyNum) && qtyNum > 0 ? qtyNum : 1,
        unitOverride: null,
        rate: Number.isFinite(rateNum) && rateNum > 0 ? rateNum : null,
        isRateOverridden: false
      });
    }

    return {
      id: global.NKCore.uid(),
      clientName,
      date,
      location,
      rows: billRows,
      createdAt: Date.now(),
      updatedAt: Date.now()
    };
  }

  /* ---- Export PDF (exact NK Wood Work reference layout) ---- */
  function exportBillPdf(computed) {
    if (!global.jspdf || !global.jspdf.jsPDF) throw new Error("PDF library did not load. Check your connection and refresh.");
    const { jsPDF } = global.jspdf;
    const doc = new jsPDF({ orientation: "portrait", unit: "pt", format: "a4" });
    const bill = computed.bill;
    const core = global.NKCore;

    // Title
    doc.setFont("helvetica", "bold");
    doc.setFontSize(22);
    doc.setTextColor(0, 0, 0);
    doc.text("NK WOOD WORK", doc.internal.pageSize.getWidth() / 2, 48, { align: "center" });

    // Meta lines
    doc.setFontSize(10.5);
    const metaStart = 76;
    const writeMeta = (label, val, y) => {
      doc.setFont("helvetica", "bold");
      doc.text(label, 38, y);
      const lw = doc.getTextWidth(label + " ");
      doc.setFont("helvetica", "normal");
      doc.text(val || "", 38 + lw, y);
    };
    writeMeta("Client Name:", bill.clientName || "-", metaStart);
    writeMeta("Date:", bill.date || "-", metaStart + 15);
    writeMeta("Location:", bill.location || "-", metaStart + 30);

    const body = [];
    for (const cr of computed.rows) {
      if (cr.row.isHeading) {
        body.push([{
          content: cr.row.description || "Section",
          colSpan: 7,
          styles: { halign: "center", fontStyle: "bold", fillColor: [246, 243, 239], textColor: [0, 0, 0] }
        }]);
      } else {
        const sizeDisplay = cr.row.sizeText && cr.row.sizeText.trim()
          ? (cr.normalizedFeetInches || cr.row.sizeText)
          : "1";
        body.push([
          cr.displaySNo !== null ? String(cr.displaySNo) : "",
          cr.effectiveDescription || "",
          sizeDisplay,
          core.formatPdfDecimal(Number(cr.row.qty || 1)),
          `${core.formatPdfDecimal(cr.areaRounded)} ${core.unitLabel(cr.unit)}`,
          cr.effectiveRate !== null ? cr.effectiveRate.toFixed(2) : "",
          cr.amount > 0 ? cr.amount.toFixed(2) : "0.00"
        ]);
      }
    }

    // Total row
    body.push([
      { content: "", colSpan: 5, styles: { lineWidth: 0.6 } },
      { content: "TOTAL", styles: { fontStyle: "bold", halign: "center", textColor: [0, 0, 0] } },
      { content: computed.totalAmount.toFixed(2), styles: { fontStyle: "bold", halign: "center", textColor: [0, 0, 0] } }
    ]);

    doc.autoTable({
      startY: metaStart + 44,
      margin: { left: 38, right: 38 },
      head: [["S.No", "Description", "Size", "Qty", "Sft/Rft", "Rate", "Amount"]],
      body,
      theme: "grid",
      styles: {
        font: "helvetica",
        fontSize: 9,
        cellPadding: 4.5,
        textColor: [20, 20, 20],
        lineColor: [55, 55, 55],
        lineWidth: 0.5,
        halign: "center",
        valign: "middle"
      },
      headStyles: {
        fillColor: [46, 43, 41],
        textColor: [255, 255, 255],
        fontStyle: "bold",
        halign: "center"
      },
      columnStyles: {
        0: { cellWidth: 36 },
        1: { cellWidth: 162, halign: "left" },
        2: { cellWidth: 80 },
        3: { cellWidth: 42 },
        4: { cellWidth: 68 },
        5: { cellWidth: 56 },
        6: { cellWidth: 75 }
      }
    });

    const safeName = (bill.clientName || "NK_WoodWork_Bill").replace(/[^a-zA-Z0-9_-]+/g, "_").slice(0, 40);
    doc.save(`${safeName}.pdf`);
  }

  /* ---- Export Excel (.xlsx with live formula) ---- */
  function exportBillExcel(computed) {
    if (!global.XLSX) throw new Error("Excel library did not load. Check your connection and refresh.");
    const core = global.NKCore;
    const bill = computed.bill;
    const aoa = [
      ["NK WOOD WORK"],
      [`Client Name: ${bill.clientName || ""}`],
      [`Date: ${bill.date || ""}`],
      [`Location: ${bill.location || ""}`],
      [],
      ["S.No", "Description", "Size (in / ft'in\")", "Qty", "Sft/Rft", "Unit", "Rate", "Amount"]
    ];

    const merges = [
      { s: { r: 0, c: 0 }, e: { r: 0, c: 7 } },
      { s: { r: 1, c: 0 }, e: { r: 1, c: 7 } },
      { s: { r: 2, c: 0 }, e: { r: 2, c: 7 } },
      { s: { r: 3, c: 0 }, e: { r: 3, c: 7 } }
    ];

    const firstDataRow = aoa.length + 1;
    computed.rows.forEach(cr => {
      if (cr.row.isHeading) {
        const rIdx = aoa.length;
        aoa.push([cr.row.description || "Section", "", "", "", "", "", "", ""]);
        merges.push({ s: { r: rIdx, c: 0 }, e: { r: rIdx, c: 7 } });
      } else {
        const excelRow = aoa.length + 1;
        aoa.push([
          cr.displaySNo !== null ? cr.displaySNo : "",
          cr.effectiveDescription || "",
          cr.row.sizeText || "",
          Number(cr.row.qty || 1),
          core.roundHalfEven2(cr.areaRounded),
          core.unitLabel(cr.unit),
          cr.effectiveRate !== null ? Number(cr.effectiveRate) : "",
          { t: "n", f: `IF(G${excelRow}="",0,ROUND(E${excelRow}*G${excelRow},2))`, v: core.roundHalfEven2(cr.amount) }
        ]);
      }
    });
    const lastDataRow = aoa.length;
    aoa.push([
      "", "", "", "", "", "", "TOTAL",
      { t: "n", f: `SUM(H${firstDataRow}:H${Math.max(firstDataRow, lastDataRow)})`, v: core.roundHalfEven2(computed.totalAmount) }
    ]);

    const ws = global.XLSX.utils.aoa_to_sheet(aoa);
    ws["!merges"] = merges;
    ws["!cols"] = [
      { wch: 7 }, { wch: 30 }, { wch: 16 }, { wch: 8 },
      { wch: 11 }, { wch: 8 }, { wch: 11 }, { wch: 14 }
    ];
    const wb = global.XLSX.utils.book_new();
    global.XLSX.utils.book_append_sheet(wb, ws, "NK Wood Work Bill");
    const safeName = (bill.clientName || "NK_WoodWork_Bill").replace(/[^a-zA-Z0-9_-]+/g, "_").slice(0, 40);
    global.XLSX.writeFile(wb, `${safeName}.xlsx`);
  }

  global.NKIO = {
    loadAllBills,
    upsertBill,
    deleteBillById,
    getSavedGeminiKey,
    setSavedGeminiKey,
    runTesseractOcr,
    runGeminiVisionOcr,
    importPdfFile,
    importExcelFile,
    exportBillPdf,
    exportBillExcel
  };
})(window);
