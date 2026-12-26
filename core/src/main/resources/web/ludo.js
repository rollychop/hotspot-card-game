"use strict";
/* Ludo. The board is turned so that your own corner is always at the bottom left. */
const LCOL = ["R","G","Y","B"];
const LSTEP = [[6,13],[6,12],[6,11],[6,10],[6,9],[5,8],[4,8],[3,8],[2,8],[1,8],[0,8],[0,7],[0,6]];
const turned = ([x,y], n) => { for (let i = 0; i < n; i++) [x,y] = [14-y, x]; return [x,y]; };
const YARD = [[1.6,10.6],[3.4,10.6],[1.6,12.4],[3.4,12.4]];
/* Middle of a square, for a corner seen at `view` (0 bottom left, then clockwise). */
function spotOf(view, place, token) {
  if (place < 0) return turned(YARD[token], view);
  if (place === 56) return turned([7 + (token - 1.5) * .62, 8.05], view);
  if (place > 50) return turned([7, 13 - (place - 51)], view);
  return turned(LSTEP[place % 13], (view + Math.floor(place / 13)) % 4);
}
const viewOf = slot => { if (S.local) return slot; const m = S.players.find(p => p.id === S.you); return (slot - (m && m.slot != null ? m.slot : 0) + 4) % 4; };

/* ---- light 3D. The board lies on a table seen slightly from the front; `see` turns a board point into a screen point. ---- */
const C = k => `var(--${k})`;
const TILT = .42, FAR = 50;
function see(x, y, z = 0) {
  const v = y - 7.5, s = FAR / (FAR - v * Math.sin(TILT) - z * Math.cos(TILT));
  return [7.5 + (x - 7.5) * s, 7.5 + (v * Math.cos(TILT) - z * Math.sin(TILT)) * s, s];
}
const pts = (list, z) => list.map(([x,y]) => see(x, y, z).slice(0,2).map(n => n.toFixed(3)).join(" ")).join("L");
const box4 = (x,y,w,h) => [[x,y],[x+w,y],[x+w,y+h],[x,y+h]];
/* A flat shape at height z. The matching stroke rounds its corners. */
const flat = (list, z, fill, round = .16, more = "") => `<path d="M${pts(list, z)}z" fill="${fill}" stroke="${fill}" stroke-width="${round*2}" stroke-linejoin="round" ${more}/>`;
/* The same shape with thickness, from z0 up to z1. */
function slab(x, y, w, h, z0, z1, top, side, round) {
  const q = box4(x+round, y+round, w-round*2, h-round*2); let o = "";
  for (let z = z0; z < z1; z += .16) o += flat(q, z, side, round);
  return o + flat(q, z1, top, round);
}
const TONE = {R:["#ff8d80","#e4463f","#a3241f"], G:["#5fdba0","#23a067","#10693f"], Y:["#ffe07f","#f2b21d","#a87200"], B:["#86bcff","#2f7de0","#174d99"]};
const DEFS = "<defs>" + LCOL.map(k => { const [a,b,c] = TONE[k]; return `<radialGradient id="ball${k}" cx=".36" cy=".3" r=".75"><stop offset="0" stop-color="${a}"/><stop offset=".5" stop-color="${b}"/><stop offset="1" stop-color="${c}"/></radialGradient><linearGradient id="body${k}"><stop offset="0" stop-color="${b}"/><stop offset=".32" stop-color="${a}"/><stop offset=".6" stop-color="${b}"/><stop offset="1" stop-color="${c}"/></linearGradient>`; }).join("") + "</defs>";
/* Kept in one place that is never hidden: a gradient inside a hidden element does not paint. */
document.body.insertAdjacentHTML("beforeend", `<svg width="0" height="0" style="position:absolute" aria-hidden="true">${DEFS}</svg>`);
/* A standing pawn. Its foot is at 0,0 and a board square is 1 wide. */
const pawn = k => `<path d="M-.38-.1C-.38.16.38.16.38-.1L.38-.17-.38-.17z" fill="${TONE[k][2]}"/><ellipse cy="-.17" rx=".38" ry=".16" fill="url(#body${k})"/><path d="M-.29-.2C-.12-.36-.13-.55-.11-.72L.11-.72C.13-.55.12-.36.29-.2.2-.09-.2-.09-.29-.2z" fill="url(#body${k})"/><ellipse cy="-.7" rx=".2" ry=".07" fill="${TONE[k][2]}"/><circle cy="-.95" r=".31" fill="url(#ball${k})"/><g transform="translate(-.145 -1.075) scale(.0121)" fill="${k === "Y" ? "#3a2600" : "#fff6e4"}">${SHAPE[k]}</g>`;

