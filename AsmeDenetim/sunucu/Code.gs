/**
 * ASME Denetim — sunucu (Google Apps Script)
 *
 * KURULUM
 * 1) Google Drive'da yeni bir Google E-Tablo açın (adı ör. "ASME Denetim Veritabanı").
 * 2) Uzantılar > Apps Script. Açılan editördeki kodu silip bu dosyanın tamamını yapıştırın, kaydedin.
 * 3) Üstteki fonksiyon listesinden "kurulum" seçip Çalıştır'a basın, izinleri onaylayın.
 *    (Sayfalar ve Drive'da "ASME Denetim Dokümanları" klasörü oluşur.)
 * 4) Dağıt > Yeni dağıtım > Tür: Web uygulaması
 *      Şu kullanıcı olarak yürüt: Ben
 *      Erişimi olanlar: Herkes
 *    Dağıt'a basın, verilen ".../exec" ile biten adresi kopyalayın.
 * 5) Uygulamada giriş ekranındaki "Sunucu adresi" alanına bu adresi yapıştırın.
 *    İlk kayıt olan kişi yönetici olur. Ekip kodu varsayılan: ASME2027 (uygulamadan değiştirilebilir).
 *
 * Kodu güncellerseniz: Dağıt > Dağıtımları yönet > kalem > Sürüm: Yeni sürüm > Dağıt (adres değişmez).
 */

var VARSAYILAN_EKIP_KODU = 'ASME2027';
var VARSAYILAN_SEKMELER = ['Hesaplar', 'Çizimler', 'Prosedürler', 'WPS / PQR', 'Sertifikalar', 'Kalite El Kitabı'];

var TABLOLAR = {
  Kullanicilar: ['id', 'ad', 'kullaniciAdi', 'sifreHash', 'tuz', 'rol', 'olusturma'],
  Oturumlar: ['token', 'kullaniciId', 'tarih'],
  Ayarlar: ['anahtar', 'deger'],
  Sekmeler: ['id', 'ad', 'sira', 'klasorId'],
  Dokumanlar: ['id', 'sekmeId', 'ad', 'driveId', 'mime', 'boyut', 'aciklama', 'yukleyenId', 'tarih'],
  Gorevler: ['id', 'baslik', 'aciklama', 'atananId', 'olusturanId', 'sonTarih', 'oncelik', 'durum', 'olusturma', 'guncelleme'],
  Bildirimler: ['id', 'hedef', 'baslik', 'mesaj', 'gonderenId', 'tarih']
};

// ---------------------------------------------------------------- giriş noktaları

// Tarayıcıdan açılınca bilgisayar için doküman yükleme sayfası gösterilir.
function doGet(e) {
  if (e && e.parameter && e.parameter.durum) return json_({ ok: true, ad: 'ASME Denetim sunucusu', surum: 2 });
  return HtmlService.createHtmlOutput(WEB_SAYFA)
    .setTitle('ASME Denetim — Dokümanlar')
    .addMetaTag('viewport', 'width=device-width, initial-scale=1')
    .setXFrameOptionsMode(HtmlService.XFrameOptionsMode.ALLOWALL);
}

function doPost(e) {
  var istek;
  try {
    istek = JSON.parse(e.postData.contents);
  } catch (err) {
    return json_({ ok: false, hata: 'Geçersiz istek' });
  }
  var kilit = LockService.getScriptLock();
  try {
    kilit.waitLock(25000);
    hazirla_();
    var sonuc = yonlendir_(istek);
    sonuc.ok = true;
    return json_(sonuc);
  } catch (err) {
    return json_({ ok: false, hata: String(err && err.message ? err.message : err) });
  } finally {
    try { kilit.releaseLock(); } catch (x) {}
  }
}

function kurulum() {
  hazirla_();
  klasor_();
  Logger.log('Kurulum tamam. Şimdi Dağıt > Yeni dağıtım > Web uygulaması yapın.');
}

function yonlendir_(q) {
  switch (q.islem) {
    case 'kayit': return kayit_(q);
    case 'giris': return giris_(q);
  }
  var ben = oturum_(q.token);
  switch (q.islem) {
    case 'ozet': return ozet_(ben);
    case 'yeniler': return yeniler_(ben, q);
    case 'cikis': return cikis_(q.token);
    case 'ayarKaydet': return ayarKaydet_(ben, q);
    case 'sifreDegistir': return sifreDegistir_(ben, q);
    case 'kullaniciRol': return kullaniciRol_(ben, q);
    case 'kullaniciSil': return kullaniciSil_(ben, q);
    case 'sekmeEkle': return sekmeEkle_(ben, q);
    case 'sekmeAdlandir': return sekmeAdlandir_(ben, q);
    case 'sekmeSil': return sekmeSil_(ben, q);
    case 'dokumanYukle': return dokumanYukle_(ben, q);
    case 'dokumanIndir': return dokumanIndir_(ben, q);
    case 'dokumanSil': return dokumanSil_(ben, q);
    case 'gorevKaydet': return gorevKaydet_(ben, q);
    case 'gorevDurum': return gorevDurum_(ben, q);
    case 'gorevSil': return gorevSil_(ben, q);
    case 'bildirimGonder': return bildirimGonder_(ben, q);
  }
  throw new Error('Bilinmeyen işlem: ' + q.islem);
}

