/* Kaynak Haritası & Listesi — arayüz */
"use strict";
const $ = (s) => document.querySelector(s);
const SVGNS = "http://www.w3.org/2000/svg";

const S = {
  doc_id: null, ad: "", sayfalar: [], kaynaklar: [], bilgi: {}, sayfaBilgi: [], tur: "celik",
  sayfa: 0, zoom: 1, mod: "sec", secili: new Set(), gecmis: [], vurguPoz: null,
};

const ONERI = {
  tip_boru: ["BW", "SW", "Branch (Set-on)", "Branch (Set-in)", "Olet"],
  tip_celik: ["Köşe", "Köşe (çift taraflı)", "Alın (V)", "Alın (HV)", "Alın (X)", "Alın (K)", "Tam nüfuziyet"],
  tip_tank: ["Alın", "Köşe", "Nozul (Set-in)", "Nozul (Set-on)"],
  ndt: ["VT", "VT+PT", "VT+MT", "VT+RT", "VT+UT", "PT/MT", "VT+RT %10"],
  sonuc: ["Kabul", "Red", "Tamir", "Beklemede"],
  bolge: ["Boyuna", "Çevresel", "Nozul-Gövde", "Nozul-Flanş", "Kafa-Gövde", "Takviye levhası", "Ek parça / Destek"],
  pozisyon: ["PA", "PB", "PC", "PD", "PE", "PF", "PG", "H-L045", "J-L045"],
  parca_boru: ["Boru-Boru", "Boru-Dirsek", "Boru-Flanş", "Boru-Te", "Boru-Redüksiyon", "Boru-Kapak", "Boru-Vana"],
};
const RENK = { FW: ["#db2b26", "#f86464"], BW: ["#0000ff", "#0000ff"] };
const renk = (sinif) => RENK[sinif] || RENK.FW;

// ------------------------------------------------------------------ yardımcılar
function mesaj(t, hata = false) {
  const m = $("#mesaj");
  if (!t) { m.hidden = true; return; }
  m.textContent = t; m.className = hata ? "hata" : ""; m.hidden = false;
  clearTimeout(mesaj._t);
  if (!hata) mesaj._t = setTimeout(() => (m.hidden = true), 10000);
}
const sablon = () => window.SABLONLAR[S.tur];
const sinifli = () => !!sablon().siniflar;
const yid = () => Math.random().toString(16).slice(2, 10);
const sayfaBoyut = (n = S.sayfa) => S.sayfalar[n] || { w: 842, h: 595 };
function fs(n = S.sayfa) {
  const p = sayfaBoyut(n);
  return Math.max(8, Math.min(18, Math.max(p.w, p.h) / 132)) * parseFloat($("#boyut").value);
}
const _cv = document.createElement("canvas").getContext("2d");
function yaziGen(t, f) { _cv.font = `${f}px Helvetica, Arial, sans-serif`; return _cv.measureText(t).width; }
function kutuOlcu(metinler, f) {
  return [Math.max(...metinler.map((m) => yaziGen(m, f))) + f * 0.45, f * (1.2 * metinler.length + 0.2)];
}
function kilavuz(tip, m, w, h, f) {
  const vx = tip[0] - m[0], vy = tip[1] - m[1];
  let bag, dirsek;
  if (Math.abs(vy) * w >= Math.abs(vx) * h) {
    const s = vy > 0 ? 1 : -1; bag = [m[0], m[1] + s * h / 2]; dirsek = [bag[0], bag[1] + s * f * 0.67];
  } else {
    const s = vx > 0 ? 1 : -1; bag = [m[0] + s * w / 2, m[1]]; dirsek = [bag[0] + s * f * 0.67, bag[1]];
  }
  return [tip, dirsek, bag];
}
function okUcu(tip, onceki, f) {
  let dx = onceki[0] - tip[0], dy = onceki[1] - tip[1];
  const l = Math.hypot(dx, dy) || 1; dx /= l; dy /= l;
  const L = f * 0.5, a = (22 * Math.PI) / 180;
  return [1, -1].map((s) => {
    const c = Math.cos(s * a), si = Math.sin(s * a);
    return [tip[0] + L * (dx * c - dy * si), tip[1] + L * (dx * si + dy * c)];
  });
}
const varsayilanD = (k) => [k.dx ?? fs(k.sayfa) * 3, k.dy ?? -fs(k.sayfa) * 3];
const merkez = (k) => { const [dx, dy] = varsayilanD(k); return [k.x + dx, k.y + dy]; };

function gecmisEkle() {
  S.gecmis.push(JSON.stringify([S.kaynaklar, S.sayfaBilgi]));
  if (S.gecmis.length > 80) S.gecmis.shift();
}
function geriAl() {
  if (!S.gecmis.length) return mesaj("Geri alınacak işlem yok.");
  [S.kaynaklar, S.sayfaBilgi] = JSON.parse(S.gecmis.pop());
  S.secili.clear();
  hepsiniCiz(); seciliFormCiz();
}
function otoKaydet() {
  if (!S.doc_id) return;
  try {
    localStorage.setItem("kaynak_son", JSON.stringify({ doc_id: S.doc_id, ad: S.ad, sayfalar: S.sayfalar, kaynaklar: S.kaynaklar, bilgi: S.bilgi, tur: S.tur, sayfa_bilgi: S.sayfaBilgi }));
  } catch (e) { /* kota dolu olabilir */ }
}
function dugmeler(aktif) {
  ["#btnTespit", "#btnExcel", "#btnHarita", "#btnKaydet", "#btnNumarala"].forEach((s) => ($(s).disabled = !aktif));
}
function turArayuz() {
  const sb = sablon();
  $("#ucKutu").style.display = S.tur === "boru" ? "" : "none";
  if (sinifli()) {
    $("#modEkle").textContent = "➕ FW Köşe";
    $("#modEkle").title = "Çizime tıkla: köşe kaynağı (FW) ekle (A)";
    $("#modSaha").textContent = "➕ BW Alın";
    $("#modSaha").title = "Çizime tıkla: alın kaynağı (BW) ekle (B)";
  } else {
    $("#modEkle").textContent = "➕ Atölye Kaynağı";
    $("#modSaha").textContent = "➕ Saha Kaynağı";
  }
  $("#onek").value = sb.onek; $("#sahaOnek").value = sb.saha_onek;
  $("#basamak").value = sb.basamak || 0;
  $("#sayfaBasina").checked = sinifli();
  $("#onek").closest("label").firstChild.textContent = sinifli() ? "Köşe kaynağı öneki" : "Önek";
  $("#sahaOnek").closest("label").firstChild.textContent = sinifli() ? "Alın kaynağı öneki" : "Saha öneki";
  $("#ayriSaha").closest("label").style.display = sinifli() ? "none" : "";
}

