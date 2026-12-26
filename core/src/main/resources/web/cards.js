"use strict";
/* Last Card: the colour-matching card game. */
const FOUR = svg(["R","Y","G","B"].map((s,i) => `<g transform="translate(${i%2*12.6} ${(i>>1)*12.6}) scale(.475)" fill="var(--${s})">${SHAPE[s]}</g>`).join(""));
const SKIP = svg('<circle cx="12" cy="12" r="9"/><path d="M5.8 18.2 18.2 5.8"/>','style="fill:none;stroke:currentColor;stroke-width:3.6"');
const REV = svg('<path d="M7.5 20V5M3 9.5 7.5 5 12 9.5M16.5 4v15M12 14.5l4.5 4.5 4.5-4.5"/>','style="fill:none;stroke:currentColor;stroke-width:3;stroke-linecap:round;stroke-linejoin:round"');
const KIND = {skip:"Skip", rev:"Reverse", wild:"Wild", "+2":"+2", "+4":"+4"};

function card(c) {
  const e = el("div", "card");
  if (!c) { e.classList.add("back"); e.innerHTML = `<div class="face">${FOUR}</div>`; return e; }
  e.dataset.c = c.s;
  const icon = {skip:SKIP, rev:REV, wild:FOUR}[c.k];
  const small = icon || c.k, big = icon || c.k;
  const under = c.s !== "W" ? shape(c.s) : c.k === "+4" ? FOUR : "";
  e.innerHTML = `<div class="face"><div class="corner"><b>${small}</b>${under}</div><div class="mid ${c.k[0]==="+"?"two":""}">${big}</div></div>`;
  e.setAttribute("aria-label", (NAMES[c.s] ? NAMES[c.s] + " " : "") + (KIND[c.k] || c.k));
  return e;
}

function narrate(ev) {
  let t = "";
  for (const e of ev) {
    const w = e.player && who(e.player), you = isYou(e.player);
    if (e.type === "play") { t = `${w} played ${(NAMES[e.card.s] ? NAMES[e.card.s] + " " : "") + (KIND[e.card.k] || e.card.k)}`; beep([300], "sine", .2); if (feels(e.player)) buzz(25); }
    if (e.type === "skip") { t += you ? ", you're skipped" : `, ${w} is skipped`; if (you) shout("Skipped!"); if (feels(e.player)) buzz([40,60,40]); }
    if (e.type === "reverse" && S.order.length > 2) t += ", play turns around";
    if (e.type === "draw") { t = `${w} drew ${e.count > 1 ? e.count + " cards" : "a card"}` + (you && !S.canPass ? (e.count > 1 ? "" : " that can't be played") : ""); beep([220], "sine", .12); }
    if (e.type === "penalty") { t += `${t ? ", " : ""}${w} ${you ? "draw" : "draws"} ${e.count}`; if (you) { shout("+" + e.count); beep([200,150], "sawtooth", .07); } if (feels(e.player)) buzz([80,50,80]); }
    if (e.type === "call") { shout("Last card!"); t = `${w} ${you ? "have" : "has"} one card left`; beep([660,880,1100]); buzz([30,40,60]); }
    if (e.type === "caught") { t = `${who(e.by)} caught ${you ? "you" : w} not calling`; }
    if (e.type === "shuffle") t += (t ? ", " : "") + "pile reshuffled";
    if (e.type === "swap") { const o = isYou(e.by); t = you || o ? `You and ${you ? P(e.by).name : w} swapped hands` : `${w} and ${P(e.by).name} swapped hands`; if (you || o) shout("Swap!"); }
    if (e.type === "rotate") { t += ", every hand moves along"; shout("Pass it on!"); }
    if (e.type === "deal") t = isYou(S.turn) ? "Cards are dealt, you start" : `Cards are dealt, ${P(S.turn).name} starts`;
    if (e.type === "win") { shout(you ? "You win!" : w + " wins!"); beep(you ? [523,659,784,1046] : [392,330]); if (feels(e.player)) buzz([60,60,60,60,200]); }
  }
  if (t) say(t);
}

