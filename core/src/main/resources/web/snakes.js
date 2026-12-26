"use strict";
/* Snakes and Ladders: ten by ten, seen straight from above. Square 1 is at the bottom left and rows run back and forth.
   Tokens that still need a 1 wait on a tray below it. */
{
  const board = boardScreen("snakes", "Snakes and Ladders board", 10.7 / 11.75); board.setAttribute("viewBox", "-.35 -.35 10.7 11.75");
  const mid = n => { const r = Math.floor((n - 1) / 10), c = (n - 1) % 10; return [(r % 2 ? 9 - c : c) + .5, 9.5 - r]; };
  let men = new Map(), bends = {};
  const SKIN = [["#8e5bd0","#5c3391"],["#e0683c","#96391a"],["#2fa39a","#166059"],["#d1487f","#8a2350"]];
  /* A snake is a wave from its head to its tail, thinner at the end. */
  function wave(a, b) {
    const [x,y] = mid(a), [u,v] = mid(b), len = Math.hypot(u-x, v-y), nx = (v-y)/len, ny = -(u-x)/len, turns = Math.max(1, Math.round(len / 2.4)), p = [];
    for (let i = 0; i <= 40; i++) { const t = i/40, w = Math.sin(t * Math.PI * 2 * turns) * .24 * Math.min(1, (1-t) * 4, t * 5); p.push([x + (u-x)*t + nx*w, y + (v-y)*t + ny*w]); }
    return p;
  }
  function snake(from, to, i) {
    const p = bends[from] = wave(from, to), [a,b] = SKIN[i % SKIN.length], r = t => .17 - .12 * t * t, left = [], right = [];
    p.forEach(([x,y], j) => { const [q,w] = p[Math.max(0,j-1)], [e,f] = p[Math.min(40,j+1)], d = Math.hypot(e-q, f-w), s = r(j/40); left.push([x - (f-w)/d*s, y + (e-q)/d*s]); right.unshift([x + (f-w)/d*s, y - (e-q)/d*s]); });
    const [hx,hy] = p[0], turn = Math.atan2(p[3][1]-hy, p[3][0]-hx) * 180 / Math.PI + 180, body = `M${pts([...left, ...right])}z`;
    return `<path d="${body}" transform="translate(.05 .09)" opacity=".22"/><path d="${body}" fill="${a}" stroke="${b}" stroke-width=".05" stroke-linejoin="round"/><path d="M${pts(p.slice(3,36))}" fill="none" stroke="#fff6e4" stroke-opacity=".75" stroke-width=".07" stroke-linecap="round" stroke-dasharray=".01 .26"/>
      <g transform="translate(${hx} ${hy}) rotate(${turn})"><path d="M.2 0h.22l.09-.06M.42 0l.09.06" fill="none" stroke="#d3322c" stroke-width=".045" stroke-linecap="round"/><ellipse rx=".29" ry=".22" fill="${a}" stroke="${b}" stroke-width=".05"/>${[-.1,.1].map(y => `<circle cx=".09" cy="${y}" r=".075" fill="#fff"/><circle cx=".115" cy="${y}" r=".037" fill="#1d1726"/>`).join("")}</g>`;
  }
  function ladder(from, to) {
    const [x,y] = mid(from), [u,v] = mid(to), len = Math.hypot(u-x, v-y), n = Math.round(len / .42), rungs = [...Array(n)].map((_,i) => { const at = (i + .5) * len / n; return `M${at} -.17V.17`; }).join("");
    const rails = `M-.12 -.17H${len+.12}M-.12 .17H${len+.12}`, turn = `rotate(${Math.atan2(v-y, u-x) * 180 / Math.PI})`;
    return `<g fill="none" stroke-linecap="round"><g transform="translate(${x+.05} ${y+.09}) ${turn}"><path d="${rails}${rungs}" stroke="#000" stroke-opacity=".2" stroke-width=".1"/></g><g transform="translate(${x} ${y}) ${turn}"><path d="${rungs}" stroke="#d99a4e" stroke-width=".085"/><path d="${rails}" stroke="#7a4517" stroke-width=".13"/><path d="${rails}" stroke="#b9743a" stroke-width=".07"/></g></g>`;
  }
  const poseAt = m => `translate(${m.px.toFixed(3)}px,${m.py.toFixed(3)}px) scale(${m.size})`;
  function poses() {
    const groups = {}; for (const m of men.values()) (groups[m.place] ||= []).push(m);
    for (const g of Object.values(groups)) g.forEach((m,i) => { if (!m.place) { m.px = 1.9 + m.seat * .75; m.py = 11.1; m.size = .68; return; } const [x,y] = mid(m.place), many = g.length > 1, a = i / g.length * 2 * Math.PI + .3; m.px = x + (many ? Math.cos(a)*.24 : 0); m.py = y + .32 + (many ? Math.sin(a)*.16 : 0); m.size = many ? .68 : .85; });
    [...men.values()].sort((a,b) => a.py - b.py).forEach((m,i) => { const b = $("smen"); if (b.children[i] !== m.g) b.insertBefore(m.g, b.children[i] || null); });
  }
  const place = () => { poses(); for (const m of men.values()) m.g.style.transform = poseAt(m); };
  function hopTo(m, n, ms) {
    const before = m.g.style.transform; m.place = n; place(); if (calm) return;
    m.g.animate([{transform:before},{transform:m.g.style.transform}], {duration:ms, easing:"linear"});
    m.g.querySelector(".lift").animate([{transform:"translateY(0)"},{transform:"translateY(-.42px)"},{transform:"translateY(0)"}], {duration:ms, easing:"ease-in-out"});
  }
  /* Slides along a list of points, for snakes and ladders. */
  function along(m, path, n, ms) {
    const before = m.g.style.transform; m.place = n; place(); if (calm) return;
    m.g.animate([{transform:before}, ...path.map(([x,y]) => ({transform:`translate(${x}px,${y+.32}px) scale(.85)`})), {transform:m.g.style.transform}], {duration:ms, easing:"ease-in-out"});
  }
  boardGame("snakes", {
    name: "Snakes and Ladders", tagline: "Climb, slide and race to 100", dice: true, luck: true,
    art(box) { bends = {}; box.innerHTML = `<svg viewBox="0 0 4 4"><g transform="translate(-.2 -6)">${ladder(2, 24)}</g><g transform="translate(-5.9 -5.75)">${snake(33, 10, 0)}</g><g transform="translate(1.95 3.75) scale(1.35)">${pawn("Y")}</g></svg>`; },
    standard: {exact:1},
    options: [{key:"exact", title:"To finish on 100", list:[[1,"Exact roll"],[0,"Any roll"]], say: v => v ? "exact roll to finish" : "any roll finishes"}],
    how: ["Take turns to roll. You need a 1 to come onto the board. After that your token moves by itself towards 100.",
      "Stop at the foot of a ladder and you climb it. Stop on a snake's head and you slide down to its tail.",
      "Everyone gets one roll a turn, even after a six.",
      "The first to reach 100 wins. You need the exact number, unless the host changes that in the house rules."],
    idle: p => p.place === 100 ? "Home!" : p.place ? "On " + p.place : "Needs a 1",
    doing: mine => mine ? "Tap to roll" : "Rolling",
    prompt: name => name ? `${name}, tap the dice` : "Your turn, tap the dice",
    draw(m) {
      let h = rect(-.3, -.3, 10.6, 10.6, "#fff6e4", .5); const ups = [], downs = []; bends = {};
      for (let n = 1; n <= 100; n++) { const [x,y] = mid(n), dark = (Math.floor(x) + Math.floor(y)) % 2; h += rect(x-.5+.02, y-.5+.02, .96, .96, n === 100 ? "#f2b21d" : dark ? "#cfe3cf" : "#f3e6c8", .1) + `<text x="${x-.42}" y="${y-.2}" class="num">${n}</text>`; }
      h += rect(-.3, 10.42, 4.95, .93, "#fff6e4", .3) + `<text x="-.05" y="11" class="num wait">START</text>`;
      const [sx,sy] = mid(100); h += star(sx+.05, sy+.1, "#fff6e4", "#a87200");
      for (const [a,b] of m.jumps) b > a ? ups.push(ladder(a,b)) : downs.push(snake(a, b, downs.length));
      board.innerHTML = h + ups.join("") + downs.join("") + '<g id="smen"></g>'; men = new Map();
    },
    start(m) {
      showDie(m.die || 6);
      for (const [seat,id] of S.order.entries()) { const g = svgEl("g", $("smen"), `<ellipse cx=".1" cy=".02" rx=".42" ry=".19" fill="#000" opacity=".28"/><g class="lift">${pawn(COL4[P(id).slot])}</g>`); men.set(id, {g, seat, place:P(id).place}); }
      place();
    },
    sync() { if (S.die) showDie(S.die); for (const [id,m] of men) m.place = P(id).place; place(); },
    async play(ev) {
      for (const e of ev) {
        if (!S) return; const w = who(e.player), you = isYou(e.player), m = men.get(e.player), feel = feels(e.player);
        if (e.type === "roll") {
          if (feel) buzz([15,65,15,65,15,65,15,65,15,65,15,90,45]);
          $("die").classList.remove("go"); beep([180,240,200,260], "square", .03); showDie(e.n, true);
          if (!calm) $("die").firstChild.animate([{transform:"none"},{transform:"scale(1.25) rotate(220deg)",offset:.45},{transform:"rotate(360deg)"}], {duration:620, easing:"ease-in-out"});
          await wait(640); this.note(`${w} rolled ${e.n}`); await wait(200);
        }
        if (e.type === "stuck") { this.note(`${w} ${you ? "need" : "needs"} ${m.place ? "exactly " + (100 - m.place) : "a 1 to start"}`); await wait(700); }
        if (e.type === "move") for (let n = e.from + 1; n <= e.to; n++) { hopTo(m, n, 170); beep([320 + n*4], "sine", .1); if (feel) buzz(TICK); await wait(180); }
        if (e.type === "ladder") { this.note(`${w} ${you ? "climb" : "climbs"} to ${e.to}`); beep([392,440,494,523,587,659]); if (feel) buzz([20,60,20,60,20,60,40]); along(m, [mid(e.from), mid(e.to)], e.to, 700); await wait(850); }
        if (e.type === "snake") { this.note(`${w} ${you ? "slide" : "slides"} down to ${e.to}`); beep([520,440,360,280,200], "sawtooth", .05); if (feel) buzz([80,50,80]); along(m, bends[e.from].filter((_,i) => i % 4 === 0), e.to, 950); await wait(1100); }
      }
    },
    rank: p => p.place ?? -1,
    leftover(p, box) { if (p.place != null) box.append(el("small","", p.place === 100 ? "Reached 100" : p.place ? `On square ${p.place}` : "Never got a 1")); },
    proof: GAMES.ludo.proof,
  });
}
