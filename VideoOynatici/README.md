# Video Oynatıcı (Android)

Samsung Video benzeri oynatıcı + güçlü kesme/birleştirme aracı.

## Oynatıcı
- Klasörlere göre video kütüphanesi, arama, sıralama
- Hız: alt çubukta her zaman görünen **− 1.0x +** düğmesi (0.25 adım), dokununca 0.25x–4x hız paneli (0.05 hassasiyet)
- Ekrana basılı tut = geçici 2x hız
- Çift dokun: ±10 sn · Yatay kaydır: ileri/geri sar · Sol dikey: parlaklık · Sağ dikey: ses
- Ekran kilidi, görüntü oranı (sığdır/kırp/esnet), döndürme, küçük pencere (PiP)
- Kaldığı yerden devam, klasördeki önceki/sonraki video

## Düzenleyici (Kes ve Birleştir)
- Küçük resimli zaman çizelgesi, ±5 / ±1 / ±0.1 sn ince ayar
- **[ Başlangıç** ve **Bitiş ]** ile istediğin kadar parça işaretle
- Hızlı giriş: `0-10, 32-45` ya da `1:05-1:20` yazıp Ekle
- Parçaları önizle, sırala, yukarı/aşağı taşı, süreyi elle düzelt
- Kaydet → tüm parçalar sırayla tek MP4 olur (Filmler/VideoOynatici), isteğe bağlı sessiz

Derleme: `.github/workflows/video-oynatici-apk.yml` (GitHub Actions → Releases).
