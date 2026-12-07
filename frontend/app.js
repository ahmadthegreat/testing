let currentPlayer = localStorage.getItem("kadPlayer") || "guest";
let universities = [];
let state = null;
let trades = [];
const $ = id => document.getElementById(id);

async function api(path, values = null) {
  const options = values === null ? {method:"GET"} : {
    method:"POST", headers:{"Content-Type":"application/x-www-form-urlencoded"},
    body:new URLSearchParams(values).toString()
  };
  const response = await fetch("/api/" + path, {...options, cache:"no-store"});
  const data = await response.json();
  if (!response.ok) throw new Error(data.error || "Request failed.");
  return data;
}
function toast(message) {
  $("toast").textContent = message; $("toast").classList.add("show");
  clearTimeout(toast.timer); toast.timer = setTimeout(()=>$("toast").classList.remove("show"), 3000);
}
function rarityOrder(r) { return ({SSR:0,SR:1,R:2,N:3})[r] ?? 4; }
function cardMarkup(u, count=0, locked=false) {
  if (locked) return `<div class="card locked">?</div>`;
  return `<article class="card ${u.rarity}" data-card="${u.id}">
    <div class="rarity">${u.rarity}${count>1 ? " · ×"+count : ""}</div>
    <h3>${escapeHtml(u.name)}</h3><p>${escapeHtml(u.ab)}</p>
    <p>${escapeHtml(u.city)}</p><p>Established ${escapeHtml(u.year)}</p>
  </article>`;
}
function escapeHtml(s) {
  return String(s).replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
}
function updateHeader() {
  $("username").textContent = state.username;
  $("credits").textContent = state.credits.toLocaleString();
  let unique = 0;
  for (let i=0;i<state.owned.length;i++) if (state.owned[i]>0) unique++;
  $("collected").textContent = unique + " / " + universities.length;
  $("pity").textContent = (20-state.pity) + " more draws until a guaranteed SSR.";
  $("drawOne").disabled = state.credits < 160;
  $("drawTen").disabled = state.credits < 1600;
}
function renderCollection() {
  const ids = universities.map(u=>u.id).sort((a,b)=>
    rarityOrder(universities[a].rarity)-rarityOrder(universities[b].rarity) || a-b);
  $("collectionGrid").innerHTML = ids.map(id=>cardMarkup(universities[id],state.owned[id],state.owned[id]===0)).join("");
}
function renderResults(cards) {
  $("results").innerHTML = cards.map(c=>cardMarkup(universities[c.id],state.owned[c.id])).join("");
}
function renderTradeOptions() {
  const previousGive = $("give").value;
  const owned = universities.filter(u=>state.owned[u.id]>0);
  $("give").innerHTML = owned.map(u=>`<option value="${u.id}">${escapeHtml(u.ab)} · ${u.rarity} (×${state.owned[u.id]})</option>`).join("");
  if (owned.some(u=>String(u.id)===previousGive)) $("give").value = previousGive;
  renderWantOptions();
  $("postTrade").disabled = owned.length===0 || universities.length<2;
}
function renderWantOptions() {
  const giveId = $("give").value;
  const previousWant = $("want").value;
  const choices = universities.filter(u=>String(u.id)!==giveId);
  $("want").innerHTML = choices.map(u=>`<option value="${u.id}">${escapeHtml(u.ab)} · ${u.rarity}</option>`).join("");
  if (choices.some(u=>String(u.id)===previousWant)) $("want").value = previousWant;
}
async function refresh() {
  state = await api("state?player="+encodeURIComponent(currentPlayer));
  updateHeader(); renderCollection(); renderTradeOptions();
  trades = await api("trades"); renderTrades();
  const players = await api("players");
  $("playerList").innerHTML = players.map(p=>`<div class="player"><b>@${escapeHtml(p.username)}</b> — ${p.uniqueCards} unique cards</div>`).join("");
}

async function refreshSharedBoards() {
  try {
    trades = await api("trades");
    renderTrades();
    const players = await api("players");
    $("playerList").innerHTML = players.map(p=>`<div class="player"><b>@${escapeHtml(p.username)}</b> — ${p.uniqueCards} unique cards</div>`).join("");
  } catch (e) {
    // A temporary network interruption should not stop the game UI.
  }
}

