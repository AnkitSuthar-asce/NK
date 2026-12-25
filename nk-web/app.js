/* NK Wood Work — Zero-Build Single-Page Web App Controller */
(function () {
  "use strict";

  const Core = window.NKCore;
  const IO = window.NKIO;

  const state = {
    screen: "home", // home | bills | editor | ocr | preview
    bills: [],
    activeBill: null,
    highlightRowId: null,
    ocr: null, // { isLoading, progressLabel, engineLabel, files, previews, lines, noiseLines, errorMessage, showFlaggedOnly, showPhotos, showNoise, useGemini, clientHint, dateHint, locationHint }
    toastTimer: null
  };

  function esc(str) {
    return String(str == null ? "" : str)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  function showToast(msg) {
    const el = document.getElementById("toast");
    el.textContent = msg;
    el.classList.remove("hidden");
    clearTimeout(state.toastTimer);
    state.toastTimer = setTimeout(() => el.classList.add("hidden"), 3000);
  }

  function closeModal() {
    const root = document.getElementById("modal-root");
    root.classList.add("hidden");
    root.innerHTML = "";
  }

  function openModal(html, wide) {
    const root = document.getElementById("modal-root");
    root.innerHTML = `<div class="modal-card ${wide ? "wide" : ""}">${html}</div>`;
    root.classList.remove("hidden");
    root.onclick = e => { if (e.target === root) closeModal(); };
  }

  function createEmptyBill(withStarter) {
    const rows = withStarter ? [
      { id: Core.uid(), isHeading: true, isSubSize: false, description: "Ground Floor", sizeText: "", qty: 1, unitOverride: null, rate: null, isRateOverridden: false },
      { id: Core.uid(), isHeading: false, isSubSize: false, description: "", sizeText: "", qty: 1, unitOverride: null, rate: null, isRateOverridden: false }
    ] : [];
    return {
      id: Core.uid(),
      clientName: "",
      date: Core.todayDdMmYyyy(),
      location: "",
      rows,
      createdAt: Date.now(),
      updatedAt: Date.now()
    };
  }

  function persistActiveBill() {
    if (!state.activeBill) return;
    state.activeBill = IO.upsertBill(state.activeBill);
    state.bills = IO.loadAllBills();
  }

  /* ---- Keyboard Arrow / Enter navigation inside Excel tables ---- */
  function handleGridKeydown(e) {
    if (!["Enter", "ArrowDown", "ArrowUp"].includes(e.key)) return;
    const input = e.target;
    const col = input.getAttribute("data-col");
    if (!col) return;
    const table = input.closest("table");
    if (!table) return;
    const inputs = Array.from(table.querySelectorAll(`input[data-col="${col}"]`));
    const idx = inputs.indexOf(input);
    if (idx < 0) return;
    const nextIdx = e.key === "ArrowUp" ? idx - 1 : idx + 1;
    if (nextIdx >= 0 && nextIdx < inputs.length) {
      e.preventDefault();
      inputs[nextIdx].focus();
      inputs[nextIdx].select && inputs[nextIdx].select();
    }
  }

  /* ---- Render Switcher ---- */
  function render() {
    const app = document.getElementById("app");
    if (state.screen === "home") renderHome(app);
    else if (state.screen === "bills") renderOpenBills(app);
    else if (state.screen === "editor") renderEditor(app);
    else if (state.screen === "ocr") renderOcrReview(app);
    else if (state.screen === "preview") renderPreview(app);
  }

  /* ---- HOME ---- */
  function renderHome(app) {
    const count = state.bills.length;
    const hasKey = Boolean(IO.getSavedGeminiKey());
    app.innerHTML = `
      <div class="home-shell">
        <div class="home-container">
          <div class="brand-row">
            <div class="brand-left">
              <div class="logo-badge">NK</div>
              <div>
                <h1 class="brand-title">NK Wood Work</h1>
                <p class="brand-subtitle">Bill Maker • Web Edition</p>
              </div>
            </div>
            <button class="btn-outline" id="btn-ai-settings">
              ✨ ${hasKey ? "AI Key Saved" : "AI OCR Key"}
            </button>
          </div>

          <p class="home-lead">
            Make woodwork bills directly from any browser link — zero app install, zero token errors. All sizes are in inches (e.g. 96 x 12).
          </p>

          <div class="hero-grid">
            <button class="hero-card primary" id="btn-new-bill">
              <div class="hero-card-top">
                <div class="hero-icon">＋</div>
                <span>→</span>
              </div>
              <div>
                <h2>Create new bill</h2>
                <p>Start blank or scan notes, PDF, or Excel</p>
              </div>
            </button>

            <button class="hero-card" id="btn-open-bills">
              <div class="hero-card-top">
                <div class="hero-icon">📁</div>
                <span class="pill">${count} saved</span>
              </div>
              <div>
                <h2>Open bills</h2>
                <p>Browse, edit, and export saved bills</p>
              </div>
            </button>
          </div>

          <div>
            <p class="section-label">Import PDF, Excel, or Photos</p>
            <div class="import-grid">
              <button class="quick-tile" id="btn-camera">📷 Take Photo</button>
              <button class="quick-tile" id="btn-photos">🖼️ Upload Photos</button>
              <button class="quick-tile" id="btn-pdf">📄 Import PDF</button>
              <button class="quick-tile" id="btn-excel">📊 Import Excel</button>
            </div>
          </div>

          <div class="trust-bar">
            <span class="trust-dot"></span>
            <span>Works directly on GitHub Pages for anyone • Free offline Tesseract OCR built in • Auto-saved in your browser.</span>
          </div>
        </div>
      </div>
    `;

    document.getElementById("btn-ai-settings").onclick = openAiKeyModal;
    document.getElementById("btn-new-bill").onclick = () => {
      state.activeBill = createEmptyBill(true);
      persistActiveBill();
      state.screen = "editor";
      render();
    };
    document.getElementById("btn-open-bills").onclick = () => {
      state.bills = IO.loadAllBills();
      state.screen = "bills";
      render();
    };
    document.getElementById("btn-camera").onclick = () => {
      state.activeBill = createEmptyBill(false);
      document.getElementById("file-camera").click();
    };
    document.getElementById("btn-photos").onclick = () => {
      state.activeBill = createEmptyBill(false);
      document.getElementById("file-photos").click();
    };
    document.getElementById("btn-pdf").onclick = () => {
      state.activeBill = createEmptyBill(false);
      document.getElementById("file-pdf").click();
    };
    document.getElementById("btn-excel").onclick = () => {
      document.getElementById("file-excel").click();
    };
  }

  /* ---- OPEN BILLS ---- */
  function renderOpenBills(app) {
    const cards = state.bills.map(b => {
      const comp = Core.computeBill(b);
      const title = b.clientName || "Untitled Bill";
      return `
        <div class="bill-card" data-open-id="${esc(b.id)}">
          <div class="bill-card-info">
            <h3>${esc(title)}</h3>
            <p>${esc(b.location || "No location")} • ${esc(b.date || "")} • ${comp.itemCount} item(s)</p>
          </div>
          <div class="bill-card-right">
            <strong style="font-family:var(--mono);font-size:15px;">₹${Core.formatMoney(comp.totalAmount)}</strong>
            <button class="btn-icon danger" data-del-id="${esc(b.id)}" title="Delete bill">🗑</button>
          </div>
        </div>
      `;
    }).join("");

    app.innerHTML = `
      <div class="screen">
        <div class="topbar">
          <div class="topbar-left">
            <button class="btn-icon" id="btn-back" title="Back">←</button>
            <div class="topbar-title-wrap">
              <h1 class="topbar-title">Open Bills</h1>
              <div class="topbar-sub">${state.bills.length} saved in this browser</div>
            </div>
          </div>
          <div class="topbar-actions">
            <button class="btn" id="btn-new">＋ New Bill</button>
          </div>
        </div>
        <div class="list-page">
          <div class="list-wrap">
            ${cards || `<div class="empty-state"><h3>No saved bills yet</h3><p>Create a new bill or import a PDF, Excel sheet, or photo.</p></div>`}
          </div>
        </div>
      </div>
    `;

    document.getElementById("btn-back").onclick = () => { state.screen = "home"; render(); };
    document.getElementById("btn-new").onclick = () => {
      state.activeBill = createEmptyBill(true);
      persistActiveBill();
      state.screen = "editor";
      render();
    };
    app.querySelectorAll("[data-open-id]").forEach(el => {
      el.onclick = e => {
        if (e.target.closest("[data-del-id]")) return;
        const found = state.bills.find(b => b.id === el.getAttribute("data-open-id"));
        if (found) {
          state.activeBill = JSON.parse(JSON.stringify(found));
          state.screen = "editor";
          render();
        }
      };
    });
    app.querySelectorAll("[data-del-id]").forEach(btn => {
      btn.onclick = e => {
        e.stopPropagation();
        const id = btn.getAttribute("data-del-id");
        const bill = state.bills.find(b => b.id === id);
        if (!bill) return;
        if (confirm(`Delete "${bill.clientName || "Untitled Bill"}"? This cannot be undone.`)) {
          IO.deleteBillById(id);
          state.bills = IO.loadAllBills();
          render();
          showToast("Bill deleted.");
        }
      };
    });
  }

  /* ---- BILL EDITOR (Excel-like Sheet) ---- */
  function renderEditor(app) {
    if (!state.activeBill) state.activeBill = createEmptyBill(true);
    const comp = Core.computeBill(state.activeBill);

    const rowsHtml = comp.rows.map((cr, idx) => {
      const r = cr.row;
      const hi = state.highlightRowId === r.id ? " highlight-row" : "";
      if (r.isHeading) {
        return `
          <tr class="heading-row${hi}" data-row-id="${esc(r.id)}">
            <td colspan="7">
              <input class="cell-input heading-input" data-col="description" data-field="description" data-id="${esc(r.id)}" value="${esc(r.description)}" placeholder="Room / Section heading" />
            </td>
            <td>
              <div class="row-actions-menu">
                <button class="mini-btn" data-move="${esc(r.id)}" data-dir="-1" title="Move up" ${idx === 0 ? "disabled" : ""}>↑</button>
                <button class="mini-btn" data-move="${esc(r.id)}" data-dir="1" title="Move down" ${idx === comp.rows.length - 1 ? "disabled" : ""}>↓</button>
                <button class="mini-btn danger" data-remove="${esc(r.id)}" title="Delete">✕</button>
              </div>
            </td>
          </tr>
        `;
      }

      const missingDesc = !String(r.description || "").trim();
      const rowCls = (cr.isSizeInvalid ? "error-row" : (r.isFlagged || missingDesc ? "flagged-row" : (idx % 2 === 1 ? "alt-row" : ""))) + hi;
      return `
        <tr class="${rowCls}" data-row-id="${esc(r.id)}">
          <td class="cell-static">${cr.displaySNo !== null ? cr.displaySNo : "–"}</td>
          <td>
            <input class="cell-input${missingDesc ? " warn-cell" : ""}" data-col="description" data-field="description" data-id="${esc(r.id)}" value="${esc(r.description)}" placeholder="Enter item name" />
          </td>
          <td>
            <input class="cell-input mono center${cr.isSizeInvalid ? " err-cell" : ""}" data-col="sizeText" data-field="sizeText" data-id="${esc(r.id)}" value="${esc(r.sizeText)}" placeholder='96 x 12' />
          </td>
          <td>
            <input class="cell-input mono center" data-col="qty" data-field="qty" data-id="${esc(r.id)}" inputmode="decimal" value="${esc(r.qty)}" />
          </td>
          <td class="cell-static${cr.isSizeInvalid ? " err" : ""}" data-area-for="${esc(r.id)}">
            ${cr.isSizeInvalid ? "ERR" : `${Core.formatPdfDecimal(cr.areaRounded)} ${Core.unitLabel(cr.unit)}`}
          </td>
          <td>
            <input class="cell-input mono center" data-col="rate" data-field="rate" data-id="${esc(r.id)}" inputmode="decimal" value="${r.rate === null || r.rate === undefined ? "" : esc(r.rate)}" placeholder="Rate" />
          </td>
          <td class="cell-static right" data-amount-for="${esc(r.id)}">
            ${Core.formatMoney(cr.amount)}
          </td>
          <td>
            <div class="row-actions-menu">
              <button class="mini-btn" data-add-after="${esc(r.id)}" title="Add same item with extra size">＋</button>
              <button class="mini-btn" data-move="${esc(r.id)}" data-dir="-1" title="Move up" ${idx === 0 ? "disabled" : ""}>↑</button>
              <button class="mini-btn" data-move="${esc(r.id)}" data-dir="1" title="Move down" ${idx === comp.rows.length - 1 ? "disabled" : ""}>↓</button>
              <button class="mini-btn danger" data-remove="${esc(r.id)}" title="Delete">✕</button>
            </div>
          </td>
        </tr>
      `;
    }).join("");

    app.innerHTML = `
      <div class="screen">
        <div class="topbar">
          <div class="topbar-left">
            <button class="btn-icon" id="btn-back" title="Back">←</button>
            <div class="topbar-title-wrap">
              <h1 class="topbar-title">${esc(state.activeBill.clientName || "New Bill")}</h1>
              <div class="topbar-sub">Auto-saved locally • Sizes in inches</div>
            </div>
          </div>
          <div class="topbar-actions">
            <button class="btn-outline" id="btn-preview">Preview</button>
            <button class="btn accent" id="btn-export">Export</button>
          </div>
        </div>

        <div class="meta-bar">
          <div class="field meta-client">
            <label for="meta-client">Client Name</label>
            <input id="meta-client" value="${esc(state.activeBill.clientName)}" placeholder="Enter client name" />
          </div>
          <div class="field">
            <label for="meta-date">Date</label>
            <input id="meta-date" value="${esc(state.activeBill.date)}" placeholder="DD-MM-YYYY" />
          </div>
          <div class="field">
            <label for="meta-loc">Location</label>
            <input id="meta-loc" value="${esc(state.activeBill.location)}" placeholder="City / Site" />
          </div>
        </div>

        <div class="toolbar">
          <button class="chip" id="tb-add-item">＋ Item</button>
          <button class="chip" id="tb-add-room">🏠 Room</button>
          <button class="chip" id="tb-rates">₹ Set Rates</button>
          <button class="chip" id="tb-convert">ft'in"</button>
          <button class="chip" id="tb-import">📥 Import</button>
          <button class="chip ${comp.flaggedCount > 0 ? "warn" : ""}" id="tb-check">
            ✓ Check${comp.flaggedCount > 0 ? ` (${comp.flaggedCount})` : ""}
          </button>
        </div>

        <div class="sheet-scroll" id="editor-scroll">
          <table class="excel-table">
            <colgroup>
              <col style="width:46px" />
              <col style="width:200px" />
              <col style="width:116px" />
              <col style="width:58px" />
              <col style="width:94px" />
              <col style="width:82px" />
              <col style="width:100px" />
              <col style="width:106px" />
            </colgroup>
            <thead>
              <tr>
                <th>S.No</th>
                <th class="left">Description</th>
                <th>Size (in)</th>
                <th>Qty</th>
                <th>Sft/Rft</th>
                <th>Rate</th>
                <th>Amount</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              ${rowsHtml}
              <tr class="total-row">
                <td colspan="6" style="text-align:right;">TOTAL</td>
                <td style="text-align:right;font-family:var(--mono);" id="total-cell">${Core.formatMoney(comp.totalAmount)}</td>
                <td></td>
              </tr>
            </tbody>
          </table>
        </div>

        <div class="bottom-bar">
          <div class="summary-stats" id="summary-stats">
            <span class="pill">${comp.itemCount} items</span>
            <span class="pill">${Core.formatPdfDecimal(comp.totalSft)} Sft</span>
            ${comp.totalRft > 0 ? `<span class="pill">${Core.formatPdfDecimal(comp.totalRft)} Rft</span>` : ""}
            ${comp.totalNos > 0 ? `<span class="pill">${Core.formatPdfDecimal(comp.totalNos)} Nos</span>` : ""}
          </div>
          <div class="summary-total" id="summary-total">₹${Core.formatMoney(comp.totalAmount)}</div>
        </div>
      </div>
    `;

    // Wire top & toolbar actions
    document.getElementById("btn-back").onclick = () => { persistActiveBill(); state.screen = "home"; render(); };
    document.getElementById("btn-preview").onclick = () => { persistActiveBill(); state.screen = "preview"; render(); };
    document.getElementById("btn-export").onclick = openExportModal;
    document.getElementById("tb-add-item").onclick = () => {
      const last = [...state.activeBill.rows].reverse().find(r => !r.isHeading && r.description.trim());
      state.activeBill.rows.push({
        id: Core.uid(), isHeading: false, isSubSize: false,
        description: last ? last.description : "", sizeText: "", qty: 1,
        unitOverride: null, rate: null, isRateOverridden: false
      });
      persistActiveBill(); render();
    };
    document.getElementById("tb-add-room").onclick = openAddRoomModal;
    document.getElementById("tb-rates").onclick = openRatesModal;
    document.getElementById("tb-convert").onclick = () => {
      let c = 0;
      state.activeBill.rows.forEach(r => {
        if (!r.isHeading) {
          const conv = Core.convertSizeToFeetInches(r.sizeText);
          if (conv !== r.sizeText) { r.sizeText = conv; c++; }
        }
      });
      persistActiveBill(); render();
      showToast(c > 0 ? `Converted ${c} size(s) to ft'in" format.` : "All sizes already formatted.");
    };
    document.getElementById("tb-import").onclick = openImportModal;
    document.getElementById("tb-check").onclick = openCheckModal;

    // Meta inputs
    const bindMeta = (id, field) => {
      document.getElementById(id).oninput = e => {
        state.activeBill[field] = e.target.value;
        persistActiveBill();
        if (field === "clientName") {
          const t = app.querySelector(".topbar-title");
          if (t) t.textContent = e.target.value || "New Bill";
        }
      };
    };
    bindMeta("meta-client", "clientName");
    bindMeta("meta-date", "date");
    bindMeta("meta-loc", "location");

    // Live cell edits (update totals without losing focus!)
    app.querySelectorAll("input[data-field]").forEach(input => {
      input.addEventListener("keydown", handleGridKeydown);
      input.oninput = e => {
        const id = input.getAttribute("data-id");
        const field = input.getAttribute("data-field");
        const row = state.activeBill.rows.find(r => r.id === id);
        if (!row) return;
        const val = e.target.value;
        if (field === "description") {
          row.description = val;
          row.isFlagged = false;
          input.classList.toggle("warn-cell", !row.isHeading && !val.trim());
        } else if (field === "sizeText") {
          row.sizeText = val;
          row.unitOverride = null;
          row.isFlagged = false;
        } else if (field === "qty") {
          row.qty = val === "" ? 1 : (parseFloat(val) || 0);
        } else if (field === "rate") {
          const num = parseFloat(val);
          row.rate = val.trim() === "" || !Number.isFinite(num) ? null : num;
          row.isRateOverridden = true;
        }
        persistActiveBill();
        refreshEditorComputedCells(app);
      };
    });

    app.querySelectorAll("[data-add-after]").forEach(btn => {
      btn.onclick = () => {
        const id = btn.getAttribute("data-add-after");
        const idx = state.activeBill.rows.findIndex(r => r.id === id);
        if (idx < 0) return;
        const src = state.activeBill.rows[idx];
        state.activeBill.rows.splice(idx + 1, 0, {
          id: Core.uid(), isHeading: false, isSubSize: false,
          description: src.description || "", sizeText: "", qty: 1,
          unitOverride: src.unitOverride, rate: src.rate, isRateOverridden: src.isRateOverridden
        });
        persistActiveBill(); render();
      };
    });
    app.querySelectorAll("[data-move]").forEach(btn => {
      btn.onclick = () => {
        const id = btn.getAttribute("data-move");
        const dir = parseInt(btn.getAttribute("data-dir"), 10);
        const list = state.activeBill.rows;
        const idx = list.findIndex(r => r.id === id);
        const tgt = idx + dir;
        if (idx < 0 || tgt < 0 || tgt >= list.length) return;
        const [item] = list.splice(idx, 1);
        list.splice(tgt, 0, item);
        persistActiveBill(); render();
      };
    });
    app.querySelectorAll("[data-remove]").forEach(btn => {
      btn.onclick = () => {
        const id = btn.getAttribute("data-remove");
        state.activeBill.rows = state.activeBill.rows.filter(r => r.id !== id);
        persistActiveBill(); render();
      };
    });

    if (state.highlightRowId) {
      const target = app.querySelector(`[data-row-id="${CSS.escape(state.highlightRowId)}"]`);
      target && target.scrollIntoView({ behavior: "smooth", block: "center" });
      setTimeout(() => { state.highlightRowId = null; }, 2200);
    }
  }

  function refreshEditorComputedCells(app) {
    const comp = Core.computeBill(state.activeBill);
    comp.rows.forEach(cr => {
      const aCell = app.querySelector(`[data-area-for="${CSS.escape(cr.row.id)}"]`);
      if (aCell) {
        aCell.textContent = cr.isSizeInvalid ? "ERR" : `${Core.formatPdfDecimal(cr.areaRounded)} ${Core.unitLabel(cr.unit)}`;
        aCell.classList.toggle("err", cr.isSizeInvalid);
      }
      const mCell = app.querySelector(`[data-amount-for="${CSS.escape(cr.row.id)}"]`);
      if (mCell) mCell.textContent = Core.formatMoney(cr.amount);
    });
    const totCell = document.getElementById("total-cell");
    if (totCell) totCell.textContent = Core.formatMoney(comp.totalAmount);
    const sumTot = document.getElementById("summary-total");
    if (sumTot) sumTot.textContent = `₹${Core.formatMoney(comp.totalAmount)}`;
    const stats = document.getElementById("summary-stats");
    if (stats) {
      stats.innerHTML = `
        <span class="pill">${comp.itemCount} items</span>
        <span class="pill">${Core.formatPdfDecimal(comp.totalSft)} Sft</span>
        ${comp.totalRft > 0 ? `<span class="pill">${Core.formatPdfDecimal(comp.totalRft)} Rft</span>` : ""}
        ${comp.totalNos > 0 ? `<span class="pill">${Core.formatPdfDecimal(comp.totalNos)} Nos</span>` : ""}
      `;
    }
  }

  /* ---- OCR / IMPORT REVIEW (Scrollable Excel Grid) ---- */
  function renderOcrReview(app) {
    const ocr = state.ocr;
    if (!ocr) { state.screen = "home"; render(); return; }

    if (ocr.isLoading) {
      app.innerHTML = `
        <div class="screen">
          <div class="topbar">
            <div class="topbar-left">
              <button class="btn-icon" id="btn-back">←</button>
              <div class="topbar-title-wrap">
                <h1 class="topbar-title">Reading Notes</h1>
                <div class="topbar-sub">${esc(ocr.engineLabel || "")}</div>
              </div>
            </div>
          </div>
          <div class="loading-center">
            <div class="spinner"></div>
            <strong>${esc(ocr.progressLabel || "Scanning…")}</strong>
            <span style="font-size:13px;color:var(--on-surface-variant);">
              Extracting room headings, descriptions, and sizes in inches…
            </span>
          </div>
        </div>
      `;
      document.getElementById("btn-back").onclick = () => { state.ocr = null; state.screen = "home"; render(); };
      return;
    }

    const flaggedCount = ocr.lines.filter(l => l.isFlagged).length;
    const selectedCount = ocr.lines.filter(l => l.included).length;
    const missingDescCount = ocr.lines.filter(l => l.included && !l.isHeading && !String(l.description || "").trim()).length;
    const displayed = ocr.showFlaggedOnly ? ocr.lines.filter(l => l.isFlagged) : ocr.lines;

    // Sequential S.No across included items
    const sNoMap = new Map();
    let sNo = 0;
    ocr.lines.forEach(l => {
      if (!l.isHeading && l.included) { sNo++; sNoMap.set(l.id, sNo); }
    });

    const thumbsHtml = (ocr.previews || []).map((p, idx) => `
      <button class="photo-thumb" data-zoom-idx="${idx}" title="Zoom ${esc(p.label)}">
        <img src="${esc(p.cleanedUrl || p.originalUrl)}" alt="${esc(p.label)}" />
        <span>${esc(p.label)}</span>
      </button>
    `).join("");

    const noiseHtml = ocr.showNoise && ocr.noiseLines.length ? `
      <div style="background:var(--surface-variant);padding:8px 12px;border-bottom:1px solid var(--grid-line);max-height:130px;overflow:auto;">
        <div style="font-size:11px;font-weight:600;color:var(--on-surface-variant);margin-bottom:4px;">Auto-filtered noise (click Restore to add):</div>
        ${ocr.noiseLines.map((n, i) => `
          <div style="display:flex;justify-content:space-between;align-items:center;font-size:12px;padding:2px 0;">
            <span>${esc(n)}</span>
            <button class="chip" data-restore-noise="${i}">Restore</button>
          </div>
        `).join("")}
      </div>
    ` : "";

    const rowsHtml = displayed.map((line, idx) => {
      if (line.isHeading) {
        return `
          <tr class="heading-row${!line.included ? " excluded-row" : ""}">
            <td class="cell-center"><input type="checkbox" data-ocr-check="${esc(line.id)}" ${line.included ? "checked" : ""} /></td>
            <td colspan="5">
              <div style="display:flex;align-items:center;">
                <input class="cell-input heading-input" data-col="description" data-ocr-field="description" data-ocr-id="${esc(line.id)}" value="${esc(line.description)}" placeholder="Room Heading" />
                <button class="chip" style="margin-right:6px;" data-ocr-inspect="${esc(line.id)}">Room</button>
              </div>
            </td>
            <td class="cell-center">
              <button class="mini-btn danger" data-ocr-del="${esc(line.id)}" title="Delete">✕</button>
            </td>
          </tr>
        `;
      }

      const q = parseFloat(line.qtyText) || 1;
      const parsed = Core.parseAndCalculate(line.sizeText, q, line.unit);
      const missingDesc = !String(line.description || "").trim();
      const hasIssue = line.isFlagged || !parsed.isValid || missingDesc;
      const cls = !line.included ? "excluded-row"
        : (line.isFlagged || missingDesc ? "flagged-row"
        : (!parsed.isValid ? "error-row"
        : (idx % 2 === 1 ? "alt-row" : "")));
      const num = sNoMap.get(line.id);

      return `
        <tr class="${cls}">
          <td class="cell-center"><input type="checkbox" data-ocr-check="${esc(line.id)}" ${line.included ? "checked" : ""} /></td>
          <td class="cell-static" style="cursor:pointer;" data-ocr-inspect="${esc(line.id)}" title="Tap for row details">
            ${hasIssue ? `⚠ ` : ""}${num !== undefined ? num : "–"}
          </td>
          <td>
            <input class="cell-input${missingDesc ? " warn-cell" : ""}" data-col="description" data-ocr-field="description" data-ocr-id="${esc(line.id)}" value="${esc(line.description)}" placeholder="Enter name" />
          </td>
          <td>
            <input class="cell-input mono center${!parsed.isValid ? " err-cell" : ""}" data-col="sizeText" data-ocr-field="sizeText" data-ocr-id="${esc(line.id)}" value="${esc(line.sizeText)}" placeholder='60"x90"' />
          </td>
          <td>
            <input class="cell-input mono center" data-col="qtyText" data-ocr-field="qtyText" data-ocr-id="${esc(line.id)}" inputmode="decimal" value="${esc(line.qtyText)}" />
          </td>
          <td class="cell-static${!parsed.isValid ? " err" : ""}" data-ocr-area="${esc(line.id)}">
            ${!parsed.isValid ? "ERR" : `${Core.formatPdfDecimal(parsed.totalAreaRounded)} ${Core.unitLabel(parsed.unit)}`}
          </td>
          <td class="cell-center">
            <button class="mini-btn danger" data-ocr-del="${esc(line.id)}" title="Delete">✕</button>
          </td>
        </tr>
      `;
    }).join("");

    app.innerHTML = `
      <div class="screen">
        <div class="topbar">
          <div class="topbar-left">
            <button class="btn-icon" id="btn-back">←</button>
            <div class="topbar-title-wrap">
              <h1 class="topbar-title">Review Extracted Sheet</h1>
              <div class="topbar-sub">${esc(ocr.engineLabel)}</div>
            </div>
          </div>
          <div class="topbar-actions">
            ${(ocr.previews || []).length ? `<button class="btn-outline" id="btn-toggle-photos">${ocr.showPhotos ? "Hide" : "Show"} Photos</button>` : ""}
          </div>
        </div>

        ${ocr.errorMessage ? `
          <div class="hint-bar" style="background:var(--error-bg);color:var(--on-error);border-color:rgba(179,38,30,0.25);">
            <span>⚠ ${esc(ocr.errorMessage)}</span>
          </div>
        ` : ""}

        ${(ocr.previews || []).length && ocr.showPhotos ? `<div class="photo-strip">${thumbsHtml}</div>` : ""}

        <div class="toolbar">
          <button class="chip ${!ocr.showFlaggedOnly ? "active" : ""}" id="flt-all">All (${ocr.lines.length})</button>
          <button class="chip ${ocr.showFlaggedOnly ? "active" : ""}" id="flt-flag">⚠ Flagged (${flaggedCount})</button>
          ${ocr.files && ocr.files.length ? `
            <button class="chip ${!ocr.useGemini ? "active" : ""}" id="eng-tess">Free OCR</button>
            <button class="chip ${ocr.useGemini ? "active" : ""}" id="eng-gem">✨ AI Vision</button>
          ` : ""}
          ${ocr.noiseLines.length ? `<button class="chip ${ocr.showNoise ? "active" : ""}" id="flt-noise">Noise (${ocr.noiseLines.length})</button>` : ""}
          <button class="chip" id="ocr-add-row">＋ Row</button>
          <button class="chip" id="ocr-add-room">🏠 Room</button>
        </div>

        ${(missingDescCount > 0 || flaggedCount > 0) ? `
          <div class="hint-bar">
            <span>
              ${missingDescCount > 0
                ? `${missingDescCount} row(s) missing description. Tap any cell to edit, or tap ⚠ S.No for details.`
                : "Tap any cell to edit like Excel. Tap ⚠ on highlighted rows to check or apply quick fixes."}
            </span>
          </div>
        ` : ""}

        ${noiseHtml}

        <div class="sheet-scroll">
          ${displayed.length ? `
            <table class="excel-table ocr-table">
              <colgroup>
                <col style="width:44px" />
                <col style="width:52px" />
                <col style="width:200px" />
                <col style="width:116px" />
                <col style="width:58px" />
                <col style="width:90px" />
                <col style="width:48px" />
              </colgroup>
              <thead>
                <tr>
                  <th>✓</th>
                  <th>S.No</th>
                  <th class="left">Description</th>
                  <th>Size (in)</th>
                  <th>Qty</th>
                  <th>Sft/Rft</th>
                  <th>Del</th>
                </tr>
              </thead>
              <tbody>${rowsHtml}</tbody>
            </table>
          ` : `<div class="empty-state"><h3>No lines to show</h3><p>${ocr.showFlaggedOnly ? "All flagged lines cleared!" : "Try switching OCR engine or add a row manually."}</p></div>`}
        </div>

        <div class="bottom-bar">
          <button class="btn-outline" id="btn-replace" ${selectedCount === 0 ? "disabled" : ""}>Replace Sheet</button>
          <button class="btn accent" id="btn-append" ${selectedCount === 0 ? "disabled" : ""}>Add ${selectedCount} Line(s)</button>
        </div>
      </div>
    `;

    document.getElementById("btn-back").onclick = () => { state.ocr = null; state.screen = "home"; render(); };
    const tp = document.getElementById("btn-toggle-photos");
    if (tp) tp.onclick = () => { ocr.showPhotos = !ocr.showPhotos; render(); };

    document.getElementById("flt-all").onclick = () => { ocr.showFlaggedOnly = false; render(); };
    document.getElementById("flt-flag").onclick = () => { ocr.showFlaggedOnly = true; render(); };
    const fn = document.getElementById("flt-noise");
    if (fn) fn.onclick = () => { ocr.showNoise = !ocr.showNoise; render(); };

    const engTess = document.getElementById("eng-tess");
    if (engTess) engTess.onclick = () => runPhotoScan(ocr.files, false);
    const engGem = document.getElementById("eng-gem");
    if (engGem) engGem.onclick = () => {
      if (!IO.getSavedGeminiKey()) { openAiKeyModal(() => runPhotoScan(ocr.files, true)); return; }
      runPhotoScan(ocr.files, true);
    };

    document.getElementById("ocr-add-row").onclick = () => {
      const last = [...ocr.lines].reverse().find(l => !l.isHeading && String(l.description || "").trim());
      ocr.lines.push({
        id: Core.uid(), included: true, isHeading: false, isSubSize: false,
        description: last ? last.description : "", sizeText: "", qtyText: "1",
        unit: null, rateText: "", rawText: "", isFlagged: false, flagReason: null, sourcePageLabel: "Manual"
      });
      render();
    };
    document.getElementById("ocr-add-room").onclick = () => {
      ocr.lines.push({
        id: Core.uid(), included: true, isHeading: true, isSubSize: false,
        description: "New Room", sizeText: "", qtyText: "1",
        unit: null, rateText: "", rawText: "", isFlagged: false, flagReason: null, sourcePageLabel: "Manual"
      });
      render();
    };

    app.querySelectorAll("[data-restore-noise]").forEach(btn => {
      btn.onclick = () => {
        const idx = parseInt(btn.getAttribute("data-restore-noise"), 10);
        const text = ocr.noiseLines.splice(idx, 1)[0];
        if (text) {
          ocr.lines.push({
            id: Core.uid(), included: true, isHeading: false, isSubSize: false,
            description: text, sizeText: "", qtyText: "1", unit: "NOS",
            rateText: "", rawText: text, isFlagged: true,
            flagReason: "Restored from noise — please edit", sourcePageLabel: "Restored"
          });
          render();
        }
      };
    });

    app.querySelectorAll("[data-zoom-idx]").forEach(btn => {
      btn.onclick = () => {
        const p = ocr.previews[parseInt(btn.getAttribute("data-zoom-idx"), 10)];
        if (p) openPhotoZoomModal(p);
      };
    });

    app.querySelectorAll("[data-ocr-check]").forEach(cb => {
      cb.onchange = () => {
        const line = ocr.lines.find(l => l.id === cb.getAttribute("data-ocr-check"));
        if (line) { line.included = cb.checked; render(); }
      };
    });

    app.querySelectorAll("input[data-ocr-field]").forEach(input => {
      input.addEventListener("keydown", handleGridKeydown);
      input.oninput = e => {
        const line = ocr.lines.find(l => l.id === input.getAttribute("data-ocr-id"));
        if (!line) return;
        const field = input.getAttribute("data-ocr-field");
        line[field] = e.target.value;
        if (field === "description") {
          input.classList.toggle("warn-cell", !line.isHeading && !e.target.value.trim());
          if (e.target.value.trim() && /description/i.test(line.flagReason || "")) {
            line.isFlagged = false; line.flagReason = null;
          }
        } else if (field === "sizeText") {
          line.unit = null; line.isFlagged = false; line.flagReason = null;
        } else if (field === "qtyText") {
          line.isFlagged = false; line.flagReason = null;
        }
        const aCell = app.querySelector(`[data-ocr-area="${CSS.escape(line.id)}"]`);
        if (aCell) {
          const parsed = Core.parseAndCalculate(line.sizeText, parseFloat(line.qtyText) || 1, line.unit);
          aCell.textContent = !parsed.isValid ? "ERR" : `${Core.formatPdfDecimal(parsed.totalAreaRounded)} ${Core.unitLabel(parsed.unit)}`;
          aCell.classList.toggle("err", !parsed.isValid);
        }
      };
    });

    app.querySelectorAll("[data-ocr-del]").forEach(btn => {
      btn.onclick = () => {
        const id = btn.getAttribute("data-ocr-del");
        ocr.lines = ocr.lines.filter(l => l.id !== id);
        render();
      };
    });

    app.querySelectorAll("[data-ocr-inspect]").forEach(el => {
      el.onclick = () => {
        const line = ocr.lines.find(l => l.id === el.getAttribute("data-ocr-inspect"));
        if (line) openOcrInspectModal(line);
      };
    });

    const commit = replace => {
      if (!state.activeBill) state.activeBill = createEmptyBill(false);
      let lastDesc = "";
      const newRows = ocr.lines.filter(l => l.included).map(c => {
        const rawDesc = String(c.description || "").trim();
        let finalDesc = "";
        if (c.isHeading) { lastDesc = ""; finalDesc = rawDesc || "Room"; }
        else if (rawDesc) { lastDesc = rawDesc; finalDesc = rawDesc; }
        else finalDesc = lastDesc;

        return {
          id: Core.uid(),
          isHeading: c.isHeading,
          isSubSize: false,
          description: finalDesc,
          sizeText: c.isHeading ? "" : String(c.sizeText || "").trim(),
          qty: parseFloat(c.qtyText) || 1,
          unitOverride: c.isHeading ? null : c.unit,
          rate: null,
          isRateOverridden: false,
          isFlagged: c.isFlagged,
          flagReason: c.flagReason
        };
      });

      if (!state.activeBill.clientName && ocr.clientHint) state.activeBill.clientName = ocr.clientHint;
      if (!state.activeBill.date && ocr.dateHint) state.activeBill.date = ocr.dateHint;
      if (!state.activeBill.location && ocr.locationHint) state.activeBill.location = ocr.locationHint;

      if (replace) state.activeBill.rows = newRows;
      else state.activeBill.rows = [...state.activeBill.rows, ...newRows];

      persistActiveBill();
      state.ocr = null;
      state.screen = "editor";
      render();
      showToast(`Added ${newRows.length} line(s) to bill.`);
    };

    document.getElementById("btn-replace").onclick = () => commit(true);
    document.getElementById("btn-append").onclick = () => commit(false);
  }

  /* ---- PDF PREVIEW ---- */
  function renderPreview(app) {
    const comp = Core.computeBill(state.activeBill);
    const b = comp.bill;

    const rowsHtml = comp.rows.map(cr => {
      if (cr.row.isHeading) {
        return `<tr class="sec-row"><td colspan="7">${esc(cr.row.description || "Section")}</td></tr>`;
      }
      const sizeShow = cr.row.sizeText && cr.row.sizeText.trim()
        ? (cr.normalizedFeetInches || cr.row.sizeText)
        : "1";
      return `
        <tr>
          <td>${cr.displaySNo !== null ? cr.displaySNo : ""}</td>
          <td class="left">${esc(cr.effectiveDescription)}</td>
          <td>${esc(sizeShow)}</td>
          <td>${Core.formatPdfDecimal(Number(cr.row.qty || 1))}</td>
          <td>${Core.formatPdfDecimal(cr.areaRounded)} ${Core.unitLabel(cr.unit)}</td>
          <td>${cr.effectiveRate !== null ? cr.effectiveRate.toFixed(2) : ""}</td>
          <td>${cr.amount > 0 ? cr.amount.toFixed(2) : "0.00"}</td>
        </tr>
      `;
    }).join("");

    app.innerHTML = `
      <div class="screen">
        <div class="topbar">
          <div class="topbar-left">
            <button class="btn-icon" id="btn-back">←</button>
            <div class="topbar-title-wrap">
              <h1 class="topbar-title">Bill Preview</h1>
              <div class="topbar-sub">Matches NK Wood Work PDF layout</div>
            </div>
          </div>
          <div class="topbar-actions">
            <button class="btn-outline" id="btn-print">Print</button>
            <button class="btn-outline" id="btn-xlsx">Excel</button>
            <button class="btn accent" id="btn-pdf">Save PDF</button>
          </div>
        </div>
        <div class="preview-scroll">
          <div class="paper">
            <h1>NK WOOD WORK</h1>
            <div class="paper-meta">
              <div><strong>Client Name:</strong> ${esc(b.clientName || "-")}</div>
              <div><strong>Date:</strong> ${esc(b.date || "-")}</div>
              <div><strong>Location:</strong> ${esc(b.location || "-")}</div>
            </div>
            <table class="paper-table">
              <thead>
                <tr>
                  <th style="width:44px">S.No</th>
                  <th>Description</th>
                  <th style="width:105px">Size</th>
                  <th style="width:52px">Qty</th>
                  <th style="width:86px">Sft/Rft</th>
                  <th style="width:72px">Rate</th>
                  <th style="width:94px">Amount</th>
                </tr>
              </thead>
              <tbody>
                ${rowsHtml}
                <tr class="tot-row">
                  <td colspan="5"></td>
                  <td>TOTAL</td>
                  <td>${comp.totalAmount.toFixed(2)}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>
    `;

    document.getElementById("btn-back").onclick = () => { state.screen = "editor"; render(); };
    document.getElementById("btn-print").onclick = () => window.print();
    document.getElementById("btn-pdf").onclick = () => {
      try { IO.exportBillPdf(comp); showToast("PDF downloaded."); } catch (e) { showToast(e.message); }
    };
    document.getElementById("btn-xlsx").onclick = () => {
      try { IO.exportBillExcel(comp); showToast("Excel (.xlsx) downloaded."); } catch (e) { showToast(e.message); }
    };
  }

  /* ---- MODALS ---- */
  function openAiKeyModal(afterSave) {
    const existing = IO.getSavedGeminiKey();
    openModal(`
      <div class="modal-header">
        <h3>Optional AI Vision Key</h3>
        <button class="btn-icon" id="m-close">✕</button>
      </div>
      <div class="modal-body">
        <p style="margin:0;font-size:13.5px;color:var(--on-surface-variant);line-height:1.45;">
          Google does not let websites read a user's personal Gemini API key automatically from Google Sign-In. Each user just grabs their own free key once — it stays strictly in <strong>this browser</strong> and is never uploaded to GitHub.
        </p>
        <div style="background:var(--surface-variant);border-radius:10px;padding:12px;font-size:13px;line-height:1.55;">
          <strong>Quick 1-time setup:</strong><br/>
          1. Tap the button below and sign in with your Google account.<br/>
          2. Tap <strong>Create API key</strong> and copy it.<br/>
          3. Paste it below — done! (Or skip and use Free Offline OCR.)
        </div>
        <a href="https://aistudio.google.com/apikey" target="_blank" rel="noopener noreferrer" class="btn" style="text-decoration:none;width:100%;">
          🔑 Get Free Gemini Key (Google Sign-In)
        </a>
        <div class="field">
          <label for="m-gemini-key">Paste Your Gemini API Key</label>
          <input id="m-gemini-key" type="password" value="${esc(existing)}" placeholder="AIza..." />
        </div>
      </div>
      <div class="modal-footer">
        ${existing ? `<button class="btn-danger" id="m-clear">Remove Key</button>` : ""}
        <button class="btn-outline" id="m-cancel">Cancel</button>
        <button class="btn accent" id="m-save">Save in Browser</button>
      </div>
    `);
    document.getElementById("m-close").onclick = closeModal;
    document.getElementById("m-cancel").onclick = closeModal;
    const clr = document.getElementById("m-clear");
    if (clr) clr.onclick = () => { IO.setSavedGeminiKey(""); closeModal(); render(); showToast("AI key removed."); };
    document.getElementById("m-save").onclick = () => {
      const val = document.getElementById("m-gemini-key").value;
      IO.setSavedGeminiKey(val);
      closeModal();
      render();
      showToast(val.trim() ? "AI key saved in this browser." : "AI key cleared.");
      if (val.trim() && typeof afterSave === "function") afterSave();
    };
  }

  function openAddRoomModal() {
    openModal(`
      <div class="modal-header">
        <h3>Add Room / Section</h3>
        <button class="btn-icon" id="m-close">✕</button>
      </div>
      <div class="modal-body">
        <div class="field">
          <label for="m-room-name">Room Name</label>
          <input id="m-room-name" placeholder="e.g. Master Bedroom" />
        </div>
        <div style="display:flex;flex-wrap:wrap;gap:6px;">
          ${Core.COMMON_HEADINGS.map(h => `<button class="chip" data-pick-room="${esc(h)}">${esc(h)}</button>`).join("")}
        </div>
      </div>
      <div class="modal-footer">
        <button class="btn-outline" id="m-cancel">Cancel</button>
        <button class="btn accent" id="m-add">Add Room</button>
      </div>
    `);
    document.getElementById("m-close").onclick = closeModal;
    document.getElementById("m-cancel").onclick = closeModal;
    document.querySelectorAll("[data-pick-room]").forEach(btn => {
      btn.onclick = () => { document.getElementById("m-room-name").value = btn.getAttribute("data-pick-room"); };
    });
    document.getElementById("m-add").onclick = () => {
      const title = document.getElementById("m-room-name").value.trim() || "New Room";
      state.activeBill.rows.push({
        id: Core.uid(), isHeading: true, isSubSize: false,
        description: title, sizeText: "", qty: 1, unitOverride: null, rate: null, isRateOverridden: false
      });
      persistActiveBill(); closeModal(); render();
    };
  }

  function openRatesModal() {
    const comp = Core.computeBill(state.activeBill);
    const groups = Core.buildRateGroups(comp);
    if (!groups.length) { showToast("Add at least one item row first."); return; }

    openModal(`
      <div class="modal-header">
        <h3>Rates by Item Type</h3>
        <button class="btn-icon" id="m-close">✕</button>
      </div>
      <div class="modal-body">
        <p style="margin:0;font-size:13px;color:var(--on-surface-variant);">
          Set one rate per item type and unit to apply across matching rows.
        </p>
        ${groups.map((g, i) => `
          <div class="rate-row">
            <div>
              <strong>${esc(g.itemType)}</strong>
              <div style="font-size:11px;color:var(--on-surface-variant);">${g.lineCount} row(s)</div>
            </div>
            <span class="pill">${Core.unitLabel(g.unit)}</span>
            <input type="number" step="0.01" class="cell-input mono center" style="border:1px solid var(--outline-variant);border-radius:8px;background:var(--bg);" data-rate-key="${esc(g.key)}" value="${g.currentRate !== null ? esc(g.currentRate) : ""}" placeholder="Rate" id="rk-${i}" />
          </div>
        `).join("")}
        <label style="display:flex;align-items:center;gap:8px;font-size:13px;margin-top:6px;">
          <input type="checkbox" id="m-keep-ov" checked />
          Keep manually edited row rates
        </label>
      </div>
      <div class="modal-footer">
        <button class="btn-outline" id="m-cancel">Cancel</button>
        <button class="btn accent" id="m-apply">Apply Rates</button>
      </div>
    `);
    document.getElementById("m-close").onclick = closeModal;
    document.getElementById("m-cancel").onclick = closeModal;
    document.getElementById("m-apply").onclick = () => {
      const keepOv = document.getElementById("m-keep-ov").checked;
      const edits = new Map();
      document.querySelectorAll("[data-rate-key]").forEach(inp => {
        const val = inp.value.trim();
        if (val !== "" && Number.isFinite(parseFloat(val))) edits.set(inp.getAttribute("data-rate-key"), parseFloat(val));
      });
      const idToKey = new Map();
      comp.rows.filter(cr => !cr.row.isHeading).forEach(cr => idToKey.set(cr.row.id, `${cr.itemType.toLowerCase()}|${cr.unit}`));
      state.activeBill.rows.forEach(r => {
        if (r.isHeading) return;
        const k = idToKey.get(r.id);
        if (!edits.has(k)) return;
        if (keepOv && r.isRateOverridden) return;
        r.rate = edits.get(k);
        r.isRateOverridden = false;
      });
      persistActiveBill(); closeModal(); render();
      showToast("Rates applied across matching item types.");
    };
  }

  function openCheckModal() {
    const comp = Core.computeBill(state.activeBill);
    const issues = Core.validateBill(comp);
    openModal(`
      <div class="modal-header">
        <h3>Check Before Saving</h3>
        <button class="btn-icon" id="m-close">✕</button>
      </div>
      <div class="modal-body">
        ${issues.length === 0
          ? `<div class="pill ok" style="padding:10px 14px;font-size:13px;">✓ All checks passed. Ready to export!</div>`
          : issues.map(it => `
            <div class="issue-item ${it.severity}">
              <span>${esc(it.message)}</span>
              ${it.rowId ? `<button class="chip" data-jump-row="${esc(it.rowId)}">Fix</button>` : ""}
            </div>
          `).join("")}
      </div>
      <div class="modal-footer">
        <button class="btn accent" id="m-ok">Done</button>
      </div>
    `);
    document.getElementById("m-close").onclick = closeModal;
    document.getElementById("m-ok").onclick = closeModal;
    document.querySelectorAll("[data-jump-row]").forEach(btn => {
      btn.onclick = () => {
        state.highlightRowId = btn.getAttribute("data-jump-row");
        closeModal();
        render();
      };
    });
  }

  function openImportModal() {
    openModal(`
      <div class="modal-header">
        <h3>Import Measurements</h3>
        <button class="btn-icon" id="m-close">✕</button>
      </div>
      <div class="modal-body">
        <button class="quick-tile" id="imp-cam">📷 Take Photo</button>
        <button class="quick-tile" id="imp-ph">🖼️ Upload Notebook Photos</button>
        <button class="quick-tile" id="imp-pdf">📄 Import PDF</button>
        <button class="quick-tile" id="imp-xls">📊 Import Excel (.xlsx / .csv)</button>
      </div>
    `);
    document.getElementById("m-close").onclick = closeModal;
    document.getElementById("imp-cam").onclick = () => { closeModal(); document.getElementById("file-camera").click(); };
    document.getElementById("imp-ph").onclick = () => { closeModal(); document.getElementById("file-photos").click(); };
    document.getElementById("imp-pdf").onclick = () => { closeModal(); document.getElementById("file-pdf").click(); };
    document.getElementById("imp-xls").onclick = () => { closeModal(); document.getElementById("file-excel").click(); };
  }

  function openExportModal() {
    const comp = Core.computeBill(state.activeBill);
    openModal(`
      <div class="modal-header">
        <h3>Export Bill</h3>
        <button class="btn-icon" id="m-close">✕</button>
      </div>
      <div class="modal-body">
        <button class="quick-tile" id="exp-prev">👁 Preview PDF Layout</button>
        <button class="quick-tile" id="exp-pdf">📄 Download PDF (.pdf)</button>
        <button class="quick-tile" id="exp-xls">📊 Download Excel (.xlsx)</button>
      </div>
    `);
    document.getElementById("m-close").onclick = closeModal;
    document.getElementById("exp-prev").onclick = () => { closeModal(); state.screen = "preview"; render(); };
    document.getElementById("exp-pdf").onclick = () => {
      closeModal();
      try { IO.exportBillPdf(comp); showToast("PDF downloaded."); } catch (e) { showToast(e.message); }
    };
    document.getElementById("exp-xls").onclick = () => {
      closeModal();
      try { IO.exportBillExcel(comp); showToast("Excel (.xlsx) downloaded."); } catch (e) { showToast(e.message); }
    };
  }

  function openOcrInspectModal(line) {
    const sug = line.sizeText ? Core.suggestQuotedInches(line.sizeText) : null;
    openModal(`
      <div class="modal-header">
        <h3>${line.isHeading ? "Room Heading Options" : "Row Details"}</h3>
        <button class="btn-icon" id="m-close">✕</button>
      </div>
      <div class="modal-body">
        ${line.flagReason ? `<div class="issue-item warning"><span>⚠ ${esc(line.flagReason)}</span></div>` : ""}
        ${line.rawText ? `
          <div>
            <div style="font-size:11px;color:var(--on-surface-variant);margin-bottom:4px;">Raw text (${esc(line.sourcePageLabel || "Scan")}):</div>
            <div style="font-family:var(--mono);font-size:12.5px;padding:8px;border-radius:8px;background:var(--surface-variant);">${esc(line.rawText)}</div>
          </div>
        ` : ""}
        ${sug && sug !== line.sizeText ? `<button class="btn accent" id="m-fix-size">Use ${esc(sug)}</button>` : ""}
        <button class="btn-outline" id="m-toggle-type">${line.isHeading ? "Change to Item Row" : "Change to Room Heading"}</button>
      </div>
      <div class="modal-footer">
        ${line.isFlagged ? `<button class="btn" id="m-ok">✓ Mark OK</button>` : `<button class="btn-outline" id="m-ok">Close</button>`}
      </div>
    `);
    document.getElementById("m-close").onclick = closeModal;
    const fix = document.getElementById("m-fix-size");
    if (fix) fix.onclick = () => { line.sizeText = sug; line.isFlagged = false; line.flagReason = null; closeModal(); render(); };
    document.getElementById("m-toggle-type").onclick = () => {
      line.isHeading = !line.isHeading; line.isSubSize = false; line.isFlagged = false; line.flagReason = null;
      closeModal(); render();
    };
    document.getElementById("m-ok").onclick = () => {
      line.isFlagged = false; line.flagReason = null; closeModal(); render();
    };
  }

  function openPhotoZoomModal(preview) {
    let showCleaned = Boolean(preview.cleanedUrl);
    let zoomPct = 100;
    const draw = () => {
      openModal(`
        <div class="modal-header">
          <h3>${esc(preview.label)} Preview</h3>
          <div style="display:flex;gap:6px;align-items:center;">
            <button class="chip ${!showCleaned ? "active" : ""}" id="z-orig">Original</button>
            ${preview.cleanedUrl ? `<button class="chip ${showCleaned ? "active" : ""}" id="z-clean">Cleaned</button>` : ""}
            <button class="chip" id="z-out">－</button>
            <button class="chip" id="z-in">＋</button>
            <button class="btn-icon" id="m-close">✕</button>
          </div>
        </div>
        <div class="modal-body">
          <div class="zoom-box">
            <img src="${esc(showCleaned ? preview.cleanedUrl : preview.originalUrl)}" style="width:${zoomPct}%;max-width:none;" alt="${esc(preview.label)}" />
          </div>
        </div>
      `, true);
      document.getElementById("m-close").onclick = closeModal;
      document.getElementById("z-orig").onclick = () => { showCleaned = false; draw(); };
      const zc = document.getElementById("z-clean");
      if (zc) zc.onclick = () => { showCleaned = true; draw(); };
      document.getElementById("z-in").onclick = () => { zoomPct = Math.min(300, zoomPct + 40); draw(); };
      document.getElementById("z-out").onclick = () => { zoomPct = Math.max(80, zoomPct - 40); draw(); };
    };
    draw();
  }

  /* ---- Photo / File Handlers ---- */
  async function runPhotoScan(files, useGemini) {
    const fileArr = Array.from(files || []);
    if (!fileArr.length) return;
    state.ocr = {
      isLoading: true,
      progressLabel: useGemini ? "Starting AI Vision…" : "Preparing photos for free offline OCR…",
      engineLabel: useGemini ? "AI Vision (Gemini)" : "Free Offline OCR (Tesseract)",
      files: fileArr,
      previews: [],
      lines: [],
      noiseLines: [],
      errorMessage: null,
      showFlaggedOnly: false,
      showPhotos: true,
      showNoise: false,
      useGemini,
      clientHint: "",
      dateHint: "",
      locationHint: ""
    };
    state.screen = "ocr";
    render();

    try {
      const res = useGemini
        ? await IO.runGeminiVisionOcr(fileArr, IO.getSavedGeminiKey(), msg => {
            if (state.ocr) { state.ocr.progressLabel = msg; render(); }
          })
        : await IO.runTesseractOcr(fileArr, msg => {
            if (state.ocr) { state.ocr.progressLabel = msg; render(); }
          });
      if (!state.ocr) return;
      state.ocr = Object.assign(state.ocr, {
        isLoading: false,
        progressLabel: "",
        engineLabel: res.engineLabel,
        previews: res.previews,
        lines: res.lines,
        noiseLines: res.noiseLines,
        errorMessage: res.errorMessage,
        clientHint: res.clientHint || "",
        dateHint: res.dateHint || "",
        locationHint: res.locationHint || ""
      });
      render();
    } catch (err) {
      if (!state.ocr) return;
      state.ocr.isLoading = false;
      state.ocr.errorMessage = err.message || String(err);
      render();
    }
  }

  function wireFileInputs() {
    const handlePhotos = e => {
      const files = Array.from(e.target.files || []);
      e.target.value = "";
      if (!files.length) return;
      const useGem = Boolean(IO.getSavedGeminiKey());
      runPhotoScan(files, useGem);
    };
    document.getElementById("file-camera").addEventListener("change", handlePhotos);
    document.getElementById("file-photos").addEventListener("change", handlePhotos);

    document.getElementById("file-pdf").addEventListener("change", async e => {
      const file = (e.target.files || [])[0];
      e.target.value = "";
      if (!file) return;
      state.ocr = {
        isLoading: true, progressLabel: "Reading PDF…", engineLabel: "PDF Import",
        files: [], previews: [], lines: [], noiseLines: [], errorMessage: null,
        showFlaggedOnly: false, showPhotos: true, showNoise: false, useGemini: false,
        clientHint: "", dateHint: "", locationHint: ""
      };
      state.screen = "ocr"; render();
      try {
        const res = await IO.importPdfFile(file, msg => { if (state.ocr) { state.ocr.progressLabel = msg; render(); } });
        if (!state.ocr) return;
        state.ocr = Object.assign(state.ocr, { isLoading: false, ...res });
        render();
      } catch (err) {
        if (!state.ocr) return;
        state.ocr.isLoading = false;
        state.ocr.errorMessage = err.message || "PDF import failed.";
        render();
      }
    });

    document.getElementById("file-excel").addEventListener("change", async e => {
      const file = (e.target.files || [])[0];
      e.target.value = "";
      if (!file) return;
      try {
        const bill = await IO.importExcelFile(file);
        state.activeBill = bill;
        persistActiveBill();
        state.screen = "editor";
        render();
        showToast(`Imported Excel bill (${bill.rows.filter(r => !r.isHeading).length} items).`);
      } catch (err) {
        showToast(err.message || "Excel import failed.");
      }
    });
  }

  /* ---- Boot ---- */
  document.addEventListener("DOMContentLoaded", () => {
    state.bills = IO.loadAllBills();
    wireFileInputs();
    render();
  });
})();
