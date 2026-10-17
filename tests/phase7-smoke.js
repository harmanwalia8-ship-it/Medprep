#!/usr/bin/env node
/* Phase 7: test real bundled source and new study core independently of Android. */
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path'),vm=require('node:vm');
const base=path.join(__dirname,'../app/src/main/assets');
const html=fs.readFileSync(path.join(base,'index.html'),'utf8');
const js=fs.readFileSync(path.join(base,'phase7-ui.js'),'utf8');
const css=fs.readFileSync(path.join(base,'phase7.css'),'utf8');
const core=require(path.join(base,'phase7-core.js'));
new vm.Script(js,{filename:'phase7-ui.js'});
assert.ok(html.includes('src="phase7-core.js"') && html.includes('src="phase7-ui.js"'));
assert.ok(html.indexOf('src="phase7-core.js"')<html.indexOf('var PKEY = "qbank-progress-v2"'),'Core loaded before app engine');
assert.ok(html.indexOf('src="phase7-ui.js"')>html.indexOf('src="phase6.js"'),'UI loaded last');
assert.ok(html.includes('v-insights", "v-settings"')||html.includes('"v-build", "v-insights"'),'New view participates in routing');
for(const id of ['v-insights','mp7Back','mp7Open','mp7Due','mp7Week','mp7Answered','mp7Accuracy','mp7Trend','mp7Forecast','mp7Weak','mp7Revise','mp7Collections','mp7Name','mp7Create','mp7Status','mp7Picker','mp7PickerList','mp7PickerCreate','mp7NewPicker','mp7PickerClose','mp7PickerQuestion','mp7CollectionSave','ctTagWrap','ctTag']) {
 assert.equal((html.match(new RegExp('id="'+id+'"','g'))||[]).length,1,'Unique element: '+id);
}
assert.ok(css.includes('@media(max-width:780px)'),'Responsive insights');
assert.ok(css.includes(':focus-visible'),'Keyboard-accessible collection buttons');
assert.ok(html.includes('MedprepStudy.tagIndex(usable)'),'Original QBank indexing includes PYQ tags');
assert.ok(html.includes('QIDX[j.fp] && QIDX[j.fp].lessons[j.i]'),'Custom PYQ index retrieval preserved');
assert.ok(html.includes('(L.tagNs || {})[d.pyqTag]'),'Selection based on stable original PYQ metadata');
assert.ok(html.includes('window.MedprepPhase7API ='),'Study engine must be wired to insights UI');
assert.ok(html.includes('var DOC_V = 3;'),'Progress format version bumped for portable collections');
const tags=core.tagIndex([
 {n:1,ans:1,opts:['a','b'],tags:['Recent NEET']},
 {n:2,ans:0,opts:['a','b'],tags:['#AIIMS']},
 {n:3,ans:2,opts:['a','b','c'],tags:['#recentneet','#inicet']},
 {n:4,ans:null,opts:['a','b'],tags:['AIIMS']},
 {n:5,ans:1,opts:['a'],tags:['AIIMS']}
]);
assert.deepEqual(tags,{recentNEET:[1,3],AIIMS:[2,3]});
const now=new Date('2026-10-17T10:00:00Z').getTime(),day=86400000;
const events=[
 {q:'PL-MED-1-1',t:now-4*day,c:0,ok:0},
 {q:'PL-MED-1-1',t:now-2*day,c:1,ok:1},
 {q:'PL-MED-1-2',t:now-day,c:1,ok:0},
 {q:'PL-MED-1-3',t:now-day,c:0,ok:0},
 {q:'PL-MED-2-1',t:now-day,c:0,ok:1},
 {q:'PL-MED-2-2',t:now-day,c:0,ok:1},
 {q:'PL-MED-2-3',t:now-day,c:0,ok:0},
 {q:'PL-MED-2-4',t:now-day,c:-1,ok:0},
 {q:'PL-MED-2-5',t:now-day,c:0,ok:null},
 {q:'PL-MED-2-6',t:now-10*day,c:1,ok:0}
];
const seven=core.trend(events,now);
assert.equal(seven.length,7);
assert.equal(seven.reduce((n,x)=>n+x.answered,0),7,'Only graded answered events in seven days');
const weak=core.weakTopics(events,now);
assert.deepEqual(weak.map(x=>x.id),['PL-MED-1','PL-MED-2'],'Three distinct questions with a mistake');
assert.equal(weak[0].accuracy,33,'Latest graded answer wins');
const fore=core.forecast([{due:now-1},{due:now+2*day},{due:now+9*day},{due:null}],x=>x.due==null?null:{due:x.due},now);
assert.equal(fore.overdue,1);
assert.equal(fore.week,2);
const phone={col:{'c-1':{name:'Rapid review',t:100,gone:0,items:{'PL-MED-1-1':{t:100,on:true}}}}};
const tablet={col:{'c-1':{name:'Rapid review',t:100,gone:0,items:{'PL-MED-1-1':{t:200,on:false},'PL-MED-1-3':{t:201,on:true}}}}};
const a=core.mergeCollections(phone.col,tablet.col),b=core.mergeCollections(tablet.col,phone.col);
assert.deepEqual(a,b,'Merge should be commutative for distinct item timestamps');
assert.equal(a['c-1'].items['PL-MED-1-1'].on,false,'Removal survives offline concurrent merges');
assert.equal(a['c-1'].items['PL-MED-1-3'].on,true,'Other-device new question survives');
const deleted=core.mergeCollections(a,{'c-1':{name:'Rapid review',t:300,gone:300,items:{}}});
assert.equal(deleted['c-1'].gone,300,'Collection deletion remains a tombstone');
const renamed=core.mergeCollections(
 {'c-2':{name:'Renamed on phone',nameT:250,t:250,gone:0,items:{'PL-MED-3-1':{t:250,on:true}}}},
 {'c-2':{name:'Old title',nameT:100,t:300,gone:0,items:{'PL-MED-3-2':{t:300,on:true}}}}
);
assert.equal(renamed['c-2'].name,'Renamed on phone','Membership updates must not overwrite concurrent renames');
assert.equal(Object.keys(renamed['c-2'].items).length,2,'Both devices preserve collection membership');

// Execute original document schema and merge function with actual Phase 7 helper.
const start=html.indexOf('function emptyDoc()');
const stop=html.indexOf('function syncState()',start);
const mergeStart=html.indexOf('function mergeDocs(A, B)',stop);
const mergeStop=html.indexOf('// a fingerprint of a document',mergeStart);
const ctx={DOC_V:3,Map,MedprepStudy:core};
vm.runInNewContext(html.slice(start,stop)+'\n'+html.slice(mergeStart,mergeStop),ctx);
const pa=ctx.emptyDoc(),tb=ctx.emptyDoc();pa.col=phone.col;tb.col=tablet.col;
const combined=ctx.mergeDocs(pa,tb);
assert.equal(combined.col['c-1'].items['PL-MED-1-1'].on,false);
assert.equal(combined.col['c-1'].items['PL-MED-1-3'].on,true);
// v2 is still accepted by unpackDoc; v3 prevents older clients from dropping new collections.
assert.ok(html.includes('if ((env.v || 0) > DOC_V)'), 'Future sync versions must be rejected');
console.log('PASS: Phase 7 UI wiring, tags, weak-topic and weekly analytics, revision, v3 two-device collection conflict merge');