// ---------------------------------------------------------------- kullanıcılar

function kayit_(q) {
  var ad = temiz_(q.ad), ka = temiz_(q.kullaniciAdi).toLowerCase(), sifre = String(q.sifre || '');
  if (!ad || !ka) throw new Error('Ad ve kullanıcı adı gerekli');
  if (sifre.length < 4) throw new Error('Şifre en az 4 karakter olmalı');
  var kullanicilar = oku_('Kullanicilar');
  if (kullanicilar.some(function (k) { return k.kullaniciAdi === ka; })) throw new Error('Bu kullanıcı adı alınmış');
  var ilk = kullanicilar.length === 0;
  if (!ilk && temiz_(q.ekipKodu) !== ayar_('ekipKodu', VARSAYILAN_EKIP_KODU)) throw new Error('Ekip kodu hatalı');
  var tuz = Utilities.getUuid();
  var k = {
    id: Utilities.getUuid(), ad: ad, kullaniciAdi: ka, sifreHash: hash_(sifre, tuz), tuz: tuz,
    rol: ilk ? 'yonetici' : 'uye', olusturma: String(Date.now())
  };
  ekle_('Kullanicilar', k);
  return { token: yeniOturum_(k.id), kullanici: disKullanici_(k) };
}

function giris_(q) {
  var ka = temiz_(q.kullaniciAdi).toLowerCase();
  var k = oku_('Kullanicilar').filter(function (x) { return x.kullaniciAdi === ka; })[0];
  if (!k || hash_(String(q.sifre || ''), k.tuz) !== k.sifreHash) throw new Error('Kullanıcı adı veya şifre hatalı');
  return { token: yeniOturum_(k.id), kullanici: disKullanici_(k) };
}

function cikis_(token) {
  sil_('Oturumlar', 'token', token);
  return {};
}

function sifreDegistir_(ben, q) {
  if (hash_(String(q.eski || ''), ben.tuz) !== ben.sifreHash) throw new Error('Mevcut şifre hatalı');
  if (String(q.yeni || '').length < 4) throw new Error('Yeni şifre en az 4 karakter olmalı');
  var tuz = Utilities.getUuid();
  guncelle_('Kullanicilar', ben.id, { tuz: tuz, sifreHash: hash_(String(q.yeni), tuz) });
  return {};
}

function kullaniciRol_(ben, q) {
  yonetici_(ben);
  if (q.rol !== 'yonetici' && q.rol !== 'uye') throw new Error('Geçersiz rol');
  if (q.id === ben.id && q.rol !== 'yonetici') throw new Error('Kendi yöneticiliğinizi kaldıramazsınız');
  guncelle_('Kullanicilar', q.id, { rol: q.rol });
  return {};
}

function kullaniciSil_(ben, q) {
  yonetici_(ben);
  if (q.id === ben.id) throw new Error('Kendinizi silemezsiniz');
  sil_('Kullanicilar', 'id', q.id);
  sil_('Oturumlar', 'kullaniciId', q.id);
  return {};
}

function oturum_(token) {
  if (!token) throw new Error('OTURUM: Giriş yapın');
  var o = oku_('Oturumlar').filter(function (x) { return x.token === token; })[0];
  if (!o) throw new Error('OTURUM: Oturum sona erdi, tekrar giriş yapın');
  var k = oku_('Kullanicilar').filter(function (x) { return x.id === o.kullaniciId; })[0];
  if (!k) throw new Error('OTURUM: Kullanıcı bulunamadı');
  return k;
}

function yeniOturum_(kullaniciId) {
  var token = Utilities.getUuid() + Utilities.getUuid().replace(/-/g, '');
  ekle_('Oturumlar', { token: token, kullaniciId: kullaniciId, tarih: String(Date.now()) });
  return token;
}

function disKullanici_(k) {
  return { id: k.id, ad: k.ad, kullaniciAdi: k.kullaniciAdi, rol: k.rol };
}

function yonetici_(ben) {
  if (ben.rol !== 'yonetici') throw new Error('Bu işlem için yönetici olmalısınız');
}

// ---------------------------------------------------------------- genel veri

function ozet_(ben) {
  gunlukKontrol_();
  var ayarlar = {
    denetimTarihi: ayar_('denetimTarihi', ''),
    denetimAdi: ayar_('denetimAdi', 'ASME Denetimi')
  };
  if (ben.rol === 'yonetici') ayarlar.ekipKodu = ayar_('ekipKodu', VARSAYILAN_EKIP_KODU);
  var bildirimler = oku_('Bildirimler').filter(function (b) { return b.hedef === '*' || b.hedef === ben.id; });
  bildirimler.sort(function (a, b) { return Number(b.tarih) - Number(a.tarih); });
  var sekmeler = oku_('Sekmeler');
  sekmeler.sort(function (a, b) { return Number(a.sira) - Number(b.sira); });
  return {
    ben: disKullanici_(ben),
    ayarlar: ayarlar,
    kullanicilar: oku_('Kullanicilar').map(disKullanici_),
    sekmeler: sekmeler.map(function (s) { return { id: s.id, ad: s.ad, sira: Number(s.sira) }; }),
    dokumanlar: oku_('Dokumanlar').map(function (d) {
      return { id: d.id, sekmeId: d.sekmeId, ad: d.ad, mime: d.mime, boyut: Number(d.boyut) || 0,
               aciklama: d.aciklama, yukleyenId: d.yukleyenId, tarih: Number(d.tarih) };
    }),
    gorevler: oku_('Gorevler').map(function (g) {
      return { id: g.id, baslik: g.baslik, aciklama: g.aciklama, atananId: g.atananId, olusturanId: g.olusturanId,
               sonTarih: g.sonTarih, oncelik: g.oncelik || 'normal', durum: g.durum || 'yapilacak',
               olusturma: Number(g.olusturma), guncelleme: Number(g.guncelleme) };
    }),
    bildirimler: bildirimler.slice(0, 150).map(disBildirim_)
  };
}

