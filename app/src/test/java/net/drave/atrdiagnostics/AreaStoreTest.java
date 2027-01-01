package net.drave.atrdiagnostics;
import org.junit.Test;import static org.junit.Assert.*;import java.io.*;import java.util.zip.*;
public class AreaStoreTest {
    private static final String INDEX="{\"version\":2,\"cell_deg\":0.25,\"built\":\"2026-10-19T00:00:00Z\",\"cells\":["
        +"{\"id\":\"c1\",\"box\":[123.75,10.25,124.0,10.5],\"file\":\"cell_123.75_10.25.zip\",\"bytes\":8000000,\"roads_bytes\":20000000,\"label\":\"Cebu City\",\"needs\":[\"base_l1_a.zip\",\"base_l0_a.zip\"]},"
        +"{\"id\":\"c2\",\"box\":[124.0,10.25,124.25,10.5],\"file\":\"cell_124.0_10.25.zip\",\"bytes\":4000000,\"roads_bytes\":9000000,\"label\":\"Mandaue\",\"needs\":[\"base_l1_a.zip\",\"base_l0_a.zip\"]},"
        +"{\"id\":\"c3\",\"box\":[120.75,14.5,121.0,14.75],\"file\":\"cell_120.75_14.5.zip\",\"bytes\":30000000,\"roads_bytes\":70000000,\"label\":\"Manila\",\"needs\":[\"base_l1_b.zip\",\"base_l0_b.zip\"]}],"
        +"\"base\":[{\"file\":\"base_l1_a.zip\",\"bytes\":2000000},{\"file\":\"base_l0_a.zip\",\"bytes\":1000000},{\"file\":\"base_l1_b.zip\",\"bytes\":2000000},{\"file\":\"base_l0_b.zip\",\"bytes\":1000000}]}";
    @Test public void frameSelectsTouchedCellsAndCountsSharedTilesOnce() throws Exception{
        AreaStore.Catalog c=AreaStore.parse(INDEX);
        AreaStore.Selection s=AreaStore.select(c,10.28,123.85,10.40,124.05,10.31,123.89);
        assertEquals(2,s.cells.size());assertEquals(8000000+4000000+2000000+1000000,s.bytes);assertEquals("Cebu City",s.label);
        assertTrue(s.widthKm>20&&s.widthKm<23);assertTrue(s.heightKm>12&&s.heightKm<14);assertEquals("14 MB",s.sizeLabel());}
    @Test public void openSeaHasNothingToDownload() throws Exception{
        assertTrue(AreaStore.select(AreaStore.parse(INDEX),11.0,125.0,11.2,125.2,11.1,125.1).cells.isEmpty());}
    @Test public void onlyThePhonesFreeSpaceLimitsAnArea() throws Exception{
        AreaStore.Selection all=AreaStore.select(AreaStore.parse(INDEX),5,115,20,130,12,122);
        assertEquals("the whole map in one go",3,all.cells.size());assertEquals("Philippines",all.label);assertEquals(48_000_000,all.bytes);
        assertEquals("unpacked it takes 2.6 times the download",124_800_000,all.onPhone());
        assertTrue(all.fits(200L<<20));assertFalse("50 MB stay free",all.fits(160L<<20));
        assertEquals("119 MB",AreaStore.size(all.onPhone()));assertEquals("1.5 GB",AreaStore.size(1536L<<20));assertEquals("1 MB",AreaStore.size(5));}
    private static final double[][] BOXES={{123.5,10,124,10.5},{124,10,124.5,10.5}};
    private static String road(String name,double lon){return "{\"type\":\"Feature\",\"properties\":{\"name\":\""+name+"\",\"kind\":\"residential\"},\"geometry\":{\"type\":\"LineString\",\"coordinates\":[["+lon+",10.301],["+(lon+0.001)+",10.302]]}}";}
    private static String features(String... f){return "{\"type\":\"FeatureCollection\",\"features\":["+String.join(",",f)+"]}";}
    private static File[] cells(File dir) throws IOException{return new File[]{
        zip(dir,"a.zip","valhalla/2/000/1.gph","T1","roads.geojson",features(road("A",123.9)),"places.json","[{\"name\":\"X\"}]"),
        zip(dir,"b.zip","valhalla/2/000/2.gph","T2","roads.geojson",features(road("B",124.1),road("C",124.1)),"places.json","[]"),
        zip(dir,"c.zip","valhalla/1/000/3.gph","T3"),
        zip(dir,"d.zip","places.json"," [ {\"name\":\"Y\"} ] ","lots.json","[{\"id\":1}]")};}
    private static void assertWhole(File out) throws IOException{
        assertTrue(new File(out,"valhalla/2/000/1.gph").isFile()&&new File(out,"valhalla/2/000/2.gph").isFile()&&new File(out,"valhalla/1/000/3.gph").isFile());
        java.util.TreeSet<String> names=new java.util.TreeSet<>();for(NavSession.Road r:new RoadTiles.Index(MapCells.open(out,"")).near(10.2,123.8,10.4,124.2))names.add(r.name);
        assertEquals("[A, B, C]",names.toString());assertFalse("roads are kept by square only",new File(out,"roads.geojson").exists());
        assertEquals("[{\"name\":\"X\"},{\"name\":\"Y\"}]",AreaStore.readFile(new File(out,"places.json")));
        assertEquals("[{\"id\":1}]",AreaStore.readFile(new File(out,"lots.json")));assertEquals("[]",AreaStore.readFile(new File(out,"gates.json")));}
    @Test public void mergedCellsMakeOneValidAreaFolder() throws Exception{
        File dir=java.nio.file.Files.createTempDirectory("area").toFile(),out=new File(dir,"area");out.mkdirs();File[] z=cells(dir);
        AreaStore.Merger m=new AreaStore.Merger(out,BOXES,null);m.add(z[2],-1);m.add(z[0],0);m.add(z[1],1);m.add(z[3],1);m.finish();
        assertWhole(out);}
    @Test public void aDownloadCutOffHalfwayGoesOnFromThere() throws Exception{
        File dir=java.nio.file.Files.createTempDirectory("area").toFile(),root=new File(dir,"regions"),out=new File(root,"area-1.building");out.mkdirs();File[] z=cells(dir);
        AreaStore.Merger m=new AreaStore.Merger(out,BOXES,null);m.add(z[2],-1);m.add(z[0],0);
        org.json.JSONObject had=new org.json.JSONObject().put("files","f").put("parts",2).put("lengths",m.lengths());write(new File(out,"progress.json"),had.toString());
        assertNull("an update goes on by itself, it isn't offered",AreaStore.unfinished(root,AreaStore.parse(INDEX)));
        had.put("name","Cebu area").put("cells",new org.json.JSONArray().put("c2").put("c1")).put("home",new org.json.JSONArray().put(10.3).put(123.9)).put("done",3000000).put("total",12000000);write(new File(out,"progress.json"),had.toString());
        AreaStore.Unfinished u=AreaStore.unfinished(root,AreaStore.parse(INDEX));assertEquals("Cebu area",u.name);assertEquals(25,u.percent);assertEquals(9000000,u.left);assertEquals(2,u.cells.size());assertEquals(10.3,u.home[0],0);
        assertNull("the maps were rebuilt with other squares",AreaStore.unfinished(root,AreaStore.parse(INDEX.replace("\"id\":\"c2\"","\"id\":\"c2a\""))));
        assertEquals(out,AreaStore.begun(root,"f"));assertNull("other squares are another download",AreaStore.begun(root,"g"));assertTrue(AreaStore.unfinished(out));
        m.add(z[3],1);m.close();  // cut off here: this file was added but not noted, so it comes again
        AreaStore.Merger again=new AreaStore.Merger(out,BOXES,had);again.add(z[1],1);again.add(z[3],1);again.finish();
        assertWhole(out);
        write(new File(out,"places.json"),"");assertNull("a file shorter than noted was never written out",AreaStore.begun(root,"f"));
        new File(out,"progress.json").setLastModified(System.currentTimeMillis()-4*24*3600_000L);assertFalse("old leftovers go",AreaStore.unfinished(out));}
    @Test public void filesComeInOrderAndAShortDropIsTriedAgain() throws Exception{
        java.util.Map<String,Integer> asked=new java.util.concurrent.ConcurrentHashMap<>();
        java.net.ServerSocket server=new java.net.ServerSocket(0,50,java.net.InetAddress.getByName("127.0.0.1"));
        Thread serving=new Thread(()->{while(true)try(java.net.Socket x=server.accept()){BufferedReader in=new BufferedReader(new InputStreamReader(x.getInputStream()));String f=in.readLine().split(" ")[1].substring(1);while(!in.readLine().isEmpty()){}
            int n=asked.merge(f,1,Integer::sum);String code=f.equals("gone.zip")?"404 Not Found":f.equals("p2.zip")&&n==1?"503 Busy":"200 OK";
            x.getOutputStream().write(("HTTP/1.1 "+code+"\r\nContent-Length: "+f.length()+"\r\nConnection: close\r\n\r\n"+f).getBytes("UTF-8"));}catch(IOException closed){if(server.isClosed())return;}});
        serving.start();File cache=new File(java.nio.file.Files.createTempDirectory("fetch").toFile(),"c");String from="http://127.0.0.1:"+server.getLocalPort()+"/";long[] got={0};
        try{
            java.util.List<AreaStore.Part> parts=new java.util.ArrayList<>();for(int i=0;i<9;i++)parts.add(new AreaStore.Part("p"+i+".zip","",6,i));
            try(AreaStore.Fetcher f=new AreaStore.Fetcher(from,cache,parts,100,d->got[0]=d)){for(int i=0;i<9;i++)assertEquals("p"+i+".zip",AreaStore.readFile(f.next()));}
            assertEquals("what an earlier try had plus nine files of six bytes, none counted twice",154,got[0]);assertEquals(2,(int)asked.get("p2.zip"));assertFalse(cache.exists());
            try(AreaStore.Fetcher f=new AreaStore.Fetcher(from,cache,java.util.Collections.singletonList(new AreaStore.Part("gone.zip","",6,0)),0,d->{})){f.next();fail("a missing file");}catch(AreaStore.Missing expected){}
            assertEquals("not worth asking again",1,(int)asked.get("gone.zip"));
        }finally{server.close();}}
    @Test public void thePracticeRideGoesToAPlaceAboutThreeKilometresAway() throws Exception{
        File f=new File(java.nio.file.Files.createTempDirectory("demo").toFile(),"places.json");
        write(f,"[{\"name\":\"Near\",\"lat\":10.301,\"lon\":123.9},{\"name\":\"Right\",\"lon\":123.9,\"lat\":10.327},{\"name\":\"Far\",\"lat\":10.5,\"lon\":123.9}]");
        org.json.JSONObject d=AreaStore.demo(f,new double[]{10.3,123.9});assertEquals("Right",d.getString("name"));assertEquals(10.327,d.getJSONArray("to").getDouble(0),1e-9);
        write(f,"[]");assertNull(AreaStore.demo(f,new double[]{10.3,123.9}));}
    @Test public void zipEscapesAreRejected() throws Exception{
        File dir=java.nio.file.Files.createTempDirectory("area").toFile();File z=zip(dir,"evil.zip","valhalla/../../evil.gph","X");
        File out=new File(dir,"area");out.mkdirs();AreaStore.Merger m=new AreaStore.Merger(out,BOXES,null);
        try{m.add(z,0);fail("escape accepted");}catch(IOException expected){}finally{m.close();}}
    @Test public void catalogKnowsItsGeneration() throws Exception{
        assertEquals("",AreaStore.parse(INDEX).generation);
        AreaStore.Catalog g=AreaStore.parse(INDEX.replace("\"version\":2,","\"version\":2,\"generation\":\"g20261101T000000Z\",\"package_schema\":3,").replace("cell_123.75_10.25.zip","cell_123.75_10.25-3f2a9c1d07e4.zip"));
        assertEquals("g20261101T000000Z",g.generation);assertEquals("cell_123.75_10.25-3f2a9c1d07e4.zip",g.cells.get(0).file);assertEquals("c1",g.cells.get(0).id);}
    @Test public void filesComeFromTheGenerationsOwnRelease() throws Exception{
        AreaStore.Catalog legacy=AreaStore.parse(INDEX),g=AreaStore.parse(INDEX.replace("\"version\":2,","\"version\":2,\"generation\":\"g20261101T000000Z\",\"release\":\"maps-g20261101T000000Z\",").replace("2026-10-19T00:00:00Z","2026-11-01T00:00:00+00:00"));
        assertEquals(AreaStore.BASE,AreaStore.files(AreaStore.BASE,legacy));
        assertEquals("https://github.com/danrave1234/daanvia/releases/download/maps-g20261101T000000Z/",AreaStore.files(AreaStore.BASE,g));
        assertEquals("http://10.0.2.2:8000/maps-g20261101T000000Z/",AreaStore.files("http://10.0.2.2:8000/maps/",g));
        try{AreaStore.files(AreaStore.BASE,AreaStore.parse("{\"release\":\"../evil\"}"));fail("odd release accepted");}catch(IllegalArgumentException expected){}
        // A download only ever moves to a newer index: during the switch the app may briefly read the old one.
        assertTrue(AreaStore.newer(g,legacy));assertFalse(AreaStore.newer(legacy,g));assertFalse(AreaStore.newer(g,g));}
    private static AreaStore.Area area(String name,String built,String cell,String box) throws Exception{
        return new AreaStore.Area(new File(name),new org.json.JSONObject("{\"id\":\"area-"+name+"\",\"display_name\":\""+name+"\",\"built\":\""+built+"\",\"bounds\":"+box+",\"areas\":["+box+"],\"cells\":[\""+cell+"\"]}"));}
    @Test public void everyAreaWithANewerMapIsDue() throws Exception{
        AreaStore.Catalog c=AreaStore.parse(INDEX);String old="2026-10-01T00:00:00Z";
        AreaStore.Area cebu=area("Cebu",old,"c1","[123.75,10.25,124.0,10.5]"),mandaue=area("Mandaue",old,"c2","[124.0,10.25,124.25,10.5]"),
            current=area("Manila","2026-10-19T00:00:00Z","c3","[120.75,14.5,121.0,14.75]"),gone=area("Gone",old,"c9","[118.0,9.0,118.5,9.5]");
        assertEquals(java.util.Arrays.asList(cebu,mandaue),AreaStore.due(c,java.util.Arrays.asList(cebu,mandaue,current,gone)));
        assertTrue(AreaStore.due(c,java.util.Collections.emptyList()).isEmpty());
        assertTrue(AreaStore.due(AreaStore.parse("{}"),java.util.Arrays.asList(cebu)).isEmpty());}
    @Test public void anUpdatesSizeCountsSharedFilesOnceAndSkipsUnknownOnes() throws Exception{
        AreaStore.Catalog c=AreaStore.parse(INDEX);
        assertEquals(8000000+4000000+2000000+1000000,AreaStore.bytes(c,c.cells.subList(0,2)));assertEquals(0,AreaStore.bytes(c,java.util.Collections.emptyList()));
        assertEquals(8000000,AreaStore.bytes(AreaStore.parse("{}"),c.cells.subList(0,1)));}
    @Test public void updateWaitsForTheRideToEnd() throws Exception{
        int[] asked={0};java.util.concurrent.atomic.AtomicBoolean stop=new java.util.concurrent.atomic.AtomicBoolean();
        AreaStore.awaitRideEnd(()->++asked[0]<4,stop,1);
        assertEquals(4,asked[0]);
        long t=System.nanoTime();AreaStore.awaitRideEnd(()->false,stop,10_000);assertTrue("no ride, no wait",System.nanoTime()-t<1_000_000_000L);
        stop.set(true);
        try{AreaStore.awaitRideEnd(()->true,stop,1);fail("a cancelled download must not keep waiting");}catch(IOException expected){}}
    @Test public void waitingUpdateSaysWhenItApplies(){
        assertEquals("Ready · updates when the ride ends",new AreaStore.State("Cebu",10,10,true,false,null,true,false).progressLabel());
        assertEquals("50% · 5 of 10 MB",new AreaStore.State("Cebu",5L<<20,10L<<20,true,false,null).progressLabel());}
    @Test public void swapReplacesAnAreaOrLeavesItAsItWas() throws Exception{
        File dir=java.nio.file.Files.createTempDirectory("swap").toFile();
        File target=new File(dir,"area-1"),fresh=new File(dir,"area-1.building"),aside=new File(dir,"trash-area-1");
        target.mkdirs();write(new File(target,"region.json"),"old");fresh.mkdirs();write(new File(fresh,"region.json"),"new");
        AreaStore.swap(fresh,target,aside);
        assertEquals("new",AreaStore.readAll(new FileInputStream(new File(target,"region.json"))));assertEquals("old",AreaStore.readAll(new FileInputStream(new File(aside,"region.json"))));assertFalse(fresh.exists());
        File missing=new File(dir,"gone.building"),aside2=new File(dir,"trash-2");
        try{AreaStore.swap(missing,target,aside2);fail("swap from nothing");}catch(IOException expected){}
        assertEquals("new",AreaStore.readAll(new FileInputStream(new File(target,"region.json"))));}
    private static void write(File f,String s) throws IOException{try(FileOutputStream o=new FileOutputStream(f)){o.write(s.getBytes("UTF-8"));}}
    private static File zip(File dir,String name,String... pairs) throws IOException{File f=new File(dir,name);
        try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(f))){for(int i=0;i<pairs.length;i+=2){z.putNextEntry(new ZipEntry(pairs[i]));z.write(pairs[i+1].getBytes("UTF-8"));z.closeEntry();}}return f;}
}
