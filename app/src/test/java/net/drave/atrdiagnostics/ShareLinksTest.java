package net.drave.atrdiagnostics;
import org.junit.Test;import static org.junit.Assert.*;
public class ShareLinksTest {
    @Test public void shortLinkKeepsSharedNameAndNeedsOneLookup(){ShareLinks.Place p=ShareLinks.parse("Balay ni Drave\nhttps://maps.app.goo.gl/AbC123xyz");assertNotNull(p);assertFalse(p.located());assertEquals("Balay ni Drave",p.name);assertEquals("https://maps.app.goo.gl/AbC123xyz",p.unresolved);}
    @Test public void placeUrlPrefersPinOverViewport(){ShareLinks.Place p=ShareLinks.parse("https://www.google.com/maps/place/Balay+ni+Drave/@10.30,123.88,17z/data=!3m1!4b1!4m6!3m5!1s0x33a999:0x1!8m2!3d10.312345!4d123.891234!16s");assertTrue(p.located());assertEquals("Balay ni Drave",p.name);assertEquals(10.312345,p.lat,1e-9);assertEquals(123.891234,p.lon,1e-9);}
    @Test public void geoUriWithLabel(){ShareLinks.Place p=ShareLinks.parse("geo:10.3157,123.8854?q=10.3157,123.8854(Balay%20ni%20Drave)");assertTrue(p.located());assertEquals("Balay ni Drave",p.name);assertEquals(123.8854,p.lon,1e-9);}
    @Test public void queryUrlAndPlainCoordinates(){assertEquals(10.31,ShareLinks.parse("https://maps.google.com/?q=10.31,123.89").lat,1e-9);ShareLinks.Place p=ShareLinks.parse("Home 10.3157, 123.8854");assertTrue(p.located());assertEquals("Home",p.name);}
    @Test public void consentInterstitialIsUnwrapped(){ShareLinks.Place p=ShareLinks.parse("https://consent.google.com/m?continue=https%3A%2F%2Fwww.google.com%2Fmaps%2Fplace%2FBalay%2Bni%2BDrave%2F%4010.3%2C123.9%2C17z%2Fdata%3D!3d10.3111!4d123.8999&gl=PH");assertTrue(p.located());assertEquals(10.3111,p.lat,1e-9);assertEquals("Balay ni Drave",p.name);}
    @Test public void textWithoutPlaceIsRejected(){assertNull(ShareLinks.parse("check this out"));assertNull(ShareLinks.parse("  "));}

