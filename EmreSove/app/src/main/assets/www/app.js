'use strict';
/* Emre Söve — söve imalatı için sipariş, katalog, stok, kasa/bütçe, müşteri ve teslimat takibi.
   Tüm veriler telefonda (WebView localStorage) tutulur; Ayarlar'dan yedek alınır. */

const KEY = 'emreSove_v1';
const DURUMLAR = ['Teklif', 'Onaylandı', 'Üretimde', 'Hazır', 'Teslim edildi', 'İptal'];
const DURUM_RENK = { 'Teklif': 'gri', 'Onaylandı': 'mavi', 'Üretimde': 'turuncu', 'Hazır': 'mor', 'Teslim edildi': 'yesil', 'İptal': 'kirmizi' };
const ACIK_DURUM = ['Onaylandı', 'Üretimde', 'Hazır'];          // işi süren siparişler
const BORC_DURUM = ['Onaylandı', 'Üretimde', 'Hazır', 'Teslim edildi']; // müşterinin borcuna yazılanlar
const KATEGORILER = ['Pencere Sövesi', 'Kapı Sövesi', 'Denizlik', 'Kat Silmesi', 'Saçak Silmesi', 'Köşe Taşı', 'Kilit Taşı', 'Kolon / Sütun', 'Harpuşta', 'Kemer / Bordür', 'Süsleme', 'Diğer'];
const KAT_IKON = { 'Pencere Sövesi': '🪟', 'Kapı Sövesi': '🚪', 'Denizlik': '➖', 'Kat Silmesi': '〰️', 'Saçak Silmesi': '🏠', 'Köşe Taşı': '🧱', 'Kilit Taşı': '🔑', 'Kolon / Sütun': '🏛️', 'Harpuşta': '🔺', 'Kemer / Bordür': '🌉', 'Süsleme': '✨', 'Diğer': '📐' };
const BIRIMLER = ['mt', 'adet', 'm²', 'm³', 'kg', 'lt', 'torba', 'paket', 'rulo', 'ton', 'blok'];
const GELIR_KAT = ['Sipariş tahsilatı', 'Diğer gelir'];
const GIDER_KAT = ['Malzeme alımı', 'İşçilik / Maaş', 'Kira', 'Elektrik / Su / Doğalgaz', 'Yakıt / Nakliye', 'Vergi / SGK', 'Makine / Bakım', 'Yemek', 'Diğer gider'];
const ODEME_TURLERI = ['Nakit', 'Havale/EFT', 'Kredi kartı', 'Çek/Senet'];
const AYLAR = ['Ocak', 'Şubat', 'Mart', 'Nisan', 'Mayıs', 'Haziran', 'Temmuz', 'Ağustos', 'Eylül', 'Ekim', 'Kasım', 'Aralık'];

