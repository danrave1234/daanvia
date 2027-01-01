package net.drave.atrdiagnostics;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class RoutePlanTest {
    private static String line(double... points) {
        StringBuilder out=new StringBuilder();long lat=0,lon=0;
        for(int i=0;i<points.length;i+=2){long la=Math.round(points[i]*1e6),lo=Math.round(points[i+1]*1e6);encode(out,la-lat);encode(out,lo-lon);lat=la;lon=lo;}
        return out.toString();
    }
    private static void encode(StringBuilder out,long delta){long v=delta<0?~(delta<<1):delta<<1;while(v>=32){out.append((char)((32|(v&31))+63));v>>=5;}out.append((char)(v+63));}
    private static JSONObject leg(String shape,String street,int end,double time)throws Exception{
        return new JSONObject().put("shape",shape).put("maneuvers",new JSONArray().put(new JSONObject()
            .put("begin_shape_index",0).put("end_shape_index",end).put("time",time).put("length",1)
            .put("street_names",new JSONArray().put(street))));
    }
    private static JSONObject response(String shape,String street,double seconds)throws Exception{
        return new JSONObject().put("trip",new JSONObject().put("summary",new JSONObject().put("time",seconds))
            .put("legs",new JSONArray().put(leg(shape,street,2,seconds))));
    }
    @Test public void actualDistinctAlternativesKeepTheirOwnGeometryDirectionsAndTime()throws Exception{
        JSONObject primary=response(line(10,123,10.01,123,10.02,123),"Main Street",120);
        JSONObject alternative=response(line(10,123,10.01,123.01,10.02,123),"Coast Road",180);
        primary.put("alternates",new JSONArray().put(alternative));
        List<RoutePlan> plans=RoutePlan.options(primary);
        assertEquals(2,plans.size());assertEquals(180,plans.get(1).seconds,0);
        assertEquals("Coast Road",plans.get(1).via);assertEquals(123.01,plans.get(1).shape.get(1)[1],1e-6);
        assertTrue(plans.get(1).meters>plans.get(0).meters);
    }
    @Test public void routesAlongTheSameStreetSayWhichSideTheyRun()throws Exception{
        JSONObject primary=response(line(10,123,10.01,123,10.02,123),"Osmeña Boulevard",120);
        primary.put("alternates",new JSONArray().put(response(line(10,123,10.01,123.01,10.02,123),"Osmeña Boulevard",180)).put(response(line(10,123,10.01,122.98,10.02,123),"Coast Road",190)));
        assertArrayEquals(new String[]{"Osmeña Boulevard, west","Osmeña Boulevard, east","Coast Road"},RouteChoicesView.names(RoutePlan.options(primary)));
        JSONObject north=response(line(10,123,10.02,123.01,10,123.02),"",120);
        north.put("alternates",new JSONArray().put(response(line(10,123,9.98,123.01,10,123.02),"Main Street",180)).put(response(line(10,123,10.005,123.01,10,123.02),"Main Street",190)));
        assertArrayEquals(new String[]{"Route 1","Main Street, south","Main Street, north"},RouteChoicesView.names(RoutePlan.options(north)));
    }
    @Test public void streetKindsAreShortenedOnlyAtTheEndOfAName(){
        assertEquals("Osmeña Blvd, east",RouteChoicesView.brief("Osmeña Boulevard, east"));
        assertEquals("Juana Osmeña St",RouteChoicesView.brief("Juana Osmeña Street"));
        assertEquals("Cebu North Rd",RouteChoicesView.brief("Cebu North Road"));
        assertEquals("Avenue of the Arts",RouteChoicesView.brief("Avenue of the Arts"));
        assertEquals("Route 2",RouteChoicesView.brief("Route 2"));
    }
    @Test public void duplicateAndMalformedAlternatesDoNotInventExtraChoices()throws Exception{
        JSONObject primary=response(line(10,123,10.01,123,10.02,123),"Main Street",120);
        JSONObject duplicate=new JSONObject(primary.toString());
        primary.put("alternates",new JSONArray().put(duplicate).put(response("broken","Broken",30)).put(new JSONObject()));
        assertEquals(1,RoutePlan.options(primary).size());
    }
    @Test public void multipleLegsAreJoinedAndManeuverIndicesRemapped()throws Exception{
        JSONArray legs=new JSONArray().put(leg(line(10,123,10.01,123),"First",1,60))
            .put(leg(line(10.01,123,10.02,123),"Second",1,90));
        RoutePlan p=RoutePlan.options(new JSONObject().put("trip",new JSONObject().put("legs",legs)
            .put("summary",new JSONObject().put("time",150).put("has_ferry",true)))).get(0);
        assertEquals(3,p.shape.size());assertEquals(1,p.maneuvers.getJSONObject(1).getInt("begin_shape_index"));
        assertEquals(2,p.maneuvers.getJSONObject(1).getInt("end_shape_index"));
        assertTrue(p.ferry);assertEquals(150,p.seconds,0);
    }
    @Test public void previewAndRerouteAlwaysRetainAccessRestrictions()throws Exception{
        for(boolean alternatives:new boolean[]{true,false}){
            JSONObject request=RouteRequest.between(10,123,10.1,123.1,alternatives);
            JSONObject options=request.getJSONObject("costing_options").getJSONObject("motor_scooter");
            assertFalse(options.optBoolean("ignore_access"));assertFalse(options.optBoolean("ignore_restrictions"));
            assertFalse(options.optBoolean("ignore_oneways"));assertEquals(alternatives?2:0,request.getInt("alternates"));
        }
    }
    @Test public void multipointRequestDoesNotRequestUnsupportedAlternatives()throws Exception{
        JSONArray stops=new JSONArray();for(int i=0;i<3;i++)stops.put(new JSONObject().put("lat",10+i*.01).put("lon",123));
        assertEquals(0,RouteRequest.through(stops,true).getInt("alternates"));
    }
    @Test public void highwaysAreNotShunnedAndTimesKeepTheRidersPace()throws Exception{
        JSONObject scooter=RouteRequest.between(10.7,124,11,124,false).getJSONObject("costing_options").getJSONObject("motor_scooter");
        assertEquals(86,scooter.getInt("top_speed"));
        assertEquals("10 km of highway at 86 km/h is ridden at 60",600,RoutePlan.paced(419,10),0.001);
        assertEquals("a slow road keeps the router's time",900,RoutePlan.paced(900,10),0.001);
        assertEquals("a turn without length keeps its time",12,RoutePlan.paced(12,0),0);
    }
    @Test public void routeAndStepTimesAreBothPaced()throws Exception{
        JSONObject fast=response(line(10,123,10.01,123,10.02,123),"Cebu North Road",30);  // 1 km in 30 s: 120 km/h
        fast.getJSONObject("trip").getJSONObject("summary").put("time",35);  // 5 s the router counts outside the steps
        RoutePlan p=RoutePlan.options(fast).get(0);
        assertEquals(60,p.maneuvers.getJSONObject(0).getDouble("time"),0.001);assertEquals(65,p.seconds,0.001);
    }
    @Test public void onlyTheStartIsWidened()throws Exception{
        JSONArray at=RouteRequest.startingWithin(RouteRequest.between(10.3157,123.893,11.0517,124.0055,false),100).getJSONArray("locations");
        assertEquals(100,at.getJSONObject(0).getInt("radius"));assertFalse(at.getJSONObject(1).has("radius"));
    }
    @Test public void eachLegOfATripHasItsOwnTimeAndDistance()throws Exception{
        // Two stops: the legs' steps say 60 and 180 s, the router's total 300 s, which the legs must add up to.
        JSONObject trip=new JSONObject().put("trip",new JSONObject().put("summary",new JSONObject().put("time",300))
            .put("legs",new JSONArray().put(leg(line(10,123,10.005,123,10.01,123),"Main Street",2,60)).put(leg(line(10.01,123,10.02,123,10.04,123),"Coast Road",2,180))));
        RoutePlan plan=RoutePlan.options(trip).get(0);
        assertEquals(2,plan.legSeconds.length);assertEquals(75,plan.legSeconds[0],1e-6);assertEquals(225,plan.legSeconds[1],1e-6);
        assertEquals(plan.meters,plan.legMeters[0]+plan.legMeters[1],1e-6);assertEquals(3*plan.legMeters[0],plan.legMeters[1],1);
    }
    @Test public void aTripWithoutStepTimesSharesItsTimeEvenly()throws Exception{
        JSONObject trip=new JSONObject().put("trip",new JSONObject().put("summary",new JSONObject().put("time",100))
            .put("legs",new JSONArray().put(leg(line(10,123,10.005,123,10.01,123),"A",2,0).put("maneuvers",new JSONArray())).put(leg(line(10.01,123,10.02,123,10.04,123),"B",2,0).put("maneuvers",new JSONArray()))));
        assertArrayEquals(new double[]{50,50},RoutePlan.options(trip).get(0).legSeconds,1e-6);
    }
}