// ------------------------------------------------------------------ yükleme
// İlerleme göstergesi: her uzun işte ne yapıldığı, kaçıncı adımda olunduğu ve kalan süre görünür.
function ilerlemeGoster(baslik, oran, ayrinti) {
  const k = $("#ilerleme");
  if (baslik === null) { k.hidden = true; return; }
  k.hidden = false;
  $("#ilerlemeBaslik").textContent = baslik;
  $("#ilerlemeAyrinti").textContent = ayrinti || "";
  const cubuk = $("#ilerlemeCubuk");
  if (oran == null) { cubuk.classList.add("belirsiz"); cubuk.style.width = "30%"; }
  else { cubuk.classList.remove("belirsiz"); cubuk.style.width = Math.max(1, Math.min(100, oran * 100)) + "%"; }
  $("#ilerlemeYuzde").textContent = oran == null ? "" : `%${Math.floor(oran * 100)}`;
}
function sureYazi(sn) {
  if (!isFinite(sn) || sn < 0) return "";
  sn = Math.round(sn);
  if (sn < 60) return `${sn} sn`;
  const d = Math.floor(sn / 60), s = sn % 60;
  return d < 60 ? `${d} dk ${s} sn` : `${Math.floor(d / 60)} sa ${d % 60} dk`;
}
async function jsonOku(r) {
  // Sunucu JSON yerine hata sayfası dönerse arayüz takılı kalmasın
  const t = await r.text();
  try { return JSON.parse(t); } catch (e) { return { hata: `Sunucu beklenmeyen yanıt verdi (HTTP ${r.status}).` }; }
}
function gonderIlerlemeli(url, fd) {
  // fetch yükleme yüzdesi vermez; XMLHttpRequest ile dosya gönderimini izliyoruz
  return new Promise((coz) => {
    const x = new XMLHttpRequest();
    x.open("POST", url);
    const t0 = Date.now();
    x.upload.onprogress = (e) => {
      if (!e.lengthComputable) return;
      const o = e.loaded / e.total, gecen = (Date.now() - t0) / 1000;
      const kalan = o > 0.02 ? gecen * (1 - o) / o : NaN;
      ilerlemeGoster("1/3 Dosyalar programa aktarılıyor", o,
        `${(e.loaded / 1048576).toFixed(1)} / ${(e.total / 1048576).toFixed(1)} MB` + (sureYazi(kalan) ? ` · kalan ≈ ${sureYazi(kalan)}` : ""));
    };
    x.onload = () => { let v; try { v = JSON.parse(x.responseText); } catch (e) { v = { hata: `Sunucu beklenmeyen yanıt verdi (HTTP ${x.status}).` }; } coz({ ok: x.status < 400, v }); };
    x.onerror = () => coz({ ok: false, v: { hata: "Programın arka plan sunucusuna ulaşılamadı." } });
    x.send(fd);
  });
}
async function isIzle(is_id, toplamAsama = 3) {
  // Arka plandaki işi sonuçlanana kadar izler; sonucu veya {hata} döner
  const asamaAd = toplamAsama === 3
    ? { birlestir: "2/3 Çizimler birleştiriliyor", kaydet: "2/3 Birleşik çizim kaydediliyor", tespit: "3/3 Kaynaklar tespit ediliyor" }
    : { tespit: "Kaynaklar yeniden tespit ediliyor" };
  let hataSay = 0;
  for (;;) {
    await new Promise((r) => setTimeout(r, 600));
    let r, v;
    try { r = await fetch(`/api/is/${is_id}`); v = await jsonOku(r); }
    catch (e) {
      if (++hataSay > 15) return { hata: "Arka plan sunucusundan yanıt alınamıyor." };
      continue;
    }
    if (!r.ok) return { hata: v.hata || "İş durumu alınamadı." };
    hataSay = 0;
    if (v.durum === "bitti") { ilerlemeGoster(null); return v.sonuc; }
    if (v.durum === "hata") { ilerlemeGoster(null); return { hata: v.hata }; }
    const n = v.n || 0, i = v.i || 0;
    let ayr = n ? `${Math.min(i + 1, n)} / ${n}` : "";
    if (v.dosya) ayr += ` · ${v.dosya}`;
    if (v.asama === "tespit" && i > 0 && v.tespit_baslangic) {
      const gecen = v.simdi - v.tespit_baslangic;
      ayr += ` · kalan ≈ ${sureYazi(gecen / i * (n - i))}`;
    }
    ayr += ` · geçen süre ${sureYazi(v.simdi - v.baslangic)}`;
    ilerlemeGoster(asamaAd[v.asama] || "İşleniyor", n ? i / n : null, ayr);
  }
}

async function pdfYukle(dosyalar) {
  const fd = new FormData();
  for (const d of dosyalar) fd.append("pdf", d);
  fd.append("tur", $("#tur").value);
  fd.append("uc", $("#uc").checked ? "1" : "0");
  mesaj(null);
  $("#pdfSec").disabled = true;
  try {
    ilerlemeGoster("1/3 Dosyalar programa aktarılıyor", 0, `${dosyalar.length} dosya`);
    const g = await gonderIlerlemeli("/api/yukle", fd);
    if (!g.ok) { ilerlemeGoster(null); return mesaj(g.v.hata || "Yükleme başarısız.", true); }
    const v = await isIzle(g.v.is_id);
    if (v.hata) return mesaj(v.hata, true);
    projeAc(v);
    const eksik = kontrolHesapla().reduce((a, c) => a + c.satirlar.filter((s) => s.durum === "eksik").length, 0);
    mesaj((v.uyari ? v.uyari + " " : "") + `${v.kaynaklar.length} kaynak önerildi` + (eksik ? `, ${eksik} pozda kaynak eksik görünüyor (Parça Kontrol paneline bakın).` : ". Kontrol edin."), !!v.uyari && !v.kaynaklar.length);
  } catch (e) {
    ilerlemeGoster(null); mesaj("Beklenmeyen hata: " + e.message, true);
  } finally {
    $("#pdfSec").disabled = false; $("#pdfSec").value = "";
  }
}

function projeAc(v) {
  S.doc_id = v.doc_id; S.ad = v.ad || ""; S.sayfalar = v.sayfalar; S.kaynaklar = v.kaynaklar || [];
  S.bilgi = Object.assign({}, v.bilgi || {}); S.sayfaBilgi = v.sayfa_bilgi || [];
  if (v.tur) $("#tur").value = v.tur;
  S.tur = $("#tur").value;
  S.sayfa = 0; S.secili.clear(); S.gecmis = []; S.vurguPoz = null;
  turArayuz();
  document.title = `${S.ad} — Kaynak Haritası`;
  $("#bos").hidden = true; $("#tuval").hidden = false;
  if (S.sayfaBilgi.length === 1 && S.sayfaBilgi[0].cizim_no) S.bilgi.cizim_no = S.sayfaBilgi[0].cizim_no;
  bilgiFormDoldur(); topluAlanDoldur(); dugmeler(true);
  sayfaGoster(0, true);
  tabloCiz(); kontrolCiz(); seciliFormCiz();
}
function bilgiFormDoldur() {
  document.querySelectorAll("#bilgiForm [data-b]").forEach((i) => (i.value = S.bilgi[i.dataset.b] || ""));
}

