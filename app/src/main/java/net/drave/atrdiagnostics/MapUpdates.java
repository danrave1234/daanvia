package net.drave.atrdiagnostics;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.net.ConnectivityManager;
import android.util.SparseArray;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Keeps downloaded areas on the newest maps by itself: the rider sets nothing up and taps nothing. Android runs it on
 * Wi-Fi (or any connection the phone counts as free), with enough battery and storage, also while Daanvia is closed.
 * Every area is updated in one pass. An installed map stays in use until its replacement is complete, and through a ride.
 * On mobile data the home screen offers the update instead (HomeActivity.checkMapUpdates).
 */
public final class MapUpdates extends JobService {
    private static final int DAILY = 1, NOW = 2;
    private static final long DAY_MS = 24 * 3600_000L, RETRY_MS = 3600_000L;
    /** Looks for new maps once a day. Android forgets this when the phone restarts or closes the app by force: set again when Daanvia opens, or when Android reconnects RideNotifications. */
    static void daily(Context c) {
        JobScheduler jobs = c.getSystemService(JobScheduler.class);
        if (jobs.getPendingJob(DAILY) == null) jobs.schedule(job(c, DAILY).setPeriodic(DAY_MS).build());  // scheduling it again would restart the day
    }
    /** Looks for new maps right away, or as soon as the phone is on Wi-Fi. */
    static void soon(Context c) { c.getSystemService(JobScheduler.class).schedule(job(c, NOW).build()); }
    private static JobInfo.Builder job(Context c, int id) {
        return new JobInfo.Builder(id, new ComponentName(c, MapUpdates.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            .setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).setBackoffCriteria(RETRY_MS, JobInfo.BACKOFF_POLICY_EXPONENTIAL);
    }
    /** The connection in use may cost the rider: mobile data, or a phone's hotspot. */
    static boolean metered(Context c) { return c.getSystemService(ConnectivityManager.class).isActiveNetworkMetered(); }

    /** One stop flag per running job: Android may run the daily job and the other one together. Main thread. */
    private final SparseArray<AtomicBoolean> stops = new SparseArray<>();
    @Override public boolean onStartJob(JobParameters params) {
        AtomicBoolean stop = new AtomicBoolean(); stops.put(params.getJobId(), stop);
        new Thread(() -> { boolean again = update(this, stop); if (!stop.get()) jobFinished(params, again); }, "daanvia-map-updates").start();
        return true;
    }
    /** Wi-Fi went, or the time Android gives a job ran out: stop, and let Android start it again later. */
    @Override public boolean onStopJob(JobParameters params) { stops.get(params.getJobId()).set(true); AreaStore.stopAutomatic(); return true; }

    /** True to try again later: no connection, a ride under way or a failed download, but not one the rider cancelled. */
    private static boolean update(Context c, AtomicBoolean stop) {
        AreaStore.Catalog cat; try { cat = AreaStore.fetch(c); } catch (Exception e) { return true; }
        List<AreaStore.Area> due = AreaStore.due(cat, AreaStore.installed(c));
        if (due.isEmpty()) return false;
        if (NavSession.get(c).active) return true;
        return !AreaStore.updateAll(c, cat, due, true, stop) && !AreaStore.declined();
    }
}
