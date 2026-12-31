package net.drave.atrdiagnostics;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Whether the rider uses a bike display at all: asked on the first screen (SetupActivity), changed in Settings › Bike.
 * Off, Daanvia is navigation on the phone alone: it never looks for a bike, never asks for Wi-Fi or Nearby devices, and
 * hides the bike buttons. The saved bike is kept, so turning it back on needs no new QR scan. Until the rider chooses,
 * it is on only for those who already have a bike saved.
 */
final class BikeUse {
    private BikeUse() {}
    static boolean on(Context c) {
        SharedPreferences p = c.getSharedPreferences("ui", 0);
        return p.contains("use_bike") ? p.getBoolean("use_bike", false) : SetupActivity.bikeSaved(c);
    }
    /** Turning it off also ends a search or a live display, so nothing keeps running for a bike the rider doesn't use. */
    static void set(Context c, boolean on) {
        c.getSharedPreferences("ui", 0).edit().putBoolean("use_bike", on).apply();
        DashboardLink link = DashboardLink.existing(); if (link == null) return;
        if (on) link.allowAuto(); else if (link.searching() || link.serviceActive() || StreamService.navigationActive || StreamService.mirroring) link.stop();
    }
    /** There is a bike to connect to: one is saved, and the rider uses it. */
    static boolean ready(Context c) { return on(c) && SetupActivity.bikeSaved(c); }
}
