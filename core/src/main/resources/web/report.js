"use strict";
/* Crash reports and play counts. Loads first, so it also hears about errors in the other scripts.
   Only the app's own page has App, so this does nothing in a friend's browser. The app decides what is sent, and only after a yes. */
const Report = {
  /* "none" when this build has no reporting, "ask" until the person chooses, then "on" or "off". */
  state: () => window.App && App.reports ? App.reports() : "none",
  choose: on => App.setReports(on),
  event(name, details = {}) { if (this.state() === "on") App.event(name, JSON.stringify(details)); },
  seen: new Set(),
  /* Each error once per page, so one that repeats can't flood the reports. */
  problem(error) {
    const text = String(error && error.message || error), stack = String(error && error.stack || ""), key = text + stack;
    if (this.state() === "none" || this.seen.has(key) || this.seen.size >= 8) return;
    this.seen.add(key); App.problem(error && error.name || "Error", text, stack);
  },
  /* Follows the host's game from start to end. */
  game: null,
  follow(m, old) {
    const playing = m && m.phase === "playing", was = old && old.phase === "playing", next = playing && old && (!was || old.round !== m.round || old.game !== m.game);
    if (was && this.game && (!playing || next)) {
      const over = m && m.phase === "over";
      this.event(over ? "game_finish" : "game_quit", {...this.game.about, seconds: Math.round((Date.now() - this.game.at) / 1000),
        ...(over && !m.local ? {result: !m.winner ? "draw" : m.winner === m.you ? "win" : "loss"} : {})});
      this.game = null;
    }
    if (next && m.host) {
      const bots = m.players.filter(p => p.bot).length;
      this.game = {at: Date.now(), about: {game: m.game, way: m.local ? "pass_and_play" : m.solo ? "bots" : "friends", people: m.players.length - bots, bots, hints: m.hints ? 1 : 0}};
      this.event("game_start", this.game.about);
    }
  },
};
addEventListener("error", e => { if (e.error || e.message) Report.problem(e.error || {message: e.message, stack: `at page (${e.filename}:${e.lineno}:${e.colno})`}); });
addEventListener("unhandledrejection", e => Report.problem(e.reason));