/* ---------- yardımcılar ---------- */
const $ = s => document.querySelector(s);
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const uid = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 7);
function num(v) {
  if (typeof v === 'number') return isFinite(v) ? v : 0;
  let s = String(v ?? '').trim().replace(/\s|₺/g, '');
  if (s.includes(',')) s = s.replace(/\./g, '').replace(',', '.');
  const n = parseFloat(s);
  return isFinite(n) ? n : 0;
}
const r2 = n => Math.round((+n || 0) * 100) / 100;
const para = n => r2(n).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 }) + ' ₺';
const paraK = n => Math.round(+n || 0).toLocaleString('tr-TR') + ' ₺';
const sayi = (n, d = 2) => (+n || 0).toLocaleString('tr-TR', { maximumFractionDigits: d });
const giris = n => (n === '' || n == null) ? '' : String(r2(n)).replace('.', ',');
function iso(d) { return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0'); }
const bugun = () => iso(new Date());
function gunEkle(s, n) { const d = new Date(s + 'T00:00:00'); d.setDate(d.getDate() + n); return iso(d); }
function tarih(s) { if (!s) return '—'; const [y, m, d] = s.split('-'); return `${d}.${m}.${y}`; }
function gunFark(s) { return Math.round((new Date(s + 'T00:00:00') - new Date(bugun() + 'T00:00:00')) / 864e5); }
const ayAnahtar = s => (s || '').slice(0, 7);
function ayAdi(a) { const [y, m] = a.split('-'); return AYLAR[+m - 1] + ' ' + y; }
function ayKaydir(a, n) { const [y, m] = a.split('-').map(Number); const d = new Date(y, m - 1 + n, 1); return iso(d).slice(0, 7); }
const byId = (list, id) => list.find(x => x.id === id);
const sec = (opts, v) => opts.map(o => { const [val, lab] = Array.isArray(o) ? o : [o, o]; return `<option value="${esc(val)}"${String(val) === String(v ?? '') ? ' selected' : ''}>${esc(lab)}</option>`; }).join('');
const deger = id => { const e = document.getElementById(id); return e ? e.value.trim() : ''; };
const isaretli = id => { const e = document.getElementById(id); return !!(e && e.checked); };

let toastZaman;
function toast(m) { const t = $('#toast'); t.textContent = m; t.classList.add('goster'); clearTimeout(toastZaman); toastZaman = setTimeout(() => t.classList.remove('goster'), 2600); }

/* ---------- veri ---------- */
let db;
function bosDb() {
  return {
    surum: 1,
    ayar: { firma: 'Emre Söve', tel: '', adres: '', vergi: '', iban: '', kdv: 20, teklifNotu: 'Teklifimiz 15 gün geçerlidir. Montaj hariçtir. Siparişte %30 kapora alınır.', sonYedek: null, kurulum: false },
    urunler: [], malzemeler: [], hareketler: [], musteriler: [], siparisler: [], kasa: [], butce: {}, sayac: { siparis: 0 }
  };
}
function yukle() {
  try {
    const t = localStorage.getItem(KEY);
    const b = bosDb();
    db = t ? Object.assign(b, JSON.parse(t)) : b;
    db.ayar = Object.assign(bosDb().ayar, db.ayar || {});
  } catch (e) { db = bosDb(); setTimeout(() => uyariKutusu('Kayıtlı veriler okunamadı: ' + e.message), 300); }
}
function kaydet() {
  try { localStorage.setItem(KEY, JSON.stringify(db)); return true; }
  catch (e) { uyariKutusu('Kaydedilemedi! Uygulama hafızası dolmuş olabilir. Ürün fotoğraflarını azaltın veya yedek alıp eski kayıtları silin.\n\n(' + e.message + ')'); return false; }
}
const musteri = id => byId(db.musteriler, id);
const urun = id => byId(db.urunler, id);
const malzeme = id => byId(db.malzemeler, id);
const siparis = id => byId(db.siparisler, id);

/* ---------- hesaplar ---------- */
function sipHesap(s) {
  const ara = s.kalemler.reduce((t, k) => t + num(k.miktar) * num(k.fiyat), 0);
  const isk = Math.min(num(s.iskonto), ara);
  const matrah = ara - isk;
  const kdv = s.kdvEkle ? matrah * num(s.kdvOran) / 100 : 0;
  const top = matrah + kdv;
  const odenen = db.kasa.filter(k => k.siparisId === s.id && k.tip === 'gelir').reduce((t, k) => t + num(k.tutar), 0);
  return { ara, isk, matrah, kdv, top, odenen, kalan: top - odenen };
}
function urunMaliyet(u) {
  if (!u) return 0;
  return (u.recete || []).reduce((t, r) => { const m = malzeme(r.malzemeId); return t + (m ? num(r.miktar) * num(m.birimMaliyet) : 0); }, 0) + num(u.iscilik);
}
function sipMaliyet(s) { return s.kalemler.reduce((t, k) => t + num(k.miktar) * urunMaliyet(urun(k.urunId)), 0); }
function sipIhtiyac(s) {
  const m = {};
  s.kalemler.forEach(k => {
    const u = urun(k.urunId); if (!u) return;
    (u.recete || []).forEach(r => { m[r.malzemeId] = (m[r.malzemeId] || 0) + num(r.miktar) * num(k.miktar); });
  });
  return m;
}
function musteriBakiye(id) {
  const borc = db.siparisler.filter(s => s.musteriId === id && BORC_DURUM.includes(s.durum)).reduce((t, s) => t + sipHesap(s).top, 0);
  const odeme = db.kasa.filter(k => k.musteriId === id && k.tip === 'gelir').reduce((t, k) => t + num(k.tutar), 0);
  return { borc, odeme, bakiye: borc - odeme };
}
function toplamAlacak() { return db.musteriler.reduce((t, m) => t + Math.max(0, musteriBakiye(m.id).bakiye), 0); }
function kritikler() { return db.malzemeler.filter(m => num(m.kritik) > 0 && num(m.miktar) <= num(m.kritik)); }
function ayKasa(ay) {
  const l = db.kasa.filter(k => ayAnahtar(k.tarih) === ay);
  const gelir = l.filter(k => k.tip === 'gelir').reduce((t, k) => t + num(k.tutar), 0);
  const gider = l.filter(k => k.tip === 'gider').reduce((t, k) => t + num(k.tutar), 0);
  return { l, gelir, gider, net: gelir - gider };
}
function sipOzet(s) { return s.kalemler.map(k => `${k.ad} ${sayi(k.miktar)} ${k.birim}`).join(', '); }
function durumEtiket(d) { return `<span class="etiket ${DURUM_RENK[d] || 'gri'}">${esc(d)}</span>`; }
function teslimYazi(s) {
  if (!s.teslimTarihi) return '';
  if (s.durum === 'Teslim edildi') return 'Teslim: ' + tarih(s.teslimEdildi || s.teslimTarihi);
  if (!ACIK_DURUM.includes(s.durum)) return 'Teslim: ' + tarih(s.teslimTarihi);
  const f = gunFark(s.teslimTarihi);
  if (f < 0) return `<span class="kirmiziY">⚠ ${-f} gün gecikti</span>`;
  if (f === 0) return '<span class="kirmiziY">Bugün teslim</span>';
  if (f === 1) return 'Yarın teslim';
  return `${f} gün kaldı (${tarih(s.teslimTarihi)})`;
}

/* ---------- stok hareketi ---------- */
function hareketEkle(malzemeId, tip, miktar, aciklama, ek = {}) {
  const m = malzeme(malzemeId); if (!m) return;
  const fark = tip === 'giris' ? miktar : tip === 'cikis' ? -miktar : miktar; // sayim: miktar = fark
  m.miktar = r2(num(m.miktar) + fark);
  db.hareketler.push(Object.assign({ id: uid(), malzemeId, tarih: bugun(), tip, miktar: r2(miktar), aciklama, kalan: m.miktar }, ek));
}

/* ---------- arayüz durumu ---------- */
const ui = { view: 'panel', param: null, stack: [], filt: { sipDurum: 'Açık', sipAra: '', katAra: '', kat: 'Tümü', stokAra: '', stokFiltre: 'Tümü', musAra: '', kasaSekme: 'hareket', rapor: 'buay' }, ay: bugun().slice(0, 7) };
const modallar = [];

function git(view, param) { ui.stack.push({ view: ui.view, param: ui.param, y: window.scrollY }); ui.view = view; ui.param = param; render(); window.scrollTo(0, 0); }
function sekme(v) { ui.stack = []; ui.view = v; ui.param = null; render(); window.scrollTo(0, 0); }
function geri() {
  if (modallar.length) { modalKapat(); return true; }
  if (ui.stack.length) { const p = ui.stack.pop(); ui.view = p.view; ui.param = p.param; render(); window.scrollTo(0, p.y || 0); return true; }
  if (ui.view !== 'panel') { sekme('panel'); return true; }
  return false;
}
window.geriTusu = () => geri() ? '1' : '0';

const ANA_SEKME = { panel: 'panel', siparisler: 'siparisler', siparis: 'siparisler', katalog: 'katalog', urun: 'katalog', stok: 'stok', malzeme: 'stok', ihtiyac: 'stok', hareketler: 'stok', kasa: 'kasa' };

function render() {
  const v = VIEWS[ui.view] || VIEWS.panel;
  let r;
  try { r = v(ui.param); } catch (e) { console.error(e); r = { title: 'Hata', html: `<div class="uyari kirmizi">Bu ekran açılamadı: ${esc(e.message)}</div>` }; }
  if (!r) { ui.view = 'panel'; ui.stack = []; return render(); }
  const odak = document.activeElement && document.activeElement.id ? { id: document.activeElement.id, s: document.activeElement.selectionStart } : null;
  $('#baslik').textContent = r.title;
  $('#icerik').innerHTML = r.html;
  $('#geriBtn').style.visibility = (ui.stack.length || ui.view !== 'panel') ? 'visible' : 'hidden';
  const ana = ANA_SEKME[ui.view];
  document.querySelectorAll('#alt button').forEach(b => b.classList.toggle('aktif', b.dataset.v === ana));
  const fab = $('#fab');
  if (r.fab) { fab.hidden = false; fab.textContent = r.fab[0]; fab.onclick = r.fab[1]; } else fab.hidden = true;
  if (odak) { const e = document.getElementById(odak.id); if (e) { e.focus(); try { e.setSelectionRange(odak.s, odak.s); } catch (x) { } } }
}

/* ---------- modal ---------- */
function modal(baslik, govde, butonlar = [], opts = {}) {
  const perde = document.createElement('div');
  perde.className = 'perde' + (opts.orta ? ' orta' : '');
  perde.innerHTML = `<div class="pencere"><div class="pb"><span>${esc(baslik)}</span><button data-kapat>×</button></div><div class="pg">${govde}</div>${butonlar.length ? '<div class="pa"></div>' : ''}</div>`;
  const pa = perde.querySelector('.pa');
  butonlar.forEach(b => {
    const btn = document.createElement('button');
    btn.className = 'btn ' + (b.cls || '');
    btn.textContent = b.label;
    btn.onclick = () => { const sonuc = b.fn ? b.fn() : true; if (sonuc !== false) modalKapat(perde); };
    pa.appendChild(btn);
  });
  perde.querySelector('[data-kapat]').onclick = () => modalKapat(perde);
  perde.addEventListener('click', e => { if (e.target === perde) modalKapat(perde); });
  document.body.appendChild(perde);
  modallar.push(perde);
  if (opts.acilinca) opts.acilinca(perde);
  return perde;
}
function modalKapat(p) {
  const el = p || modallar[modallar.length - 1];
  const i = modallar.indexOf(el);
  if (i >= 0) modallar.splice(i, 1);
  if (el) el.remove();
}
function onay(mesaj, evet, evetYazi = 'Evet', cls = 'kirmizi') {
  modal('Onay', `<div style="white-space:pre-line">${esc(mesaj)}</div>`, [{ label: 'Vazgeç', cls: 'gri' }, { label: evetYazi, cls, fn: evet }], { orta: true });
}
function uyariKutusu(m) { modal('Bilgi', `<div style="white-space:pre-line">${esc(m)}</div>`, [{ label: 'Tamam' }], { orta: true }); }
let ilerlemeEl = null;
function ilerleme(yazi, oran) {
  if (oran == null) { if (ilerlemeEl) ilerlemeEl.remove(); ilerlemeEl = null; return; }
  if (!ilerlemeEl) { ilerlemeEl = document.createElement('div'); ilerlemeEl.className = 'ilerleme'; document.body.appendChild(ilerlemeEl); }
  ilerlemeEl.innerHTML = `<div><b>${esc(yazi)}</b><div class="cubuk"><i style="width:${Math.round(oran * 100)}%"></i></div><small>%${Math.round(oran * 100)}</small></div>`;
}
const bekle = ms => new Promise(r => setTimeout(r, ms));

/* ---------- dış işlemler (Android köprüsü / tarayıcı) ---------- */
const AND = window.Android;
function disAc(url) { if (AND) AND.openUrl(url); else window.open(url, '_blank'); }
function paylas(baslik, metin) {
  if (AND) AND.share(baslik, metin);
  else if (navigator.share) navigator.share({ title: baslik, text: metin }).catch(() => { });
  else { navigator.clipboard && navigator.clipboard.writeText(metin); toast('Metin panoya kopyalandı'); }
}
function telAra(tel) { if (!tel) return toast('Telefon numarası yok'); disAc('tel:' + tel.replace(/[^\d+]/g, '')); }
function whatsapp(tel, metin) {
  let t = (tel || '').replace(/\D/g, '');
  if (t.startsWith('0')) t = '9' + t; else if (t.length === 10) t = '90' + t;
  disAc('https://wa.me/' + t + (metin ? '?text=' + encodeURIComponent(metin) : ''));
}
function haritaAc(adres) { disAc('https://www.google.com/maps/search/?api=1&query=' + encodeURIComponent(adres)); }
function dosyaKaydet(ad, mime, icerik) {
  if (AND) { AND.saveFile(ad, mime, icerik); return; }
  const a = document.createElement('a');
  a.href = URL.createObjectURL(new Blob([icerik], { type: mime }));
  a.download = ad; document.body.appendChild(a); a.click(); a.remove();
  window.onFileSaved && window.onFileSaved(true, 'İndirildi');
}
let dosyaAcildi = null;
function dosyaAc(cb) {
  dosyaAcildi = cb;
  if (AND) { AND.openFile(); return; }
  const inp = document.createElement('input'); inp.type = 'file'; inp.accept = '.json,application/json';
  inp.onchange = () => { const f = inp.files[0]; if (!f) return; const r = new FileReader(); r.onload = () => window.onFileOpened(true, r.result); r.readAsText(f); };
  inp.click();
}
let kayitSonrasi = null;
window.onFileSaved = (ok, msg) => { ilerleme(); toast(ok ? '✔ ' + msg : msg); if (ok && kayitSonrasi) kayitSonrasi(); kayitSonrasi = null; };
window.onFileOpened = (ok, veri) => { if (!ok) { ilerleme(); toast(veri); return; } if (dosyaAcildi) dosyaAcildi(veri); };
function yazdir(html, ad) {
  if (AND) { AND.print(html, ad); return; }
  const w = window.open('', '_blank'); if (!w) return toast('Açılır pencere engellendi');
  w.document.write(html); w.document.close(); setTimeout(() => w.print(), 300);
}

/* =================================================================
   EKRANLAR
   ================================================================= */
const VIEWS = {};

/* ---------- PANEL ---------- */
VIEWS.panel = () => {
  const acik = db.siparisler.filter(s => ACIK_DURUM.includes(s.durum));
  const geciken = acik.filter(s => s.teslimTarihi && gunFark(s.teslimTarihi) < 0);
  const hafta = acik.filter(s => s.teslimTarihi && gunFark(s.teslimTarihi) >= 0 && gunFark(s.teslimTarihi) <= 7);
  const teklif = db.siparisler.filter(s => s.durum === 'Teklif');
  const kr = kritikler();
  const ay = ayKasa(bugun().slice(0, 7));
  const alacak = toplamAlacak();
  let h = '';
  const yedekGun = db.ayar.sonYedek ? -gunFark(db.ayar.sonYedek) : null;
  if (db.siparisler.length + db.malzemeler.length > 0 && (yedekGun == null || yedekGun > 7))
    h += `<div class="uyari" data-act="git" data-v="ayarlar">💾 ${yedekGun == null ? 'Henüz hiç yedek almadınız.' : yedekGun + ' gündür yedek alınmadı.'} Telefon bozulursa veriler kaybolmasın diye <b>Ayarlar → Yedek al</b>.</div>`;
  if (geciken.length) h += `<div class="uyari kirmizi" data-act="git" data-v="takvim">⚠ ${geciken.length} siparişin teslim tarihi geçti!</div>`;
  butceAsimlari(bugun().slice(0, 7)).forEach(b => { h += `<div class="uyari">📉 <b>${esc(b.kat)}</b> bütçesi aşıldı: ${paraK(b.harcanan)} / ${paraK(b.limit)}</div>`; });

  h += `<div class="hizli">
    <button data-act="yeniSiparis"><span>📝</span>Sipariş</button>
    <button data-act="kasaYeni" data-tip="gelir"><span>💵</span>Tahsilat</button>
    <button data-act="kasaYeni" data-tip="gider"><span>🧾</span>Gider</button>
    <button data-act="stokGirisSec"><span>📥</span>Stok giriş</button>
  </div>`;
  h += `<div class="izgara">
    <div class="kpi tik" data-act="sipFiltreGit" data-d="Açık"><small>Süren sipariş</small><b>${acik.length}</b></div>
    <div class="kpi tik mavi" data-act="git" data-v="takvim"><small>7 gün içinde teslim</small><b>${hafta.length}</b></div>
    <div class="kpi tik ${geciken.length ? 'kirmizi' : 'yesil'}" data-act="git" data-v="takvim"><small>Geciken</small><b>${geciken.length}</b></div>
    <div class="kpi tik ${kr.length ? 'kirmizi' : 'yesil'}" data-act="stokKritikGit"><small>Kritik stok</small><b>${kr.length}</b></div>
    <div class="kpi tik mor" data-act="sipFiltreGit" data-d="Teklif"><small>Bekleyen teklif</small><b>${teklif.length}</b></div>
    <div class="kpi tik" data-act="git" data-v="musteriler"><small>Toplam alacak</small><b class="k">${paraK(alacak)}</b></div>
  </div>`;
  h += `<div class="kart" data-act="sekme" data-v="kasa"><h3>${AYLAR[new Date().getMonth()]} ayı kasa <small>detay ›</small></h3>
    <div class="izgara izgara3" style="margin:0">
      <div><small class="solukY">Gelir</small><br><b class="yesilY">${paraK(ay.gelir)}</b></div>
      <div><small class="solukY">Gider</small><br><b class="kirmiziY">${paraK(ay.gider)}</b></div>
      <div><small class="solukY">Net</small><br><b class="${ay.net >= 0 ? 'yesilY' : 'kirmiziY'}">${paraK(ay.net)}</b></div>
    </div></div>`;
  const yak = acik.slice().sort((a, b) => (a.teslimTarihi || '9999').localeCompare(b.teslimTarihi || '9999')).slice(0, 5);
  h += `<div class="kart"><h3>Yaklaşan teslimatlar <small data-act="git" data-v="takvim">tümü ›</small></h3>${yak.length ? yak.map(sipSatir).join('') : '<div class="bos">Süren sipariş yok</div>'}</div>`;
  if (kr.length) h += `<div class="kart"><h3>Azalan malzemeler <small data-act="stokKritikGit">stok ›</small></h3>${kr.map(malzemeSatir).join('')}</div>`;
  return { title: db.ayar.firma || 'Emre Söve', html: h };
};

function butceAsimlari(ay) {
  const k = ayKasa(ay);
  return Object.entries(db.butce || {}).filter(([, l]) => num(l) > 0).map(([kat, limit]) => {
    const harcanan = k.l.filter(x => x.tip === 'gider' && x.kategori === kat).reduce((t, x) => t + num(x.tutar), 0);
    return { kat, limit: num(limit), harcanan };
  }).filter(b => b.harcanan > b.limit);
}

/* ---------- SİPARİŞLER ---------- */
function sipSatir(s) {
  const m = musteri(s.musteriId); const h = sipHesap(s);
  return `<div class="satir tik" data-act="git" data-v="siparis" data-id="${s.id}">
    <div class="orta"><b>#${s.no} · ${esc(m ? m.ad : 'Müşteri yok')}</b><small>${esc(sipOzet(s)) || 'Kalem yok'}</small><small>${teslimYazi(s)}</small></div>
    <div class="sag">${durumEtiket(s.durum)}<small>${paraK(h.top)}</small>${h.kalan > 0.009 && s.durum !== 'Teklif' && s.durum !== 'İptal' ? `<small class="kirmiziY">kalan ${paraK(h.kalan)}</small>` : ''}</div></div>`;
}
VIEWS.siparisler = () => {
  const f = ui.filt;
  const filtreler = ['Açık', 'Tümü', ...DURUMLAR];
  const say = d => d === 'Tümü' ? db.siparisler.length : d === 'Açık' ? db.siparisler.filter(s => ACIK_DURUM.includes(s.durum)).length : db.siparisler.filter(s => s.durum === d).length;
  let l = db.siparisler.filter(s => f.sipDurum === 'Tümü' || (f.sipDurum === 'Açık' ? ACIK_DURUM.includes(s.durum) : s.durum === f.sipDurum));
  const q = f.sipAra.toLocaleLowerCase('tr');
  if (q) l = l.filter(s => { const m = musteri(s.musteriId); return ('#' + s.no + ' ' + (m ? m.ad + ' ' + m.tel : '') + ' ' + sipOzet(s) + ' ' + (s.adres || '')).toLocaleLowerCase('tr').includes(q); });
  l.sort((a, b) => f.sipDurum === 'Açık' ? (a.teslimTarihi || '9999').localeCompare(b.teslimTarihi || '9999') : b.no - a.no);
  let h = `<input id="sipAra" class="ara" type="search" placeholder="🔍 Müşteri, ürün, sipariş no ara" value="${esc(f.sipAra)}" data-filt="sipAra">`;
  h += `<div class="cipler">${filtreler.map(d => `<button class="cip ${f.sipDurum === d ? 'aktif' : ''}" data-act="filtre" data-k="sipDurum" data-d="${d}">${d}<i>${say(d)}</i></button>`).join('')}</div>`;
  h += l.length ? `<div class="liste">${l.map(sipSatir).join('')}</div>` : '<div class="bos">Sipariş bulunamadı.<br>Sağ alttaki düğmeyle yeni sipariş ekleyin.</div>';
  return { title: 'Siparişler', html: h, fab: ['+ Yeni sipariş', () => siparisFormu()] };
};

VIEWS.siparis = id => {
  const s = siparis(id); if (!s) return null;
  const m = musteri(s.musteriId); const h = sipHesap(s);
  const idx = DURUMLAR.indexOf(s.durum);
  let x = `<div class="kart"><h3><span>#${s.no} ${durumEtiket(s.durum)}</span><small>${tarih(s.tarih)}</small></h3>
    <div class="adimlar">${DURUMLAR.slice(0, 5).map((d, i) => `<button class="${i < idx && s.durum !== 'İptal' ? 'gecti' : ''} ${d === s.durum ? 'simdi' : ''}" data-act="durumDegis" data-id="${s.id}" data-d="${d}">${d}</button>`).join('')}</div>
    <div style="margin-top:8px">${teslimYazi(s) || '<span class="solukY">Teslim tarihi girilmemiş</span>'}</div></div>`;
  if (m) x += `<div class="kart"><h3>${esc(m.ad)} <small data-act="git" data-v="musteri" data-id="${m.id}">müşteri ›</small></h3>
    ${m.tel ? `<div class="solukY">📞 ${esc(m.tel)}</div>` : ''}
    ${s.adres || m.adres ? `<div class="solukY" style="margin-top:4px">📍 ${esc(s.adres || m.adres)}</div>` : ''}
    <div class="btnlar" style="margin-top:10px">
      ${m.tel ? `<button class="btn kucuk ikinci" data-act="ara" data-tel="${esc(m.tel)}">📞 Ara</button><button class="btn kucuk ikinci" data-act="sipWhatsapp" data-id="${s.id}">💬 WhatsApp</button>` : ''}
      ${s.adres || m.adres ? `<button class="btn kucuk ikinci" data-act="harita" data-a="${esc(s.adres || m.adres)}">🗺️ Yol tarifi</button>` : ''}
    </div></div>`;
  x += `<div class="kart"><h3>Ürünler</h3><table class="tablo"><tr><th>Ürün</th><th class="s">Miktar</th><th class="s">Tutar</th></tr>
    ${s.kalemler.map(k => `<tr><td>${esc(k.ad)}${k.not ? `<br><small class="solukY">${esc(k.not)}</small>` : ''}<br><small class="solukY">${para(k.fiyat)} / ${esc(k.birim)}</small></td><td class="s">${sayi(k.miktar)} ${esc(k.birim)}</td><td class="s">${para(num(k.miktar) * num(k.fiyat))}</td></tr>`).join('')}</table>
    <div class="toplamlar" style="margin-top:8px">
      <div><span>Ara toplam</span><span>${para(h.ara)}</span></div>
      ${h.isk ? `<div><span>İskonto</span><span>− ${para(h.isk)}</span></div>` : ''}
      ${s.kdvEkle ? `<div><span>KDV %${sayi(s.kdvOran)}</span><span>${para(h.kdv)}</span></div>` : ''}
      <div class="buyuk"><span>Genel toplam</span><span>${para(h.top)}</span></div>
      <div class="yesilY"><span>Ödenen</span><span>${para(h.odenen)}</span></div>
      <div class="${h.kalan > 0.009 ? 'kirmiziY' : 'yesilY'}" style="font-weight:700"><span>Kalan</span><span>${para(h.kalan)}</span></div>
    </div></div>`;
  const odemeler = db.kasa.filter(k => k.siparisId === s.id && k.tip === 'gelir');
  x += `<div class="kart"><h3>Ödemeler <button class="btn kucuk yesil" data-act="odemeAl" data-id="${s.id}">+ Ödeme al</button></h3>
    ${odemeler.length ? odemeler.map(k => `<div class="satir tik" data-act="kasaDuzenle" data-id="${k.id}"><div class="orta"><b>${para(k.tutar)}</b><small>${tarih(k.tarih)} · ${esc(k.odemeTuru || '')} ${esc(k.aciklama || '')}</small></div></div>`).join('') : '<div class="solukY">Henüz ödeme alınmadı.</div>'}</div>`;
  // malzeme ihtiyacı
  const iht = sipIhtiyac(s); const ids = Object.keys(iht);
  if (ids.length) {
    x += `<div class="kart"><h3>Malzeme ihtiyacı ${s.stokDusuldu ? '<span class="etiket yesil">stoktan düşüldü</span>' : ''}</h3><table class="tablo"><tr><th>Malzeme</th><th class="s">Gerekli</th><th class="s">Stokta</th></tr>
      ${ids.map(mid => { const mz = malzeme(mid); if (!mz) return ''; const yetmez = !s.stokDusuldu && num(mz.miktar) < iht[mid]; return `<tr><td>${esc(mz.ad)}</td><td class="s">${sayi(iht[mid])} ${esc(mz.birim)}</td><td class="s ${yetmez ? 'kirmiziY' : ''}">${sayi(mz.miktar)} ${yetmez ? '⚠' : ''}</td></tr>`; }).join('')}</table>
      <div style="margin-top:10px">${s.stokDusuldu ? `<button class="btn kucuk gri" data-act="stokGeriAl" data-id="${s.id}">↩ Malzemeyi stoğa geri al</button>` : `<button class="btn kucuk" data-act="stokDus" data-id="${s.id}">📦 Malzemeyi stoktan düş</button>`}</div></div>`;
  }
  const mal = sipMaliyet(s);
  if (mal > 0) x += `<div class="kart"><h3>Maliyet & kâr (tahmini)</h3>
    <div class="bilgi-satir"><span>Satış (KDV hariç)</span><span>${para(h.matrah)}</span></div>
    <div class="bilgi-satir"><span>Malzeme + işçilik maliyeti</span><span>${para(mal)}</span></div>
    <div class="bilgi-satir"><span><b>Kâr</b></span><span class="${h.matrah - mal >= 0 ? 'yesilY' : 'kirmiziY'}"><b>${para(h.matrah - mal)}</b> (%${h.matrah ? sayi((h.matrah - mal) / h.matrah * 100, 0) : 0})</span></div></div>`;
  if (s.not) x += `<div class="kart"><h3>Not</h3><div style="white-space:pre-line">${esc(s.not)}</div></div>`;
  x += `<div class="btnlar" style="margin-bottom:10px">
    <button class="btn ikinci" data-act="sipYazdir" data-id="${s.id}">🖨️ ${s.durum === 'Teklif' ? 'Teklif' : 'Fiş'} PDF</button>
    <button class="btn ikinci" data-act="sipPaylas" data-id="${s.id}">📤 Paylaş</button></div>
    <div class="btnlar" style="margin-bottom:10px">
    <button class="btn ikinci" data-act="sipKopya" data-id="${s.id}">📄 Kopyala</button>
    ${s.durum !== 'İptal' ? `<button class="btn gri" data-act="durumDegis" data-id="${s.id}" data-d="İptal">✖ İptal et</button>` : ''}
    <button class="btn kirmizi" data-act="sipSil" data-id="${s.id}">🗑️ Sil</button></div>`;
  return { title: 'Sipariş #' + s.no, html: x, fab: ['✏️ Düzenle', () => siparisFormu(s.id)] };
};

function siparisFormu(id, kopya) {
  const eski = id ? siparis(id) : null;
  const s = eski ? JSON.parse(JSON.stringify(eski)) : (kopya || { durum: 'Onaylandı', tarih: bugun(), teslimTarihi: gunEkle(bugun(), 10), kalemler: [], iskonto: 0, kdvEkle: false, kdvOran: db.ayar.kdv, adres: '', not: '' });
  if (!s.kalemler.length) s.kalemler.push({ urunId: '', ad: '', birim: 'mt', miktar: 1, fiyat: 0 });
  const musOpts = [['', '— Müşteri seçin —'], ['__yeni', '+ Yeni müşteri'], ...db.musteriler.slice().sort((a, b) => a.ad.localeCompare(b.ad, 'tr')).map(m => [m.id, m.ad])];
  const urunOpts = [['', '— Serbest kalem —'], ...db.urunler.map(u => [u.id, (u.kod ? u.kod + ' · ' : '') + u.ad])];
  const govde = `
    <label class="alan">Müşteri<select id="f_mus">${sec(musOpts, s.musteriId)}</select></label>
    <div id="yeniMus" hidden><div class="yan"><label class="alan">Ad Soyad / Firma<input id="f_musAd"></label><label class="alan">Telefon<input id="f_musTel" type="tel"></label></div></div>
    <div class="yan"><label class="alan">Durum<select id="f_durum">${sec(DURUMLAR, s.durum)}</select></label><label class="alan">Sipariş tarihi<input id="f_tarih" type="date" value="${s.tarih}"></label></div>
    <label class="alan">Teslim tarihi<input id="f_teslim" type="date" value="${s.teslimTarihi || ''}"></label>
    <label class="alan">Teslim / şantiye adresi<input id="f_adres" value="${esc(s.adres)}" placeholder="Boşsa müşteri adresi kullanılır"></label>
    <div style="font-weight:700;margin:6px 0 8px;color:var(--koyu)">Ürünler</div>
    <div id="kalemler"></div>
    <button class="btn ikinci tam" id="kalemEkle" style="margin-bottom:12px">+ Ürün ekle</button>
    <div class="yan"><label class="alan">İskonto (₺)<input id="f_isk" inputmode="decimal" value="${giris(s.iskonto || '')}"></label><label class="alan">KDV %<input id="f_kdvOran" inputmode="decimal" value="${giris(s.kdvOran ?? db.ayar.kdv)}"></label></div>
    <label class="kutu"><input type="checkbox" id="f_kdv" ${s.kdvEkle ? 'checked' : ''}> Fiyatlara KDV ekle</label>
    ${!eski ? `<label class="alan">Alınan kapora / ön ödeme (₺)<input id="f_kapora" inputmode="decimal" placeholder="0"></label>` : ''}
    <label class="alan">Not<textarea id="f_not" placeholder="Ölçü, renk, desen, montaj notu...">${esc(s.not)}</textarea></label>
    <div class="kart toplamlar" id="sipToplam" style="background:var(--acik)"></div>`;
  const p = modal(eski ? 'Siparişi düzenle #' + eski.no : 'Yeni sipariş', govde, [{ label: 'Vazgeç', cls: 'gri' }, { label: 'Kaydet', fn: kaydetFn }], {
    acilinca: p => {
      const kutu = p.querySelector('#kalemler');
      const ciz = () => {
        kutu.innerHTML = s.kalemler.map((k, i) => `<div class="kalem" data-i="${i}">
          <div class="ust"><select data-k="urunId">${sec(urunOpts, k.urunId)}</select><button class="sil" data-sil="${i}">✕</button></div>
          ${k.urunId ? '' : `<input data-k="ad" placeholder="Ürün / iş adı" value="${esc(k.ad)}" style="margin-top:6px">`}
          <div class="yan"><div><label>Miktar</label><input data-k="miktar" inputmode="decimal" value="${giris(k.miktar)}"></div>
          <div><label>Birim</label><select data-k="birim">${sec(BIRIMLER, k.birim)}</select></div>
          <div><label>Birim fiyat ₺</label><input data-k="fiyat" inputmode="decimal" value="${giris(k.fiyat)}"></div></div>
          <input data-k="not" placeholder="Ölçü / açıklama (isteğe bağlı)" value="${esc(k.not || '')}" style="margin-top:6px">
          <div style="text-align:right;font-weight:700;margin-top:6px">${para(num(k.miktar) * num(k.fiyat))}</div></div>`).join('');
        toplam();
      };
      const toplam = () => {
        const g = { ...s, iskonto: num(deger('f_isk')), kdvEkle: isaretli('f_kdv'), kdvOran: num(deger('f_kdvOran')), id: '__' };
        const h = sipHesap(g);
        const mal = sipMaliyet(g);
        p.querySelector('#sipToplam').innerHTML = `<div><span>Ara toplam</span><span>${para(h.ara)}</span></div>${h.isk ? `<div><span>İskonto</span><span>− ${para(h.isk)}</span></div>` : ''}${g.kdvEkle ? `<div><span>KDV</span><span>${para(h.kdv)}</span></div>` : ''}<div class="buyuk"><span>Genel toplam</span><span>${para(h.top)}</span></div>${mal > 0 ? `<div class="solukY"><span>Tahmini maliyet / kâr</span><span>${paraK(mal)} / ${paraK(h.matrah - mal)}</span></div>` : ''}`;
      };
      kutu.addEventListener('input', e => {
        const el = e.target; const k = el.dataset.k; if (!k) return;
        const i = +el.closest('.kalem').dataset.i; const kal = s.kalemler[i];
        if (k === 'urunId') {
          kal.urunId = el.value; const u = urun(el.value);
          if (u) { kal.ad = u.ad; kal.birim = u.birim; kal.fiyat = num(u.fiyat); } else kal.ad = '';
          ciz(); return;
        }
        kal[k] = (k === 'miktar' || k === 'fiyat') ? num(el.value) : el.value;
        if (k === 'miktar' || k === 'fiyat') { el.closest('.kalem').lastElementChild.textContent = para(num(kal.miktar) * num(kal.fiyat)); toplam(); }
      });
      kutu.addEventListener('click', e => { const b = e.target.closest('[data-sil]'); if (b) { s.kalemler.splice(+b.dataset.sil, 1); ciz(); } });
      p.querySelector('#kalemEkle').onclick = () => { s.kalemler.push({ urunId: '', ad: '', birim: 'mt', miktar: 1, fiyat: 0 }); ciz(); };
      ['f_isk', 'f_kdvOran', 'f_kdv'].forEach(i => p.querySelector('#' + i).addEventListener('input', toplam));
      const mus = p.querySelector('#f_mus');
      mus.onchange = () => {
        p.querySelector('#yeniMus').hidden = mus.value !== '__yeni';
        const m = musteri(mus.value); const a = p.querySelector('#f_adres'); if (m && !a.value) a.placeholder = m.adres || 'Adres';
      };
      ciz();
    }
  });
  function kaydetFn() {
    let musteriId = deger('f_mus');
    if (musteriId === '__yeni') {
      const ad = deger('f_musAd'); if (!ad) { toast('Yeni müşterinin adını yazın'); return false; }
      const m = { id: uid(), ad, tel: deger('f_musTel'), adres: deger('f_adres'), not: '' };
      db.musteriler.push(m); musteriId = m.id;
    }
    if (!musteriId) { toast('Müşteri seçin'); return false; }
    const gecerli = s.kalemler.filter(k => (k.urunId || (k.ad || '').trim()) && num(k.miktar) > 0);
    if (!gecerli.length) { toast('En az bir ürün ekleyin (ürün seçin / ad yazın, miktar > 0)'); return false; }
    s.kalemler = gecerli;
    s.kalemler.forEach(k => { const u = urun(k.urunId); if (u) k.ad = u.ad; });
    const eskiDurum = eski ? eski.durum : null;
    Object.assign(s, { musteriId, durum: deger('f_durum'), tarih: deger('f_tarih') || bugun(), teslimTarihi: deger('f_teslim'), adres: deger('f_adres'), iskonto: num(deger('f_isk')), kdvEkle: isaretli('f_kdv'), kdvOran: num(deger('f_kdvOran')), not: deger('f_not') });
    if (eski) Object.assign(eski, s);
    else {
      db.sayac.siparis = (db.sayac.siparis || 0) + 1;
      s.id = uid(); s.no = db.sayac.siparis; s.stokDusuldu = false; s.olusturma = new Date().toISOString();
      db.siparisler.push(s);
      const kap = num(deger('f_kapora'));
      if (kap > 0) db.kasa.push({ id: uid(), tip: 'gelir', tarih: bugun(), tutar: kap, kategori: 'Sipariş tahsilatı', odemeTuru: 'Nakit', aciklama: 'Kapora #' + s.no, siparisId: s.id, musteriId });
    }
    const hedef = eski || s;
    if (hedef.durum === 'Teslim edildi' && !hedef.teslimEdildi) hedef.teslimEdildi = bugun();
    kaydet();
    toast('✔ Sipariş kaydedildi');
    if (!eski) git('siparis', s.id); else render();
    if (hedef.durum === 'Üretimde' && eskiDurum !== 'Üretimde' && !hedef.stokDusuldu && Object.keys(sipIhtiyac(hedef)).length) setTimeout(() => stokDusSor(hedef), 250);
  }
}

function durumDegistir(s, d) {
  if (s.durum === d) return;
  const uygula = () => {
    const onceki = s.durum;
    s.durum = d;
    if (d === 'Teslim edildi') s.teslimEdildi = bugun();
    kaydet(); render(); toast('Durum: ' + d);
    if (d === 'Üretimde' && !s.stokDusuldu && Object.keys(sipIhtiyac(s)).length) setTimeout(() => stokDusSor(s), 200);
    if (d === 'İptal' && s.stokDusuldu) setTimeout(() => onay('Bu siparişin malzemesi stoktan düşülmüştü. Stoğa geri alınsın mı?', () => { stokGeriAl(s); }, 'Geri al', ''), 200);
    if (d === 'Teslim edildi') { const h = sipHesap(s); if (h.kalan > 0.009) setTimeout(() => onay(`Teslim edildi. Müşterinin bu siparişten ${para(h.kalan)} borcu kaldı. Şimdi ödeme almak ister misiniz?`, () => { odemeFormu(s); }, 'Ödeme al', 'yesil'), 200); }
    void onceki;
  };
  if (d === 'İptal') onay(`#${s.no} siparişi iptal edilsin mi?`, uygula, 'İptal et'); else uygula();
}
function stokDusSor(s) {
  const iht = sipIhtiyac(s);
  const sat = Object.keys(iht).map(mid => { const m = malzeme(mid); return m ? `• ${m.ad}: ${sayi(iht[mid])} ${m.birim} (stok ${sayi(m.miktar)})${num(m.miktar) < iht[mid] ? ' ⚠ yetersiz' : ''}` : ''; }).join('\n');
  onay(`#${s.no} üretime alındı. Reçeteye göre şu malzemeler stoktan düşülsün mü?\n\n${sat}`, () => stokDus(s), 'Stoktan düş', '');
}
function stokDus(s) {
  const iht = sipIhtiyac(s);
  Object.keys(iht).forEach(mid => hareketEkle(mid, 'cikis', iht[mid], `Sipariş #${s.no} üretimi`, { siparisId: s.id }));
  s.stokDusuldu = true; kaydet(); render(); toast('✔ Malzemeler stoktan düşüldü');
}
function stokGeriAl(s) {
  db.hareketler.filter(h => h.siparisId === s.id && h.tip === 'cikis' && !h.iade).forEach(h => { h.iade = true; hareketEkle(h.malzemeId, 'giris', h.miktar, `Sipariş #${s.no} iade/iptal`, { siparisId: s.id, iade: true }); });
  s.stokDusuldu = false; kaydet(); render(); toast('↩ Malzemeler stoğa geri alındı');
}

function sipMetin(s) {
  const m = musteri(s.musteriId); const h = sipHesap(s); const a = db.ayar;
  let t = `*${a.firma || 'Emre Söve'}* — ${s.durum === 'Teklif' ? 'FİYAT TEKLİFİ' : 'SİPARİŞ'} #${s.no}\nTarih: ${tarih(s.tarih)}\nSayın ${m ? m.ad : ''},\n\n`;
  s.kalemler.forEach(k => { t += `• ${k.ad}${k.not ? ' (' + k.not + ')' : ''}: ${sayi(k.miktar)} ${k.birim} × ${para(k.fiyat)} = ${para(num(k.miktar) * num(k.fiyat))}\n`; });
  t += `\nAra toplam: ${para(h.ara)}`;
  if (h.isk) t += `\nİskonto: −${para(h.isk)}`;
  if (s.kdvEkle) t += `\nKDV %${sayi(s.kdvOran)}: ${para(h.kdv)}`;
  t += `\n*Toplam: ${para(h.top)}*`;
  if (s.durum !== 'Teklif' && h.odenen > 0) t += `\nÖdenen: ${para(h.odenen)}\nKalan: ${para(h.kalan)}`;
  if (s.teslimTarihi && s.durum !== 'Teslim edildi') t += `\nTeslim tarihi: ${tarih(s.teslimTarihi)}`;
  if (s.durum === 'Teklif' && a.teklifNotu) t += `\n\n${a.teklifNotu}`;
  if (a.iban) t += `\n\nIBAN: ${a.iban}`;
  if (a.tel) t += `\nTel: ${a.tel}`;
  return t;
}
function sipHtml(s) {
  const m = musteri(s.musteriId) || {}; const h = sipHesap(s); const a = db.ayar;
  const teklif = s.durum === 'Teklif';
  return `<!DOCTYPE html><html><head><meta charset="utf-8"><title>${teklif ? 'Teklif' : 'Sipariş'} ${s.no}</title><style>
  body{font-family:Arial,sans-serif;color:#222;margin:28px;font-size:13px}
  .ust{display:flex;justify-content:space-between;border-bottom:3px solid #9A3412;padding-bottom:12px;margin-bottom:16px}
  .firma{font-size:24px;font-weight:bold;color:#9A3412} .baslik{font-size:20px;font-weight:bold;text-align:right}
  table{width:100%;border-collapse:collapse;margin-top:14px} th{background:#FFF7ED;color:#7C2D12;text-align:left;padding:8px;border-bottom:2px solid #9A3412}
  td{padding:8px;border-bottom:1px solid #ddd} .s{text-align:right;white-space:nowrap}
  .top{width:45%;margin-left:auto;margin-top:12px} .top div{display:flex;justify-content:space-between;padding:4px 8px}
  .genel{font-size:16px;font-weight:bold;background:#9A3412;color:#fff;border-radius:4px}
  .not{margin-top:26px;padding:10px;background:#F5F5F4;border-radius:6px;white-space:pre-line}
  .imza{display:flex;justify-content:space-between;margin-top:60px} .imza div{width:40%;border-top:1px solid #999;text-align:center;padding-top:6px}
  </style></head><body>
  <div class="ust"><div><div class="firma">${esc(a.firma || 'Emre Söve')}</div><div>${esc(a.adres)}</div><div>${a.tel ? 'Tel: ' + esc(a.tel) : ''}</div>${a.vergi ? `<div>Vergi: ${esc(a.vergi)}</div>` : ''}</div>
  <div><div class="baslik">${teklif ? 'FİYAT TEKLİFİ' : 'SİPARİŞ FİŞİ'}</div><div class="s">No: ${s.no}</div><div class="s">Tarih: ${tarih(s.tarih)}</div>${s.teslimTarihi ? `<div class="s">Teslim: ${tarih(s.teslimTarihi)}</div>` : ''}</div></div>
  <div><b>Sayın:</b> ${esc(m.ad || '')}${m.tel ? ' — ' + esc(m.tel) : ''}<br>${esc(s.adres || m.adres || '')}</div>
  <table><tr><th>#</th><th>Ürün / Açıklama</th><th class="s">Miktar</th><th class="s">Birim fiyat</th><th class="s">Tutar</th></tr>
  ${s.kalemler.map((k, i) => `<tr><td>${i + 1}</td><td>${esc(k.ad)}${k.not ? '<br><small>' + esc(k.not) + '</small>' : ''}</td><td class="s">${sayi(k.miktar)} ${esc(k.birim)}</td><td class="s">${para(k.fiyat)}</td><td class="s">${para(num(k.miktar) * num(k.fiyat))}</td></tr>`).join('')}</table>
  <div class="top"><div><span>Ara toplam</span><span>${para(h.ara)}</span></div>${h.isk ? `<div><span>İskonto</span><span>−${para(h.isk)}</span></div>` : ''}${s.kdvEkle ? `<div><span>KDV %${sayi(s.kdvOran)}</span><span>${para(h.kdv)}</span></div>` : ''}<div class="genel"><span>TOPLAM</span><span>${para(h.top)}</span></div>
  ${!teklif && h.odenen > 0 ? `<div><span>Ödenen</span><span>${para(h.odenen)}</span></div><div><b>Kalan</b><b>${para(h.kalan)}</b></div>` : ''}</div>
  ${s.not || (teklif && a.teklifNotu) || a.iban ? `<div class="not">${esc([s.not, teklif ? a.teklifNotu : '', a.iban ? 'IBAN: ' + a.iban : ''].filter(Boolean).join('\n'))}</div>` : ''}
  <div class="imza"><div>Teslim eden / Firma</div><div>Teslim alan / Müşteri</div></div>
  </body></html>`;
}

/* ---------- ÖDEME ---------- */
function odemeFormu(s, musteriId) {
  const h = s ? sipHesap(s) : null;
  const mId = s ? s.musteriId : musteriId;
  const acikSip = db.siparisler.filter(x => x.musteriId === mId && BORC_DURUM.includes(x.durum) && sipHesap(x).kalan > 0.009);
  const govde = `${s ? `<div class="uyari">#${s.no} · Kalan borç: <b>${para(h.kalan)}</b></div>` : `<label class="alan">Hangi sipariş için?<select id="f_sip">${sec([['', 'Genel (sipariş seçmeden)'], ...acikSip.map(x => [x.id, `#${x.no} — kalan ${paraK(sipHesap(x).kalan)}`])])}</select></label>`}
    <label class="alan">Tutar (₺)<input id="f_tutar" inputmode="decimal" value="${s && h.kalan > 0 ? giris(h.kalan) : ''}"></label>
    <div class="yan"><label class="alan">Ödeme türü<select id="f_tur">${sec(ODEME_TURLERI)}</select></label><label class="alan">Tarih<input id="f_tarih" type="date" value="${bugun()}"></label></div>
    <label class="alan">Açıklama<input id="f_ack" placeholder="isteğe bağlı"></label>`;
  modal('Ödeme al', govde, [{ label: 'Vazgeç', cls: 'gri' }, {
    label: 'Kaydet', cls: 'yesil', fn: () => {
      const t = num(deger('f_tutar')); if (t <= 0) { toast('Tutar girin'); return false; }
      const sid = s ? s.id : deger('f_sip');
      const ss = siparis(sid);
      db.kasa.push({ id: uid(), tip: 'gelir', tarih: deger('f_tarih') || bugun(), tutar: t, kategori: 'Sipariş tahsilatı', odemeTuru: deger('f_tur'), aciklama: deger('f_ack') || (ss ? 'Sipariş #' + ss.no : 'Tahsilat'), siparisId: sid || null, musteriId: mId });
      kaydet(); render(); toast('✔ Ödeme kaydedildi');
    }
  }]);
}

/* ---------- KATALOG ---------- */
VIEWS.katalog = () => {
  const f = ui.filt;
  const katlar = ['Tümü', ...KATEGORILER.filter(k => db.urunler.some(u => u.kategori === k))];
  let l = db.urunler.filter(u => f.kat === 'Tümü' || u.kategori === f.kat);
  const q = f.katAra.toLocaleLowerCase('tr');
  if (q) l = l.filter(u => (u.ad + ' ' + (u.kod || '') + ' ' + (u.olcu || '') + ' ' + u.kategori).toLocaleLowerCase('tr').includes(q));
  let h = `<input id="katAra" class="ara" type="search" placeholder="🔍 Ürün ara" value="${esc(f.katAra)}" data-filt="katAra">`;
  if (katlar.length > 2) h += `<div class="cipler">${katlar.map(k => `<button class="cip ${f.kat === k ? 'aktif' : ''}" data-act="filtre" data-k="kat" data-d="${esc(k)}">${esc(k)}</button>`).join('')}</div>`;
  h += l.length ? `<div class="urunler">${l.map(u => `<div class="urun" data-act="git" data-v="urun" data-id="${u.id}">
      <div class="foto" ${u.foto ? `style="background-image:url(${u.foto})"` : ''}>${u.foto ? '' : KAT_IKON[u.kategori] || '📐'}</div>
      <div class="bilgi"><b>${esc(u.ad)}</b><small>${esc(u.kod || u.kategori)}${u.olcu ? ' · ' + esc(u.olcu) : ''}</small><div class="fiyat">${para(u.fiyat)} / ${esc(u.birim)}</div></div></div>`).join('')}</div>`
    : '<div class="bos">Katalogda ürün yok.<br>Söve, denizlik, silme gibi ürünlerinizi ekleyin.</div>';
  return { title: 'Ürün kataloğu', html: h, fab: ['+ Ürün', () => urunFormu()] };
};
VIEWS.urun = id => {
  const u = urun(id); if (!u) return null;
  const mal = urunMaliyet(u);
  const satis = db.siparisler.filter(s => BORC_DURUM.includes(s.durum)).reduce((t, s) => t + s.kalemler.filter(k => k.urunId === u.id).reduce((a, k) => a + num(k.miktar), 0), 0);
  let h = u.foto ? `<img class="buyukfoto" src="${u.foto}">` : '';
  h += `<div class="kart"><h3>${esc(u.ad)} <span class="etiket gri">${esc(u.kategori)}</span></h3>
    <div class="bilgi-satir"><span>Kod</span><span>${esc(u.kod || '—')}</span></div>
    <div class="bilgi-satir"><span>Ölçü / profil</span><span>${esc(u.olcu || '—')}</span></div>
    <div class="bilgi-satir"><span>Satış fiyatı</span><span><b>${para(u.fiyat)} / ${esc(u.birim)}</b></span></div>
    ${mal > 0 ? `<div class="bilgi-satir"><span>Maliyet</span><span>${para(mal)} / ${esc(u.birim)}</span></div><div class="bilgi-satir"><span>Birim kâr</span><span class="${num(u.fiyat) - mal >= 0 ? 'yesilY' : 'kirmiziY'}">${para(num(u.fiyat) - mal)} (%${num(u.fiyat) ? sayi((num(u.fiyat) - mal) / num(u.fiyat) * 100, 0) : 0})</span></div>` : ''}
    <div class="bilgi-satir"><span>Toplam satılan</span><span>${sayi(satis)} ${esc(u.birim)}</span></div>
    ${u.aciklama ? `<div style="margin-top:8px;white-space:pre-line">${esc(u.aciklama)}</div>` : ''}</div>`;
  h += `<div class="kart"><h3>Reçete <small>1 ${esc(u.birim)} için malzeme</small></h3>${(u.recete || []).length ? `<table class="tablo"><tr><th>Malzeme</th><th class="s">Miktar</th><th class="s">Maliyet</th></tr>${u.recete.map(r => { const m = malzeme(r.malzemeId); return m ? `<tr><td>${esc(m.ad)}</td><td class="s">${sayi(r.miktar, 4)} ${esc(m.birim)}</td><td class="s">${para(num(r.miktar) * num(m.birimMaliyet))}</td></tr>` : ''; }).join('')}${num(u.iscilik) ? `<tr><td>İşçilik</td><td></td><td class="s">${para(u.iscilik)}</td></tr>` : ''}</table>` : '<div class="solukY">Reçete girilmemiş. Reçete girerseniz sipariş üretime alınınca malzemeler stoktan otomatik düşülür ve kâr hesaplanır.</div>'}</div>`;
  h += `<div class="btnlar"><button class="btn ikinci" data-act="urunPaylas" data-id="${u.id}">📤 Paylaş</button><button class="btn kirmizi" data-act="urunSil" data-id="${u.id}">🗑️ Sil</button></div>`;
  return { title: u.ad, html: h, fab: ['✏️ Düzenle', () => urunFormu(u.id)] };
};
function urunFormu(id) {
  const eski = id ? urun(id) : null;
  const u = eski ? JSON.parse(JSON.stringify(eski)) : { ad: '', kod: '', kategori: 'Pencere Sövesi', birim: 'mt', fiyat: 0, olcu: '', aciklama: '', iscilik: 0, recete: [], foto: '' };
  const malOpts = [['', '— malzeme seçin —'], ...db.malzemeler.map(m => [m.id, `${m.ad} (${m.birim})`])];
  const govde = `
    <div id="fotoKutu" style="margin-bottom:12px"></div>
    <label class="alan">Ürün adı<input id="f_ad" value="${esc(u.ad)}" placeholder="ör. 15 cm Pencere Sövesi"></label>
    <div class="yan"><label class="alan">Kod<input id="f_kod" value="${esc(u.kod)}" placeholder="PS-15"></label><label class="alan">Kategori<select id="f_kat">${sec(KATEGORILER, u.kategori)}</select></label></div>
    <label class="alan">Ölçü / profil<input id="f_olcu" value="${esc(u.olcu)}" placeholder="ör. 15×4 cm, düz profil"></label>
    <div class="yan"><label class="alan">Satış fiyatı (₺)<input id="f_fiyat" inputmode="decimal" value="${giris(u.fiyat)}"></label><label class="alan">Birim<select id="f_birim">${sec(BIRIMLER, u.birim)}</select></label></div>
    <label class="alan">Açıklama<textarea id="f_ack">${esc(u.aciklama)}</textarea></label>
    <div style="font-weight:700;margin:6px 0;color:var(--koyu)">Reçete (1 birim için kullanılan malzeme)</div>
    ${db.malzemeler.length ? '' : '<div class="uyari">Önce Stok bölümünden malzeme (köpük, kum, çimento...) ekleyin.</div>'}
    <div id="recete"></div>
    <button class="btn ikinci tam" id="receteEkle" style="margin-bottom:12px">+ Malzeme ekle</button>
    <label class="alan">İşçilik maliyeti (₺ / birim)<input id="f_isc" inputmode="decimal" value="${giris(u.iscilik || '')}"></label>
    <div id="malBilgi" class="uyari" style="background:var(--acik)"></div>`;
  modal(eski ? 'Ürünü düzenle' : 'Yeni ürün', govde, [{ label: 'Vazgeç', cls: 'gri' }, {
    label: 'Kaydet', fn: () => {
      const ad = deger('f_ad'); if (!ad) { toast('Ürün adı yazın'); return false; }
      Object.assign(u, { ad, kod: deger('f_kod'), kategori: deger('f_kat'), olcu: deger('f_olcu'), fiyat: num(deger('f_fiyat')), birim: deger('f_birim'), aciklama: deger('f_ack'), iscilik: num(deger('f_isc')) });
      u.recete = u.recete.filter(r => r.malzemeId && num(r.miktar) > 0);
      if (eski) Object.assign(eski, u); else { u.id = uid(); db.urunler.push(u); }
      if (!kaydet()) return false;
      toast('✔ Ürün kaydedildi'); if (!eski) git('urun', u.id); else render();
    }
  }], {
    acilinca: p => {
      const fk = p.querySelector('#fotoKutu');
      const fotoCiz = () => {
        fk.innerHTML = (u.foto ? `<img src="${u.foto}" class="buyukfoto" style="max-height:180px">` : '') +
          `<div class="btnlar"><label class="btn ikinci" style="text-align:center">📷 ${u.foto ? 'Fotoğrafı değiştir' : 'Fotoğraf ekle'}<input type="file" accept="image/*" hidden id="fotoInp"></label>${u.foto ? '<button class="btn gri" id="fotoSil">Kaldır</button>' : ''}</div>`;
        fk.querySelector('#fotoInp').onchange = e => { const f = e.target.files[0]; if (f) { toast('Fotoğraf işleniyor...'); fotoKucult(f).then(d => { u.foto = d; fotoCiz(); }).catch(() => toast('Fotoğraf okunamadı')); } };
        const fs = fk.querySelector('#fotoSil'); if (fs) fs.onclick = () => { u.foto = ''; fotoCiz(); };
      };
      fotoCiz();
      const rk = p.querySelector('#recete');
      const bilgi = () => {
        const g = { ...u, iscilik: num(deger('f_isc')) }; const mal = urunMaliyet(g); const f = num(deger('f_fiyat'));
        p.querySelector('#malBilgi').innerHTML = `Birim maliyet: <b>${para(mal)}</b> · Birim kâr: <b class="${f - mal >= 0 ? 'yesilY' : 'kirmiziY'}">${para(f - mal)}</b>`;
      };
      const ciz = () => {
        rk.innerHTML = u.recete.map((r, i) => { const m = malzeme(r.malzemeId); return `<div class="kalem" data-i="${i}"><div class="ust"><select data-k="malzemeId">${sec(malOpts, r.malzemeId)}</select><button class="sil" data-sil="${i}">✕</button></div>
          <div class="yan"><div><label>Miktar${m ? ' (' + esc(m.birim) + ')' : ''}</label><input data-k="miktar" inputmode="decimal" value="${giris(r.miktar)}"></div><div><label>Maliyet</label><input disabled value="${m ? para(num(r.miktar) * num(m.birimMaliyet)) : ''}"></div></div></div>`; }).join('');
        bilgi();
      };
      rk.addEventListener('input', e => { const el = e.target; const i = +el.closest('.kalem').dataset.i; if (el.dataset.k === 'malzemeId') { u.recete[i].malzemeId = el.value; ciz(); } else { u.recete[i].miktar = num(el.value); const m = malzeme(u.recete[i].malzemeId); el.closest('.yan').querySelector('[disabled]').value = m ? para(num(el.value) * num(m.birimMaliyet)) : ''; bilgi(); } });
      rk.addEventListener('click', e => { const b = e.target.closest('[data-sil]'); if (b) { u.recete.splice(+b.dataset.sil, 1); ciz(); } });
      p.querySelector('#receteEkle').onclick = () => { u.recete.push({ malzemeId: '', miktar: 0 }); ciz(); };
      ['f_fiyat', 'f_isc'].forEach(i => p.querySelector('#' + i).addEventListener('input', bilgi));
      ciz();
    }
  });
}
function fotoKucult(file, max = 640) {
  return new Promise((ok, hata) => {
    const r = new FileReader();
    r.onerror = hata;
    r.onload = () => {
      const img = new Image();
      img.onerror = hata;
      img.onload = () => {
        const o = Math.min(1, max / Math.max(img.width, img.height));
        const c = document.createElement('canvas'); c.width = Math.round(img.width * o); c.height = Math.round(img.height * o);
        c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
        ok(c.toDataURL('image/jpeg', 0.72));
      };
      img.src = r.result;
    };
    r.readAsDataURL(file);
  });
}

/* ---------- STOK ---------- */
function malzemeSatir(m) {
  const kr = num(m.kritik) > 0 && num(m.miktar) <= num(m.kritik);
  const oran = num(m.kritik) > 0 ? Math.min(1, num(m.miktar) / (num(m.kritik) * 3)) : 1;
  return `<div class="satir"><div class="orta tik" data-act="git" data-v="malzeme" data-id="${m.id}"><b>${esc(m.ad)} ${kr ? '<span class="etiket kirmizi">azaldı</span>' : ''}</b>
      <small>${num(m.birimMaliyet) ? para(m.birimMaliyet) + ' / ' + esc(m.birim) + ' · ' : ''}${num(m.kritik) ? 'kritik: ' + sayi(m.kritik) : ''}</small>
      ${num(m.kritik) ? `<div class="cubuk"><i class="${kr ? 'tehlike' : oran < .5 ? 'uyari' : ''}" style="width:${Math.max(3, oran * 100)}%"></i></div>` : ''}</div>
    <div class="sag" style="min-width:86px"><b style="font-size:17px" class="${num(m.miktar) < 0 ? 'kirmiziY' : ''}">${sayi(m.miktar)}</b> <small style="display:inline">${esc(m.birim)}</small>
      <div style="display:flex;gap:4px;margin-top:4px;justify-content:flex-end"><button class="btn kucuk yesil" data-act="stokHareket" data-id="${m.id}" data-tip="giris">+</button><button class="btn kucuk kirmizi" data-act="stokHareket" data-id="${m.id}" data-tip="cikis">−</button></div></div></div>`;
}
VIEWS.stok = () => {
  const f = ui.filt;
  let l = db.malzemeler.slice();
  if (f.stokFiltre === 'Kritik') l = kritikler();
  const q = f.stokAra.toLocaleLowerCase('tr');
  if (q) l = l.filter(m => (m.ad + ' ' + (m.tedarikci || '')).toLocaleLowerCase('tr').includes(q));
  const deger_ = db.malzemeler.reduce((t, m) => t + Math.max(0, num(m.miktar)) * num(m.birimMaliyet), 0);
  let h = `<div class="izgara"><div class="kpi"><small>Malzeme çeşidi</small><b>${db.malzemeler.length}</b></div><div class="kpi mavi"><small>Stok değeri</small><b class="k">${paraK(deger_)}</b></div></div>`;
  h += `<div class="btnlar" style="margin-bottom:10px"><button class="btn ikinci" data-act="git" data-v="ihtiyac">🧮 İhtiyaç analizi</button><button class="btn ikinci" data-act="git" data-v="hareketler">📜 Hareketler</button></div>`;
  h += `<input id="stokAra" class="ara" type="search" placeholder="🔍 Malzeme ara" value="${esc(f.stokAra)}" data-filt="stokAra">`;
  h += `<div class="cipler">${['Tümü', 'Kritik'].map(d => `<button class="cip ${f.stokFiltre === d ? 'aktif' : ''}" data-act="filtre" data-k="stokFiltre" data-d="${d}">${d}<i>${d === 'Tümü' ? db.malzemeler.length : kritikler().length}</i></button>`).join('')}</div>`;
  h += l.length ? `<div class="liste">${l.map(malzemeSatir).join('')}</div>` : '<div class="bos">Malzeme yok.<br>EPS köpük, kum, çimento, file, akrilik gibi malzemelerinizi ekleyin.</div>';
  return { title: 'Stok / Malzeme', html: h, fab: ['+ Malzeme', () => malzemeFormu()] };
};
VIEWS.malzeme = id => {
  const m = malzeme(id); if (!m) return null;
  const hr = db.hareketler.filter(h => h.malzemeId === id).slice().reverse();
  const kullanan = db.urunler.filter(u => (u.recete || []).some(r => r.malzemeId === id));
  let h = `<div class="kart"><h3>${esc(m.ad)}</h3>
    <div style="font-size:30px;font-weight:700;margin-bottom:8px" class="${num(m.miktar) < 0 ? 'kirmiziY' : ''}">${sayi(m.miktar)} <small style="font-size:16px">${esc(m.birim)}</small></div>
    <div class="bilgi-satir"><span>Kritik seviye</span><span>${num(m.kritik) ? sayi(m.kritik) + ' ' + esc(m.birim) : '—'}</span></div>
    <div class="bilgi-satir"><span>Birim maliyet</span><span>${para(m.birimMaliyet)}</span></div>
    <div class="bilgi-satir"><span>Stok değeri</span><span>${para(Math.max(0, num(m.miktar)) * num(m.birimMaliyet))}</span></div>
    <div class="bilgi-satir"><span>Tedarikçi</span><span>${esc(m.tedarikci || '—')}</span></div>
    <div class="btnlar" style="margin-top:10px"><button class="btn yesil" data-act="stokHareket" data-id="${m.id}" data-tip="giris">+ Giriş</button><button class="btn kirmizi" data-act="stokHareket" data-id="${m.id}" data-tip="cikis">− Çıkış</button><button class="btn gri" data-act="stokSayim" data-id="${m.id}">🔢 Sayım</button></div></div>`;
  if (kullanan.length) h += `<div class="kart"><h3>Kullanan ürünler</h3>${kullanan.map(u => `<div class="satir tik" data-act="git" data-v="urun" data-id="${u.id}"><div class="orta"><b>${esc(u.ad)}</b><small>1 ${esc(u.birim)} için ${sayi(u.recete.find(r => r.malzemeId === id).miktar, 4)} ${esc(m.birim)}</small></div></div>`).join('')}</div>`;
  h += `<div class="kart"><h3>Hareket geçmişi <small>${hr.length}</small></h3>${hr.length ? hr.slice(0, 100).map(hareketSatir).join('') : '<div class="solukY">Hareket yok</div>'}</div>`;
  h += `<button class="btn kirmizi tam" data-act="malzemeSil" data-id="${m.id}">🗑️ Malzemeyi sil</button>`;
  return { title: m.ad, html: h, fab: ['✏️ Düzenle', () => malzemeFormu(m.id)] };
};
function hareketSatir(h) {
  const m = malzeme(h.malzemeId);
  const tip = h.tip === 'giris' ? ['+', 'yesilY', 'Giriş'] : h.tip === 'cikis' ? ['−', 'kirmiziY', 'Çıkış'] : [h.miktar >= 0 ? '+' : '', 'solukY', 'Sayım düzeltme'];
  return `<div class="satir"><div class="orta"><b>${ui.view === 'hareketler' && m ? esc(m.ad) + ' · ' : ''}${tip[2]}</b><small>${tarih(h.tarih)} · ${esc(h.aciklama || '')}</small></div>
    <div class="sag"><b class="${tip[1]}">${tip[0]}${sayi(Math.abs(h.miktar))}</b><small>kalan ${sayi(h.kalan)}</small></div></div>`;
}
VIEWS.hareketler = () => {
  const l = db.hareketler.slice().reverse().slice(0, 300);
  return { title: 'Stok hareketleri', html: l.length ? `<div class="liste">${l.map(hareketSatir).join('')}</div>` : '<div class="bos">Henüz stok hareketi yok.</div>' };
};
function malzemeFormu(id) {
  const eski = id ? malzeme(id) : null;
  const m = eski || { ad: '', birim: 'kg', miktar: 0, kritik: 0, birimMaliyet: 0, tedarikci: '' };
  modal(eski ? 'Malzemeyi düzenle' : 'Yeni malzeme', `
    <label class="alan">Malzeme adı<input id="f_ad" value="${esc(m.ad)}" placeholder="ör. EPS Köpük 20 dns"></label>
    <div class="yan"><label class="alan">Birim<select id="f_birim">${sec(BIRIMLER, m.birim)}</select></label>
    ${eski ? '' : `<label class="alan">Mevcut miktar<input id="f_miktar" inputmode="decimal" value="${giris(m.miktar)}"></label>`}</div>
    <div class="yan"><label class="alan">Kritik seviye<input id="f_kritik" inputmode="decimal" value="${giris(m.kritik)}" placeholder="bunun altına inince uyar"></label>
    <label class="alan">Birim maliyet (₺)<input id="f_maliyet" inputmode="decimal" value="${giris(m.birimMaliyet)}"></label></div>
    <label class="alan">Tedarikçi<input id="f_ted" value="${esc(m.tedarikci)}" placeholder="isteğe bağlı"></label>
    ${eski ? '<div class="solukY" style="font-size:13px">Miktarı değiştirmek için giriş / çıkış veya sayım kullanın.</div>' : ''}`,
    [{ label: 'Vazgeç', cls: 'gri' }, {
      label: 'Kaydet', fn: () => {
        const ad = deger('f_ad'); if (!ad) { toast('Malzeme adı yazın'); return false; }
        Object.assign(m, { ad, birim: deger('f_birim'), kritik: num(deger('f_kritik')), birimMaliyet: num(deger('f_maliyet')), tedarikci: deger('f_ted') });
        if (!eski) { m.id = uid(); m.miktar = 0; db.malzemeler.push(m); const ilk = num(deger('f_miktar')); if (ilk) hareketEkle(m.id, 'giris', ilk, 'Açılış stoğu'); }
        kaydet(); render(); toast('✔ Malzeme kaydedildi');
      }
    }]);
}
function stokHareketFormu(m, tip) {
  const g = tip === 'giris';
  modal(`${m.ad} — ${g ? 'Stok girişi' : 'Stok çıkışı'}`, `
    <div class="solukY" style="margin-bottom:10px">Mevcut: <b>${sayi(m.miktar)} ${esc(m.birim)}</b></div>
    <label class="alan">Miktar (${esc(m.birim)})<input id="f_mik" inputmode="decimal" autofocus></label>
    ${g ? `<label class="alan">Birim alış fiyatı (₺)<input id="f_bf" inputmode="decimal" value="${giris(m.birimMaliyet)}"></label>
    <label class="kutu"><input type="checkbox" id="f_kasa" checked> Kasaya gider olarak yaz (Malzeme alımı)</label>
    <label class="alan">Tedarikçi / açıklama<input id="f_ack" value="${esc(m.tedarikci || '')}"></label>` :
      `<label class="alan">Açıklama<input id="f_ack" placeholder="ör. fire, numune, iş #12"></label>`}`,
    [{ label: 'Vazgeç', cls: 'gri' }, {
      label: g ? 'Giriş yap' : 'Çıkış yap', cls: g ? 'yesil' : 'kirmizi', fn: () => {
        const mik = num(deger('f_mik')); if (mik <= 0) { toast('Miktar girin'); return false; }
        const ack = deger('f_ack');
        if (g) {
          const bf = num(deger('f_bf'));
          if (bf > 0) { // ağırlıklı ortalama maliyet
            const eskiM = Math.max(0, num(m.miktar));
            m.birimMaliyet = r2((eskiM * num(m.birimMaliyet) + mik * bf) / (eskiM + mik));
          }
          hareketEkle(m.id, 'giris', mik, ack || 'Alım');
          if (isaretli('f_kasa') && bf > 0) db.kasa.push({ id: uid(), tip: 'gider', tarih: bugun(), tutar: r2(mik * bf), kategori: 'Malzeme alımı', odemeTuru: 'Nakit', aciklama: `${m.ad} ${sayi(mik)} ${m.birim}${ack ? ' — ' + ack : ''}` });
        } else {
          if (mik > num(m.miktar)) toast('⚠ Stok eksiye düştü, sayım yapmanız önerilir');
          hareketEkle(m.id, 'cikis', mik, ack || 'Kullanım');
        }
        kaydet(); render(); toast(`✔ ${m.ad}: ${sayi(m.miktar)} ${m.birim}`);
      }
    }], { acilinca: p => setTimeout(() => p.querySelector('#f_mik').focus(), 200) });
}
VIEWS.ihtiyac = () => {
  const sipler = db.siparisler.filter(s => ['Onaylandı', 'Üretimde'].includes(s.durum) && !s.stokDusuldu);
  const top = {};
  sipler.forEach(s => { const i = sipIhtiyac(s); Object.keys(i).forEach(k => top[k] = (top[k] || 0) + i[k]); });
  const ids = Object.keys(top);
  let h = `<div class="uyari" style="background:var(--acik);border-color:#FED7AA">Onaylanmış ve üretimdeki <b>${sipler.length}</b> siparişin (stoktan henüz düşülmemiş) reçeteye göre toplam malzeme ihtiyacı.</div>`;
  if (!ids.length) return { title: 'İhtiyaç analizi', html: h + '<div class="bos">İhtiyaç yok. (Ürünlere reçete girilmediyse hesaplanamaz.)</div>' };
  const eksikler = [];
  h += `<div class="kart"><table class="tablo"><tr><th>Malzeme</th><th class="s">Gerekli</th><th class="s">Stok</th><th class="s">Eksik</th></tr>${ids.map(id => {
    const m = malzeme(id); if (!m) return '';
    const eks = top[id] - num(m.miktar);
    if (eks > 0) eksikler.push({ m, eks });
    return `<tr><td>${esc(m.ad)}</td><td class="s">${sayi(top[id])}</td><td class="s">${sayi(m.miktar)}</td><td class="s ${eks > 0 ? 'kirmiziY' : 'yesilY'}"><b>${eks > 0 ? sayi(eks) + ' ' + esc(m.birim) : '✔'}</b></td></tr>`;
  }).join('')}</table></div>`;
  if (eksikler.length) {
    const tutar = eksikler.reduce((t, e) => t + e.eks * num(e.m.birimMaliyet), 0);
    h += `<div class="kart"><h3>Alınacaklar listesi <small>≈ ${paraK(tutar)}</small></h3>${eksikler.map(e => `<div class="bilgi-satir"><span>${esc(e.m.ad)}${e.m.tedarikci ? ' <small>(' + esc(e.m.tedarikci) + ')</small>' : ''}</span><b>${sayi(e.eks)} ${esc(e.m.birim)}</b></div>`).join('')}
    <button class="btn tam" style="margin-top:10px" data-act="alinacakPaylas">📤 Listeyi paylaş (WhatsApp)</button></div>`;
  } else h += '<div class="uyari" style="background:#DCFCE7;border-color:#86EFAC;color:#14532D">✔ Stok tüm açık siparişlere yetiyor.</div>';
  return { title: 'İhtiyaç analizi', html: h };
};

/* ---------- KASA / BÜTÇE ---------- */
VIEWS.kasa = () => {
  const ay = ui.ay; const k = ayKasa(ay); const sk = ui.filt.kasaSekme;
  let h = `<div class="aysec"><button data-act="ayKaydir" data-n="-1">‹</button><b>${ayAdi(ay)}</b><button data-act="ayKaydir" data-n="1">›</button></div>`;
  h += `<div class="izgara izgara3"><div class="kpi yesil"><small>Gelir</small><b class="k">${paraK(k.gelir)}</b></div><div class="kpi kirmizi"><small>Gider</small><b class="k">${paraK(k.gider)}</b></div><div class="kpi ${k.net >= 0 ? 'yesil' : 'kirmizi'}"><small>Net</small><b class="k">${paraK(k.net)}</b></div></div>`;
  h += `<div class="sekmeler">${[['hareket', 'Hareketler'], ['butce', 'Bütçe'], ['kategori', 'Dağılım']].map(([v, l]) => `<button class="${sk === v ? 'aktif' : ''}" data-act="filtre" data-k="kasaSekme" data-d="${v}">${l}</button>`).join('')}</div>`;
  if (sk === 'hareket') {
    const l = k.l.slice().sort((a, b) => b.tarih.localeCompare(a.tarih));
    h += l.length ? `<div class="liste">${l.map(kasaSatir).join('')}</div>` : '<div class="bos">Bu ay kayıt yok.</div>';
  } else if (sk === 'butce') {
    h += `<div class="kart"><h3>Aylık gider bütçesi <button class="btn kucuk ikinci" data-act="butceDuzenle">✏️ Limitler</button></h3>`;
    const kat = GIDER_KAT.filter(c => num(db.butce[c]) > 0 || k.l.some(x => x.tip === 'gider' && x.kategori === c));
    if (!kat.length) h += '<div class="solukY">Bütçe limiti girilmemiş. "Limitler" ile her gider kalemine aylık sınır koyun; aşılınca panelde uyarı çıkar.</div>';
    let tl = 0, th = 0;
    kat.forEach(c => {
      const har = k.l.filter(x => x.tip === 'gider' && x.kategori === c).reduce((t, x) => t + num(x.tutar), 0); const lim = num(db.butce[c]);
      tl += lim; th += har;
      const o = lim ? har / lim : 0;
      h += `<div style="margin:10px 0"><div style="display:flex;justify-content:space-between"><span>${esc(c)}</span><span class="${lim && har > lim ? 'kirmiziY' : ''}"><b>${paraK(har)}</b>${lim ? ' / ' + paraK(lim) : ''}</span></div>${lim ? `<div class="cubuk"><i class="${o > 1 ? 'tehlike' : o > .8 ? 'uyari' : ''}" style="width:${Math.min(100, o * 100)}%"></i></div>` : ''}</div>`;
    });
    if (tl) h += `<div class="bilgi-satir" style="border-top:1px solid var(--cizgi);margin-top:6px;padding-top:10px"><b>Toplam</b><b class="${th > tl ? 'kirmiziY' : 'yesilY'}">${paraK(th)} / ${paraK(tl)} (kalan ${paraK(tl - th)})</b></div>`;
    h += '</div>';
  } else {
    ['gider', 'gelir'].forEach(tip => {
      const kats = {}; k.l.filter(x => x.tip === tip).forEach(x => kats[x.kategori] = (kats[x.kategori] || 0) + num(x.tutar));
      const tt = Object.values(kats).reduce((a, b) => a + b, 0);
      h += `<div class="kart"><h3>${tip === 'gider' ? 'Giderler' : 'Gelirler'} <small>${paraK(tt)}</small></h3>${Object.entries(kats).sort((a, b) => b[1] - a[1]).map(([c, v]) => `<div style="margin:8px 0"><div style="display:flex;justify-content:space-between"><span>${esc(c)}</span><span>${paraK(v)} <small class="solukY">%${sayi(v / tt * 100, 0)}</small></span></div><div class="cubuk"><i class="${tip === 'gider' ? 'tehlike' : ''}" style="width:${v / tt * 100}%"></i></div></div>`).join('') || '<div class="solukY">Kayıt yok</div>'}</div>`;
    });
  }
  return { title: 'Kasa & Bütçe', html: h, fab: ['+ Kayıt', () => kasaFormu()] };
};
function kasaSatir(k) {
  const g = k.tip === 'gelir'; const m = musteri(k.musteriId); const s = siparis(k.siparisId);
  return `<div class="satir tik" data-act="kasaDuzenle" data-id="${k.id}"><div class="orta"><b>${esc(k.aciklama || k.kategori)}</b><small>${tarih(k.tarih)} · ${esc(k.kategori)}${k.odemeTuru ? ' · ' + esc(k.odemeTuru) : ''}${m ? ' · ' + esc(m.ad) : ''}${s ? ' · #' + s.no : ''}</small></div>
    <div class="sag"><b class="${g ? 'yesilY' : 'kirmiziY'}">${g ? '+' : '−'}${paraK(k.tutar)}</b></div></div>`;
}
function kasaFormu(id, tip0) {
  const eski = id ? byId(db.kasa, id) : null;
  const k = eski ? { ...eski } : { tip: tip0 || 'gider', tarih: bugun(), tutar: '', kategori: '', odemeTuru: 'Nakit', aciklama: '', musteriId: '' };
  const musOpts = [['', '— yok —'], ...db.musteriler.map(m => [m.id, m.ad])];
  const p = modal(eski ? 'Kaydı düzenle' : 'Yeni kasa kaydı', `
    <div class="tipsec"><button data-t="gelir" class="g">＋ Gelir</button><button data-t="gider" class="c">− Gider</button></div>
    <label class="alan">Tutar (₺)<input id="f_tutar" inputmode="decimal" value="${giris(k.tutar)}"></label>
    <label class="alan">Kategori<select id="f_kat"></select></label>
    <div class="yan"><label class="alan">Tarih<input id="f_tarih" type="date" value="${k.tarih}"></label><label class="alan">Ödeme türü<select id="f_tur">${sec(ODEME_TURLERI, k.odemeTuru)}</select></label></div>
    <label class="alan">Açıklama<input id="f_ack" value="${esc(k.aciklama)}"></label>
    <label class="alan" id="musAlan">Müşteri (tahsilat ise)<select id="f_mus">${sec(musOpts, k.musteriId)}</select></label>
    ${k.siparisId && siparis(k.siparisId) ? `<div class="solukY">Bağlı sipariş: #${siparis(k.siparisId).no}</div>` : ''}`,
    [...(eski ? [{ label: 'Sil', cls: 'kirmizi', fn: () => { onay('Bu kayıt silinsin mi?', () => { db.kasa = db.kasa.filter(x => x.id !== eski.id); kaydet(); render(); modalKapat(p); toast('Silindi'); }); return false; } }] : []),
    { label: 'Vazgeç', cls: 'gri' }, {
      label: 'Kaydet', fn: () => {
        const t = num(deger('f_tutar')); if (t <= 0) { toast('Tutar girin'); return false; }
        Object.assign(k, { tutar: t, kategori: deger('f_kat'), tarih: deger('f_tarih') || bugun(), odemeTuru: deger('f_tur'), aciklama: deger('f_ack'), musteriId: k.tip === 'gelir' ? deger('f_mus') || null : null });
        if (eski) Object.assign(eski, k); else { k.id = uid(); db.kasa.push(k); }
        kaydet(); render(); toast('✔ Kaydedildi');
      }
    }], {
    acilinca: p => {
      const ayarla = () => {
        p.querySelectorAll('.tipsec button').forEach(b => b.classList.toggle('aktif', b.dataset.t === k.tip));
        const l = k.tip === 'gelir' ? GELIR_KAT : GIDER_KAT;
        p.querySelector('#f_kat').innerHTML = sec(l, l.includes(k.kategori) ? k.kategori : l[0]);
        p.querySelector('#musAlan').hidden = k.tip !== 'gelir';
      };
      p.querySelectorAll('.tipsec button').forEach(b => b.onclick = () => { k.tip = b.dataset.t; ayarla(); });
      ayarla();
    }
  });
}
function butceFormu() {
  modal('Aylık bütçe limitleri', `<div class="solukY" style="margin-bottom:10px">Her gider kalemi için aylık üst sınır (₺). Boş = sınır yok.</div>` +
    GIDER_KAT.map((c, i) => `<label class="alan">${esc(c)}<input id="b_${i}" inputmode="decimal" value="${giris(db.butce[c] || '')}"></label>`).join(''),
    [{ label: 'Vazgeç', cls: 'gri' }, { label: 'Kaydet', fn: () => { GIDER_KAT.forEach((c, i) => { const v = num(deger('b_' + i)); if (v > 0) db.butce[c] = v; else delete db.butce[c]; }); kaydet(); render(); toast('✔ Bütçe kaydedildi'); } }]);
}

/* ---------- MÜŞTERİLER ---------- */
VIEWS.musteriler = () => {
  const q = ui.filt.musAra.toLocaleLowerCase('tr');
  let l = db.musteriler.map(m => ({ m, b: musteriBakiye(m.id) }));
  if (q) l = l.filter(x => (x.m.ad + ' ' + x.m.tel + ' ' + (x.m.adres || '')).toLocaleLowerCase('tr').includes(q));
  l.sort((a, b) => b.b.bakiye - a.b.bakiye || a.m.ad.localeCompare(b.m.ad, 'tr'));
  let h = `<div class="kpi kirmizi" style="margin-bottom:10px"><small>Toplam alacak</small><b>${para(toplamAlacak())}</b></div>`;
  h += `<input id="musAra" class="ara" type="search" placeholder="🔍 Müşteri ara" value="${esc(ui.filt.musAra)}" data-filt="musAra">`;
  h += l.length ? `<div class="liste">${l.map(({ m, b }) => `<div class="satir tik" data-act="git" data-v="musteri" data-id="${m.id}"><div class="orta"><b>${esc(m.ad)}</b><small>${esc(m.tel || '')} ${m.adres ? '· ' + esc(m.adres) : ''}</small></div><div class="sag">${b.bakiye > 0.009 ? `<b class="kirmiziY">${paraK(b.bakiye)}</b><small>borçlu</small>` : b.bakiye < -0.009 ? `<b class="yesilY">${paraK(-b.bakiye)}</b><small>alacaklı</small>` : '<small>borç yok</small>'}</div></div>`).join('')}</div>` : '<div class="bos">Müşteri yok.</div>';
  return { title: 'Müşteriler', html: h, fab: ['+ Müşteri', () => musteriFormu()] };
};
VIEWS.musteri = id => {
  const m = musteri(id); if (!m) return null;
  const b = musteriBakiye(id);
  const sipler = db.siparisler.filter(s => s.musteriId === id).sort((a, b) => b.no - a.no);
  const odemeler = db.kasa.filter(k => k.musteriId === id && k.tip === 'gelir').sort((a, b) => b.tarih.localeCompare(a.tarih));
  let h = `<div class="kart"><h3>${esc(m.ad)}</h3>
    ${m.tel ? `<div>📞 ${esc(m.tel)}</div>` : ''}${m.adres ? `<div style="margin-top:4px">📍 ${esc(m.adres)}</div>` : ''}${m.not ? `<div class="solukY" style="margin-top:6px;white-space:pre-line">${esc(m.not)}</div>` : ''}
    <div class="btnlar" style="margin-top:10px">${m.tel ? `<button class="btn kucuk ikinci" data-act="ara" data-tel="${esc(m.tel)}">📞 Ara</button><button class="btn kucuk ikinci" data-act="wp" data-tel="${esc(m.tel)}">💬 WhatsApp</button>` : ''}${m.adres ? `<button class="btn kucuk ikinci" data-act="harita" data-a="${esc(m.adres)}">🗺️ Harita</button>` : ''}</div></div>`;
  h += `<div class="izgara izgara3"><div class="kpi"><small>Toplam iş</small><b class="k">${paraK(b.borc)}</b></div><div class="kpi yesil"><small>Ödenen</small><b class="k">${paraK(b.odeme)}</b></div><div class="kpi ${b.bakiye > 0.009 ? 'kirmizi' : 'yesil'}"><small>Bakiye</small><b class="k">${paraK(b.bakiye)}</b></div></div>`;
  h += `<div class="btnlar" style="margin-bottom:10px"><button class="btn yesil" data-act="musOdeme" data-id="${m.id}">💵 Tahsilat al</button><button class="btn ikinci" data-act="musSiparis" data-id="${m.id}">📝 Yeni sipariş</button></div>`;
  if (b.bakiye > 0.009 && m.tel) h += `<button class="btn ikinci tam" style="margin-bottom:10px" data-act="borcHatirlat" data-id="${m.id}">💬 Borç hatırlatması gönder</button>`;
  h += `<div class="kart"><h3>Siparişler <small>${sipler.length}</small></h3>${sipler.map(sipSatir).join('') || '<div class="solukY">Sipariş yok</div>'}</div>`;
  h += `<div class="kart"><h3>Ödemeler <small>${odemeler.length}</small></h3>${odemeler.map(kasaSatir).join('') || '<div class="solukY">Ödeme yok</div>'}</div>`;
  h += `<button class="btn kirmizi tam" data-act="musteriSil" data-id="${m.id}">🗑️ Müşteriyi sil</button>`;
  return { title: m.ad, html: h, fab: ['✏️ Düzenle', () => musteriFormu(m.id)] };
};
function musteriFormu(id) {
  const eski = id ? musteri(id) : null;
  const m = eski || { ad: '', tel: '', adres: '', not: '' };
  modal(eski ? 'Müşteriyi düzenle' : 'Yeni müşteri', `
    <label class="alan">Ad Soyad / Firma<input id="f_ad" value="${esc(m.ad)}"></label>
    <label class="alan">Telefon<input id="f_tel" type="tel" value="${esc(m.tel)}" placeholder="05xx xxx xx xx"></label>
    <label class="alan">Adres<textarea id="f_adres">${esc(m.adres)}</textarea></label>
    <label class="alan">Not<textarea id="f_not" placeholder="Usta, mimar, müteahhit bilgisi...">${esc(m.not)}</textarea></label>`,
    [{ label: 'Vazgeç', cls: 'gri' }, {
      label: 'Kaydet', fn: () => {
        const ad = deger('f_ad'); if (!ad) { toast('Ad yazın'); return false; }
        Object.assign(m, { ad, tel: deger('f_tel'), adres: deger('f_adres'), not: deger('f_not') });
        if (!eski) { m.id = uid(); db.musteriler.push(m); }
        kaydet(); render(); toast('✔ Müşteri kaydedildi');
      }
    }]);
}

/* ---------- TESLİMAT TAKVİMİ ---------- */
VIEWS.takvim = () => {
  const l = db.siparisler.filter(s => ACIK_DURUM.includes(s.durum));
  const gruplar = [['⚠ Gecikenler', s => s.teslimTarihi && gunFark(s.teslimTarihi) < 0], ['Bugün', s => s.teslimTarihi && gunFark(s.teslimTarihi) === 0], ['Yarın', s => s.teslimTarihi && gunFark(s.teslimTarihi) === 1],
  ['Bu hafta (7 gün)', s => s.teslimTarihi && gunFark(s.teslimTarihi) > 1 && gunFark(s.teslimTarihi) <= 7], ['Daha sonra', s => s.teslimTarihi && gunFark(s.teslimTarihi) > 7], ['Tarihi girilmemiş', s => !s.teslimTarihi]];
  let h = '';
  gruplar.forEach(([ad, f]) => {
    const g = l.filter(f).sort((a, b) => (a.teslimTarihi || '').localeCompare(b.teslimTarihi || ''));
    if (g.length) h += `<div class="kart"><h3>${ad} <small>${g.length}</small></h3>${g.map(sipSatir).join('')}</div>`;
  });
  const son = db.siparisler.filter(s => s.durum === 'Teslim edildi').sort((a, b) => (b.teslimEdildi || '').localeCompare(a.teslimEdildi || '')).slice(0, 10);
  if (son.length) h += `<div class="kart"><h3>Son teslim edilenler</h3>${son.map(sipSatir).join('')}</div>`;
  return { title: 'Teslimat takvimi', html: h || '<div class="bos">Teslim bekleyen sipariş yok.</div>' };
};

/* ---------- RAPORLAR ---------- */
VIEWS.raporlar = () => {
  const r = ui.filt.rapor; const b = bugun();
  const aralik = { buay: [b.slice(0, 7) + '-01', b], gecenay: [ayKaydir(b.slice(0, 7), -1) + '-01', ayKaydir(b.slice(0, 7), -1) + '-31'], buyil: [b.slice(0, 4) + '-01-01', b], tumu: ['0000', '9999'] }[r];
  const ici = t => t && t >= aralik[0] && t <= aralik[1];
  const sipler = db.siparisler.filter(s => ici(s.tarih) && BORC_DURUM.includes(s.durum));
  const ciro = sipler.reduce((t, s) => t + sipHesap(s).top, 0);
  const matrah = sipler.reduce((t, s) => t + sipHesap(s).matrah, 0);
  const maliyet = sipler.reduce((t, s) => t + sipMaliyet(s), 0);
  const kasa = db.kasa.filter(k => ici(k.tarih));
  const gelir = kasa.filter(k => k.tip === 'gelir').reduce((t, k) => t + num(k.tutar), 0);
  const gider = kasa.filter(k => k.tip === 'gider').reduce((t, k) => t + num(k.tutar), 0);
  const teklifler = db.siparisler.filter(s => ici(s.tarih));
  const donusum = teklifler.length ? teklifler.filter(s => BORC_DURUM.includes(s.durum)).length / teklifler.length * 100 : 0;
  let h = `<div class="cipler">${[['buay', 'Bu ay'], ['gecenay', 'Geçen ay'], ['buyil', 'Bu yıl'], ['tumu', 'Tümü']].map(([v, l]) => `<button class="cip ${r === v ? 'aktif' : ''}" data-act="filtre" data-k="rapor" data-d="${v}">${l}</button>`).join('')}</div>`;
  h += `<div class="izgara">
    <div class="kpi"><small>Sipariş sayısı</small><b>${sipler.length}</b></div>
    <div class="kpi mavi"><small>Ciro (sipariş toplamı)</small><b class="k">${paraK(ciro)}</b></div>
    <div class="kpi yesil"><small>Tahsilat (kasaya giren)</small><b class="k">${paraK(gelir)}</b></div>
    <div class="kpi kirmizi"><small>Gider</small><b class="k">${paraK(gider)}</b></div>
    <div class="kpi ${gelir - gider >= 0 ? 'yesil' : 'kirmizi'}"><small>Nakit net</small><b class="k">${paraK(gelir - gider)}</b></div>
    <div class="kpi mor"><small>Siparişe dönüşme</small><b class="k">%${sayi(donusum, 0)}</b></div></div>`;
  if (maliyet > 0) h += `<div class="kart"><h3>Tahmini brüt kâr (reçeteye göre)</h3><div class="bilgi-satir"><span>Satış (KDV hariç)</span><span>${para(matrah)}</span></div><div class="bilgi-satir"><span>Malzeme + işçilik</span><span>${para(maliyet)}</span></div><div class="bilgi-satir"><b>Brüt kâr</b><b class="${matrah - maliyet >= 0 ? 'yesilY' : 'kirmiziY'}">${para(matrah - maliyet)} (%${matrah ? sayi((matrah - maliyet) / matrah * 100, 0) : 0})</b></div></div>`;
  // son 6 ay grafik
  const aylar = []; for (let i = 5; i >= 0; i--) aylar.push(ayKaydir(b.slice(0, 7), -i));
  const veri = aylar.map(a => ayKasa(a)); const mx = Math.max(1, ...veri.map(v => Math.max(v.gelir, v.gider)));
  h += `<div class="kart"><h3>Son 6 ay <small><span class="yesilY">■</span> gelir <span class="kirmiziY">■</span> gider</small></h3><div class="grafik">${veri.map((v, i) => `<div class="sutun"><div class="ciftsutun"><div class="s g" style="height:${v.gelir / mx * 100}%"></div><div class="s c" style="height:${v.gider / mx * 100}%"></div></div><small>${AYLAR[+aylar[i].slice(5) - 1].slice(0, 3)}</small></div>`).join('')}</div></div>`;
  // ürün bazında
  const ur = {}; sipler.forEach(s => s.kalemler.forEach(k => { const a = k.ad + '|' + k.birim; ur[a] = ur[a] || { ad: k.ad, birim: k.birim, mik: 0, tut: 0 }; ur[a].mik += num(k.miktar); ur[a].tut += num(k.miktar) * num(k.fiyat); }));
  const url = Object.values(ur).sort((a, b) => b.tut - a.tut).slice(0, 10);
  if (url.length) { const mt = url[0].tut || 1; h += `<div class="kart"><h3>En çok satan ürünler</h3>${url.map(u => `<div style="margin:8px 0"><div style="display:flex;justify-content:space-between;gap:8px"><span>${esc(u.ad)} <small class="solukY">${sayi(u.mik)} ${esc(u.birim)}</small></span><b>${paraK(u.tut)}</b></div><div class="cubuk"><i style="width:${u.tut / mt * 100}%"></i></div></div>`).join('')}</div>`; }
  const mu = {}; sipler.forEach(s => { mu[s.musteriId] = (mu[s.musteriId] || 0) + sipHesap(s).top; });
  const mul = Object.entries(mu).sort((a, b) => b[1] - a[1]).slice(0, 5);
  if (mul.length) h += `<div class="kart"><h3>En iyi müşteriler</h3>${mul.map(([id, v]) => `<div class="bilgi-satir"><span>${esc((musteri(id) || {}).ad || '?')}</span><b>${paraK(v)}</b></div>`).join('')}</div>`;
  h += `<div class="kart"><h3>Excel'e aktar (CSV)</h3><div class="btnlar"><button class="btn kucuk ikinci" data-act="csv" data-t="siparis">Siparişler</button><button class="btn kucuk ikinci" data-act="csv" data-t="kasa">Kasa</button><button class="btn kucuk ikinci" data-act="csv" data-t="stok">Stok</button><button class="btn kucuk ikinci" data-act="csv" data-t="musteri">Müşteriler</button></div></div>`;
  return { title: 'Raporlar', html: h };
};
function csvYap(t) {
  const q = v => '"' + String(v ?? '').replace(/"/g, '""') + '"';
  const sat = r => r.map(v => typeof v === 'number' ? String(r2(v)).replace('.', ',') : q(v)).join(';');
  let rows;
  if (t === 'siparis') rows = [['No', 'Tarih', 'Müşteri', 'Durum', 'Teslim', 'Ürünler', 'Toplam', 'Ödenen', 'Kalan'], ...db.siparisler.map(s => { const h = sipHesap(s); return [s.no, tarih(s.tarih), (musteri(s.musteriId) || {}).ad, s.durum, tarih(s.teslimTarihi), sipOzet(s), h.top, h.odenen, h.kalan]; })];
  else if (t === 'kasa') rows = [['Tarih', 'Tür', 'Kategori', 'Tutar', 'Ödeme türü', 'Açıklama', 'Müşteri'], ...db.kasa.slice().sort((a, b) => a.tarih.localeCompare(b.tarih)).map(k => [tarih(k.tarih), k.tip, k.kategori, k.tutar, k.odemeTuru, k.aciklama, (musteri(k.musteriId) || {}).ad])];
  else if (t === 'stok') rows = [['Malzeme', 'Miktar', 'Birim', 'Kritik', 'Birim maliyet', 'Değer', 'Tedarikçi'], ...db.malzemeler.map(m => [m.ad, num(m.miktar), m.birim, num(m.kritik), num(m.birimMaliyet), num(m.miktar) * num(m.birimMaliyet), m.tedarikci])];
  else rows = [['Müşteri', 'Telefon', 'Adres', 'Toplam iş', 'Ödenen', 'Bakiye'], ...db.musteriler.map(m => { const b = musteriBakiye(m.id); return [m.ad, m.tel, m.adres, b.borc, b.odeme, b.bakiye]; })];
  return '\ufeff' + rows.map(sat).join('\r\n');
}

/* ---------- AYARLAR ---------- */
VIEWS.ayarlar = () => {
  const a = db.ayar;
  const boyut = (localStorage.getItem(KEY) || '').length * 2 / 1024 / 1024;
  let h = `<div class="kart"><h3>Firma bilgileri <small>teklif ve fişlerde görünür</small></h3>
    <label class="alan">Firma adı<input id="a_firma" value="${esc(a.firma)}"></label>
    <label class="alan">Telefon<input id="a_tel" type="tel" value="${esc(a.tel)}"></label>
    <label class="alan">Adres<input id="a_adres" value="${esc(a.adres)}"></label>
    <div class="yan"><label class="alan">Vergi dairesi / no<input id="a_vergi" value="${esc(a.vergi)}"></label><label class="alan">KDV % (varsayılan)<input id="a_kdv" inputmode="decimal" value="${giris(a.kdv)}"></label></div>
    <label class="alan">IBAN<input id="a_iban" value="${esc(a.iban)}"></label>
    <label class="alan">Teklif alt notu<textarea id="a_not">${esc(a.teklifNotu)}</textarea></label>
    <button class="btn tam" data-act="ayarKaydet">Kaydet</button></div>`;
  h += `<div class="kart"><h3>Yedekleme</h3>
    <div class="solukY" style="margin-bottom:10px">Son yedek: <b>${a.sonYedek ? tarih(a.sonYedek) : 'hiç alınmadı'}</b>. Yedeği Google Drive'a, WhatsApp'a kendinize ya da telefona kaydedin. Telefon değişirse yedekten geri yüklersiniz.</div>
    <div class="btnlar"><button class="btn yesil" data-act="yedekAl">💾 Yedek al</button><button class="btn ikinci" data-act="yedekYukle">📂 Yedekten yükle</button></div></div>`;
  h += `<div class="kart"><h3>Veri</h3>
    <div class="bilgi-satir"><span>Sipariş / Ürün / Malzeme</span><span>${db.siparisler.length} / ${db.urunler.length} / ${db.malzemeler.length}</span></div>
    <div class="bilgi-satir"><span>Müşteri / Kasa kaydı</span><span>${db.musteriler.length} / ${db.kasa.length}</span></div>
    <div class="bilgi-satir"><span>Kullanılan alan</span><span>${sayi(boyut)} MB</span></div>
    <div class="btnlar" style="margin-top:10px"><button class="btn gri" data-act="ornekYukle">Örnek veri yükle</button><button class="btn kirmizi" data-act="hepsiniSil">Tümünü sil</button></div></div>`;
  h += `<div class="solukY" style="text-align:center;font-size:12px;margin:14px 0">Emre Söve · Veriler yalnızca bu telefonda saklanır.</div>`;
  return { title: 'Ayarlar', html: h };
};
async function yedekAl() {
  ilerleme('Yedek hazırlanıyor...', 0.2); await bekle(80);
  const veri = JSON.stringify({ uygulama: 'EmreSove', tarih: new Date().toISOString(), db });
  ilerleme('Yedek hazırlanıyor...', 0.7); await bekle(80);
  kayitSonrasi = () => { db.ayar.sonYedek = bugun(); kaydet(); render(); };
  ilerleme('Kaydedilecek yeri seçin...', 1);
  setTimeout(() => ilerleme(), 1500);
  dosyaKaydet(`EmreSove-yedek-${bugun()}.json`, 'application/json', veri);
}
function yedekYukle() {
  dosyaAc(async metin => {
    ilerleme('Yedek okunuyor...', 0.1); await bekle(60);
    let o;
    try { o = JSON.parse(metin); } catch (e) { ilerleme(); return uyariKutusu('Bu dosya geçerli bir yedek değil (okunamadı).'); }
    const y = o && o.db ? o.db : o;
    if (!y || !Array.isArray(y.siparisler) || !Array.isArray(y.malzemeler)) { ilerleme(); return uyariKutusu('Bu dosya Emre Söve yedeği değil.'); }
    ilerleme();
    onay(`Yedek tarihi: ${o.tarih ? new Date(o.tarih).toLocaleString('tr-TR') : '?'}\n${y.siparisler.length} sipariş, ${(y.urunler || []).length} ürün, ${y.malzemeler.length} malzeme, ${(y.musteriler || []).length} müşteri, ${(y.kasa || []).length} kasa kaydı.\n\nŞu anki tüm veriler bu yedekle DEĞİŞTİRİLECEK. Devam edilsin mi?`, async () => {
      const bolumler = ['ayar', 'urunler', 'malzemeler', 'hareketler', 'musteriler', 'siparisler', 'kasa', 'butce', 'sayac'];
      const yeni = bosDb();
      for (let i = 0; i < bolumler.length; i++) {
        ilerleme(`Yükleniyor: ${bolumler[i]} (${i + 1}/${bolumler.length})`, (i + 1) / bolumler.length);
        if (y[bolumler[i]] != null) yeni[bolumler[i]] = y[bolumler[i]];
        await bekle(60);
      }
      yeni.ayar = Object.assign(bosDb().ayar, yeni.ayar, { kurulum: true });
      db = yeni; kaydet(); ilerleme(); ui.stack = []; ui.view = 'panel'; render(); toast('✔ Yedek geri yüklendi');
    }, 'Geri yükle', '');
  });
}

/* ---------- ÖRNEK VERİ ---------- */
function ornekVeri() {
  const d = bosDb(); d.ayar = Object.assign(d.ayar, db.ayar, { kurulum: true });
  const M = (ad, birim, miktar, kritik, bm, ted) => { const m = { id: uid(), ad, birim, miktar, kritik, birimMaliyet: bm, tedarikci: ted }; d.malzemeler.push(m); d.hareketler.push({ id: uid(), malzemeId: m.id, tarih: gunEkle(bugun(), -20), tip: 'giris', miktar, aciklama: 'Açılış stoğu', kalan: miktar }); return m.id; };
  const kopuk = M('EPS Köpük (20 dns)', 'm³', 14, 5, 2400, 'Yalıtım Deposu');
  const kum = M('Kuvars Kum (0-0,5 mm)', 'kg', 1800, 500, 3.2, 'Kum Ocağı');
  const cim = M('Beyaz Çimento', 'kg', 650, 250, 7.5, 'Yapı Market');
  const akr = M('Akrilik Polimer', 'lt', 40, 15, 95, 'Kimya A.Ş.');
  const file = M('Sıva Filesi (160 gr)', 'm²', 120, 50, 18, 'Yapı Market');
  const yap = M('Söve Yapıştırıcısı', 'torba', 6, 10, 210, 'Yapı Market');
  M('Dış Cephe Boyası', 'lt', 25, 10, 140, 'Boya Bayi');
  M('Streç Film', 'rulo', 3, 2, 260, '');
  const U = (ad, kod, kategori, birim, fiyat, olcu, recete, iscilik) => { const u = { id: uid(), ad, kod, kategori, birim, fiyat, olcu, aciklama: '', iscilik, foto: '', recete: recete.map(([malzemeId, miktar]) => ({ malzemeId, miktar })) }; d.urunler.push(u); return u; };
  const ps15 = U('Pencere Sövesi 15 cm', 'PS-15', 'Pencere Sövesi', 'mt', 260, '15×4 cm düz', [[kopuk, 0.006], [kum, 1.1], [cim, 0.4], [akr, 0.08], [file, 0.3]], 25);
  const ps20 = U('Pencere Sövesi 20 cm (profilli)', 'PS-20', 'Pencere Sövesi', 'mt', 340, '20×5 cm profilli', [[kopuk, 0.01], [kum, 1.5], [cim, 0.55], [akr, 0.1], [file, 0.4]], 30);
  const ks = U('Kapı Sövesi 25 cm', 'KS-25', 'Kapı Sövesi', 'mt', 420, '25×6 cm', [[kopuk, 0.015], [kum, 1.9], [cim, 0.7], [akr, 0.13], [file, 0.5]], 35);
  const den = U('Denizlik 30 cm', 'DN-30', 'Denizlik', 'mt', 380, '30×6 cm eğimli', [[kopuk, 0.018], [kum, 2.1], [cim, 0.75], [akr, 0.14], [file, 0.55]], 30);
  const ks2 = U('Kat Silmesi 30 cm', 'KT-30', 'Kat Silmesi', 'mt', 450, '30×12 cm profilli', [[kopuk, 0.036], [kum, 2.6], [cim, 0.9], [akr, 0.17], [file, 0.7]], 40);
  U('Saçak Silmesi 40 cm', 'SÇ-40', 'Saçak Silmesi', 'mt', 650, '40×25 cm', [[kopuk, 0.1], [kum, 3.5], [cim, 1.2], [akr, 0.22], [file, 1]], 60);
  const kose = U('Köşe Taşı', 'KÖ-01', 'Köşe Taşı', 'adet', 140, '30×20×4 cm', [[kopuk, 0.0024], [kum, 0.7], [cim, 0.25], [akr, 0.05], [file, 0.15]], 15);
  U('Kilit Taşı', 'KL-01', 'Kilit Taşı', 'adet', 220, '25×18 cm', [[kopuk, 0.003], [kum, 0.8], [cim, 0.3], [akr, 0.06]], 25);
  U('Kolon Başlığı', 'KB-01', 'Kolon / Sütun', 'adet', 900, '40×40 cm', [[kopuk, 0.05], [kum, 4], [cim, 1.4], [akr, 0.3], [file, 1.2]], 120);
  const C = (ad, tel, adres) => { const m = { id: uid(), ad, tel, adres, not: '' }; d.musteriler.push(m); return m.id; };
  const c1 = C('Yıldız İnşaat — Ahmet Yıldız', '0532 111 22 33', 'Çamlık Mah. Gül Sok. No:5');
  const c2 = C('Mehmet Kaya', '0544 222 33 44', 'Yeni Mah. 12. Sokak No:8');
  const c3 = C('Demir Yapı', '0505 333 44 55', 'Sanayi Cad. No:40 şantiye');
  const S = (no, mus, durum, gunOnce, teslimGun, kalemler, odemeler, stokDusuldu) => {
    const s = { id: uid(), no, musteriId: mus, durum, tarih: gunEkle(bugun(), -gunOnce), teslimTarihi: gunEkle(bugun(), teslimGun), adres: '', iskonto: 0, kdvEkle: false, kdvOran: 20, not: '', stokDusuldu: !!stokDusuldu,
      kalemler: kalemler.map(([u, mik, not]) => ({ urunId: u.id, ad: u.ad, birim: u.birim, miktar: mik, fiyat: u.fiyat, not: not || '' })) };
    if (durum === 'Teslim edildi') s.teslimEdildi = s.teslimTarihi;
    d.siparisler.push(s);
    odemeler.forEach(([t, g]) => d.kasa.push({ id: uid(), tip: 'gelir', tarih: gunEkle(bugun(), -g), tutar: t, kategori: 'Sipariş tahsilatı', odemeTuru: 'Nakit', aciklama: 'Sipariş #' + no, siparisId: s.id, musteriId: mus }));
    return s;
  };
  S(1, c1, 'Teslim edildi', 40, -25, [[ps15, 64], [den, 32]], [[10000, 40], [18800, 24]], true);
  S(2, c2, 'Üretimde', 8, 4, [[ps20, 36, 'Krem renk'], [kose, 24]], [[5000, 8]], false);
  S(3, c3, 'Onaylandı', 3, 12, [[ks2, 85], [ks, 12]], [[15000, 3]], false);
  S(4, c2, 'Hazır', 15, -1, [[den, 18]], [], true);
  S(5, c1, 'Teklif', 1, 20, [[ps20, 120], [ks2, 60]], [], false);
  d.sayac.siparis = 5;
  const G = (gun, tutar, kategori, aciklama) => d.kasa.push({ id: uid(), tip: 'gider', tarih: gunEkle(bugun(), -gun), tutar, kategori, odemeTuru: 'Nakit', aciklama });
  G(2, 9600, 'Malzeme alımı', 'EPS köpük 4 m³'); G(5, 2400, 'Yakıt / Nakliye', 'Teslimat mazot'); G(10, 25000, 'İşçilik / Maaş', 'Usta haftalık'); G(12, 8000, 'Kira', 'Atölye kirası');
  G(14, 3150, 'Elektrik / Su / Doğalgaz', 'Elektrik faturası'); G(35, 8000, 'Kira', 'Atölye kirası'); G(33, 22000, 'İşçilik / Maaş', 'Usta haftalık'); G(38, 6400, 'Malzeme alımı', 'Kum + çimento');
  d.butce = { 'Malzeme alımı': 30000, 'Yakıt / Nakliye': 5000, 'Kira': 8000, 'İşçilik / Maaş': 60000 };
  void yap;
  return d;
}

/* ---------- MENÜ & HOŞGELDİN ---------- */
function menuAc() {
  modal('Menü', `<div class="menu">
    <a data-act="menuGit" data-v="musteriler"><span>👥</span>Müşteriler & cari</a>
    <a data-act="menuGit" data-v="takvim"><span>🚚</span>Teslimat takvimi</a>
    <a data-act="menuGit" data-v="raporlar"><span>📈</span>Raporlar & Excel</a>
    <a data-act="menuGit" data-v="ihtiyac"><span>🧮</span>Malzeme ihtiyaç analizi</a>
    <a data-act="menuGit" data-v="hareketler"><span>📜</span>Stok hareketleri</a>
    <a data-act="menuGit" data-v="ayarlar"><span>⚙️</span>Ayarlar & yedekleme</a></div>`);
}
function hosgeldin() {
  modal('Emre Söve\'ye hoş geldiniz', `<div style="text-align:center;font-size:48px">🏛️</div>
    <p>Siparişlerinizi, ürün kataloğunuzu, köpük-kum-çimento stoğunuzu, kasanızı ve müşteri borçlarını tek yerden takip edin.</p>
    <label class="alan">Firma adı<input id="h_firma" value="${esc(db.ayar.firma)}"></label>
    <p class="solukY" style="font-size:13px">Önce örnek verilerle deneyip sonra Ayarlar'dan silebilirsiniz.</p>`,
    [{ label: 'Boş başla', cls: 'gri', fn: () => { db.ayar.firma = deger('h_firma') || 'Emre Söve'; db.ayar.kurulum = true; kaydet(); render(); } },
    { label: 'Örnek verilerle', fn: () => { db.ayar.firma = deger('h_firma') || 'Emre Söve'; db = ornekVeri(); kaydet(); render(); toast('Örnek veriler yüklendi'); } }], { orta: true });
}

/* ---------- OLAYLAR ---------- */
const ACT = {
  geri: () => geri(),
  menu: () => menuAc(),
  menuGit: d => { modalKapat(); git(d.v); },
  sekme: d => sekme(d.v),
  git: d => git(d.v, d.id),
  filtre: d => { ui.filt[d.k] = d.d; render(); },
  sipFiltreGit: d => { ui.filt.sipDurum = d.d; sekme('siparisler'); },
  stokKritikGit: () => { ui.filt.stokFiltre = 'Kritik'; sekme('stok'); },
  yeniSiparis: () => siparisFormu(),
  musSiparis: d => siparisFormu(null, { musteriId: d.id, durum: 'Onaylandı', tarih: bugun(), teslimTarihi: gunEkle(bugun(), 10), kalemler: [], iskonto: 0, kdvEkle: false, kdvOran: db.ayar.kdv, adres: '', not: '' }),
  durumDegis: d => durumDegistir(siparis(d.id), d.d),
  odemeAl: d => odemeFormu(siparis(d.id)),
  musOdeme: d => odemeFormu(null, d.id),
  stokDus: d => stokDusSor(siparis(d.id)),
  stokGeriAl: d => onay('Bu siparişten düşülen malzemeler stoğa geri eklensin mi?', () => stokGeriAl(siparis(d.id)), 'Geri al', ''),
  sipYazdir: d => { const s = siparis(d.id); yazdir(sipHtml(s), `${s.durum === 'Teklif' ? 'Teklif' : 'Siparis'}-${s.no}`); },
  sipPaylas: d => paylas('Sipariş', sipMetin(siparis(d.id))),
  sipWhatsapp: d => { const s = siparis(d.id); whatsapp((musteri(s.musteriId) || {}).tel, sipMetin(s)); },
  sipKopya: d => { const s = siparis(d.id); const k = JSON.parse(JSON.stringify(s)); delete k.id; delete k.no; k.durum = 'Teklif'; k.tarih = bugun(); k.stokDusuldu = false; delete k.teslimEdildi; siparisFormu(null, k); },
  sipSil: d => { const s = siparis(d.id); onay(`#${s.no} siparişi ve bağlı ödeme kayıtları silinsin mi?${s.stokDusuldu ? '\n(Düşülen malzemeler stoğa geri eklenecek.)' : ''}`, () => { if (s.stokDusuldu) stokGeriAl(s); db.kasa = db.kasa.filter(k => k.siparisId !== s.id); db.siparisler = db.siparisler.filter(x => x.id !== s.id); kaydet(); geri(); toast('Sipariş silindi'); }, 'Sil'); },
  urunSil: d => { const u = urun(d.id); onay(`"${u.ad}" katalogdan silinsin mi? (Eski siparişler etkilenmez)`, () => { db.urunler = db.urunler.filter(x => x.id !== u.id); kaydet(); geri(); toast('Ürün silindi'); }, 'Sil'); },
  urunPaylas: d => { const u = urun(d.id); paylas(u.ad, `${db.ayar.firma}\n${u.ad}${u.olcu ? ' (' + u.olcu + ')' : ''}\nFiyat: ${para(u.fiyat)} / ${u.birim}${u.aciklama ? '\n' + u.aciklama : ''}${db.ayar.tel ? '\nTel: ' + db.ayar.tel : ''}`); },
  stokHareket: d => stokHareketFormu(malzeme(d.id), d.tip),
  stokGirisSec: () => {
    if (!db.malzemeler.length) { toast('Önce malzeme ekleyin'); sekme('stok'); return; }
    modal('Hangi malzeme geldi?', `<div class="liste" style="box-shadow:none;padding:0">${db.malzemeler.map(m => `<div class="satir tik" data-act="stokGirisMal" data-id="${m.id}"><div class="orta"><b>${esc(m.ad)}</b><small>Stok: ${sayi(m.miktar)} ${esc(m.birim)}</small></div><div class="sag">›</div></div>`).join('')}</div>`);
  },
  stokGirisMal: d => { modalKapat(); stokHareketFormu(malzeme(d.id), 'giris'); },
  stokSayim: d => {
    const m = malzeme(d.id);
    modal('Sayım — ' + m.ad, `<div class="solukY" style="margin-bottom:10px">Kayıtlı miktar: <b>${sayi(m.miktar)} ${esc(m.birim)}</b>. Depoda saydığınız gerçek miktarı yazın.</div><label class="alan">Sayılan miktar (${esc(m.birim)})<input id="f_say" inputmode="decimal"></label>`,
      [{ label: 'Vazgeç', cls: 'gri' }, { label: 'Kaydet', fn: () => { const v = deger('f_say'); if (v === '') { toast('Miktar girin'); return false; } const fark = r2(num(v) - num(m.miktar)); if (fark) hareketEkle(m.id, 'sayim', fark, 'Sayım düzeltmesi'); kaydet(); render(); toast(fark ? `Fark: ${fark > 0 ? '+' : ''}${sayi(fark)} ${m.birim}` : 'Fark yok'); } }]);
  },
  malzemeSil: d => { const m = malzeme(d.id); const kul = db.urunler.filter(u => (u.recete || []).some(r => r.malzemeId === m.id)); onay(`"${m.ad}" silinsin mi?${kul.length ? `\n${kul.length} ürünün reçetesinden de çıkarılacak.` : ''}`, () => { kul.forEach(u => u.recete = u.recete.filter(r => r.malzemeId !== m.id)); db.malzemeler = db.malzemeler.filter(x => x.id !== m.id); db.hareketler = db.hareketler.filter(h => h.malzemeId !== m.id); kaydet(); geri(); toast('Silindi'); }, 'Sil'); },
  alinacakPaylas: () => {
    const sipler = db.siparisler.filter(s => ['Onaylandı', 'Üretimde'].includes(s.durum) && !s.stokDusuldu); const top = {};
    sipler.forEach(s => { const i = sipIhtiyac(s); Object.keys(i).forEach(k => top[k] = (top[k] || 0) + i[k]); });
    const sat = Object.keys(top).map(id => { const m = malzeme(id); const e = m ? top[id] - num(m.miktar) : 0; return e > 0 ? `• ${m.ad}: ${sayi(Math.ceil(e * 100) / 100)} ${m.birim}` : null; }).filter(Boolean);
    paylas('Alınacaklar', `*${db.ayar.firma} — Alınacak malzemeler* (${tarih(bugun())})\n` + sat.join('\n'));
  },
  ayKaydir: d => { ui.ay = ayKaydir(ui.ay, +d.n); render(); },
  kasaYeni: d => kasaFormu(null, d.tip),
  kasaDuzenle: d => kasaFormu(d.id),
  butceDuzenle: () => butceFormu(),
  ara: d => telAra(d.tel),
  wp: d => whatsapp(d.tel, ''),
  harita: d => haritaAc(d.a),
  borcHatirlat: d => { const m = musteri(d.id); const b = musteriBakiye(m.id); whatsapp(m.tel, `Merhaba ${m.ad}, ${db.ayar.firma} olarak hatırlatma: güncel bakiyeniz ${para(b.bakiye)}.${db.ayar.iban ? ' IBAN: ' + db.ayar.iban : ''} İyi çalışmalar dileriz.`); },
  musteriSil: d => { const m = musteri(d.id); const n = db.siparisler.filter(s => s.musteriId === m.id).length; if (n) return uyariKutusu(`Bu müşterinin ${n} siparişi var. Önce siparişleri silin.`); onay(`"${m.ad}" silinsin mi?`, () => { db.musteriler = db.musteriler.filter(x => x.id !== m.id); kaydet(); geri(); }, 'Sil'); },
  csv: d => { const ad = { siparis: 'Siparisler', kasa: 'Kasa', stok: 'Stok', musteri: 'Musteriler' }[d.t]; dosyaKaydet(`EmreSove-${ad}-${bugun()}.csv`, 'text/csv', csvYap(d.t)); },
  ayarKaydet: () => { Object.assign(db.ayar, { firma: deger('a_firma') || 'Emre Söve', tel: deger('a_tel'), adres: deger('a_adres'), vergi: deger('a_vergi'), kdv: num(deger('a_kdv')), iban: deger('a_iban'), teklifNotu: deger('a_not') }); kaydet(); toast('✔ Ayarlar kaydedildi'); render(); },
  yedekAl: () => yedekAl(),
  yedekYukle: () => yedekYukle(),
  ornekYukle: () => onay('Mevcut tüm veriler silinip örnek veriler yüklenecek. Devam?', () => { db = ornekVeri(); kaydet(); sekme('panel'); toast('Örnek veriler yüklendi'); }, 'Yükle'),
  hepsiniSil: () => onay('TÜM siparişler, ürünler, stok, kasa ve müşteriler silinecek. Bu geri alınamaz! Önce yedek almanız önerilir.', () => { const a = db.ayar; db = bosDb(); db.ayar = Object.assign(a, { kurulum: true }); kaydet(); sekme('panel'); toast('Tüm veriler silindi'); }, 'Hepsini sil'),
};
document.addEventListener('click', e => {
  const el = e.target.closest('[data-act]'); if (!el) return;
  const f = ACT[el.dataset.act]; if (!f) return;
  e.preventDefault(); e.stopPropagation();
  try { f(el.dataset, el, e); } catch (x) { console.error(x); uyariKutusu('Hata: ' + x.message); }
});
document.addEventListener('input', e => { const el = e.target; if (el.dataset && el.dataset.filt) { ui.filt[el.dataset.filt] = el.value; render(); } });
window.addEventListener('error', e => { toast('Hata: ' + e.message); });

/* ---------- başlat ---------- */
yukle();
render();
if (!db.ayar.kurulum) hosgeldin();