// Arka plan kontrolü: belirtilen zamandan sonraki, başkasının gönderdiği bildirimler
function yeniler_(ben, q) {
  gunlukKontrol_();
  var son = Number(q.sonZaman) || 0;
  var liste = oku_('Bildirimler').filter(function (b) {
    return (b.hedef === '*' || b.hedef === ben.id) && Number(b.tarih) > son && b.gonderenId !== ben.id;
  });
  liste.sort(function (a, b) { return Number(a.tarih) - Number(b.tarih); });
  return {
    simdi: Date.now(),
    bildirimler: liste.slice(-20).map(disBildirim_),
    denetimTarihi: ayar_('denetimTarihi', ''),
    denetimAdi: ayar_('denetimAdi', 'ASME Denetimi')
  };
}

function ayarKaydet_(ben, q) {
  yonetici_(ben);
  if (q.denetimTarihi !== undefined) {
    if (q.denetimTarihi && !/^\d{4}-\d{2}-\d{2}$/.test(q.denetimTarihi)) throw new Error('Tarih YYYY-AA-GG olmalı');
    var eski = ayar_('denetimTarihi', '');
    ayarYaz_('denetimTarihi', q.denetimTarihi);
    if (q.denetimTarihi && q.denetimTarihi !== eski) {
      bildirimEkle_('*', 'Denetim tarihi belirlendi', ayar_('denetimAdi', 'ASME Denetimi') + ': ' + trTarih_(q.denetimTarihi), ben.id);
    }
  }
  if (q.denetimAdi !== undefined) ayarYaz_('denetimAdi', temiz_(q.denetimAdi) || 'ASME Denetimi');
  if (q.ekipKodu !== undefined) {
    if (temiz_(q.ekipKodu).length < 4) throw new Error('Ekip kodu en az 4 karakter olmalı');
    ayarYaz_('ekipKodu', temiz_(q.ekipKodu));
  }
  return {};
}

// ---------------------------------------------------------------- sekmeler ve dokümanlar

function sekmeEkle_(ben, q) {
  var ad = temiz_(q.ad);
  if (!ad) throw new Error('Sekme adı gerekli');
  var sekmeler = oku_('Sekmeler');
  if (sekmeler.some(function (s) { return s.ad.toLowerCase() === ad.toLowerCase(); })) throw new Error('Bu sekme zaten var');
  var maks = sekmeler.reduce(function (m, s) { return Math.max(m, Number(s.sira) || 0); }, 0);
  var s = { id: Utilities.getUuid(), ad: ad, sira: String(maks + 1), klasorId: '' };
  ekle_('Sekmeler', s);
  return { id: s.id };
}

function sekmeAdlandir_(ben, q) {
  yonetici_(ben);
  var ad = temiz_(q.ad);
  if (!ad) throw new Error('Sekme adı gerekli');
  var s = bul_('Sekmeler', q.id);
  guncelle_('Sekmeler', q.id, { ad: ad });
  if (s.klasorId) { try { DriveApp.getFolderById(s.klasorId).setName(ad); } catch (x) {} }
  return {};
}

function sekmeSil_(ben, q) {
  yonetici_(ben);
  var s = bul_('Sekmeler', q.id);
  oku_('Dokumanlar').filter(function (d) { return d.sekmeId === q.id; }).forEach(function (d) {
    try { DriveApp.getFileById(d.driveId).setTrashed(true); } catch (x) {}
  });
  sil_('Dokumanlar', 'sekmeId', q.id);
  if (s.klasorId) { try { DriveApp.getFolderById(s.klasorId).setTrashed(true); } catch (x) {} }
  sil_('Sekmeler', 'id', q.id);
  return {};
}

function dokumanYukle_(ben, q) {
  var s = bul_('Sekmeler', q.sekmeId);
  var ad = temiz_(q.ad) || 'dosya';
  if (!q.veri) throw new Error('Dosya verisi yok');
  var bayt = Utilities.base64Decode(q.veri);
  var blob = Utilities.newBlob(bayt, q.mime || 'application/octet-stream', ad);
  var dosya = sekmeKlasoru_(s).createFile(blob);
  var d = {
    id: Utilities.getUuid(), sekmeId: s.id, ad: ad, driveId: dosya.getId(), mime: q.mime || 'application/octet-stream',
    boyut: String(bayt.length), aciklama: temiz_(q.aciklama), yukleyenId: ben.id, tarih: String(Date.now())
  };
  ekle_('Dokumanlar', d);
  bildirimEkle_('*', 'Yeni doküman: ' + s.ad, ben.ad + ' yükledi: ' + ad, ben.id);
  return { id: d.id };
}

