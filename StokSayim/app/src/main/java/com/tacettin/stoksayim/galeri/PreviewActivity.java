package com.tacettin.stoksayim.galeri;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.VideoView;

import java.text.DateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;

/** Tek bir fotoğrafı büyük gösterir ya da videoyu oynatır; telefona indirir. */
public class PreviewActivity extends Activity {
    private Item item;
    private TextView status;
    private ImageView image;
    private VideoView video;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        item = Item.from(getIntent());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        LinearLayout.LayoutParams fill = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        if (item.isVideo()) {
            video = new VideoView(this);
            MediaController mc = new MediaController(this);
            mc.setAnchorView(video);
            video.setMediaController(mc);
            video.setVideoURI(Uri.parse(Net.fileUrl(item)));
            video.setOnPreparedListener(mp -> video.start());
            video.setOnErrorListener((mp, what, extra) -> {
                status.setText("Video oynatılamadı; indirip telefonda açabilirsin.");
                return true;
            });
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
            root.addView(video, vp);
        } else {
            image = new ImageView(this);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            root.addView(image, fill);
        }

        status = Ui.text(this, info());
        status.setTextColor(Color.WHITE);
        int p = Ui.dp(this, 10);
        status.setPadding(p, p, p, 0);
        root.addView(status);

        Button dl = Ui.button(this, "Telefona indir");
        dl.setOnClickListener(v -> download());
        LinearLayout.LayoutParams bp = (LinearLayout.LayoutParams) dl.getLayoutParams();
        bp.setMargins(p, p, p, p);
        root.addView(dl, bp);

        setContentView(root);
        if (!item.isVideo()) loadImage();
    }

    private String info() {
        String d = item.date > 0
                ? DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(item.date))
                : "";
        return item.name + "\n" + d + "   " + String.format(Locale.ROOT, "%.1f MB", item.size / 1048576.0);
    }

    private void loadImage() {
        status.setText("Önizleme yükleniyor…");
        new Thread(() -> {
            try {
                Bitmap bm = Net.bitmap("/thumb?id=" + item.id + "&t=" + item.t + "&s=1600");
                runOnUiThread(() -> {
                    image.setImageBitmap(bm);
                    status.setText(info());
                });
            } catch (Exception e) {
                runOnUiThread(() -> status.setText("Önizleme alınamadı: " + e.getMessage()));
            }
        }).start();
    }

    private void download() {
        if (Build.VERSION.SDK_INT < 29
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 3);
            return;
        }
        Downloader.download(this, Collections.singletonList(item), new Downloader.Listener() {
            @Override public void onProgress(String msg) { status.setText(msg); }

            @Override
            public void onDone(int ok, int fail, String err) {
                String m = ok > 0 ? "İndirildi → " + (item.isVideo() ? "Filmler/Galeri" : "Resimler/Galeri")
                        : "İndirilemedi: " + err;
                status.setText(m);
                Ui.toast(PreviewActivity.this, m);
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) download();
        else Ui.toast(this, "Kaydetmek için depolama izni gerekli.");
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (video != null) video.pause();
    }
}
