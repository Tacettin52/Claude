package com.tacettin.emresove;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;

public class MainActivity extends Activity {

    private static final int REQ_FOTO = 21;
    private static final int REQ_KAYDET = 22;
    private static final int REQ_AC = 23;

    private WebView web;
    private WebView yaziciWeb;
    private ValueCallback<Uri[]> fotoCallback;
    private String bekleyenIcerik;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.parseColor("#7C2D12"));

        web = new WebView(this);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setTextZoom(100);
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fotoCallback != null) fotoCallback.onReceiveValue(null);
                fotoCallback = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                try {
                    startActivityForResult(Intent.createChooser(i, "Fotoğraf seç"), REQ_FOTO);
                } catch (ActivityNotFoundException e) {
                    fotoCallback = null;
                    toast("Fotoğraf seçecek uygulama bulunamadı.");
                    return false;
                }
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if ("file".equals(u.getScheme())) return false;
                disAc(u.toString());
                return true;
            }
        });
        web.addJavascriptInterface(new Kopru(), "Android");
        setContentView(web);
        web.loadUrl("file:///android_asset/www/index.html");
    }

    private void disAc(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            toast("Bunu açacak uygulama bulunamadı.");
        }
    }

    private void toast(final String m) {
        runOnUiThread(new Runnable() {
            public void run() { Toast.makeText(MainActivity.this, m, Toast.LENGTH_LONG).show(); }
        });
    }

    private void jsCagir(final String fonk, final boolean ok, final String veri) {
        runOnUiThread(new Runnable() {
            public void run() {
                web.evaluateJavascript("window." + fonk + " && window." + fonk + "(" + ok + "," + JSONObject.quote(veri == null ? "" : veri) + ")", null);
            }
        });
    }

    class Kopru {
        @JavascriptInterface
        public void openUrl(final String url) {
            runOnUiThread(new Runnable() { public void run() { disAc(url); } });
        }

        @JavascriptInterface
        public void share(final String baslik, final String metin) {
            runOnUiThread(new Runnable() {
                public void run() {
                    Intent s = new Intent(Intent.ACTION_SEND);
                    s.setType("text/plain");
                    s.putExtra(Intent.EXTRA_SUBJECT, baslik);
                    s.putExtra(Intent.EXTRA_TEXT, metin);
                    startActivity(Intent.createChooser(s, baslik));
                }
            });
        }

        @JavascriptInterface
        public void saveFile(final String ad, final String mime, final String icerik) {
            runOnUiThread(new Runnable() {
                public void run() {
                    bekleyenIcerik = icerik;
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType(mime);
                    i.putExtra(Intent.EXTRA_TITLE, ad);
                    try {
                        startActivityForResult(i, REQ_KAYDET);
                    } catch (ActivityNotFoundException e) {
                        jsCagir("onFileSaved", false, "Dosya kaydedici bulunamadı");
                    }
                }
            });
        }

        @JavascriptInterface
        public void openFile() {
            runOnUiThread(new Runnable() {
                public void run() {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    try {
                        startActivityForResult(i, REQ_AC);
                    } catch (ActivityNotFoundException e) {
                        jsCagir("onFileOpened", false, "Dosya seçici bulunamadı");
                    }
                }
            });
        }

        @JavascriptInterface
        public void print(final String html, final String ad) {
            runOnUiThread(new Runnable() {
                public void run() {
                    yaziciWeb = new WebView(MainActivity.this);
                    yaziciWeb.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onPageFinished(WebView v, String url) {
                            PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                            PrintDocumentAdapter ad2 = v.createPrintDocumentAdapter(ad);
                            pm.print(ad, ad2, new PrintAttributes.Builder()
                                    .setMediaSize(PrintAttributes.MediaSize.ISO_A4).build());
                        }
                    });
                    yaziciWeb.loadDataWithBaseURL("file:///android_asset/www/", html, "text/html", "UTF-8", null);
                }
            });
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Uri uri = (resultCode == RESULT_OK && data != null) ? data.getData() : null;
        if (requestCode == REQ_FOTO) {
            if (fotoCallback != null) fotoCallback.onReceiveValue(uri == null ? null : new Uri[]{uri});
            fotoCallback = null;
        } else if (requestCode == REQ_KAYDET) {
            if (uri == null) { jsCagir("onFileSaved", false, "İptal edildi"); return; }
            try {
                OutputStream os = getContentResolver().openOutputStream(uri, "wt");
                os.write(bekleyenIcerik.getBytes(Charset.forName("UTF-8")));
                os.close();
                jsCagir("onFileSaved", true, "Kaydedildi");
            } catch (Exception e) {
                jsCagir("onFileSaved", false, "Kaydedilemedi: " + e.getMessage());
            }
            bekleyenIcerik = null;
        } else if (requestCode == REQ_AC) {
            if (uri == null) { jsCagir("onFileOpened", false, "İptal edildi"); return; }
            try {
                InputStream is = getContentResolver().openInputStream(uri);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
                is.close();
                jsCagir("onFileOpened", true, new String(bos.toByteArray(), Charset.forName("UTF-8")));
            } catch (Exception e) {
                jsCagir("onFileOpened", false, "Dosya okunamadı: " + e.getMessage());
            }
        }
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.geriTusu ? window.geriTusu() : '0'", new ValueCallback<String>() {
            public void onReceiveValue(String v) {
                if (!"\"1\"".equals(v)) finish();
            }
        });
    }
}