let lt = null; // tokens on the board: key -> {g, place}
let boardKey = "";
function drawBoard() {
  const PAPER = "#fff6e4", LINE = "#cdbfa3";
  let h = slab(-.35, -.35, 15.7, 15.7, -1.1, -.06, PAPER, "#b7a684", .7);
  for (let v = 0; v < 4; v++) {
    const k = LCOL[(v - viewOf(0) + 4) % 4], [light, mid, dark] = TONE[k], q = p => turned(p, v);
    LSTEP.forEach((p,i) => {
      const [x,y] = q(p); h += flat(box4(x+.13, y+.13, .74, .74), 0, i === 0 ? mid : "#eaddc3", .08);
      if (i === 8) h += star(x+.5, y+.5, "none", "#a8977a");
      if (i === 0) h += arrow(x+.5, y+.5, v);
    });
    for (let i = 0; i < 5; i++) { const [x,y] = q([7,13-i]); h += flat(box4(x+.13, y+.13, .74, .74), 0, mid, .08); }
    const c = [[7.5,7.5], ...[[6.12,8.88],[8.88,8.88]].map(([x,y]) => { for (let i = 0; i < v; i++) [x,y] = [15-y, x]; return [x,y]; })];
    h += flat(c, 0, mid, .05);
    const [a,b] = q([2.5,11.5]);
    h += `<g class="yard${S.players.some(p => p.slot != null && viewOf(p.slot) === v) ? "" : " empty"}" data-v="${v}">` + slab(a-2.35, b-2.35, 5.7, 5.7, 0, .5, mid, dark, .75) + `<path class="glow" d="M${pts(box4(a-1.6, b-1.6, 4.2, 4.2), .5)}z" fill="none" stroke="#fff" stroke-width="1.75" stroke-linejoin="round"/>` + flat(box4(a-.95, b-.95, 2.9, 2.9), .5, PAPER, .62);
    for (const s of YARD) { const [x,y] = q(s), [X,Y,z] = see(x+.5, y+.5, .5); h += `<ellipse cx="${X}" cy="${Y}" rx="${.56*z}" ry="${.5*z}" fill="${light}" opacity=".55"/>`; }
    h += "</g>";
  }
  $("board").innerHTML = h + '<g id="aims"></g><g id="toks"></g>'; lt = new Map();
}
function star(x, y, fill, line) {
  const p = [...Array(10)].map((_,i) => { const a = i * Math.PI / 5 - Math.PI / 2, d = i % 2 ? .15 : .33; return [x + Math.cos(a)*d, y + Math.sin(a)*d]; });
  return `<path d="M${pts(p, 0)}z" fill="${fill}" stroke="${line}" stroke-width=".07" stroke-linejoin="round"/>`;
}
/* Shows which way a token leaves its start square. */
function arrow(x, y, v) {
  const p = [[-.2,.1],[0,-.18],[.2,.1]].map(([a,b]) => { for (let i = 0; i < v; i++) [a,b] = [-b,a]; return [x+a, y+b]; });
  return `<path d="M${pts(p, 0)}" fill="none" stroke="#fff6e4" stroke-width=".14" stroke-linecap="round" stroke-linejoin="round"/>`;
}
const NS = "http://www.w3.org/2000/svg";
function tokenEl(p, i) {
  const k = LCOL[p.slot], g = document.createElementNS(NS, "g"); g.classList.add("tok");
  g.innerHTML = `<ellipse class="halo" cy="-.02" rx=".6" ry=".5"/><ellipse class="shade" cx=".1" cy=".02" rx=".42" ry=".19" fill="#000" opacity=".28"/><g class="lift"><g class="bob">${pawn(k)}</g></g><rect x="-.62" y="-1.3" width="1.24" height="1.75" fill="transparent"/>`;
  g.onclick = () => tapToken(p.id, i); $("toks").append(g); return g;
}
const yardZ = place => place < 0 ? .5 : 0;
const poseAt = (x, y, z, size) => { const [X,Y,s] = see(x, y, z); return `translate(${X.toFixed(3)}px,${Y.toFixed(3)}px) scale(${(s*size).toFixed(3)})`; };
/* Where a token stands. Tokens sharing a square spread out and shrink a little so each stays visible. */
function poses() {
  const groups = {};
  for (const t of lt.values()) { const [x,y] = spotOf(viewOf(t.slot), t.place, t.i); t.x = x + .5; t.y = y + .5; (groups[x.toFixed(1) + "," + y.toFixed(1)] ||= []).push(t); }
  for (const g of Object.values(groups)) g.forEach((t,n) => {
    const many = g.length > 1, a = n / g.length * 2 * Math.PI + .3, home = t.place === 56;
    t.px = t.x + (many ? Math.cos(a)*.25 : 0); t.py = t.y + (many ? Math.sin(a)*.2 : 0) + .22; t.size = home ? .62 : many ? .84 : 1.12;
  });
}
function placeTokens() {
  poses();
  for (const t of lt.values()) t.g.style.transform = poseAt(t.px, t.py, yardZ(t.place), t.size);
  sortTokens();
}
/* Nearer pawns cover the ones behind them. */
function sortTokens() { const box = $("toks"), list = [...lt.values()].sort((a,b) => a.py - b.py); list.forEach((t,i) => { if (box.children[i] !== t.g) box.insertBefore(t.g, box.children[i] || null); }); }
/* One hop to the token's new place. */
function hop(t, ms, high = .55) {
  const before = t.g.style.transform; poses(); const after = poseAt(t.px, t.py, yardZ(t.place), t.size); t.g.style.transform = after; sortTokens();
  if (calm) return;
  t.g.animate([{transform:before},{transform:after}], {duration:ms, easing:"linear"});
  t.g.querySelector(".lift").animate([{transform:"translateY(0)"},{transform:`translateY(${-high}px)`},{transform:"translateY(0)"}], {duration:ms, easing:"ease-in-out"});
}
const wait = ms => new Promise(r => setTimeout(r, calm ? 0 : ms));