// ------------------------------------------------------------------ sayfa / zoom
function sayfaAdi(i) {
  const b = S.sayfaBilgi[i];
  return b?.cizim_no ? b.cizim_no : `Sayfa ${i + 1}`;
}
function sayfaSekmeleri() {
  const k = $("#sayfaSekme"); k.innerHTML = "";
  if (S.sayfalar.length < 2) return;
  const kont = kontrolHesapla();
  const etiket = (i) => {
    const n = S.kaynaklar.filter((x) => x.sayfa === i).length;
    const eksik = (kont[i]?.satirlar || []).filter((s) => s.durum === "eksik").length;
    return { yazi: `${sayfaAdi(i)} (${n})` + (eksik ? " ⚠" : "") + (S.sayfaBilgi[i]?.hata ? " ✖" : ""), eksik };
  };
  if (S.sayfalar.length <= 8) {
    S.sayfalar.forEach((_, i) => {
      const b = document.createElement("button"); const e = etiket(i);
      b.textContent = e.yazi;
      b.title = (S.sayfaBilgi[i]?.baslik || "") + (e.eksik ? ` — ${e.eksik} pozda kaynak eksik` : "");
      b.onclick = () => sayfaGoster(i);
      if (i === S.sayfa) b.classList.add("aktif");
      k.appendChild(b);
    });
    return;
  }
  // Çok çizimde sekme yerine liste + önceki/sonraki
  const onc = document.createElement("button"); onc.textContent = "◀"; onc.title = "Önceki çizim (PageUp)";
  onc.disabled = S.sayfa === 0; onc.onclick = () => sayfaGoster(S.sayfa - 1);
  const sec = document.createElement("select"); sec.id = "sayfaListe";
  S.sayfalar.forEach((_, i) => {
    const o = document.createElement("option"); o.value = i;
    o.textContent = `${i + 1}. ${etiket(i).yazi}` + (S.sayfaBilgi[i]?.baslik ? ` — ${S.sayfaBilgi[i].baslik}` : "");
    if (i === S.sayfa) o.selected = true;
    sec.appendChild(o);
  });
  sec.onchange = () => sayfaGoster(+sec.value);
  const son = document.createElement("button"); son.textContent = "▶"; son.title = "Sonraki çizim (PageDown)";
  son.disabled = S.sayfa === S.sayfalar.length - 1; son.onclick = () => sayfaGoster(S.sayfa + 1);
  const say = document.createElement("span"); say.className = "kaynakEtiket"; say.textContent = `${S.sayfa + 1} / ${S.sayfalar.length} çizim`;
  k.append(onc, sec, son, say);
}
function sayfaGoster(n, sigdir = false) {
  const ayni = n === S.sayfa && !sigdir;
  S.sayfa = n;
  const p = sayfaBoyut();
  $("#sayfaResim").src = `/api/sayfa/${S.doc_id}/${n}.png`;
  $("#katman").setAttribute("viewBox", `0 0 ${p.w} ${p.h}`);
  sayfaSekmeleri();
  if (sigdir || !ayni) zoomSigdir(); else zoomUygula();
  katmanCiz(); kontrolCiz();
}
function zoomUygula() {
  const p = sayfaBoyut(); const k = 96 / 72;
  $("#sayfaResim").style.width = p.w * S.zoom * k + "px";
  $("#sayfaResim").style.height = p.h * S.zoom * k + "px";
  $("#zoomYazi").textContent = Math.round(S.zoom * 100) + "%";
}
function zoomSigdir() {
  const g = $("#gorunum"); const p = sayfaBoyut(); const k = 96 / 72;
  S.zoom = Math.max(0.05, Math.min((g.clientWidth - 30) / (p.w * k), (g.clientHeight - 30) / (p.h * k)));
  zoomUygula();
}
function zoomDegis(c, m) {
  const g = $("#gorunum"); const eski = S.zoom;
  S.zoom = Math.min(8, Math.max(0.05, S.zoom * c));
  m = m || { x: g.clientWidth / 2, y: g.clientHeight / 2 };
  const sx = (g.scrollLeft + m.x) / eski, sy = (g.scrollTop + m.y) / eski;
  zoomUygula();
  g.scrollLeft = sx * S.zoom - m.x; g.scrollTop = sy * S.zoom - m.y;
}

// ------------------------------------------------------------------ SVG katmanı
function svgEl(ad, oz) {
  const e = document.createElementNS(SVGNS, ad);
  for (const k in oz) e.setAttribute(k, oz[k]);
  return e;
}
function gruplar(sayfa) {
  const g = [];
  for (const k of S.kaynaklar.filter((x) => x.sayfa === sayfa)) {
    const [cx, cy] = merkez(k);
    const v = g.find((x) => Math.hypot(x.cx - cx, x.cy - cy) < 1.5);
    if (v) v.k.push(k); else g.push({ cx, cy, k: [k] });
  }
  return g;
}
function grupCiz(g) {
  const f = fs(g.k[0].sayfa);
  const [yaziR, cizgiR] = renk(g.k[0].sinif);
  const metinler = g.k.map((k) => String(k.no ?? "?"));
  const [w, h] = kutuOlcu(metinler, f);
  const el = svgEl("g", { class: "kaynak" + (g.k.some((k) => S.secili.has(k.id)) ? " secili" : "") + (g.k.some((k) => (k.guven ?? 1) < 0.55) ? " dusuk" : "") });
  el.dataset.ids = g.k.map((k) => k.id).join(",");
  const lw = Math.max(0.6, f / 18);
  const ciz = [];
  g.k.forEach((k) => {
    ciz.push({ k, i: -1, p: [k.x, k.y] });
    (k.ekuclar || []).forEach((u, i) => ciz.push({ k, i, p: u }));
  });
  for (const u of ciz) {
    const [t, d, b] = kilavuz(u.p, [g.cx, g.cy], w, h, f);
    el.appendChild(svgEl("polyline", { points: [t, d, b].map((p) => p.join(",")).join(" "), fill: "none", stroke: cizgiR, "stroke-width": lw }));
    const [o1, o2] = okUcu(t, d, f);
    el.appendChild(svgEl("polyline", { points: [o1, t, o2].map((p) => p.join(",")).join(" "), fill: "none", stroke: cizgiR, "stroke-width": lw }));
    const hedef = svgEl("circle", { cx: t[0], cy: t[1], r: f * 0.45, fill: "transparent", class: "uc" });
    hedef.dataset.id = u.k.id; hedef.dataset.uc = u.i;
    const tt = svgEl("title", {}); tt.textContent = u.i < 0 ? "Sürükle: kaynak yeri" : "Sürükle: ek ok yeri · Alt+tık: ek oku sil";
    hedef.appendChild(tt);
    el.appendChild(hedef);
  }
  const saha = g.k.some((k) => k.saha && !k.sinif);
  const kutu = svgEl("rect", { x: g.cx - w / 2, y: g.cy - h / 2, width: w, height: h, fill: saha ? "#ffffcc" : "#fff", stroke: cizgiR, "stroke-width": lw, class: "kutu kutuEtiket" });
  el.appendChild(kutu);
  metinler.forEach((m, i) => {
    const t = svgEl("text", { x: g.cx, y: g.cy - h / 2 + f * (0.1 + 1.2 * i) + f * 0.98, "text-anchor": "middle", "font-size": f, fill: yaziR, "font-family": "Helvetica, Arial, sans-serif" });
    t.style.pointerEvents = "none";
    t.textContent = m; el.appendChild(t);
  });
  const bt = svgEl("title", {});
  bt.textContent = g.k.map((k) => `${k.no}: ${k.alanlar?.parca || ""} ${k.alanlar?.olcu || ""} (${k.kaynak || ""})`).join("\n");
  kutu.appendChild(bt);
  return el;
}
function katmanCiz() {
  const svg = $("#katman"); svg.innerHTML = "";
  if (S.vurguPoz) {
    const f = fs();
    for (const b of S.sayfaBilgi[S.sayfa]?.balonlar || []) {
      if (b.poz !== S.vurguPoz) continue;
      svg.appendChild(svgEl("circle", { cx: b.x, cy: b.y, r: f * 1.6, class: "balonIsaret" }));
      if (b.uc) svg.appendChild(svgEl("circle", { cx: b.uc[0], cy: b.uc[1], r: f * 1.1, class: "balonIsaret" }));
    }
  }
  gruplar(S.sayfa).forEach((g) => svg.appendChild(grupCiz(g)));
}
function svgNokta(e) {
  const svg = $("#katman");
  const pt = svg.createSVGPoint(); pt.x = e.clientX; pt.y = e.clientY;
  return pt.matrixTransform(svg.getScreenCTM().inverse());
}
const bul = (id) => S.kaynaklar.find((x) => x.id === id);

