package com.tacettin.stoksayim.galeri;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Telefon tarafı: tabletin galerisini küçük resimlerle gösterir, seçip indirir. */
public class GalleryActivity extends Activity {
    private final List<Item> items = new ArrayList<>();
    private final Set<Long> selected = new LinkedHashSet<>();
    private final List<String> albumIds = new ArrayList<>();
    private String bucket = null;
    private int total = -1;
    private boolean loading = false;
    private int generation = 0;

    private GridView grid;
    private CellAdapter adapter;
    private TextView status;
    private Button dlBtn, clearBtn;
    private Spinner albumSpin;
    private Runnable pendingDownload;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String name = getIntent().getStringExtra("name");
        if (name != null) setTitle(name);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 6);
        root.setPadding(p, p, p, p);

        albumSpin = new Spinner(this);
        root.addView(albumSpin);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        status = Ui.text(this, "Yükleniyor…");
        bar.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        clearBtn = new Button(this);
        clearBtn.setText("Vazgeç");
        clearBtn.setAllCaps(false);
        clearBtn.setOnClickListener(v -> {
            selected.clear();
            adapter.notifyDataSetChanged();
            updateStatus();
        });
        bar.addView(clearBtn);
        dlBtn = new Button(this);
        dlBtn.setAllCaps(false);
        dlBtn.setOnClickListener(v -> downloadSelected());
        bar.addView(dlBtn);
        root.addView(bar);

        grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(Ui.dp(this, 105));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(Ui.dp(this, 3));
        grid.setVerticalSpacing(Ui.dp(this, 3));
        adapter = new CellAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, pos, id) -> {
            Item it = items.get(pos);
            if (!selected.isEmpty()) {
                toggle(it);
            } else {
                Intent i = new Intent(this, PreviewActivity.class);
                it.put(i);
                startActivity(i);
            }
        });
        grid.setOnItemLongClickListener((parent, view, pos, id) -> {
            toggle(items.get(pos));
            return true;
        });
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { }

            @Override
            public void onScroll(AbsListView v, int first, int visible, int count) {
                if (count > 0 && first + visible >= count - 40) loadMore();
            }
        });
        root.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        TextView hint = Ui.text(this, "Dokun: önizle  •  Basılı tut: seç (çoklu indirme)");
        hint.setTextSize(12);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint);

        setContentView(root);
        updateStatus();
        loadAlbums();
        reload();
    }

    private void loadAlbums() {
        new Thread(() -> {
            try {
                JSONArray a = new JSONArray(Net.text("/albums"));
                List<String> names = new ArrayList<>();
                List<String> ids = new ArrayList<>();
                int sum = 0;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    ids.add(o.getString("id"));
                    names.add(o.optString("name") + "  (" + o.optInt("count") + ")");
                    sum += o.optInt("count");
                }
                names.add(0, "Tüm fotoğraf ve videolar  (" + sum + ")");
                runOnUiThread(() -> {
                    albumIds.clear();
                    albumIds.addAll(ids);
                    albumSpin.setAdapter(new ArrayAdapter<>(this,
                            android.R.layout.simple_spinner_dropdown_item, names));
                    albumSpin.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                        @Override
                        public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                            String nb = pos == 0 ? null : albumIds.get(pos - 1);
                            if (nb == null ? bucket != null : !nb.equals(bucket)) {
                                bucket = nb;
                                reload();
                            }
                        }

                        @Override public void onNothingSelected(AdapterView<?> parent) { }
                    });
                });
            } catch (Exception ignored) {
            }
        }).start();
    }

    private void reload() {
        generation++;
        loading = false;
        items.clear();
        total = -1;
        adapter.notifyDataSetChanged();
        grid.setSelection(0);
        loadMore();
    }

    private void loadMore() {
        if (loading || (total >= 0 && items.size() >= total)) return;
        loading = true;
        final int off = items.size();
        final String bk = bucket;
        final int gen = generation;
        new Thread(() -> {
            try {
                String q = "/list?offset=" + off + "&limit=150" + (bk != null ? "&bucket=" + Net.enc(bk) : "");
                JSONObject r = new JSONObject(Net.text(q));
                JSONArray arr = r.getJSONArray("items");
                List<Item> got = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) got.add(Item.from(arr.getJSONObject(i)));
                int t = r.optInt("total");
                runOnUiThread(() -> {
                    if (gen != generation) return;
                    total = t;
                    items.addAll(got);
                    loading = false;
                    adapter.notifyDataSetChanged();
                    updateStatus();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (gen != generation) return;
                    loading = false;
                    status.setText("Hata: " + e.getMessage());
                });
            }
        }).start();
    }

    private void toggle(Item it) {
        if (!selected.remove(it.id)) selected.add(it.id);
        adapter.notifyDataSetChanged();
        updateStatus();
    }

    private void updateStatus() {
        if (selected.isEmpty()) {
            status.setText(total < 0 ? "Yükleniyor…" : items.size() + " / " + total + " öğe");
            dlBtn.setVisibility(View.GONE);
            clearBtn.setVisibility(View.GONE);
        } else {
            status.setText(selected.size() + " seçili");
            dlBtn.setText("İndir (" + selected.size() + ")");
            dlBtn.setVisibility(View.VISIBLE);
            clearBtn.setVisibility(View.VISIBLE);
        }
    }

    private void downloadSelected() {
        List<Item> list = new ArrayList<>();
        for (Item it : items) if (selected.contains(it.id)) list.add(it);
        if (list.isEmpty()) return;
        Runnable run = () -> {
            selected.clear();
            adapter.notifyDataSetChanged();
            dlBtn.setVisibility(View.GONE);
            clearBtn.setVisibility(View.GONE);
            Downloader.download(this, list, new Downloader.Listener() {
                @Override public void onProgress(String msg) { status.setText(msg); }

                @Override
                public void onDone(int ok, int fail, String err) {
                    String m = ok + " dosya indirildi (Resimler/Galeri, Filmler/Galeri)";
                    if (fail > 0) m += ", " + fail + " başarısız: " + err;
                    status.setText(m);
                    Ui.toast(GalleryActivity.this, m);
                }
            });
        };
        if (needsWritePerm()) {
            pendingDownload = run;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 2);
        } else {
            run.run();
        }
    }

    private boolean needsWritePerm() {
        return Build.VERSION.SDK_INT < 29
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (!needsWritePerm() && pendingDownload != null) pendingDownload.run();
        else Ui.toast(this, "Kaydetmek için depolama izni gerekli.");
        pendingDownload = null;
    }

    // ---------------------------------------------------------------- hücreler

    private class CellAdapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int pos) { return items.get(pos); }
        @Override public long getItemId(int pos) { return items.get(pos).id; }

        @Override
        public View getView(int pos, View cv, ViewGroup parent) {
            Cell cell = cv instanceof Cell ? (Cell) cv : new Cell(GalleryActivity.this);
            Item it = items.get(pos);
            cell.bind(it, selected.contains(it.id));
            return cell;
        }
    }

    private static class SquareImageView extends ImageView {
        SquareImageView(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int w, int h) {
            super.onMeasure(w, w);
        }
    }

    private static class Cell extends FrameLayout {
        final SquareImageView img;
        final TextView badge, check;

        Cell(Context c) {
            super(c);
            img = new SquareImageView(c);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackgroundColor(0xFFE0E0E0);
            addView(img, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            badge = new TextView(c);
            badge.setText("▶ video");
            badge.setTextColor(Color.WHITE);
            badge.setTextSize(12);
            badge.setShadowLayer(4, 0, 0, Color.BLACK);
            int p = Ui.dp(c, 4);
            badge.setPadding(p, p, p, p);
            addView(badge, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.START));

            check = new TextView(c);
            check.setText("✓");
            check.setTextSize(30);
            check.setTextColor(Color.WHITE);
            check.setGravity(Gravity.CENTER);
            check.setBackgroundColor(0x882E7D6B);
            addView(check, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }

        void bind(Item it, boolean sel) {
            ImageLoader.load(img, "/thumb?id=" + it.id + "&t=" + it.t + "&s=256");
            badge.setVisibility(it.isVideo() ? VISIBLE : GONE);
            check.setVisibility(sel ? VISIBLE : GONE);
        }
    }
}
