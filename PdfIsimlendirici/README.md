# PDF İsimlendirici

Bir klasördeki PDF'leri **içeriklerine göre**, sizin yazdığınız şarta göre yeniden adlandırır.
Orijinal dosyalara dokunulmaz: adlandırılmış **kopyalar** seçtiğiniz klasöre konur ve oraya bir rapor (`_isimlendirme_raporu.csv`) yazılır.

**İndir:** [Releases](https://github.com/Tacettin52/Claude/releases) sayfasında en üstteki **PDF Isimlendirici** sürümünü açın, Assets bölümünden `PdfIsimlendirici.exe` dosyasını alın. Kurulum gerekmez.

## Kullanım

1. **PDF klasörü** seçin. Kopyaların konacağı klasör otomatik önerilir (`Adlandirilmis`).
2. **İsimlendirme şartını** yazın (aşağıya bakın). Sağdaki **➕ Alan / koşul ekle** menüsü şablon parçalarını sizin yerinize yazar; **❓ Nasıl yazılır?** tüm seçenekleri gösterir.
3. **🔍 Önizle**: her PDF için yeni ad listelenir. İlerleme, kalan süre ve hangi dosyada olunduğu altta görünür.
   - Yeşil: hazır. Sarı: bir alan bulunamadı. Kırmızı: okunamadı. Gri: hiçbir kural uymadı.
   - Yeni adı değiştirmek için satıra çift tıklayın; ✓ sütununa tıklayınca dosya hariç tutulur.
4. **📁 Kopyala ve adlandır**.

Şartı değiştirip tekrar Önizle'ye basabilirsiniz: PDF'ler bir kez okunur, ikinci önizleme anında biter.
Sık kullandığınız şartları **Kaydet…** ile adlandırıp listeden tekrar seçebilirsiniz.

## Şart nasıl yazılır?

Her satır bir kuraldır: `koşul => şablon`. Satırlar yukarıdan aşağı denenir, koşulu uyan **ilk** satır kullanılır.

```
irsaliye => İrsaliye_{etiket:İrsaliye No}_{tarih|bicim:YYYY-AA-GG}
fatura + !iade => Fatura_{efatura}_{arasi:Sayın..Adres|kelime:1-2}
Diger_{sira:3}_{eskiad}
```

| Alan | Ne alır |
|---|---|
| `{etiket:Fatura No}` | "Fatura No" yazısından sonraki değer |
| `{arasi:Sayın..Adres}` | iki ifade arasındaki metin |
| `{satir:1}` | 1. dolu satır |
| `{tarih}`, `{tarih:Fatura Tarihi}` | ilk tarih / etiketten sonraki tarih |
| `{vkn}` `{tckn}` `{iban}` `{efatura}` `{tutar}` `{eposta}` `{telefon}` `{plaka}` `{sayi}` | hazır desenler |
| `{desen:...}` | kendi düzenli ifadeniz |
| `{eskiad}` `{sira:3}` `{sayfa}` `{bugun}` | eski ad, sıra no, sayfa sayısı, bugünün tarihi |

Değiştiriciler `|` ile eklenir: `|kelime:1-2`, `|ilk:20`, `|son:4`, `|buyuk`, `|kucuk`, `|baslik`, `|ascii`, `|bosluk:_`, `|rakam`, `|sil:Ltd,Şti`, `|bicim:YYYY-AA-GG`, `|kacinci:2`, `|varsayilan:YOK`.

**📄 Seçili PDF'in metni** düğmesi programın belgede gördüğü yazıyı gösterir. Oradan bir yazıyı seçip *Etiket olarak ekle* ya da *Koşul olarak ekle* diyebilirsiniz.

## Taranmış PDF'ler

Yazısı seçilemeyen (taranmış veya fotoğraf) sayfalar, **Windows 10/11'in yerleşik yazı tanıma (OCR)** özelliğiyle okunur; ek kurulum gerekmez. Türkçe Windows'ta Türkçe tanıma hazırdır. Değilse *Ayarlar › Saat ve dil › Dil* bölümünden Türkçe ekleyin.

## Geliştirme

`python app.py` ile çalışır (`pip install -r requirements.txt`). Test: `python test_motor.py`.
`main` dalına her gönderimde GitHub Actions, exe'yi Windows'ta derler, OCR ve pencere üzerinden deneyip Release olarak yayınlar.
