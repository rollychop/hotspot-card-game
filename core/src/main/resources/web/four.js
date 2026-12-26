"use strict";
/* Four in a Row. Tap anywhere in a column to drop a disc. */
{
  const board = boardScreen("four", "Four in a Row board", 7/6), COLOURS = ["R","G","B","Y"];
  let sent = false;
  const disc = k => `<circle cy=".05" r=".4" fill="${TONE[k][2]}"/><circle r=".4" fill="${TONE[k][1]}"/><circle r=".29" fill="none" stroke="${TONE[k][0]}" stroke-width=".05"/><g transform="translate(-.17 -.17) scale(.0142)" fill="${k === "Y" ? "#3a2600" : "#fff6e4"}">${SHAPE[k]}</g>`;
  /* The front of the board, with a round hole for every cell. */
  const front = (w, h) => { let d = `M-.2 .1Q-.2 -.2 .1 -.2H${w-.1}Q${w+.2} -.2 ${w+.2} .1V${h-.1}Q${w+.2} ${h+.2} ${w-.1} ${h+.2}H.1Q-.2 ${h+.2} -.2 ${h-.1}Z`; for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) d += `M${x+.1} ${y+.5}a.4 .4 0 1 0 .8 0a.4 .4 0 1 0 -.8 0`; return `<path d="${d}" fill="#7a5a3a" transform="translate(0 .1)" fill-rule="evenodd"/><path d="${d}" fill="#c99a62" fill-rule="evenodd"/>`; };
  const at = i => [i % S.cols + .5, Math.floor(i / S.cols) + .5];
  const put = i => { const [x,y] = at(i); return `translate(${x} ${y})`; };
  board.onclick = e => {
    if (!S || S.game !== "four" || S.phase !== "playing" || !myTurn() || sent) return;
    const col = Math.max(0, Math.min(S.cols - 1, Math.floor(tapped(board, e)[0])));
    if (S.cells[col] >= 0) return refuseTap("That column is full");
    sent = true; buzz(TICK); send({t:"drop", col});
  };
  const threes = p => p.threes == null ? "" : p.threes === 1 ? "1 three" : p.threes + " threes";
  boardGame("four", {
    name: "Four in a Row", tagline: "Drop discs and line up four", colours: COLOURS, badge: true, rivals: "one bot",
    art(box) { const put = (x,y,k) => `<g transform="translate(${x+.5} ${y+.5})">${disc(k)}</g>`; box.innerHTML = `<svg viewBox="-.25 -.25 3.500 3.600">${rect(0,0,3,3,"#1d1726",.2)}${put(0,2,"R")}${put(1,2,"B")}${put(1,1,"R")}${put(2,2,"R")}${put(2,1,"B")}${put(2,0,"R")}${front(3,3)}</svg>`; },
    standard: {}, options: [],
    how: ["Take turns to tap a column. Your disc falls to the lowest free place.",
      "The first to line up four discs wins: across, up and down, or diagonally.",
      "With two players, a full board is a draw.",
      "Three or four players get a bigger board. If it fills up before anyone lines up four, the most lines of three (shown beside each name) wins. If that's a tie, whoever got there first wins."],
    idle: p => threes(p) || (S.phase === "over" ? "" : "Waiting"),
    doing: (mine, p) => mine ? "Tap a column" : threes(p) || "Choosing",
    prompt: name => name ? `${name}, tap a column` : "Your turn, tap a column",
    draw(m) { board.setAttribute("viewBox", `-.25 -.25 ${m.cols+.5} ${m.rows+.6}`); board.parentNode.style.setProperty("--ratio", (m.cols+.5) / (m.rows+.6)); this.paint(m.cells.map((c,i) => m.events.some(e => e.cell === i) ? -1 : c)); },
    paint(cells) {
      let h = rect(-.05, -.05, S.cols+.1, S.rows+.1, "#1d1726", .3) + '<g class="discs">';
      cells.forEach((s,i) => { if (s >= 0) h += `<g transform="${put(i)}">${disc(COLOURS[s])}</g>`; });
      h += "</g>" + front(S.cols, S.rows);
      if (S.hints && myTurn()) for (let c = 0; c < S.cols; c++) { let r = S.rows - 1; while (r >= 0 && cells[r * S.cols + c] >= 0) r--; if (r >= 0) h += `<circle class="aim" cx="${c+.5}" cy="${r+.5}" r=".3" fill="none" stroke="${TONE[COLOURS[P(S.turn).slot]][0]}" stroke-width=".07" stroke-dasharray=".16 .12"/>`; }
      if (S.line.length) for (const i of S.line) { const [x,y] = at(i); h += `<circle class="winner" cx="${x}" cy="${y}" r=".43" fill="none" stroke="#fff" stroke-width=".1"/>`; }
      else if (S.last >= 0 && cells[S.last] >= 0) { const [x,y] = at(S.last); h += `<circle cx="${x}" cy="${y}" r=".43" fill="none" stroke="#fff6e4" stroke-width=".05"/>`; }
      board.innerHTML = h;
    },
    sync() { sent = false; this.paint(S.cells); },
    async play(ev) {
      for (const e of ev) if (e.type === "drop" && S) {
        for (const a of board.querySelectorAll(".aim")) a.remove();
        const [,y] = at(e.cell), ms = 130 + Math.sqrt(y) * 170, g = svgEl("g", board.querySelector(".discs"), `<g>${disc(COLOURS[P(e.player).slot])}</g>`); g.setAttribute("transform", put(e.cell));
        if (!calm) g.firstChild.animate([{transform:`translateY(${-y-.6}px)`, easing:"cubic-bezier(.5,0,1,.7)"},{transform:"none",offset:.75,easing:"ease-out"},{transform:"translateY(-.16px)",offset:.87,easing:"ease-in"},{transform:"none"}], {duration:ms*1.3});
        await wait(ms); beep([170,130], "triangle", .16); if (feels(e.player)) buzz(35); await wait(ms*.3 + 60);
      }
    },
    rank: p => (S.winner === p.id ? 1e6 : 0) + (p.threes == null ? p.slot == null ? -1 : 0 : p.threes),
    leftover(p, box) { if (p.threes != null) box.append(el("small","", threes(p))); },
  });
}
