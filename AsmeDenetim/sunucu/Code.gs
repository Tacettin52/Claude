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

function doGet(e) {
  return json_({ ok: true, ad: 'ASME Denetim sunucusu', surum: 1 });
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
  if (q.durum === 'tamam' && g.olusturanId && g.olusturanId !== ben.id) {
    bildirimEkle_(g.olusturanId, 'Görev tamamlandı', g.baslik + ' — ' + ben.ad, ben.id);
  }
  return {};
}

function gorevSil_(ben, q) {
  var g = bul_('Gorevler', q.id);
  if (g.olusturanId !== ben.id && ben.rol !== 'yonetici') throw new Error('Sadece görevi oluşturan veya yönetici silebilir');
  sil_('Gorevler', 'id', q.id);
  return {};
}

// ---------------------------------------------------------------- bildirimler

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
