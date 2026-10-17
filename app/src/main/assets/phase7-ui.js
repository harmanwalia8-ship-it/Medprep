/* Phase 7: offline study insights, collections, revision and PYQ tag filtering UI. */
(function(){
 "use strict";
 var B=window.MedprepPhase7API, Core=window.MedprepStudy;
 if(!B||!Core) return;
 var $=function(id){return document.getElementById(id);};
 var expanded=null,edit=null,activeQ=null,open=false;
 function esc(s){return String(s==null?"":s).replace(/&/g,"&amp;").replace(/</g,"&lt;").replace(/>/g,"&gt;").replace(/"/g,"&quot;");}
 function items(c){return Object.keys(c.items||{}).filter(function(id){return c.items[id].on;});}
 function list(){return Object.keys(B.collections()).map(function(id){return {id:id,c:B.collections()[id]};})
   .filter(function(x){return !x.c.gone;}).sort(function(x,y){return (y.c.t||0)-(x.c.t||0);});}
 function fmt(n){return Number(n||0).toLocaleString();}
 function label(date){return new Date(date).toLocaleDateString(undefined,{weekday:"short"});}
 function chartRow(x,max){return '<div class="mp7-bar"><span class="mp7-bar-track" style="--mp7-h:'+Math.round(100*x.answered/(max||1))+'%"><i></i></span><small>'+esc(label(x.day))+'</small><b>'+fmt(x.answered)+'</b></div>';}
 function renderStats(){
   var now=Date.now(),ev=B.events(),trend=Core.trend(ev,now),tot=trend.reduce(function(n,r){return n+r.answered;},0),good=trend.reduce(function(n,r){return n+r.correct;},0);
   var stats=B.availableStats(),fore=Core.forecast(stats,B.dueInfo,now);
   $("mp7Due").textContent=fmt(fore.overdue);
   $("mp7Week").textContent=fmt(fore.week);
   $("mp7Answered").textContent=fmt(tot);
   $("mp7Accuracy").textContent=tot?Math.round(good/tot*100)+"%":"—";
   $("mp7Trend").innerHTML=trend.map(function(x){return chartRow(x,Math.max(1,...trend.map(function(y){return y.answered;})));}).join("");
   var weak=Core.weakTopics(ev,now).filter(function(x){return !!B.topicLabel(x.id);}).slice(0,8);
   $("mp7Weak").innerHTML=weak.length?weak.map(function(x){
     return '<div class="mp7-topic"><div><b>'+esc(B.topicLabel(x.id))+'</b><span>'+fmt(x.questions)+' graded questions · '+fmt(x.wrong)+' wrong</span></div><div class="mp7-pct">'+fmt(x.accuracy)+'%</div></div>';
   }).join(""):'<p class="note">Topics appear after at least three graded questions with a recorded mistake.</p>';
   $("mp7Forecast").innerHTML=fore.days.map(function(n,i){
      return '<div class="mp7-forecast-day"><b>'+fmt(n)+'</b><span>'+(i===0?'Due now':i===1?'Tomorrow':'In '+i+' days')+'</span></div>';
   }).join("");
   $("mp7Revise").disabled=!fore.overdue;
   $("mp7Revise").textContent=fore.overdue?'Revise '+Math.min(fore.overdue,20)+' due questions':'Nothing due today';
 }
 function renderCollections(){
   var rows=list();
   $("mp7Collections").innerHTML=rows.length?rows.map(function(x){
     var ids=items(x.c),avail=ids.filter(function(id){return B.localKey(id);});
     var expandedHere=expanded===x.id, editing=edit===x.id;
     var shown=expandedHere?ids:ids.slice(0,3);
     return '<article class="mp7-collection">'+
       (editing?'<div class="mp7-edit"><label class="sr" for="mp7Rename">Collection name</label><input id="mp7Rename" class="search" maxlength="60" value="'+esc(x.c.name)+'"><button class="btn" data-mp7-save-name="'+esc(x.id)+'">Save</button></div>':
        '<div class="mp7-collection-title"><b>'+esc(x.c.name)+'</b><span>'+fmt(ids.length)+' saved · '+fmt(avail.length)+' available</span></div>')+
       '<div class="mp7-collection-actions"><button type="button" class="btn primary" data-mp7-study="'+esc(x.id)+'" '+(!avail.length?'disabled':'')+'>Practise</button>'+
       '<button type="button" class="linkbtn" data-mp7-rename="'+esc(x.id)+'">Rename</button><button type="button" class="linkbtn danger" data-mp7-delete="'+esc(x.id)+'">Delete</button></div>'+
       (shown.length?'<div class="mp7-items">'+shown.map(function(id){
         return '<span class="mp7-item"><span>'+esc(id)+(B.localKey(id)?'':' · unavailable')+'</span><button type="button" aria-label="Remove '+esc(id)+' from collection" data-mp7-remove="'+esc(x.id)+'" data-qid="'+esc(id)+'">×</button></span>';
       }).join("")+'</div>':'')+
       (ids.length>3?'<button type="button" class="linkbtn" data-mp7-expand="'+esc(x.id)+'">'+(expandedHere?'Show less':'Show all '+fmt(ids.length))+'</button>':'')+'</article>';
   }).join(""):'<p class="note">Make a collection for concepts, PYQs or questions you want to revisit. Save questions directly from practice.</p>';
 }
 function render(){if(!open)return;renderStats();renderCollections();}
 function enter(){ B.show();open=true;render();window.scrollTo(0,0); }
 function leave(){open=false;B.home();}
 function notify(text){var el=$("mp7Status");if(el){el.textContent=text;}}
 function create(name,question){var id=B.create(name);if(!id)return false;if(question)B.toggle(id,question,true);return true;}
 function pickerClose(){var box=$("mp7Picker");box.hidden=true;activeQ=null;}
 function pickerShow(){
   var id=B.currentQuestion();if(!id)return;
   activeQ=id;$("mp7PickerQuestion").textContent=id;
   var rows=list();
   $("mp7PickerList").innerHTML=rows.length?rows.map(function(x){
      var on=!!(x.c.items&&x.c.items[id]&&x.c.items[id].on);
      return '<button class="mp7-choice" type="button" data-mp7-pick="'+esc(x.id)+'"><span>'+esc(x.c.name)+'</span><b>'+(on?'Remove':'Save')+'</b></button>';
   }).join(""):'<p class="note">Create your first collection below.</p>';
   $("mp7NewPicker").value="";$("mp7Picker").hidden=false;$("mp7NewPicker").focus();
 }
 $("mp7Open").addEventListener("click",enter);
 $("mp7Back").addEventListener("click",leave);
 $("mp7Revise").addEventListener("click",function(){B.startDue(20);open=false;});
 $("mp7Create").addEventListener("click",function(){var e=$("mp7Name");if(create(e.value)){e.value="";notify("Collection created");renderCollections();}else{e.focus();notify("Enter a collection name.");}});
 $("mp7Name").addEventListener("keydown",function(e){if(e.key==="Enter"){$("mp7Create").click();}});
 $("mp7CollectionSave").addEventListener("click",pickerShow);
 $("mp7PickerClose").addEventListener("click",pickerClose);
 $("mp7Picker").addEventListener("click",function(e){if(e.target===$("mp7Picker"))pickerClose();});
 $("mp7PickerCreate").addEventListener("click",function(){if(create($("mp7NewPicker").value,activeQ)){pickerClose();notify("Question saved");render();}});
 $("mp7NewPicker").addEventListener("keydown",function(e){if(e.key==="Enter")$("mp7PickerCreate").click();});
 $("mp7PickerList").addEventListener("click",function(e){
   var t=e.target.closest("[data-mp7-pick]");if(!t)return;
   var id=t.dataset.mp7Pick,cur=B.collections()[id],on=!!(cur.items&&cur.items[activeQ]&&cur.items[activeQ].on);
   B.toggle(id,activeQ,!on);pickerClose();notify(on?"Removed from collection":"Saved to collection");render();
 });
 $("mp7Collections").addEventListener("click",function(e){
   var t=e.target.closest("button");if(!t)return;
   var d=t.dataset;
   if(d.mp7Study){B.startCollection(d.mp7Study);open=false;}
   else if(d.mp7Rename){edit=d.mp7Rename;renderCollections();var input=$("mp7Rename");if(input)input.focus();}
   else if(d.mp7SaveName){if(B.rename(d.mp7SaveName,$("mp7Rename").value)){edit=null;renderCollections();}}
   else if(d.mp7Delete){if(window.confirm("Delete this collection and its saved list?")){B.deleteCollection(d.mp7Delete);edit=null;expanded=null;render();}}
   else if(d.mp7Remove){B.toggle(d.mp7Remove,d.qid,false);render();}
   else if(d.mp7Expand){expanded=expanded===d.mp7Expand?null:d.mp7Expand;renderCollections();}
 });
 document.addEventListener("keydown",function(e){if(e.key==="Escape"&&!$("mp7Picker").hidden)pickerClose();});
 // Called after an offline answer, library restore or cloud merge.
 window.MedprepPhase7Screen={open:enter,close:leave,refresh:render};
})();