const handEls = new Map();
let pending = null;
const oppEls = () => [...$("opps").children];
function renderGame() {
  document.body.dataset.s = S.suit;
  $("ring").classList.toggle("rev", S.dir < 0);
  // Opponents in seating order, starting with whoever sits after you.
  const n = S.order.length, me = S.order.indexOf(S.you), ids = [];
  for (let i = me < 0 ? 0 : 1; i < n; i++) ids.push(S.order[(Math.max(me,0) + i) % n]);
  const box = $("opps"); box.textContent = "";
  for (const id of ids) {
    const p = P(id); if (!p.in) continue;
    const o = el("div","opp" + (S.turn === id && S.phase === "playing" ? " turn" : "")); o.dataset.id = id;
    const a = avatar(p); a.append(el("div","count" + (p.count === 1 ? " one" : ""), p.count)); o.append(a, el("div","name",p.name));
    if (!p.on) o.append(el("small","","Away"));
    if (p.called) o.append(el("div","flag","Last card!"));
    box.append(o);
  }
  const pile = $("pile"); if (!pile.firstChild) { pile.append(card(null)); pile.append(el("span")); }
  pile.lastChild.textContent = S.pending ? "Draw " + S.pending : "Draw";
  const mine = S.turn === S.you && S.phase === "playing";
  const can = mine && S.hand && S.hand.some(c => c.ok);
  // Without hints, nothing on screen may give away whether a card fits.
  pile.classList.toggle("go", !!(S.canDraw && (S.pending || (S.hints && !can))));
  const d = $("disc"); d.textContent = ""; const top = card(S.top); top.style.transform = `rotate(${S.top.id * 37 % 11 - 5}deg)`;
  d.append(top); const sn = el("div","", S.top.s === "W" ? "Colour: " + NAMES[S.suit] : NAMES[S.suit]); sn.id = "suitname"; d.append(sn);

  const st = $("status"); st.textContent = "";
  let head, sub;
  if (!S.hand) { head = "Round in progress"; sub = "You're watching this one and play next"; }
  else if (S.phase === "over") { head = who(S.winner) + (isYou(S.winner) ? " win!" : " wins!"); sub = ""; }
  else if (mine) { head = S.local ? P(S.you).name + "'s turn" : "Your turn"; sub = S.pending ? (can || !S.hints ? `Stack another ${S.top.k}, or draw ${S.pending}` : `Tap Draw to take ${S.pending}`) : S.canPass ? "Play the card you drew, or keep it" : !S.hints ? "Match the colour or symbol, or draw" : can ? "Match the colour or symbol" : "Nothing fits, tap Draw"; }
  else { head = P(S.turn).name + "'s turn"; sub = P(S.turn).on ? "" : "Away, a bot will move for them soon"; }
  st.append(head); if (sub) st.append(el("small","",sub));
  $("bpass").hidden = !S.canPass; $("bcall").hidden = !(S.canCall || (!S.hints && mine && S.hand.length === 2 && !S.called));
  const ex = S.hand && S.phase === "playing" && S.players.find(p => p.exposed && p.id !== S.you);
  $("bcatch").hidden = !ex; if (ex) $("bcatch").textContent = `Catch ${ex.name}!`;
  $("act").classList.toggle("busy", [...$("btns").children].filter(b => !b.hidden).length > 1);
  renderHand(); fitTable();
}
// The table takes whatever room the hand leaves, with space on top for the commentary line.
function fitTable() {
  const t = $("table"), d = Math.max(120, Math.min(t.clientWidth * .94, t.clientHeight - 38, 400));
  t.style.setProperty("--d", d + "px"); t.style.paddingTop = "32px";
}
new ResizeObserver(() => { if (S && S.game === "cards" && !$("game").hidden) fitTable(); }).observe($("table"));
const SO = {R:0,Y:1,G:2,B:3,W:4};
function renderHand() {
  const box = $("hand"), hand = (S.hand || []).slice().sort((a,b) => SO[a.s]-SO[b.s] || a.k.localeCompare(b.k) || a.id-b.id);
  const mine = S.turn === S.you && S.phase === "playing";
  box.classList.toggle("mine", mine); box.classList.toggle("wait", !mine);
  const show = S.hints || S.canPass; // the card you just drew always stands out
  const em = parseFloat(getComputedStyle(box).fontSize), cw = 4.6*em, ch = 6.9*em, W = box.clientWidth - 24, minStep = 2.05*em;
  const per = Math.max(2, Math.floor((W - cw) / minStep) + 1);
  const rows = Math.max(1, Math.ceil(hand.length / per)), perRow = Math.ceil(hand.length / rows), rowH = Math.min(2.9*em, rows > 3 ? 2.2*em : 99);
  box.style.height = ch + (rows-1)*rowH + 26 + "px";
  const seen = new Set();
  hand.forEach((c,i) => {
    seen.add(c.id);
    let e = handEls.get(c.id);
    if (!e) { e = card(c); e.setAttribute("role","button"); e.tabIndex = 0; handEls.set(c.id, e); box.append(e);
      e.onclick = () => tap(c.id); e.onkeydown = k => { if (k.key === "Enter" || k.key === " ") { k.preventDefault(); tap(c.id); } }; }
    const r = Math.floor(i / perRow), col = i % perRow, cnt = Math.min(perRow, hand.length - r*perRow);
    const step = cnt > 1 ? Math.min(cw + 6, (W - cw)/(cnt-1)) : 0, x0 = (box.clientWidth - (cw + step*(cnt-1)))/2;
    e.style.zIndex = i; e.classList.toggle("no", show && !c.ok);
    e.style.transform = `translate(${x0 + col*step}px,${12 + r*rowH - (mine && show && c.ok ? 10 : 0)}px)`;
  });
  for (const [id,e] of handEls) if (!seen.has(id)) { e.remove(); handEls.delete(id); }
}
addEventListener("resize", () => { if (S && S.game === "cards" && !$("game").hidden) renderHand(); });

