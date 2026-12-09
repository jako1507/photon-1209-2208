package com.photon.camera;

import android.app.Activity;
import android.graphics.Rect;
import android.hardware.Camera;
import android.media.CamcorderProfile;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Dvigatel v4.
 * BURILISH: to'g'ri formulalar + override (fizik Store'da).
 * VIDEO: aniq holat mashinasi — stop yangi yozuv ochmaydi.
 * PIKSEL: picturePref MAX = sensor eng katta o'lchami.
 */
@SuppressWarnings("deprecation")
public final class Cam implements SurfaceHolder.Callback {

    public static final int V_IDLE = 0, V_STARTING = 1, V_REC = 2, V_PAUSED = 3, V_STOPPING = 4;

    public interface Cb {
        void onPhoto(Uri uri);
        void onVideo(Uri uri, long ms);
        void onError(String msg);
        void onFocus(boolean ok);
        void onReady(List<Float> zooms);
        void onLayout(Rect preview);
        void onHistogram(int[] bins);
        void onVideoState(int state);
    }

    private final Activity act;
    private final Cb cb;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private SurfaceView sv;
    private SurfaceHolder holder;
    private Camera cam;
    private int camId = 0;
    private Camera.Size pSize, picSize;
    private boolean surfaceReady, openWanted;
    private int dispRot = 90;
    private final Rect previewRect = new Rect();

    public int aspect = 0;          // 0 4:3, 1 16:9, 2 FULL
    public int mode = 2;
    public int flashIdx = 0;
    public int style = 0;
    public boolean stamp = false, mirror = true;
    public int accent = 0xFFF2C14E;
    public int photoOverride = -1;  // -1 avto
    public int videoOverride = -1;
    public int picturePref = 0;     // 0 MAX, 1 4:3, 2 16:9
    public int videoQuality = CamcorderProfile.QUALITY_1080P;
    public String effect = "none";
    public boolean histogramOn = false;

    private MediaRecorder mr;
    private ParcelFileDescriptor pfd;
    private Uri pendingUri;
    private File legacyFile;
    private long recStart, pausedAccum, pauseStart;
    public int videoState = V_IDLE;

    private int evIdx, wbIdx, isoIdx, zoomIdx;

    private static final String[] FLASH = {
            Camera.Parameters.FLASH_MODE_OFF, Camera.Parameters.FLASH_MODE_ON,
            Camera.Parameters.FLASH_MODE_AUTO, Camera.Parameters.FLASH_MODE_TORCH};

    public Cam(Activity a, Cb c) { act = a; cb = c; }

    public void attach(SurfaceView v) { sv = v; holder = v.getHolder(); holder.addCallback(this); }
    public static int count() { return Camera.getNumberOfCameras(); }

    public boolean isFront() {
        Camera.CameraInfo i = new Camera.CameraInfo();
        Camera.getCameraInfo(camId, i);
        return i.facing == Camera.CameraInfo.CAMERA_FACING_FRONT;
    }
    public int camIndex() { return camId; }

    public void start() { openWanted = true; if (surfaceReady) open(); }
    public void stop() { openWanted = false; release(); }
    public void destroy() { stop(); io.shutdown(); }

    public void nextCamera() {
        int n = count();
        if (n < 2) { cb.onError("Boshqa kamera yo'q"); return; }
        boolean was = openWanted;
        release();
        camId = (camId + 1) % n;
        openWanted = was;
        if (was && surfaceReady) open();
    }

    public void setAspect(int a) {
        if (a == aspect) return;
        boolean reopen = (a == 1) != (aspect == 1);
        aspect = a;
        if (cam != null && reopen) { release(); if (surfaceReady) open(); }
        else layout();
    }

    public void setPicturePref(int p) {
        if (p == picturePref) return;
        picturePref = p;
        if (cam != null) { release(); if (surfaceReady) open(); }
    }

    public void setHistogram(boolean on) {
        histogramOn = on;
        if (cam == null) return;
        try {
            if (on) setupHist();
            else cam.setPreviewCallbackWithBuffer(null);
        } catch (Throwable ignored) { }
    }

    public void setEffect(String e) {
        effect = e;
        Camera.Parameters p = params();
        if (p == null) return;
        List<String> sup = p.getSupportedColorEffects();
        if (sup != null && sup.contains(e)) { p.setColorEffect(e); setParams(p); }
    }

    public List<String> effects() {
        Camera.Parameters p = params();
        List<String> l = p == null ? null : p.getSupportedColorEffects();
        return l == null ? new ArrayList<>() : l;
    }

    public String picInfo() {
        if (picSize == null) return "—";
        double mp = picSize.width * (double) picSize.height / 1e6;
        return picSize.width + "×" + picSize.height + " · " + String.format(java.util.Locale.US, "%.1f MP", mp);
    }

    public List<Integer> videoQualities() {
        List<Integer> out = new ArrayList<>();
        int[] qs = {CamcorderProfile.QUALITY_2160P, CamcorderProfile.QUALITY_1080P,
                CamcorderProfile.QUALITY_720P, CamcorderProfile.QUALITY_480P};
        for (int q : qs) if (CamcorderProfile.hasProfile(camId, q)) out.add(q);
        return out;
    }

    /* ---- Surface ---- */
    @Override public void surfaceCreated(SurfaceHolder h) { surfaceReady = true; if (openWanted) open(); }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {
        if (cam == null && openWanted) open(); else layout();
    }
    @Override public void surfaceDestroyed(SurfaceHolder h) { surfaceReady = false; release(); }

    private int screenDeg() {
        int r = act.getWindowManager().getDefaultDisplay().getRotation();
        switch (r) {
            case Surface.ROTATION_90: return 90;
            case Surface.ROTATION_180: return 180;
            case Surface.ROTATION_270: return 270;
            default: return 0;
        }
    }

    private Camera.CameraInfo info() {
        Camera.CameraInfo i = new Camera.CameraInfo();
        Camera.getCameraInfo(camId, i);
        return i;
    }

    /** TO'G'RI formula: orqa (orient-deg+360)%360, old (orient+deg)%360. */
    private int jpegRot() {
        if (photoOverride >= 0) return photoOverride;
        Camera.CameraInfo i = info();
        int deg = screenDeg();
        return i.facing == Camera.CameraInfo.CAMERA_FACING_FRONT
                ? (i.orientation + deg) % 360
                : (i.orientation - deg + 360) % 360;
    }

    private int videoHint() {
        if (videoOverride >= 0) return videoOverride;
        Camera.CameraInfo i = info();
        int deg = screenDeg();
        return i.facing == Camera.CameraInfo.CAMERA_FACING_FRONT
                ? (i.orientation + deg) % 360
                : (i.orientation - deg + 360) % 360;
    }

    private void open() {
        if (cam != null || !surfaceReady || sv == null) return;
        try { cam = Camera.open(camId); }
        catch (Throwable t) { cam = null; cb.onError("Kamera ochilmadi: " + t.getMessage()); return; }
        try {
            Camera.CameraInfo i = info();
            int deg = screenDeg();
            dispRot = i.facing == Camera.CameraInfo.CAMERA_FACING_FRONT
                    ? (360 - ((i.orientation + deg) % 360)) % 360
                    : (i.orientation - deg + 360) % 360;
            cam.setDisplayOrientation(dispRot);

            Camera.Parameters p = cam.getParameters();
            pSize = choosePreview(p);
            if (pSize != null) p.setPreviewSize(pSize.width, pSize.height);
            picSize = choosePicture(p);
            if (picSize != null) p.setPictureSize(picSize.width, picSize.height);

            List<String> fm = p.getSupportedFocusModes();
            if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            else if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_AUTO))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);

            p.setJpegQuality(97);
            if (p.isAutoExposureLockSupported()) p.setAutoExposureLock(false);
            applyScene(p);
            applyFlash(p);
            List<String> ef = p.getSupportedColorEffects();
            if (ef != null && ef.contains(effect)) p.setColorEffect(effect);
            cam.setParameters(p);
            cam.setPreviewDisplay(holder);
            cam.startPreview();
            if (histogramOn) setupHist();
            layout();
            cb.onReady(zoomStops());
        } catch (Throwable t) {
            release();
            cb.onError("Kamera sozlash: " + t.getMessage());
        }
    }

    private Camera.Size choosePreview(Camera.Parameters p) {
        List<Camera.Size> list = p.getSupportedPreviewSizes();
        if (list == null || list.isEmpty()) return null;
        double target = aspect == 1 ? 16.0 / 9.0 : 4.0 / 3.0;
        Camera.Size best = null; double bs = Double.MAX_VALUE;
        for (Camera.Size s : list) {
            double score = Math.abs((double) s.width / s.height - target) * 1000 + Math.abs(s.width - 1920) / 100.0;
            if (score < bs) { bs = score; best = s; }
        }
        return best;
    }

    /** MAX = eng katta; yoki nisbat bo'yicha eng katta. */
    private Camera.Size choosePicture(Camera.Parameters p) {
        List<Camera.Size> list = p.getSupportedPictureSizes();
        if (list == null || list.isEmpty()) return null;
        Camera.Size best = null;
        for (Camera.Size s : list) {
            if (picturePref == 1 && Math.abs((double) s.width / s.height - 4.0 / 3.0) > 0.03) continue;
            if (picturePref == 2 && Math.abs((double) s.width / s.height - 16.0 / 9.0) > 0.03) continue;
            if (best == null || (long) s.width * s.height > (long) best.width * best.height) best = s;
        }
        if (best == null)
            for (Camera.Size s : list)
                if (best == null || (long) s.width * s.height > (long) best.width * best.height) best = s;
        return best;
    }

    public void layout() {
        if (sv == null || pSize == null) return;
        ViewGroup parent = (ViewGroup) sv.getParent();
        if (parent == null) return;
        int cw = parent.getWidth(), ch = parent.getHeight();
        if (cw == 0 || ch == 0) { sv.post(this::layout); return; }
        boolean swap = dispRot == 90 || dispRot == 270;
        float aw = swap ? pSize.height : pSize.width;
        float ah = swap ? pSize.width : pSize.height;
        float pa = aw / ah;
        int tw, th;
        if (aspect == 2) {
            if ((float) cw / ch < pa) { th = ch; tw = Math.round(ch * pa); }
            else { tw = cw; th = Math.round(cw / pa); }
        } else {
            if ((float) cw / ch > pa) { th = ch; tw = Math.round(ch * pa); }
            else { tw = cw; th = Math.round(cw / pa); }
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) sv.getLayoutParams();
        if (lp == null) lp = new FrameLayout.LayoutParams(tw, th);
        if (lp.width != tw || lp.height != th || lp.gravity != Gravity.CENTER) {
            lp.width = tw; lp.height = th; lp.gravity = Gravity.CENTER;
            sv.setLayoutParams(lp);
        }
        previewRect.set((cw - tw) / 2, (ch - th) / 2, (cw + tw) / 2, (ch + th) / 2);
        cb.onLayout(previewRect);
    }

    public Rect previewRect() { return previewRect; }

    public void release() {
        stopVideoInternal(false);
        if (cam != null) {
            try { cam.setPreviewCallbackWithBuffer(null); } catch (Throwable ignored) { }
            try { cam.stopPreview(); } catch (Throwable ignored) { }
            try { cam.release(); } catch (Throwable ignored) { }
            cam = null;
        }
    }

    private void restartPreview() { if (cam != null) try { cam.startPreview(); } catch (Throwable ignored) { } }
    private Camera.Parameters params() { try { return cam != null ? cam.getParameters() : null; } catch (Throwable t) { return null; } }
    private void setParams(Camera.Parameters p) { try { if (cam != null && p != null) cam.setParameters(p); } catch (Throwable t) { cb.onError("Parametr: " + t.getMessage()); } }

    /* ---- gistogramma ---- */
    private void setupHist() {
        if (cam == null || pSize == null) return;
        int len = pSize.width * pSize.height * 3 / 2;
        cam.addCallbackBuffer(new byte[len]);
        cam.setPreviewCallbackWithBuffer((data, c) -> {
            if (data != null && histogramOn && videoState == V_IDLE && pSize != null) {
                int[] bins = new int[64];
                int n = pSize.width * pSize.height;
                for (int i = 0; i < n && i < data.length; i += 8) bins[(data[i] & 0xFF) >> 2]++;
                final int[] hb = bins;
                ui.post(() -> cb.onHistogram(hb));
            }
            try { if (cam != null) cam.addCallbackBuffer(data); } catch (Throwable ignored) { }
        });
    }

    /* ---- zoom ---- */
    public List<Float> zoomStops() {
        List<Float> out = new ArrayList<>();
        out.add(1f);
        Camera.Parameters p = params();
        if (p != null && p.isZoomSupported()) {
            List<Integer> zr = p.getZoomRatios();
            if (zr != null && !zr.isEmpty()) {
                int max = zr.get(zr.size() - 1);
                if (max >= 200) out.add(2f);
                if (max >= 500) out.add(5f);
                if (max > 500) out.add(max / 100f);
            }
        }
        return out;
    }

    public float zoomRatio() {
        Camera.Parameters p = params();
        if (p == null || !p.isZoomSupported()) return 1f;
        List<Integer> zr = p.getZoomRatios();
        if (zr == null || zr.isEmpty()) return 1f;
        return zr.get(Math.max(0, Math.min(zr.size() - 1, zoomIdx))) / 100f;
    }

    public float maxZoomRatio() {
        Camera.Parameters p = params();
        if (p == null || !p.isZoomSupported()) return 1f;
        List<Integer> zr = p.getZoomRatios();
        if (zr == null || zr.isEmpty()) return 1f;
        return zr.get(zr.size() - 1) / 100f;
    }

    public void setZoomRatio(float r) {
        if (videoState != V_IDLE) return;
        Camera.Parameters p = params();
        if (p == null || !p.isZoomSupported()) return;
        List<Integer> zr = p.getZoomRatios();
        if (zr == null || zr.isEmpty()) return;
        int want = Math.round(Math.max(1f, Math.min(maxZoomRatio(), r)) * 100);
        int idx = 0, diff = Integer.MAX_VALUE;
        for (int i = 0; i < zr.size(); i++) {
            int d = Math.abs(zr.get(i) - want);
            if (d < diff) { diff = d; idx = i; }
        }
        zoomIdx = idx;
        p.setZoom(idx);
        setParams(p);
    }

    public void setZoom(float ratio) { setZoomRatio(ratio); }
    public int zoomMaxIdx() { Camera.Parameters p = params(); return p != null && p.isZoomSupported() ? p.getMaxZoom() : 0; }
    public int zoomIdx() { return zoomIdx; }
    public void setZoomIdx(int i) {
        Camera.Parameters p = params();
        if (p == null || !p.isZoomSupported()) return;
        zoomIdx = Math.max(0, Math.min(p.getMaxZoom(), i));
        p.setZoom(zoomIdx); setParams(p);
    }
    public float zoomRatioAt(int i) {
        Camera.Parameters p = params();
        if (p == null || !p.isZoomSupported()) return 1f;
        List<Integer> zr = p.getZoomRatios();
        if (zr == null || zr.isEmpty()) return 1f;
        return zr.get(Math.max(0, Math.min(zr.size() - 1, i))) / 100f;
    }

    /* ---- fokus / EV ---- */
    public void tapFocus(float x, float y) {
        if (cam == null || videoState != V_IDLE || previewRect.isEmpty()) return;
        Camera.Parameters p = params();
        if (p == null) return;
        try {
            float nx = (x - previewRect.left) / (float) previewRect.width();
            float ny = (y - previewRect.top) / (float) previewRect.height();
            float sx, sy;
            if (dispRot == 90) { sx = ny; sy = 1 - nx; }
            else if (dispRot == 270) { sx = 1 - ny; sy = nx; }
            else if (dispRot == 180) { sx = 1 - nx; sy = 1 - ny; }
            else { sx = nx; sy = ny; }
            int cx = (int) (sx * 2000 - 1000), cy = (int) (sy * 2000 - 1000);
            if (p.getMaxNumFocusAreas() > 0) {
                Rect r = new Rect(Math.max(-1000, cx - 130), Math.max(-1000, cy - 130),
                        Math.min(1000, cx + 130), Math.min(1000, cy + 130));
                List<Camera.Area> areas = new ArrayList<>();
                areas.add(new Camera.Area(r, 1000));
                p.setFocusAreas(areas);
                if (p.getMaxNumMeteringAreas() > 0) p.setMeteringAreas(areas);
                setParams(p);
            }
            cam.cancelAutoFocus();
            cam.autoFocus((ok, c) -> ui.post(() -> cb.onFocus(ok)));
        } catch (Throwable ignored) { }
    }

    public void setEvNorm(float norm) {
        Camera.Parameters p = params();
        if (p == null) return;
        int min = p.getMinExposureCompensation(), max = p.getMaxExposureCompensation();
        if (min == 0 && max == 0) return;
        evIdx = Math.max(min, Math.min(max, Math.round(norm * Math.max(Math.abs(min), max))));
        p.setExposureCompensation(evIdx); setParams(p);
    }
    public int evMax() { Camera.Parameters p = params(); return p == null ? 0 : Math.max(Math.abs(p.getMinExposureCompensation()), p.getMaxExposureCompensation()); }
    public int evIdx() { return evIdx; }
    public void setEvIdx(int i) {
        Camera.Parameters p = params();
        if (p == null) return;
        evIdx = Math.max(p.getMinExposureCompensation(), Math.min(p.getMaxExposureCompensation(), i));
        p.setExposureCompensation(evIdx); setParams(p);
    }

    /* ---- flash / scene ---- */
    public int cycleFlash() {
        Camera.Parameters p = params();
        List<String> sup = p == null ? null : p.getSupportedFlashModes();
        for (int k = 0; k < 4; k++) { flashIdx = (flashIdx + 1) % 4; if (sup == null || sup.contains(FLASH[flashIdx])) break; }
        if (p != null) { applyFlash(p); setParams(p); }
        return flashIdx;
    }
    private void applyFlash(Camera.Parameters p) {
        List<String> sup = p.getSupportedFlashModes();
        if (sup != null && sup.contains(FLASH[flashIdx])) p.setFlashMode(FLASH[flashIdx]);
    }
    public int flashIdx() { return flashIdx; }
    public void applyMode() { Camera.Parameters p = params(); if (p == null) return; applyScene(p); setParams(p); }
    private void applyScene(Camera.Parameters p) {
        List<String> sc = p.getSupportedSceneModes();
        if (sc == null) return;
        String want = Camera.Parameters.SCENE_MODE_AUTO;
        if (mode == 0 && sc.contains(Camera.Parameters.SCENE_MODE_NIGHT)) want = Camera.Parameters.SCENE_MODE_NIGHT;
        else if (mode == 1 && sc.contains(Camera.Parameters.SCENE_MODE_PORTRAIT)) want = Camera.Parameters.SCENE_MODE_PORTRAIT;
        else if (mode == 4 && sc.contains(Camera.Parameters.SCENE_MODE_HDR)) want = Camera.Parameters.SCENE_MODE_HDR;
        if (sc.contains(want)) p.setSceneMode(want);
    }

    /* ---- WB / ISO ---- */
    public List<String> wbList() { Camera.Parameters p = params(); List<String> l = p == null ? null : p.getSupportedWhiteBalance(); return l == null ? new ArrayList<>() : l; }
    public void setWbIdx(int i) { List<String> l = wbList(); if (l.isEmpty()) return; wbIdx = Math.max(0, Math.min(l.size() - 1, i)); Camera.Parameters p = params(); if (p != null) { p.setWhiteBalance(l.get(wbIdx)); setParams(p); } }
    public int wbIdx() { return wbIdx; }
    public List<String> isoList() {
        List<String> out = new ArrayList<>();
        Camera.Parameters p = params();
        if (p == null) return out;
        String v = p.get("iso-values");
        if (v == null) v = p.get("iso-mode-values");
        if (v != null) for (String s : v.split(",")) out.add(s.trim());
        return out;
    }
    public void setIsoIdx(int i) { List<String> l = isoList(); if (l.isEmpty()) return; isoIdx = Math.max(0, Math.min(l.size() - 1, i)); Camera.Parameters p = params(); if (p != null) { p.set("iso", l.get(isoIdx)); setParams(p); } }
    public int isoIdx() { return isoIdx; }

    /* ---- surat ---- */
    public void takePhoto() {
        if (cam == null || videoState != V_IDLE) { cb.onError("Kamera band"); return; }
        try {
            Camera.Parameters p = cam.getParameters();
            p.setRotation(jpegRot());
            cam.setParameters(p);
            final boolean mir = isFront() && mirror;
            final int st = style; final boolean stmp = stamp; final int acc = accent;
            final int force = photoOverride;
            cam.takePicture(null, null, (data, camera) -> {
                restartPreview();
                io.execute(() -> {
                    Uri uri = null; String err = null;
                    try { uri = Store.saveJpeg(act, data, Store.stamp("IMG_", ".jpg"), mir, st, stmp, acc, force); }
                    catch (Throwable t) { err = String.valueOf(t.getMessage()); }
                    final Uri u = uri; final String e = err;
                    ui.post(() -> { if (u != null) cb.onPhoto(u); else cb.onError("Saqlash: " + e); });
                });
            });
        } catch (Throwable t) { cb.onError("Surat: " + t.getMessage()); restartPreview(); }
    }

    /* ---- video: holat mashinasi ---- */
    public long elapsed() {
        if (videoState == V_IDLE || videoState == V_STARTING) return 0;
        long now = System.currentTimeMillis();
        long base = videoState == V_PAUSED ? pauseStart : now;
        return Math.max(0, base - recStart - pausedAccum);
    }

    public boolean startVideo(boolean audio) {
        if (videoState != V_IDLE || cam == null) { cb.onError("Video band yoki kamera yo'q"); return false; }
        videoState = V_STARTING;
        ui.post(() -> cb.onVideoState(videoState));
        String name = Store.stamp("VID_", ".mp4");
        try {
            cam.unlock();
            mr = new MediaRecorder();
            mr.setCamera(cam);
            if (audio) mr.setAudioSource(MediaRecorder.AudioSource.MIC);
            mr.setVideoSource(MediaRecorder.VideoSource.CAMERA);
            CamcorderProfile prof = pickProfile();
            if (prof == null) throw new IllegalStateException("Video profil yo'q");
            if (!audio) {
                prof.fileFormat = MediaRecorder.OutputFormat.MPEG_4;
                prof.videoCodec = MediaRecorder.VideoEncoder.H264;
                prof.audioCodec = 0; prof.audioBitRate = 0; prof.audioChannels = 0; prof.audioSampleRate = 0;
            }
            mr.setProfile(prof);
            mr.setOrientationHint(videoHint());
            mr.setPreviewDisplay(holder.getSurface());
            if (Build.VERSION.SDK_INT >= 29) {
                pendingUri = Store.insertVideo(act, name);
                if (pendingUri == null) throw new IllegalStateException("MediaStore rad etdi");
                pfd = Store.openFd(act, pendingUri);
                mr.setOutputFile(pfd.getFileDescriptor());
                legacyFile = null;
            } else {
                legacyFile = Store.legacyVideoFile(name);
                pendingUri = null;
                mr.setOutputFile(legacyFile.getAbsolutePath());
            }
            mr.prepare();
            mr.start();
            recStart = System.currentTimeMillis();
            pausedAccum = 0; pauseStart = 0;
            videoState = V_REC;
            ui.post(() -> cb.onVideoState(videoState));
            return true;
        } catch (Throwable t) {
            stopVideoInternal(false);
            cb.onError("Video: " + t.getMessage());
            return false;
        }
    }

    private CamcorderProfile pickProfile() {
        int[] chain = {videoQuality, CamcorderProfile.QUALITY_1080P, CamcorderProfile.QUALITY_720P,
                CamcorderProfile.QUALITY_480P, CamcorderProfile.QUALITY_HIGH, CamcorderProfile.QUALITY_LOW};
        for (int q : chain) if (CamcorderProfile.hasProfile(camId, q)) return CamcorderProfile.get(camId, q);
        return null;
    }

    public void pauseVideo() {
        if (videoState != V_REC || mr == null) return;
        try { mr.pause(); pauseStart = System.currentTimeMillis(); videoState = V_PAUSED;
            ui.post(() -> cb.onVideoState(videoState)); }
        catch (Throwable t) { cb.onError("Pauza: " + t.getMessage()); }
    }

    public void resumeVideo() {
        if (videoState != V_PAUSED || mr == null) return;
        try { mr.resume(); pausedAccum += System.currentTimeMillis() - pauseStart; videoState = V_REC;
            ui.post(() -> cb.onVideoState(videoState)); }
        catch (Throwable t) { cb.onError("Davom: " + t.getMessage()); }
    }

    public void stopVideo() {
        if (videoState != V_REC && videoState != V_PAUSED) return;
        videoState = V_STOPPING;
        ui.post(() -> cb.onVideoState(videoState));
        stopVideoInternal(true);
    }

    private void stopVideoInternal(boolean report) {
        if (mr == null && videoState == V_IDLE) { closeFd(); return; }
        long dur = elapsed();
        boolean ok = true; String err = null;
        if (mr != null) {
            try { if (videoState == V_PAUSED) mr.resume(); } catch (Throwable ignored) { }
            try { mr.stop(); } catch (Throwable t) { ok = false; err = String.valueOf(t.getMessage()); }
            try { mr.release(); } catch (Throwable ignored) { }
            mr = null;
        }
        closeFd();
        if (cam != null) { try { cam.lock(); } catch (Throwable ignored) { } restartPreview(); }
        Uri result = null;
        if (ok) {
            if (pendingUri != null) { Store.finalizeVideo(act, pendingUri); result = pendingUri; }
            else if (legacyFile != null) { Store.scanVideo(act, legacyFile); result = Uri.fromFile(legacyFile); }
        } else if (pendingUri != null) {
            try { act.getContentResolver().delete(pendingUri, null, null); } catch (Throwable ignored) { }
        }
        pendingUri = null; legacyFile = null;
        videoState = V_IDLE;
        final int st = videoState;
        ui.post(() -> cb.onVideoState(st));
        if (report) {
            final Uri u = result; final long d = dur; final String e = err;
            ui.post(() -> { if (u != null) cb.onVideo(u, d); else cb.onError("Video to'xtadi: " + e); });
        }
    }

    private void closeFd() { if (pfd != null) { try { pfd.close(); } catch (Throwable ignored) { } pfd = null; } }
}