let surukle = null;
function katmanOlaylari() {
  const svg = $("#katman");
  svg.addEventListener("pointerdown", (e) => {
    if (e.button !== 0) return;
    const p = svgNokta(e);
    const uc = e.target.closest(".uc");
    const g = e.target.closest(".kaynak");
    if (g && S.mod === "sec" || g && S.mod === "ok" && !uc) {
      const ids = g.dataset.ids.split(",");
      if (uc) {
        const k = bul(uc.dataset.id); const i = +uc.dataset.uc;
        if (e.altKey && i >= 0) { gecmisEkle(); k.ekuclar.splice(i, 1); hepsiniCiz(); return; }
        secimYap([k.id], e.ctrlKey || e.metaKey || e.shiftKey);
        const [dx, dy] = varsayilanD(k);
        surukle = { tur: "uc", k, i, bas: p, x0: i < 0 ? k.x : k.ekuclar[i][0], y0: i < 0 ? k.y : k.ekuclar[i][1], dx, dy };
      } else {
        secimYap(ids, e.ctrlKey || e.metaKey || e.shiftKey);
        surukle = { tur: "kutu", ks: ids.map(bul), bas: p, d: ids.map((id) => varsayilanD(bul(id))) };
      }
      surukle.oynadi = false;
      svg.setPointerCapture(e.pointerId);
      e.preventDefault();
      return;
    }
    if (S.mod === "ekle" || S.mod === "saha") kaynakEkle(p.x, p.y, S.mod === "saha");
    else if (S.mod === "ok") okEkle(p.x, p.y);
    else { S.secili.clear(); secimGuncelle(); }
  });
  svg.addEventListener("pointermove", (e) => {
    if (!surukle) return;
    const p = svgNokta(e);
    const ddx = p.x - surukle.bas.x, ddy = p.y - surukle.bas.y;
    if (!surukle.oynadi && Math.hypot(ddx, ddy) < 1) return;
    if (!surukle.oynadi) { gecmisEkle(); surukle.oynadi = true; }
    if (surukle.tur === "uc") {
      const k = surukle.k;
      if (surukle.i < 0) { // ana uç: kutu yerinde kalsın
        k.x = surukle.x0 + ddx; k.y = surukle.y0 + ddy;
        k.dx = surukle.dx - ddx; k.dy = surukle.dy - ddy;
      } else k.ekuclar[surukle.i] = [surukle.x0 + ddx, surukle.y0 + ddy];
    } else {
      surukle.ks.forEach((k, j) => { k.dx = surukle.d[j][0] + ddx; k.dy = surukle.d[j][1] + ddy; });
    }
    katmanCiz();
  });
  const bitir = () => { if (surukle?.oynadi) otoKaydet(); surukle = null; };
  svg.addEventListener("pointerup", bitir);
  svg.addEventListener("pointercancel", bitir);
}

