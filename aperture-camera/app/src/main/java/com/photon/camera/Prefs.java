package com.photon.camera;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    private final SharedPreferences p;
    public Prefs(Context c) { p = c.getSharedPreferences("aperture", Context.MODE_PRIVATE); }
    public int getInt(String k, int d) { return p.getInt(k, d); }
    public boolean getBool(String k, boolean d) { return p.getBoolean(k, d); }
    public void put(String k, int v) { p.edit().putInt(k, v).apply(); }
    public void put(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }
    public static final String MODE="mode", ASPECT="aspect", GRID="grid", LEVEL="level",
            MIRROR="mirror", STAMP="stamp", BURST="burst", TIMER="timer", STYLE="style",
            HIST="hist", AUDIO="audio", PICPREF="picpref", VIDQ="vidq",
            PROT="prot", VROT="vrot", EFFECT="effect";
}
