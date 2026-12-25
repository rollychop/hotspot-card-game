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
const viewOf = slot => { const m = S.players.find(p => p.id === S.you); return (slot - (m && m.slot != null ? m.slot : 0) + 4) % 4; };
const STAR = "M0-.34.1-.11.35-.1.16.06.22.3 0 .16-.22.3-.16.06-.35-.1-.1-.11z";
const C = k => `var(--${k})`;
let lt = null; // tokens on the board: key -> {g, place}
let boardKey = "";

function drawBoard() {
  const cell = (x,y,fill) => `<rect x="${x+.03}" y="${y+.03}" width=".94" height=".94" rx=".16" fill="${fill}"/>`;
  let h = "";
  for (let v = 0; v < 4; v++) {
    const k = LCOL[(v - viewOf(0) + 4) % 4], q = p => turned(p, v);
    const [a,b] = q([2.5,11.5]);
    h += `<rect x="${a-2.45}" y="${b-2.45}" width="5.9" height="5.9" rx="1.1" fill="${C(k)}"/><rect x="${a-1.6}" y="${b-1.6}" width="4.2" height="4.2" rx=".9" fill="#1d172655"/>`;
    LSTEP.forEach((p,i) => { const [x,y] = q(p); h += cell(x, y, i === 0 ? C(k) : "var(--cream)"); if (i === 0 || i === 8) h += `<path transform="translate(${x+.5} ${y+.5})" d="${STAR}" fill="${i ? "#b8a88a" : "var(--cream)"}"/>`; });
    for (let i = 0; i < 5; i++) { const [x,y] = q([7,13-i]); h += cell(x, y, C(k)); }
    const [p1,p2] = [q([5.5,8.5]), q([8.5,8.5])];
    h += `<path d="M7.5 7.5L${p1[0]+.5} ${p1[1]+.5}L${p2[0]+.5} ${p2[1]+.5}z" fill="${C(k)}" stroke="var(--ink)" stroke-width=".06"/>`;
  }
  $("board").innerHTML = h + '<g id="toks"></g>'; lt = new Map();
}
const NS = "http://www.w3.org/2000/svg";
function tokenEl(p, i) {
  const k = LCOL[p.slot], g = document.createElementNS(NS, "g"); g.classList.add("tok");
  g.innerHTML = `<circle class="halo" r=".62"/><ellipse cy=".3" rx=".36" ry=".14" fill="#0005"/><circle r=".42" fill="var(--cream)"/><circle r=".34" fill="${C(k)}"/><g transform="translate(-.17 -.17) scale(.0142)" fill="${k === "Y" ? "#3a2600" : "var(--cream)"}">${SHAPE[k]}</g><circle r=".7" fill="transparent"/>`;
  g.onclick = () => tapToken(p.id, i); $("toks").append(g); return g;
}
/* Tokens on one square are fanned out so each stays visible. */
function placeTokens(ms) {
  const groups = {};
  for (const t of lt.values()) { const [x,y] = spotOf(viewOf(t.slot), t.place, t.i); t.x = x + .5; t.y = y + .5; (groups[x.toFixed(1) + "," + y.toFixed(1)] ||= []).push(t); }
  for (const g of Object.values(groups)) g.forEach((t,n) => {
    const many = g.length > 1, a = n / g.length * 2 * Math.PI + .8;
    t.g.style.transitionDuration = ms + "ms";
    t.g.style.transform = `translate(${t.x + (many ? Math.cos(a)*.2 : 0)}px,${t.y + (many ? Math.sin(a)*.2 : 0)}px) scale(${many ? .78 : 1})`;
  });
}
const wait = ms => new Promise(r => setTimeout(r, calm ? 0 : ms));