// ------------------------------------------------------------------ kaynak işlemleri
function onekVe(saha) {
  if (sinifli()) return saha ? $("#sahaOnek").value : $("#onek").value;
  return saha && $("#ayriSaha").checked ? $("#sahaOnek").value : $("#onek").value;
}
function sonrakiNo(saha) {
  const on = onekVe(saha);
  const bas = parseInt($("#basamak").value || "0", 10);
  let mx = parseInt($("#baslangic").value || "1", 10) - 1;
  const re = new RegExp("^" + on.replace(/[.*+?^${}()|[\]\\]/g, "\\$&") + "(\\d+)$");
  S.kaynaklar.forEach((k) => {
    if ($("#sayfaBasina").checked && k.sayfa !== S.sayfa) return;
    const m = re.exec(k.no || ""); if (m) mx = Math.max(mx, +m[1]);
  });
  return on + String(mx + 1).padStart(bas, "0");
}
function kaynakEkle(x, y, saha) {
  gecmisEkle();
  const al = Object.assign({}, sablon().varsayilan);
  const komsu = S.kaynaklar.filter((k) => k.sayfa === S.sayfa)
    .sort((a, b) => Math.hypot(a.x - x, a.y - y) - Math.hypot(b.x - x, b.y - y))[0];
  if (komsu) ["hat_no", "cap", "et", "malzeme", "wps", "olcu", "ndt"].forEach((a) => { if (komsu.alanlar?.[a]) al[a] = komsu.alanlar[a]; });
  else if (S.bilgi.malzeme) al.malzeme = S.bilgi.malzeme;
  if (sinifli() && saha) al.tip = "Alın";
  if (S.vurguPoz) al.parca = `Poz ${S.vurguPoz}`;
  const f = fs();
  const k = { id: yid(), sayfa: S.sayfa, x, y, no: sonrakiNo(saha), kaynak: "elle eklendi", guven: 1, alanlar: al, dx: f * 3, dy: -f * 2.5 };
  if (sinifli()) k.sinif = saha ? "BW" : "FW"; else k.saha = saha;
  S.kaynaklar.push(k);
  S.secili = new Set([k.id]);
  hepsiniCiz(); seciliFormCiz();
}
function okEkle(x, y) {
  const k = S.kaynaklar.find((k) => S.secili.has(k.id) && k.sayfa === S.sayfa);
  if (!k) return mesaj("Önce ek ok eklenecek kaynağı seçin (kutusuna tıklayın), sonra kaynağın diğer yerine tıklayın.");
  gecmisEkle();
  (k.ekuclar = k.ekuclar || []).push([x, y]);
  hepsiniCiz();
  mesaj(`${k.no} için ek ok eklendi. Başka yerlere de tıklayabilirsiniz; bitince S tuşu.`);
}
function seciliSil() {
  if (!S.secili.size) return;
  gecmisEkle();
  S.kaynaklar = S.kaynaklar.filter((k) => !S.secili.has(k.id));
  mesaj(`${S.secili.size} kaynak silindi. (Geri almak için Ctrl+Z)`);
  S.secili.clear();
  hepsiniCiz(); seciliFormCiz();
}
function birlestir() {
  const sec = S.kaynaklar.filter((k) => S.secili.has(k.id) && k.sayfa === S.sayfa);
  if (sec.length < 2) return mesaj("Tek kutuda göstermek için aynı sayfadan en az 2 kaynak seçin (Ctrl+tık).");
  gecmisEkle();
  const [cx, cy] = merkez(sec[0]);
  sec.forEach((k) => { k.dx = cx - k.x; k.dy = cy - k.y; });
  hepsiniCiz();
}
function ayir() {
  const sec = S.kaynaklar.filter((k) => S.secili.has(k.id));
  if (!sec.length) return;
  gecmisEkle();
  const f = fs();
  sec.forEach((k, i) => { if (i) { const [dx, dy] = varsayilanD(k); k.dx = dx; k.dy = dy + i * f * 1.6; } });
  hepsiniCiz();
}
async function kutulariYerlestir() {
  gecmisEkle();
  const r = await fetch("/api/yerlestir", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ doc_id: S.doc_id, kaynaklar: S.kaynaklar, sayfa: S.sayfa }) });
  if (!r.ok) return mesaj("Yerleştirme başarısız.", true);
  const v = await r.json();
  const d = Object.fromEntries(v.kaynaklar.map((k) => [k.id, k]));
  S.kaynaklar.forEach((k) => { if (d[k.id]) { k.dx = d[k.id].dx; k.dy = d[k.id].dy; } });
  hepsiniCiz();
  mesaj("Bu sayfadaki etiket kutuları boş alanlara yerleştirildi.");
}
function numarala() {
  gecmisEkle();
  const ayri = $("#ayriSaha").checked, bas = parseInt($("#basamak").value || "0", 10);
  const basla = parseInt($("#baslangic").value || "1", 10);
  if ($("#sira").value === "konum") {
    const satir = Math.max(...S.sayfalar.map((p) => Math.max(p.w, p.h))) / 60;
    S.kaynaklar.sort((a, b) => a.sayfa - b.sayfa || Math.round(a.y / satir) - Math.round(b.y / satir) || a.x - b.x);
  }
  const sayac = {}; let onceki = null;
  // aynı kutudaki kaynaklar art arda numara alsın
  const grupSira = [];
  for (let i = 0; i < S.sayfalar.length; i++) gruplar(i).forEach((g) => grupSira.push(...g.k));
  const sirali = $("#sira").value === "konum" ? S.kaynaklar.filter((k) => grupSira.includes(k)) : S.kaynaklar;
  const gorulen = new Set(); const liste = [];
  for (const k of sirali) {
    if (gorulen.has(k.id)) continue;
    const g = gruplar(k.sayfa).find((g) => g.k.includes(k));
    for (const x of g ? g.k : [k]) if (!gorulen.has(x.id)) { gorulen.add(x.id); liste.push(x); }
  }
  for (const k of liste) {
    if ($("#sayfaBasina").checked && k.sayfa !== onceki) { for (const a in sayac) delete sayac[a]; onceki = k.sayfa; }
    const on = sinifli() ? (k.sinif === "BW" ? $("#sahaOnek").value : $("#onek").value) : (k.saha && ayri ? $("#sahaOnek").value : $("#onek").value);
    const n = sayac[on] ?? basla; sayac[on] = n + 1;
    k.no = on + String(n).padStart(bas, "0");
  }
  hepsiniCiz(); seciliFormCiz();
  mesaj("Kaynaklar yeniden numaralandı.");
}
function secimYap(ids, ekle) {
  if (ekle) ids.forEach((id) => (S.secili.has(id) ? S.secili.delete(id) : S.secili.add(id)));
  else if (!ids.every((id) => S.secili.has(id)) || S.secili.size !== ids.length) S.secili = new Set(ids);
  secimGuncelle();
}
function secimGuncelle() {
  katmanCiz();
  document.querySelectorAll("#tablo tbody tr").forEach((tr) => tr.classList.toggle("secili", S.secili.has(tr.dataset.id)));
  const ilk = document.querySelector("#tablo tbody tr.secili");
  if (ilk && !ilk.contains(document.activeElement)) ilk.scrollIntoView({ block: "nearest" });
  seciliFormCiz();
}
function hepsiniCiz() { katmanCiz(); tabloCiz(); kontrolCiz(); sayfaSekmeleri(); otoKaydet(); }

// ------------------------------------------------------------------ parça kontrol (BOM)
function pozListesi(t) {
  t = t || "";
  if (/poz/i.test(t)) return [...t.matchAll(/poz\.?\s*(\w+)/gi)].map((m) => m[1]).concat([...t.matchAll(/(?:\+|,|\/)\s*(\d+\w?)\b(?!\s*mm)/gi)].map((m) => m[1]));
  return [...t.matchAll(/\b(\d{1,3}[a-zA-Z]?)\b/g)].map((m) => m[1]);
}
function kontrolHesapla() {
  return S.sayfaBilgi.map((sb, i) => {
    const atama = {};
    S.kaynaklar.filter((k) => k.sayfa === i).forEach((k) => new Set(pozListesi(k.alanlar?.parca)).forEach((p) => (atama[p] = atama[p] || []).push(k.no)));
    const satirlar = Object.entries(sb.bom || {}).map(([poz, b]) => {
      const nolar = (atama[poz] || []).sort();
      const durum = !b.kaynakli ? "disi" : !nolar.length ? "eksik" : nolar.length < (b.adet_n || 1) ? "kontrol" : "tamam";
      return { poz, b, nolar, durum };
    });
    return { satirlar };
  });
}
function kontrolCiz() {
  const kutu = $("#kontrolKutu"), liste = $("#kontrolListe");
  const sb = S.sayfaBilgi[S.sayfa];
  if (!sb || !Object.keys(sb.bom || {}).length) { kutu.hidden = true; return; }
  kutu.hidden = false;
  const { satirlar } = kontrolHesapla()[S.sayfa];
  const eksik = satirlar.filter((s) => s.durum === "eksik").length;
  const kAdet = satirlar.filter((s) => s.b.kaynakli).reduce((a, s) => a + (s.b.adet_n || 1), 0);
  const nk = S.kaynaklar.filter((k) => k.sayfa === S.sayfa).length;
  $("#kontrolOzet").textContent = eksik ? `⚠ ${eksik} eksik` : "✓";
  liste.innerHTML = "";
  const ust = document.createElement("p"); ust.className = "kucuk";
  ust.innerHTML = `<b>${sb.cizim_no || ""}</b> ${sb.baslik || ""}<br>${nk} kaynak numarası · kaynaklı parça adedine göre en az <b>${Math.max(0, kAdet - 1)}</b> birleşim beklenir.<br>Kaynak seçiliyken poza tıklayın: poz kaynağa atanır. Kaynak seçili değilken: pozun yeri çizimde gösterilir.`;
  liste.appendChild(ust);
  for (const s of satirlar) {
    const d = document.createElement("div");
    d.className = "pozSatir " + s.durum;
    const cb = document.createElement("input"); cb.type = "checkbox"; cb.checked = !!s.b.kaynakli; cb.title = "Kaynaklı parça mı?";
    cb.onclick = (e) => { e.stopPropagation(); gecmisEkle(); s.b.kaynakli = cb.checked; hepsiniCiz(); };
    const pz = document.createElement("span"); pz.className = "pz"; pz.append(cb, s.poz);
    const ad = document.createElement("span"); ad.textContent = `${s.b.adet_n || 1}× ${s.b.tanim || ""}${/yes|evet/i.test(s.b.cizim_var || "") ? " 📄" : ""}`;
    ad.title = [s.b.urun_no, s.b.malzeme, s.b.olcu].filter(Boolean).join(" · ") + (/yes|evet/i.test(s.b.cizim_var || "") ? " · ayrı çizimi var" : "");
    const nkEl = document.createElement("span"); nkEl.className = "nk";
    nkEl.textContent = s.durum === "disi" ? "kaynak dışı" : s.nolar.length ? s.nolar.join(", ") : "kaynak yok";
    d.append(pz, ad, nkEl);
    if (S.vurguPoz === s.poz) d.style.outline = "2px solid #0a64d6";
    d.onclick = () => pozTikla(s.poz, s.b);
    liste.appendChild(d);
  }
}
function pozTikla(poz, b) {
  const sec = S.kaynaklar.filter((k) => S.secili.has(k.id));
  if (sec.length) {
    gecmisEkle();
    sec.forEach((k) => {
      k.alanlar = k.alanlar || {};
      const mevcut = pozListesi(k.alanlar.parca);
      if (mevcut.includes(poz)) k.alanlar.parca = mevcut.filter((p) => p !== poz).map((p) => `Poz ${p}`).join(" + ");
      else k.alanlar.parca = mevcut.concat([poz]).map((p) => `Poz ${p}`).join(" + ");
      const bom = S.sayfaBilgi[k.sayfa]?.bom || {};
      const malz = [...new Set(pozListesi(k.alanlar.parca).map((p) => bom[p]?.malzeme).filter(Boolean))];
      if (malz.length) k.alanlar.malzeme = malz.join(" / ");
    });
    hepsiniCiz(); seciliFormCiz();
    mesaj(`Poz ${poz} seçili kaynak(lar)da güncellendi.`);
  } else {
    S.vurguPoz = S.vurguPoz === poz ? null : poz;
    katmanCiz(); kontrolCiz();
    const bl = (S.sayfaBilgi[S.sayfa]?.balonlar || []).filter((x) => x.poz === poz);
    mesaj(S.vurguPoz ? (bl.length ? `Poz ${poz} (${b.tanim}) çizimde mavi daireyle gösterildi. Şimdi eklediğiniz kaynaklara bu poz otomatik yazılır.` : `Poz ${poz} için çizimde balon bulunamadı.`) : "");
  }
}

