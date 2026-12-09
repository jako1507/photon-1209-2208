package com.photon.camera;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GalleryActivity extends Activity {
    private final List<Store.Item> items = new ArrayList<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private BaseAdapter adapter;
    private TextView count, empty;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#05070A"));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(6), dp(16), dp(6));
        ImageButton back = new ImageButton(this);
        back.setImageResource(R.drawable.ic_back); back.setBackgroundColor(0);
        back.setPadding(dp(10), dp(10), dp(10), dp(10));
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView title = new TextView(this);
        title.setText(getString(R.string.gallery)); title.setTextColor(Color.WHITE); title.setTextSize(17);
        title.setPadding(dp(6), 0, 0, 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        count = new TextView(this); count.setTextColor(Color.parseColor("#98A1AA")); count.setTextSize(12);
        bar.addView(count);
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        GridView grid = new GridView(this);
        grid.setNumColumns(3); grid.setPadding(dp(3), dp(3), dp(3), dp(3));
        adapter = new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int i) { return items.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View cv, ViewGroup parent) {
                FrameLayout cell; ImageView img; TextView badge;
                if (cv instanceof FrameLayout) { cell = (FrameLayout) cv; img = (ImageView) cell.getChildAt(0); badge = (TextView) cell.getChildAt(1); }
                else {
                    cell = new FrameLayout(GalleryActivity.this);
                    cell.setLayoutParams(new GridView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(128)));
                    cell.setPadding(dp(3), dp(3), dp(3), dp(3));
                    img = new ImageView(GalleryActivity.this);
                    img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    img.setBackgroundColor(Color.parseColor("#141A20"));
                    cell.addView(img, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    badge = new TextView(GalleryActivity.this);
                    badge.setTextColor(Color.WHITE); badge.setTextSize(10);
                    badge.setBackgroundResource(R.drawable.bg_rec);
                    badge.setPadding(dp(6), dp(1), dp(6), dp(1));
                    FrameLayout.LayoutParams bl2 = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    bl2.gravity = Gravity.BOTTOM | Gravity.END; bl2.bottomMargin = dp(8); bl2.rightMargin = dp(8);
                    cell.addView(badge, bl2);
                }
                Store.Item it = items.get(i);
                badge.setVisibility(it.video ? View.VISIBLE : View.GONE);
                if (it.video) badge.setText(Store.duration(it.duration));
                img.setImageDrawable(null); img.setTag(it.uri);
                io.execute(() -> {
                    final Bitmap bm = Store.thumb(GalleryActivity.this, it.uri, it.video, 320);
                    ui.post(() -> { if (bm != null && it.uri.equals(img.getTag())) img.setImageBitmap(bm); });
                });
                cell.setOnClickListener(v -> open(it));
                cell.setOnLongClickListener(v -> { actions(it); return true; });
                return cell;
            }
        };
        grid.setAdapter(adapter);
        root.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        empty = new TextView(this);
        empty.setText(getString(R.string.empty_gallery));
        empty.setTextColor(Color.parseColor("#98A1AA")); empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, dp(40), 0, dp(40)); empty.setVisibility(View.GONE);
        root.addView(empty);
        setContentView(root);
        load();
    }

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private void load() {
        io.execute(() -> {
            final List<Store.Item> list = Store.query(this);
            ui.post(() -> {
                items.clear(); items.addAll(list);
                adapter.notifyDataSetChanged();
                count.setText(items.size() + " ta");
                empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
            });
        });
    }

    private void open(Store.Item it) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(it.uri, it.video ? "video/mp4" : "image/jpeg");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(i); } catch (Throwable t) { toast("Ochadigan ilova yo'q"); }
    }

    private void actions(Store.Item it) {
        new AlertDialog.Builder(this)
                .setTitle(it.name)
                .setItems(new String[]{getString(R.string.share), getString(R.string.info), getString(R.string.delete)},
                        (d, w) -> { if (w == 0) share(it); else if (w == 1) info(it); else delete(it); })
                .show();
    }

    private void info(Store.Item it) {
        String date = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.US).format(new Date(it.date * 1000));
        String msg = "Nomi: " + it.name + "\nSana: " + date + "\nHajm: " + String.format(Locale.US, "%.1f MB", it.size / 1048576.0)
                + (it.video ? "\nDavomiylik: " + Store.duration(it.duration) : "");
        new AlertDialog.Builder(this).setTitle(getString(R.string.info)).setMessage(msg).setPositiveButton("OK", null).show();
    }

    private void share(Store.Item it) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType(it.video ? "video/mp4" : "image/jpeg");
        i.putExtra(Intent.EXTRA_STREAM, it.uri);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, getString(R.string.share)));
    }

    private void delete(Store.Item it) {
        try {
            int n = getContentResolver().delete(it.uri, null, null);
            if (n > 0) { toast("O'chirildi"); load(); } else toast("O'chirib bo'lmadi");
        } catch (SecurityException e) { toast("Tizim ruxsat so'rayapti — Galereyadan o'chiring"); }
        catch (Throwable t) { toast("Xato: " + t.getMessage()); }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
    @Override protected void onDestroy() { io.shutdown(); super.onDestroy(); }
}
