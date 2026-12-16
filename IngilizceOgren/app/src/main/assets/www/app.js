"use strict";
// ================== VERİ ==================
const LEVELS = ["A1","A2","B1","B2","C1"];
const LEVEL_NAMES = {A1:"Başlangıç",A2:"Temel",B1:"Orta",B2:"Orta-üstü",C1:"İleri"};
const SRS_DAYS = [0,1,2,4,7,15,30,60];
const WORDS = []; const WORD_BY = {};
LEVELS.forEach(lv => (window.WORD_DATA[lv]||"").trim().split("\n").forEach(line => {
  const p = line.split("|"); if (p.length < 3) return;
  const en = p[0].trim(); if (WORD_BY[en]) return;
  const w = {en, tr:p[1].trim(), ex:p[2].trim(), level:lv}; WORDS.push(w); WORD_BY[en] = w;
}));
const SENTS = [];
LEVELS.forEach(lv => (window.SENTENCE_DATA[lv]||"").trim().split("\n").forEach(line => {
  const p = line.split("|"); if (p.length < 2) return; SENTS.push({en:p[0].trim(), tr:p[1].trim(), level:lv});
}));
const SPEAK_TOPICS = {
  A1:["Introduce yourself.","Talk about your family.","What do you eat for breakfast?","Describe your house.","What is your favourite colour and why?"],
  A2:["What did you do last weekend?","Describe your best holiday.","What are your plans for next week?","Describe your hometown.","What is your daily routine?"],
  B1:["What would you do if you had a million dollars?","Talk about a film you have seen recently.","Why are you learning English?","Describe a person you admire.","What are the advantages of living in a city?"],
  B2:["Is social media good or bad for young people?","Describe a challenge you have overcome.","How will technology change our lives in the future?","Should university education be free?"],
  C1:["To what extent should governments regulate artificial intelligence?","Discuss the pros and cons of remote work.","Is economic growth compatible with protecting the environment?"]
};

// ================== DURUM ==================
const KEY = "ingilizce_v1";
const defState = () => ({level:"A1", unlocked:["A1"], xp:0, streak:0, best:0, lastDay:"", days:{}, words:{}, grammar:{}, exams:{},
  tot:{ans:0, ok:0, tests:0}, settings:{rate:0.9, newPerDay:10, goal:60, remind:false, rh:20, rm:0}, welcomed:false});
let S;
try { S = Object.assign(defState(), JSON.parse(localStorage.getItem(KEY)||"{}")); S.settings = Object.assign(defState().settings, S.settings); }
catch(e){ S = defState(); }
function save(){ try{ localStorage.setItem(KEY, JSON.stringify(S)); }catch(e){} }

function dayKey(d){ d = d||new Date(); return d.getFullYear()+"-"+String(d.getMonth()+1).padStart(2,"0")+"-"+String(d.getDate()).padStart(2,"0"); }
function dayNum(d){ d = d||new Date(); return Math.floor((Date.UTC(d.getFullYear(),d.getMonth(),d.getDate()))/86400000); }
function today(){ const k = dayKey(); if(!S.days[k]) S.days[k] = {xp:0,newW:0,test:null,speak:0,listen:0,gram:0,video:false}; return S.days[k]; }
function curStreak(){ if(!S.lastDay) return 0; const y = new Date(); y.setDate(y.getDate()-1);
  return (S.lastDay===dayKey() || S.lastDay===dayKey(y)) ? S.streak : 0; }
function addXP(n){
  const t = today(); t.xp += n; S.xp += n;
  const k = dayKey();
  if (S.lastDay !== k) { const y = new Date(); y.setDate(y.getDate()-1);
    S.streak = (S.lastDay === dayKey(y)) ? S.streak+1 : 1; S.lastDay = k; S.best = Math.max(S.best, S.streak); }
  save(); renderStats();
}

// ================== SRS ==================
function wstate(en){ return S.words[en]; }
function isDue(en){ const s = S.words[en]; return s && s.due <= dayNum(); }
function dueWords(){ return WORDS.filter(w => isDue(w.en)); }
function learnedCount(lv){ return WORDS.filter(w => (!lv||w.level===lv) && S.words[w.en] && S.words[w.en].box>=3).length; }
function seenCount(lv){ return WORDS.filter(w => (!lv||w.level===lv) && S.words[w.en]).length; }
function grade(en, ok){
  if (!WORD_BY[en]) return;
  let s = S.words[en] || (S.words[en] = {box:0, due:dayNum(), ok:0, bad:0});
  if (ok){ s.box = Math.min(s.box+1, SRS_DAYS.length-1); s.ok++; }
  else { s.box = 1; s.bad++; }
  s.due = dayNum() + (ok ? SRS_DAYS[s.box] : 0);
  save();
}
function newWordsPool(){
  const lvls = S.unlocked.slice().sort((a,b)=>LEVELS.indexOf(a)-LEVELS.indexOf(b));
  const cur = WORDS.filter(w => w.level===S.level && !S.words[w.en]);
  if (cur.length) return cur;
  return WORDS.filter(w => lvls.includes(w.level) && !S.words[w.en]);
}

