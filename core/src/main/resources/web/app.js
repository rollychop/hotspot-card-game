"use strict";
/* Everything the games share: the connection, home, lobby, sheets, sound. Each game registers itself in GAMES. */
const $ = id => document.getElementById(id);
const el = (tag, cls, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; };
const btn = (cls, text, f) => { const b = el("button", cls, text); b.type = "button"; b.onclick = f; return b; };
const NAMES = {R:"Red", Y:"Yellow", G:"Green", B:"Blue"};
const SHAPE = {
  R:'<circle cx="12" cy="12" r="10"/>', Y:'<path d="M12 1.5 23 21.5H1z"/>',
  G:'<rect x="2.5" y="2.5" width="19" height="19" rx="2"/>', B:'<path d="M12 .5 23.5 12 12 23.5.5 12z"/>'};
const svg = (inner, extra="") => `<svg viewBox="0 0 24 24" fill="currentColor" ${extra}>${inner}</svg>`;
const shape = s => svg(SHAPE[s]);
const FACE = ["🦊","🐯","🐼","🐸","🦁","🐵","🐨","🦉","🐙","🦄","🐧","🐢","🐝","🦋","🐳","🦜"];
const REACT = ["😂","👏","😱","😭","🔥","😈"];
const APP = document.title;
const GAMES = {};

/* ---- what this phone remembers ---- */
const store = { get(k){ try { return localStorage.getItem(k); } catch { return null; } }, set(k,v){ try { localStorage.setItem(k,v); } catch {} },
  json(k){ try { return JSON.parse(this.get(k)) || {}; } catch { return {}; } } };
const secret = new URLSearchParams(location.search).get("host");
const hash = new URLSearchParams(location.hash.slice(1));
const inApp = hash.has("app"); // opened from the app's "Join a friend's table"
const goHome = () => { location.href = "app://home"; };
let token = store.get("token");
if (!token) { token = [...crypto.getRandomValues(new Uint8Array(16))].map(b => b.toString(16).padStart(2,"0")).join(""); store.set("token", token); }
const me = { name: hash.get("name") || store.get("name") || "", face: +(hash.get("face") || store.get("face") || Math.floor(Math.random() * FACE.length)) };
/* The colour a person likes to play as. It only changes their own screen: whoever sits in that colour swaps with them there.
   The table deals in seats and never hears about it, so any number of people can pick the same one. */
me.colour = hash.get("colour") || store.get("colour") || ""; if (!NAMES[me.colour]) me.colour = "";
/* How a seat's colour looks to somebody whose own seat is `own`. */
const swapped = (c, own) => !me.colour ? c : c === own ? me.colour : c === me.colour ? own : c;
/* The colour of a seat on this screen. In pass and play everyone shares the screen, so the seats keep theirs. */
function seatColour(slot, colours) { const m = S.players.find(p => p.id === S.you); return S.local || !m || m.slot == null ? colours[slot] : swapped(colours[slot], colours[m.slot]); }
const saveMe = () => { store.set("name", me.name); store.set("face", me.face); store.set("colour", me.colour); };

/* Move hints point out the cards and tokens that can be played. Off unless the host turns them on, and then for the whole table. */
const hintsOn = () => S ? S.hints : store.get("hints") === "1";
function setHints(on) { store.set("hints", on ? "1" : "0"); Report.setting("hints", on); if (S) { S.hints = on; send({t:"hints", on}); } }

/* ---- connection ---- */
let ws, S = null, lastSeen = 0, stopped = true, retry = 0, sayName = "";
let opening = null; // the host picked {game, bots or people} and is waiting for a seat
let due = 0; // runs out when the table doesn't answer
const isOpen = () => !!ws && ws.readyState === 1;
/* The table answers everything a person does, so silence means the connection is dead, even if the browser hasn't noticed. */
const expect = ms => { if (!due) due = setTimeout(() => { due = 0; if (!stopped) drop(); }, ms); };
const answered = () => { clearTimeout(due); due = 0; };
const QUIET = ["ping","hello","react","away","here"];
function send(o) {
  if (isOpen()) { ws.send(JSON.stringify(o)); if (S && !QUIET.includes(o.t)) expect(3000); }
  else if (S && !QUIET.includes(o.t)) { refuseTap("Reconnecting, try again in a moment"); if (S.phase === "playing") GAMES[S.game].refuse(); }
}
const hello = claim => { send({t:"hello", token, name:sayName, face:me.face, host:secret, ...(typeof claim === "boolean" ? {claim} : {})}); if (document.hidden) send({t:"away"}); };
function connect() {
  stopped = false; clearTimeout(retry); answered();
  const w = ws = new WebSocket(`ws://${location.host}/ws`);
  lastSeen = Date.now();
  w.onopen = () => hello();
  w.onmessage = m => { if (w !== ws) return; lastSeen = Date.now(); answered(); offline(false); receive(JSON.parse(m.data)); };
  w.onclose = () => { if (w !== ws || stopped) return; offline(true); retry = setTimeout(connect, 1000); };
}
function drop() { const w = ws; ws = null; try { w && w.close(); } catch {} offline(true); connect(); }
/* Says what to do when it takes long. A quick reconnect shows nothing. */
let lostAt = 0;
function offline(is) { if (!is) { lostAt = 0; $("net").hidden = true; } else if (!lostAt) { lostAt = Date.now(); setTimeout(netText, 700); } }
function netText() {
  const n = $("net"), s = (Date.now() - lostAt) / 1000; if (!lostAt || !S || stopped) { n.hidden = true; return; }
  if (s < .6) return;
  const h = hostName(), t = secret || s < 10 ? "Reconnecting…" : s < 40 ? `Can't reach ${h}'s phone. Check that your Wi-Fi is still on the same hotspot.` : `Still can't reach ${h}'s phone. Ask ${h} to open Menu, Invite friends, and scan the code again.`;
  if (n.textContent !== t) n.textContent = t; n.hidden = false;
}
setInterval(() => {
  if (stopped) return; netText();
  // A page in the background runs its timers late, so its clock proves nothing.
  if (!document.hidden && Date.now() - lastSeen > (ws && ws.readyState === 0 ? 5000 : 11000)) drop(); else send({t:"ping"});
}, 4000);
/* Phones cut connections silently while locked, so ask for a sign of life the moment somebody looks again. */
function wake() {
  if (stopped || document.hidden) return;
  if (!isOpen() || Date.now() - lastSeen > 9000) return drop();
  send({t:"here"}); send({t:"ping"}); expect(1500);
}
document.addEventListener("visibilitychange", () => { if (document.hidden) send({t:"away"}); else wake(); });
addEventListener("pagehide", () => send({t:"away", why:"closed"}));
addEventListener("pageshow", e => { if (e.persisted) wake(); });
addEventListener("online", wake);

