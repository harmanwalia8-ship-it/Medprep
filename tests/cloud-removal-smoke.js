#!/usr/bin/env node
// Exercise the actual local-only removal controls embedded in Medprep.
const fs=require('fs'),vm=require('vm'),assert=require('assert/strict'),path=require('path');
const root=path.resolve(__dirname,'..');
const html=fs.readFileSync(path.join(root,'app/src/main/assets/index.html'),'utf8');
const bridge=fs.readFileSync(path.join(root,'app/src/main/java/app/qbankpractice/MainActivity.kt'),'utf8');
const cloud=fs.readFileSync(path.join(root,'app/src/main/java/app/qbankpractice/DriveCloud.kt'),'utf8');
const start=html.indexOf('  function cloudHidden() {');
const end=html.indexOf('  var cloudBusy =', start);
assert.ok(start>-1&&end>start,'Local device exclusion helpers missing');
const items=new Map();
const sandbox={localStorage:{
 getItem:k=>items.has(k)?items.get(k):null,
 setItem:(k,v)=>items.set(k,String(v))
},Array,Set,JSON,$:()=>null};
vm.createContext(sandbox);
vm.runInContext(html.slice(start,end),sandbox);
const fp='mffakechapter-111',key='key:t:test';
assert.equal(sandbox.cloudHidden().length,0);
sandbox.cloudHide(fp); sandbox.cloudHide(fp); sandbox.cloudHide(key);
assert.equal(sandbox.cloudHidden().length,2,'Duplicate locally removed IDs coalesce');
sandbox.cloudShow(fp);
assert.deepEqual(Array.from(sandbox.cloudHidden()),[key],'Explicit reimport removes local exclusion');
items.set('medprep-cloud-hidden','invalid JSON');
assert.equal(sandbox.cloudHidden().length,0,'Invalid local storage falls back safely');
assert.ok(bridge.includes('request.catalog, request.hidden'),'Android bridge must propagate per-device exclusions');
assert.ok(cloud.includes('if (fp in excluded) continue'),'Cloud must skip locally removed sources');
assert.ok(html.includes('cloudHide("key:"+fp)'),'Removing test excludes its paired answer key');
assert.ok(html.includes('id="cloudRestoreLocal"'),'Allow explicit user recovery of cloud originals');
console.log('PASS: local-only delete, reinstate, persistent exclusions and native Drive filtering');
