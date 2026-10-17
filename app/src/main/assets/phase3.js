/* Phase 3: additive responsive dashboard / bottom navigation.
   Never edits PDF extraction, QBank records, scoring or synchronization. */
(function(){
"use strict";
var $=function(id){return document.getElementById(id);};
var views=["v-library","v-tests","v-bm","v-nb","v-settings"];
var stats=$("libStats"),subjects=$("subjectList"),dock=$("mpDock");
var scheduled=false;
function shown(id){var el=$(id);return !!(el&&!el.hidden)}
function active(){return views.find(shown)||""}
function readNumber(v){return +(String(v||"0").replace(/[^0-9]/g,""))||0}
function sourceStat(index){
 var bolds=stats&&stats.querySelectorAll(".hs-row > span > b");
 return bolds&&bolds[index]?bolds[index].textContent:"0";
}
function updateText(id,v){var el=$(id);if(el&&el.textContent!==v)el.textContent=v}
function updateDashboard(){
 if(!stats||!subjects)return;
 var count=readNumber(sourceStat(0)),pyqs=readNumber(sourceStat(1));
 var answered=readNumber(sourceStat(2)),accuracy=answered?readNumber(sourceStat(3)):0;
 updateText("mpSubjectCount",count.toLocaleString());
 updateText("mpPyqCount",pyqs.toLocaleString());
 updateText("mpAnsweredCount",answered.toLocaleString());
 updateText("mpRingValue",answered?accuracy+"%":"—");
 updateText("mpRingDescription",answered?"Across "+answered.toLocaleString()+" answered questions":"Your accuracy appears after your first set");
 updateText("mpHeroTitle",count?"A little progress, every day.":"Your study space, ready.");
 updateText("mpHeroDescription",count?"Pick up where you left off, or sharpen weaker areas with a quick set.":"Import your PDFs or QBank HTML and study offline, on your own terms.");
 updateText("mpImportHeadline",count?"Your QBank is ready offline":"Build your personal question bank");
 updateText("mpImportSubhead",count?count+" "+(count===1?"subject":"subjects")+" · Import more PDFs at any time":"Prepladder, Marrow, HTML and test papers");
 var ring=$("mpRing");if(ring)ring.style.setProperty("--mp-progress",Math.min(100,Math.max(0,accuracy)));
 var quick=$("mpQuick");if(quick)quick.disabled=!count;
}
function updateDock(){
 if(!dock)return;
 var current=active();
 dock.hidden=!current;
 var kind={"v-library":"home","v-tests":"tests","v-bm":"saved","v-settings":"settings"}[current]||"";
 dock.querySelectorAll("[data-mp-nav]").forEach(function(el){
  if(el.getAttribute("data-mp-nav")===kind)el.setAttribute("aria-current","page");
  else el.removeAttribute("aria-current");
 });
}
function refresh(){
 if(scheduled)return;scheduled=true;
 requestAnimationFrame(function(){scheduled=false;updateDock();updateDashboard()});
}
function click(id){var el=$(id);if(el)el.click()}
function navigate(kind){
 var current=active();
 if(kind==="home"||kind==="library"){
  var ids={"v-tests":"testsBack","v-bm":"bmBack","v-nb":"nbBack","v-settings":"settingsBack"};
  if(ids[current])click(ids[current]);
  if(shown("v-library")){
   if(kind==="home")window.scrollTo({top:0,behavior:"auto"});
   else {var list=$("subjectList");if(list)list.scrollIntoView({block:"start",behavior:"smooth"})}
  }
  return;
 }
 if(kind==="tests")click("openTests");
 if(kind==="saved")click("openBm");
 if(kind==="settings")click("openSettings");
}
if(dock)dock.addEventListener("click",function(e){
 var b=e.target.closest("[data-mp-nav]");
 if(b)navigate(b.getAttribute("data-mp-nav"));
});
var tests=$("mpOpenTests");if(tests)tests.addEventListener("click",function(){navigate("tests")});
var quick=$("mpQuick");if(quick)quick.addEventListener("click",function(){
 if(!quick.disabled){
  var all=document.querySelector('[data-mixsource="all"]');
  if(all&&all.getAttribute("aria-pressed")!=="true")all.click();
  var size=document.querySelector('[data-mix="10"]');if(size)size.click();
 }
});
if(stats)new MutationObserver(refresh).observe(stats,{childList:true,characterData:true,subtree:true});
if(subjects)new MutationObserver(refresh).observe(subjects,{childList:true,subtree:true});
views.forEach(function(id){var el=$(id);if(el)new MutationObserver(refresh).observe(el,{attributes:true,attributeFilter:["hidden"]})});
refresh();
})();