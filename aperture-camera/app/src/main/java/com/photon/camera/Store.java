package com.photon.camera;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.media.ExifInterface;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Saqlash. BURILISH KAFOLATI:
 *  - forceRotation >= 0  -> fizik burish (EXIF e'tiborsiz), har qanday qurilmada to'g'ri.
 *  - forceRotation = -1  -> EXIF o'qiladi va qayta ishlovda fizik qo'llanadi.
 *  - raw yo'l (ishlovsiz) -> baytlar as-is, EXIF saqlanadi.
 */
public final class Store {
    public static final String FOLDER = "Photon";
    public static final String[] STYLE_NAMES = {"STD", "MONO", "ILIQ", "SOVUQ", "VIN"};

    public static class Item {
        public Uri uri; public String name;
        public long date, duration, size; public boolean video;
    }

    public static String stamp(String prefix, String ext) {
        return prefix + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ext;
    }

    public static String duration(long ms) {
        long s = ms / 1000;
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    /** EXIF -> {degrees, flip} */
    private static int[] exif(byte[] data) {
        try {
            ExifInterface ex = new ExifInterface(new ByteArrayInputStream(data));
            int o = ex.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            switch (o) {
                case ExifInterface.ORIENTATION_ROTATE_90: return new int[]{90, 0};
                case ExifInterface.ORIENTATION_ROTATE_180: return new int[]{180, 0};
                case ExifInterface.ORIENTATION_ROTATE_270: return new int[]{270, 0};
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: return new int[]{0, 1};
                case ExifInterface.ORIENTATION_FLIP_VERTICAL: return new int[]{180, 1};
                case ExifInterface.ORIENTATION_TRANSPOSE: return new int[]{90, 1};
                case ExifInterface.ORIENTATION_TRANSVERSE: return new int[]{270, 1};
                default: return new int[]{0, 0};
            }
        } catch (Throwable t) { return new int[]{0, 0}; }
    }

    public static Uri saveJpeg(Context c, byte[] data, String name, boolean mirror,
                               int style, boolean stamp, int accent, int forceRotation) throws Exception {
        boolean need = mirror || style != 0 || stamp || forceRotation >= 0;
        Bitmap bmp = null;
        try {
            if (need) {
                bmp = BitmapFactory.decodeByteArray(data, 0, data.length);
                if (bmp == null) throw new IllegalStateException("Kadr dekodlanmadi");
                int rot; boolean flip;
                if (forceRotation >= 0) { rot = forceRotation; flip = false; }
                else { int[] e = exif(data); rot = e[0]; flip = e[1] != 0; }
                Matrix m = new Matrix();
                if (rot != 0) m.postRotate(rot);
                if (flip) m.postScale(-1, 1);
                if (mirror) m.postScale(-1, 1);
                if (rot != 0 || flip || mirror) {
                    Bitmap t = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                    if (t != bmp) bmp.recycle();
                    bmp = t;
                }
                if (style != 0) {
                    ColorMatrix cm = new ColorMatrix();
                    if (style == 1) cm.setSaturation(0f);
                    else if (style == 2) cm.set(new float[]{1.12f,0,0,0,8, 0,1.03f,0,0,2, 0,0,0.9f,0,0, 0,0,0,1,0});
                    else if (style == 3) cm.set(new float[]{0.92f,0,0,0,0, 0,1f,0,0,2, 0,0,1.14f,0,10, 0,0,0,1,0});
                    else { cm.setSaturation(0.6f);
                        cm.postConcat(new ColorMatrix(new float[]{1.1f,0,0,0,6, 0,1.02f,0,0,2, 0,0,0.88f,0,0, 0,0,0,1,0})); }
                    Bitmap s = Bitmap.createBitmap(bmp.getWidth(), bmp.getHeight(), Bitmap.Config.ARGB_8888);
                    Canvas cv = new Canvas(s);
                    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                    p.setColorFilter(new ColorMatrixColorFilter(cm));
                    cv.drawBitmap(bmp, 0, 0, p);
                    bmp.recycle(); bmp = s;
                }
                if (stamp) {
                    Bitmap s = bmp.copy(Bitmap.Config.ARGB_8888, true);
                    bmp.recycle(); bmp = s;
                    Canvas cv = new Canvas(bmp);
                    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                    p.setColor((0xCC << 24) | (accent & 0xFFFFFF));
                    p.setTextSize(bmp.getWidth() * 0.028f);
                    p.setTextAlign(Paint.Align.RIGHT);
                    cv.drawText(new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US).format(new Date()),
                            bmp.getWidth() * 0.965f, bmp.getHeight() * 0.965f, p);
                }
            }
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + FOLDER);
                cv.put(MediaStore.Images.Media.IS_PENDING, 1);
                Uri uri = c.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new IllegalStateException("MediaStore rad etdi");
                OutputStream os = c.getContentResolver().openOutputStream(uri);
                if (os == null) throw new IllegalStateException("Oqim ochilmadi");
                if (need) bmp.compress(Bitmap.CompressFormat.JPEG, 97, os);
                else os.write(data);
                os.flush(); os.close();
                cv.clear(); cv.put(MediaStore.Images.Media.IS_PENDING, 0);
                c.getContentResolver().update(uri, cv, null, null);
                return uri;
            }
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), FOLDER);
            dir.mkdirs();
            File f = new File(dir, name);
            FileOutputStream os = new FileOutputStream(f);
            if (need) bmp.compress(Bitmap.CompressFormat.JPEG, 97, os);
            else os.write(data);
            os.flush(); os.close();
            MediaScannerConnection.scanFile(c, new String[]{f.getAbsolutePath()}, new String[]{"image/jpeg"}, null);
            return Uri.fromFile(f);
        } finally {
            if (bmp != null) bmp.recycle();
        }
    }

    public static Uri insertVideo(Context c, String name) {
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.Video.Media.DISPLAY_NAME, name);
        cv.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        if (Build.VERSION.SDK_INT >= 29) {
            cv.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/" + FOLDER);
            cv.put(MediaStore.Video.Media.IS_PENDING, 1);
        }
        return c.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv);
    }

    public static void finalizeVideo(Context c, Uri uri) {
        if (Build.VERSION.SDK_INT >= 29 && uri != null) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Video.Media.IS_PENDING, 0);
            c.getContentResolver().update(uri, cv, null, null);
        }
    }

    public static ParcelFileDescriptor openFd(Context c, Uri uri) throws Exception {
        return c.getContentResolver().openFileDescriptor(uri, "rw");
    }

    public static File legacyVideoFile(String name) {
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), FOLDER);
        dir.mkdirs();
        return new File(dir, name);
    }

    public static void scanVideo(Context c, File f) {
        MediaScannerConnection.scanFile(c, new String[]{f.getAbsolutePath()}, new String[]{"video/mp4"}, null);
    }

    public static List<Item> query(Context c) {
        List<Item> out = new ArrayList<>();
        queryOne(c, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, out);
        queryOne(c, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, out);
        out.sort((a, b) -> Long.compare(b.date, a.date));
        return out;
    }

    private static void queryOne(Context c, Uri base, boolean video, List<Item> out) {
        String[] proj = video
                ? new String[]{MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.SIZE}
                : new String[]{MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.SIZE};
        String col = Build.VERSION.SDK_INT >= 29
                ? (video ? MediaStore.Video.Media.RELATIVE_PATH : MediaStore.Images.Media.RELATIVE_PATH)
                : (video ? MediaStore.Video.Media.DATA : MediaStore.Images.Media.DATA);
        try (Cursor cu = c.getContentResolver().query(base, proj, col + " LIKE ?",
                new String[]{"%" + FOLDER + "%"},
                (video ? MediaStore.Video.Media.DATE_ADDED : MediaStore.Images.Media.DATE_ADDED) + " DESC")) {
            if (cu == null) return;
            while (cu.moveToNext()) {
                Item it = new Item();
                it.uri = Uri.withAppendedPath(base, String.valueOf(cu.getLong(0)));
                it.name = cu.getString(1);
                it.date = cu.getLong(2);
                if (video) { it.duration = cu.getLong(3); it.size = cu.getLong(4); }
                else it.size = cu.getLong(3);
                it.video = video;
                out.add(it);
            }
        } catch (Throwable ignored) { }
    }

    @SuppressWarnings("deprecation")
    public static Bitmap thumb(Context c, Uri uri, boolean video, int req) {
        if (uri == null) return null;
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                Bitmap b = c.getContentResolver().loadThumbnail(uri, new android.util.Size(req, req), null);
                if (b != null) return b;
            } catch (Throwable ignored) { }
        }
        try {
            long id = Long.parseLong(uri.getLastPathSegment());
            Bitmap b = video
                    ? MediaStore.Video.Thumbnails.getThumbnail(c.getContentResolver(), id, MediaStore.Video.Thumbnails.MINI_KIND, null)
                    : MediaStore.Images.Thumbnails.getThumbnail(c.getContentResolver(), id, MediaStore.Images.Thumbnails.MINI_KIND, null);
            if (b != null) return b;
        } catch (Throwable ignored) { }
        if (!video) {
            InputStream in = null;
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                in = c.getContentResolver().openInputStream(uri);
                BitmapFactory.decodeStream(in, null, o);
                if (in != null) in.close();
                int sample = 1;
                while (o.outWidth / sample > req * 2 || o.outHeight / sample > req * 2) sample *= 2;
                in = c.getContentResolver().openInputStream(uri);
                o = new BitmapFactory.Options();
                o.inSampleSize = sample;
                return BitmapFactory.decodeStream(in, null, o);
            } catch (Throwable ignored) {
            } finally { if (in != null) try { in.close(); } catch (Throwable ignored) { } }
        }
        return null;
    }
}
