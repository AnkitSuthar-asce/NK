# NK Wood Work — Web Edition (GitHub Pages)

Ready-to-host static website for **NK Wood Work Bill Maker**. Zero build step, zero server, zero APK signing or Firebase App Check token mismatch errors.

## Features
- **Bill Sheet Editor (Excel-style):** Inline editing, Enter/Up/Down arrow navigation, room headings, live `Sft / Rft / Nos` calculation (`HALF_EVEN` banker's rounding), default inches parsing (`96 x 12`, `96" x 12"`, `8'0" x 1'0"`, `36 rft`), automatic description carry-forward (never leaves descriptions blank), move/delete/duplicate hint.
- **Scan Photos & PDF:** Built-in **Free Offline OCR (Tesseract.js)** works for anyone immediately with zero API keys, plus an **optional** browser-only Gemini API key field for ultra-accurate handwriting reading (never stored in code or GitHub).
- **Review Extracted Sheet:** Scrollable Excel-style grid with toggleable zoomable photo strip, flagged row inspector with one-tap quote fix, noise restore, `+ Row`, and `+ Room`.
- **Rates by Item Type:** Bulk apply rates across matching woodwork types while preserving manual overrides.
- **Check Before Saving:** Detects blank header fields, missing descriptions, unreadable sizes, missing rates, and duplicates.
- **Export & Import:** Matches the **NK Wood Work** PDF layout (`jsPDF`), exports real formula-powered `.xlsx` spreadsheets (`SheetJS`), and imports `.xlsx` / `.csv` / `.pdf`.
- **Local Auto-Save:** All bills are saved automatically in each user's browser `localStorage`.

## Publish on GitHub Pages (`nk-web` repo)
1. Upload/push the contents of this `nk-web/` folder (`index.html`, `styles.css`, `core.js`, `io.js`, `app.js`, `README.md`) to the root of your **`nk-web`** GitHub repository.
2. In GitHub, open **Settings → Pages**.
3. Under **Build and deployment**, select **Deploy from a branch**, pick **`main`** and **`/ (root)`**, and click **Save**.
4. Share your live link (`https://<your-username>.github.io/nk-web/`) — anyone can open and use it directly on phone or desktop with no token errors.
