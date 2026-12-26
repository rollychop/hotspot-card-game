"use strict";
/* What the board games share: a coloured panel for each player, one status line, and moves that play out one after another. */
const COL4 = ["R","G","Y","B"];
/* Builds the screen for a game and returns its board. `ratio` is width over height. */
function boardScreen(id, label, ratio = 1) {
  const s = el("div","play bplay"); s.id = id; s.hidden = true;
  s.innerHTML = `<div class="corners top"></div><div class="bbox" style="--ratio:${ratio}"><svg role="img" aria-label="${label}"></svg></div><div class="corners low"></div><div class="bstat" aria-live="polite"></div>`;
  $("say").before(s); return s.querySelector("svg");
}
/* g: colours, idle(p), doing(mine), prompt(name), draw(), play(events), sync() */
function boardGame(id, g) {
  const box = $(id), stat = box.querySelector(".bstat"), colours = g.colours || COL4;
  let key = "", queue = Promise.resolve(), waiting = 0, shown = "";
  const seat = slot => seatColour(slot, colours), k = pid => seat(P(pid).slot) || "R";
  const note = t => { stat.textContent = t; };
  function chips() {
    const at = {}, die = $("die"), dice = g.dice && S.phase === "playing";
    for (const pid of S.order) { const p = P(pid); if (p.slot != null) at[viewOf(p.slot)] = p; }
    const was = die.isConnected && !die.hidden ? die.getBoundingClientRect() : null, moved = shown && shown !== S.turn;
    if (g.dice) box.append(die); // keep the dice while the panels are redrawn
    for (const [side, vs] of [["top",[1,2]],["low",[0,3]]]) {
      const row = box.querySelector("." + side); row.textContent = "";
      for (const v of vs) {
        const p = at[v], c = el("div","corner" + v + " lchip"); row.append(c); if (!p) { c.classList.add("none"); continue; }
        const on = S.turn === p.id && S.phase === "playing", c4 = k(p.id);
        c.dataset.id = p.id; c.dataset.k = c4; c.style.setProperty("--pc", C(c4)); c.style.setProperty("--pd", TONE[c4][2]); c.classList.toggle("turn", on);
        const w = el("div","who"); w.append(el("div","name", who(p.id)), el("small","", !p.on ? awayText(p) : on ? g.doing(myTurn(), p) : g.idle(p)));
        if (on && dice) c.append(die, w); else { const a = avatar(p); if (g.badge) { a.append(el("i","shape")); a.lastChild.innerHTML = shape(c4); a.lastChild.style.color = TONE[c4][2]; } c.append(a, w); }
      }
    }
    if (g.dice) {
      die.hidden = !dice; die.classList.toggle("go", myTurn()); die.disabled = !myTurn();
      if (dice && moved && was && was.width && !calm) { const to = die.getBoundingClientRect(); die.animate([{transform:`translate(${was.left-to.left}px,${was.top-to.top}px)`},{transform:"none"}], {duration:380, easing:"cubic-bezier(.3,.8,.3,1)"}); }
    }
    shown = S.turn;
  }
  function status() {
    const over = S.phase === "over", p = P(S.turn); if (over && !S.winner) delete document.body.dataset.s; else document.body.dataset.s = k(over ? S.winner : S.turn);
    note(over ? (S.winner ? who(S.winner) + (isYou(S.winner) ? " win!" : " wins!") : "It's a draw!") : myTurn() ? g.prompt(S.local ? p.name : "")
      : !S.order.includes(S.you) ? "You're watching and play next" : p.on ? `${p.name}'s turn` : `${p.name} is away, a bot will move soon`);
  }
  const all = () => { g.sync(); chips(); status(); };
  Object.assign(g, {
    k, note, seat, colour: (i,n) => colours[n === 2 ? i * 2 : i],
    update(m, old, fresh) {
      const next = m.round + JSON.stringify(m.order) + (m.local || m.you) + me.colour;
      // A move may arrive while the last one is still playing out, so they queue. After a long gap, jump to the present.
      waiting++;
      return queue = queue.catch(() => {}).then(async () => {
        waiting--;
        if (!S || S.game !== id || box.hidden) return;
        const first = next !== key; if (first) { key = next; shown = ""; g.draw(m); g.start && g.start(m); }
        if (first) chips();
        if (m.events.length && !waiting && !document.hidden) {
          await g.play(m.events);
          const e = m.events.at(-1);
          if (e.type === "win") { shout(isYou(e.player) ? "You win!" : who(e.player) + " wins!"); beep(isYou(e.player) || S && S.local ? [523,659,784,1046] : [392,330]); if (S && feels(e.player)) buzz([60,60,60,60,200]); }
          if (e.type === "draw") { shout("It's a draw!"); beep([392,392]); }
        }
        if (!S || S.game !== id || waiting || S.phase === "lobby") return;
        all();
      }).catch(e => { if (S) throw e; }); // the table closed while a move was still playing out
    },
    refuse() { all(); },
    unit: p => p.wins === 1 ? "win" : "wins",
    spot(pid) { return (box.querySelector(`.lchip[data-id="${pid}"]`) || box).getBoundingClientRect(); },
  });
  GAMES[id] = g;
}
/* The place on a board that was tapped, in the board's own units. */
function tapped(svg, e) { const p = new DOMPoint(e.clientX, e.clientY).matrixTransform(svg.getScreenCTM().inverse()); return [p.x, p.y]; }
const svgEl = (tag, parent, html = "") => { const e = document.createElementNS(NS, tag); e.innerHTML = html; parent.append(e); return e; };
