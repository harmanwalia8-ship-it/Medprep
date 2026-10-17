#!/usr/bin/env node
/* Phase 9 private release and installed-APK identity gates. */
"use strict";
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const root=path.join(__dirname,'..');
const read=p=>fs.readFileSync(path.join(root,p),'utf8');
const build=read('app/build.gradle.kts');
const manifest=read('app/src/main/AndroidManifest.xml');
const native=read('app/src/main/java/app/qbankpractice/MainActivity.kt');
const html=read('app/src/main/assets/index.html');
const release=read('.github/workflows/android-release-candidate.yml');
const script=read('app/src/main/assets/phase9.js');
assert.match(build,/applicationId = "app\.qbankpractice"/);
assert.match(build,/applicationIdSuffix = "\.dev"/);
assert.match(build,/versionCode = 10900/);
assert.match(build,/versionName = "1\.9\.0-rc1"/);
assert.match(build,/require\(!mpDebugProvided \|\| mpDebugConfigured\)/);
assert.match(build,/require\(!mpReleaseProvided \|\| mpReleaseConfigured\)/);
assert.match(build,/check\(mpReleaseConfigured\)/);
assert.match(build,/it\.name == "preReleaseBuild"/);
assert.match(build,/dependsOn\(verifyMedprepReleaseSigning\)/);
assert.match(build,/isDebuggable = false/);
assert.match(manifest,/android:allowBackup="false"/);
assert.match(native,/@JavascriptInterface fun buildInfo\(\): String/);
assert.match(native,/PackageManager\.GET_SIGNING_CERTIFICATES/);
assert.match(native,/certificateSha256/);
assert.match(native,/certificateSha1/);
assert.match(native,/MessageDigest\.getInstance\("SHA-256"\)/);
assert.match(html,/id="mp9AppDetails"/);
assert.match(html,/id="mp9CopyBuild"/);
assert.match(html,/src="phase9\.js"/);
assert.match(html,/href="phase9\.css"/);
assert.match(release,/workflow_dispatch:/);
assert.doesNotMatch(release,/^  push:/m);
assert.match(release,/MEDPREP_RELEASE_KEYSTORE_BASE64/);
assert.match(release,/MEDPREP_RELEASE_STORE_PASSWORD/);
assert.match(release,/MEDPREP_RELEASE_KEY_ALIAS/);
assert.match(release,/MEDPREP_RELEASE_KEY_PASSWORD/);
assert.match(release,/MEDPREP_RELEASE_CERT_SHA256/);
assert.match(release,/gradle --no-daemon :app:testDebugUnitTest :app:assembleRelease/);
assert.match(release,/apksigner/);
assert.match(release,/ACTUAL.*EXPECTED/);
assert.match(release,/aapt/);
assert.match(release,/name='app\.qbankpractice' versionCode='10900' versionName='1\.9\.0-rc1'/);
assert.match(release,/unzip -Z1/);
assert.match(release,/sha256sum/);
assert.match(release,/actions\/upload-artifact@v4/);
assert.match(release,/if-no-files-found: error/);
// Simulate collapsed Settings. No probing native APK details before user expands.
const controls={};
function control(id) {
 const listeners={};
 return controls[id]={
   id,open:false,hidden:false,textContent:"",children:[],
   addEventListener:(name,cb)=>{(listeners[name] ||= []).push(cb);},
   fire:(name)=>{for(const cb of (listeners[name]||[]))cb.call(controls[id]);},
   appendChild:(child)=>{controls[id].children.push(child);}
 };
}
const details=control('mp9AppDetails'),content=control('mp9BuildInfo'),copy=control('mp9CopyBuild');
let reads=0,copied="";
const bridge={
 buildInfo:()=>{reads++;return JSON.stringify({
  packageName:'app.qbankpractice.dev',versionName:'1.9.0-rc1-debug',
  versionCode:10900,debuggable:true,certificateSha256:'AB'.repeat(32),
  certificateSha1:'CD'.repeat(20)
 });},
 copyText:(text)=>{copied=text;}
};
const doc={
 getElementById:(id)=>controls[id]||null,
 createElement:(tag)=>({tag,textContent:'',className:'',children:[],appendChild(child){this.children.push(child);}})
};
vm.runInNewContext(script,{document:doc,window:{MedprepAndroid:bridge},console},{filename:'phase9.js'});
assert.equal(reads,0,'Collapsed details must not fetch diagnostics until requested');
details.open=true;details.fire('toggle');
assert.equal(reads,1);
assert.equal(content.children.length,5);
assert.equal(content.children[1].children[1].textContent,'app.qbankpractice.dev');
assert.equal(copy.hidden,false);
copy.fire('click');
assert.match(copied,/Signing SHA-256: ABAB/);
assert.match(copied,/OAuth SHA-1: CDCD/);
assert.match(copied,/Version: 1\.9\.0-rc1-debug/);
assert.equal(copy.textContent,'Copied');
details.open=false;details.fire('toggle');
assert.equal(copy.textContent,'Copy build details');
new vm.Script(script,{filename:'phase9.js'});
console.log('PASS: Phase 9 version/update safety, manual signed RC gate, certificate pinning and opt-in Android build identity');
