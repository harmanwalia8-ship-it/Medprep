/*
 * Phase 7 study intelligence: pure, offline-only helpers.
 * Question/collection identities remain portable across phone and tablet.
 */
(function(root, make) {
  var api=make();
  if(typeof module==="object" && module.exports) module.exports=api;
  if(root) root.MedprepStudy=api;
})(typeof globalThis!=="undefined" ? globalThis : this, function() {
  "use strict";
  var DAY=86400000;
  function tagIndex(questions) {
    var out={recentNEET:[],AIIMS:[]};
    (questions||[]).forEach(function(q) {
      if(q.ans==null || !q.opts || q.opts.length<2) return;
      var tags=(q.tags||[]).map(function(t){return String(t).toLowerCase().replace(/[^a-z0-9]/g,"");});
      if(tags.some(function(t){return t==="recentneet" || t==="recentneetpg";})) out.recentNEET.push(q.n);
      if(tags.some(function(t){return t==="aiims" || t==="ini" || t==="inicet";})) out.AIIMS.push(q.n);
    });
    return out;
  }
  function own(o,k) {return Object.prototype.hasOwnProperty.call(o,k);}
  function mergeCollections(a,b) {
    var result={}, ids=new Set(Object.keys(a||{}).concat(Object.keys(b||{})));
    ids.forEach(function(id) {
      var x=a&&a[id], y=b&&b[id];
      // A membership edit must not overwrite a concurrent collection rename.
      var xt=x ? (x.nameT||x.t||0) : 0, yt=y ? (y.nameT||y.t||0) : 0;
      var win=!x?y:!y?x:yt>xt?y:xt>yt?x:
        String(y.name||"")>String(x.name||"")?y:x;
      if(!win) return;
      var items={};
      [x,y].forEach(function(z){
        Object.keys(z&&z.items||{}).forEach(function(key) {
          var p=z.items[key], old=items[key];
          if(p&&(!old || (p.t||0)>(old.t||0) ||
             ((p.t||0)===(old.t||0) && p.on===false))) items[key]={t:p.t||0,on:p.on!==false};
        });
      });
      var gone=Math.max((x&&x.gone)||0,(y&&y.gone)||0);
      result[id]={name:String(win.name||"Collection").slice(0,60),nameT:Math.max(xt,yt),
        t:Math.max((x&&x.t)||0,(y&&y.t)||0),gone:gone,items:items};
    });
    return result;
  }
  // Last seven calendar days, with no invented answers. Includes answered exam questions.
  function trend(events,now) {
    var start=new Date(now);start.setHours(0,0,0,0);var midnight=start.getTime();
    var rows=[];
    for(var k=6;k>=0;k--){var day=midnight-k*DAY;rows.push({day:day,answered:0,correct:0});}
    (events||[]).forEach(function(e){
      if(!e || e.ok==null || e.c==null || e.c<0 || !Number.isFinite(e.t))return;
      var d=new Date(e.t);d.setHours(0,0,0,0);
      var i=Math.round((d.getTime()-(midnight-6*DAY))/DAY);
      if(i>=0 && i<7 && d.getTime()<=midnight) {rows[i].answered++;rows[i].correct+=e.ok===1?1:0;}
    });
    return rows;
  }
  function topicId(qid) {
    var at=String(qid||"").lastIndexOf("-");
    return at>=0?String(qid).slice(0,at):"";
  }
  // Based on latest graded answer per question, never counts an unanswered item as incorrect.
  function weakTopics(events, now) {
    var last=new Map();
    (events||[]).forEach(function(e){
      if(!e || !e.q || e.ok==null || e.c==null || e.c<0)return;
      var prev=last.get(e.q);if(!prev || (e.t||0) >= (prev.t||0)) last.set(e.q,e);
    });
    var topics=new Map();
    last.forEach(function(e,id){
      var k=topicId(id);if(!k)return;
      var row=topics.get(k)||{id:k,questions:0,correct:0,wrong:0,last:0};
      row.questions++;row.correct+=e.ok===1?1:0;row.wrong+=e.ok===0?1:0;
      row.last=Math.max(row.last,e.t||0);topics.set(k,row);
    });
    return Array.from(topics.values()).filter(function(x){return x.questions>=3 && x.wrong>0;})
      .map(function(x){x.accuracy=Math.round(x.correct*100/x.questions);return x;})
      .sort(function(a,b){return a.accuracy-b.accuracy || b.wrong-a.wrong || b.questions-a.questions;});
  }
  function forecast(stats, getDue, now) {
    var out=[0,0,0,0,0,0,0],overdue=0;
    var start=new Date(now);start.setHours(0,0,0,0);
    stats.forEach(function(st) {
      var x=getDue(st,now);if(!x || !Number.isFinite(x.due))return;
      if(x.due<=now)overdue++;
      var day=new Date(x.due);day.setHours(0,0,0,0);
      var offset=Math.round((day.getTime()-start.getTime())/DAY);
      if(offset<=0)out[0]++;
      else if(offset<7)out[offset]++;
    });
    return {days:out,overdue:overdue,week:out.reduce(function(a,b){return a+b;},0)};
  }
  return {tagIndex:tagIndex,mergeCollections:mergeCollections,trend:trend,weakTopics:weakTopics,forecast:forecast};
});
