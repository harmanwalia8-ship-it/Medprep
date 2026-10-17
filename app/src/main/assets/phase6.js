/*
 * Medprep Phase 6: view presentation and tiny accessibility enhancements.
 * No QBank parsing, progress writes, exam scoring or Drive APIs are changed.
 */
(function () {
  "use strict";
  var $ = function(id) { return document.getElementById(id); };
  var current = "";
  var routes = [
    ["v-library","Your library"],["v-open","Import documents"],
    ["v-lessons","Lessons"],["v-quiz","Study"],
    ["v-tests","Grand tests"],["v-ptest","Test details"],
    ["v-bm","Bookmarks"],["v-nb","Mistake notebook"],["v-build","Custom test"],
    ["v-insights","Study insights"],
    ["v-settings","Settings"],["v-loading","Importing documents"]
  ];
  var focusButton = $("mpFocusToggle");
  var focusEnabled = false;
  try { focusEnabled = localStorage.getItem("medprep-ui-focus") === "1"; } catch (_) {}

  function updateFocus() {
    var quiz = $("v-quiz");
    document.body.classList.toggle("mp-study-focus", !!(quiz && !quiz.hidden && focusEnabled));
    if (focusButton) {
      focusButton.setAttribute("aria-pressed", String(focusEnabled));
      var label = focusEnabled ? "Exit focus" : "Focus mode";
      var text = focusButton.querySelector("[data-mp-focus-label]");
      if (text) text.textContent = label;
      focusButton.setAttribute("aria-label", focusEnabled ? "Exit distraction-free study mode" : "Enter distraction-free study mode");
    }
  }

  function updateRoute() {
    var found = routes.find(function(r) { return $(r[0]) && !$(r[0]).hidden; });
    var route = found ? found[0] : "unknown";
    if (route !== current) {
      current = route;
      document.body.setAttribute("data-mp-screen", route);
      var screenName = found ? found[1] : "Medprep";
      document.title = screenName === "Your library" ? "Medprep · Your library" : screenName + " · Medprep";
    }
    updateFocus();
  }

  function updateQuestionProgress() {
    var counter = $("counter"), text = counter ? counter.textContent : "";
    var parts = text && text.match(/(\d+)\s*(?:\/|of)\s*(\d+)/i);
    // Do not display invented percentages. Hide when a real denominator isn't available.
    var pos = parts ? +parts[1] : 0, total = parts ? +parts[2] : 0;
    var hasCount = total > 0 && pos > 0 && pos <= total;
    var progress = $("mpQuizProgress");
    if (!progress) return;
    progress.hidden = !hasCount;
    if (!hasCount) return;
    var bar = $("mpQuizProgressTrack"), label = $("mpQuizProgressLabel");
    var percent = Math.max(0, Math.min(100, Math.round(pos/total*100)));
    if (bar) {
      bar.style.setProperty("--mp-quiz-pct", percent + "%");
      bar.setAttribute("role","progressbar");
      bar.setAttribute("aria-label","Current question");
      bar.setAttribute("aria-valuemin","0");
      bar.setAttribute("aria-valuemax",String(total));
      bar.setAttribute("aria-valuenow",String(pos));
    }
    if (label) label.textContent = "Question " + pos + " / " + total;
  }

  function updateHomeContext() {
    var subjects = $("mpSubjectCount");
    var dashboard = $("mpWorkspaceHeading"), meta = $("mpWorkspaceSub");
    if (!dashboard || !subjects) return;
    var count = +(subjects.textContent || "0").replace(/[^0-9]/g,"") || 0;
    var hero = $("mpHero");
    if (hero) hero.setAttribute("data-mp-empty",count ? "false" : "true");
    var quick = $("mpQuick");
    if (quick) quick.hidden = !count;
    var name = count ? "Continue your preparation" : "Begin with your material";
    if (dashboard.textContent !== name) dashboard.textContent = name;
    if (meta) meta.textContent = count ?
      "Find a topic, build a set or return to your last session." :
      "Your PDFs and HTML question banks become a searchable offline library.";
  }

  var queued = false;
  function refresh() {
    if (queued) return;
    queued = true;
    requestAnimationFrame(function () {
      queued = false;
      updateRoute();
      updateQuestionProgress();
      updateHomeContext();
    });
  }
  if (focusButton) focusButton.addEventListener("click", function () {
    focusEnabled = !focusEnabled;
    try { localStorage.setItem("medprep-ui-focus", focusEnabled ? "1" : "0"); } catch (_) {}
    updateFocus();
  });

  // Built-in navigation is preserved; these shortcuts are supplemental and
  // never steal typing from input fields, the search box or answer option buttons.
  document.addEventListener("keydown", function (ev) {
    if (ev.defaultPrevented || ev.altKey) return;
    var target = ev.target;
    var editable = target && (target.isContentEditable ||
      ["INPUT","TEXTAREA","SELECT"].includes(target.tagName));
    if ((ev.ctrlKey || ev.metaKey) && ev.key.toLowerCase() === "k") {
      if (!$("v-library") || $("v-library").hidden) return;
      ev.preventDefault();
      var input = $("libSearch");
      if (input) { input.focus(); input.select(); }
    } else if (!ev.ctrlKey && !ev.metaKey && ev.key === "/" && !editable &&
               $("v-library") && !$("v-library").hidden) {
      ev.preventDefault();
      var search = $("libSearch");
      if (search) search.focus();
    } else if (ev.key === "Escape" && target &&
               (target.id === "libSearch" || target.id === "search") &&
               !target.value) {
      target.blur();
    }
  });

  routes.forEach(function (r) {
    var el = $(r[0]);
    if (!el) return;
    new MutationObserver(refresh).observe(el,{attributes:true,attributeFilter:["hidden"]});
  });
  var counter = $("counter");
  if (counter) new MutationObserver(refresh).observe(counter,{childList:true,subtree:true,characterData:true});
  var subj = $("mpSubjectCount");
  if (subj) new MutationObserver(refresh).observe(subj,{childList:true,characterData:true,subtree:true});
  refresh();
})();
