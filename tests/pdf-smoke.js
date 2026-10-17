#!/usr/bin/env node
// Test a real, synthetic Prepladder-style PDF against the shipped PDF.js/QParse.
// This does not validate real-world screenshot/OCR or every vendor layout.
const fs=require('fs'),path=require('path'),vm=require('vm'),assert=require('assert/strict');
const root=path.resolve(__dirname,'..');
const html=fs.readFileSync(path.join(root,'app/src/main/assets/index.html'),'utf8');
const blocks=[...html.matchAll(/<script(?:\s[^>]*)?>([\s\S]*?)<\/script>/g)].map(m=>m[1]);
const source=blocks.find(x=>x.includes('var QParse = (function ()'));
assert.ok(source,'QParse is embedded');
const mod={exports:{}};
vm.runInNewContext(source,{module:mod,require,console,Buffer,TextEncoder,Uint8Array});
const QParse=mod.exports;
function makePdf(){
 function page(lines){
  let s='BT\n';
  for(const [font,size,x,y,value] of lines){
   const t=String(value).replaceAll('\\','\\\\').replaceAll('(','\\(').replaceAll(')','\\)');
   s+='/'+font+' '+size+' Tf\n1 0 0 1 '+x+' '+y+' Tm\n('+t+') Tj\n';
  }return s+'ET\n';
 }
 const contents=page([['F2',20,62,757,'Contents'],['F1',11,62,704,'1. Clinical Medicine'],['F1',11,468,704,'2']]);
 const medicine=page([
 ['F2',19,62,758,'Clinical Medicine'],
 ['F2',12,62,718,'1. What ECG change is typical of hyperkalemia?'],
 ['F1',11,78,683,'A. Prominent U wave'],
 ['F1',11,78,657,'B. Peaked T wave'],
 ['F1',11,78,631,'C. QT prolongation'],
 ['F1',11,78,605,'D. Delta wave'],
 ['F2',17,62,548,'Correct Answers'],
 ['F1',11,62,523,'Question 1 2'],
 ['F2',14,62,470,'Solution for Question 1'],
 ['F1',11,62,440,'Hyperkalemia causes tall peaked T waves.']
 ]);
 const objects=[
 '<< /Type /Catalog /Pages 2 0 R >>',
 '<< /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >>',
 '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R /F2 6 0 R >> >> /Contents 7 0 R >>',
 '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R /F2 6 0 R >> >> /Contents 8 0 R >>',
 '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
 '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>'
 ];
 for(const p of [contents,medicine])objects.push('<< /Length '+Buffer.byteLength(p)+' >>\nstream\n'+p+'endstream');
 let data='%PDF-1.4\n';const offsets=[0];
 objects.forEach((o,i)=>{offsets.push(Buffer.byteLength(data));data+=(i+1)+' 0 obj\n'+o+'\nendobj\n'});
 const xref=Buffer.byteLength(data);
 data+='xref\n0 '+(objects.length+1)+'\n0000000000 65535 f \n';
 for(let i=1;i<offsets.length;i++)data+=String(offsets[i]).padStart(10,'0')+' 00000 n \n';
 data+='trailer\n<< /Size '+(objects.length+1)+' /Root 1 0 R >>\nstartxref\n'+xref+'\n%%EOF\n';
 return new Uint8Array(Buffer.from(data,'binary'));
}
async function main(){
 const pdfjs=require(path.join(root,'app/src/main/assets/pdf.min.js'));
 pdfjs.GlobalWorkerOptions.workerSrc=path.join(root,'app/src/main/assets/pdf.worker.min.js');
 const pdf=await pdfjs.getDocument({data:makePdf(),disableFontFace:true,isEvalSupported:false}).promise;
 const toc=await QParse.parseToc(pdf,pdfjs.OPS);
 assert.ok(toc.length,'Table of contents must be parsed');
 const pg=await QParse.extractPage(pdf,2,pdfjs.OPS);
 assert.ok(pg.lines.some(l=>l.text.includes('hyperkalemia')),'Page text extracted');
 const lesson=QParse.parseLesson([pg]);
 assert.ok(lesson.questions.length,'MCQ parsed');
 assert.equal(lesson.questions[0].opts.length,4,'Options parsed');
 assert.ok(lesson.questions[0].ans!=null,'Correct answer mapped');
 await pdf.destroy();
 console.log('PASS: synthetic PDF parsed by original PDF.js + QParse, including options and answer');
}
main().catch(e=>{console.error('FAIL:',e.stack||e);process.exitCode=1});
