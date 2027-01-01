package net.drave.atrdiagnostics;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Takes a place or directions shared from Google Maps (or any map link opened with Daanvia) and hands it to the Daanvia
 * that is already open. Android starts a share's receiver inside the sharing app: the map itself used to open there as a
 * second copy, which knew nothing of the search or trip the rider had left to find the place.
 */
public final class ShareActivity extends Activity {
    /** What was shared, as text: handed to the map, or to the trip planner when that is open. */
    static final String SHARED = "shared";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String text = text(getIntent());
        if (text != null) startActivity(new Intent(this, TripPlannerActivity.waiting(this) ? TripPlannerActivity.class : HomeActivity.class).putExtra(SHARED, text)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
    private static String text(Intent i) {
        if (Intent.ACTION_VIEW.equals(i.getAction())) return i.getData() == null ? null : i.getData().toString();
        if (!Intent.ACTION_SEND.equals(i.getAction())) return null;
        CharSequence t = i.getCharSequenceExtra(Intent.EXTRA_TEXT); if (t == null) return null;
        String subject = i.getStringExtra(Intent.EXTRA_SUBJECT);
        return subject == null || t.toString().contains(subject) ? t.toString() : subject + "\n" + t;
    }
}
