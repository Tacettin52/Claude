# MDR Hazırlayıcı (ASME BPVC VIII-1 2025 · tüm Data Report formları)

Basınçlı kabın **çizimlerini** ve **dayanım hesabını** (PDF) verirsiniz; program ASME Section VIII Division 1
(2025) Nonmandatory Appendix W'ye göre seçtiğiniz **Manufacturer's Data Report** formunu ve gerekirse
**Form U-4** (ek sayfa) PDF'ini hazırlar.

| Form | Kullanım |
|---|---|
| U-1 | Tam form: çok hazneli, ceketli kaplar, eşanjörler |
| U-1A | Tek hazneli kaplar (alternatif form) |
| U-1B | Grafit basınçlı ekipman ek raporu |
| U-1P | Plakalı eşanjörler |
| U-2 / U-2A | Kısmi data raporu (başka imalatçı için kap parçası) |
| U-3 / U-3A / U-3P | "UM" damgalı kaplar için uygunluk sertifikası |
| U-4 | Ek sayfa (Supplementary Sheet) |
| U-5 / U-5B | Gövde-boru eşanjör (ve grafit) ek sayfası |

**İndir:** [Releases](https://github.com/Tacettin52/Claude/releases) sayfasında **MDR Hazirlayici** sürümünü açın, Assets bölümünden
`MdrHazirlayici.exe` dosyasını alın. Kurulum gerekmez.

## Kullanım

1. **+ Çizim PDF** ile genel montaj ve detay çizimlerini, **+ Hesap raporu PDF** ile hesap raporunu (PV Elite, COMPRESS vb.) ekleyin.
2. **Oku ve formu doldur**: sayfalar okunurken ilerleme, hangi dosyada olunduğu ve kalan süre altta görünür.
3. Sekmelerde bulunan değerleri kontrol edin. Her alanın yanında kaynağı yazar:
   `çizim: dosya s.N` (öncelikli), `hesap: dosya s.N`, `kural: …` (ASME kuralıyla türetildi), `ayar` (firma bilgisi), `elle`.
   Turuncu: çizim ile hesap farklı. Kırmızı: zorunlu alan boş.
4. **Kontroller (ASME)** sekmesindeki hata ve uyarılara bakın.
5. Alttaki **Form** listesinden formu seçin. **Form alanları** sekmesi seçilen formun tüm alanlarını otomatik değerleriyle
   listeler; boş kalanları ya da değiştirmek istediklerinizi çift tıklayıp elle yazın (proje dosyasıyla kaydedilir).
6. **MDR PDF oluştur**.

Firma bilgilerini (ad, adres, "U" yetki belgesi no ve bitiş tarihi, müfettiş firması) **Firma** sekmesinde bir kez yazıp
**Varsayılan olarak kaydet** deyin; sonraki projelere otomatik gelir.

## Standarda uyum

- Şablonlar ASME'nin [Data Report Forms](https://www.asme.org/codes-standards/publications-information/asme-data-report-forms)
  sayfasında yayımladığı resmî doldurulabilir formlardır (`sablonlar/resmi`). Sayfa revizyonları 2025 baskısıyla aynıdır
  (ör. U-1A 1. sayfa 07/21, **2. sayfa 07/25**, U-4 07/19). Not: ASME'nin U-3 dosyasında sertifika ayrı (3.) sayfadadır;
  kod kitabında 2. sayfanın altındadır.
- U-1A alanları elle eşlenmiştir. Diğer formlarda alanlar formdaki yerleşimden (madde numarası, etiket, alt açıklama,
  tablo sütunu) tanınarak eşlenir (`form_katalog.py`, `form_esleme.py`). Tek cidarlı kapta uygulanmayan maddeler
  (ceket, boru aynası, U-1/U-2/U-3'teki iç hazne maddeleri 14–18) `N/A` yazılır. Plakalı eşanjör ve grafit ekipmana
  özgü bilgiler çizimden okunmaz; bunlar Form alanları sekmesinden girilir.
- Alanlar Table W-3 talimatlarına göre doldurulur, örneğin:
  - (20) malzeme ASME gösterimiyle: `SA-516 Gr. 70`, `SA-105N`, `SA-106 Gr. B`
  - (23)/(25) dikiş tipi Table UW-12'ye göre `Type 1` …; E ve RT derecesinden türetilir ve karşılaştırılır
  - (28) kafada şekillendirme sonrası minimum kalınlık
  - (39) test basıncı ve tipi; uygulanmayan test tiplerinin (pneu./comb.) üstü çizilir
  - (42) nozul boyutu `NPS 2 (DN 50)`, muayene açıklıkları iç ölçüyle
  - (43) nozul tipi `Cl. 300 lwn RF` (sığmazsa U-4'te toplu)
  - (38) darbe testi, (53) basınç tutan kapaklar ve cıvata/somunları Remarks'ta
- W-1(d): alana sığmayan bilgi için "See U-4" yazılır ve bilgi U-4'e ilgili **Line** numarasıyla taşınır; 6'dan fazla nozul grubu U-4'e geçer.
- W-1: her sayfada imalatçı adı, seri no, CRN, NB no ve "Page x of y" bulunur.

### Kontroller

| Madde | Kontrol |
|---|---|
| UG-120, Table W-3 | Zorunlu alanlar dolu mu |
| UG-120(a) | U-1A yalnız tek hazneli kap (eşanjör/ceketli ise U-1 gerekir) |
| UG-16(b) | Korozyon payı hariç en az 1.5 mm |
| Table UW-12 | Dikiş tipi + RT derecesi ↔ verim (E) |
| UW-2(a) | Öldürücü serviste tam radyografi |
| UG-98 | MAWP ≥ tasarım basıncı |
| UG-99(b) / UG-100(b) | Test basıncı ≥ 1.3 (pnömatikte 1.1) × MAWP × LSR |
| UG-46(f), (g) | İç çapa göre muayene açıklığı, adam deliği ≥ 400 mm |
| UCS-56 | Kalın P-No.1 gövdede PWHT uyarısı |
| W-3 (10), (38), (41)–(48), (53) | Çizim revizyonu, darbe testi, nozul bilgileri, kapaklar |

## Çıktı seçenekleri

- **Düz PDF** (varsayılan): yazılar gömülü yazı tipiyle işlenir; Türkçe harfler her görüntüleyicide doğru görünür.
- **Düzenlenebilir**: form alanları kalır (Acrobat'ta değiştirilebilir); Helvetica'da olmayan ş, ğ, ı, İ harfleri sadeleşir.
- **Ondalık ayırıcı**: `0.628` veya `0,628`.
- Form ve U-4 ayrı ya da tek PDF.

İmza ve tarih yerleri boş bırakılır.

## Okunabilen bilgiler

Çizim: tasarım verileri tablosu (DESIGN DATA / TASARIM VERİLERİ), nozul tablosu (MARK, SIZE, RATING, FACING, TYPE, SCH/THK,
SERVICE, DETAIL…), malzeme listesi (SHELL, HEAD, NECK, FLANGE, REPAD, BLIND, STUD BOLT…), antet (DWG NO, REV, CLIENT,
SERIAL NO). Çizim numarası dosya adından da alınır (`DHB-4671-01-01-1100-R4.pdf`). Etiketler İngilizce ve Türkçe aranır.

Hesap raporu: MAWP, tasarım basıncı/sıcaklığı, MDMT, hidrostatik test basıncı, en düşük gerilme oranı (LSR), darbe testi muafiyeti,
WRC 537/297, ASCE 7 rüzgar/deprem, AISC ayak hesabı.

**COMPRESS (Codeware) hesap raporu** özel olarak okunur. Raporun ilk sayfalarındaki özet tablolar doğrudan tablodan alınır ve
çizimden OCR ile okunan değerlere göre önceliklidir:

- Nozzle Schedule ve Nozzle Summary: işaret, amaç, NPS, sınıf, flanş tipi, malzeme, tn, korozyon payı, takviye, kör flanş.
- Chamber Summary: MAWP, MAEP, MDMT.
- Settings Summary: lethal servis, Code Case (Yes/No), UG-116(e) RT, PWHT, test basıncı.
- Radiography Summary, Thickness Summary (her kurs ayrı satır), Material Summary, Weight Summary (kapasite), Hydrostatic Test,
  Foundation Load Summary (semer sayısı).
- Kafa sayfaları: elips oranı, Category A dikişleri.

Raporun arkasına eklenmiş ikinci bir hesap (ör. COIL) ana kap için kullanılmaz; Kontroller sekmesinde bildirilir.
Çizimle hesap farklıysa alanın yanında uyarı çıkar.

**Yazıları çizgiye çevrilmiş çizimler** (AutoCAD SHX yazı tipi; PDF'te metin seçilemez) OCR ile okunur (RapidOCR, internet
gerekmez). Sayfa 300 dpi resme çevrilir, yazı yönüne göre döndürülür ve karo karo okunur; ilerleme çubuğunda karo sayısı görünür.
A1 sayfa başına yaklaşık 10-25 saniye sürer. "Çizgiye çevrilmiş yazıları OCR ile oku" kutusuyla kapatılabilir. Daha hızlı ve
kesin sonuç için AutoCAD'de PDF almadan önce `PDFSHX` değişkenini 1 yapın; yazılar aranabilir metin olarak kalır.

Taranmış (resim) PDF'ler de OCR ile okunur; ancak en iyi sonuç CAD'den alınan vektörel PDF'le elde edilir.

## Geliştirici

```
pip install -r requirements.txt
python app.py                        # pencere
python test_mdr.py                   # testler
python app.py --oztest ornekler s.txt
```

`ornekler/` içindeki çizim ve hesap raporu **uydurma deneme verisidir** (`araclar/ornek_uret.py`, reportlab gerekir).
`sablonlar/resmi/` ASME'nin yayımladığı boş doldurulabilir formlar.
Yazı tipi: Liberation Sans (SIL Open Font License 1.1, `sablonlar/LiberationSans-LISANS.txt`).
