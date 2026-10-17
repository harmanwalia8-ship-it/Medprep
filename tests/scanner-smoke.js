#!/usr/bin/env node
// Runs against source actually bundled in APK, without requiring an emulator.
// This is NOT a substitute for testing Marrow screenshot PDFs on a device.
const fs = require('node:fs'), vm = require('node:vm');
const path = require('node:path'), assert = require('node:assert/strict');
const html = fs.readFileSync(path.join(__dirname, '../app/src/main/assets/index.html'),'utf8');
const blocks = [...html.matchAll(/<script(?:\s[^>]*)?>([\s\S]*?)<\/script>/g)].map(m => m[1]);
for (const [n,source] of blocks.entries()) new vm.Script(source,{filename:'inline-'+n+'.js'});
new vm.Script(fs.readFileSync(path.join(__dirname,'../app/src/main/assets/phase3.js'),'utf8'));
let testQParse = null;
function load(name) {
 const source=blocks.find(s=>s.includes('var '+name+' = (function ()'));
 assert.ok(source,'Missing original scanner '+name);
 const module={exports:{}};
 const ctx={module,require,console,Buffer,TextEncoder,Uint8Array,QParse:testQParse,atob:s=>Buffer.from(s,'base64').toString('binary')};
 vm.runInNewContext(source,ctx,{filename:name+'.js'});
 return module.exports;
}
const QImport=load('QImport'),QParse=load('QParse');
testQParse=QParse;
const TParse=load('TParse'),Marrow=load('Marrow');
const questions=[{subject:'Medicine',chapter:'ECG',question:'Which change suggests hyperkalemia?',options:['U wave','Peaked T waves','Shortened PR','Delta wave'],answer:'B',explanation:'Tall peaked T waves are typical.',tags:['#recentneet']}];
const sample='<html><script>const QUESTIONS='+JSON.stringify(questions)+';<\/script></html>';
const parsed=QImport.parse(sample,'Medicine.html');
assert.equal(parsed?.count,1,'QBank HTML imports one question');
assert.equal(parsed.lessons?.[0]?.questions?.[0]?.ans,1,'Answer key maps B to second option');
assert.ok(parsed.lessons[0].questions[0].sol.length,'Explanations preserved');
assert.equal(parsed.pyq,1,'PYQ tags retained');
assert.equal(QImport.parse('<html>No questions</html>','Empty.html'),null);
assert.equal(typeof QParse.parseToc,'function');
assert.equal(typeof QParse.parseLesson,'function');
assert.equal(typeof TParse.probe,'function');
assert.equal(typeof Marrow.sheetsOf,'function');
assert.ok(html.includes('function mirrorVault()'),'Native PDF mirroring retained');
assert.ok(html.includes('function syncNow()'),'Existing sync retained');
// Phase 5: HTML imports can be restored on another device via an inert native vault
// and must still use the original QImport parser, never evaluating imported scripts.
const bridge=fs.readFileSync(path.join(__dirname,'../app/src/main/java/app/qbankpractice/MainActivity.kt'),'utf8');
const htmlVault=fs.readFileSync(path.join(__dirname,'../app/src/main/java/app/qbankpractice/HtmlVault.kt'),'utf8');
const drive=fs.readFileSync(path.join(__dirname,'../app/src/main/java/app/qbankpractice/DriveCloud.kt'),'utf8');
for(const op of ['htmlHas','htmlBegin','htmlChunk','htmlFinish','htmlList','htmlUrl','htmlDelete'])
  assert.ok(bridge.includes('fun '+op+'('),'Android bridge missing '+op);
assert.ok(html.includes('await mirrorHtmlSource(fp, f)'),'Original HTML source is mirrored after import');
assert.ok(html.includes('NATIVE.htmlUrl(row.fp)') && html.includes('restoreHtmlQbankSources('),'Remote HTML gets imported through QImport');
assert.ok(drive.includes('mp_html_'),'Drive should sync original HTML sources');
assert.ok(htmlVault.includes('hashFile(partial) == checksum'),'Downloaded HTML integrity must be checked');
assert.ok(htmlVault.includes('WebResourceResponse("application/octet-stream"'),'Never serve source HTML as executable same-origin page');
assert.ok(bridge.includes('vault.exportZip(out, snapshot, htmlVault)'),'Portable ZIP must contain original HTML imports');
assert.ok(bridge.includes('vault.importZip(it, htmlVault)'),'Portable ZIP restore must extract original HTML');
assert.ok(html.includes('var htmlScan = await restoreHtmlQbankSources'),'Manual ZIP must reimport HTML QBank source');

assert.ok(html.includes('files.push({ fp:"key:" + t.fp'), 'Grand-test answer keys must be included in sync PDFs');
assert.ok(html.includes('await addTestFiles(input, null, prior ? fp : null, true)'), 'Downloaded test + key PDFs must be paired');
assert.ok(html.includes('NATIVE.cloudSync(DEV, mine, cloudCatalog(), JSON.stringify(restoreExcluded ? [] : cloudHidden()))'), 'Cloud bridge must retain device-only exclusions unless user requested a restore');
assert.ok(html.includes('emptyDriveRestore'), 'Fresh tablet must have Google Drive restore entry');
console.log('PASS: scanner exports, HTML import, answer/explanation/PYQ, PDF vault, syntax, native sync');