function dokumanIndir_(ben, q) {
  var d = bul_('Dokumanlar', q.id);
  var blob = DriveApp.getFileById(d.driveId).getBlob();
  return { ad: d.ad, mime: d.mime, veri: Utilities.base64Encode(blob.getBytes()) };
}

function dokumanSil_(ben, q) {
  var d = bul_('Dokumanlar', q.id);
  if (d.yukleyenId !== ben.id && ben.rol !== 'yonetici') throw new Error('Sadece yükleyen kişi veya yönetici silebilir');
  try { DriveApp.getFileById(d.driveId).setTrashed(true); } catch (x) {}
  sil_('Dokumanlar', 'id', q.id);
  return {};
}

function klasor_() {
  var id = ayar_('klasorId', '');
  if (id) { try { var f = DriveApp.getFolderById(id); if (!f.isTrashed()) return f; } catch (x) {} }
  var yeni = DriveApp.createFolder('ASME Denetim Dokümanları');
  ayarYaz_('klasorId', yeni.getId());
  return yeni;
}

function sekmeKlasoru_(s) {
  if (s.klasorId) { try { var f = DriveApp.getFolderById(s.klasorId); if (!f.isTrashed()) return f; } catch (x) {} }
  var yeni = klasor_().createFolder(s.ad);
  guncelle_('Sekmeler', s.id, { klasorId: yeni.getId() });
  return yeni;
}

// ---------------------------------------------------------------- görevler

function gorevKaydet_(ben, q) {
  var baslik = temiz_(q.baslik);
  if (!baslik) throw new Error('Görev başlığı gerekli');
  var simdi = String(Date.now());
  var alanlar = {
    baslik: baslik, aciklama: String(q.aciklama || '').trim(), atananId: q.atananId || '',
    sonTarih: q.sonTarih || '', oncelik: q.oncelik || 'normal', guncelleme: simdi
  };
  if (q.id) {
    var eski = bul_('Gorevler', q.id);
    if (q.durum) alanlar.durum = q.durum;
    guncelle_('Gorevler', q.id, alanlar);
    if (alanlar.durum === 'tamam' && eski.durum !== 'tamam') tamamBildirimi_(eski, ben);
    if (alanlar.atananId && alanlar.atananId !== eski.atananId && alanlar.atananId !== ben.id) {
      bildirimEkle_(alanlar.atananId, 'Size görev atandı', baslik + ' — ' + ben.ad, ben.id);
    }
    return { id: q.id };
  }
  alanlar.id = Utilities.getUuid();
  alanlar.olusturanId = ben.id;
  alanlar.durum = q.durum || 'yapilacak';
  alanlar.olusturma = simdi;
  ekle_('Gorevler', alanlar);
  if (alanlar.atananId && alanlar.atananId !== ben.id) {
    bildirimEkle_(alanlar.atananId, 'Size görev atandı', baslik + (alanlar.sonTarih ? ' (son: ' + trTarih_(alanlar.sonTarih) + ')' : '') + ' — ' + ben.ad, ben.id);
  }
  return { id: alanlar.id };
}

function gorevDurum_(ben, q) {
  var g = bul_('Gorevler', q.id);
  if (['yapilacak', 'devam', 'tamam'].indexOf(q.durum) < 0) throw new Error('Geçersiz durum');
  guncelle_('Gorevler', q.id, { durum: q.durum, guncelleme: String(Date.now()) });
  if (q.durum === 'tamam' && g.durum !== 'tamam') tamamBildirimi_(g, ben);
  return {};
}

// Görev tamamlanınca tüm ekibe bildirim (tamamlayan hariç)
function tamamBildirimi_(g, ben) {
  bildirimEkle_('*', 'Görev tamamlandı ✓', g.baslik + ' — ' + ben.ad, ben.id);
}

function gorevSil_(ben, q) {
  var g = bul_('Gorevler', q.id);
  if (g.olusturanId !== ben.id && ben.rol !== 'yonetici') throw new Error('Sadece görevi oluşturan veya yönetici silebilir');
  sil_('Gorevler', 'id', q.id);
  return {};
}

// ---------------------------------------------------------------- bildirimler

// Her sabah 08:00'den sonraki ilk istekte herkese "X gün kaldı" bildirimi oluşturur.
function gunlukKontrol_() {
  var tarih = ayar_('denetimTarihi', '');
  if (!tarih) return;
  var simdi = new Date();
  var bugun = Utilities.formatDate(simdi, 'Europe/Istanbul', 'yyyy-MM-dd');
  if (Number(Utilities.formatDate(simdi, 'Europe/Istanbul', 'H')) < 8) return;
  if (ayar_('sonGunluk', '') === bugun) return;
  ayarYaz_('sonGunluk', bugun);
  var kalan = Math.round((Date.parse(tarih) - Date.parse(bugun)) / 86400000);
  if (kalan < 0) return;
  var metin = kalan === 0 ? 'Denetim bugün! Başarılar.'
    : kalan === 1 ? 'Denetime yarın! Son kontrolleri yapın.'
    : 'Denetime ' + kalan + ' gün kaldı.';
  var acik = oku_('Gorevler').filter(function (g) { return g.durum !== 'tamam'; }).length;
  if (acik > 0) metin += ' Açık görev: ' + acik + '.';
  bildirimEkle_('*', ayar_('denetimAdi', 'ASME Denetimi') + ' — geri sayım', metin, '');
}