    // Links as Google Maps for Android shared them on 1 January 2027, after their maps.app.goo.gl redirect.
    private static final String SM="https://www.google.com/maps/place/SM+Seaside+City+Cebu,+Cebu+South+Coastal+Rd,+Antuwanga,+Cebu+City,+6000+Cebu,+Philippines/data=!4m2!3m1!1s0x33a99de3d56b8723:0x86b681767d324454?utm_source=mstt_1&entry=gps&g_st=ac";
    private static final String TRIP="https://www.google.com/maps/dir/Ayala+Center+Cebu/Danao/Sogod/Bogo+City/data=!4m26!4m25!1m5!1m4!1s0x33a99940ee6ed46b:0xbd7dddf03bef15c7!8m2!3d10.318237!4d123.90522949999999!1m5!1m4!1s0x33a9b0815de34d3f:0xd546709e03f8ad12!8m2!3d10.5201259!4d124.0271202!1m5!1m4!1s0x33a84fa924f308b1:0x59f3b2f397ce4c20!8m2!3d10.749581599999999!4d124.0040574!1m5!1m4!1s0x33a868c95ba265a1:0x37a32f382065a8e0!8m2!3d11.0462346!4d124.00286659999999!3e0?utm_source=mstt_0";
    @Test public void aPlaceKnownOnlyByItsNumberIsLookedUp(){ShareLinks.Place p=ShareLinks.parse(SM);assertFalse(p.located());assertEquals("SM Seaside City Cebu",p.name);assertEquals("9707088392750253140",ShareLinks.cid(SM));}
    @Test public void theEmbedPageGivesThePlacesOwnPosition(){
        String page="initEmbed([[[[3925.748250971673,123.8999,10.2999],[0,0,0],null,13.1],null,null,[[\"0x33a99de3d56b8723:0x86b681767d324454\",\"SM Seaside City Cebu, 6000 Cebu\",[10.2818477,123.8815795],\"9707088392750253140\"],\"SM Seaside City Cebu\",[\"6000 Cebu\"]]]);";
        ShareLinks.Place p=ShareLinks.embedded(page,"9707088392750253140",ShareLinks.UNNAMED);assertEquals(10.2818477,p.lat,1e-9);assertEquals(123.8815795,p.lon,1e-9);assertEquals("SM Seaside City Cebu",p.name);
        assertEquals("My mall",ShareLinks.embedded(page,"9707088392750253140","My mall").name);
        assertNull("numbers that don't belong to the place are never used",ShareLinks.embedded(page,"1234567890","x"));
        assertNull(ShareLinks.embedded("a=_.yi(a,-1.48442222974533,1.48442222974533)","9707088392750253140","x"));}
    @Test public void aNumberedLinkNeverFallsBackToTheMiddleOfTheMap(){assertFalse(ShareLinks.parse("https://www.google.com/maps/place/X/@10.3088128,123.87440735,13z/data=!4m2!3m1!1s0x33a99de3d56b8723:0x86b681767d324454").located());}
    @Test public void sharedDirectionsBecomeStopsWithoutTheirStart(){
        ShareLinks.Place p=ShareLinks.parse("Shared route\nFrom Ayala Center Cebu to Bogo City via Central Nautical Hwy. For the best route in current traffic visit "+TRIP);
        assertEquals(3,p.stops.size());assertEquals("Danao",p.stops.get(0).name);assertEquals(10.5201259,p.stops.get(0).lat,1e-9);assertEquals("Bogo City",p.stops.get(2).name);assertEquals(124.0028666,p.stops.get(2).lon,1e-6);}
    @Test public void directionsFromMyLocationAndToOnePlace(){
        String two="https://www.google.com/maps/dir/10.3156983,123.893/Danao/Bogo+City/data=!4m16!4m15!1m1!4e1!1m5!1m4!1s0x33a9b0815de34d3f:0xd546709e03f8ad12!8m2!3d10.5201259!4d124.0271202!1m5!1m4!1s0x33a868c95ba265a1:0x37a32f382065a8e0!8m2!3d11.0462346!4d124.00286659999999!3e0";
        ShareLinks.Place p=ShareLinks.parse(two);assertEquals(2,p.stops.size());assertEquals(10.5201259,p.stops.get(0).lat,1e-9);
        ShareLinks.Place one=ShareLinks.parse("https://www.google.com/maps/dir//Bogo+City/@11.0,124.0,13z/data=!4m9!4m8!1m0!1m5!1m1!1s0x33a868c95ba265a1:0x37a32f382065a8e0!2m2!1d124.0028666!2d11.0462346!3e0");
        assertTrue(one.stops.isEmpty());assertTrue(one.located());assertEquals("Bogo City",one.name);assertEquals(11.0462346,one.lat,1e-9);
                assertEquals("Map pin",ShareLinks.parse("https://www.google.com/maps/dir/Cebu/10.5201,124.0271/").name);}
    @Test public void directionsWithAStopOfUnknownPositionAreNotGuessed(){
        ShareLinks.Place p=ShareLinks.parse("https://www.google.com/maps/dir/Ayala+Center+Cebu/Danao/Bogo+City/@10.5,124,10z");assertFalse(p.located());assertTrue(p.stops.isEmpty());
        assertEquals(10.31,ShareLinks.parse("https://www.google.com/maps/dir/?api=1&destination=10.31,123.89").lat,1e-9);}
    @Test public void addressesAreCutToTheNameOfThePlace(){
        assertEquals("SM Seaside City Cebu",ShareLinks.shortName("SM Seaside City Cebu, Cebu South Coastal Rd, Cebu City"));
        assertEquals("4th Floor, USC - Department of Industrial Engineering",ShareLinks.shortName("4th Floor, USC - Department of Industrial Engineering, Talamban, Cebu City"));
        assertEquals("Danao",ShareLinks.shortName("Danao"));}
}
