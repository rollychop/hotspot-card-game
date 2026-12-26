"use strict";
/* Dots and Boxes. Drag from dot to dot, tap one dot and then its neighbour, or tap a line.
   The line a touch will draw lights up with both its dots, and is drawn when the finger lifts. */
{
  const board = boardScreen("dots", "Dots and Boxes board");
  let sent = false, seen = -1;
  /* Ends of a line: across lines first, then down lines. */
  function ends(i) { const n = S.n, a = n * (n + 1); if (i < a) { const y = Math.floor(i/n), x = i % n; return [x,y,x+1,y]; } i -= a; const y = Math.floor(i/(n+1)), x = i % (n+1); return [x,y,x,y+1]; }
  const kOf = slot => seatColour(slot, COL4), tone = slot => TONE[kOf(slot)];
  const stroke = (i, colour, w, cls = "") => { const [a,b,c,d] = ends(i); return `<path class="${cls}" d="M${a} ${b}L${c} ${d}" stroke="${colour}" stroke-width="${w}" stroke-linecap="round"/>`; };
  const boxAt = (i, slot) => { const x = i % S.n, y = Math.floor(i / S.n), [a,b,c] = tone(slot); return `<g class="dbox" style="transform-origin:${x+.5}px ${y+.5}px">${rect(x+.09, y+.09, .82, .82, b, .14)}<g transform="translate(${x+.29} ${y+.29}) scale(.0175)" fill="${kOf(slot) === "Y" ? "#3a2600" : "#fff6e4"}" opacity=".85">${SHAPE[kOf(slot)]}</g></g>`; };
  const boxesOf = i => { const [a,b,c,d] = ends(i), n = S.n; return b === d ? [b > 0 && (b-1)*n+a, b < n && b*n+a].filter(x => x !== false) : [a > 0 && b*n+a-1, a < n && b*n+a].filter(x => x !== false); };
  const openIn = b => { const n = S.n, r = Math.floor(b/n), c = b % n, down = n*(n+1) + r*(n+1) + c; return [b, b+n, down, down+1].filter(i => S.lines[i] < 0).length; };
  /* The line from dot d one step along (dx,dy), or -1 past the edge. */
  const lineFrom = ([x,y], dx, dy) => { const n = S.n; if (x+dx < 0 || y+dy < 0 || x+dx > n || y+dy > n) return -1; x += Math.min(dx, 0); y += Math.min(dy, 0); return dx ? y*n + x : n*(n+1) + y*(n+1) + x; };
  const STEPS = [[1,0],[-1,0],[0,1],[0,-1]], free = i => i >= 0 && S.lines[i] < 0;
  const openFrom = d => STEPS.map(([dx,dy]) => lineFrom(d, dx, dy)).filter(free);
  const gap = (d, [x,y]) => Math.hypot(x - d[0], y - d[1]), same = (a, b) => a && b && a[0] === b[0] && a[1] === b[1];
  const DOT = .27; // a touch this close to a dot means the dot, not a line beside it
  /* The line a touch is clearly on, or -1 when it's too far from any or about as close to two. */
  function lineAt([x,y], list) {
    const [one, two] = list.map(i => { const [a,b,c,d] = ends(i); return {i, far:Math.hypot(Math.max(a-x, 0, x-c), Math.max(b-y, 0, y-d))}; }).sort((a, b) => a.far - b.far);
    return one && one.far < .4 && !(two && two.far - one.far < .1) ? one.i : -1;
  }
  /* What a touch means: {dot}, {line}, or nothing in the middle of a box. A touch between two lines means their dot. */
  function read(q) {
    const dot = q.map(v => Math.max(0, Math.min(S.n, Math.round(v)))), far = gap(dot, q);
    if (far < DOT) return {dot};
    const line = lineAt(q, S.lines.map((_,i) => i));
    return line >= 0 ? {line} : far < .5 ? {dot} : {};
  }
  let pick = null, aim = -1, hold = null; // the dot chosen, the line lit up, and the finger on the board
  const canDraw = () => S && S.game === "dots" && myTurn() && !sent;
  /* Lights up the chosen dot with the lines it can start, or the line about to be drawn. */
  function light() {
    const old = board.querySelector(".touch"); if (old) old.remove();
    if (!S || !myTurn() || !pick && aim < 0) return;
    const c = tone(P(S.turn).slot)[1], dot = (x, y, r) => `<circle cx="${x}" cy="${y}" r="${r}" fill="#1d1726"/><circle cx="${x}" cy="${y}" r="${r-.07}" fill="${c}"/>`; let h = "";
    if (aim >= 0) { const [x,y,z,w] = ends(aim); h = `<g opacity=".35">${stroke(aim, c, .62)}</g>` + stroke(aim, "#1d1726", .24) + stroke(aim, c, .14) + dot(x, y, .2) + dot(z, w, .2); }
    else {
      for (const i of openFrom(pick)) { const [x,y,z,w] = ends(i); h += stroke(i, "#1d1726", .1) + stroke(i, c, .05); h += same(pick, [x,y]) ? dot(z, w, .15) : dot(x, y, .15); }
      h = `<circle cx="${pick[0]}" cy="${pick[1]}" r=".36" fill="${c}" opacity=".35"/>` + h + dot(...pick, .22);
    }
    svgEl("g", board, h).setAttribute("class", "touch");
  }
  function aimAt(i) { if (i !== aim && i >= 0) buzz(TICK); aim = i; }
  /* Follows the finger: from a dot towards its neighbour, or along the lines. */
  function follow(q) {
    hold.drawn = false;
    if (hold.from) {
      const dx = q[0] - hold.from[0], dy = q[1] - hold.from[1]; if (Math.hypot(dx, dy) < .3) { aimAt(-1); return; }
      hold.moved = true; const i = Math.abs(dx) > Math.abs(dy) ? lineFrom(hold.from, Math.sign(dx), 0) : lineFrom(hold.from, 0, Math.sign(dy));
      hold.drawn = i >= 0 && !free(i); aimAt(free(i) ? i : -1); return;
    }
    const t = read(q); if (t.dot && gap(t.dot, q) < .6) return; // passing a dot keeps the line that's lit
    hold.drawn = t.line >= 0 && !free(t.line); aimAt(free(t.line) ? t.line : -1);
  }
  const letGo = () => { pick = null; aim = -1; hold = null; };
  board.onpointerdown = e => {
    if (hold || e.button || !canDraw()) return;
    const q = tapped(board, e), next = pick && gap(pick, q) >= DOT ? lineAt(q, openFrom(pick)) : -1, t = next >= 0 ? {line:next} : read(q);
    hold = {id:e.pointerId, from:t.dot, again:same(pick, t.dot)}; pick = t.dot || null; aim = -1;
    try { board.setPointerCapture(e.pointerId); } catch {}
    if (t.dot) buzz(TICK); else if (next >= 0) aimAt(next); else follow(q);
    light();
  };
  board.onpointermove = e => {
    if (hold ? hold.id !== e.pointerId : e.pointerType !== "mouse" || pick) return; if (!canDraw()) return;
    if (hold) follow(tapped(board, e)); else { const {line} = read(tapped(board, e)); aim = free(line) ? line : -1; } // a mouse shows the line before it's pressed
    light();
  };
  board.onpointerup = e => {
    if (!hold || hold.id !== e.pointerId) return; const {from, moved, again, drawn} = hold, line = aim; hold = null;
    if (!canDraw()) { letGo(); return light(); }
    if (line >= 0) { pick = null; sent = true; buzz(TICK); send({t:"line", line}); return light(); } // stays lit until the table answers
    if (from && !moved && !again && openFrom(from).length) { light(); return GAMES.dots.note("Now tap a dot next to it"); }
    letGo(); light(); GAMES.dots.note(GAMES.dots.prompt(S.local ? P(S.turn).name : ""));
    if (drawn) refuseTap("That line is already drawn"); else if (from && !moved && !again) refuseTap("Every line from that dot is drawn");
    else if (!from) refuseTap("Drag from one dot to the next");
  };
  board.onpointercancel = e => { if (hold && hold.id === e.pointerId) { letGo(); light(); } };
  board.onpointerleave = () => { if (!hold && !sent && aim >= 0) { aim = -1; light(); } };
  boardGame("dots", {
    name: "Dots and Boxes", tagline: "Draw lines and claim the most boxes", badge: true,
    art(box) { const k = (x,y,c,s) => rect(x+.09, y+.09, .82, .82, C(c), .14) + `<g transform="translate(${x+.29} ${y+.29}) scale(.0175)" fill="${c === "Y" ? "#3a2600" : "#fff6e4"}">${SHAPE[c]}</g>`, l = (d,c) => `<path d="${d}" stroke="${C(c)}" stroke-width=".13" stroke-linecap="round" fill="none"/>`;
      box.innerHTML = `<svg viewBox="-.2 -.2 2.400 2.400">${k(0,0,"R")}${k(1,1,"Y")}${l("M0 0H1V1H0Z","R")}${l("M1 1H2V2H1Z","Y")}${l("M0 1V2","R")}${[0,1,2].map(x => [0,1,2].map(y => `<circle cx="${x}" cy="${y}" r=".12" fill="#fff6e4"/>`).join("")).join("")}</svg>`; },
    standard: {size:5},
    options: [{key:"size", title:"Board", list:[[4,"4 × 4"],[5,"5 × 5"],[6,"6 × 6"]], say: v => `${v} × ${v} boxes`}],
    how: ["Take turns to draw one line between two dots that are next to each other. Drag from one dot to the next, or tap one and then the other.",
      "The line lights up before it's drawn. Slide back before you lift your finger to change your mind.",
      "Draw the fourth side of a box and it's yours, and you go again.",
      "Be careful with the third side: it hands the box to the next player.",
      "When every box is taken, whoever has the most wins."],
    idle: p => p.count === 1 ? "1 box" : p.count + " boxes",
    doing: (mine, p) => (p.count === 1 ? "1 box" : p.count + " boxes"),
    prompt: name => name ? `${name}, join two dots` : "Your turn, join two dots",
    draw() { letGo(); board.setAttribute("viewBox", `-.45 -.45 ${S.n+.9} ${S.n+.9}`); },
    sync() {
      sent = false; const n = S.n, mine = myTurn(); let h = rect(-.42, -.42, n+.84, n+.84, "#fff6e4", .4);
      S.boxes.forEach((s,i) => { if (s >= 0) h += boxAt(i, s); });
      S.lines.forEach((s,i) => { if (s < 0) h += stroke(i, "#dccba8", .06); });
      if (S.hints && mine) S.lines.forEach((s,i) => { if (s < 0 && boxesOf(i).some(b => openIn(b) === 1)) h += stroke(i, tone(P(S.turn).slot)[1], .12, "aim"); });
      S.lines.forEach((s,i) => { if (s >= 0) { if (i === S.last && S.phase === "playing") h += stroke(i, "#1d1726", .2); h += stroke(i, tone(s)[1], .12); } });
      for (let y = 0; y <= n; y++) for (let x = 0; x <= n; x++) h += `<circle cx="${x}" cy="${y}" r=".12" fill="#1d1726"/>`;
      board.innerHTML = h;
      // Someone joining or leaving redraws the board too, so keep what the finger is on while it's still possible.
      if (!mine || S.last !== seen) { seen = S.last; letGo(); } else if (!hold && !pick) aim = -1;
      light();
    },
    async play(ev) {
      for (const e of ev) {
        if (!S) return; const slot = P(e.player).slot, feel = feels(e.player);
        if (e.type === "line") { for (const a of board.querySelectorAll(".aim, .touch")) a.remove(); letGo(); const [a,b,c,d] = ends(e.line), g = svgEl("g", board, stroke(e.line, tone(slot)[1], .12)); beep([440], "sine", .1); if (feel) buzz(20);
          if (!calm) g.firstChild.animate([{strokeDasharray:"0 2"},{strokeDasharray:"1 2"}], {duration:220}); await wait(240); }
        if (e.type === "box") { const g = svgEl("g", board, boxAt(e.box, slot)); beep([523,784]); if (feel) buzz([25,40,35]); if (!calm) g.firstChild.animate([{transform:"scale(.2)"},{transform:"scale(1.12)",offset:.6},{transform:"none"}], {duration:320}); await wait(300); }
      }
    },
    rank: p => p.count == null ? -1 : p.count,
    leftover(p, box) { if (p.count != null) box.append(el("small","", p.count === 1 ? "1 box" : p.count + " boxes")); },
  });
}