const PIPS = {1:[4],2:[0,8],3:[0,4,8],4:[0,2,6,8],5:[0,2,4,6,8],6:[0,2,3,5,6,8]};
const dieFace = n => `<svg viewBox="0 0 30 30">${(PIPS[n] || []).map(i => `<circle cx="${7+i%3*8}" cy="${7+Math.floor(i/3)*8}" r="2.9"/>`).join("")}</svg>`;
function ludoStatus() {
  const st = $("lstatus"), mine = myTurn(); st.textContent = "";
  let head, sub = "";
  if (!S.order.includes(S.you)) { head = "Game in progress"; sub = "You're watching this one and play next"; }
  else if (S.phase === "over") head = who(S.winner) + (S.winner === S.you ? " win!" : " wins!");
  else if (mine) { head = "Your turn"; sub = S.choosing ? `Tap a token to move ${S.die}` : "Tap the dice to roll"; }
  else { head = P(S.turn).name + "'s turn"; if (!P(S.turn).on) sub = "Away, a bot will move for them soon"; }
  st.append(head); if (sub) st.append(el("small","",sub));
  const d = $("die"); d.classList.toggle("go", mine && !S.choosing); d.disabled = !mine || S.choosing;
  const k = S.phase === "over" ? null : LCOL[P(S.turn).slot]; d.style.setProperty("--dc", k ? C(k) : "var(--ink3)");
  for (const t of lt.values()) t.g.classList.toggle("can", mine && t.pid === S.you && S.moves.includes(t.i));
}
function ludoChips() {
  const top = $("ltop"), bot = $("lbottom"); top.textContent = bot.textContent = "";
  const at = {}; for (const id of S.order) { const p = P(id); if (p.slot != null) at[viewOf(p.slot)] = p; }
  for (const [box, vs] of [[top,[1,2]],[bot,[0,3]]]) for (const v of vs) {
    const p = at[v], c = el("div","corner" + v + " lchip"); box.append(c); if (!p) continue;
    c.dataset.id = p.id; c.style.setProperty("--pc", C(LCOL[p.slot])); if (S.turn === p.id && S.phase === "playing") c.classList.add("turn");
    const w = el("div"); w.append(el("div","name", p.id === S.you ? "You" : p.name), el("small","", !p.on ? "Away" : `${p.places.filter(x => x === 56).length} of ${S.goal} home`)); c.append(avatar(p), w);
  }
}
function syncTokens() {
  for (const id of S.order) { const p = P(id); if (!p.places) continue; p.places.forEach((place,i) => { const key = id + i; let t = lt.get(key); if (!t) lt.set(key, t = {g:tokenEl(p,i), pid:id, slot:p.slot, i}); t.place = place; }); }
  placeTokens(200);
}
/* Plays out what just happened, one step at a time. */
async function ludoPlay(ev) {
  for (const e of ev) {
    const w = who(e.player), you = e.player === S.you, t = lt.get(e.player + e.token);
    if (e.type === "roll") {
      const d = $("die"); d.style.setProperty("--dc", C(LCOL[P(e.player).slot])); d.classList.remove("go");
      beep([180,240,200,260], "square", .03);
      if (!calm) d.animate([{transform:"rotate(0) scale(1)"},{transform:"rotate(200deg) scale(1.18)"},{transform:"rotate(360deg) scale(1)"}], {duration:480, easing:"ease-out"});
      for (let i = 0; i < 4 && !calm; i++) { d.innerHTML = dieFace(1 + Math.floor(Math.random()*6)); await wait(110); }
      d.innerHTML = dieFace(e.n); say(`${w} rolled ${e.n}`); await wait(280);
    }
    if (e.type === "stuck") { say(`${w} rolled ${S.die || ""}`.trim() + ", no move"); await wait(350); }
    if (e.type === "sixes") { say(`Three sixes in a row, ${you ? "you lose your" : w + " loses the"} turn`); await wait(500); }
    if (e.type === "move" && t) {
      if (e.from < 0) { t.place = 0; placeTokens(220); beep([400,600]); await wait(240); }
      else for (let p = e.from + 1; p <= e.to; p++) { t.place = p; placeTokens(120); beep([320 + p*6], "sine", .1); await wait(130); }
    }
    if (e.type === "hit" && t) { t.place = -1; placeTokens(350); beep([300,200,120], "sawtooth", .06); if (you) { shout("Sent back!"); buzz([80,50,80]); } else say(`${w} goes back to the yard`); await wait(380); }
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
  art(box) { box.innerHTML = '<svg viewBox="0 0 30 30">' + LCOL.map((k,i) => `<rect x="${i%2*15.6}" y="${(i>>1)*15.6}" width="14.4" height="14.4" rx="3.4" fill="${C(k)}"/><circle cx="${7.2+i%2*15.6}" cy="${7.2+(i>>1)*15.6}" r="4.6" fill="var(--cream)"/><g transform="translate(${4.6+i%2*15.6} ${4.6+(i>>1)*15.6}) scale(.217)" fill="${C(k)}">${SHAPE[k]}</g>`).join("") + "</svg>"; },
  options: [{key:"goal", title:"To win, bring home", list:[[1,"1 token"],[2,"2 tokens"],[4,"All 4"]], say: v => v === 4 ? "bring all 4 home" : `quick, bring ${v} home`}],
  how: ["Bring tokens home before anyone else: one in a quick game, all four in a full one. The host picks. Shorter games start with one token already out.",
    "Roll a six to bring a token out of your yard. A six also gives you another roll, but three in a row lose your turn.",
    "Land on a rival's token to send it back to its yard and roll again. Tokens on a star or a start square are safe.",
    "Go once around the board, then up your own colour. You need the exact number to get home, and getting home gives you another roll.",
    "When only one token can move, it moves by itself."],
  update(m, old, fresh) {
    const key = m.round + JSON.stringify(m.order) + m.you;
    // A move may arrive while the last one is still playing out, so they queue. After a long gap, jump to the present.
    ludoWaiting++;
    return ludoQueue = ludoQueue.catch(() => {}).then(async () => {
      ludoWaiting--;
      if (S === null || S.game !== "ludo" || $("game").hidden) return;
      if (key !== boardKey || !lt) { boardKey = key; drawBoard(); syncTokens(); }
      if (m.events.length && ludoWaiting < 3 && !document.hidden) await ludoPlay(m.events);
      if (S === null || S.game !== "ludo" || ludoWaiting) return;
      if (!$("die").firstChild || fresh) $("die").innerHTML = dieFace(S.die || 6);
      syncTokens(); ludoChips(); ludoStatus();
    }).catch(e => { if (S) throw e; }); // the table closed while a token was still moving
  },
  rank: p => (S.winner === p.id ? 1e6 : 0) + (p.places ? p.places.reduce((a,b) => a + b, 0) : -9),
  refuse() { ludoStatus(); },
  leftover(p, box) { if (p.places) box.append(el("small","",`${p.places.filter(x => x === 56).length} of ${S.goal} home`)); },
  unit: p => p.wins === 1 ? "win" : "wins",
  spot(id) { const c = document.querySelector(`.lchip[data-id="${id}"]`); return (c || $("die")).getBoundingClientRect(); },
};
