// Runs apps-script/Code.gs against a fake SpreadsheetApp: node apps-script/test/code.test.js
'use strict';
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const assert = require('assert');
const crypto = require('crypto');

function fakeSheet(name) {
  const cells = []; // rows of values
  const formats = {};
  const sheet = {
    name,
    cells,
    formats,
    getLastRow: () => cells.length,
    getLastColumn: () => cells.reduce((m, r) => Math.max(m, r.length), 0),
    setFrozenRows: () => sheet,
    getRange(row, col, rows = 1, cols = 1) {
      const range = {
        getValues() {
          const out = [];
          for (let r = 0; r < rows; r++) {
            const line = [];
            for (let c = 0; c < cols; c++) {
              const v = (cells[row - 1 + r] || [])[col - 1 + c];
              line.push(v === undefined ? '' : v);
            }
            out.push(line);
          }
          return out;
        },
        setValues(values) {
          assert.strictEqual(values.length, rows, 'row count');
          values.forEach((line, r) => {
            assert.strictEqual(line.length, cols, 'column count');
            const target = cells[row - 1 + r] || (cells[row - 1 + r] = []);
            line.forEach((v, c) => { target[col - 1 + c] = v; });
          });
          for (let r = 0; r < cells.length; r++) if (!cells[r]) cells[r] = [];
          return range;
        },
        setNumberFormat(f) {
          for (let r = 0; r < rows; r++) for (let c = 0; c < cols; c++) formats[(row + r) + ':' + (col + c)] = f;
          return range;
        },
        setFontWeight: () => range,
        setBackground: () => range,
      };
      return range;
    },
  };
  return sheet;
}

function load(token = '') {
  const tabs = {};
  const spreadsheet = {
    tabs,
    getSheetByName: (n) => tabs[n] || null,
    insertSheet: (n) => (tabs[n] = fakeSheet(n)),
    toast: () => {},
    getId: () => '1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789',
  };
  const context = {
    SpreadsheetApp: { getActiveSpreadsheet: () => spreadsheet, getUi: () => ({}) },
    LockService: { getScriptLock: () => ({ tryLock() { return !spreadsheet.busy; }, releaseLock() {} }) },
    ContentService: {
      MimeType: { JSON: 'json' },
      createTextOutput: (text) => ({ text, setMimeType() { return this; } }),
    },
    Logger: { log() {} },
    Utilities: {
      DigestAlgorithm: { SHA_256: 'sha256' },
      Charset: { UTF_8: 'utf8' },
      // Like Apps Script, which returns signed bytes.
      computeDigest: (algorithm, text, charset) => Array.from(new Int8Array(crypto.createHash(algorithm).update(text, charset).digest())),
    },
  };
  vm.createContext(context);
  const source = fs.readFileSync(path.join(__dirname, '..', 'Code.gs'), 'utf8');
  assert.ok(source.includes("const TOKEN = '';"), 'TOKEN line');
  vm.runInContext(source.replace("const TOKEN = '';", 'const TOKEN = ' + JSON.stringify(token) + ';'), context);
  context.spreadsheet = spreadsheet;
  return context;
}

function post(ctx, body, token) {
  const res = ctx.doPost({ parameter: token ? { token } : {}, postData: { contents: JSON.stringify(body) } });
  return JSON.parse(res.text);
}

function call(id, extra = {}) {
  return Object.assign({ id, Date: '2026-12-01', Time: '10:00:00', Day: 'Tue', Type: 'Incoming', Number: '+91 98765 43210', Name: 'Priya', Duration: '0:01:05', 'Duration (sec)': 65 }, extra);
}

function header(sheet) { return sheet.cells[0].slice(); }
function col(sheet, name) { return header(sheet).indexOf(name); }
function rows(sheet) { return sheet.cells.slice(1); }

const tests = [];
const test = (name, fn) => tests.push([name, fn]);

test('old app on a new sheet: calls stored, no phone, version in the reply', () => {
  const ctx = load();
  const reply = post(ctx, { rows: [call('1_+91'), call('2_+91')] });
  assert.deepStrictEqual([reply.ok, reply.added, reply.version], [true, 2, 3]);
  const s = ctx.spreadsheet.tabs['Call Records'];
  assert.deepStrictEqual(header(s), ['Date', 'Time', 'Day', 'Type', 'Number', 'Name', 'Duration', 'Duration (sec)', 'ID', 'Phone', 'Phone ID', 'App']);
  assert.strictEqual(rows(s).length, 2);
  assert.strictEqual(rows(s)[0][col(s, 'Phone ID')], '');
  assert.strictEqual(rows(s)[0][col(s, 'Duration (sec)')], 65);
  assert.strictEqual(ctx.spreadsheet.tabs['Messages'], undefined);
  // Sent again: skipped.
  assert.strictEqual(post(ctx, { rows: [call('1_+91')] }).added, 0);
});

