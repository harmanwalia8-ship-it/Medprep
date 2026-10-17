#!/usr/bin/env node
/* Phase 6 regression gate. Exercises real UI behaviour in a minimal DOM harness;
   scanner, PDF.js and study state remain covered by their existing dedicated tests. */
const fs=require('fs'),path=require('path'),vm=require('vm'),assert=require('assert/strict');
const root=path.resolve(__dirname,'..'),assets=path.join(root,'app/src/main/assets');
const html=fs.readFileSync(path.join(assets,'index.html'),'utf8');
const css=fs.readFileSync(path.join(assets,'phase6.css'),'utf8');
const js=fs.readFileSync(path.join(assets,'phase6.js'),'utf8');
new vm.Script(js,{filename:'phase6.js'});
assert.ok(html.includes('href="phase6.css"') && html.includes('src="phase6.js"'));
assert.ok(html.indexOf('phase6.css')>html.indexOf('phase3.css'),'Phase 6 styles must override Phase 3');
assert.ok(html.indexOf('phase6.js')>html.indexOf('phase3.js'),'Phase 6 loads after existing dashboard');
assert.ok(css.includes('.bankbtn[aria-selected="true"] b{color:var(--ink)}'),
  'Selected QBank bank tabs must have readable text on a light or dark surface');
assert.ok(css.includes('#v-library #libStats{display:none!important}'),
  'Repeated Phase 3 statistics must not add duplicate visual rows');
assert.ok(css.includes('#v-library>.pane-main{order:1}') &&
          css.includes('#v-library>.pane-side{order:2}'),
  'On small screens, subjects should precede secondary study tools');

for(const id of ['mpFocusToggle','mpQuizProgress','mpQuizProgressTrack','mpQuizProgressLabel','mpWorkspaceHeading','mpWorkspaceSub','mpDock','libSearch','v-quiz','v-library']){
 assert.equal((html.match(new RegExp('id="'+id+'"','g'))||[]).length,1,id+' must exist only once');
}
for(const token of ['@media (min-width:1030px)','prefers-reduced-motion',':focus-visible','.results .score','.mp-focus-toggle','mp-dock']){
 assert.ok(css.includes(token),'Missing responsive/accessible style '+token);
}
const ids=new Map();
function el(id){
 if(ids.has(id))return ids.get(id);
 const attrs=new Map(),listeners=new Map();
 const classes=new Set();
 const x={id,hidden:true,textContent:'',tagName:'DIV',value:'',style:{
   setProperty(k,v){this[k]=v},getPropertyValue(k){return this[k]}
 },classList:{
   toggle(k,on){if(on)classes.add(k);else classes.delete(k)},
   contains(k){return classes.has(k)}
 },setAttribute(k,v){attrs.set(k,String(v))},getAttribute(k){return attrs.get(k)||null},
 addEventListener(k,fn){listeners.set(k,fn)},querySelector(k){return k==='[data-mp-focus-label]'?el('focusText'):null},
 focus(){this.focused=true},select(){this.selected=true},
 click(){listeners.get('click')?.()},_listeners:listeners};
 ids.set(id,x);return x;
}
const vLib=el('v-library');vLib.hidden=false;
const vQuiz=el('v-quiz');vQuiz.hidden=true;
const progress=el('mpQuizProgress');
const counter=el('counter');counter.textContent='Question 3 of 10';
el('mpSubjectCount').textContent='5';
const storage=new Map(),keyListeners=new Map(),mutations=[];
const ctx={document:{getElementById:el,body:el('body'),title:'Medprep',
 addEventListener(k,fn){keyListeners.set(k,fn)}},
 localStorage:{getItem:k=>storage.get(k)||null,setItem(k,v){storage.set(k,String(v))}},
 MutationObserver:class{constructor(fn){mutations.push(fn)}observe(){}},
 requestAnimationFrame(fn){fn()},
 console,Set,Map,Array,Math,String,
};
vm.createContext(ctx);
vm.runInContext(js,ctx,{filename:'phase6.js'});
assert.equal(el('mpWorkspaceHeading').textContent,'Continue your preparation');
assert.equal(el('mpHero').getAttribute('data-mp-empty'),'false','Study dashboard should show accuracy after import');
assert.equal(el('mpQuick').hidden,false,'Quick practice is visible with QBank content');
assert.equal(el('mpQuizProgress').hidden,false,'Current counter should yield question progress');
assert.equal(el('mpQuizProgressTrack').getAttribute('aria-valuenow'),'3');
assert.equal(el('mpQuizProgressTrack').getAttribute('aria-valuemax'),'10');
assert.equal(el('mpQuizProgressTrack').style.getPropertyValue('--mp-quiz-pct'),'30%');
el('mpSubjectCount').textContent='0'; mutations.forEach(fn=>fn());
assert.equal(el('mpHero').getAttribute('data-mp-empty'),'true','Empty study dashboard should hide meaningless accuracy');
assert.equal(el('mpQuick').hidden,true,'Disabled quick set should not clutter empty library');
el('mpSubjectCount').textContent='5'; mutations.forEach(fn=>fn());
assert.ok(!el('body').classList.contains('mp-study-focus'));
const focus=el('mpFocusToggle');
focus.click();
assert.equal(storage.get('medprep-ui-focus'),'1');
assert.ok(!el('body').classList.contains('mp-study-focus'),'Focus styling applies only on quiz route');
vLib.hidden=true;vQuiz.hidden=false;mutations.forEach(fn=>fn());
assert.ok(el('body').classList.contains('mp-study-focus'));
assert.equal(focus.getAttribute('aria-pressed'),'true');
focus.click();assert.ok(!el('body').classList.contains('mp-study-focus'));
assert.equal(el('focusText').textContent,'Focus mode');
vQuiz.hidden=true;vLib.hidden=false;mutations.forEach(fn=>fn());
const input=el('libSearch');
const shortcut={key:'/',defaultPrevented:false,altKey:false,ctrlKey:false,metaKey:false,target:el('ordinary'),
 preventDefault(){this.cancelled=true}};
keyListeners.get('keydown')(shortcut);
assert.ok(input.focused&&shortcut.cancelled,'Slash shortcut must focus QBank search');
console.log('PASS: Phase 6 theme wiring, single IDs, focus toggle, numeric progress, keyboard navigation, tablet/reduced-motion styles');