// ------------------------------------------------------------------ seçili kaynak formu
function seciliFormCiz() {
  const kap = $("#seciliForm");
  const sec = S.kaynaklar.filter((k) => S.secili.has(k.id));
  $("#seciliSayi").textContent = sec.length ? `(${sec.length})` : "";
  if (!sec.length) { kap.innerHTML = '<p class="kucuk">Çizimde bir kaynak kutusuna veya tabloda bir satıra tıklayın. Ctrl/Shift ile çoklu seçim.</p>'; return; }
  kap.innerHTML = "";
  const tek = sec.length === 1 ? sec[0] : null;
  const yenile = () => { katmanCiz(); tabloCiz(); kontrolCiz(); otoKaydet(); };
  const satir = (etiket, deger, degis, tip = "text", secenek) => {
    const l = document.createElement("label");
    l.textContent = etiket;
    let i;
    if (secenek) { i = document.createElement("select"); secenek.forEach(([v, t]) => i.add(new Option(t, v))); i.value = deger ?? ""; l.appendChild(i); }
    else {
      i = document.createElement("input"); i.type = tip;
      if (tip === "checkbox") { i.checked = deger; l.className = "satir"; l.prepend(i); }
      else { i.value = deger ?? ""; l.appendChild(i); if (sec.length > 1) i.placeholder = "(birden fazla — yazarsanız hepsine uygulanır)"; }
    }
    i.addEventListener("focus", () => gecmisEkle(), { once: true });
    i.addEventListener(tip === "checkbox" || secenek ? "change" : "input", () => { degis(tip === "checkbox" ? i.checked : i.value); yenile(); });
    kap.appendChild(l);
  };
  if (tek) {
    satir("Kaynak No", tek.no, (v) => (tek.no = v));
    const p = document.createElement("p"); p.className = "kucuk";
    p.textContent = `Tespit: ${tek.kaynak || "-"} · ${sayfaAdi(tek.sayfa)}` + (tek.ekuclar?.length ? ` · ${tek.ekuclar.length + 1} ok` : "");
    kap.appendChild(p);
  }
  const ortak = (f) => { const s = new Set(sec.map(f)); return s.size === 1 ? [...s][0] : ""; };
  if (sinifli()) satir("Sınıf", ortak((k) => k.sinif || "FW"), (v) => sec.forEach((k) => (k.sinif = v)), "text", Object.entries(sablon().siniflar));
  else satir("Saha kaynağı", sec.every((k) => k.saha), (v) => sec.forEach((k) => (k.saha = v)), "checkbox");
  for (const [a, etiket] of sablon().sutunlar) {
    satir(etiket, ortak((k) => k.alanlar?.[a] ?? ""), (v) => sec.forEach((k) => { k.alanlar = k.alanlar || {}; k.alanlar[a] = v; }));
  }
  const ikili = document.createElement("div"); ikili.className = "ikili";
  const b1 = document.createElement("button"); b1.textContent = "↗ Ek ok ekle"; b1.onclick = () => { modSec("ok"); mesaj("Kaynağın diğer yerlerine tıklayın; bitince S tuşu."); };
  const b2 = document.createElement("button"); b2.textContent = "🗑 Sil"; b2.onclick = seciliSil;
  ikili.append(b1, b2); kap.appendChild(ikili);
}