function bildirimGonder_(ben, q) {
  var baslik = temiz_(q.baslik), mesaj = String(q.mesaj || '').trim();
  if (!baslik && !mesaj) throw new Error('Başlık veya mesaj yazın');
  bildirimEkle_(q.hedef || '*', baslik || 'Duyuru', mesaj + (ben ? '\n— ' + ben.ad : ''), ben.id);
  return {};
}

function bildirimEkle_(hedef, baslik, mesaj, gonderenId) {
  ekle_('Bildirimler', {
    id: Utilities.getUuid(), hedef: hedef, baslik: baslik, mesaj: mesaj, gonderenId: gonderenId || '', tarih: String(Date.now())
  });
}

function disBildirim_(b) {
  return { id: b.id, hedef: b.hedef, baslik: b.baslik, mesaj: b.mesaj, gonderenId: b.gonderenId, tarih: Number(b.tarih) };
}

// ---------------------------------------------------------------- tablo yardımcıları

function hazirla_() {
  var ss = SpreadsheetApp.getActive();
  Object.keys(TABLOLAR).forEach(function (ad) {
    var sh = ss.getSheetByName(ad);
    if (!sh) {
      sh = ss.insertSheet(ad);
      sh.getRange(1, 1, sh.getMaxRows(), TABLOLAR[ad].length).setNumberFormat('@');
      sh.getRange(1, 1, 1, TABLOLAR[ad].length).setValues([TABLOLAR[ad]]).setFontWeight('bold');
      sh.setFrozenRows(1);
      if (ad === 'Sekmeler') {
        VARSAYILAN_SEKMELER.forEach(function (s, i) {
          ekle_('Sekmeler', { id: Utilities.getUuid(), ad: s, sira: String(i + 1), klasorId: '' });
        });
      }
    }
  });
  var bos = ss.getSheetByName('Sayfa1') || ss.getSheetByName('Sheet1');
  if (bos && ss.getSheets().length > 1 && bos.getLastRow() === 0) ss.deleteSheet(bos);
}

function sayfa_(ad) { return SpreadsheetApp.getActive().getSheetByName(ad); }

function oku_(ad) {
  var sh = sayfa_(ad), basliklar = TABLOLAR[ad];
  var son = sh.getLastRow();
  if (son < 2) return [];
  var degerler = sh.getRange(2, 1, son - 1, basliklar.length).getValues();
  return degerler.filter(function (r) { return String(r[0]) !== ''; }).map(function (r) {
    var o = {};
    basliklar.forEach(function (b, i) { o[b] = r[i] === null || r[i] === undefined ? '' : String(r[i]); });
    return o;
  });
}

function ekle_(ad, nesne) {
  var sh = sayfa_(ad);
  var satir = TABLOLAR[ad].map(function (b) { return nesne[b] === undefined || nesne[b] === null ? '' : String(nesne[b]); });
  var hedef = sh.getLastRow() + 1;
  var aralik = sh.getRange(hedef, 1, 1, satir.length);
  aralik.setNumberFormat('@');
  aralik.setValues([satir]);
}

function satirNo_(ad, anahtarSutun, deger) {
  var sh = sayfa_(ad), son = sh.getLastRow();
  if (son < 2) return [];
  var idx = TABLOLAR[ad].indexOf(anahtarSutun) + 1;
  var vals = sh.getRange(2, idx, son - 1, 1).getValues();
  var sonuc = [];
  for (var i = 0; i < vals.length; i++) if (String(vals[i][0]) === String(deger)) sonuc.push(i + 2);
  return sonuc;
}

function bul_(ad, id) {
  var x = oku_(ad).filter(function (r) { return r.id === id; })[0];
  if (!x) throw new Error('Kayıt bulunamadı (silinmiş olabilir)');
  return x;
}

function guncelle_(ad, id, alanlar) {
  var sh = sayfa_(ad), basliklar = TABLOLAR[ad];
  var satirlar = satirNo_(ad, 'id', id);
  if (!satirlar.length) throw new Error('Kayıt bulunamadı (silinmiş olabilir)');
  Object.keys(alanlar).forEach(function (k) {
    var c = basliklar.indexOf(k);
    if (c >= 0) {
      var hucre = sh.getRange(satirlar[0], c + 1);
      hucre.setNumberFormat('@');
      hucre.setValue(alanlar[k] === undefined || alanlar[k] === null ? '' : String(alanlar[k]));
    }
  });
}

function sil_(ad, sutun, deger) {
  var sh = sayfa_(ad);
  satirNo_(ad, sutun, deger).reverse().forEach(function (r) { sh.deleteRow(r); });
}

function ayar_(anahtar, varsayilan) {
  var r = oku_('Ayarlar').filter(function (x) { return x.anahtar === anahtar; })[0];
  return r && r.deger !== '' ? r.deger : varsayilan;
}

function ayarYaz_(anahtar, deger) {
  var satirlar = satirNo_('Ayarlar', 'anahtar', anahtar);
  if (satirlar.length) {
    var h = sayfa_('Ayarlar').getRange(satirlar[0], 2);
    h.setNumberFormat('@');
    h.setValue(String(deger || ''));
  } else {
    ekle_('Ayarlar', { anahtar: anahtar, deger: String(deger || '') });
  }
}

