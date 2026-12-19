# Stok Sayım (Android)

Atölyedeki ara stok rafları ve dış sahadaki boru/profil gibi malzemelerin sayımını telefonda tutar,
IFS'e stok kaydı açmak için kullanılan tabloyu Excel (.xlsx) ya da CSV olarak verir.

- Sayımlar (raf / alan bazında) → kalemler: miktar + 2#MATERIAL … 33#LOCATION sütunları
- Malzemeye göre tip önerileri, daha önce girilen değerleri öğrenen hızlı seçim çipleri
- "Kaydet + benzeri": aynı özelliklerle bir sonraki çapı hızlı girmek için
- Aynı kalem tekrar girilince "üstüne ekle" önerisi
- IFS tanımı önizlemesi (kopyalanabilir) ve IFS stok kodu alanı; kodu olmayanlar filtrelenebilir
- Dışa aktarma: kağıttaki sütun başlıklarıyla .xlsx / .csv, paylaş ya da telefona kaydet

- **Wi-Fi galeri (yalnızca admin):** diğer cihazlar kurulumda bir kez dosya izni verir ve galerisini arka planda aynı Wi-Fi'ye açar; admin (başlığa uzun basıp şifreyle giriş) bu cihazların fotoğraf/videolarını görür ve indirir. Port 8766.

- **Ölçüm Aracı (PipeData benzeri):** boru çap/et/ağırlık tablosu (B36.10M/B36.19M), dirsek-tee-redüksiyon açılımları (B16.9), flanş ölçüleri (B16.5), ofset/ağırlık/çevre/birim hesapları. Üst çubuktaki "Ölçüm" düğmesinde, herkese açık.

APK: GitHub Actions → Releases → `stok-sayim-N` → **StokSayim.apk**
