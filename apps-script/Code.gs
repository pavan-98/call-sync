/**
 * Call Sync -> Google Sheets receiver. Script version 3.
 *
 * Copyright (C) 2026 Pavan Kalyan Neerukonda. https://github.com/pavan-98/call-sync
 * Free software under the GNU General Public License, version 3 or later: you may share and change
 * it, keeping this notice. It comes WITHOUT ANY WARRANTY. See the LICENSE file in the repository.
 *
 * New sheet:
 *   1. Create a Google Sheet, then Extensions > Apps Script, and paste this whole file in.
 *   2. (Optional) set TOKEN below to a secret word and add ?token=<word> to the URL in the app.
 *   3. Deploy > New deployment > type "Web app": Execute as "Me", Who has access "Anyone".
 *   4. Copy the web app URL (ends in /exec) into the app.
 *
 * Upgrading a sheet that already uses the old script (same sheet, same URL, nothing is lost):
 *   1. Extensions > Apps Script, select all the old code, delete it and paste this file in. Save.
 *      (If you had set a TOKEN, set the same one again below.)
 *   2. Pick "setup" in the function list at the top and click Run (allow access if asked).
 *      This adds the new columns to your sheet. Doing it is optional: the first upload does it too.
 *   3. Deploy > Manage deployments > pencil icon > Version: New version > Deploy.
 *      The URL stays the same, so nothing changes in the app.
 *
 * Several phones can upload to the same sheet: paste the same URL into each phone. Every row says
 * which phone it came from (columns "Phone" and "Phone ID"). Text messages go to a "Messages" tab.
 * Calls made with WhatsApp say so in the column "App"; it is empty for phone calls.
 * Each call or message is stored once: rows the sheet already has are skipped.
 *
 * Works with every version of the app: rows from older apps (no phone, no messages) are stored as before.
 */
const TOKEN = '';

const SCRIPT_VERSION = 3;
const CALLS_TAB = 'Call Records';
const MESSAGES_TAB = 'Messages';
const CALL_HEADERS = ['Date', 'Time', 'Day', 'Type', 'Number', 'Name', 'Duration', 'Duration (sec)', 'ID', 'Phone', 'Phone ID', 'App'];
const MESSAGE_HEADERS = ['Date', 'Time', 'Day', 'Type', 'Number', 'Name', 'Message', 'ID', 'Phone', 'Phone ID'];
/** Columns kept as numbers; every other cell is plain text, so numbers, dates and codes stay as written. */
const NUMBER_COLUMNS = ['Duration (sec)'];
const HEADER_COLOR = '#dce6ff';

function doPost(e) {
  if (TOKEN && (!e.parameter || e.parameter.token !== TOKEN)) {
    return reply_({ ok: false, error: 'wrong token', version: SCRIPT_VERSION });
  }
  const lock = LockService.getScriptLock();
  // Another upload is running: say so (the app retries later) instead of failing with an HTML error page.
  if (!lock.tryLock(30000)) {
    return reply_({ ok: false, error: 'busy, try again', version: SCRIPT_VERSION });
  }
  try {
    const body = JSON.parse((e.postData && e.postData.contents) || '{}');
    const result = store_(body);
    const answer = {
      ok: true,
      added: result.calls + result.messages,
      addedCalls: result.calls,
      addedMessages: result.messages,
      version: SCRIPT_VERSION,
    };
    describeSheet_(answer);
    return reply_(answer);
  } catch (err) {
    return reply_({ ok: false, error: String(err), version: SCRIPT_VERSION });
  } finally {
    lock.releaseLock();
  }
}

/** Opening the /exec URL in a browser shows that the script works and which version it is. */
function doGet() {
  return reply_({ ok: true, app: 'Call Sync', version: SCRIPT_VERSION });
}

