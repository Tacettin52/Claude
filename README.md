# Kaynak Haritası & Kaynak Listesi

> **Bu depodaki diğer programlar:** [MDR Hazırlayıcı](MdrHazirlayici/README.md) (ASME VIII-1 Form U-1A / U-4) · [PDF İsimlendirici](PdfIsimlendirici/README.md)

**Hazır program (.exe):** [Releases sayfasından son sürümü indirin](https://github.com/Tacettin52/Claude/releases/latest). Sayfadaki **Assets** bölümünden `KaynakHaritasi.exe` dosyasını alıp çift tıklayın; kurulum gerekmez.

Her güncellemede GitHub, programı Windows'ta otomatik olarak derler ve yeni bir sürüm olarak yayınlar.


CAD'den alınmış PDF çizimi verirsiniz. Program kaynak noktalarını bulur ve size iki çıktı verir:

1. **Excel kaynak listesi**: kaynak no, çap / ölçü, malzeme, WPS, kaynakçı, NDT ve diğer sütunlar. Ayrıca bir **Özet** sayfası var: kaynak tipine ve çapa göre adetler, borular için **inç-çap** toplamı.
2. **Numaralı çizim (kaynak haritası)**: orijinal PDF'in üzerine kaynak numaraları balon olarak işlenir. Daire atölye kaynağı, kare saha kaynağıdır.

Üç çizim türünü destekler: **Çelik / Makine Ekipman** (varsayılan), **Boru izometrik**, **Tank / basınçlı kap**.

## Çelik / Makine Ekipman çizimleri

- **Projenin bütün çizimlerini birlikte açabilirsiniz** (ana montaj ve alt çizimler). Her çizim kendi FW001'inden başlar. Çok çizimde (ör. 250) çizimler bir listeden ve ◀ ▶ düğmeleriyle gezilir.
- **İlerleme göstergesi:** Yükleme sırasında üç aşama ayrı ayrı izlenir: dosyaların aktarılması, çizimlerin birleştirilmesi ve kaynak tespiti. Hangi çizimde olunduğu, yüzde ve kalan süre görünür. Okunamayan bir çizim atlanır ve bildirilir; diğer çizimler işlenmeye devam eder.
- **Kaynak sembolleri izlenir:** `a3` / `z5` gibi ölçülerin oturduğu referans çizgisi bulunur ve ok takip edilir. Numara okun gösterdiği birleşime verilir. Ölçü yazısı olmayan köşe kaynağı üçgenleri de yakalanır.
- **Tipik kaynaklar:** Çizimde sembol çoğu zaman bir yerde gösterilir ama aynı birleşim başka yerlerde de vardır (ör. çerçevenin 4 köşesindeki kulaklar). Program, sembollü kaynağın çevresindeki parça çizgilerini aynı görünüşte arar. Kayık, ayna veya 90° döndürülmüş tekrarlarına da numara verir. Bu kaynaklar **kesik çizgili kutuyla** gösterilir. Açıklama sütununa "Tipik: FW003 ile aynı birleşim" yazılır, pozlar da asıl kaynaktan alınır. Yanlış olanı Delete ile silin.
- **Alın kaynağı sembolleri:** Referans çizgisine oturan **V** ve **½V** sembolleri ölçü yazısı olmasa da bulunur ve **BW** olarak numaralanır. `s5` gibi dikiş kalınlığı ölçüsü olan semboller de BW sayılır.
- **Malzeme listesi (BOM) okunur.** Kaynak oklarının yakınındaki poz balonlarından birleşen parçalar önerilir (ör. "Poz 5 + Poz 1"). Malzeme de bu pozlardan yazılır.
- **Parça Kontrol paneli:** Kaynaklı her poz için verilen kaynak numaraları listelenir.
  - Kırmızı: hiç kaynak atanmamış poz.
  - Sarı: poz adedinden az kaynak var.
  - Gri: satın alma veya bağlantı elemanı (kaynak dışı). Kutucukla değiştirebilirsiniz.
  Tipik verilmiş bir sembol birden fazla birleşimi temsil edebilir. Bu panel, sembol sayısına takılmadan her birleşimin numara aldığını kontrol etmek içindir.
- **Kaynağa poz atama:** Kaynak seçiliyken paneldeki poza tıklayın. Hiçbir kaynak seçili değilken poza tıklarsanız pozun yeri çizimde mavi daireyle gösterilir; o sırada eklediğiniz kaynaklara bu poz otomatik yazılır.
- **FW** (köşe, kırmızı) ve **BW** (alın, mavi) ayrı ayrı numaralanır.
- **Ek ok:** Aynı numara birden fazla yeri gösterebilir. Kaynak seçiliyken "↗ Ek Ok" ile ek yerlere tıklayın; ek oku silmek için Alt+tık.
- **Tek kutu:** BW001 / BW003 gibi birden fazla numarayı ortak bir kutuda gösterir.
- **Kutuları yerleştir:** Etiket kutularını çizimde boş yerlere otomatik dağıtır.
- **Numaralı çizim çıktısı:** Etiketler, örnek haritalarınızdaki gibi **düzenlenebilir PDF açıklaması** (callout + açık ok) olarak eklenir. Adobe veya Bluebeam'de taşınabilir.
- **Mevcut kaynak haritalarını içe alma:** Daha önce haritalanmış bir PDF açılırsa mevcut FW/BW etiketleri okunur. Kaynak listesini ve parça kontrolünü hemen alabilirsiniz.
- **Excel çıktısı:** Kaynak listesi (Çizim No, Sınıf, birleşen pozlar…), Özet ve **Parça Kontrol** sayfaları.

## Tek dosya .exe yapma (önerilen)

1. Python'u bir kere kurun: https://www.python.org/downloads/. Kurulumda **"Add Python to PATH"** kutusunu işaretleyin.
2. Bu klasördeki **`exe_olustur.bat`** dosyasına çift tıklayın. Birkaç dakika sürer ve internet bağlantısı gerekir.
3. Sonunda açılan `dist` klasöründe **`KaynakHaritasi.exe`** oluşur.
   Bu tek dosyayı istediğiniz bilgisayara kopyalayabilirsiniz; o bilgisayarlarda Python gerekmez.
   Çift tıklayınca program **kendi penceresinde** açılır; tarayıcı veya siyah komut penceresi açılmaz. Kaydetme işlemlerinde Windows'un "Farklı kaydet" penceresi çıkar. Bu pencere için Windows 10/11'de hazır gelen Microsoft Edge WebView2 kullanılır. Bileşen yoksa program otomatik olarak tarayıcıda açılır.

Not: Bazı antivirüs programları yeni derlenmiş .exe dosyalarını ilk açılışta sorabilir. Dosyayı kendiniz derlediğiniz için güvenlidir.

## Kurulum (Windows, .exe'siz)

1. Python'u kurun: https://www.python.org/downloads/. Kurulumda **"Add Python to PATH"** kutusunu işaretleyin.
2. Bu klasörde **`baslat.bat`** dosyasına çift tıklayın.
   İlk açılışta gerekli kütüphaneler kurulur. Bu birkaç dakika sürer ve internet bağlantısı gerekir.
3. Program kendi penceresinde açılır. İsterseniz tarayıcıda açmak için `python app.py --tarayici` kullanın.

Program tamamen **sizin bilgisayarınızda** çalışır. Çizimler internete gönderilmez.
Linux veya Mac'te `./baslat.sh` ile başlatabilirsiniz.

## Kullanım

1. Üstten **çizim türünü** seçin, sonra **Çizim PDF Aç** ile çizimi açın.
2. Program kaynakları otomatik önerir. **Kontrol edin:**
   - Yanlış öneriyi seçip **Delete** tuşuna basın.
   - Eksik kaynak için **➕ Atölye Kaynağı** (A tuşu) veya **➕ Saha Kaynağı** (F tuşu) seçip çizime tıklayın.
   - **Kırmızı noktayı** sürükleyerek kaynağın yerini, **balonu** sürükleyerek numaranın yerini değiştirin.
   - Kesik çizgili balonlar, programın emin olmadığı önerilerdir.
3. Bilgileri doldurun:
   - Alttaki tabloya doğrudan yazabilirsiniz.
   - Sağdaki **Toplu doldur** ile bir değeri (ör. WPS-001, VT+RT) seçili ya da tüm kaynaklara tek seferde uygulayın.
   - Ctrl veya Shift ile birden fazla kaynak seçip sağ panelden hepsini birlikte düzenleyebilirsiniz.
4. **Yeniden Numarala** ile kaynakları yukarıdan aşağı, soldan sağa sıralı numaralayın. Önek (W, K, FW…) ve başlangıç numarası ayarlanabilir. Saha kaynakları isteğe bağlı olarak ayrı numaralanır (FW1, FW2…).
5. **Excel Kaynak Listesi** ve **Numaralı Çizim (PDF)** düğmeleriyle çıktıları indirin.
6. **Projeyi Kaydet**, çizimi ve kaynakları tek bir `.kaynak.json` dosyasında saklar. Sonra **Proje Aç** ile kaldığınız yerden devam edebilirsiniz.

Kısayollar: `Ctrl+Z` geri al, `Delete` sil, `S` seç/taşı, `A` FW / atölye kaynağı ekle, `B` veya `F` BW / saha kaynağı ekle, `O` ek ok, `L` kaynak listesini aç/kapat, `PageUp`/`PageDown` çizimler arası geçiş, `Ctrl + fare tekerleği` yakınlaştır.

## Otomatik tespit neye bakar?

| Çizim türü | Aradığı şey |
|---|---|
| **Boru izometrik** | Çizimde zaten kaynak numarası (W1, FW2…) varsa onları alır. Yoksa boru hattı üzerindeki kaynak noktası sembollerini arar. O da yoksa boru hattının kalın çizgilerinden dirsekleri (2 kaynak), te / branşmanları (3 kaynak) ve hat uçlarını (flanş / kapak) bulur. "FW" yazılarını saha kaynağı olarak işaretler. En yakın çap ("4"", DN100) ve SCH yazısını kaynağa atar. |
| **Çelik / Makine Ekipman** | `a3`, `z5` gibi kaynak sembollerini bulur. Referans çizgisini ve oku izleyip kaynağı okun ucuna koyar. Çift taraflı sembol tek kaynak sayılır. Okun yakınındaki poz balonlarından birleşen parçaları önerir. |
| **Tank / basınçlı kap** | Nozul etiketleri (N1, N2, M1…) için nozul-gövde ve nozul-flanş kaynağı önerir. Dikiş etiketlerini (LS1, CS1, BOYUNA, ÇEVRESEL…) ve ek parça kaynak sembollerini de bulur. `t=8` gibi kalınlık yazılarını alır. |

Tüm türlerde malzeme (A106 Gr.B, P265GH, S355JR, 316L…), çizim no, rev ve hat no başlık bilgisinden okunur.

**Önemli:** Otomatik tespit bir **öneridir**. Çizim çizen kişiye ve CAD programına göre sonuç değişir. Çizimdeki boru hattı diğer çizgilerle aynı kalınlıktaysa geometriden dirsek / te bulunamaz. O durumda kaynakları tıklayarak eklemek gerekir. Teslim etmeden önce listeyi mutlaka kontrol edin.

## Sınırlar

- Taranmış (resim) PDF'lerde yazı okunamaz. Böyle bir çizimde kaynakları elle tıklayarak eklersiniz; numaralı çizim ve Excel yine çıkar.
- DWG/DXF dosyasını önce CAD programından PDF'e "yazdırın" (plot).
- Excel'deki sütunları değiştirmek için `sablonlar.py` dosyasını düzenleyin.

## Dosyalar

- `app.py`: web arayüzü (Flask)
- `tespit.py`: PDF'ten kaynak tespiti
- `cikti.py`: Excel ve numaralı PDF üretimi
- `makine.py`: kaynak sembolü izleme (çelik / makine)
- `bom.py`: malzeme listesi, poz balonları, çizim no
- `kontrol.py`: parça kontrol listesi
- `yerlesim.py`: etiket kutusu stili ve otomatik yerleşim
- `sablonlar.py`: çizim türlerine göre Excel sütunları
- `exe_olustur.bat`, `KaynakHaritasi.spec`: .exe derleme
- `ornekler/`: denemek için 3 örnek çizim
- `veri/`: açılan çizimlerin geçici kopyaları (silinebilir)