// ------------------------------------------------------------------ tablo
function tabloCiz() {
  const sut = sablon().sutunlar;
  const thead = $("#tablo thead");
  const sinifSut = sinifli();
  thead.innerHTML = "<tr><th>No</th><th>Çizim</th><th>" + (sinifSut ? "Sınıf" : "Saha") + "</th>" + sut.map(([, e]) => `<th>${e}</th>`).join("") + "<th>Tespit</th></tr>";
  const tbody = $("#tablo tbody"); tbody.innerHTML = "";
  const ara = $("#ara").value.trim().toLocaleLowerCase("tr");
  for (const k of S.kaynaklar) {
    if (ara) {
      const t = [k.no, sayfaAdi(k.sayfa), ...Object.values(k.alanlar || {})].join(" ").toLocaleLowerCase("tr");
      if (!t.includes(ara)) continue;
    }
    const tr = document.createElement("tr");
    tr.dataset.id = k.id;
    if (k.saha && !k.sinif) tr.classList.add("saha");
    if (S.secili.has(k.id)) tr.classList.add("secili");
    const hucre = (deger, degis, sinif) => {
      const td = document.createElement("td"); if (sinif) td.className = sinif;
      const i = document.createElement("input"); i.value = deger ?? "";
      i.addEventListener("focus", () => { gecmisEkle(); satirSec(k); });
      i.addEventListener("input", () => { degis(i.value); if (sinif === "no") katmanCiz(); otoKaydet(); });
      i.addEventListener("change", () => { seciliFormCiz(); kontrolCiz(); });
      td.appendChild(i); tr.appendChild(td);
    };
    hucre(k.no, (v) => (k.no = v), "no");
    const tdS = document.createElement("td"); tdS.className = "sabit"; tdS.textContent = sayfaAdi(k.sayfa); tr.appendChild(tdS);
    const tdH = document.createElement("td"); tdH.className = "sabit";
    if (sinifSut) {
      const sl = document.createElement("select");
      Object.keys(sablon().siniflar).forEach((s) => sl.add(new Option(s, s)));
      sl.value = k.sinif || "FW";
      sl.onchange = () => { gecmisEkle(); k.sinif = sl.value; hepsiniCiz(); seciliFormCiz(); };
      tdH.appendChild(sl);
    } else {
      const cb = document.createElement("input"); cb.type = "checkbox"; cb.checked = !!k.saha;
      cb.onchange = () => { gecmisEkle(); k.saha = cb.checked; hepsiniCiz(); seciliFormCiz(); };
      tdH.appendChild(cb);
    }
    tr.appendChild(tdH);
    for (const [a] of sut) hucre(k.alanlar?.[a], (v) => { k.alanlar = k.alanlar || {}; k.alanlar[a] = v; });
    const tdK = document.createElement("td"); tdK.className = "kaynakEtiket"; tdK.textContent = k.kaynak || ""; tr.appendChild(tdK);
    tr.addEventListener("click", (e) => { if (!["INPUT", "SELECT"].includes(e.target.tagName)) satirSec(k, e.ctrlKey || e.shiftKey); });
    tbody.appendChild(tr);
  }
  const n = S.kaynaklar.length;
  if (sinifli()) {
    const bw = S.kaynaklar.filter((k) => k.sinif === "BW").length;
    $("#ozet").textContent = `Toplam ${n} kaynak · ${n - bw} FW · ${bw} BW · ${S.sayfalar.length} çizim`;
  } else {
    const saha = S.kaynaklar.filter((k) => k.saha).length;
    $("#ozet").textContent = `Toplam ${n} kaynak · ${n - saha} atölye · ${saha} saha`;
  }
}
function satirSec(k, ekle = false) {
  if (k.sayfa !== S.sayfa) sayfaGoster(k.sayfa);
  secimYap([k.id], ekle);
  const g = $("#gorunum"); const ol = S.zoom * 96 / 72;
  const hx = k.x * ol, hy = k.y * ol;
  if (hx < g.scrollLeft || hx > g.scrollLeft + g.clientWidth - 40 || hy < g.scrollTop || hy > g.scrollTop + g.clientHeight - 40) {
    g.scrollTo({ left: hx - g.clientWidth / 2, top: hy - g.clientHeight / 2, behavior: "smooth" });
  }
}

// ------------------------------------------------------------------ toplu doldur
function topluAlanDoldur() {
  const s = $("#topluAlan"); s.innerHTML = "";
  for (const [a, e] of sablon().sutunlar) s.add(new Option(e, a));
  oneriDoldur();
}
function oneriDoldur() {
  const a = $("#topluAlan").value;
  const set = new Set([...(ONERI[a] || []), ...(ONERI[a + "_" + S.tur] || [])]);
  S.kaynaklar.forEach((k) => k.alanlar?.[a] && set.add(k.alanlar[a]));
  if (a === "malzeme") (S.bilgi.malzemeler || []).forEach((m) => set.add(m));
  $("#oneriler").innerHTML = [...set].map((v) => `<option value="${String(v).replace(/"/g, "&quot;")}">`).join("");
}
function topluUygula(sadeceSecili) {
  const a = $("#topluAlan").value, v = $("#topluDeger").value, bos = $("#sadeceBos").checked;
  const hedef = S.kaynaklar.filter((k) => !sadeceSecili || S.secili.has(k.id));
  if (!hedef.length) return mesaj("Önce kaynak seçin.");
  gecmisEkle();
  let n = 0;
  hedef.forEach((k) => { k.alanlar = k.alanlar || {}; if (bos && k.alanlar[a]) return; k.alanlar[a] = v; n++; });
  hepsiniCiz(); seciliFormCiz();
  mesaj(`${n} kaynağa uygulandı.`);
}