function tap(id) {
  if (!S || $("hand").classList.contains("shut") || S.phase !== "playing") return;
  const c = (S.hand || []).find(x => x.id === id); if (!c) return;
  if (S.turn !== S.you) return refuseTap(`Wait, it's ${P(S.turn).name}'s turn`);
  if (!c.ok) {
    if (S.canPass) return refuseTap("Play the card you drew, or keep it");
    if (S.pending) return refuseTap(`Stack another ${S.top.k}, or draw ${S.pending}`);
    if (c.k === "+4") return refuseTap(`+4 works only when you have no ${NAMES[S.suit].toLowerCase()} cards`);
    return refuseTap(`You need ${NAMES[S.suit].toLowerCase()}` + (S.top.s === "W" ? "" : ` or another ${KIND[S.top.k] || S.top.k}`));
  }
  if (c.s === "W") return pickSuit(c);
  if (c.k === "7" && S.rules.sevenZero && S.hand.length > 1 && S.order.length > 2) return pickPartner(c);
  send({t:"play", card:id});
}
$("pile").onclick = () => {
  if (S.canDraw) send({t:"draw"}); else if (S.canPass) refuseTap("You already drew. Play that card or keep it"); else if (S.phase === "playing") refuseTap(`Wait, it's ${P(S.turn).name}'s turn`);
};
$("bpass").onclick = () => send({t:"pass"});
$("bcall").onclick = () => S.canCall ? send({t:"call"}) : refuseTap("No card you can play yet, so draw first");
$("bcatch").onclick = () => send({t:"catch"});

/* ---- card movement ---- */
const box = e => e && e.getBoundingClientRect();
function positions() {
  const o = {hand:new Map(), opp:{}, pile:box($("pile")), disc:box($("disc"))};
  for (const [id,e] of handEls) o.hand.set(id, box(e));
  for (const e of oppEls()) o.opp[e.dataset.id] = box(e.querySelector(".av"));
  return o;
}
function fly(c, a, b, delay, ms, done) {
  const e = card(c); e.classList.add("fly"); document.body.append(e);
  const w = e.offsetWidth, h = e.offsetHeight;
  const at = (r, rot) => `translate(${r.left + r.width/2 - w/2}px,${r.top + r.height/2 - h/2}px) rotate(${rot}deg) scale(${Math.max(.35, Math.min(1.1, r.height/h))})`;
  e.style.opacity = 0;
  e.animate([{transform:at(a,-8),opacity:1},{transform:at(b,4),opacity:1}], {duration:ms, delay, easing:"cubic-bezier(.3,.7,.3,1)"}).onfinish = () => { e.remove(); done && done(); };
}
function animate(ev, from) {
  if (calm) return;
  const now = positions();
  let i = 0;
  for (const e of ev) {
    if (e.type === "play") {
      const a = e.player === S.you ? from.hand.get(e.card.id) : now.opp[e.player]; if (!a) continue;
      const t = $("disc").firstChild; t.style.visibility = "hidden";
      fly(e.card, a, now.disc, 0, 300, () => t.style.visibility = "");
      i = 2;
    }
    if ((e.type === "draw" || e.type === "penalty") && e.player !== S.you) { const b = now.opp[e.player]; if (b) for (let k = 0; k < e.count; k++) fly(null, now.pile, b, (i+k)*110, 340); }
  }
  // Swapped hands come from the person who held them.
  const sw = ev.find(e => e.type === "swap" && (e.player === S.you || e.by === S.you));
  if (sw) from.source = now.opp[sw.player === S.you ? sw.by : sw.player];
  if (ev.some(e => e.type === "rotate")) { const n = S.order.length; from.source = now.opp[S.order[(S.order.indexOf(S.you) - S.dir + n) % n]]; }
  let k = 0;
  const fresh = ev.some(e => e.type === "deal");
  for (const [id,e] of handEls) if (fresh || !from.hand.has(id)) {
    const to = e.style.transform, hb = box($("hand")), p = from.source || now.pile;
    e.animate([{transform:`translate(${p.left-hb.left}px,${p.top-hb.top}px) scale(.8)`,opacity:0},{opacity:1,offset:.15},{transform:to,opacity:1}], {duration:380, delay:(i+k++)*(fresh?60:110), fill:"backwards", easing:"cubic-bezier(.3,.7,.3,1)"});
  }
}