/** Adds a "Call Sync" menu to the sheet. */
function onOpen() {
  SpreadsheetApp.getUi()
    .createMenu('Call Sync')
    .addItem('Set up / upgrade this sheet', 'setup')
    .addToUi();
}

/**
 * Creates the tabs, or adds the new columns to a sheet made by the old script. Safe to run any
 * number of times. Run it from the editor (Run > setup) or from the Call Sync menu.
 */
function setup() {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  tab_(ss, CALLS_TAB, CALL_HEADERS);
  tab_(ss, MESSAGES_TAB, MESSAGE_HEADERS);
  const text = 'Call Sync sheet is ready (script version ' + SCRIPT_VERSION + ').';
  try {
    ss.toast(text, 'Call Sync');
  } catch (err) {
    // No sheet open (run from the editor): the log is enough.
  }
  Logger.log(text);
}

/**
 * Adds to a reply which sheet was written to and how many rows it has, for the app's diagnostic log.
 * The sheet is given as a code made from its ID, never as its link. The rows are stored by now, so a
 * problem here must not make the upload look failed.
 */
function describeSheet_(answer) {
  try {
    const ss = SpreadsheetApp.getActiveSpreadsheet();
    const count = function (name) {
      const sheet = ss.getSheetByName(name);
      return sheet ? Math.max(sheet.getLastRow() - 1, 0) : 0;
    };
    answer.callRows = count(CALLS_TAB);
    answer.messageRows = count(MESSAGES_TAB);
    answer.sheet = sheetTag_(ss.getId());
  } catch (err) {
    // The app logs that the script didn't say.
  }
}

/** The same code as SheetTag in the app: the start of the SHA-256 of the sheet's ID. */
function sheetTag_(id) {
  const bytes = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, 'call-sync sheet:' + id, Utilities.Charset.UTF_8);
  return '#' + bytes.slice(0, 4).map(function (b) { return ('0' + (b & 255).toString(16)).slice(-2); }).join('');
}

/** Stores the rows of one upload; returns how many calls and messages were new. */
function store_(body) {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  // Older apps send no phone; newer ones send it once for the whole upload (and may repeat it per row).
  const phone = String(body.phone || '');
  const phoneId = String(body.phoneId || '');
  const calls = [];
  const messages = [];
  (body.rows || []).forEach(function (r) {
    const kind = String(r.kind || 'call').toLowerCase();
    (kind === 'message' ? messages : calls).push(r);
  });
  return {
    // The calls tab is always created or upgraded, so a first upload with no calls still sets up the sheet.
    calls: append_(tab_(ss, CALLS_TAB, CALL_HEADERS), CALL_HEADERS, calls, phone, phoneId),
    messages: messages.length ? append_(tab_(ss, MESSAGES_TAB, MESSAGE_HEADERS), MESSAGE_HEADERS, messages, phone, phoneId) : 0,
  };
}

/**
 * The tab called [name], created with [headers] if missing. In an existing tab, headers that are
 * missing are added after the last column, so sheets made by the old script keep all their rows.
 */
function tab_(ss, name, headers) {
  let sheet = ss.getSheetByName(name);
  if (!sheet) {
    sheet = ss.insertSheet(name);
  }
  const width = sheet.getLastColumn();
  const existing = width > 0 ? sheet.getRange(1, 1, 1, width).getValues()[0].map(norm_) : [];
  const missing = headers.filter(function (h) { return existing.indexOf(norm_(h)) < 0; });
  if (missing.length) {
    // A blank header row (an empty tab) is filled from the first column.
    const start = existing.filter(function (h) { return h !== ''; }).length ? width + 1 : 1;
    const titles = start === 1 ? headers : missing;
    const range = sheet.getRange(1, start, 1, titles.length);
    range.setNumberFormat('@');
    range.setValues([titles]);
    range.setFontWeight('bold').setBackground(HEADER_COLOR);
    sheet.setFrozenRows(1);
  }
  return sheet;
}