// ------------------------------------------------------------------ indirme
async function postIndir(url, govde) {
  mesaj("Hazırlanıyor…");
  const r = await fetch(url, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(govde) });
  if (!r.ok) { let h = "İşlem başarısız."; try { h = (await r.json()).hata || h; } catch (e) {} return mesaj(h, true); }
  const cd = r.headers.get("Content-Disposition") || "";
  const m = /filename\*=UTF-8''([^;]+)|filename="?([^";]+)"?/i.exec(cd);
  const ad = m ? decodeURIComponent(m[1] || m[2]) : "cikti";
  if (window.pywebview?.api) await blobIndir(await r.blob(), ad);
  else { blobIndir(await r.blob(), ad); mesaj("İndirildi: " + ad); }
}
async function blobIndir(blob, ad) {
  if (window.pywebview?.api?.dosya_kaydet) { // masaüstü penceresi: Windows "Farklı kaydet" penceresi
    const b64 = await new Promise((ok) => { const r = new FileReader(); r.onload = () => ok(String(r.result).split(",")[1]); r.readAsDataURL(blob); });
    const yol = await window.pywebview.api.dosya_kaydet(ad, b64);
    if (yol) mesaj("Kaydedildi: " + yol);
    return !!yol;
  }
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob); a.download = ad;
  document.body.appendChild(a); a.click(); a.remove();
  setTimeout(() => URL.revokeObjectURL(a.href), 5000);
}
const exportVeri = () => S.kaynaklar.map((k) => { const [dx, dy] = varsayilanD(k); return Object.assign({}, k, { dx, dy }); });
async function projeKaydet() {
  const r = await fetch(`/api/pdf/${S.doc_id}`);
  if (!r.ok) return mesaj("Çizim sunucuda bulunamadı.", true);
  const buf = new Uint8Array(await r.arrayBuffer());
  let ikili = ""; for (let i = 0; i < buf.length; i += 0x8000) ikili += String.fromCharCode.apply(null, buf.subarray(i, i + 0x8000));
  const veri = { versiyon: 2, ad: S.ad, tur: S.tur, bilgi: S.bilgi, kaynaklar: S.kaynaklar, sayfa_bilgi: S.sayfaBilgi, pdf: btoa(ikili) };
  const ad = (S.ad || "cizim").replace(/\.pdf$/i, "").replace(/[\\/:*?"<>|]/g, "_") + ".kaynak.json";
  const tamam = await blobIndir(new Blob([JSON.stringify(veri)], { type: "application/json" }), ad);
  if (tamam !== false) mesaj("Proje kaydedildi — sonra “Proje Aç” ile kaldığınız yerden devam edebilirsiniz.");
}

// ------------------------------------------------------------------ olaylar
function olaylar() {
  $("#pdfSec").addEventListener("change", (e) => { if (e.target.files.length) pdfYukle([...e.target.files]); e.target.value = ""; });
  $("#projeSec").addEventListener("change", async (e) => {
    const f = e.target.files[0]; e.target.value = ""; if (!f) return;
    const fd = new FormData(); fd.append("proje", f);
    const r = await fetch("/api/proje-yukle", { method: "POST", body: fd });
    const v = await r.json();
    if (!r.ok) return mesaj(v.hata || "Proje açılamadı.", true);
    projeAc(v); mesaj(`Proje açıldı: ${v.kaynaklar.length} kaynak.`);
  });
  $("#tur").addEventListener("change", () => {
    S.tur = $("#tur").value; turArayuz();
    if (!S.doc_id) return;
    topluAlanDoldur(); tabloCiz(); seciliFormCiz(); otoKaydet();
    mesaj("Çizim türü değişti. Bu türe göre otomatik tespit için “Yeniden Tespit”e basın.");
  });
  $("#btnTespit").onclick = async () => {
    if (S.kaynaklar.length && !confirm("Mevcut kaynak listesi silinip otomatik tespit yeniden yapılacak. Devam edilsin mi?")) return;
    mesaj(null); ilerlemeGoster("Kaynaklar yeniden tespit ediliyor", null, "başlatılıyor…");
    const r = await fetch("/api/tespit", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ doc_id: S.doc_id, tur: S.tur, uc: $("#uc").checked }) });
    const b = await jsonOku(r);
    if (!r.ok) { ilerlemeGoster(null); return mesaj(b.hata || "Tespit başarısız (çizim sunucuda bulunamadı; PDF'i tekrar açın).", true); }
    const v = await isIzle(b.is_id, 1);
    if (v.hata) return mesaj(v.hata, true);
    gecmisEkle(); S.kaynaklar = v.kaynaklar; S.sayfaBilgi = v.sayfa_bilgi || S.sayfaBilgi; S.secili.clear();
    hepsiniCiz(); seciliFormCiz(); mesaj(`${v.kaynaklar.length} kaynak önerildi.`);
  };
  $("#btnNumarala").onclick = numarala;
  // Alt liste: aç/kapat ve sürükleyerek yükseklik ayarı (tercih hatırlanır)
  const listeAyarla = (kapali) => {
    document.body.classList.toggle("listeKapali", kapali);
    $("#btnListe").textContent = kapali ? "▲" : "▼";
    $("#btnListe").title = kapali ? "Kaynak listesini aç (L)" : "Kaynak listesini kapat (L)";
    try { localStorage.setItem("liste_kapali", kapali ? "1" : "0"); } catch (e) { /* yok say */ }
  };
  listeAyarla(localStorage.getItem("liste_kapali") === "1");
  const kayitliBoy = localStorage.getItem("liste_boy");
  if (kayitliBoy) document.body.style.setProperty("--liste-boy", kayitliBoy);
  $("#btnListe").onclick = () => listeAyarla(!document.body.classList.contains("listeKapali"));
  window.listeAcKapa = () => $("#btnListe").click();
  $("#boyutTutamak").addEventListener("mousedown", (e) => {
    e.preventDefault();
    const tasi = (ev) => {
      const boy = Math.max(80, Math.min(window.innerHeight - 200, window.innerHeight - ev.clientY));
      document.body.style.setProperty("--liste-boy", boy + "px");
    };
    const birak = () => {
      document.removeEventListener("mousemove", tasi); document.removeEventListener("mouseup", birak);
      try { localStorage.setItem("liste_boy", document.body.style.getPropertyValue("--liste-boy")); } catch (e2) { /* yok say */ }
    };
    document.addEventListener("mousemove", tasi); document.addEventListener("mouseup", birak);
  });
  $("#btnExcel").onclick = () => postIndir("/api/excel", { doc_id: S.doc_id, tur: S.tur, bilgi: S.bilgi, kaynaklar: S.kaynaklar, sayfa_bilgi: S.sayfaBilgi });
  $("#btnHarita").onclick = () => postIndir("/api/harita", { doc_id: S.doc_id, kaynaklar: exportVeri(), boyut: $("#boyut").value, aciklama: $("#aciklama").checked });
  $("#btnKaydet").onclick = projeKaydet;
  $("#btnSil").onclick = seciliSil;
  $("#btnGeri").onclick = geriAl;
  $("#btnBirlestir").onclick = birlestir;
  $("#btnAyir").onclick = ayir;
  $("#btnYerlestir").onclick = kutulariYerlestir;
  $("#btnTopluSecili").onclick = () => topluUygula(true);
  $("#btnTopluTum").onclick = () => topluUygula(false);
  $("#topluAlan").onchange = oneriDoldur;
  $("#ara").oninput = tabloCiz;
  $("#boyut").oninput = katmanCiz;
  document.querySelectorAll("#bilgiForm [data-b]").forEach((i) => i.addEventListener("input", () => { S.bilgi[i.dataset.b] = i.value; otoKaydet(); }));
  document.querySelectorAll("#modlar button").forEach((b) => (b.onclick = () => modSec(b.dataset.mod)));
  $("#zoomArti").onclick = () => zoomDegis(1.25);
  $("#zoomEksi").onclick = () => zoomDegis(0.8);
  $("#zoomSigdir").onclick = zoomSigdir;
  $("#gorunum").addEventListener("wheel", (e) => {
    if (!e.ctrlKey || !S.doc_id) return;
    e.preventDefault();
    const r = $("#gorunum").getBoundingClientRect();
    zoomDegis(e.deltaY < 0 ? 1.15 : 1 / 1.15, { x: e.clientX - r.left, y: e.clientY - r.top });
  }, { passive: false });
  document.addEventListener("keydown", (e) => {
    const yaziyor = ["INPUT", "SELECT", "TEXTAREA"].includes(document.activeElement.tagName);
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "z" && !yaziyor) { e.preventDefault(); geriAl(); return; }
    if (yaziyor || !S.doc_id || e.ctrlKey || e.metaKey) return;
    const t = e.key.toLowerCase();
    if (e.key === "Delete" || e.key === "Backspace") { e.preventDefault(); seciliSil(); }
    else if (t === "s") modSec("sec");
    else if (t === "a") modSec("ekle");
    else if (t === "f" || t === "b") modSec("saha");
    else if (t === "o") modSec("ok");
    else if (t === "l") window.listeAcKapa();
    else if (e.key === "PageDown" && S.sayfa < S.sayfalar.length - 1) sayfaGoster(S.sayfa + 1);
    else if (e.key === "PageUp" && S.sayfa > 0) sayfaGoster(S.sayfa - 1);
    else if (e.key === "Escape") { S.secili.clear(); S.vurguPoz = null; secimGuncelle(); kontrolCiz(); modSec("sec"); }
  });
  window.addEventListener("resize", () => S.doc_id && zoomUygula());
}
function modSec(m) {
  S.mod = m;
  document.querySelectorAll("#modlar button").forEach((b) => b.classList.toggle("aktif", b.dataset.mod === m));
  $("#tuval").className = m === "sec" ? "sec" : "ekle";
}

async function sonCalisma() {
  let v; try { v = JSON.parse(localStorage.getItem("kaynak_son") || "null"); } catch (e) { v = null; }
  if (!v?.doc_id) return;
  const r = await fetch(`/api/pdf/${v.doc_id}`, { method: "HEAD" });
  if (!r.ok) return;
  const b = document.createElement("button");
  b.className = "ana"; b.textContent = `↻ Son çalışmaya devam et: ${v.ad} (${v.kaynaklar.length} kaynak)`;
  b.onclick = () => { projeAc(v); mesaj("Son çalışma geri yüklendi."); };
  $("#bos").appendChild(b);
}

S.tur = $("#tur").value;
turArayuz();
olaylar();
katmanOlaylari();
modSec("sec");
sonCalisma();
