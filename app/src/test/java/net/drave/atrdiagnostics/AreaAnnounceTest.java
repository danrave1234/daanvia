package net.drave.atrdiagnostics;
import org.junit.Test;import static org.junit.Assert.*;
/** A finished download is announced once, so reopening the area picker later doesn't send the rider back out (AreaStore.announce). */
public class AreaAnnounceTest {
    @Test public void aFinishedDownloadIsAnnouncedOnce() {
        AreaStore.State done = new AreaStore.State("Cebu City area", 1, 1, false, true, null);
        assertTrue(AreaStore.announce(done));
        assertFalse(AreaStore.announce(done));
    }
    @Test public void onlyAFinishedDownloadCounts() {
        assertFalse(AreaStore.announce(null));
        assertFalse(AreaStore.announce(new AreaStore.State("Cebu City area", 0, 1, true, false, null)));
        assertFalse(AreaStore.announce(new AreaStore.State("Cebu City area", 0, 1, false, false, "Download failed. Check your connection and try again.")));
    }
    @Test public void anAutomaticUpdateIsNeverAnnounced() {
        assertFalse(AreaStore.announce(new AreaStore.State("Cebu City area", 1, 1, false, true, null, false, true)));
    }
    @Test public void theNextDownloadIsAnnouncedToo() {
        AreaStore.announce(new AreaStore.State("Cebu City area", 1, 1, false, true, null));
        assertTrue(AreaStore.announce(new AreaStore.State("Bohol area", 1, 1, false, true, null)));
    }
}
