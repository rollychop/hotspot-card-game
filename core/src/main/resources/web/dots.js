"use strict";
/* Dots and Boxes. Tap between two dots; the nearest free line is drawn. */
{
  const board = boardScreen("dots", "Dots and Boxes board");
  let sent = false;
  /* Ends of a line: across lines first, then down lines. */
  function ends(i) { const n = S.n, a = n * (n + 1); if (i < a) { const y = Math.floor(i/n), x = i % n; return [x,y,x+1,y]; } i -= a; const y = Math.floor(i/(n+1)), x = i % (n+1); return [x,y,x,y+1]; }
  const kOf = slot => seatColour(slot, COL4), tone = slot => TONE[kOf(slot)];
  const stroke = (i, colour, w, cls = "") => { const [a,b,c,d] = ends(i); return `<path class="${cls}" d="M${a} ${b}L${c} ${d}" stroke="${colour}" stroke-width="${w}" stroke-linecap="round"/>`; };
  const boxAt = (i, slot) => { const x = i % S.n, y = Math.floor(i / S.n), [a,b,c] = tone(slot); return `<g class="dbox" style="transform-origin:${x+.5}px ${y+.5}px">${rect(x+.09, y+.09, .82, .82, b, .14)}<g transform="translate(${x+.29} ${y+.29}) scale(.0175)" fill="${kOf(slot) === "Y" ? "#3a2600" : "#fff6e4"}" opacity=".85">${SHAPE[kOf(slot)]}</g></g>`; };
  const boxesOf = i => { const [a,b,c,d] = ends(i), n = S.n; return b === d ? [b > 0 && (b-1)*n+a, b < n && b*n+a].filter(x => x !== false) : [a > 0 && b*n+a-1, a < n && b*n+a].filter(x => x !== false); };
  const openIn = b => { const n = S.n, r = Math.floor(b/n), c = b % n, down = n*(n+1) + r*(n+1) + c; return [b, b+n, down, down+1].filter(i => S.lines[i] < 0).length; };
  board.onclick = e => {
    if (!S || S.game !== "dots" || S.phase !== "playing") return; if (!myTurn()) return; if (sent) return;
    const [x,y] = tapped(board, e); let best = -1, near = .5;
    S.lines.forEach((_,i) => { const [a,b,c,d] = ends(i), far = b === d ? Math.hypot(Math.max(a-x, 0, x-c), y-b) : Math.hypot(x-a, Math.max(b-y, 0, y-d)); if (far < near) { near = far; best = i; } });
    if (best < 0) return; if (S.lines[best] >= 0) return refuseTap("That line is already drawn");
    sent = true; buzz(TICK); send({t:"line", line:best});
  };
  boardGame("dots", {
    name: "Dots and Boxes", tagline: "Draw lines and claim the most boxes", badge: true,
    art(box) { const k = (x,y,c,s) => rect(x+.09, y+.09, .82, .82, C(c), .14) + `<g transform="translate(${x+.29} ${y+.29}) scale(.0175)" fill="${c === "Y" ? "#3a2600" : "#fff6e4"}">${SHAPE[c]}</g>`, l = (d,c) => `<path d="${d}" stroke="${C(c)}" stroke-width=".13" stroke-linecap="round" fill="none"/>`;
      box.innerHTML = `<svg viewBox="-.2 -.2 2.400 2.400">${k(0,0,"R")}${k(1,1,"Y")}${l("M0 0H1V1H0Z","R")}${l("M1 1H2V2H1Z","Y")}${l("M0 1V2","R")}${[0,1,2].map(x => [0,1,2].map(y => `<circle cx="${x}" cy="${y}" r=".12" fill="#fff6e4"/>`).join("")).join("")}</svg>`; },
    standard: {size:5},
    options: [{key:"size", title:"Board", list:[[4,"4 × 4"],[5,"5 × 5"],[6,"6 × 6"]], say: v => `${v} × ${v} boxes`}],
    how: ["Take turns to draw one line between two dots that are next to each other.",
      "Draw the fourth side of a box and it's yours, and you go again.",
      "Be careful with the third side: it hands the box to the next player.",
      "When every box is taken, whoever has the most wins."],
    idle: p => p.count === 1 ? "1 box" : p.count + " boxes",
    doing: (mine, p) => (p.count === 1 ? "1 box" : p.count + " boxes"),
    prompt: name => name ? `${name}, draw a line` : "Your turn, draw a line",
    draw() { board.setAttribute("viewBox", `-.45 -.45 ${S.n+.9} ${S.n+.9}`); },
    sync() {
      sent = false; const n = S.n, mine = myTurn(); let h = rect(-.42, -.42, n+.84, n+.84, "#fff6e4", .4);
      S.boxes.forEach((s,i) => { if (s >= 0) h += boxAt(i, s); });
      S.lines.forEach((s,i) => { if (s < 0) h += stroke(i, "#e4d6ba", .05); });
      if (S.hints && mine) S.lines.forEach((s,i) => { if (s < 0 && boxesOf(i).some(b => openIn(b) === 1)) h += stroke(i, tone(P(S.turn).slot)[1], .12, "aim"); });
      S.lines.forEach((s,i) => { if (s >= 0) { if (i === S.last && S.phase === "playing") h += stroke(i, "#1d1726", .2); h += stroke(i, tone(s)[1], .12); } });
      for (let y = 0; y <= n; y++) for (let x = 0; x <= n; x++) h += `<circle cx="${x}" cy="${y}" r=".095" fill="#1d1726"/>`;
      board.innerHTML = h;
    },
    async play(ev) {
      for (const e of ev) {
        if (!S) return; const slot = P(e.player).slot, feel = feels(e.player);
        if (e.type === "line") { for (const a of board.querySelectorAll(".aim")) a.remove(); const [a,b,c,d] = ends(e.line), g = svgEl("g", board, stroke(e.line, tone(slot)[1], .12)); beep([440], "sine", .1); if (feel) buzz(20);
          if (!calm) g.firstChild.animate([{strokeDasharray:"0 2"},{strokeDasharray:"1 2"}], {duration:220}); await wait(240); }
        if (e.type === "box") { const g = svgEl("g", board, boxAt(e.box, slot)); beep([523,784]); if (feel) buzz([25,40,35]); if (!calm) g.firstChild.animate([{transform:"scale(.2)"},{transform:"scale(1.12)",offset:.6},{transform:"none"}], {duration:320}); await wait(300); }
      }
    },
    rank: p => p.count == null ? -1 : p.count,
    leftover(p, box) { if (p.count != null) box.append(el("small","", p.count === 1 ? "1 box" : p.count + " boxes")); },
  });
}