/* ---- dice: a real cube that travels to whoever's turn it is ---- */
const PIPS = {1:[4],2:[0,8],3:[0,4,8],4:[0,2,6,8],5:[0,2,4,6,8],6:[0,2,3,5,6,8]};
const TURN = {1:[0,0],2:[-90,0],3:[0,-90],4:[0,90],5:[90,0],6:[0,180]};
let spin = 0;
function makeDie() {
  const c = el("div","cube");
  for (let n = 1; n <= 6; n++) { const f = el("div","side s" + n); f.innerHTML = `<svg viewBox="0 0 30 30">${PIPS[n].map(i => `<circle cx="${7+i%3*8}" cy="${7+Math.floor(i/3)*8}" r="${n === 1 ? 4 : 2.9}"/>`).join("")}</svg>`; c.append(f); }
  const tilt = el("div","tilt"); tilt.append(c); $("die").textContent = ""; $("die").append(tilt);
}
function showDie(n, rolling) {
  if (!$("die").firstChild) makeDie();
  if (rolling) spin += 360;
  const [x,y] = TURN[n] || TURN[6], c = document.querySelector("#die .cube");
  c.style.transitionDuration = rolling && !calm ? "620ms" : "0ms"; c.style.transform = `rotateX(${x + spin}deg) rotateY(${y + spin * 2}deg)`;
}

