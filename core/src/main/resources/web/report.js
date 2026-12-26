"use strict";
/* Crash reports and how the app is used. Loads first, so it also hears about errors in the other scripts.
   Only the app's own page has App, so this does nothing in a friend's browser. The app decides what is sent, and only after a yes. */
const since = t => Math.round((Date.now() - t) / 1000);
const Report = {
  /* "none" when this build has no reporting, "ask" until the person chooses, then "on" or "off". */
  state: () => window.App && App.reports ? App.reports() : "none",
  choose(on, from) { App.setReports(on); if (on) { this.event("reports_on", {from}); this.begin(); } },
  event(name, details = {}) { if (this.state() === "on") App.event(name, JSON.stringify(details)); },
  seen: new Set(),
  /* Each error once per page, so one that repeats can't flood the reports. */
  problem(error) {
    const text = String(error && error.message || error), stack = String(error && error.stack || ""), key = text + stack;
    if (this.state() === "none" || this.seen.has(key) || this.seen.size >= 8) return;
    this.seen.add(key); App.problem(error && error.name || "Error", text, stack);
  },
  /* Which screen is open. Sheets cover the screen in `base`, and closing one goes back to it. */
  base: "", at: "",
  screen(name) { if (name === this.at || this.state() !== "on") return; this.at = name; this.event("screen_view", {screen_name: name}); },
  under(name) { if (name === this.base) return; this.base = name; if (!modalKind) this.screen(name); },
  closed() { queueMicrotask(() => { if (!modalKind) this.screen(this.base); }); },
  setting(setting, value) { this.event("change_setting", {setting, value: +value}); this.about(); },
  /* Groups to compare players by, such as those who have a favourite game. */
  about() {
    if (this.state() !== "on") return;
    const c = store.json("counts"), top = o => Object.keys(o || {}).sort((a, b) => o[b] - o[a])[0] || "none", n = c.all || 0;
    App.about(JSON.stringify({games_finished: n < 1 ? "0" : n < 5 ? "1 to 4" : n < 20 ? "5 to 19" : n < 100 ? "20 to 99" : "100 or more",
      favourite_game: top(c.game), favourite_way: top(c.way), sound: muted ? "off" : "on", vibration: still ? "off" : "on", move_hints: store.get("hints") === "1" ? "on" : "off",
      ...(App.notices ? {notifications: JSON.parse(App.notices()).allowed ? "on" : "off"} : {}), ...(Update.about ? {app_source: Update.about.source} : {})}));
  },
  begin() { this.at = ""; this.screen(modalKind ? "settings" : this.base); this.about(); },
  finished({game, way}) {
    const c = store.json("counts"), add = (o = {}, k) => ({...o, [k]: (o[k] || 0) + 1});
    c.all = (c.all || 0) + 1; c.game = add(c.game, game); c.way = add(c.way, way); store.set("counts", JSON.stringify(c));
    if ([1,5,10,25,50,100,250,500].includes(c.all)) this.event("milestone", {games: c.all});
    this.about();
  },
  /* Follows the host's game from start to end. */
  game: null,
  follow(m, old) {
    const playing = m && m.phase === "playing", was = old && old.phase === "playing", next = playing && old && (!was || old.round !== m.round || old.game !== m.game);
    if (was && this.game && (!playing || next)) {
      const over = m && m.phase === "over";
      this.event(over ? "game_finish" : "game_quit", {...this.game.about, seconds: since(this.game.at),
        ...(!over ? {to: next ? "start_over" : m ? "table" : "home"} : m.local ? {} : {result: !m.winner ? "draw" : m.winner === m.you ? "win" : "loss"})});
      if (over) this.finished(this.game.about);
      this.game = null;
    }
    if (next && m.host) {
      const bots = m.players.filter(p => p.bot).length, rules = {};
      for (const k in m.rules) rules["rule_" + k.toLowerCase()] = +m.rules[k];
      this.game = {at: Date.now(), about: {game: m.game, way: m.local ? "pass_and_play" : m.solo ? "bots" : "friends", people: m.players.length - bots, bots, round: m.round, again: old.phase === "over" ? 1 : 0, hints: m.hints ? 1 : 0, ...rules}};
      this.event("game_start", this.game.about);
    }
    this.table(m, old);
  },
  /* How well a table with friends goes: counts and connections only, never who. */
  opened: 0, most: 0, away: new Map(),
  open(game) { this.opened = Date.now(); this.most = 1; this.away.clear(); this.event("table_open", {game}); },
  table(m, old) {
    if (!old || !old.host || old.solo || old.local) return;
    if (!m) { if (this.opened) this.event("table_close", {seconds: since(this.opened), people: this.most}); this.opened = 0; return; }
    if (m.solo || m.local) return;
    const friends = s => new Map(s.players.filter(p => !p.bot && !p.host).map(p => [p.id, p])), a = friends(old), b = friends(m), people = b.size + 1;
    this.most = Math.max(this.most, people);
    for (const [id, p] of b) {
      const q = a.get(id);
      if (!q) this.event("friend_joined", {people, phase: m.phase, ...(this.opened ? {seconds: since(this.opened)} : {})});
      else if (q.on && !p.on) { this.away.set(id, Date.now()); this.event("friend_away", {why: p.why || "unknown", phase: m.phase}); }
      else if (!q.on && p.on && this.away.has(id)) { this.event("friend_back", {seconds: since(this.away.get(id)), phase: m.phase}); this.away.delete(id); }
    }
    for (const id of a.keys()) if (!b.has(id)) this.event("friend_left", {people, phase: m.phase});
  },
};
addEventListener("error", e => { if (e.error || e.message) Report.problem(e.error || {message: e.message, stack: `at page (${e.filename}:${e.lineno}:${e.colno})`}); });
addEventListener("unhandledrejection", e => Report.problem(e.reason));