// ---------------------------------------------------------------- küçük yardımcılar

function json_(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}

function temiz_(s) { return String(s === undefined || s === null ? '' : s).trim(); }

function hash_(sifre, tuz) {
  var b = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, tuz + '|' + sifre, Utilities.Charset.UTF_8);
  return Utilities.base64Encode(b);
}

function trTarih_(iso) {
  var p = String(iso).split('-');
  return p.length === 3 ? p[2] + '.' + p[1] + '.' + p[0] : iso;
}

// ---------------------------------------------------------------- bilgisayar (web sayfası) işlemleri
// Bu fonksiyonlar web sayfasından google.script.run ile çağrılır.

function kilitli_(fn) {
  var kilit = LockService.getScriptLock();
  kilit.waitLock(25000);
  try { hazirla_(); return fn(); } finally { try { kilit.releaseLock(); } catch (x) {} }
}

function webGiris(kullaniciAdi, sifre) {
  return kilitli_(function () { return giris_({ kullaniciAdi: kullaniciAdi, sifre: sifre }); });
}

function webOzet(token) {
  return kilitli_(function () {
    var o = ozet_(oturum_(token));
    return { ben: o.ben, sekmeler: o.sekmeler, dokumanlar: o.dokumanlar, kullanicilar: o.kullanicilar, ayarlar: o.ayarlar };
  });
}

function webYukle(token, sekmeId, ad, mime, veri, aciklama) {
  return kilitli_(function () {
    return dokumanYukle_(oturum_(token), { sekmeId: sekmeId, ad: ad, mime: mime, veri: veri, aciklama: aciklama });
  });
}

function webIndir(token, id) {
  return kilitli_(function () { return dokumanIndir_(oturum_(token), { id: id }); });
}

function webSil(token, id) {
  return kilitli_(function () { return dokumanSil_(oturum_(token), { id: id }); });
}

function webSekmeEkle(token, ad) {
  return kilitli_(function () { return sekmeEkle_(oturum_(token), { ad: ad }); });
}

function webCikis(token) {
  return kilitli_(function () { return cikis_(token); });
}