/* ---- players: one panel at each corner of the board, in the player's colour ---- */
let turnShown = ""; // whose panel holds the dice
function ludoChips() {
  const at = {}; for (const id of S.order) { const p = P(id); if (p.slot != null) at[viewOf(p.slot)] = p; }
  const die = $("die"), was = die.isConnected && !$("game").hidden ? die.getBoundingClientRect() : null, moved = turnShown && turnShown !== S.turn;
  for (const [box, vs] of [[$("ltop"),[1,2]],[$("lbottom"),[0,3]]]) {
    if (box.contains(die)) $("lact").append(die); // keep the dice while the panels are redrawn
    box.textContent = "";
    for (const v of vs) {
      const p = at[v], c = el("div","corner" + v + " lchip"); box.append(c); if (!p) { c.classList.add("none"); continue; }
      const on = S.turn === p.id && S.phase === "playing", mine = on && myTurn(), k = LCOL[p.slot];
      c.dataset.id = p.id; c.dataset.k = k; c.style.setProperty("--pc", C(k)); c.style.setProperty("--pd", TONE[k][2]); c.classList.toggle("turn", on);
      const w = el("div","who"); w.append(el("div","name", who(p.id)), el("small","", !p.on ? "Away" : mine ? (S.choosing ? "Pick a token" : "Tap to roll") : on ? (S.choosing ? "Choosing" : "Rolling") : `${p.places.filter(x => x === 56).length} of ${S.goal} home`));
      if (on) c.append(die, w); else c.append(avatar(p), w);
    }
  }
  die.hidden = S.phase !== "playing";
  if (moved && was && was.width && !die.hidden && !calm) { const to = die.getBoundingClientRect(); die.animate([{transform:`translate(${was.left-to.left}px,${was.top-to.top}px)`},{transform:"none"}], {duration:380, easing:"cubic-bezier(.3,.8,.3,1)"}); }
  turnShown = S.turn;
}
function ludoStatus() {
  const mine = myTurn(), playing = S.phase === "playing", k = LCOL[P(S.phase === "over" ? S.winner : S.turn).slot] || "R";
  document.body.dataset.s = k;
  for (const y of document.querySelectorAll(".yard")) y.classList.toggle("on", playing && +y.dataset.v === viewOf(P(S.turn).slot));
  const st = $("lstatus"), name = P(S.turn).name;
  st.textContent = S.phase === "over" ? who(S.winner) + (isYou(S.winner) ? " win!" : " wins!")
    : mine && S.local ? (S.choosing ? `${name}, move a token ${S.die}` : `${name}, tap the dice`)
    : mine ? (S.choosing ? `Move a token ${S.die}` : "Your turn, tap the dice")
    : !S.order.includes(S.you) ? "You're watching and play next" : P(S.turn).on ? `${name}'s turn` : `${name} is away, a bot will move soon`;
  const d = $("die"); d.classList.toggle("go", mine && !S.choosing); d.disabled = !mine || S.choosing;
  const aims = $("aims"); let h = "";
  for (const t of lt.values()) {
    const can = mine && t.pid === S.you && S.moves.includes(t.i); t.g.classList.toggle("can", can);
    if (can) { const [x,y] = spotOf(viewOf(t.slot), t.place < 0 ? 0 : t.place + S.die, t.i), [X,Y,s] = see(x+.5, y+.5); h += `<ellipse cx="${X}" cy="${Y}" rx="${.42*s}" ry="${.37*s}" fill="${TONE[k][1]}" fill-opacity=".25" stroke="${TONE[k][2]}" stroke-width=".09" stroke-dasharray=".22 .14"/>`; }
  }
  aims.innerHTML = h;
}
function syncTokens() {
  for (const id of S.order) { const p = P(id); if (!p.places) continue; p.places.forEach((place,i) => { const key = id + i; let t = lt.get(key); if (!t) lt.set(key, t = {g:tokenEl(p,i), pid:id, slot:p.slot, i}); t.place = place; }); }
  placeTokens();
}
const note = t => { $("lstatus").textContent = t; };
/* Plays out what just happened, one step at a time. */
async function ludoPlay(ev) {
  $("aims").innerHTML = ""; for (const t of lt.values()) t.g.classList.remove("can");
  for (const e of ev) {
    const w = who(e.player), you = isYou(e.player), t = lt.get(e.player + e.token);
    if (e.type === "roll") {
      $("die").classList.remove("go"); beep([180,240,200,260], "square", .03); showDie(e.n, true); const cap = document.querySelector(".lchip.turn small"); if (cap) cap.textContent = "Rolling";
      if (!calm) $("die").querySelector(".tilt").animate([{transform:"translateY(0) rotateX(-22deg) rotateY(24deg)"},{transform:"translateY(-26px) rotateX(-22deg) rotateY(24deg)",offset:.4},{transform:"translateY(0) rotateX(-22deg) rotateY(24deg)"}], {duration:620, easing:"ease-in-out"});
      await wait(640); note(`${w} rolled ${e.n}`); if (cap) cap.textContent = `Rolled ${e.n}`; await wait(260);
    }
    if (e.type === "stuck") { note(`${w} rolled ${ev[0].n}, no move`); await wait(550); }
    if (e.type === "sixes") { note(`Three sixes in a row, ${you ? "you lose your" : w + " loses the"} turn`); await wait(900); }
    if (e.type === "move" && t) {
      if (e.from < 0) { t.place = 0; hop(t, 300, 1); beep([400,600]); await wait(320); }
      else for (let p = e.from + 1; p <= e.to; p++) { t.place = p; hop(t, 170); beep([320 + p*6], "sine", .1); await wait(180); }
    }
    if (e.type === "hit" && t) { t.place = -1; hop(t, 420, 2); beep([300,200,120], "sawtooth", .06); if (you) { shout("Sent back!"); buzz([80,50,80]); } note(`${w} ${you ? "go" : "goes"} back to the yard`); await wait(520); }
    if (e.type === "home") { shout(you ? "Home!" : `${w} is home!`); beep([523,659,784]); await wait(400); }
    if (e.type === "win") { shout(you ? "You win!" : w + " wins!"); beep(you ? [523,659,784,1046] : [392,330]); }
  }
}
function tapToken(pid, i) {
  if (!myTurn()) return;
  if (!S.choosing) return toast("Roll the dice first");
  // Rivals and stacked tokens can cover each other, so take any movable token on the same square.
  const hit = lt.get(pid + i), at = [...lt.values()].filter(t => t.pid === S.you && S.moves.includes(t.i));
  const t = at.find(t => t === hit) || at.find(t => Math.hypot(t.x - hit.x, t.y - hit.y) < .3);
  if (t) send({t:"move", token:t.i}); else if (pid === S.you) toast(`That token can't move ${S.die}`);
}
$("die").onclick = () => { $("die").disabled = true; send({t:"roll"}); };