test('sheet made by the old script is upgraded in place and old rows are claimed, not duplicated', () => {
  const ctx = load();
  const old = ctx.spreadsheet.insertSheet('Call Records');
  old.cells.push(['Date', 'Time', 'Day', 'Type', 'Number', 'Name', 'Duration', 'Duration (sec)', 'ID']);
  old.cells.push(['2026-12-01', '10:00:00', 'Tue', 'Incoming', '+91', 'Priya', '0:01:05', 65, '1_+91']);
  old.cells.push(['2026-12-01', '11:00:00', 'Tue', 'Missed', '+92', '', '0:00:00', 0, '2_+92']);
  ctx.setup();
  assert.deepStrictEqual(header(old).slice(9), ['Phone', 'Phone ID', 'App']);
  assert.strictEqual(ctx.spreadsheet.tabs['Messages'].cells[0][6], 'Message');

  const reply = post(ctx, { phone: 'Shop', phoneId: 'pA', rows: [call('1_+91'), call('3_+93')] });
  assert.strictEqual(reply.added, 1);
  assert.strictEqual(rows(old).length, 3);
  assert.deepStrictEqual([rows(old)[0][9], rows(old)[0][10]], ['Shop', 'pA']); // claimed
  assert.deepStrictEqual([rows(old)[1][9] || '', rows(old)[1][10] || ''], ['', '']); // not sent: left alone
  assert.deepStrictEqual([rows(old)[2][9], rows(old)[2][10]], ['Shop', 'pA']);
  // An old app re-sending a claimed call doesn't add it again.
  assert.strictEqual(post(ctx, { rows: [call('1_+91')] }).added, 0);
});

test('first upload without running setup also upgrades the header', () => {
  const ctx = load();
  const old = ctx.spreadsheet.insertSheet('Call Records');
  old.cells.push(['Date', 'Time', 'Day', 'Type', 'Number', 'Name', 'Duration', 'Duration (sec)', 'ID']);
  post(ctx, { phone: 'Home', phoneId: 'pB', rows: [] });
  assert.deepStrictEqual(header(old).slice(9), ['Phone', 'Phone ID', 'App']);
});

test('two phones in one sheet keep their own rows, even with the same ID', () => {
  const ctx = load();
  post(ctx, { phone: 'Shop', phoneId: 'pA', rows: [call('1_+91')] });
  assert.strictEqual(post(ctx, { phone: 'Home', phoneId: 'pB', rows: [call('1_+91')] }).added, 1);
  assert.strictEqual(post(ctx, { phone: 'Home', phoneId: 'pB', rows: [call('1_+91')] }).added, 0);
  const s = ctx.spreadsheet.tabs['Call Records'];
  assert.deepStrictEqual(rows(s).map((r) => r[col(s, 'Phone')]), ['Shop', 'Home']);
});

test('messages go to the Messages tab as plain text', () => {
  const ctx = load();
  const reply = post(ctx, {
    phone: 'Shop', phoneId: 'pA',
    rows: [
      call('1_+91'),
      { kind: 'message', id: 'm1', Date: '2026-12-01', Time: '10:05:00', Day: 'Tue', Type: 'Received', Number: '+91', Name: 'Priya', Message: '=SUM(A1) is not a formula' },
      { kind: 'message', id: 'm2', Date: '2026-12-01', Time: '10:06:00', Day: 'Tue', Type: 'Sent', Number: '+91', Name: '', Message: '123456' },
    ],
  });
  assert.deepStrictEqual([reply.addedCalls, reply.addedMessages, reply.added], [1, 2, 3]);
  const m = ctx.spreadsheet.tabs['Messages'];
  assert.deepStrictEqual(header(m), ['Date', 'Time', 'Day', 'Type', 'Number', 'Name', 'Message', 'ID', 'Phone', 'Phone ID']);
  assert.strictEqual(rows(m)[0][6], "'=SUM(A1) is not a formula");
  assert.strictEqual(rows(m)[1][6], '123456');
  assert.strictEqual(m.formats['3:7'], '@');
  assert.strictEqual(post(ctx, { phone: 'Shop', phoneId: 'pA', rows: [{ kind: 'message', id: 'm1', Message: 'x' }] }).added, 0);
});

