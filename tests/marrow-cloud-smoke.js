#!/usr/bin/env node
// Exercise the real addMarrow implementation with a fake offline IndexedDB,
// without requiring a device or the original screenshot PDF.
const fs=require('fs'),vm=require('vm'),path=require('path'),assert=require('assert/strict');
const html=fs.readFileSync(path.resolve(__dirname,'../app/src/main/assets/index.html'),'utf8');
const from=html.indexOf('  async function addMarrow(cands, ctl, into) {');
const to=html.indexOf('  var cloudRestoreMarrowHints = {};',from);
assert.ok(from>=0 && to>from,'Cannot find shipped addMarrow function');
let prompted=0;
const ctx={
 LIB:[],QIDX:{},META:{},cloudRestoreMarrowHints:{
   "mfalpha-100":{group:"m:originalgroup01",subject:"Medicine",i:7,n:12,title:"Electrolytes"},
   "mfbeta-200":{group:"m:originalgroup01",subject:"Medicine",i:2,n:null,title:"Arrhythmias"}
 },
 marrowSubjects(){return ctx.LIB.filter(s=>s.kind==="m")},
 guessSubject(){return ""},
 async askSubject(){prompted++;return "Medicine"},
 subj(id){return ctx.LIB.find(s=>s.fp===id)},
 uniqueSubject(x){return x+" (Marrow)"},
 setLoad(){},cloudShow(){},marrowFile(pred){
   for(let s of ctx.LIB)for(let f of s.files||[])if(pred(f))return {s,f};
   return null;
 },
 IDB:{async set(){return true}},
 buildMarrowMeta(s){ctx.META[s.fp]={toc:s.files}},
 async loadQidx(){return {lessons:{}}},
 sortLib(){ctx.LIB.sort((a,b)=>a.subject.localeCompare(b.subject))},
 async saveLib(){return true},
 rec(){},
 console,Date,Math
};
vm.createContext(ctx);
vm.runInContext(html.slice(from,to),ctx,{filename:'addMarrow.js'});
async function test(){
 const cands=[
   {id:"mfalpha-100",f:{name:"12_Medicine.pdf",size:100},pages:6,n:12,title:"Wrong source title"},
   {id:"mfbeta-200",f:{name:"Arrhythmias.pdf",size:200},pages:8,n:null,title:"Wrong source title"}
 ];
 const saved=await ctx.addMarrow(cands,{},null);
 assert.equal(saved.fp,"m:originalgroup01");
 assert.equal(prompted,0,"Cloud restore must not ask for already selected subject");
 assert.equal(ctx.LIB.length,1);
 const grp=ctx.LIB[0];
 assert.equal(grp.files.find(f=>f.fp==="mfalpha-100").i,7);
 assert.equal(grp.files.find(f=>f.fp==="mfbeta-200").i,2);
 assert.equal(grp.files.find(f=>f.fp==="mfalpha-100").title,"Electrolytes");
 assert.equal(grp.files.find(f=>f.fp==="mfbeta-200").n,null);
 assert.ok(ctx.QIDX[grp.fp],"Original metadata keyed by same group ID");
 ctx.cloudRestoreMarrowHints={};
 const manual=await ctx.addMarrow([{id:"mfnew-300",f:{name:"Something.pdf",size:300},n:3,pages:1,title:"Something"}],{},null);
 assert.equal(prompted,1,"Unrecognized PDF still requests subject confirmation");
 assert.equal(manual.fp,"m:originalgroup01","Manually added chapter joins same named subject");
 assert.equal(ctx.LIB[0].files.length,3);
 console.log("PASS: Marrow restore preserves subject, group ID, chapter numbers and order");
}
test().catch(err=>{console.error(err.stack||err);process.exitCode=1});