/** Column number (1-based) of each of [headers], by name. */
function columns_(sheet, headers) {
  const width = sheet.getLastColumn();
  const row = sheet.getRange(1, 1, 1, width).getValues()[0].map(norm_);
  const cols = {};
  headers.forEach(function (h) { cols[h] = row.indexOf(norm_(h)) + 1; });
  return cols;
}

/**
 * Appends the rows the tab doesn't have yet; returns how many were added.
 *
 * A row is known by its phone and ID. Rows from older apps (or stored by the old script) have no
 * phone: when a phone sends a row with the same ID, that row is given the phone instead of being
 * added again. A row from an older app is skipped if any phone already has its ID.
 */
function append_(sheet, headers, rows, phone, phoneId) {
  if (!rows.length) return 0;
  const cols = columns_(sheet, headers);
  const width = sheet.getLastColumn();
  const last = sheet.getLastRow();
  const count = Math.max(last - 1, 0);
  const column = function (c) { return count ? sheet.getRange(2, c, count, 1).getValues() : []; };
  const ids = column(cols['ID']);
  const phoneIds = column(cols['Phone ID']);
  const phones = column(cols['Phone']);

  const known = {};
  const anyPhone = {};
  const unclaimed = {};
  for (let i = 0; i < count; i++) {
    const id = String(ids[i][0]);
    if (id === '') continue;
    const pid = String(phoneIds[i][0]);
    known[pid + '|' + id] = true;
    anyPhone[id] = true;
    if (pid === '') unclaimed[id] = i;
  }

  const out = [];
  let claimed = false;
  rows.forEach(function (r) {
    const id = String(r.ID || r.id || '');
    if (id === '') return;
    const pid = String(r.phoneId || r['Phone ID'] || phoneId || '');
    const name = String(r.phone || r.Phone || phone || '');
    if (known[pid + '|' + id]) return;
    if (pid === '' && anyPhone[id]) return;
    if (pid !== '' && unclaimed.hasOwnProperty(id)) {
      const i = unclaimed[id];
      phoneIds[i][0] = pid;
      phones[i][0] = name;
      delete unclaimed[id];
      known[pid + '|' + id] = true;
      claimed = true;
      return;
    }
    known[pid + '|' + id] = true;
    anyPhone[id] = true;
    const row = [];
    for (let c = 0; c < width; c++) row.push('');
    headers.forEach(function (h) {
      let value;
      if (h === 'ID') value = id;
      else if (h === 'Phone ID') value = pid;
      else if (h === 'Phone') value = name;
      else value = r[h] === undefined || r[h] === null ? '' : r[h];
      row[cols[h] - 1] = cell_(h, value);
    });
    out.push(row);
  });

  if (claimed) {
    sheet.getRange(2, cols['Phone ID'], count, 1).setNumberFormat('@').setValues(phoneIds);
    sheet.getRange(2, cols['Phone'], count, 1).setNumberFormat('@').setValues(phones);
  }
  if (out.length) {
    const range = sheet.getRange(last + 1, 1, out.length, width);
    range.setNumberFormat('@'); // keep phone numbers, dates, times and codes as plain text
    NUMBER_COLUMNS.forEach(function (h) {
      if (cols[h]) sheet.getRange(last + 1, cols[h], out.length, 1).setNumberFormat('0');
    });
    range.setValues(out);
  }
  return out.length;
}

/** A cell value: numbers stay numbers in number columns; text starting with "=" is kept as text, not a formula. */
function cell_(header, value) {
  if (NUMBER_COLUMNS.indexOf(header) >= 0) {
    const n = Number(value);
    return value === '' || isNaN(n) ? value : n;
  }
  const text = String(value);
  return text.charAt(0) === '=' ? "'" + text : text;
}

function norm_(h) {
  return String(h).trim().toLowerCase();
}

function reply_(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj)).setMimeType(ContentService.MimeType.JSON);
}