let ludoQueue = Promise.resolve(), ludoWaiting = 0;
GAMES.ludo = {
  name: "Ludo", tagline: "Race your tokens home",
  art(box) { box.innerHTML = `<svg viewBox="-2.1 -1.75 4.2 4">${[["G",-.75,-.05,1.25],["B",.8,0,1.25],["R",-1.1,1.7,1.6],["Y",.95,1.75,1.6]].map(([k,x,y,z]) => `<g transform="translate(${x} ${y}) scale(${z})"><ellipse cx=".1" cy=".02" rx=".46" ry=".19" opacity=".3"/>${pawn(k)}</g>`).join("")}</svg>`; },
  colour: (i,n) => LCOL[n === 2 ? i * 2 : i],
  standard: {goal:1},
  options: [{key:"goal", title:"To win, bring home", list:[[1,"1 token"],[2,"2 tokens"],[4,"All 4"]], say: v => v === 4 ? "bring all 4 home" : `quick, bring ${v} home`}],
  how: ["Bring tokens home before anyone else: one in a quick game, all four in a full one. The host picks. Shorter games start with one token already out.",
    "Roll a six to bring a token out of your yard. A six also gives you another roll, but three in a row lose your turn.",
    "Land on a rival's token to send it back to its yard and roll again. Tokens on a star or a start square are safe.",
    "Go once around the board, then up your own colour. You need the exact number to get home, and getting home gives you another roll.",
    "When only one token can move, it moves by itself."],
  update(m, old, fresh) {
    const key = m.round + JSON.stringify(m.order) + (m.local || m.you);
    // A move may arrive while the last one is still playing out, so they queue. After a long gap, jump to the present.
    ludoWaiting++;
    return ludoQueue = ludoQueue.catch(() => {}).then(async () => {
      ludoWaiting--;
      if (S === null || S.game !== "ludo" || $("game").hidden) return;
      if (key !== boardKey || !lt) { boardKey = key; turnShown = ""; showDie(m.die || 6); drawBoard(); for (const p of S.players) if (p.places) p.places = p.places.slice(); syncTokens(); ludoChips(); ludoStatus(); }
      if (m.events.length && ludoWaiting < 3 && !document.hidden) await ludoPlay(m.events);
      if (S === null || S.game !== "ludo" || ludoWaiting) return;
      showDie(S.die || 6);
      syncTokens(); ludoChips(); ludoStatus();
    }).catch(e => { if (S) throw e; }); // the table closed while a token was still moving
  },
  rank: p => (S.winner === p.id ? 1e6 : 0) + (p.places ? p.places.reduce((a,b) => a + b, 0) : -9),
  refuse() { ludoStatus(); },
  leftover(p, box) { if (p.places) box.append(el("small","",`${p.places.filter(x => x === 56).length} of ${S.goal} home`)); },
  unit: p => p.wins === 1 ? "win" : "wins",
  spot(id) { const c = document.querySelector(`.lchip[data-id="${id}"]`); return (c || $("die")).getBoundingClientRect(); },
};