var WEB_SAYFA = `<!DOCTYPE html>
<html lang="tr"><head><meta charset="utf-8">
<style>
*{box-sizing:border-box}
body{margin:0;font-family:Segoe UI,Roboto,Arial,sans-serif;background:#f4f6fa;color:#1b2430}
header{background:#0D2847;color:#fff;padding:14px 24px;display:flex;align-items:center;gap:14px}
header .logo{width:36px;height:36px;border-radius:10px;background:#FF9F1C;color:#0D2847;font-weight:900;display:flex;align-items:center;justify-content:center;font-size:20px}
header h1{font-size:19px;margin:0;flex:1}
header .kim{font-size:13px;opacity:.85}
header button{background:transparent;border:1px solid rgba(255,255,255,.5);color:#fff}
main{max-width:1000px;margin:0 auto;padding:20px}
.kart{background:#fff;border-radius:14px;box-shadow:0 1px 3px rgba(0,0,0,.08);padding:20px;margin-bottom:16px}
button{font:inherit;cursor:pointer;border-radius:8px;border:none;padding:8px 14px;background:#0D2847;color:#fff}
button.ikincil{background:#e9edf3;color:#0D2847}
button.sil{background:transparent;color:#c62828;padding:6px 8px}
input{font:inherit;padding:10px 12px;border:1px solid #c9d1dc;border-radius:8px;width:100%}
label{font-size:13px;color:#6b7280;display:block;margin:10px 0 4px}
#giris{max-width:380px;margin:60px auto}
.sekmeler{display:flex;flex-wrap:wrap;gap:8px;margin-bottom:14px}
.sekme{background:#e9edf3;color:#0D2847;border-radius:20px;padding:7px 14px}
.sekme.secili{background:#0D2847;color:#fff}
.sekme.ekle{background:#fff;border:1px dashed #FF9F1C;color:#b36b00}
#birak{border:2px dashed #9fb3cc;border-radius:14px;padding:34px;text-align:center;color:#4a5a70;background:#fafcff;transition:.15s}
#birak.ustunde{border-color:#FF9F1C;background:#fff7ea}
#birak b{color:#0D2847}
.kuyruk div{font-size:13px;padding:4px 0}
table{width:100%;border-collapse:collapse}
td{padding:10px 6px;border-top:1px solid #eef1f5;font-size:14px;vertical-align:middle}
td.k{color:#6b7280;font-size:12px;white-space:nowrap}
.tur{display:inline-block;min-width:42px;text-align:center;border-radius:6px;color:#fff;font-size:11px;font-weight:700;padding:4px 6px}
a.dosya{color:#0D2847;font-weight:600;cursor:pointer;text-decoration:none}
a.dosya:hover{text-decoration:underline}
.hata{color:#c62828;font-size:14px;margin-top:10px}
.gizli{display:none}
.bos{color:#6b7280;text-align:center;padding:20px}
.ust{display:flex;gap:10px;align-items:center}
.ust input{flex:1}
</style></head><body>
<header><div class="logo">✓</div><h1>ASME Denetim — Dokümanlar</h1><span class="kim" id="kim"></span><button id="cikisBtn" class="gizli" onclick="cikis()">Çıkış</button></header>
<main>
 <div id="giris" class="kart">
  <h2 style="margin-top:0">Giriş yap</h2>
  <div style="font-size:13px;color:#6b7280">Telefondaki uygulamayla aynı kullanıcı adı ve şifre.</div>
  <label>Kullanıcı adı</label><input id="ka" autocomplete="username">
  <label>Şifre</label><input id="sf" type="password" autocomplete="current-password" onkeydown="if(event.key==='Enter')girisYap()">
  <div style="margin-top:16px"><button onclick="girisYap()" style="width:100%;padding:11px">Giriş yap</button></div>
  <div id="girisHata" class="hata"></div>
 </div>
 <div id="ana" class="gizli">
  <div class="kart">
   <div class="sekmeler" id="sekmeler"></div>
   <div id="birak">
    <div style="font-size:30px">⇪</div>
    <div>Dosyaları buraya <b>sürükleyip bırakın</b> ya da <button class="ikincil" onclick="document.getElementById('dosyaSec').click()">Dosya seç</button></div>
    <div style="font-size:12px;margin-top:8px">Seçili sekmeye yüklenir · Dosya başına en fazla 30 MB · Birden çok dosya seçebilirsiniz</div>
    <input type="file" id="dosyaSec" multiple class="gizli" onchange="dosyalar(this.files);this.value=''">
   </div>
   <label>Açıklama (isteğe bağlı, bu yüklemedeki tüm dosyalara eklenir)</label>
   <input id="aciklama" placeholder="ör. Rev.2, onaylı">
   <div class="kuyruk" id="kuyruk"></div>
  </div>
  <div class="kart">
   <div class="ust"><h3 id="baslik" style="margin:0;flex:1"></h3><input id="ara" placeholder="Tüm sekmelerde ara…" oninput="ciz()" style="max-width:280px"><button class="ikincil" onclick="yenile()">Yenile</button></div>
   <table id="liste"></table>
  </div>
 </div>
</main>
<script>
var token=null, veri=null, secili=null, MAKS=30*1024*1024;
function sakla(k,v){try{if(v===null)localStorage.removeItem(k);else localStorage.setItem(k,v)}catch(e){}}
function al(k){try{return localStorage.getItem(k)}catch(e){return null}}
function $(i){return document.getElementById(i)}
function esc(s){return String(s==null?'':s).replace(/[&<>"]/g,function(c){return{'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]})}
function cagir(fn,args,ok,hata){var r=google.script.run.withSuccessHandler(ok).withFailureHandler(function(e){var m=(e&&e.message)||String(e);if(m.indexOf('OTURUM:')>=0){cikisYerel();$('girisHata').textContent=m.replace('OTURUM: ','');return}(hata||alert)(m)});r[fn].apply(r,args)}
function girisYap(){$('girisHata').textContent='Giriş yapılıyor…';cagir('webGiris',[$('ka').value.trim(),$('sf').value],function(r){token=r.token;sakla('asmeToken',token);$('sf').value='';$('girisHata').textContent='';yenile()},function(m){$('girisHata').textContent=m})}
function cikis(){if(token)cagir('webCikis',[token],function(){});cikisYerel()}
function cikisYerel(){token=null;sakla('asmeToken',null);$('ana').className='gizli';$('giris').className='kart';$('cikisBtn').className='gizli';$('kim').textContent=''}
function yenile(){cagir('webOzet',[token],function(o){veri=o;$('giris').className='gizli';$('ana').className='';$('cikisBtn').className='';$('kim').textContent=o.ben.ad;if(!secili||!o.sekmeler.some(function(s){return s.id===secili}))secili=o.sekmeler.length?o.sekmeler[0].id:null;ciz()})}
function kullanici(id){var k=(veri.kullanicilar||[]).filter(function(x){return x.id===id})[0];return k?k.ad:''}
function boyut(b){if(!b)return'';if(b<1024)return b+' B';if(b<1048576)return Math.round(b/1024)+' KB';return(b/1048576).toFixed(1)+' MB'}
function tarih(ms){if(!ms)return'';var d=new Date(ms);return d.toLocaleDateString('tr-TR')+' '+d.toLocaleTimeString('tr-TR',{hour:'2-digit',minute:'2-digit'})}
function tur(d){var u=(d.ad.split('.').pop()||'').toLowerCase();if(u==='pdf')return['PDF','#D32F2F'];if(['xls','xlsx','xlsm','csv'].indexOf(u)>=0)return['XLS','#2E7D32'];if(['doc','docx'].indexOf(u)>=0)return['DOC','#1565C0'];if(['dwg','dxf'].indexOf(u)>=0)return['DWG','#6A1B9A'];if((d.mime||'').indexOf('image/')===0)return['IMG','#EF6C00'];return[(u||'DOSYA').slice(0,4).toUpperCase(),'#546E7A']}
function ciz(){
 var h='';veri.sekmeler.forEach(function(s){var n=veri.dokumanlar.filter(function(d){return d.sekmeId===s.id}).length;h+='<button class="sekme'+(s.id===secili?' secili':'')+'" onclick="secili=\\''+s.id+'\\';ciz()">'+esc(s.ad)+' ('+n+')</button>'});
 h+='<button class="sekme ekle" onclick="sekmeEkle()">+ Sekme</button>';$('sekmeler').innerHTML=h;
 var ara=$('ara').value.trim().toLowerCase(), liste;
 if(ara){liste=veri.dokumanlar.filter(function(d){return d.ad.toLowerCase().indexOf(ara)>=0||(d.aciklama||'').toLowerCase().indexOf(ara)>=0});$('baslik').textContent='Arama sonuçları'}
 else{liste=veri.dokumanlar.filter(function(d){return d.sekmeId===secili});var s=veri.sekmeler.filter(function(x){return x.id===secili})[0];$('baslik').textContent=s?s.ad:''}
 liste.sort(function(a,b){return b.tarih-a.tarih});
 if(!liste.length){$('liste').innerHTML='<tr><td class="bos">'+(ara?'Sonuç yok':'Bu sekmede doküman yok')+'</td></tr>';return}
 $('liste').innerHTML=liste.map(function(d){var t=tur(d),sil=(d.yukleyenId===veri.ben.id||veri.ben.rol==='yonetici');var sk=ara?(veri.sekmeler.filter(function(x){return x.id===d.sekmeId})[0]||{}).ad:'';
  return '<tr><td style="width:56px"><span class="tur" style="background:'+t[1]+'">'+t[0]+'</span></td><td><a class="dosya" onclick="indir(\\''+d.id+'\\')">'+esc(d.ad)+'</a>'+(d.aciklama?'<div style="font-size:12px;color:#4a5a70">'+esc(d.aciklama)+'</div>':'')+'</td><td class="k">'+esc([sk,kullanici(d.yukleyenId),tarih(d.tarih),boyut(d.boyut)].filter(Boolean).join(' · '))+'</td><td style="width:40px">'+(sil?'<button class="sil" title="Sil" onclick="sil(\\''+d.id+'\\')">✕</button>':'')+'</td></tr>'}).join('');
}
function sekmeEkle(){var ad=prompt('Yeni sekme adı (ör. NDE Raporları):');if(!ad||!ad.trim())return;cagir('webSekmeEkle',[token,ad.trim()],function(r){secili=r.id;yenile()})}
function sil(id){var d=veri.dokumanlar.filter(function(x){return x.id===id})[0];if(!confirm('"'+d.ad+'" silinsin mi?'))return;cagir('webSil',[token,id],function(){yenile()})}
function indir(id){var d=veri.dokumanlar.filter(function(x){return x.id===id})[0];var sat=kuyrukSatir('İndiriliyor: '+d.ad);
 cagir('webIndir',[token,id],function(r){var b=atob(r.veri),u=new Uint8Array(b.length);for(var i=0;i<b.length;i++)u[i]=b.charCodeAt(i);var url=URL.createObjectURL(new Blob([u],{type:r.mime||'application/octet-stream'}));var a=document.createElement('a');a.href=url;a.download=r.ad;document.body.appendChild(a);a.click();a.remove();sat.textContent='✓ İndirildi: '+d.ad;setTimeout(function(){sat.remove()},4000)},function(m){sat.textContent='✕ '+d.ad+': '+m})}
function kuyrukSatir(t){var e=document.createElement('div');e.textContent=t;$('kuyruk').appendChild(e);return e}
var bekleyen=[],calisiyor=false;
function dosyalar(fl){if(!secili){alert('Önce bir sekme ekleyin');return}var hedef=secili,ac=$('aciklama').value.trim();
 for(var i=0;i<fl.length;i++){var f=fl[i];if(f.size>MAKS){kuyrukSatir('✕ '+f.name+': 30 MB sınırını aşıyor');continue}bekleyen.push({f:f,sekme:hedef,ac:ac,sat:kuyrukSatir('⏳ Sırada: '+f.name)})}sirayla()}
function sirayla(){if(calisiyor||!bekleyen.length)return;calisiyor=true;var is=bekleyen.shift();is.sat.textContent='⇪ Yükleniyor: '+is.f.name+' ('+boyut(is.f.size)+')';
 var fr=new FileReader();fr.onload=function(){var b64=String(fr.result).split(',')[1]||'';
  cagir('webYukle',[token,is.sekme,is.f.name,is.f.type||'application/octet-stream',b64,is.ac],function(){is.sat.textContent='✓ Yüklendi: '+is.f.name;calisiyor=false;if(!bekleyen.length){$('aciklama').value='';yenile()}sirayla()},
  function(m){is.sat.textContent='✕ '+is.f.name+': '+m;calisiyor=false;sirayla()})};
 fr.onerror=function(){is.sat.textContent='✕ '+is.f.name+': okunamadı';calisiyor=false;sirayla()};fr.readAsDataURL(is.f)}
var bz=$('birak');['dragenter','dragover'].forEach(function(e){bz.addEventListener(e,function(ev){ev.preventDefault();bz.classList.add('ustunde')})});
['dragleave','drop'].forEach(function(e){bz.addEventListener(e,function(ev){ev.preventDefault();bz.classList.remove('ustunde')})});
bz.addEventListener('drop',function(ev){dosyalar(ev.dataTransfer.files)});
token=al('asmeToken');if(token)yenile();
</script></body></html>`;