function show(id) { Report.under(id === "game" ? S.game : id === "join" ? "name" : id); for (const s of ["home","join","lobby","game","end"]) $(s).hidden = s !== id; }
function finish(title, text, button) {
  stopped = true; S = null; closeModal(); offline(false); answered(); stayAwake();
  $("endh").textContent = title; $("endp").textContent = text; $("endb").textContent = button; $("endhome").hidden = !inApp; show("end");
}
$("endb").onclick = () => { sayName = me.name; connect(); };
/* Waiting for a friend to open a table: walk in as soon as it is there. */
let waiting = false;
setInterval(() => { if (waiting && stopped && !document.hidden) { sayName = me.name; connect(); } }, 4000);
$("endhome").onclick = goHome;

function receive(m) {
  if (m.t === "note") return toast(m.text);
  if (m.t !== "pong") waiting = m.t === "noTable";
  if (m.t === "state") return update(m);
  if (m.t === "react") return floatReaction(m);
  if (m.t === "toast") { refuseTap(m.text); if (S && S.phase === "playing") GAMES[S.game].refuse(); return; }
  if (m.t === "needName") {
    S = null;
    if (secret) { if (opening && me.name) { sayName = me.name; hello(); } else showHome(); }
    else if (me.name && inApp) { sayName = me.name; hello(); }
    else profile("Join the table", () => { sayName = me.name; hello(); });
    return;
  }
  if (m.t === "yours") return sheet("yours", s => s.append(el("h2","",`Are you ${m.name}?`), el("p","mid",`${m.name} was playing here and dropped off.`),
    btn("big","Yes, take my seat back", () => { closeModal(); hello(true); }), btn("soft","No, I'm new here", () => { closeModal(); hello(false); })), true);
  if (m.t === "home") { Report.follow(null, S); S = null; closeModal(); return showHome(); }
  if (m.t === "noTable") return finish("No table here yet", "Ask your friend to open one. You join by yourself as soon as it opens.", "Try again");
  if (m.t === "closed") return finish("The table is closed", "The host ended the game.", "Try again");
  if (m.t === "full") return finish("The table is full", "Every seat is taken. Ask the host to free one.", "Try again");
  if (m.t === "replaced") return finish("Playing somewhere else", "This seat is open in another tab.", "Play here instead");
  if (m.t === "left") return inApp ? goHome() : finish("You left the table", "You can come back while the host's game is open.", "Come back");
  if (m.t === "removed") return finish("You're off the table", "The host freed your seat.", "Join again");
}

/* ---- name and face ---- */
let profileDone = null;
function profile(button, done) {
  profileDone = done; $("nm").value = me.name; $("jb").textContent = button; drawFaces($("faces")); show("join");
}
function drawFaces(box) {
  box.textContent = "";
  FACE.forEach((f,i) => { const b = btn("", f, () => { me.face = i; drawFaces(box); }); b.setAttribute("role","radio"); b.setAttribute("aria-checked", i === me.face); b.setAttribute("aria-label", "Face " + (i+1)); box.append(b); });
}
/* Four colours to pick from. `shown` is the one in use before the person has picked. */
function colourPicker(done, shown = "") {
  const box = el("div","colours"); box.setAttribute("role","radiogroup"); box.setAttribute("aria-label","Your colour");
  const draw = () => { box.textContent = ""; for (const k of "RGYB") {
    const b = btn("", null, () => { me.colour = k; saveMe(); draw(); done(); }); b.innerHTML = shape(k); b.dataset.k = k; b.style.setProperty("--pc", `var(--${k})`);
    b.setAttribute("role","radio"); b.setAttribute("aria-checked", k === (me.colour || shown)); b.setAttribute("aria-label", NAMES[k]); box.append(b); } };
  draw(); return box;
}
function colourRow(done, shown) { const r = el("div","colourrow"), w = el("span"); w.append(el("b","","Your colour"), el("small","","Only on your screen")); r.append(w, colourPicker(done, shown)); return r; }
/* Shows a new colour in a game that is already on the screen. */
function recolour() { if (S && S.phase !== "lobby") GAMES[S.game].update({...S, events:[]}, S, false); }
$("jf").onsubmit = e => {
  e.preventDefault(); const n = $("nm").value.trim(); if (!n) { $("nm").focus(); return toast("Type your name first"); }
  $("nm").blur(); me.name = n; saveMe(); profileDone();
};
function editMe() {
  sheet("info", s => {
    s.append(el("h2","","Your name and face"));
    const i = el("input"); i.maxLength = 14; i.value = me.name; i.setAttribute("aria-label","Your name"); const f = el("div","faces"); drawFaces(f);
    s.append(i, f, btn("big","Save", () => { if (!i.value.trim()) return toast("Type your name first"); me.name = i.value.trim(); saveMe(); closeModal(); if (S) send({t:"me", name:me.name, face:me.face}); else showHome(); }));
  });
}

