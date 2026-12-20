package net.drave.atrdiagnostics;
import org.junit.Test;import static org.junit.Assert.*;
/** Which ride statuses are shown to the rider during a ride, and in what words (HomeActivity.rideProblem). */
public class RideProblemTest {
    @Test public void problemsTheRiderMustSee() {
        assertEquals("Couldn't find a new route here. Following the last one", HomeActivity.rideProblem("Couldn't find a new route here · keeping the last one"));
        assertEquals("Location is off. Turn it on for directions", HomeActivity.rideProblem("GPS is off · enable Location"));
        assertNotNull(HomeActivity.rideProblem("Could not pick up the ride: no GPS or no route"));
        assertNotNull(HomeActivity.rideProblem("Voice engine unavailable. Install an offline English voice in Android's text-to-speech settings."));
        assertNotNull(HomeActivity.rideProblem("Install an English voice in Android's text-to-speech settings to hear directions."));
        assertNotNull(HomeActivity.rideProblem("Using the phone's default voice. For directions without signal, install an offline English voice in Android's text-to-speech settings."));
    }
    @Test public void routineStatusStaysQuiet() {
        assertNull(HomeActivity.rideProblem("Offline route ready · Jollibee Banawa"));
        assertNull(HomeActivity.rideProblem("Destination nearby"));
        assertNull(HomeActivity.rideProblem("Road marked as blocked · finding another way"));
        assertNull(HomeActivity.rideProblem("Picked up your ride to Jollibee Banawa"));
        assertNull(HomeActivity.rideProblem("Offline English voice ready"));
        assertNull(HomeActivity.rideProblem(""));
    }
}