// ================== YARDIMCI ==================
const $ = s => document.querySelector(s);
const esc = s => String(s).replace(/&/g,"&amp;").replace(/</g,"&lt;").replace(/>/g,"&gt;").replace(/"/g,"&quot;").replace(/'/g,"&#39;");
const shuffle = a => { a = a.slice(); for(let i=a.length-1;i>0;i--){const j=Math.floor(Math.random()*(i+1)); [a[i],a[j]]=[a[j],a[i]];} return a; };
const pick = (a,n) => shuffle(a).slice(0,n);
const rnd = a => a[Math.floor(Math.random()*a.length)];
function toast(m){ const t=$("#toast"); t.textContent=m; t.classList.add("show"); clearTimeout(t._h); t._h=setTimeout(()=>t.classList.remove("show"),2200); }
function norm(s){ return String(s).toLowerCase().replace(/[’`]/g,"'").replace(/[^a-z0-9' ]/g," ").replace(/\s+/g," ").trim(); }
function wordsOf(s){ return norm(s).split(" ").filter(Boolean); }
function levelsUpTo(lv){ return LEVELS.slice(0, LEVELS.indexOf(lv)+1); }
function sayBtn(text, label){ return `<button class="say" data-say="${esc(text)}" aria-label="Dinle">${label||"🔊"}</button>`; }

// Karşılaştırma: hedef cümledeki kelimelerin ne kadarı söylendi (LCS)
function compareWords(target, said){
  const t = wordsOf(target), s = wordsOf(said);
  const m = t.length, n = s.length, L = Array.from({length:m+1},()=>new Array(n+1).fill(0));
  for(let i=m-1;i>=0;i--) for(let j=n-1;j>=0;j--) L[i][j] = t[i]===s[j] ? L[i+1][j+1]+1 : Math.max(L[i+1][j], L[i][j+1]);
  const hit = new Array(m).fill(false); let i=0,j=0;
  while(i<m && j<n){ if(t[i]===s[j]){hit[i]=true;i++;j++;} else if(L[i+1][j]>=L[i][j+1]) i++; else j++; }
  const score = m ? L[0][0]/Math.max(m, n*0.8) : 0;
  const html = target.split(/\s+/).map((tok,k)=>{ const ok = hit[k]; return `<span class="${ok?'w-ok':'w-miss'}">${esc(tok)}</span>`; }).join(" ");
  return {score:Math.min(1,score), html, hits:hit.filter(Boolean).length, total:m};
}

// ================== SES (Android köprüsü + tarayıcı yedeği) ==================
const A = window.Android;
function speak(text, rate){
  rate = rate || S.settings.rate;
  if (A && A.speak) { A.speak(String(text), rate); return; }
  if (window.speechSynthesis){ speechSynthesis.cancel(); const u = new SpeechSynthesisUtterance(text); u.lang="en-US"; u.rate=rate; speechSynthesis.speak(u); }
}
let speechCb = null;
window.onSpeechResult = function(json){
  let r; try{ r = typeof json==="string" ? JSON.parse(json) : json; }catch(e){ r = {ok:false,error:"Okunamadı"}; }
  const cb = speechCb; speechCb = null; if (cb) cb(r);
};
function listen(cb){
  speechCb = cb;
  if (A && A.listen) { A.listen("en-US"); return; }
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SR){ window.onSpeechResult({ok:false, error:"Bu cihazda ses tanıma yok."}); return; }
  const r = new SR(); r.lang="en-US"; r.maxAlternatives=5;
  r.onresult = e => { const res=[]; for(const alt of e.results[0]) res.push(alt.transcript); window.onSpeechResult({ok:true, results:res}); };
  r.onerror = e => window.onSpeechResult({ok:false, error:e.error});
  r.start();
}
function openUrl(u){ if (A && A.openUrl) A.openUrl(u); else window.open(u, "_blank"); }
document.addEventListener("click", e => { const b = e.target.closest("[data-say]"); if (b){ e.stopPropagation(); speak(b.dataset.say, b.dataset.rate ? +b.dataset.rate : undefined); } }, true);

// ================== YÖNLENDİRME ==================
let stack = [];
const SCREENS = {};
function go(name, arg, replace){ if (replace) stack.pop(); stack.push([name,arg]); render(); }
function tab(name){ stack = [[name]]; render(); }
function back(){
  if (Q && Q.active && !Q.finished && !confirm("Testten çıkmak istiyor musun? İlerleme kaybolur.")) return true;
  if (stack.length > 1){ stack.pop(); render(); return true; }
  if (stack[0][0] !== "home"){ tab("home"); return true; }
  return false;
}
window.onBackPressedJS = () => back() ? "1" : "0";
function render(){
  const [name, arg] = stack[stack.length-1];
  if (name !== "quiz" && Q) Q.active = false;
  const el = $("#main"); el.innerHTML = ""; window.scrollTo(0,0);
  SCREENS[name](el, arg);
  $("#backBtn").style.visibility = stack.length>1 ? "visible" : "hidden";
  const root = stack[0][0];
  document.querySelectorAll("nav button").forEach(b => b.classList.toggle("on", b.dataset.nav===root));
  renderStats();
}
function setTitle(t){ $("#title").textContent = t; }
function renderStats(){ $("#stats").innerHTML = `<span>🔥 ${curStreak()}</span><span>⭐ ${S.xp}</span>`; }
document.querySelectorAll("nav button").forEach(b => b.onclick = () => tab(b.dataset.nav));
$("#backBtn").onclick = back;

// ================== ANA SAYFA ==================
SCREENS.home = el => {
  setTitle("İngilizce Öğren");
  if (!S.welcomed) return welcome(el);
  const t = today(), g = S.settings.goal, due = dueWords().length;
  const nextG = GRAMMAR.find(x => x.level===S.level && !S.grammar[x.id]);
  const topics = VIDEO_TOPICS[S.level]; const topic = topics[dayNum() % topics.length];
  const pct = Math.min(100, Math.round(t.xp/g*100));
  const tasks = [
    {ic:"🆕", t:"Yeni kelimeler", d:`${t.newW} / ${S.settings.newPerDay} kelime`, done:t.newW>=S.settings.newPerDay, f:()=>go("learn")},
    {ic:"🔁", t:"Kelime tekrarı", d: due ? `${due} kelime tekrar bekliyor` : "Bugün tekrar yok 👍", done:due===0, f:()=>go("review")},
    {ic:"📝", t:"Günlük test", d: t.test ? `Sonuç: ${t.test[0]} / ${t.test[1]}` : "15 soru, karışık", done:!!t.test, f:()=>startDaily()},
    {ic:"🗣️", t:"Konuşma pratiği", d:`${t.speak} / 5 cümle`, done:t.speak>=5, f:()=>go("speak")},
    {ic:"🎧", t:"Dinle ve yaz", d:`${t.listen} / 5 cümle`, done:t.listen>=5, f:()=>go("dictation")},
    {ic:"📘", t:"Gramer dersi", d: nextG ? nextG.title : "Bu seviyenin dersleri bitti 🎉", done: t.gram>0 || !nextG, f:()=> nextG ? go("lesson", nextG.id) : tab("grammar")},
    {ic:"▶️", t:"Günün videosu", d:`YouTube: "${topic}"`, done:t.video, f:()=>{ t.video=true; addXP(10); save(); openUrl("https://www.youtube.com/results?search_query="+encodeURIComponent(topic+" english")); render(); }}
  ];
  const doneN = tasks.filter(x=>x.done).length;
  el.innerHTML = `
  <div class="hero">
    <div class="row"><div class="grow"><span class="lvl">${S.level} · ${LEVEL_NAMES[S.level]}</span>
      <div class="big" style="margin-top:6px">${t.xp} / ${g} XP</div><div class="small">Günlük hedef</div></div>
      <div class="center"><div style="font-size:34px">🔥</div><b>${curStreak()} gün</b></div></div>
    <div class="bar" style="margin-top:10px"><i style="width:${pct}%"></i></div>
    <div class="small" style="margin-top:6px">Bugünün planı: ${doneN} / ${tasks.length} tamamlandı</div>
  </div>
  <div id="tasks"></div>
  <div class="card"><div class="row"><div class="grow"><h3>Seviye ilerlemen</h3>
    <div class="mut">${S.level}: ${learnedCount(S.level)} / ${WORDS.filter(w=>w.level===S.level).length} kelime öğrenildi</div></div>
    <button class="btn sec" id="toLv">Seviyeler</button></div></div>`;
  const box = $("#tasks");
  tasks.forEach(x => { const d = document.createElement("div"); d.className = "task"+(x.done?" done":"");
    d.innerHTML = `<div class="ic">${x.ic}</div><div class="grow"><b>${x.t}</b><div class="mut small">${esc(x.d)}</div></div><div class="chk">${x.done?"✅":"›"}</div>`;
    d.onclick = x.f; box.appendChild(d); });
  $("#toLv").onclick = () => go("levels");
};
function welcome(el){
  el.innerHTML = `<div class="hero center"><div style="font-size:54px">🇬🇧</div><div class="big">Hoş geldin!</div>
  <p>Bu uygulama seni A1 seviyesinden başlayarak adım adım geliştirir: her gün yeni kelimeler, tekrarlar, testler, konuşma ve dinleme pratiği.</p></div>
  <div class="card"><h3>Nasıl başlamak istersin?</h3>
  <button class="btn block" id="w1">🌱 A1'den (sıfırdan) başla</button>
  <button class="btn block sec" id="w2">🎯 Seviye belirleme sınavına gir</button>
  <p class="mut small">Seviye sınavı 25 soru; sonuca göre uygun seviyeden başlarsın.</p></div>`;
  $("#w1").onclick = () => { S.welcomed = true; save(); render(); };
  $("#w2").onclick = () => { S.welcomed = true; save(); startPlacement(); };
}

// ================== KELİME ==================
SCREENS.words = el => {
  setTitle("Kelimeler");
  const due = dueWords().length;
  el.innerHTML = `
  <div class="card"><div class="row"><div class="grow"><h3>🆕 Yeni kelime öğren</h3><div class="mut small">Kartlarla öğren, sonra mini test</div></div><button class="btn" id="l1">Başla</button></div></div>
  <div class="card"><div class="row"><div class="grow"><h3>🔁 Tekrar et</h3><div class="mut small">${due} kelimenin tekrar zamanı geldi (aralıklı tekrar)</div></div><button class="btn" id="l2" ${due?"":"disabled"}>Tekrar</button></div></div>
  <div class="card"><div class="row"><div class="grow"><h3>⚡ Hızlı kelime testi</h3><div class="mut small">Öğrendiğin kelimelerden 10 soru</div></div><button class="btn" id="l3">Test</button></div></div>
  <div class="card"><h3>📖 Kelime listesi</h3>
    <div class="tabs" id="lvt">${LEVELS.map(l=>`<button data-l="${l}" class="${l===S.level?'on':''}">${l}</button>`).join("")}</div>
    <input type="text" id="srch" placeholder="Ara (İngilizce veya Türkçe)">
    <div class="list" id="wl"></div></div>`;
  $("#l1").onclick = () => go("learn"); $("#l2").onclick = () => go("review"); $("#l3").onclick = startWordQuiz;
  let lv = S.level;
  const draw = () => { const q = norm($("#srch").value);
    const ws = WORDS.filter(w => q ? (norm(w.en).includes(q) || w.tr.toLowerCase().includes(q)) : w.level===lv);
    $("#wl").innerHTML = ws.slice(0,300).map(w => { const s = S.words[w.en]; const st = !s ? "⚪" : s.box>=3 ? "🟢" : "🟡";
      return `<div class="it">${sayBtn(w.en)}<div class="grow"><b>${esc(w.en)}</b> <span class="mut small">${w.level}</span><div class="mut">${esc(w.tr)}</div></div><span>${st}</span></div>`; }).join("") || `<p class="mut">Bulunamadı.</p>`; };
  document.querySelectorAll("#lvt button").forEach(b => b.onclick = () => { lv = b.dataset.l; document.querySelectorAll("#lvt button").forEach(x=>x.classList.toggle("on", x===b)); draw(); });
  $("#srch").oninput = draw; draw();
  const lg = document.createElement("p"); lg.className="mut small center"; lg.textContent = "⚪ yeni · 🟡 öğreniliyor · 🟢 öğrenildi"; el.appendChild(lg);
};

SCREENS.learn = (el, st) => {
  setTitle("Yeni Kelimeler");
  if (!st){ const pool = newWordsPool(); if (!pool.length){ el.innerHTML = `<div class="card center"><h3>🎉 Tüm kelimeleri gördün!</h3><p class="mut">Seviye sınavına girip bir üst seviyeyi açabilirsin.</p><button class="btn" onclick="go('levels')">Seviyeler</button></div>`; return; }
    st = {list: pool.slice(0, Math.min(S.settings.newPerDay, 10)), i:0, flip:false}; stack[stack.length-1][1] = st; }
  const w = st.list[st.i];
  el.innerHTML = `<div class="mut small">Kart ${st.i+1} / ${st.list.length}</div><div class="bar" style="margin:6px 0 12px"><i style="width:${(st.i)/st.list.length*100}%"></i></div>
  <div class="card flash" id="fc"><span class="lvl">${w.level}</span><div class="en">${esc(w.en)}</div>${sayBtn(w.en)}
    <div class="tr">${esc(w.tr)}</div><div class="ex">"${esc(w.ex)}"</div><div style="margin-top:8px">${sayBtn(w.ex,"💬")} <button class="say" data-say="${esc(w.ex)}" data-rate="0.6">🐢</button></div></div>
  <button class="btn block" id="nx">${st.i < st.list.length-1 ? "Sonraki kelime ›" : "Mini teste geç ›"}</button>`;
  speak(w.en);
  $("#nx").onclick = () => {
    grade(w.en, true); S.words[w.en].box = 1; S.words[w.en].due = dayNum()+1; today().newW++; addXP(3);
    if (st.i < st.list.length-1){ st.i++; render(); }
    else { const qs = shuffle(st.list.flatMap(x => [qVocab(x, true)])).concat(shuffle(st.list).slice(0,4).map(x=>qListen(x)));
      startQuiz({title:"Mini Test", items:qs, replace:true}); }
  };
};

SCREENS.review = (el, st) => {
  setTitle("Tekrar");
  if (!st){ const d = shuffle(dueWords()).slice(0,20); if (!d.length){ el.innerHTML = `<div class="card center"><h3>👍 Şu an tekrar edilecek kelime yok</h3><p class="mut">Yeni kelimeler öğrenebilirsin.</p><button class="btn" onclick="go('learn')">Yeni kelimeler</button></div>`; return; }
    st = {list:d, i:0, flip:false, ok:0}; stack[stack.length-1][1] = st; }
  if (st.i >= st.list.length){ el.innerHTML = `<div class="card center"><div class="score">✅</div><h3>Tekrar bitti!</h3><p>${st.ok} / ${st.list.length} kelimeyi bildin.</p><button class="btn" onclick="tab('home')">Ana sayfa</button></div>`; return; }
  const w = st.list[st.i];
  el.innerHTML = `<div class="mut small">Kart ${st.i+1} / ${st.list.length}</div><div class="bar" style="margin:6px 0 12px"><i style="width:${st.i/st.list.length*100}%"></i></div>
  <div class="card flash" id="fc"><div class="en">${esc(w.en)}</div>${sayBtn(w.en)}
   ${st.flip ? `<div class="tr">${esc(w.tr)}</div><div class="ex">"${esc(w.ex)}"</div>` : `<p class="mut">Anlamını hatırla, sonra karta dokun</p>`}</div>
  ${st.flip ? `<div class="row"><button class="btn bad grow" id="no">❌ Bilemedim</button><button class="btn ok grow" id="yes">✅ Bildim</button></div>` : `<button class="btn block" id="fl">Anlamı göster</button>`}`;
  if (!st.flip) speak(w.en);
  const flip = () => { st.flip = true; render(); };
  if (!st.flip){ $("#fl").onclick = flip; $("#fc").onclick = flip; }
  else { $("#yes").onclick = () => { grade(w.en,true); st.ok++; addXP(5); st.i++; st.flip=false; render(); };
         $("#no").onclick = () => { grade(w.en,false); st.i++; st.flip=false; render(); }; }
};

// ================== SORU ÜRETİCİLER ==================
function distract(w, field, n){ const same = WORDS.filter(x => x.en!==w.en && x.level===w.level && x[field]!==w[field]);
  const pool = same.length>=n ? same : WORDS.filter(x => x.en!==w.en && x[field]!==w[field]); return pick(pool, n).map(x=>x[field]); }
function mc(prompt, right, wrongs, extra){ const opts = shuffle([right, ...wrongs]); return Object.assign({type:"mc", prompt, options:opts, answer:opts.indexOf(right)}, extra||{}); }
function qVocab(w, enToTr){
  if (enToTr === undefined) enToTr = Math.random()<0.5;
  return enToTr ? mc(`"${w.en}" ne demek?`, w.tr, distract(w,"tr",3), {say:w.en, word:w.en, explain:`${w.en} = ${w.tr}<br><i>${esc(w.ex)}</i>`})
                : mc(`"${w.tr}" İngilizcesi hangisi?`, w.en, distract(w,"en",3), {word:w.en, explain:`${w.tr} = ${w.en}<br><i>${esc(w.ex)}</i>`});
}
function qListen(w){ return mc("🎧 Dinle: Hangi kelimeyi duydun?", w.en, distract(w,"en",3), {say:w.en, autoSay:true, word:w.en, explain:`${w.en} = ${w.tr}`}); }
function qSpell(w){ return {type:"type", prompt:"🎧 Dinle ve yaz", sub:`İpucu: ${w.tr}`, say:w.en, autoSay:true, answer:w.en, word:w.en, explain:`${w.en} = ${w.tr}`}; }
function qFill(w){
  const re = new RegExp("\\b"+w.en.replace(/[.*+?^${}()|[\]\\]/g,"\\$&")+"\\b","i");
  if (!re.test(w.ex)) return null;
  return mc(w.ex.replace(re, "_____"), w.en, distract(w,"en",3), {sub:"Boşluğa hangi kelime gelir?", word:w.en, explain:`<i>${esc(w.ex)}</i><br>${w.en} = ${w.tr}`});
}
function qGrammar(q, lessonTitle){ return {type:"mc", prompt:q[0], options:q[1], answer:q[2], sub:lessonTitle, explain:q[3]}; }
function qOrder(s){ const toks = s.en.split(/\s+/); return {type:"order", prompt:"Cümleyi kur", sub:s.tr, tiles:shuffle(toks), answer:s.en, say:s.en}; }
function qDict(s){ return {type:"type", prompt:"🎧 Dinle ve cümleyi yaz", sub:s.tr, say:s.en, autoSay:true, answer:s.en, sentence:true}; }

function wordsForQuiz(lv, n){
  const lvls = levelsUpTo(lv);
  const due = shuffle(dueWords().filter(w => lvls.includes(w.level)));
  const seen = shuffle(WORDS.filter(w => lvls.includes(w.level) && S.words[w.en] && !isDue(w.en)));
  const cur = shuffle(WORDS.filter(w => w.level===lv));
  const out = []; for (const w of [...due, ...seen, ...cur]) { if (out.length>=n) break; if (!out.includes(w)) out.push(w); }
  return out;
}
function grammarQs(lvls, n){ const all = []; GRAMMAR.filter(g => lvls.includes(g.level)).forEach(g => g.q.forEach(q => all.push(qGrammar(q, g.title)))); return pick(all, n); }
function sentQs(lvls, n, fn){ return pick(SENTS.filter(s => lvls.includes(s.level)), n).map(fn); }

function startDaily(){
  const lv = S.level, ws = wordsForQuiz(lv, 10);
  const items = [];
  ws.slice(0,5).forEach(w => items.push(qVocab(w)));
  ws.slice(5,7).forEach(w => items.push(qListen(w)));
  ws.slice(7,9).forEach(w => items.push(qSpell(w)));
  const f = ws.slice(9).map(qFill).filter(Boolean); items.push(...f);
  items.push(...grammarQs([lv], 3), ...sentQs([lv], 2, qOrder));
  while (items.length < 15) items.push(qVocab(rnd(WORDS.filter(w=>w.level===lv))));
  startQuiz({title:"Günlük Test", items:shuffle(items).slice(0,15), onDone:(ok,n)=>{ const t=today(); if(!t.test || ok>t.test[0]) t.test=[ok,n]; S.tot.tests++; save(); }});
}
function startWordQuiz(){
  const seen = WORDS.filter(w => S.words[w.en]);
  const base = seen.length >= 4 ? seen : WORDS.filter(w => w.level===S.level);
  startQuiz({title:"Kelime Testi", items:pick(base,10).map(w => rnd([qVocab, qVocab, qListen, qSpell])(w))});
}
function startExam(lv){
  const ws = pick(WORDS.filter(w=>w.level===lv), 10);
  const items = [...ws.slice(0,6).map(w=>qVocab(w)), ...ws.slice(6,8).map(qListen), ...ws.slice(8).map(w=>qFill(w)||qVocab(w)),
    ...grammarQs([lv], 8), ...sentQs([lv], 2, qOrder)];
  startQuiz({title:`${lv} Seviye Sınavı`, items:shuffle(items), noSrs:true, onDone:(ok,n)=>{
    const p = Math.round(ok/n*100); S.exams[lv] = Math.max(S.exams[lv]||0, p);
    const nx = LEVELS[LEVELS.indexOf(lv)+1];
    if (p >= 75 && nx){ if(!S.unlocked.includes(nx)) S.unlocked.push(nx); S.level = nx; save(); return `🎉 Tebrikler! %${p} ile geçtin. Yeni seviyen: <b>${nx}</b>`; }
    save(); return p>=75 ? `🎉 %${p} — En üst seviyeyi tamamladın!` : `Geçmek için %75 gerekli. Senin puanın: %${p}. Tekrar ve testlerle çalışıp yeniden dene!`; }});
}
function startPlacement(){
  const items = [];
  LEVELS.forEach(lv => { const g = grammarQs([lv], 3), v = pick(WORDS.filter(w=>w.level===lv), 2).map(w=>qVocab(w,false));
    [...g, ...v].forEach(q => { q.lv = lv; items.push(q); }); });
  startQuiz({title:"Seviye Belirleme", items, noSrs:true, placement:true, onDone:(ok,n,res)=>{
    let lv = "A1";
    for (const L of LEVELS){ const r = res.filter(x=>x.lv===L); const c = r.filter(x=>x.ok).length; if (c >= 4){ const nx = LEVELS[LEVELS.indexOf(L)+1]; lv = nx || L; } else break; }
    S.level = lv; S.unlocked = levelsUpTo(lv); save();
    return `Önerilen başlangıç seviyen: <b>${lv} – ${LEVEL_NAMES[lv]}</b>`; }});
}

// ================== TEST MOTORU ==================
let Q = null;
function startQuiz(o){ Q = Object.assign({i:0, ok:0, res:[], answered:false, active:true, finished:false, built:[]}, o); go("quiz", null, o.replace); }
SCREENS.quiz = el => {
  if (!Q) return tab("home");
  setTitle(Q.title); Q.active = true;
  if (Q.finished) return quizEnd(el);
  const q = Q.items[Q.i], n = Q.items.length;
  let body = `<div class="row mut small"><div class="grow">Soru ${Q.i+1} / ${n}</div><div>✅ ${Q.ok}  ❌ ${Q.i-Q.ok+(Q.answered?0:0)}</div></div>
  <div class="bar" style="margin:6px 0 12px"><i style="width:${Q.i/n*100}%"></i></div><div class="card">
  ${q.sub ? `<div class="mut small">${esc(q.sub)}</div>` : ""}
  <div class="row"><div class="q grow">${esc(q.prompt).replace("_____","<u>_____</u>")}</div>${q.say ? sayBtn(q.say) + (q.type!=="mc"||q.autoSay ? ` <button class="say" data-say="${esc(q.say)}" data-rate="0.55">🐢</button>`:"") : ""}</div>`;
  if (q.type === "mc") body += `<div class="opts">${q.options.map((o,k)=>`<button class="opt" data-k="${k}">${esc(o)}</button>`).join("")}</div>`;
  if (q.type === "type") body += `<input type="text" id="ans" autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="Buraya yaz..."><button class="btn block" id="chk">Kontrol et</button>`;
  if (q.type === "order") body += `<div class="tiles built" id="bt"></div><div class="tiles" id="pool"></div><button class="btn block" id="chk">Kontrol et</button>`;
  body += `<div id="fbk"></div></div>`;
  el.innerHTML = body;
  if (q.autoSay) setTimeout(()=>speak(q.say), 250);
  if (q.type === "mc") el.querySelectorAll(".opt").forEach(b => b.onclick = () => answer(+b.dataset.k === q.answer, b));
  if (q.type === "type"){ const inp = $("#ans"); $("#chk").onclick = () => checkType(inp.value); inp.onkeydown = e => { if (e.key==="Enter") checkType(inp.value); }; }
  if (q.type === "order"){ Q.built = []; drawTiles(); $("#chk").onclick = () => { const s = Q.built.map(k=>q.tiles[k]).join(" "); answer(norm(s)===norm(q.answer), null, `Doğrusu: <b>${esc(q.answer)}</b>`); }; }
};
function drawTiles(){
  const q = Q.items[Q.i];
  $("#bt").innerHTML = Q.built.map((k,ix)=>`<button class="tile" data-b="${ix}">${esc(q.tiles[k])}</button>`).join("");
  $("#pool").innerHTML = q.tiles.map((t,k)=>`<button class="tile ${Q.built.includes(k)?'used':''}" data-p="${k}">${esc(t)}</button>`).join("");
  document.querySelectorAll("[data-p]").forEach(b => b.onclick = () => { if (Q.answered) return; Q.built.push(+b.dataset.p); drawTiles(); });
  document.querySelectorAll("[data-b]").forEach(b => b.onclick = () => { if (Q.answered) return; Q.built.splice(+b.dataset.b,1); drawTiles(); });
}
function checkType(v){
  const q = Q.items[Q.i]; if (!v.trim()) return toast("Önce bir şey yaz 🙂");
  if (q.sentence){ const c = compareWords(q.answer, v); answer(c.score >= 0.85, null, `Doğrusu: ${c.html}<br>Benzerlik: %${Math.round(c.score*100)}`); }
  else answer(norm(v)===norm(q.answer), null, `Doğrusu: <b>${esc(q.answer)}</b>`);
}
function answer(ok, btn, extra){
  if (Q.answered) return; Q.answered = true;
  const q = Q.items[Q.i];
  S.tot.ans++; if (ok){ Q.ok++; S.tot.ok++; addXP(10); }
  if (q.word && !Q.noSrs) grade(q.word, ok);
  Q.res.push({ok, q, lv:q.lv});
  if (q.type === "mc") document.querySelectorAll(".opt").forEach((b,k) => { b.disabled = true; if (k===q.answer) b.classList.add("right"); else if (b===btn) b.classList.add("wrong"); });
  if (!ok && q.say && q.type!=="mc") speak(q.say);
  if (ok && Math.random()<0.3) speak(rnd(["Great!","Well done!","Excellent!","Perfect!","Good job!"]));
  const msg = ok ? rnd(["Harika! 🎉","Doğru! 👏","Süper! ⭐","Aynen böyle! 💪"]) : "Yanlış 😕";
  $("#fbk").innerHTML = `<div class="fb ${ok?'ok':'bad'}"><b>${msg}</b>${extra?`<br>${extra}`:""}${q.explain?`<br>${q.explain}`:""}</div>
    <button class="btn block" id="nxt">${Q.i < Q.items.length-1 ? "Devam ›" : "Sonucu gör"}</button>`;
  save();
  const nb = $("#nxt"); nb.scrollIntoView({behavior:"smooth", block:"center"});
  nb.onclick = () => { Q.answered = false; if (Q.i < Q.items.length-1){ Q.i++; render(); } else { Q.finished = true; Q.msg = Q.onDone ? Q.onDone(Q.ok, Q.items.length, Q.res) : ""; render(); } };
}
function quizEnd(el){
  const n = Q.items.length, p = Math.round(Q.ok/n*100);
  const wrong = Q.res.filter(r=>!r.ok);
  el.innerHTML = `<div class="card center"><div style="font-size:52px">${p>=80?"🏆":p>=50?"👍":"💪"}</div><div class="score">%${p}</div>
  <p><b>${Q.ok}</b> / ${n} doğru · +${Q.ok*10} XP</p>${Q.msg?`<p>${Q.msg}</p>`:""}
  <button class="btn block" id="hm">Ana sayfa</button></div>
  ${wrong.length ? `<div class="card"><h3>Yanlışların</h3>${wrong.map(r=>`<div class="exm"><div class="grow"><div>${esc(r.q.prompt)}</div><div class="w-ok small">${esc(r.q.type==="mc"?r.q.options[r.q.answer]:r.q.answer)}</div></div>${r.q.say?sayBtn(r.q.say):""}</div>`).join("")}</div>`:""}`;
  $("#hm").onclick = () => { Q = null; tab("home"); };
}

// ================== PRATİK ==================
SCREENS.practice = el => {
  setTitle("Pratik");
  const items = [
    ["🗣️","Konuşma: cümle tekrarı","Dinle, tekrar et, telaffuzunu puanla","speak"],
    ["💬","Rol yapma diyalogları","Gerçek hayattan sahnelerde konuş","dialogs"],
    ["🎙️","Serbest konuşma","Bir soruya İngilizce cevap ver","free"],
    ["🎧","Dinle ve yaz (dikte)","Duyduğun cümleyi yaz","dictation"],
    ["🧩","Cümle kurma","Karışık kelimelerden cümle oluştur","order"],
    ["⚡","Hızlı kelime testi","10 soru","wq"]];
  el.innerHTML = items.map(x=>`<div class="task" data-g="${x[3]}"><div class="ic">${x[0]}</div><div class="grow"><b>${x[1]}</b><div class="mut small">${x[2]}</div></div><div class="chk">›</div></div>`).join("")
   + `<p class="mut small">💡 Konuşma için telefonunda Google ses tanıma (Google uygulaması) açık olmalı. İnternet bağlantısı tanımayı iyileştirir.</p>`;
  el.querySelectorAll("[data-g]").forEach(d => d.onclick = () => { const g = d.dataset.g;
    if (g==="order") startQuiz({title:"Cümle Kurma", items:sentQs(levelsUpTo(S.level).slice(-2), 8, qOrder)});
    else if (g==="wq") startWordQuiz(); else go(g); });
};

SCREENS.speak = (el, st) => {
  setTitle("Konuşma Pratiği");
  if (!st){ st = {list: shuffle(SENTS.filter(s => s.level===S.level)).concat(shuffle(SENTS.filter(s => levelsUpTo(S.level).includes(s.level) && s.level!==S.level))), i:0}; stack[stack.length-1][1] = st; }
  const s = st.list[st.i % st.list.length];
  el.innerHTML = `<div class="mut small">Cümle ${st.i+1} · Bugün: ${today().speak} / 5</div>
  <div class="card center"><div class="mut">${esc(s.tr)}</div><div class="q" style="font-size:24px">${esc(s.en)}</div>
   <div class="row" style="justify-content:center">${sayBtn(s.en)} <button class="say" data-say="${esc(s.en)}" data-rate="0.55">🐢</button></div>
   <p class="mut small">Önce dinle, sonra mikrofona bas ve cümleyi söyle.</p>
   <button class="mic" id="mic">🎤</button><div id="res" style="margin-top:12px"></div></div>
  <div class="row"><button class="btn sec grow" id="skip">Geç</button><button class="btn grow" id="nx">Sonraki ›</button></div>`;
  $("#skip").onclick = $("#nx").onclick = () => { st.i++; render(); };
  $("#mic").onclick = () => doListen($("#mic"), $("#res"), s.en, sc => { if (sc >= 0.7){ today().speak++; addXP(15); } });
};
function doListen(mic, out, target, done){
  mic.classList.add("listening"); out.innerHTML = `<p class="mut">Dinleniyor... konuş 🎙️</p>`;
  listen(r => {
    mic.classList.remove("listening");
    if (!r.ok){ out.innerHTML = `<div class="fb bad">${esc(r.error||"Ses alınamadı")}. Tekrar dene.</div>`; return; }
    let best = null; (r.results||[]).forEach(t => { const c = compareWords(target, t); if (!best || c.score > best.c.score) best = {t, c}; });
    if (!best){ out.innerHTML = `<div class="fb bad">Bir şey duyulamadı.</div>`; return; }
    const p = Math.round(best.c.score*100), ok = p >= 70;
    out.innerHTML = `<div class="score" style="font-size:36px;color:${ok?'var(--ok)':'var(--warn)'}">%${p}</div>
      <div>${best.c.html}</div><div class="mut small" style="margin-top:6px">Duyulan: "${esc(best.t)}"</div>
      <div class="fb ${ok?'ok':'bad'}">${p>=90?"Mükemmel telaffuz! 🌟":ok?"Güzel! 👏 Kırmızı kelimelere dikkat.":"Biraz daha pratik yapalım. 🐢 ile yavaş dinleyip tekrar dene."}</div>`;
    if (done) done(best.c.score);
  });
}

SCREENS.dialogs = el => {
  setTitle("Diyaloglar");
  el.innerHTML = DIALOGS.map((d,k)=>{ const lock = !S.unlocked.includes(d.level);
    return `<div class="task ${lock?'lock':''}" data-k="${k}"><div class="ic">💬</div><div class="grow"><b>${esc(d.title)}</b><div class="mut small">${d.level}${lock?" · kilitli":""}</div></div><div class="chk">${lock?"🔒":"›"}</div></div>`; }).join("");
  el.querySelectorAll("[data-k]").forEach(d => d.onclick = () => { const D = DIALOGS[+d.dataset.k]; if (!S.unlocked.includes(D.level)) return toast("Bu diyalog için "+D.level+" seviyesini aç."); go("dialog", {k:+d.dataset.k, i:0, scores:[]}); });
};
SCREENS.dialog = (el, st) => {
  const D = DIALOGS[st.k]; setTitle(D.title);
  const lines = D.lines.slice(0, st.i+1);
  el.innerHTML = `<div class="card"><div class="mut small">Sen <b>B</b> rolündesin. A'nın repliğini dinle, sonra kendi repliğini söyle.</div>
   ${lines.map((l,k)=>`<div class="bubble ${l[0]==='A'?'a':'b'} ${k===st.i?'cur':''}"><b>${l[0]}:</b> ${esc(l[1])} ${sayBtn(l[1])}</div>`).join("")}</div>
   <div id="ctl" class="card center"></div>`;
  const cur = D.lines[st.i], ctl = $("#ctl");
  if (!cur){ const avg = st.scores.length ? Math.round(st.scores.reduce((a,b)=>a+b,0)/st.scores.length*100) : 0;
    ctl.innerHTML = `<div class="score">%${avg}</div><p>Diyalog tamamlandı! 🎉</p><button class="btn" id="again">Tekrar</button> <button class="btn sec" id="out">Diğer diyaloglar</button>`;
    $("#again").onclick = () => go("dialog", {k:st.k, i:0, scores:[]}, true); $("#out").onclick = back; return; }
  if (cur[0] === "A"){ speak(cur[1]); ctl.innerHTML = `<button class="btn" id="go">Devam ›</button>`; $("#go").onclick = () => { st.i++; render(); }; }
  else { ctl.innerHTML = `<p class="mut">Şimdi sen söyle:</p><button class="mic" id="mic">🎤</button><div id="res"></div><div class="row" style="margin-top:8px"><button class="btn sec grow" id="sk">Geç</button><button class="btn grow" id="go" disabled>Devam ›</button></div>`;
    $("#sk").onclick = () => { st.scores.push(0); st.i++; render(); };
    $("#mic").onclick = () => doListen($("#mic"), $("#res"), cur[1], sc => { $("#go").disabled = false; $("#go").onclick = () => { st.scores.push(sc); if (sc>=0.7) addXP(10); st.i++; render(); }; }); }
};
SCREENS.free = (el, st) => {
  setTitle("Serbest Konuşma");
  if (!st){ st = {topic: rnd(SPEAK_TOPICS[S.level])}; stack[stack.length-1][1] = st; }
  el.innerHTML = `<div class="card center"><div class="mut">Soru (${S.level})</div><div class="q">${esc(st.topic)}</div>${sayBtn(st.topic)}
   <p class="mut small">En az 2-3 cümleyle cevap ver. Konuşman yazıya çevrilir, kelime sayın ve kullandığın yeni kelimeler gösterilir.</p>
   <button class="mic" id="mic">🎤</button><div id="res" style="margin-top:10px;text-align:left"></div></div>
   <button class="btn block sec" id="nt">Başka soru</button>`;
  $("#nt").onclick = () => { st.topic = rnd(SPEAK_TOPICS[S.level]); render(); };
  $("#mic").onclick = () => { const mic = $("#mic"); mic.classList.add("listening"); $("#res").innerHTML = `<p class="mut center">Dinleniyor...</p>`;
    listen(r => { mic.classList.remove("listening");
      if (!r.ok || !r.results || !r.results.length) { $("#res").innerHTML = `<div class="fb bad">${esc(r.error||"Ses alınamadı")}</div>`; return; }
      const t = r.results[0], ws = wordsOf(t), known = [...new Set(ws.filter(x => WORD_BY[x] && x.length>3))];
      $("#res").innerHTML = `<div class="card" style="background:#f9fafb">"${esc(t)}"</div><p><b>${ws.length}</b> kelime söyledin. ${ws.length>=15?"Harika, uzun bir cevap! 🌟":ws.length>=7?"İyi! Daha da uzatmayı dene.":"Daha uzun cümleler kurmayı dene."}</p>
        ${known.length?`<p class="mut small">Listeden kullandığın kelimeler: ${known.map(esc).join(", ")}</p>`:""}`;
      if (ws.length >= 5){ today().speak++; addXP(Math.min(30, ws.length)); } }); };
};
SCREENS.dictation = (el, st) => {
  setTitle("Dinle ve Yaz");
  if (!st){ st = {list: shuffle(SENTS.filter(s => levelsUpTo(S.level).slice(-2).includes(s.level))), i:0, done:false}; stack[stack.length-1][1] = st; }
  const s = st.list[st.i % st.list.length];
  el.innerHTML = `<div class="mut small">Cümle ${st.i+1} · Bugün: ${today().listen} / 5</div>
  <div class="card center"><p>Cümleyi dinle ve aşağıya yaz.</p><div class="row" style="justify-content:center">${sayBtn(s.en)} <button class="say" data-say="${esc(s.en)}" data-rate="0.55">🐢</button></div>
  <input type="text" id="ans" autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="Duyduğunu yaz..." style="margin-top:12px">
  <button class="btn block" id="chk">Kontrol et</button><div id="res"></div></div>
  <button class="btn block sec" id="nx">Sonraki ›</button>`;
  setTimeout(()=>speak(s.en), 300);
  $("#nx").onclick = () => { st.i++; render(); };
  $("#chk").onclick = () => { const v = $("#ans").value; if (!v.trim()) return toast("Önce yaz 🙂");
    const c = compareWords(s.en, v), p = Math.round(c.score*100);
    $("#res").innerHTML = `<div class="fb ${p>=85?'ok':'bad'}"><b>%${p}</b><br>${c.html}<br><span class="small">${esc(s.tr)}</span></div>`;
    if (!st.done){ st.done = true; if (p>=60){ today().listen++; addXP(p>=85?15:8); } }
    $("#nx").onclick = () => { st.i++; st.done=false; render(); }; };
};

// ================== GRAMER ==================
SCREENS.grammar = el => {
  setTitle("Gramer");
  el.innerHTML = LEVELS.map(lv => { const lock = !S.unlocked.includes(lv); const gs = GRAMMAR.filter(g=>g.level===lv);
    return `<h3 style="margin:14px 4px 8px">${lv} · ${LEVEL_NAMES[lv]} ${lock?"🔒":""}</h3>` + gs.map(g => { const sc = S.grammar[g.id];
      return `<div class="task ${lock?'lock':''} ${sc!=null?'done':''}" data-id="${g.id}"><div class="ic">📘</div><div class="grow"><b>${esc(g.title)}</b><div class="mut small">${sc!=null?`Alıştırma: %${sc}`:"Henüz çalışılmadı"}</div></div><div class="chk">${sc!=null?"✅":lock?"🔒":"›"}</div></div>`; }).join(""); }).join("");
  el.querySelectorAll("[data-id]").forEach(d => d.onclick = () => { const g = GRAMMAR.find(x=>x.id===d.dataset.id);
    if (!S.unlocked.includes(g.level)) return toast(g.level+" seviyesi kilitli. Önceki seviyenin sınavını geç."); go("lesson", g.id); });
};
SCREENS.lesson = (el, id) => {
  const g = GRAMMAR.find(x=>x.id===id); setTitle(g.title);
  el.innerHTML = `<div class="card lesson"><span class="lvl">${g.level}</span><h3 style="margin-top:8px">${esc(g.title)}</h3>${g.text}</div>
  <div class="card"><h3>Örnekler</h3>${g.ex.map(x=>`<div class="exm">${sayBtn(x)}<div class="grow">${esc(x)}</div></div>`).join("")}</div>
  <button class="btn block" id="pr">✏️ Alıştırma yap (${g.q.length} soru)</button>`;
  $("#pr").onclick = () => startQuiz({title:g.title, items:shuffle(g.q.map(q=>qGrammar(q, g.title))), onDone:(ok,n)=>{ const p = Math.round(ok/n*100); S.grammar[g.id] = Math.max(S.grammar[g.id]||0, p); today().gram++; save(); return p>=80?"Bu konuyu iyi anladın! ✅":"Konuyu bir kez daha okuyup tekrar deneyebilirsin."; }});
};

// ================== DAHA ==================
SCREENS.more = el => {
  setTitle("Daha fazla");
  const it = [["🏔️","Seviyeler ve sınavlar","levels"],["🌐","İnternet kaynakları (video, site)","resources"],["📊","İstatistikler","stats"],["⚙️","Ayarlar","settings"]];
  el.innerHTML = it.map(x=>`<div class="task" data-g="${x[2]}"><div class="ic">${x[0]}</div><div class="grow"><b>${x[1]}</b></div><div class="chk">›</div></div>`).join("");
  el.querySelectorAll("[data-g]").forEach(d => d.onclick = () => go(d.dataset.g));
};
SCREENS.levels = el => {
  setTitle("Seviyeler");
  el.innerHTML = `<div class="card"><div class="row"><div class="grow"><h3>🎯 Seviye belirleme sınavı</h3><div class="mut small">25 soru, A1'den C1'e</div></div><button class="btn sec" id="pl">Başla</button></div></div>` +
  LEVELS.map(lv => { const un = S.unlocked.includes(lv), tot = WORDS.filter(w=>w.level===lv).length, l = learnedCount(lv), sn = seenCount(lv);
    const gs = GRAMMAR.filter(g=>g.level===lv), gd = gs.filter(g=>S.grammar[g.id]!=null).length;
    return `<div class="card ${un?'':'lock'}"><div class="row"><div class="grow"><h3>${lv===S.level?"📍 ":""}${lv} · ${LEVEL_NAMES[lv]} ${un?"":"🔒"}</h3>
      <div class="mut small">Kelime: ${l} öğrenildi, ${sn} görüldü / ${tot} · Gramer: ${gd} / ${gs.length}${S.exams[lv]!=null?` · Sınav: %${S.exams[lv]}`:""}</div></div></div>
      <div class="bar ok" style="margin:8px 0"><i style="width:${tot?l/tot*100:0}%"></i></div>
      ${un ? `<div class="row"><button class="btn grow" data-ex="${lv}">Seviye sınavı</button>${lv!==S.level?`<button class="btn sec grow" data-sw="${lv}">Bu seviyeye geç</button>`:""}</div>` : `<div class="mut small">Açmak için bir önceki seviyenin sınavından %75 al.</div>`}</div>`; }).join("");
  $("#pl").onclick = startPlacement;
  el.querySelectorAll("[data-ex]").forEach(b => b.onclick = () => startExam(b.dataset.ex));
  el.querySelectorAll("[data-sw]").forEach(b => b.onclick = () => { S.level = b.dataset.sw; save(); toast("Seviyen: "+S.level); render(); });
};
SCREENS.resources = el => {
  setTitle("İnternet Kaynakları");
  el.innerHTML = `<p class="mut small">Bağlantılar telefonunun tarayıcısında / YouTube uygulamasında açılır. Seviyene uygun olanlarla başla.</p>` +
   RESOURCES.map(c => `<h3 style="margin:14px 4px 8px">${c.cat}</h3>` + c.items.map(r => `<div class="task" data-u="${esc(r[1])}"><div class="ic">🔗</div><div class="grow"><b>${esc(r[0])}</b><div class="mut small">${esc(r[2])}</div><span class="lvl">${r[3]}</span></div><div class="chk">↗</div></div>`).join("")).join("") +
   `<h3 style="margin:14px 4px 8px">Seviyene göre video ara (${S.level})</h3>` + VIDEO_TOPICS[S.level].map(t => `<div class="task" data-u="https://www.youtube.com/results?search_query=${encodeURIComponent(t)}"><div class="ic">▶️</div><div class="grow">${esc(t)}</div><div class="chk">↗</div></div>`).join("");
  el.querySelectorAll("[data-u]").forEach(d => d.onclick = () => { addXP(2); openUrl(d.dataset.u); });
};
SCREENS.stats = el => {
  setTitle("İstatistikler");
  const days = []; for (let k=13;k>=0;k--){ const d = new Date(); d.setDate(d.getDate()-k); days.push([d, (S.days[dayKey(d)]||{}).xp||0]); }
  const mx = Math.max(10, ...days.map(x=>x[1]));
  const acc = S.tot.ans ? Math.round(S.tot.ok/S.tot.ans*100) : 0;
  el.innerHTML = `<div class="card"><h3>Son 14 gün (XP)</h3><div class="chart">${days.map(x=>`<div style="height:${x[1]/mx*100}%" title="${x[1]}"></div>`).join("")}</div>
   <div class="chart-l">${days.map(x=>`<span>${x[0].getDate()}</span>`).join("")}</div></div>
  <div class="card"><div class="list">
   <div class="it"><div class="grow">Toplam XP</div><b>${S.xp}</b></div>
   <div class="it"><div class="grow">Seri (bugün / en iyi)</div><b>🔥 ${curStreak()} / ${S.best}</b></div>
   <div class="it"><div class="grow">Öğrenilen kelime</div><b>${learnedCount()}</b></div>
   <div class="it"><div class="grow">Görülen kelime</div><b>${seenCount()} / ${WORDS.length}</b></div>
   <div class="it"><div class="grow">Cevaplanan soru</div><b>${S.tot.ans}</b></div>
   <div class="it"><div class="grow">Doğruluk oranı</div><b>%${acc}</b></div>
   <div class="it"><div class="grow">Tamamlanan günlük test</div><b>${S.tot.tests}</b></div>
   <div class="it"><div class="grow">Gramer konusu</div><b>${Object.keys(S.grammar).length} / ${GRAMMAR.length}</b></div></div></div>`;
};
SCREENS.settings = el => {
  setTitle("Ayarlar"); const st = S.settings;
  el.innerHTML = `<div class="card"><h3>Konuşma hızı</h3><input type="range" id="rate" min="0.5" max="1.2" step="0.05" value="${st.rate}" style="width:100%"><div class="row"><span class="mut small grow">Yavaş</span><button class="btn sec" id="tr">Dene</button><span class="mut small">Hızlı</span></div></div>
  <div class="card"><h3>Günlük hedefler</h3><label class="mut small">Günlük yeni kelime</label><select id="np">${[5,10].map(x=>`<option ${x==st.newPerDay?"selected":""}>${x}</option>`).join("")}</select>
   <label class="mut small">Günlük XP hedefi</label><select id="gl">${[30,60,100,150,200].map(x=>`<option ${x==st.goal?"selected":""}>${x}</option>`).join("")}</select></div>
  <div class="card"><h3>Günlük hatırlatma</h3><div class="row"><label class="grow"><input type="checkbox" id="rmd" ${st.remind?"checked":""}> Her gün bildirim gönder</label>
   <input type="time" id="rtm" value="${String(st.rh).padStart(2,"0")}:${String(st.rm).padStart(2,"0")}" style="font-size:17px;padding:8px;border-radius:10px;border:2px solid var(--line)"></div></div>
  <div class="card"><h3>Yedekleme</h3><p class="mut small">İlerlemeni yedekle (paylaş/kaydet) veya yedeği geri yükle.</p>
   <button class="btn sec block" id="ex">📤 Yedeği paylaş</button><textarea id="imp" rows="3" placeholder="Yedek metnini buraya yapıştır" style="margin-top:8px"></textarea><button class="btn sec block" id="im">📥 Geri yükle</button></div>
  <div class="card"><button class="btn bad block" id="rs">İlerlemeyi sıfırla</button></div>
  <p class="mut small center">İngilizce Öğren · ${WORDS.length} kelime · ${GRAMMAR.length} gramer konusu · ${SENTS.length} cümle · ${DIALOGS.length} diyalog</p>`;
  $("#rate").oninput = e => { st.rate = +e.target.value; save(); };
  $("#tr").onclick = () => speak("Hello! This is how I speak English.");
  $("#np").onchange = e => { st.newPerDay = +e.target.value; save(); };
  $("#gl").onchange = e => { st.goal = +e.target.value; save(); };
  const rem = () => { const [h,m] = $("#rtm").value.split(":").map(Number); st.rh = h||20; st.rm = m||0; st.remind = $("#rmd").checked; save();
    if (A && A.setReminder) A.setReminder(st.remind, st.rh, st.rm); toast(st.remind ? `Hatırlatma her gün ${$("#rtm").value}` : "Hatırlatma kapalı"); };
  $("#rmd").onchange = rem; $("#rtm").onchange = rem;
  $("#ex").onclick = () => { const t = JSON.stringify(S); if (A && A.share) A.share(t); else { navigator.clipboard && navigator.clipboard.writeText(t); toast("Panoya kopyalandı"); } };
  $("#im").onclick = () => { try { const o = JSON.parse($("#imp").value); if (!o.words || !o.level) throw 0; S = Object.assign(defState(), o); save(); toast("Yedek yüklendi ✅"); tab("home"); } catch(e){ toast("Geçersiz yedek metni"); } };
  $("#rs").onclick = () => { if (confirm("Tüm ilerleme silinecek. Emin misin?")){ S = defState(); save(); tab("home"); } };
};

// ================== BAŞLAT ==================
today(); save();
if (A && A.setReminder && S.settings.remind) A.setReminder(true, S.settings.rh, S.settings.rm);
tab("home");
