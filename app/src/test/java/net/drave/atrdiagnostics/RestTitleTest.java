package net.drave.atrdiagnostics;
import org.junit.Test;import static org.junit.Assert.*;
/** The resting screen's heading (RideScreen.restTitle): it must not claim the bike has the directions when it doesn't. */
public class RestTitleTest {
    @Test public void onTheBike() { assertEquals("Directions are on your bike display", RideScreen.restTitle(true, true)); }
    @Test public void afterTheDisplayDrops() { assertEquals("Bike display not connected", RideScreen.restTitle(false, true)); }
    @Test public void onThePhoneAlone() { assertEquals("Next turn", RideScreen.restTitle(false, false)); }
}
