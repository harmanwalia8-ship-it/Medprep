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
assert.match(build,/versionCode = 10901/);
assert.match(build,/create\("next"\)/);
assert.match(build,/applicationIdSuffix = "\.next"/);
assert.match(build,/versionNameSuffix = "-next"/);
assert.match(build,/signingConfig = null/);
assert.match(read('app/src/next/res/values/strings.xml'),/Medprep Next/);
assert.match(manifest,/android:label="@string\/app_name"/);
assert.match(manifest,/android:icon="@mipmap\/ic_launcher"/);
assert.match(manifest,/android:roundIcon="@mipmap\/ic_launcher_round"/);
const icon=read('app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml');
const roundIcon=read('app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml');
const foreground=read('app/src/main/res/drawable/ic_medprep_launcher_foreground.xml');
assert.match(icon,/<adaptive-icon/);
assert.match(roundIcon,/<adaptive-icon/);
assert.match(icon,/@color\/medprep_icon_background/);
assert.match(icon,/@drawable\/ic_medprep_launcher_foreground/);
assert.match(foreground,/<vector/);
assert.match(foreground,/android:pathData=/);

assert.match(read('.github/workflows/android-debug.yml'),/assembleNext/);
assert.match(read('.github/workflows/android-debug.yml'),/app\.qbankpractice\.next/);
assert.match(build,/versionName = "1\.9\.0-rc2"/);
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
assert.match(release,/name='app\.qbankpractice' versionCode='10901' versionName='1\.9\.0-rc2'/);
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
  packageName:'app.qbankpractice.dev',versionName:'1.9.0-rc2-debug',
  versionCode:10901,debuggable:true,certificateSha256:'AB'.repeat(32),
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
assert.match(copied,/Version: 1\.9\.0-rc2-debug/);
assert.equal(copy.textContent,'Copied');
details.open=false;details.fire('toggle');
assert.equal(copy.textContent,'Copy build details');
new vm.Script(script,{filename:'phase9.js'});
const os=require('node:os'),{spawnSync}=require('node:child_process');
const check=path.join(root,'scripts/verify-apk-upgrade.sh');
assert.ok(fs.existsSync(check),'Missing APK update compatibility tool');
const temp=fs.mkdtempSync(path.join(os.tmpdir(),'medprep-rc-gate-'));
try {
 const oldApk=path.join(temp,'old.apk'),newApk=path.join(temp,'new.apk');
 fs.writeFileSync(oldApk,'old APK fixture');
 fs.writeFileSync(newApk,'new APK fixture');
 const aapt=path.join(temp,'mock-aapt'),signer=path.join(temp,'mock-apksigner');
 fs.writeFileSync(aapt, [
  '#!/bin/bash',
  'if [[ "$3" == *old.apk ]]; then code=10802; app=app.qbankpractice;',
  'else code=10901; app=app.qbankpractice; fi',
  'if [[ "${MOCK_CASE:-}" == "wrong-package" && "$3" == *new.apk ]]; then app=app.qbankpractice.dev; fi',
  'if [[ "${MOCK_CASE:-}" == "downgrade" && "$3" == *new.apk ]]; then code=10700; fi',
  'echo "package: name=\x27$app\x27 versionCode=\x27$code\x27 versionName=\x271.9.0\x27"'
 ].join('\n'),{mode:0o755});
 fs.writeFileSync(signer, [
  '#!/bin/bash',
  'if [[ "${MOCK_CASE:-}" == "wrong-signer" && "$3" == *new.apk ]]; then sign=$(printf "b%.0s" {1..64});',
  'else sign=$(printf "a%.0s" {1..64}); fi',
  'echo "Signer #1 certificate SHA-256 digest: $sign"'
 ].join('\n'),{mode:0o755});
 for(const [scenario,success] of [['ok',true],['wrong-signer',false],['wrong-package',false],['downgrade',false]]) {
  const result=spawnSync('bash',[check,oldApk,newApk],{
   env:{...process.env,AAPT:aapt,APKSIGNER:signer,MOCK_CASE:scenario},encoding:'utf8'
  });
  assert.equal(result.status,success?0:1,
    'Upgrade gate `'+scenario+'` behaved incorrectly: '+result.stdout+' '+result.stderr);
 }
} finally { fs.rmSync(temp,{recursive:true,force:true}); }

console.log('PASS: Phase 9 version/update safety, manual signed RC gate, certificate pinning and opt-in Android build identity');
