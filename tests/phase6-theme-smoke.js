#!/usr/bin/env node
const fs=require('fs'),path=require('path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'../app/src/main/assets');
const html=fs.readFileSync(path.join(root,'index.html'),'utf8');
const css=fs.readFileSync(path.join(root,'phase6-accent.css'),'utf8');
assert.ok(html.includes('href="phase6-accent.css"'),'Phase 6 palette stylesheet missing');
assert.ok(html.indexOf('href="phase6-accent.css"')>html.indexOf('href="phase6.css"'),
  'Palette must override base visual layer');
assert.ok(html.includes('var PALETTES = ["forest", "amber",'),'Original palettes must remain available');
assert.ok(html.includes('p.accent = "forest"'),'New installs default to Forest');
for(const name of ['forest','amber','ocean','teal','indigo','violet','rose','sepia','graphite']){
 assert.ok(html.includes('data-accent="'+name+'"'),'Missing settings swatch: '+name);
}
for(const name of ['amber','ocean','teal','indigo','violet','rose','sepia','graphite']){
 assert.ok(css.includes(':root[data-accent="'+name+'"]{') ||
   css.includes(':root[data-accent="'+name+'"] {'),'Missing light palette: '+name);
 assert.ok(css.includes(':root[data-theme="dark"][data-accent="'+name+'"]'),
   'Missing forced dark palette: '+name);
}
assert.ok(css.includes('prefers-color-scheme:dark'),'Auto dark themes missing');
assert.ok(css.includes(':root[data-theme="dark"][data-black]'),'True black mode missing');
assert.ok(css.includes('--mp-hero-a'),'Theme-aware dashboard gradient missing');
assert.ok(!css.includes('filter:invert('),'Never invert study material images');
console.log('PASS: all legacy accent palettes, new Forest default, auto/dark/black modes and themed hero');
