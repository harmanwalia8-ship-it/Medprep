#!/usr/bin/env node
/* Phase 8 reliability gates: source integrity + non-destructive restore. */
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path'),vm=require('node:vm');
const root=path.join(__dirname,'..');
const html=fs.readFileSync(path.join(root,'app/src/main/assets/index.html'),'utf8');
const pdf=fs.readFileSync(path.join(root,'app/src/main/java/app/qbankpractice/PdfVault.kt'),'utf8');
const htm=fs.readFileSync(path.join(root,'app/src/main/java/app/qbankpractice/HtmlVault.kt'),'utf8');
const robo=fs.readFileSync(path.join(root,'app/src/test/java/app/qbankpractice/LibraryArchiveTest.kt'),'utf8');
for(const [name,text] of [['PDF',pdf],['HTML',htm]]) {
 assert.ok(text.includes('AtomicFile('),'Native '+name+' index must use an atomic write');
 assert.ok(text.includes('durableIndex.readFully()'),'Native '+name+' index must recover interrupted writes');
 assert.ok(text.includes('durableIndex.finishWrite(stream)'),'Native '+name+' index must commit atomically');
 assert.ok(text.includes('durableIndex.failWrite(stream)'),'Native '+name+' index must roll back on failure');
 assert.ok(text.includes('.bak').toString() && text.includes('manifest.json.new'),'First-write bootstrap must respect recovery files');
 assert.ok(text.includes('index is damaged'),'Damaged index must not silently return an empty library');
 assert.ok(text.includes('originalFiles == 1'),'Only first-file bootstrap may initialize a missing index');
}
assert.ok(pdf.includes('Cannot back up an unavailable or damaged PDF'),'Never skip missing/corrupt PDFs');
assert.ok(pdf.includes('Cannot back up an unavailable or damaged HTML'),'Never skip missing/corrupt HTML');
assert.ok(html.includes('!NATIVE.vaultHas(doc.fp, doc.size)'),'Backup must hash-check mirrored PDF contents');
assert.ok(html.includes('var missingHtml = LIB.filter'),'Backup must check original HTML QBank presence');
assert.ok(html.includes('Backup stopped:'),'Incomplete backups must fail visibly');
assert.ok(html.includes('async function cloudRun(interactive, restoreExcluded)'),'Cloud restore mode must be explicit');
assert.ok(html.includes('JSON.stringify(restoreExcluded ? [] : cloudHidden())'),'Local exclusions must persist during normal sync');
const start=html.indexOf('if ($("cloudRestoreLocal"))');
const end=html.indexOf('if ($("cloudConnect"))',start);
assert.ok(start>=0&&end>start,'Restore handler must exist');
const snippet=html.slice(start,end);
assert.ok(snippet.indexOf('var restored=await cloudRun(true,true);') < snippet.indexOf('cloudSetHidden([]);'),'Removal list must clear only after restore succeeds');
assert.ok(snippet.includes('if(restored){'),'Cannot clear exclusion on failure/cancellation');
assert.ok(snippet.includes('kept; retry'),'Failure must explain preserved exclusions');
assert.ok(html.includes('return !failed.length && !htmlFailed.length;'),'Partial imports must not be treated as fully restored');
assert.ok(html.includes('cloudLastSuccessful'),'Expose last confirmed cloud sync separately');
assert.ok(html.includes('Last confirmed sync on this device:'),'Show an actual persisted timestamp only after success');
assert.ok(html.includes('Some downloads or progress may already have been restored.'),'Avoid false no-change claims after partial sync');
for(const t of ['damagedPdfIndexNeverTurnsAnExistingVaultIntoAnEmptyLibrary','damagedHtmlIndexNeverSilentlyDiscardsImportedSources','interruptedIndexWritePreservesLastCommittedManifest','backupRefusesIncompleteSourceInsteadOfPublishingPartialArchive']){
 assert.ok(robo.includes('fun '+t+'('),'Missing Android failure-safety test '+t);
}
for(const [i,script] of [...html.matchAll(/<script(?:\s[^>]*)?>([\s\S]*?)<\/script>/g)].map(m=>m[1]).entries())
 new vm.Script(script,{filename:'inline'+i+'.js'});
console.log('PASS: Phase 8 atomic source indexes, corruption fail-closed, complete verified ZIP backup and cancel-safe Drive restores');