test('columns are found by name, also when the user added a column', () => {
  const ctx = load();
  const s = ctx.spreadsheet.insertSheet('Call Records');
  s.cells.push(['Date', 'Time', 'Day', 'Type', 'Number', 'Name', 'Duration', 'Duration (sec)', 'ID', 'Notes']);
  post(ctx, { phone: 'Shop', phoneId: 'pA', rows: [call('1_+91')] });
  assert.deepStrictEqual(header(s).slice(9), ['Notes', 'Phone', 'Phone ID', 'App']);
  assert.strictEqual(rows(s)[0][8], '1_+91');
  assert.strictEqual(rows(s)[0][9], '');
  assert.strictEqual(rows(s)[0][11], 'pA');
});

test('token: wrong one refused (with the version), right one accepted; doGet reports the version', () => {
  const ctx = load('mango42');
  const wrong = post(ctx, { rows: [call('1_+91')] }, 'nope');
  assert.deepStrictEqual([wrong.ok, wrong.error, wrong.version], [false, 'wrong token', 3]);
  assert.strictEqual(ctx.spreadsheet.tabs['Call Records'], undefined);
  assert.strictEqual(post(ctx, { rows: [call('1_+91')] }, 'mango42').added, 1);
  assert.strictEqual(JSON.parse(ctx.doGet().text).version, 3);
});

test('a version 2 sheet gets the App column at the end; WhatsApp calls are marked, phone calls are not', () => {
  const ctx = load();
  const s = ctx.spreadsheet.insertSheet('Call Records');
  s.cells.push(['Date', 'Time', 'Day', 'Type', 'Number', 'Name', 'Duration', 'Duration (sec)', 'ID', 'Phone', 'Phone ID']);
  s.cells.push(['2026-12-01', '10:00:00', 'Tue', 'Incoming', '+91', 'Priya', '0:01:05', 65, '1_+91', 'Shop', 'pA']);
  const reply = post(ctx, { phone: 'Shop', phoneId: 'pA', rows: [call('1_+91', { App: '' }), call('2_+91', { App: 'WhatsApp video' }), call('3_+91')] });
  assert.strictEqual(reply.added, 2);
  assert.strictEqual(header(s)[11], 'App');
  assert.deepStrictEqual(rows(s).map((r) => r[11] || ''), ['', 'WhatsApp video', '']);
  assert.strictEqual(rows(s)[0][col(s, 'Phone ID')], 'pA');
});

test('a busy sheet answers with a JSON error, not an HTML page', () => {
  const ctx = load();
  ctx.spreadsheet.busy = true;
  const r = post(ctx, { rows: [call('1_+91')] });
  assert.deepStrictEqual([r.ok, r.error, r.version], [false, 'busy, try again', 3]);
  assert.strictEqual(ctx.spreadsheet.tabs['Call Records'], undefined);
});

test('the reply says which sheet was written to and how many rows it has', () => {
  const ctx = load();
  const r = post(ctx, { phone: 'Shop', phoneId: 'pA', rows: [call('1_+91'), call('2_+91'), { kind: 'message', id: 'm1', Message: 'x' }] });
  assert.deepStrictEqual([r.callRows, r.messageRows], [2, 1]);
  assert.strictEqual(r.sheet, '#c8811a56'); // the same code as in DiagnosticsTest.kt
  assert.ok(!JSON.stringify(r).includes('1AbCdEf'));
  // Uploading them again adds nothing; the rows are still counted.
  const again = post(ctx, { phone: 'Shop', phoneId: 'pA', rows: [call('1_+91')] });
  assert.deepStrictEqual([again.added, again.callRows], [0, 2]);
});

test('an upload that was stored is never reported as failed because of the sheet details', () => {
  const ctx = load();
  ctx.spreadsheet.getId = () => { throw new Error('no access'); };
  const r = post(ctx, { rows: [call('1_+91')] });
  assert.deepStrictEqual([r.ok, r.added, r.sheet], [true, 1, undefined]);
});

let failed = 0;
for (const [name, fn] of tests) {
  try {
    fn();
    console.log('ok   ' + name);
  } catch (e) {
    failed++;
    console.log('FAIL ' + name + '\n     ' + (e.stack || e));
  }
}
console.log(failed ? `${failed} failed` : `all ${tests.length} passed`);
process.exit(failed ? 1 : 0);
