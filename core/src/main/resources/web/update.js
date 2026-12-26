"use strict";
/* The app's version and its updates. Only the app's own page has App, so a friend's browser shows none of this.
   An update is only ever offered on the home screen, so it can't get in the way of a game. A download that is
   already running carries on while people play. The app does the work and calls onUpdate; see Updates.kt. */
const Update = {
  about: window.App && App.version ? JSON.parse(App.version()) : null, // {name, code, source}
  now: {state:"idle"},
  auto: false, // the person is watching the download, so installing can follow by itself
  atHome: () => !S && !$("home").hidden,
  title() { return this.now.version ? `Version ${this.now.version}` : "A new version"; },
  size() { return this.now.size > 0 ? ` (${Math.max(.1, this.now.size / 1e6).toFixed(1)} MB)` : ""; },
  key() { return String(this.now.version || this.now.code || ""); },
  waiting() { return ["available","downloading","ready","permission","failed"].includes(this.now.state); },

  home() {
    if (!this.about) return;
    const v = $("versionBtn"); v.hidden = false; v.textContent = "Version " + this.about.name; v.onclick = () => this.open();
    this.now = JSON.parse(App.update());
    this.news();
    if (store.get("version") !== this.about.name) { if (store.get("version")) toast("Updated to version " + this.about.name); store.set("version", this.about.name); }
    App.checkUpdate(false);
  },
  /* The line above the games. "Later" hides it for three days, or until there is a newer version. */
  news() {
    const n = $("news"), later = store.json("later"), quiet = later.key === this.key() && Date.now() - later.at < 3 * 864e5;
    n.hidden = !this.waiting() || quiet && this.now.state !== "downloading"; if (n.hidden) return;
    const [text, act] = {downloading:["Downloading in the background", this.percent() + "%"], ready:["Downloaded and ready", "Install"], permission:["Downloaded and ready", "Install"]}[this.now.state] || ["Ready to download" + this.size(), "Update"];
    const w = el("span"); w.append(el("b","",this.title()), el("small","",text));
    n.textContent = ""; n.append(w, el("u","",act)); n.onclick = () => this.open();
  },
  percent() { return this.now.size > 0 ? Math.min(100, Math.floor(100 * this.now.done / this.now.size)) : 0; },
  /* For the settings sheet. During a game it only tells the version. */
  row() {
    const b = btn("about", null, () => this.open()), w = el("span"); b.disabled = !!S;
    w.append(el("b","","Version " + this.about.name), el("small","",S ? "Updates are on the home screen" : this.waiting() ? this.title() + " is ready" : "Build " + this.about.code));
    b.append(w); if (!S) b.append(el("u","",this.waiting() ? "Update" : "Check for updates")); return b;
  },
  open() {
    Report.screen("update"); this.auto = false; sheet("update", s => { s.classList.add("update"); this.draw(s); });
    if (["idle","latest","offline"].includes(this.now.state)) App.checkUpdate(true);
  },
  later() { store.set("later", JSON.stringify({key:this.key(), at:Date.now()})); closeModal(); this.news(); },
  start() { this.auto = true; store.set("later", "{}"); App.getUpdate(); },
  draw(s) {
    const n = this.now, installed = `You have version ${this.about.name} (build ${this.about.code})`, focus = s.contains(document.activeElement);
    s.textContent = ""; s.setAttribute("aria-live","polite");
    const head = (title, text) => s.append(el("h2","",title), el("p","mid",text));
    const later = () => btn("soft","Later", () => this.later());
    if (n.state === "available") {
      head(n.version ? `Update to ${n.version}` : "Update Patta Party", installed + ". Your name, settings and wins stay as they are.");
      this.notes(s);
      s.append(btn("big","Download" + this.size(), () => this.start()), later());
    } else if (n.state === "downloading") {
      head(`Downloading ${n.version || "the update"}`, "You can close this and play. The download carries on.");
      const bar = el("div","progress"), i = el("i"); bar.setAttribute("role","progressbar"); bar.setAttribute("aria-valuenow", this.percent()); i.style.width = this.percent() + "%"; bar.append(i);
      s.append(bar, el("p","mid", n.size > 0 ? this.percent() + "%" : "Starting…"), btn("soft","Play while it downloads", () => closeModal()));
    } else if (n.state === "ready") {
      head(n.version ? `Version ${n.version} is ready` : "The update is ready", this.about.source === "play" ? "The app closes for a moment and opens again." : "Android asks you to confirm. Then open the app again.");
      this.notes(s);
      s.append(btn("big","Install now", () => App.installUpdate()), later());
    } else if (n.state === "permission") {
      head("One switch to turn on", "Android needs your OK before Patta Party can install its own updates. You only do this once.");
      const steps = el("ol"); for (const t of ["Tap Open settings", "Turn on “Allow from this source”", "Come back here to install"]) steps.append(el("li","",t));
      s.append(steps, btn("big","Open settings", () => App.allowUpdate()), later());
    } else if (n.state === "failed") {
      head("The update didn't finish", "Check your internet connection and try again. The version you have still works.");
      s.append(btn("big","Try again", () => this.start()), later());
    } else if (n.state === "offline") {
      head("Can't check right now", installed + ". Checking for updates needs internet. Playing doesn't.");
      s.append(btn("big","Try again", () => App.checkUpdate(true)), btn("soft","Close", () => closeModal()));
    } else if (n.state === "latest") {
      head("You're up to date", installed + ".");
      s.append(btn("big","Done", () => closeModal()));
    } else {
      head("Checking for updates…", installed + ".");
      s.append(btn("soft","Close", () => closeModal()));
    }
    if (focus) s.querySelector("button").focus();
  },
  /* Release notes are a plain list: a line for each change. Headings are left out. */
  notes(s) {
    const lines = (this.now.notes || "").split("\n").filter(l => !/^\s*#/.test(l)).map(l => l.replace(/^\s*(?:[-*+]|\d+\.)\s+/, "").replace(/[*_`]/g, "").trim()).filter(Boolean).slice(0, 6);
    if (!lines.length) return;
    const u = el("ul"); for (const l of lines) u.append(el("li","",l)); s.append(el("b","","What's new"), u);
  },
};
window.onUpdate = n => {
  const was = Update.now.state; Update.now = n;
  if (n.state !== was && ["available","downloading","ready","failed"].includes(n.state)) Report.event("update_" + n.state, {version: Update.key()});
  if (!Update.atHome()) return;
  Update.news();
  if (modalKind !== "update") return;
  if (was === "downloading" && n.state === "downloading" && $("modal").querySelector(".progress i")) {
    const p = Update.percent(), bar = $("modal").querySelector(".progress"); bar.firstChild.style.width = p + "%"; bar.setAttribute("aria-valuenow", p);
    if (n.size > 0) bar.nextSibling.textContent = p + "%"; return;
  }
  Update.draw($("modal").querySelector(".sheet"));
  if (was === "downloading" && n.state === "ready" && Update.auto) { Update.auto = false; if (Update.about.source === "direct" && !document.hidden) App.installUpdate(); }
};