/* ---- home (only on the phone with the app) ---- */
function showHome() {
  show("home"); document.body.removeAttribute("data-s");
  const c = $("meChip"); c.textContent = ""; c.hidden = !me.name; c.append(el("span","face",FACE[me.face]), el("span","name",me.name)); c.onclick = editMe;
  const box = $("tiles"); box.textContent = ""; const rec = store.json("record");
  for (const [id,g] of Object.entries(GAMES)) {
    const t = btn("tile " + id, null, () => chooseHow(id)); const r = rec[id];
    const art = el("div","art"); g.art(art); const w = el("div","words"); w.append(el("h2","",g.name), el("p","", r ? `${r.p} played, ${r.w} won` : g.tagline)); t.append(art, w); box.append(t);
  }
  $("joinBtn").hidden = $("privacyBtn").hidden = !window.App;
  Update.home();
  if (Report.state() === "ask" && !modalKind) askReports(); else Report.about();
}
/* Asked once, on the first home screen. Both answers are equally easy, and Settings can change it. */
function askReports() {
  const answer = on => () => { closeModal(); Report.choose(on, "question"); };
  sheet("reports", s => s.append(el("h2","","Help us fix and improve the games?"),
    el("p","mid","The app can send crash reports and how it is used, such as which games get played, to the makers through Google Firebase. Never your name. You can change this in Settings."),
    btn("soft","Yes, send them", answer(true)), btn("soft","No thanks", answer(false)), btn("link","Privacy", () => App.privacy())), true);
}
$("settingsBtn").onclick = settings;
/* An on/off switch with a line that explains it. */
function toggle(title, text, on, set) {
  const b = btn("toggle", null, () => { on = !on; b.setAttribute("aria-checked", on); set(on); }); b.setAttribute("role","switch"); b.setAttribute("aria-checked", on);
  const w = el("span"); w.append(el("b","",title), el("small","",text)); b.append(w, el("i")); return b;
}
const hintsToggle = () => toggle("Move hints", "Point out the moves you can make, for everyone", hintsOn(), setHints);
function settings() {
  Report.screen("settings");
  sheet("info", s => {
    s.append(el("h2","","Settings"), toggle("Sound", "Dice, cards and turns", !muted, on => setMuted(!on)));
    if (navigator.vibrate) s.append(toggle("Vibration", "Feel your taps, rolls and turns", !still, on => { setStill(!on); buzz(30); }));
    if (!S || GAMES[S.game].colour && !S.local) s.append(colourRow(recolour, S && P(S.you).slot != null ? GAMES[S.game].seat(P(S.you).slot) : ""));
    if (!S || S.host && !GAMES[S.game].luck) s.append(hintsToggle());
    if (!["none","ask"].includes(Report.state())) s.append(toggle("Crash reports and app use", "Help the makers fix and improve the games", Report.state() === "on", on => Report.choose(on, "settings")));
    if (window.App && App.notices) s.append(btn("soft","Notifications", notices));
    if (Update.about) s.append(Update.row());
    s.append(btn("big","Done", dismiss));
  });
}
/* Notifications belong to the app, so friends in a browser never see this. Android has the last word on each one. */
function notices() {
  Report.screen("notifications");
  sheet("notices", s => {
    const n = JSON.parse(App.notices());
    s.append(el("h2","","Notifications"));
    if (!n.allowed) s.append(el("p","mid","Notifications are off for " + APP + "."), btn("big","Allow notifications", () => { Report.event("allow_notifications"); App.allowNotices(); }));
    let group = "";
    for (const x of n.list) {
      if (x.group !== group) s.append(el("h3","", group = x.group));
      const t = toggle(x.name, x.text, n.allowed && x.on, on => { Report.event("change_notification", {kind: x.id, value: +on}); App.setNotice(x.id, on); }); t.disabled = !n.allowed; s.append(t);
    }
    s.append(btn("soft","Sounds and more in phone settings", () => App.noticeSettings()), btn(n.allowed ? "big" : "link","Done", dismiss));
  });
}
/* The app calls this when an answer or a change in the phone's settings comes back. */
window.onNotices = () => { if (modalKind === "notices") notices(); };
$("privacyBtn").onclick = () => { Report.event("privacy_open"); App.privacy(); };
const mode = (icon, title, text, f, cls = "") => { const b = btn("mode " + cls, null, f); const w = el("span"); w.append(el("b","",title), el("small","",text)); b.innerHTML = svg(icon); b.append(w); return b; };
function chooseHow(game) {
  Report.screen("ways_to_play"); Report.event("pick_game", {game});
  sheet("info", s => {
    s.append(el("h2","",GAMES[game].name));
    s.append(mode('<path d="M12 5a11 11 0 0 1 8.500 4l-2 1.700a8.400 8.400 0 0 0-13 0L3.500 9A11 11 0 0 1 12 5zm0 5a6 6 0 0 1 4.600 2.200l-2 1.700a3.400 3.400 0 0 0-5.200 0l-2-1.700A6 6 0 0 1 12 10z"/><circle cx="12" cy="17.500" r="2.200"/>',"Play with friends","Each person on their own phone", () => { if (window.App && App.hosting) App.hosting(); openTable(game, {}); }));
    s.append(mode('<rect x="1" y="2" width="11" height="20" rx="2.500"/><path d="M14.500 9.800h3.500V6.200L23.500 12 18 17.800v-3.600h-3.500z"/>',"Pass and play","2 to 4 people on this phone", () => passSetup(game)));
    s.append(mode('<path d="M11 2h2v3h4a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3h4zM8.500 9.500a1.800 1.800 0 1 0 .01 0zm7 0a1.800 1.800 0 1 0 .01 0zM8 15v1.500h8V15zM1.500 10h1.500v5H1.500zm19.500 0h1.500v5H21z"/>',"Practice with bots","You and 1 to 3 bots", () => soloSetup(game)));
    s.append(btn("link","How to play", () => how(game)));
  });
}
/* Pass and play, and practice, are set up the same way: how many play, and who they are. */
function passSetup(game) {
  Report.screen("pass_and_play_setup");
  const saved = store.json("pass"), people = saved.people || [];
  while (people.length < 4) { const i = people.length; people.push({name: i ? "" : me.name, face: i ? (me.face + i * 3) % FACE.length : me.face}); }
  playersSheet(game, "Pass and play", saved.n || 2, people, i => "Player " + (i+1), {
    save: n => store.set("pass", JSON.stringify({n, people})),
    start: list => openTable(game, {people:list}),
    rules: () => houseRules(game, () => passSetup(game))
  });
}
const BOTS = ["Asha","Kabir","Mira"];
function soloSetup(game) {
  Report.screen("bots_setup");
  const saved = store.json("solo"), bots = saved.bots || BOTS.map((name,i) => ({name, face:(me.face + (i+1) * 3) % FACE.length}));
  playersSheet(game, "Practice with bots", saved.n || 2, [me, ...bots], i => i ? BOTS[i-1] : "Your name", {
    bots: true,
    save: n => { saveMe(); store.set("solo", JSON.stringify({n, bots})); },
    start: list => openTable(game, {bots:list.slice(1)}),
    rules: () => houseRules(game, () => soloSetup(game), true)
  });
}
function playersSheet(game, title, n, people, fallback, how) {
  const g = GAMES[game];
  sheet("info", s => {
    s.append(el("h2","",title));
    const seg = el("div","seg count3"), list = el("div","people");
    const draw = () => {
      seg.textContent = ""; for (const k of [2,3,4]) { const b = btn("", k + " players", () => { n = k; draw(); }); b.setAttribute("aria-pressed", n === k); seg.append(b); }
      list.textContent = "";
      for (let i = 0; i < n; i++) {
        const p = people[i], row = el("div","person"), f = btn("av", FACE[p.face], () => { p.face = (p.face + 1) % FACE.length; f.textContent = FACE[p.face]; }); f.setAttribute("aria-label", `Change face of player ${i+1}`);
        if (g.colour) f.style.setProperty("--pc", `var(--${how.bots ? swapped(g.colour(i, n), g.colour(0, n)) : g.colour(i, n)})`);
        const inp = el("input"); inp.maxLength = 14; inp.value = p.name; inp.placeholder = fallback(i); inp.setAttribute("aria-label","Name of player " + (i+1)); inp.oninput = () => { p.name = inp.value; };
        row.append(f, inp); if (how.bots && i) row.append(el("small","","Bot")); list.append(row);
      }
    };
    draw(); s.append(seg, list); if (how.bots && g.colour) s.append(colourRow(draw, g.colour(0, n)));
    s.append(btn("big","Start", () => {
      if (how.bots) { me.name = me.name.trim(); if (!me.name) { list.querySelector("input").focus(); return toast("Type your name first"); } }
      how.save(n); how.start(people.slice(0, n).map((p,i) => ({name: p.name.trim() || fallback(i), face: p.face})));
    }), btn("link","House rules", () => { how.save(n); how.rules(); }));
  });
}
function openTable(game, how) {
  closeModal(); opening = {game, ...how};
  if (how.people && !me.name) { me.name = how.people[0].name; saveMe(); }
  const go = () => { if (ws && ws.readyState === 1) { sayName = me.name; hello(); } else { sayName = me.name; connect(); } };
  if (me.name) go(); else profile("Continue", go);
}
/* Finding tables nearby is the app's job; it reports back through onTables. */
let tablesBox = null;
$("joinBtn").onclick = () => { if (me.name) findTables(); else profile("Continue", () => { showHome(); findTables(); }); };
let searching = 0; // when the search began, until it finds a table
function findTables() {
  Report.screen("find_table"); Report.event("table_search"); searching = Date.now();
  sheet("find", s => {
    s.append(el("h2","","Join a friend's table"), el("p","mid","Connect to your friend's hotspot or the same Wi-Fi. Their table shows up here."));
    tablesBox = el("div","tables"); s.append(tablesBox); window.onTables([]);
    const f = el("form","addr"), i = el("input"); i.placeholder = "Or type the address"; i.setAttribute("aria-label","Table address"); i.inputMode = "url"; i.autocomplete = "off"; i.autocapitalize = "off";
    const b = el("button","soft","Join"); f.append(i, b); s.append(f);
    f.onsubmit = e => { e.preventDefault(); const a = i.value.trim().replace(/^https?:\/\//,"").replace(/\/.*$/,""); if (!/^[\w.-]+(:\d+)?$/.test(a)) return toast("Type the address shown on your friend's phone, like 192.168.43.1:8080"); Report.event("join_table", {from: "typed"}); App.join("http://" + (a.includes(":") ? a : a + ":8080"), me.name, me.face, me.colour); };
  });
  App.find();
}
window.onTables = list => {
  if (!tablesBox || modalKind !== "find") return; tablesBox.textContent = "";
  if (list.length && searching) { Report.event("table_found", {seconds: since(searching), tables: list.length}); searching = 0; }
  for (const t of list) { const g = GAMES[t.game]; tablesBox.append(btn("row", null, () => { Report.event("join_table", {from: "list"}); App.join(t.url, me.name, me.face, me.colour); })); const r = tablesBox.lastChild; const n = el("div","name",t.host + "'s table"); n.append(el("small","",`${g ? g.name : "Game"}, ${t.players} of ${t.max} seated`)); r.append(n, el("b","","Join")); }
  if (!list.length) tablesBox.append(el("p","mid looking","Looking for tables…"));
};

/* ---- small feedback ---- */
let toastT;
function toast(t) { const e = $("toast"); e.textContent = t; e.hidden = false; clearTimeout(toastT); toastT = setTimeout(() => e.hidden = true, 2400); }
let sayT;
function say(t) { const e = $("say"); e.textContent = t; e.hidden = false; clearTimeout(sayT); sayT = setTimeout(() => e.hidden = true, 3600); }
const calm = matchMedia("(prefers-reduced-motion:reduce)").matches;
function shout(t) { if ($("shout")) $("shout").remove(); const e = el("div", "", t); e.id = "shout"; document.body.append(e);
  e.animate([{transform:"scale(.4) rotate(-6deg)",opacity:0},{transform:"scale(1.08) rotate(-3deg)",opacity:1,offset:.25},{transform:"scale(1) rotate(-3deg)",opacity:1,offset:.75},{transform:"scale(1) rotate(-3deg)",opacity:0}], 1300).onfinish = () => e.remove(); }
function confetti() {
  if (calm) return;
  for (let i = 0; i < 46; i++) { const k = "RYGB"[i%4], e = el("div","conf"); e.innerHTML = shape(k); e.style.color = `var(--${k})`; e.style.left = Math.random()*100 + "%"; document.body.append(e);
    e.animate([{transform:"translateY(-10vh) rotate(0)"},{transform:`translate(${Math.random()*120-60}px,110vh) rotate(${Math.random()*900-450}deg)`}], {duration:1800+Math.random()*1600, delay:Math.random()*500, easing:"cubic-bezier(.3,.2,.7,1)", fill:"backwards"}).onfinish = () => e.remove(); }
}
let ac, muted = store.get("muted") === "1";
function setMuted(m) { muted = m; store.set("muted", m ? "1" : "0"); Report.setting("sound", !m); }
document.addEventListener("pointerdown", () => { if (!ac) try { ac = new (window.AudioContext || window.webkitAudioContext)(); } catch {} if (ac && ac.state === "suspended") ac.resume(); });
function beep(notes, type="triangle", vol=.12) {
  if (muted || !ac || ac.state !== "running") return;
  notes.forEach((f,i) => { const o = ac.createOscillator(), g = ac.createGain(), t = ac.currentTime + i*.09; o.type = type; o.frequency.value = f;
    g.gain.setValueAtTime(vol, t); g.gain.exponentialRampToValueAtTime(.001, t+.16); o.connect(g).connect(ac.destination); o.start(t); o.stop(t+.17); });
}
/* Vibration: a tick for each tap, and a pattern for what happens to you. iPhone browsers have none. */
let still = store.get("still") === "1";
function setStill(v) { still = v; store.set("still", v ? "1" : "0"); Report.setting("vibration", !v); }
const buzz = p => { if (!still && navigator.vibrate) try { navigator.vibrate(p); } catch {} };
const TICK = 12;
document.addEventListener("click", e => { if (e.target.closest("button,[role=button]")) buzz(TICK); }, true);
/* In pass and play everyone feels the same phone. */
const feels = id => S.local || id === S.you;
function refuseTap(t) { toast(t); buzz([25,50,25]); }

/* ---- state ---- */
const P = id => S.players.find(p => p.id === id) || {name:"Someone", face:0};
/* In pass and play "you" is whoever holds the phone, so everyone goes by name. */
const isYou = id => !S.local && id === S.you;
const who = id => isYou(id) ? "You" : P(id).name;
const myTurn = () => S.phase === "playing" && S.turn === S.you;
let turnKey = "";
function update(m) {
  const old = S; S = m; stayAwake(); Report.follow(m, old);
  if (opening && m.phase === "lobby") {
    const o = opening; opening = null; if (!o.bots && !o.people) Report.open(o.game);
    send({t:"game", game:o.game}); send({t:"rules", ...store.json("rules." + o.game)}); send({t:"hints", on:store.get("hints") === "1"}); if (o.bots) send({t:"solo", bots:o.bots}); if (o.people) send({t:"local", people:o.people});
    hideLobbyUntil = o.bots || o.people ? Date.now() + 1500 : 0;
  }
  opening = null;
  if (m.phase === "lobby") { document.body.removeAttribute("data-s"); closeModal("over"); turnKey = ""; if (Date.now() > hideLobbyUntil) { renderLobby(); show("lobby"); } return; }
  hideLobbyUntil = 0;
  const g = GAMES[m.game], fresh = !old || old.round !== m.round || old.game !== m.game || old.phase === "lobby";
  if (fresh) closeModal("over");
  if (fresh && old && m.phase === "playing") shout(isYou(m.turn) ? "You go first" : `${P(m.turn).name} goes first`);
  show("game"); for (const id in GAMES) $(id).hidden = id !== m.game;
  $("rnd").textContent = m.local ? "Pass and play" : m.solo ? "Practice" : m.rules.target ? `Round ${m.round}, first to ${m.rules.target}` : `Round ${m.round}`;
  clock(m);
  const key = m.phase === "playing" && m.turn === m.you ? "me" + m.round : "";
  const done = g.update(m, old, fresh); // resolves when the screen has caught up with the move
  Promise.resolve(done).then(() => {
    if (S !== m && !(S && S.phase === m.phase && S.round === m.round)) return;
    if (key && key !== turnKey) { beep([520,780]); buzz(60); }
    turnKey = key;
    if (m.phase === "over" && (!old || old.phase !== "over")) {
      if (old && old.phase === "playing" && m.order.includes(m.you) && !m.local) record(m);
      if (m.winner === m.you) confetti();
      setTimeout(() => S && S.phase === "over" && !modalKind && results(), old ? 1300 : 0);
    } else if (m.phase === "over" && modalKind === "over") results();
  });
}
let hideLobbyUntil = 0;
function record(m) { const r = store.json("record"), x = r[m.game] || {p:0,w:0}; x.p++; if (m.winner === m.you) x.w++; r[m.game] = x; store.set("record", JSON.stringify(r)); }
let clockAnim;
function clock(m) {
  $("reactBtn").hidden = !!m.local; $("endBtn").textContent = m.host ? "End" : "Leave";
  const c = $("clock"); if (clockAnim) clockAnim.cancel(); c.hidden = m.left == null; if (c.hidden) return;
  const total = m.rules.timer * 1000; clockAnim = c.animate([{transform:`scaleX(${m.left/total})`},{transform:"scaleX(0)"}], {duration:Math.max(1,m.left), fill:"forwards"});
}

/* ---- lobby ---- */
let urlIx = 0;
const hotspot = () => { Report.event("hotspot_settings"); App.hotspot(); };
function inviteBox(box) {
  box.textContent = "";
  if (!S.urls.length) {
    box.append(el("div","url", S.host ? "Turn on your hotspot" : "Looking for the network"), el("p","", "Or connect to Wi-Fi. The code for your friends appears here by itself."));
    if (window.App) box.append(btn("soft","Open hotspot settings", hotspot));
    return;
  }
  const u = S.urls[urlIx % S.urls.length];
  const i = el("img"); i.alt = "QR code to join"; i.src = "/qr.svg?u=" + encodeURIComponent(u); box.append(i);
  box.append(el("div","url", u.replace("http://","")), el("p","", "Friends join this phone's hotspot or the same Wi-Fi, then scan this with their camera."));
  if (S.urls.length > 1) box.append(btn("link","Page won't open? Try another address", () => { Report.event("other_address"); urlIx++; inviteBox(box); }));
  else box.append(el("p","", "Page won't open? Turn off mobile data on that phone."));
  if (window.App && S.host) box.append(btn("soft","Hotspot settings", hotspot));
}
// Any tap brings back a player the table marked as away.
document.addEventListener("pointerdown", () => { if (S && !stopped && !P(S.you).on) send({t:"here"}); });
const awayText = p => ({hidden:"Stepped away", closed:"Left the page", lost:"No connection"})[p.why] || "Away";
const avatar = p => el("div", "av" + (p.on ? "" : " off"), FACE[p.face] || FACE[0]);
let inviteKey = "";
const LEVEL = {0:"easy", 1:"normal", 2:"sharp"};
function ruleSummary() {
  const g = GAMES[S.game], r = S.rules, on = g.options.map(o => o.on ? r[o.key] && o.short : o.say(r[o.key])).filter(Boolean);
  if (S.hints && !g.luck) on.push("move hints");
  if (r.timer) on.push(r.timer + " seconds a turn");
  if (!g.luck && S.players.some(p => p.bot)) on.push(LEVEL[r.level] + " bots");
  return on.join(", ");
}
function renderLobby() {
  const key = S.urls.join() + S.host;
  if (key !== inviteKey) { inviteKey = key; inviteBox($("invite")); }
  $("lobbyh").textContent = GAMES[S.game].name; $("howBtn").onclick = () => how(S.game);
  const box = $("seats"); box.textContent = ""; box.style.order = S.host ? 0 : -1;
  for (const p of S.players) {
    const mine = p.id === S.you, s = el(mine ? "button" : "div","seat"); if (mine) { s.onclick = editMe; s.setAttribute("aria-label","Change your name and face"); }
    s.append(avatar(p), el("div","name", mine ? "You" : p.name));
    s.append(el("small","", !p.on ? awayText(p) : p.bot ? "Bot" : p.score ? p.score + (p.score === 1 ? " point" : " points") : p.host ? "Host" : "Ready"));
    if (S.host && !p.host) { const x = btn("x","✕", () => send({t:"remove",id:p.id})); x.setAttribute("aria-label","Remove " + p.name); s.append(x); }
    box.append(s);
  }
  if (S.players.length > S.plays) box.append(el("p","watch",`${S.plays} play at a time. The others watch and play next.`));
  else if (S.players.length < S.max) box.append(S.host ? btn("seat empty","+ Add a bot", () => { Report.event("add_bot", {game: S.game}); send({t:"addBot"}); }) : el("div","seat empty","Open seat"));
  const rr = $("rulesRow"); rr.textContent = ""; const w = el("span"); w.append(el("b","","House rules"), el("small","",ruleSummary() || "Standard rules")); rr.append(w); if (S.host) rr.append(el("u","","Change"));
  const cr = $("colourRow"); cr.hidden = !GAMES[S.game].colour; cr.replaceChildren(colourRow(() => {}));
  rr.disabled = !S.host; rr.onclick = () => houseRules(S.game);
  const f = $("lfoot"), n = S.players.length; f.textContent = "";
  if (S.host) {
    const b = btn("big", n < 2 ? "Waiting for players" : `Start with ${Math.min(n, S.plays)} players`, () => send({t:"start"})); b.disabled = n < 2; f.append(b);
    const r = el("div","pair"); r.append(btn("link","Change game", changeGame), btn("link","Close the table", endSheet)); f.append(r);
  } else { f.append(el("p","", `Waiting for ${hostName()} to start`), btn("link","Leave the table", endSheet)); }
}
const hostName = () => (S.players.find(p => p.host) || {name:"the host"}).name;
function setGame(id) { Report.event("change_game", {from: S.game, game: id}); send({t:"game", game:id}); send({t:"rules", ...store.json("rules." + id)}); }
function changeGame() {
  sheet("info", s => { s.append(el("h2","","Change game")); for (const id in GAMES) s.append(btn(id === S.game ? "big" : "soft", GAMES[id].name, () => { closeModal(); if (id !== S.game) setGame(id); }));
    if (S.players.some(p => p.score)) s.append(el("p","mid","Scores start again when you change the game.")); });
}
const icons = {
  again:'<path d="M12 4a8 8 0 1 1-7.700 5.800l2.900.8A5 5 0 1 0 12 7v3.500L6.500 5.700 12 1z"/>',
  table:'<path d="M3 5h11v3H3zm15 0h3v3h-3zM3 10.500h3v3H3zm7 0h11v3H10zM3 16h11v3H3zm15 0h3v3h-3z"/>',
  stop:'<path d="M3 3h10v3H6v12h7v3H3zm12.500 3.500L21.500 12l-6 5.500V14H9v-4h6.500z"/>'};
/* One place to stop, for every game and way to play: the End button and the phone's back button all lead here. */
function endSheet() {
  const lobby = S.phase === "lobby", over = S.phase === "over", others = S.players.filter(p => !p.bot).length > 1;
  if (lobby && S.host && !others) return send({t:"close"});
  const pick = o => () => { closeModal(); send(o); };
  sheet("end", s => {
    s.append(el("h2","", !S.host ? "Leave the table?" : lobby ? "Close the table?" : over ? "Finished playing?" : "End this game?"));
    if (!S.host) {
      s.append(el("p","mid", lobby || over ? "You can come back while the table is open." : "A bot plays your turns. You can come back while the table is open."),
        btn("big", lobby || over ? "Stay" : "Keep playing", dismiss), mode(icons.stop, "Leave the table", "The others carry on", leaveTable, "stop"));
      return;
    }
    s.append(btn("big", lobby ? "Keep it open" : over ? "Back to the results" : "Keep playing", dismiss));
    if (!lobby && !over) s.append(mode(icons.again, "Start over", "Same players, new game", pick({t:"start", stop:true})));
    if (!lobby && !S.solo) s.append(mode(icons.table, "Back to the table", "Change the game, rules or players", pick({t:"lobby", stop:true})));
    s.append(mode(icons.stop, S.solo ? "End and go home" : "Close the table", S.solo ? (over ? "Pick another game" : "This game won't be saved") : "The game ends for everyone", pick({t:"close"}), "stop"));
  });
}
function leaveTable() { closeModal(); if (inApp && (!ws || ws.readyState !== 1)) goHome(); else send({t:"leave"}); }
$("endBtn").onclick = endSheet;
/* Works in the lobby, and before a game from the saved choices. `back` is where Done leads. */
/* [back] is the setup sheet it was opened from, before there is a table. */
function houseRules(game, back, bots) {
  const g = GAMES[game], r = S ? {...S.rules} : {timer:20, level:1, ...g.standard, ...store.json("rules." + game)};
  Report.screen("house_rules");
  const save = key => { Report.event("change_rule", {game, rule: key, value: +r[key]}); store.set("rules." + game, JSON.stringify(r)); if (S) send({t:"rules", ...r}); };
  sheet("info", s => {
    s.append(el("h2","","House rules"));
    const choice = (title, key, list) => { const w = el("div","opt"); w.append(el("b","",title)); const seg = el("div","seg");
      const draw = () => { seg.textContent = ""; for (const [v,t] of list) { const b = btn("", t, () => { r[key] = v; draw(); save(key); }); b.setAttribute("aria-pressed", r[key] === v); seg.append(b); } }; draw(); w.append(seg); s.append(w); };
    for (const o of g.options) if (o.on) s.append(toggle(o.title, o.on, !!r[o.key], on => { r[o.key] = on; save(o.key); }));
    else choice(o.title, o.key, o.list);
    if (!g.luck) s.append(hintsToggle());
    if (!back || bots) choice("Time for each turn","timer",[[0,"No limit"],[20,"20 sec"],[40,"40 sec"]]);
    if ((!back || bots) && !g.luck) choice("Bots","level",[[0,"Easy"],[1,"Normal"],[2,"Sharp"]]);
    s.append(btn("big","Done", () => back ? back() : closeModal()));
  });
}

/* ---- sheets ---- */
let modalKind = "";
function closeModal(kind) { if (kind && kind !== modalKind) return; if (modalKind) Report.closed(); if (modalKind === "find" && window.App) App.stopFind(); $("modal").textContent = ""; modalKind = ""; }
function sheet(kind, fill, lock) {
  closeModal(); modalKind = kind;
  const v = el("div","veil"), s = el("div","sheet"); s.setAttribute("role","dialog"); fill(s); v.append(s);
  if (!lock) v.onclick = e => { if (e.target === v) dismiss(); };
  $("modal").append(v);
}
function dismiss() { closeModal(); if (S && S.phase === "over") results(); else if (S && S.game === "cards" && S.phase === "playing" && $("hand").classList.contains("shut")) handOver(); }
function how(game) {
  Report.screen("how_to_play"); Report.event("read_rules", {game});
  sheet("info", s => { s.append(el("h2","",`How to play ${GAMES[game].name}`)); const u = el("ul"); for (const t of GAMES[game].how) u.append(el("li","",t)); s.append(u, btn("big","Got it", dismiss)); });
}
$("menuBtn").onclick = menu;
function menu() {
  Report.screen("menu");
  sheet("menu", s => {
    s.append(el("h2","","Menu"), btn("soft","How to play", () => how(S.game)));
    if (!S.solo) s.append(btn("soft","Invite friends", () => sheet("info", x => { Report.screen("invite"); x.append(el("h2","","Invite friends")); const i = el("div","invite"); inviteBox(i); x.append(i, el("p","mid","Anyone who joins now plays from the next round."), btn("big","Done", dismiss)); })));
    s.append(btn("soft","Settings", settings));
    if (S.host && !S.local) for (const p of S.players) if (!p.bot && !p.host) s.append(btn("soft",`Let a bot play for ${p.name}`, () => { closeModal(); send({t:"remove", id:p.id}); }));
    s.append(btn("big","Back to the game", dismiss));
  });
}
function results() {
  const g = GAMES[S.game]; Report.screen("results");
  sheet("over", s => {
    s.append(el("h2","", S.champ ? `${who(S.champ)} ${isYou(S.champ) ? "win" : "wins"} the match!` : !S.winner ? "It's a draw!" : `${who(S.winner)} ${isYou(S.winner) ? "win" : "wins"}!`));
    for (const p of S.players.slice().sort((a,b) => g.rank(b) - g.rank(a))) {
      const w = p.id === S.winner, r = el("div","row" + (w ? " win" : "")); r.append(avatar(p));
      const n = el("div","name", who(p.id)); g.leftover(p, n);
      const t = el("div","pts", p.score); t.append(el("small","", w && S.gained > 1 ? `+${S.gained} this round` : g.unit(p))); r.append(n,t); s.append(r);
    }
    if (g.proof) s.append(btn("link", g.proof.button, () => sheet("info", x => { Report.screen("dice_rolls"); x.append(el("h2","",g.proof.button)); g.proof.fill(x); x.append(btn("big","Done", dismiss)); })));
    if (S.host) { s.append(btn("big", S.champ ? "New match" : "Play again", () => send({t:"start"}))); s.append(S.solo ? btn("soft","Back to the home screen", () => send({t:"close"})) : btn("soft","Change game or rules", () => send({t:"lobby"})), ...(S.solo ? [] : [btn("link","Close the table", endSheet)])); }
    else s.append(el("p","mid",`Waiting for ${hostName()} to start the next round`), btn("link","Leave the table", endSheet));
  }, true);
}

/* ---- reactions ---- */
$("reactBtn").onclick = () => sheet("info", s => { const g = el("div","reacts"); REACT.forEach((r,i) => g.append(btn("", r, () => { closeModal(); Report.event("send_reaction", {reaction: i + 1}); send({t:"react", e:i}); if (S.phase === "over") results(); }))); s.append(g); });
function floatReaction(m) {
  if (!S || $("game").hidden) return;
  const at = GAMES[S.game].spot(m.id), e = el("div","pop"); e.append(el("span","",REACT[m.e]), el("small","",who(m.id)));
  e.style.left = Math.max(40, Math.min(innerWidth - 40, at.left + at.width/2)) + "px"; e.style.top = at.top + at.height/2 + "px"; document.body.append(e);
  e.animate([{transform:"translate(-50%,-50%) scale(.3)",opacity:0},{transform:"translate(-50%,-60%) scale(1.15)",opacity:1,offset:.15},{transform:"translate(-50%,-70%) scale(1)",opacity:1,offset:.75},{transform:"translate(-50%,-140%) scale(1)",opacity:0}], 2200).onfinish = () => e.remove(); beep([700,900], "sine", .06);
}

/* The app's back button. Answers "done" when the page handled it, "exit" at the home screen, or "ask" to let the app ask. */
window.onBack = () => {
  if (modalKind && modalKind !== "over" && modalKind !== "pass") { dismiss(); return "done"; }
  if (!$("home").hidden) return "exit";
  if (!$("join").hidden) { if (secret) { opening = null; showHome(); } else goHome(); return "done"; }
  if (S) { endSheet(); return "done"; }
  if (inApp) { goHome(); return "done"; }
  return secret ? "exit" : "ask";
};

function boot() {
  [{s:"R",k:"7"},{s:"Y",k:"rev"},{s:"G",k:"+2"},{s:"B",k:"3"}].forEach(c => $("fan").append(card(c)));
  if (secret) showHome();
  connect(); // picks up a game already in progress; otherwise the server asks for a name
}
