/**
 * Call Sync -> Google Sheets receiver, script version 1 (kept for reference; use Code.gs).
 *
 * 1. Create a Google Sheet, then Extensions > Apps Script, and paste this file in.
 * 2. (Optional) set TOKEN below to a secret word and add ?token=<word> to the URL in the app.
 * 3. Deploy > New deployment > type "Web app": Execute as "Me", Who has access "Anyone".
 * 4. Copy the web app URL (ends in /exec) into the app.
 *
 * Every sync sends the calls the sheet doesn't have yet; calls already in the sheet
 * (same ID) are skipped, so the sheet always holds each call exactly once.
 */
const TOKEN = '';
const SHEET_NAME = 'Call Records';
const HEADERS = ['Date', 'Time', 'Day', 'Type', 'Number', 'Name', 'Duration', 'Duration (sec)', 'ID'];

function doPost(e) {
  if (TOKEN && (!e.parameter || e.parameter.token !== TOKEN)) {
    return reply_({ ok: false, error: 'wrong token' });
  }
  const lock = LockService.getScriptLock();
  lock.waitLock(30000);
  try {
    const body = JSON.parse(e.postData.contents);
    const sheet = sheet_();
    const last = sheet.getLastRow();
    const idCol = HEADERS.length;
    const known = new Set(
      last > 1 ? sheet.getRange(2, idCol, last - 1, 1).getValues().map(function (r) { return String(r[0]); }) : []
    );
    const rows = [];
    (body.rows || []).forEach(function (r) {
      const id = String(r.ID || r.id);
      if (known.has(id)) return;
      known.add(id);
      rows.push(HEADERS.map(function (h) { return h === 'ID' ? id : (r[h] === undefined ? '' : r[h]); }));
    });
    if (rows.length) {
      const range = sheet.getRange(last + 1, 1, rows.length, HEADERS.length);
      range.setNumberFormat('@'); // keep phone numbers, dates and times as plain text
      sheet.getRange(last + 1, 8, rows.length, 1).setNumberFormat('0');
      range.setValues(rows);
    }
    return reply_({ ok: true, added: rows.length });
  } catch (err) {
    return reply_({ ok: false, error: String(err) });
  } finally {
    lock.releaseLock();
  }
}

function sheet_() {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  let sheet = ss.getSheetByName(SHEET_NAME);
  if (!sheet) {
    sheet = ss.insertSheet(SHEET_NAME);
    sheet.appendRow(HEADERS);
    sheet.getRange(1, 1, 1, HEADERS.length).setFontWeight('bold').setBackground('#dce6ff');
    sheet.setFrozenRows(1);
  }
  return sheet;
}

function reply_(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj)).setMimeType(ContentService.MimeType.JSON);
}
