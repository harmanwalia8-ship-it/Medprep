/* Phase 9: understated, on-demand installed APK identity and upgrade QA. */
(function () {
  "use strict";
  var details=document.getElementById("mp9AppDetails");
  var content=document.getElementById("mp9BuildInfo");
  var copy=document.getElementById("mp9CopyBuild");
  if(!details || !content || !copy)return;
  var last="";
  function add(label,value) {
    var row=document.createElement("div");row.className="mp9-build-row";
    var key=document.createElement("span");key.className="mp9-build-label";key.textContent=label;
    var val=document.createElement("span");val.className="mp9-build-value";val.textContent=String(value);
    row.appendChild(key);row.appendChild(val);content.appendChild(row);
  }
  function render() {
    content.textContent="";
    var bridge=window.MedprepAndroid;
    if(!bridge || typeof bridge.buildInfo!=="function") {
      add("Environment","Browser preview — APK identity available in Android only");
      copy.hidden=true;
      return;
    }
    try {
      var info=JSON.parse(bridge.buildInfo());
      if(info.error)throw Error(info.error);
      if(typeof info.packageName!=="string" || !info.packageName)throw Error("Missing package");
      var shortCert=info.certificateSha256 || "Unavailable";
      last=[
        "Medprep installed build",
        "Package: "+info.packageName,
        "Version: "+info.versionName+" ("+info.versionCode+")",
        "Build: "+(info.debuggable?"Development":"Release"),
        "Signing SHA-256: "+shortCert,
        "OAuth SHA-1: "+(info.certificateSha1 || "Unavailable")
      ].join("\n");
      add("Version",info.versionName+" ("+info.versionCode+")");
      add("Package",info.packageName);
      add("Type",info.debuggable?"Development / side-by-side":"Release-package build");
      add("Signing certificate SHA-256",shortCert);
      add("Google OAuth SHA-1",info.certificateSha1 || "Unavailable");
      copy.hidden=false;
    } catch (e) {
      add("Unavailable","Build information could not be read on this device");
      copy.hidden=true;
    }
  }
  details.addEventListener("toggle",function(){if(details.open)render();});
  copy.addEventListener("click",function(){
    if(last && window.MedprepAndroid && window.MedprepAndroid.copyText) {
      window.MedprepAndroid.copyText(last);
      copy.textContent="Copied";
    }
  });
  details.addEventListener("toggle",function(){copy.textContent="Copy build details";});
})();