function renderTrades() {
  const open = trades.filter(t=>t.status==="open");
  $("tradeList").innerHTML = open.length ? open.map(t=>{
    const g=universities[t.give], w=universities[t.want];
    const own=t.from.toLowerCase()===currentPlayer.toLowerCase();
    return `<div class="offer"><div class="mini">${cardMarkup(g,0,false)}</div><b>⇄</b><div class="mini">${cardMarkup(w,0,false)}</div>
      <div><b>@${escapeHtml(t.from)}</b><br><small>Offers ${escapeHtml(g.ab)} for ${escapeHtml(w.ab)}</small><br>
      ${own?`<button data-cancel="${t.id}">Cancel</button>`:`<button class="primary" data-accept="${t.id}">Accept</button>`}</div></div>`;
  }).join("") : `<p>No open offers yet.</p>`;
}
function showModal(html) {$("modalBody").innerHTML=html;$("modal").classList.remove("hidden");}
function hideModal() {$("modal").classList.add("hidden");}
function switchTab(tab) {
  document.querySelectorAll(".screen").forEach(s=>s.classList.add("hidden"));
  $(tab).classList.remove("hidden");
  document.querySelectorAll("nav button").forEach(b=>b.classList.toggle("active",b.dataset.tab===tab));
}
document.querySelectorAll("nav button").forEach(b=>b.addEventListener("click",()=>switchTab(b.dataset.tab)));
$("closeModal").onclick=hideModal;
$("give").addEventListener("change",renderWantOptions);
$("drawOne").onclick=()=>draw(1);
$("drawTen").onclick=()=>draw(10);
async function draw(count) {
  try {
    const result=await api("draw",{player:currentPlayer,count});
    state=result.state; updateHeader(); renderCollection(); renderResults(result.cards);
    toast("Draw complete.");
  } catch(e) { toast(e.message); }
}
$("free").onclick=async()=>{try{state=await api("free",{player:currentPlayer});updateHeader();toast("800 credits added.");}catch(e){toast(e.message);}};
$("postTrade").onclick=async()=>{
  try {
    if (!$("give").value || !$("want").value) throw new Error("You need a card to offer.");
    await api("trade",{player:currentPlayer,give:$("give").value,want:$("want").value});
    await refresh();toast("Offer posted.");
  } catch(e){toast(e.message);}
};
$("tradeList").addEventListener("click",async e=>{
  try {
    if(e.target.dataset.accept){await api("accept",{player:currentPlayer,id:e.target.dataset.accept});await refresh();toast("Trade completed.");}
    if(e.target.dataset.cancel){await api("cancel",{player:currentPlayer,id:e.target.dataset.cancel});await refresh();toast("Offer cancelled and card returned.");}
  }catch(err){toast(err.message);}
});
const cardChats = {};
document.addEventListener("click",e=>{
  const c=e.target.closest("[data-card]"); if(!c)return;
  const u=universities[Number(c.dataset.card)];
  if (!state || state.owned[u.id] < 1) return;
  cardChats[u.id] = cardChats[u.id] || [];
  const history = cardChats[u.id];
  showModal(`<h2>${escapeHtml(u.name)}</h2><p><b>${escapeHtml(u.ab)}</b> · ${escapeHtml(u.rarity)}</p>
    <p>${escapeHtml(u.city)} · Established ${escapeHtml(u.year)}</p><p>${escapeHtml(u.type)}</p>
    <hr><h3>Ask about this university</h3>
    <div id="aiTranscript" class="ai-transcript">${history.length ? history.map(m=>`<p class="ai-${m.role}"><b>${m.role==="user"?"You":"Assistant"}:</b> ${escapeHtml(m.text).replace(/\n/g,"<br>")}</p>`).join("") : "<p>Ask about courses, campus life, admissions, career paths or anything else about this university.</p>"}</div>
    <form id="aiForm" class="ai-form"><textarea id="aiQuestion" rows="3" maxlength="1200" placeholder="Ask a question..."></textarea><button class="primary" id="aiSend" type="submit">Ask AI</button></form>
    <p class="ai-note">AI answers may be inaccurate. Verify current fees, programmes and admission requirements with the university.</p>`);
  $("aiForm").onsubmit=async ev=>{
    ev.preventDefault();
    const question=$("aiQuestion").value.trim(); if(!question)return;
    const transcript=$("aiTranscript");
    history.push({role:"user",text:question});
    transcript.innerHTML += `<p class="ai-user"><b>You:</b> ${escapeHtml(question)}</p>`;
    $("aiQuestion").value=""; $("aiSend").disabled=true; $("aiSend").textContent="Thinking...";
    try {
      const conversation=history.slice(-8).map(m=>(m.role==="user"?"User":"Assistant")+": "+m.text).join("\n\n");
      const result=await api("ask",{player:currentPlayer,universityId:u.id,question:conversation});
      history.push({role:"assistant",text:result.answer});
      transcript.innerHTML += `<p class="ai-assistant"><b>Assistant:</b> ${escapeHtml(result.answer).replace(/\n/g,"<br>")}</p>`;
    } catch(err) {
      history.pop();
      transcript.innerHTML += `<p class="ai-error">${escapeHtml(err.message)}</p>`;
    } finally { $("aiSend").disabled=false; $("aiSend").textContent="Ask AI"; }
    transcript.scrollTop=transcript.scrollHeight;
  };
});
async function start() {
  try {
    universities=await api("universities");
    try { state=await api("state?player="+encodeURIComponent(currentPlayer)); }
    catch(e) {
      if(currentPlayer!=="guest") { currentPlayer="guest"; localStorage.setItem("kadPlayer","guest"); }
      state=await api("state?player=guest");
    }
    updateHeader(); renderCollection(); renderTradeOptions();
    trades=await api("trades");renderTrades();
    const players=await api("players");
    $("playerList").innerHTML=players.map(p=>`<div class="player"><b>@${escapeHtml(p.username)}</b> — ${p.uniqueCards} unique cards</div>`).join("");
    showModal(`<h2>Welcome to Kad Universiti</h2><p>Choose an existing player name or create a new one. Your game is saved by the Java server and shared with other players connected to this server.</p>
      <label>Player name <input id="playerName" value="${escapeHtml(currentPlayer)}" maxlength="16"></label>
      <p><button class="primary" id="usePlayer">Continue</button> <button id="newPlayer">Create new player</button></p>`);
    $("usePlayer").onclick=async()=>{const name=$("playerName").value.trim();try{state=await api("state?player="+encodeURIComponent(name));currentPlayer=name;localStorage.setItem("kadPlayer",name);hideModal();await refresh();}catch(e){toast(e.message);}};
    $("newPlayer").onclick=async()=>{const name=$("playerName").value.trim();try{state=await api("player",{name});currentPlayer=name;localStorage.setItem("kadPlayer",name);hideModal();await refresh();toast("Player created.");}catch(e){toast(e.message);}};
    // Keep the shared player list and trading board in sync across browsers.
    window.setInterval(refreshSharedBoards, 5000);
  } catch(e) { showModal(`<h2>Could not connect to the Java backend</h2><p>${escapeHtml(e.message)}</p><p>Start the server using run.bat (Windows) or run.sh (macOS/Linux).</p>`); }
}
start();