function pickSuit(c) {
  sheet("pick", s => {
    s.append(el("h2","","Pick a colour")); const g = el("div","pick");
    for (const k of "RYGB") { const b = el("button"); b.style.background = `var(--${k})`; if (k === "Y") b.style.color = "#3a2600"; b.innerHTML = shape(k) + NAMES[k]; b.onclick = () => { closeModal(); send({t:"play", card:c.id, suit:k}); }; g.append(b); }
    s.append(g); const n = el("button","soft","Play something else"); n.onclick = () => closeModal(); s.append(n);
  });
}
function pickPartner(c) {
  sheet("pick", s => {
    s.append(el("h2","","Swap hands with"));
    for (const id of S.order) if (id !== S.you) { const p = P(id), b = btn("row", null, () => { closeModal(); send({t:"play", card:c.id, target:id}); }); b.append(avatar(p), el("div","name",p.name), el("b","",p.count + (p.count === 1 ? " card" : " cards"))); s.append(b); }
    s.append(btn("soft","Play something else", () => closeModal()));
  });
}

$("ringsvg").innerHTML = '<circle cx="100" cy="100" r="96" stroke-width="1.6" opacity=".45"/>' + [0,90,180,270].map(a => `<path transform="rotate(${a} 100 100)" d="M95-1l7 5-7 6" />`).join("");

GAMES.cards = {
  name: "Last Card", tagline: "Match colours, empty your hand",
  art(box) { [{s:"R",k:"skip"},{s:"B",k:"7"},{s:"W",k:"+4"}].forEach(c => box.append(card(c))); },
  standard: {target:200, cards:7, stack:false, drawUntil:false, sevenZero:false},
  options: [
    {key:"target", title:"Match", list:[[0,"One round"],[100,"100"],[200,"200"],[500,"500"]], say: v => v ? `first to ${v} points` : ""},
    {key:"cards", title:"Cards to start with", list:[[5,"5"],[7,"7"],[10,"10"]], say: v => v === 7 ? "" : v + " cards each"},
    {key:"stack", title:"Stack +2 and +4", on:"Answer a +2 with a +2 and pass the total on", short:"stacking"},
    {key:"drawUntil", title:"Draw until you can play", on:"Keep drawing instead of taking one card", short:"draw until you can play"},
    {key:"sevenZero", title:"7 swaps, 0 passes", on:"Play a 7 to swap hands, a 0 to pass every hand along", short:"7 swaps and 0 passes"}],
  how: ["Be the first to get rid of all your cards.",
    "On your turn, play a card that matches the colour, number or symbol on the table.",
    "Nothing fits? Draw one. If it fits, you can play it right away.",
    "Skip jumps the next player. Reverse turns play around. +2 makes the next player draw two and miss their turn.",
    "Wild lets you pick the colour. +4 does too, and the next player draws four. You can use +4 only when you have no card of the current colour.",
    "Before you play your second-to-last card, tap “Last card!”. If you forget, others can catch you and you draw two.",
    "The winner scores the cards left in everyone's hands: numbers at face value, action cards 20, wilds 50."],
  update(m, old, fresh) {
    const pass = m.local && m.phase === "playing" && (fresh || !old || old.turn !== m.turn || $("hand").classList.contains("shut"));
    if (pass && fresh) for (const [id,e] of handEls) { e.remove(); handEls.delete(id); }
    $("hand").classList.toggle("shut", !!pass);
    const from = !fresh || (old && old.phase === "over") ? positions() : null;
    renderGame();
    if (from && m.events.length) animate(m.events, from);
    narrate(m.events);
    if (pass) setTimeout(() => S && S.phase === "playing" && $("hand").classList.contains("shut") && !modalKind && handOver(), fresh || calm ? 0 : 1100);
    if (!myTurn()) closeModal("pick");
  },
  rank: p => p.score * 1000 - (p.count || 0),
  refuse() { renderHand(); },
  leftover(p, box) { if (p.cards && p.cards.length) { const m = el("div","mini"); p.cards.slice(0,16).forEach(c => m.append(card(c))); box.append(m); } },
  unit: p => p.wins === 1 ? "1 win" : p.wins + " wins",
  spot(id) { const o = oppEls().find(e => e.dataset.id === id); return (o ? o.querySelector(".av") : $("status")).getBoundingClientRect(); },
};

/* Pass and play: nobody sees a hand until its owner has the phone. */
function handOver() {
  sheet("pass", s => {
    const p = P(S.turn); s.append(avatar(p), el("h2","",`Pass the phone to ${p.name}`), el("p","mid","Everyone else, look away."),
      btn("big",`I'm ${p.name}, show my cards`, () => { closeModal(); $("hand").classList.remove("shut"); }),
      btn("link","End the game", endSheet));
  }, true);
}
