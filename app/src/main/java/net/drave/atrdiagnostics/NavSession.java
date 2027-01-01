package net.drave.atrdiagnostics;
import android.content.*;
import android.os.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import com.valhalla.valhalla.Valhalla;
public final class NavSession {
    public static final String EVENT="net.drave.atrdiagnostics.NAV_EVENT";
    private static NavSession instance;
    public static synchronized NavSession get(Context c){if(instance==null)instance=new NavSession(c.getApplicationContext());return instance;}
    public final Context context;
    public final ExecutorService worker=Executors.newSingleThreadExecutor();
    /** Place names, and filing an older download's map by square (MapCells), load here, so a route asked for meanwhile isn't queued behind them. */
    private final ExecutorService roads=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"daanvia-roads");t.setPriority(Thread.MIN_PRIORITY);return t;});
    public volatile boolean ready,active,simulation,calibration,routing,noMap;
    /** The road the rider is on, named from the area's road lines; "" when unknown. Kept current outside routes. */
    public volatile String street="";
    public volatile String status="Preparing offline maps…",instruction="Choose a destination",destination="";
    public volatile double lat=10.3157,lon=123.8854,destLat,destLon,remaining,seconds,distanceToTurn;
    public volatile float accuracy=999,bearing,speedMetersPerSecond;
    /** Where to draw the rider: on the route line while following it (snapped, heading along the road), else the raw fix. Routing always uses the raw fix. */
    public volatile double viewLat=10.3157,viewLon=123.8854;public volatile float viewBearing;public volatile boolean snapped;
    /**
     * Off the route line during a ride (a pump, a car park, a service road beside it): the point where the rider joins
     * the route, and how far that is (0 while on the line). The phone and the bike display draw a dotted line to it.
     */
    public volatile double joinLat,joinLon,joinGap;
    /** The route segment (from point joinIndex to the next) the join point lies on. */
    public volatile int joinIndex;
    /** {@link #bearing} is the course from this fix's movement; false when it is kept from before a stop (callers set it with each fix). */
    public volatile boolean headingLive;
    public volatile long fixAt;
    /** Briefly yield turn announcements to a local command's microphone or reply. */
    public volatile long commandAudioUntil;
    public volatile List<double[]> shape=Collections.emptyList();
    public volatile List<RoutePlan> routeChoices=Collections.emptyList();
    public volatile int selectedRoute;
    public volatile JSONArray parking=new JSONArray();public volatile Places places=Places.EMPTY;
    /** Road lines near any point, read from the area's map as they are needed. Empty while that map is still being built. */
    public volatile RoadTiles.Index roadIndex=new RoadTiles.Index();
    /** The shown area's map by square; null without one, or while it is being built. Bumps cellsVersion when it changes. */
    public volatile MapCells cells;public volatile int cellsVersion;
    public volatile List<JSONObject> nearbyParking=Collections.emptyList();
    /**
     * The turns the screens, voice and bike show: the route's own, with the way onto the route (see RouteSnap.joinType)
     * put in front of the next turn while the rider is off it. {@link #maneuver} indexes this array.
     */
    public volatile JSONArray maneuvers=new JSONArray();
    public volatile int maneuver,progress;
    /** The route's own turns from the router, which guidance follows. */
    private JSONArray routeTurns=new JSONArray();
    /** Arrow on the route line or at the real position (RouteSnap); how far the rider was from the route when it was made. */
    private final RouteSnap snap=new RouteSnap();private double startGap;
    /** The turns shown with the way onto the route, kept while it doesn't change so the screens don't redraw for nothing. */
    private JSONArray joinTurns;private String joinKey="";private int joinType;
    public volatile double[] cumulative=new double[0];private double routeMeters,routeSeconds;
    /** Seconds from the route's start to each of its points, from the router's time for each stretch (see sectionTimes). */
    private volatile double[] cumTime=new double[0];
    /**
     * Seconds from the start of the route to each of its points. Each maneuver's time (the router's own estimate for that
     * stretch: slow streets slow, fast roads fast) is spread over its points by distance. Without maneuver times, the
     * route's total time is spread evenly.
     */
    static double[] sectionTimes(double[] prefix,JSONArray maneuvers,double total){
        int n=prefix.length;double[] seg=new double[n];
        for(int m=0;m<maneuvers.length();m++){JSONObject o=maneuvers.optJSONObject(m);if(o==null)continue;
            int b=Math.max(0,Math.min(n-1,o.optInt("begin_shape_index",0))),e=Math.max(b,Math.min(n-1,o.optInt("end_shape_index",b)));double t=o.optDouble("time",0),len=prefix[e]-prefix[b];
            for(int j=b+1;j<=e;j++)seg[j]+=len>0?t*(prefix[j]-prefix[j-1])/len:t/(e-b);}
        double[] ct=new double[n];for(int j=1;j<n;j++)ct[j]=ct[j-1]+seg[j];
        if(n>1&&ct[n-1]<=0)for(int j=1;j<n;j++)ct[j]=total*prefix[j]/Math.max(1,prefix[n-1]);
        return ct;}
    private final HashMap<String,Valhalla> engines=new HashMap<>();private volatile Region routeRegion,shown;private long lastReroute,savedFixAt=-600000;private int offRoute,requestId;
    /** The rider has been on the current route at least once: only then does heading away from it count as turning off. */
    private boolean matched;
    /** The rider reached the destination on this route: no more rerouting, and the arrival is announced once. */
    public volatile boolean arrived;
    /** A call or message shown on the bike display until popupUntil (elapsedRealtime), see RideNotifications. */
    public volatile String popupApp="",popupTitle="",popupText="",popupKey="";public volatile boolean popupCall;public volatile long popupUntil;
    /** When the card came up (elapsedRealtime): it fades in from here and its countdown runs to popupUntil. */
    public volatile long popupSince;
    /** The icon of the app the card is from; null shows the sender's initial instead. */
    public volatile android.graphics.Bitmap popupIcon;
    /** The sender's photo when the notification carries one (chat apps do), and the app's own colour (0: none). */
    public volatile android.graphics.Bitmap popupAvatar;public volatile int popupColor;
    /** The layout editor's sample card: an app that is on this phone, so the sample shows a real icon. */
    public volatile String sampleApp="Messenger";public volatile android.graphics.Bitmap sampleIcon;public volatile int sampleColor=0xFF0084FF;
    void popup(String app,android.graphics.Bitmap icon,android.graphics.Bitmap avatar,int color,String title,String text,boolean call,String key,long until){popupIcon=icon;popupAvatar=avatar;popupColor=color;popupApp=app;popupTitle=title;popupText=text;popupCall=call;popupKey=key;popupSince=android.os.SystemClock.elapsedRealtime();popupUntil=until;signal();}
    /** Set when a ride ended on its own at the destination (see NavService.checkArrival); the map screen says so once. */
    public volatile String finished;
    /** Every installed offline pack, best source first; the map, search and parking data come from {@link #regionId}. */
    public volatile List<Region> regions=Collections.emptyList();public volatile String regionId="";public volatile int regionVersion;
    public double minLat,maxLat,minLon,maxLon;
    public volatile String regionName="Offline region";public volatile double[] demoFrom={10.3157,123.8854},demoTo={10.2934,123.9019};public volatile String demoName="Practice ride";
    /** The shown area spans several cities, so its name says little about what's on screen. */
    volatile boolean wideRegion;
    public volatile double[] home;public double homeLat(){return home!=null?home[0]:ready?(minLat+maxLat)/2:lat;}public double homeLon(){return home!=null?home[1]:ready?(minLon+maxLon)/2:lon;}
    public float insetLeft,insetTop,insetRight,insetBottom,textScale=1;public String layout="Map focus";
    /** The bike display's cards and arrow, as fractions of its visible area (x, y, width, height), saved per bike so they can sit clear of that bike's own gauges. */
    public static final float[] DEFAULT_TURN={0.02f,0.03f,0.34f,0.57f},DEFAULT_TRIP={0.02f,0.63f,0.34f,0.33f};public static final float DEFAULT_ARROW_X=0.68f,DEFAULT_ARROW_Y=0.72f;
    /** Where the notification card (RideNotifications) shows: its middle across the screen and its top edge, as fractions. */
    public static final float DEFAULT_NOTE_X=0.67f,DEFAULT_NOTE_Y=0.04f;public volatile float noteX=DEFAULT_NOTE_X,noteY=DEFAULT_NOTE_Y;
    /** The notification card's size (1 = as designed), set by its corner dot in the layout editor. */
    public static final float NOTE_MIN=0.7f,NOTE_MAX=1.5f;public volatile float noteScale=1f;
    public volatile float[] turnCard=DEFAULT_TURN.clone(),tripCard=DEFAULT_TRIP.clone();public volatile float arrowX=DEFAULT_ARROW_X,arrowY=DEFAULT_ARROW_Y;
    /** True while the layout editor is open: the display shows sample directions and outlines its cards. */
    public volatile boolean layoutEditing;
    /** Parts of the bike display the rider can take off it (Edit display layout), saved per bike in {@link #hiddenItems}. */
    static final int TURN=1,TRIP=2,ARROW=4,STREET=8,SPEED=16;
    public volatile int hiddenItems;
    boolean shows(int item){return (hiddenItems&item)==0;}
    /** The bike display's wallpaper: its middle as a part of the screen, and its size (see Wallpaper.place). */
    public volatile float wallX=.5f,wallY=.5f,wallScale=1f;
    public void resetLayout(){hiddenItems=0;wallX=wallY=.5f;wallScale=1f;turnCard=DEFAULT_TURN.clone();tripCard=DEFAULT_TRIP.clone();arrowX=DEFAULT_ARROW_X;arrowY=DEFAULT_ARROW_Y;noteX=DEFAULT_NOTE_X;noteY=DEFAULT_NOTE_Y;noteScale=1f;}
    static String cards(float[] t,float[] r,float ax,float ay,float nx,float ny,float ns){StringBuilder b=new StringBuilder();for(float v:t)b.append(v).append(',');for(float v:r)b.append(v).append(',');return b.append(ax).append(',').append(ay).append(',').append(nx).append(',').append(ny).append(',').append(ns).toString();}
    void cards(String saved){resetLayout();if(saved==null||saved.isEmpty())return;try{String[] v=saved.split(",");if(v.length!=10&&v.length!=12&&v.length!=13)return;float[] n=new float[v.length];for(int i=0;i<v.length;i++)n[i]=Float.parseFloat(v[i]);turnCard=new float[]{n[0],n[1],n[2],n[3]};tripCard=new float[]{n[4],n[5],n[6],n[7]};arrowX=n[8];arrowY=n[9];if(n.length>=12){noteX=n[10];noteY=n[11];}if(n.length==13)noteScale=Math.max(NOTE_MIN,Math.min(NOTE_MAX,n[12]));}catch(NumberFormatException e){resetLayout();}}
    /** A road line, its points packed as lat,lon floats (about 1 m precision). Bridge / tunnel / layer come from the map data (package schema 4) and draw overpasses above the roads they cross. */
    public static final class Road {private final float[] xy;public final String name,kind;public final boolean bridge,tunnel;public final int layer;public double minLat=90,maxLat=-90,minLon=180,maxLon=-180;
        /** Tells a road read again for another square from a different one; 0 for a road made by hand. */
        final long id;
        Road(float[] xy,String n,String k){this(xy,n,k,false,false,0,0);}
        Road(float[] xy,String n,String k,boolean bridge,boolean tunnel,int layer,long id){this.xy=xy;this.id=id;name=n;kind=k;this.bridge=bridge;this.tunnel=tunnel;this.layer=layer;for(int i=0;i+1<xy.length;i+=2){minLat=Math.min(minLat,xy[i]);maxLat=Math.max(maxLat,xy[i]);minLon=Math.min(minLon,xy[i+1]);maxLon=Math.max(maxLon,xy[i+1]);}}
        public int size(){return xy.length/2;} public double lat(int i){return xy[i*2];} public double lon(int i){return xy[i*2+1];}}
    /** The area's place names for search, held as plain arrays rather than JSON objects. */
    public static final class Places {
        public static final Places EMPTY = new Places(new ArrayList<>(), new double[0], new double[0]);
        public final List<String> names; public final double[] lat, lon;
        Places(List<String> names, double[] lat, double[] lon) { this.names = names; this.lat = lat; this.lon = lon; }
        public int size() { return names.size(); }
        private SearchIndex index;
        /** The search index over these places, built the first time it is asked for and shared by every search. Off the main thread. */
        synchronized SearchIndex index() { if (index == null) index = new SearchIndex(names, lat, lon); return index; }
    }
    /** One offline pack: region.json plus its graph and data, either bundled under assets/ or unpacked in a directory. Areas are [minLon,minLat,maxLon,maxLat] boxes. */
    public static final class Region {
        public final String id,name;public final double[] bounds;public final double[][] areas;final String asset;final File dir;final String generation;final List<Region> parts;
        Region(String id,String name,double[] bounds,double[][] areas,String asset,File dir){this(id,name,bounds,areas,asset,dir,"",Collections.emptyList());}
        Region(String id,String name,double[] bounds,double[][] areas,String asset,File dir,String generation,List<Region> parts){this.id=id;this.name=name;this.bounds=bounds;this.areas=areas==null||areas.length==0?new double[][]{bounds}:areas;this.asset=asset;this.dir=dir;this.generation=generation;this.parts=Collections.unmodifiableList(new ArrayList<>(parts));}
        public boolean contains(double lat,double lon){for(double[] a:areas)if(lon>=a[0]&&lon<=a[2]&&lat>=a[1]&&lat<=a[3])return true;return false;}
        double size(){double s=0;for(double[] a:areas)s+=(a[2]-a[0])*(a[3]-a[1]);return s;}
        /** The smallest pack holding both points (a city pack beats its island pack), or null when no single pack can route between them. */
        public static Region pick(List<Region> list,double aLat,double aLon,double bLat,double bLon){Region best=null;for(Region r:list)if(r.contains(aLat,aLon)&&r.contains(bLat,bLon)&&(best==null||r.size()<best.size()))best=r;return best;}
        public static Region at(List<Region> list,double lat,double lon){return pick(list,lat,lon,lat,lon);}
    }
    /** Fixed general allowance for offline estimates; never adjusted using personal riding history. */
    static final double OFFLINE_TIME_ALLOWANCE=1.5;
    private NavSession(Context c){context=c;
        // Remove timing calibration saved by earlier builds; preserve all other preferences.
        android.content.SharedPreferences prefs=c.getSharedPreferences("ui",0);
        android.content.SharedPreferences.Editor cleanup=prefs.edit().remove("pace");
        for(String key:prefs.getAll().keySet())if(key.startsWith("pace_v2_"))cleanup.remove(key);
        cleanup.apply();
        loadFit();worker.execute(()->{
        // Before any native engine opens: discard derived joins from previous processes. Installed maps stay intact.
        // Merged routing tiles for trips across areas: keep the newest finished one (its name already changes whenever an
        // area is updated, so it can't go stale) and clear the rest, instead of rebuilding after every start.
        File[] merged=new File(context.getFilesDir(),"combined-graphs").listFiles(File::isDirectory);
        if(merged!=null){Arrays.sort(merged,(x,y)->Long.compare(y.lastModified(),x.lastModified()));boolean kept=false;
            for(File m:merged){if(!kept&&new File(m,"ready").isFile()){kept=true;continue;}AreaStore.delete(m);}}
        File[] previous=new File(context.getFilesDir(),"engines").listFiles((dir,name)->name.startsWith("combined-"));
        if(previous!=null)for(File dir:previous)AreaStore.delete(dir);
        load();
    });}
    public void signal(){context.sendBroadcast(new Intent(EVENT).setPackage(context.getPackageName()));}
    private final ArrayDeque<String> logs=new ArrayDeque<>();
    public void message(String text){status=text;String clean=destination.isEmpty()?text:text.replace(destination,"[destination]");clean=clean.replaceAll("[-+]?[0-9]{1,3}\\.[0-9]{4,}","[coordinate]");String line=new java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.US).format(new java.util.Date())+" "+clean;synchronized(logs){if(logs.size()>=150)logs.removeFirst();logs.addLast(line);}LogUpload.add(context,(regionName==null||regionName.isEmpty()?line:line.replace(regionName,"[area]")).replaceFirst(" ","  Ride: ")+"\n");signal();}
    public String report(){try{JSONObject j=new JSONObject().put("app","Daanvia "+BuildInfo.VERSION).put("region_ready",ready).put("navigation_active",active).put("simulation",simulation).put("route_points",shape.size()).put("gps_age_seconds",fixAt==0?-1:(SystemClock.elapsedRealtime()-fixAt)/1000).put("offline_region",regionId).put("installed_regions",regions.size()).put("layout",layout).put("location_and_identifiers","omitted").put("ride_metrics",RideMetrics.forReport(context));synchronized(logs){j.put("log",new JSONArray(logs));}return j.toString(2);}catch(Exception e){return "Report unavailable";}}
    private String asset(String p)throws Exception{return read(context.getAssets().open(p));}
    private static String read(InputStream stream)throws IOException{try(InputStream in=stream){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toString("UTF-8");}}
    private String text(Region r,String file)throws Exception{return r.asset!=null?asset(r.asset+"/"+file):read(new FileInputStream(new File(r.dir,file)));}
    /** An area file to read piece by piece; the caller closes it. */
    private InputStream stream(Region r,String file)throws IOException{return new BufferedInputStream(r.asset!=null?context.getAssets().open(r.asset+"/"+file):new FileInputStream(new File(r.dir,file)),1<<16);}
    /** Reads a data file such as "lots.json" from the pack now shown ({@link #regionId}); FileNotFoundException when that pack has none. Off the UI thread; reload when {@link #regionVersion} changes. */
    public String regionText(String file)throws Exception{Region r=shown;if(r==null)throw new FileNotFoundException(file);return text(r,file);}
    private static Region region(JSONObject j,String asset,File dir)throws JSONException{
        JSONArray b=j.getJSONArray("bounds");double[] bounds={b.getDouble(0),b.getDouble(1),b.getDouble(2),b.getDouble(3)};JSONArray a=j.optJSONArray("areas");double[][] areas=null;
        if(a!=null){areas=new double[a.length()][];for(int i=0;i<a.length();i++){JSONArray x=a.getJSONArray(i);areas[i]=new double[]{x.getDouble(0),x.getDouble(1),x.getDouble(2),x.getDouble(3)};}}
        String name=AreaNames.of(j.optString("display_name",j.optString("name",j.getString("id"))),areas==null?Collections.singletonList(bounds):Arrays.asList(areas));
        return new Region(j.getString("id"),name,bounds,areas,asset,dir,j.optString("generation"),Collections.emptyList());}
    /** Packs unpacked in app storage (downloaded, or copied from a Play asset pack), then packs copied over USB to Android/data/…/files/regions, then the APK's own. The first copy of an id wins. */
    private List<Region> discover(){ArrayList<Region> list=new ArrayList<>();HashSet<String> ids=new HashSet<>();
        for(File base:new File[]{new File(context.getFilesDir(),"regions"),context.getExternalFilesDir("regions")}){File[] dirs=base==null?null:base.listFiles();if(dirs==null)continue;Arrays.sort(dirs);
            for(File d:dirs)try{if(d.getName().startsWith(AreaStore.TRASH)||d.getName().endsWith(".building"))continue;if(new File(d,"valhalla_tiles.tar").isFile()||new File(d,"valhalla").isDirectory())add(list,ids,region(new JSONObject(read(new FileInputStream(new File(d,"region.json")))),null,d));}catch(Exception e){android.util.Log.w("Daanvia","Skipping offline pack "+d.getName(),e);}}
        try{String[] bundled=context.getAssets().list("regions");if(bundled!=null){Arrays.sort(bundled);for(String n:bundled)add(list,ids,region(new JSONObject(asset("regions/"+n+"/region.json")),"regions/"+n,null));}}catch(Exception e){android.util.Log.w("Daanvia","Bundled packs unreadable",e);}
        return list;}
    private static void add(List<Region> list,Set<String> ids,Region r){if(ids.add(r.id))list.add(r);}
    /** Opens on the pack the phone was last located in, else the one shown last time, else the first. */
    private Region choose(List<Region> list){
        try{if(context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED||context.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED){
            android.location.LocationManager m=(android.location.LocationManager)context.getSystemService(Context.LOCATION_SERVICE);android.location.Location best=null;
            for(String p:m.getProviders(true)){android.location.Location l=m.getLastKnownLocation(p);if(l!=null&&(best==null||l.getTime()>best.getTime()))best=l;}
            if(best!=null){Region r=Region.at(list,best.getLatitude(),best.getLongitude());if(r!=null)return r;}}}catch(RuntimeException ignored){}
        String last=context.getSharedPreferences("offline-region",0).getString("shown","");for(Region r:list)if(r.id.equals(last))return r;return list.get(0);}
    /** Makes a pack the shown region: its map, directions and parking at once, its place names a moment later (see loadRest). Worker thread only. */
    private void display(Region r)throws Exception{
        JSONObject region=new JSONObject(text(r,"region.json"));
        JSONArray parkingList=new JSONArray(text(r,"parking.json"));
        minLon=r.bounds[0];minLat=r.bounds[1];maxLon=r.bounds[2];maxLat=r.bounds[3];regionName=r.name;wideRegion=AreaNames.big(Arrays.asList(r.areas));
        JSONObject demo=region.optJSONObject("demo");if(demo!=null){JSONArray f=demo.getJSONArray("from"),t=demo.getJSONArray("to");demoFrom=new double[]{f.getDouble(0),f.getDouble(1)};demoTo=new double[]{t.getDouble(0),t.getDouble(1)};demoName=demo.optString("name",demoName).replaceFirst("^Demo to ","");/* areas downloaded before 1.0.2 */}JSONArray hc=region.optJSONArray("home");home=hc!=null?new double[]{hc.getDouble(0),hc.getDouble(1)}:null;
        MapCells map=MapCells.open(home(r),source(r));cells=map;cellsVersion++;if(map!=null){roadIndex=new RoadTiles.Index(map);roadsFor=r;}else if(!active)roadIndex=new RoadTiles.Index();/* mid-ride the old roads stay until the next area's are ready (see followArea) */if(!active)places=Places.EMPTY;parking=parkingList;mergeSavedParking();
        shown=r;regionId=r.id;regionVersion++;context.getSharedPreferences("offline-region",0).edit().putString("shown",r.id).apply();
    }
    /** Place names and positions, streamed from places.json. */
    private Places places(Region r)throws IOException{
        ArrayList<String> names=new ArrayList<>();double[] la=new double[1024],lo=new double[1024];int n=0;
        try(InputStream in=stream(r,"places.json")){MapJson j=new MapJson(in);
            j.begin('[');while(j.more()){String name=null;double a=0,b=0;j.begin('{');while(j.more())switch(j.key()){case "name":if(j.peek()=='"')name=j.string();else j.skip();break;case "lat":a=j.number();break;case "lon":b=j.number();break;default:j.skip();}
                if(name==null)continue;if(n==la.length){la=Arrays.copyOf(la,n*2);lo=Arrays.copyOf(lo,n*2);}names.add(name);la[n]=a;lo[n]=b;n++;}}
        return new Places(names,Arrays.copyOf(la,n),Arrays.copyOf(lo,n));
    }
    /** Where a pack keeps its map by square: its own folder, or app storage for one inside the APK. */
    private File home(Region r){return r.dir!=null?r.dir:new File(context.getFilesDir(),"region-"+r.id);}
    /** What a pack's map was built from, so it is built again when those files change; "" for a download that came by square. */
    private static String source(Region r){File f=new File(r.dir,MapCells.ROADS_FILE);return r.asset!=null?"app "+BuildInfo.VERSION:f.isFile()?f.length()+":"+f.lastModified():"";}
    /** What a pack can do without at first: half a million place names take a few seconds. Background thread. */
    private void loadRest(Region r){
        loadRoads(r);
        try{if(shown!=r)return;Places p=places(r);p.index();if(shown==r){places=p;signal();}}catch(Throwable e){android.util.Log.w("Daanvia","Area places unavailable",e);}
    }
    /** Builds the map by square of a pack that came as whole files, after the pack is already usable. */
    private void loadRoads(Region r){
        try{File home=home(r);if(MapCells.open(home,source(r))==null){MapCells map=MapCells.build(home,r.areas,file->stream(r,file),source(r));
                if(shown==r){cells=map;roadIndex=new RoadTiles.Index(map);cellsVersion++;}}
            // A download from before 1.0.3: everything in these is in the new files now, in a fifth of the space.
            if(AreaStore.root(context).equals(home.getParentFile())){for(String file:MapCells.SOURCES)new File(home,file).delete();AreaStore.delete(new File(home,"road-tiles"));}
        }catch(Throwable e){android.util.Log.w("Daanvia","Area roads unavailable",e);}
        // Also after a failure: nothing more is coming, so a route waiting for these roads goes on without them.
        finally{if(shown==r){roadsFor=r;signal();}}
    }
    /** The area whose roads are in roadIndex; behind {@code shown} while the shown area's roads are still loading. */
    private volatile Region roadsFor;
    /** The shown area's roads can be read (or never will be), so nearestRoads can find the road beside a spot. */
    public boolean roadsReady(){Region r=shown;return r!=null&&roadsFor==r;}
    /** Longest a route waits for the area's roads, while an older download's map is built by square. */
    static final long ROADS_WAIT_MS=20000;
    /** Checks {@code ready} every {@code stepMs} until it holds (true) or {@code timeoutMs} has passed (false). */
    static boolean await(java.util.function.BooleanSupplier ready,long timeoutMs,long stepMs){
        long end=System.nanoTime()+timeoutMs*1_000_000L;
        while(!ready.getAsBoolean()){
            if(System.nanoTime()-end>=0)return false;
            try{Thread.sleep(stepMs);}catch(InterruptedException e){Thread.currentThread().interrupt();return false;}}
        return true;}
    /**
     * Whether a ride picked up after the phone closed the app can be routed now. It waits for the area's roads, since from
     * a spot off the router's roads (a parking lot, a lane) the route starts from the road beside the rider (fallback), and
     * for a sharp, current fix rather than the phone's minutes-old last-known spot. After {@code RESUME_FIX_WAIT_MS} of
     * waiting any fix from the last two minutes will do, so a weak signal still gets a route. {@code fixAgeMs} &lt; 0: no fix.
     */
    static boolean resumeCanPlan(boolean ready,boolean roadsReady,boolean routing,long fixAgeMs,float accuracy,long waitedMs){
        if(!ready||!roadsReady||routing||fixAgeMs<0)return false;
        return fixAgeMs<=12000&&accuracy<=50||waitedMs>=RESUME_FIX_WAIT_MS&&fixAgeMs<120000;}
    static final long RESUME_FIX_WAIT_MS=20000;
    /** Worker thread only. A bundled graph is copied out of the APK once (again when its bundled size changes); an unpacked pack's graph is read in place. */
    private Valhalla engine(Region r)throws Exception{Valhalla e=engines.get(r.id);if(e!=null)return e;
        CombinedGraph.prepare(r);
        File dir=new File(context.getFilesDir(),r.asset==null?"engines/"+r.id:"region-"+r.id);if(!dir.exists()&&!dir.mkdirs())throw new IOException("Cannot create offline storage");
        File tiles=r.asset==null?new File(r.dir,"valhalla_tiles.tar"):new File(dir,"valhalla_tiles.tar");
        if(r.asset!=null){JSONObject files=new JSONObject(text(r,"region.json")).optJSONObject("files");JSONObject spec=files==null?null:files.optJSONObject("valhalla_tiles.tar");long want=spec==null?-1:spec.optLong("bytes",-1);
            if(!tiles.exists()||want>0&&tiles.length()!=want){File temp=new File(dir,"tiles.part");try(InputStream in=context.getAssets().open(r.asset+"/valhalla_tiles.tar");FileOutputStream out=new FileOutputStream(temp)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.getFD().sync();}if(tiles.exists()&&!tiles.delete()||!temp.renameTo(tiles))throw new IOException("Cannot install region");}}
        String template;try{template=text(r,"valhalla-template.json");}catch(FileNotFoundException missing){template=asset("valhalla-template.json");}
        JSONObject cfg=new JSONObject(template);
        // A downloaded area is a folder of individual graph tiles merged from its cells; packs are a single tar.
        File tileDir=r.asset==null?new File(r.dir,"valhalla"):null;
        if(tileDir!=null&&tileDir.isDirectory()&&!tiles.isFile())cfg.getJSONObject("mjolnir").put("tile_dir",tileDir.getAbsolutePath()).remove("tile_extract");
        else cfg.getJSONObject("mjolnir").put("tile_extract",tiles.getAbsolutePath()).put("tile_dir",dir.getAbsolutePath());
        cfg.getJSONObject("mjolnir").remove("tile_url");
        File config=new File(dir,"valhalla.json");try(FileOutputStream out=new FileOutputStream(config)){out.write(cfg.toString().getBytes("UTF-8"));}
        // Only one merged engine at a time: a new one replaces the last instead of piling up.
        if(r.id.startsWith("combined-"))for(Iterator<Map.Entry<String,Valhalla>> it=engines.entrySet().iterator();it.hasNext();){Map.Entry<String,Valhalla> en=it.next();if(en.getKey().startsWith("combined-")&&!en.getKey().equals(r.id)){close(en.getValue());it.remove();}}
        e=new Valhalla(config.getAbsolutePath());engines.put(r.id,e);return e;}
    /** Look for installed packs again, after a download or removal. A ride in progress keeps its pack. */
    public void reload(){reload(null);}
    /** Re-scan installed areas and show {@code prefer} if given (a fresh download), else the best one for where the rider is. */
    public void reload(String prefer){worker.execute(()->{if(active){reloadAfterRide=true;return;}preferred=prefer;load();preferred=null;});}
    /** An area changed during a ride; it is read again once the ride ends. */
    private volatile boolean reloadAfterRide;
    private volatile String preferred;
    /** Show the downloaded area at a map position the rider is looking at, so panning into another area swaps its roads, search and parking in. One area is held in memory at a time. */
    public void showAt(double lat,double lon){if(!ready||active||routing)return;Region r=Region.at(regions,lat,lon);if(r==null||r==shown)return;
        worker.execute(()->{if(active||r==shown)return;try{display(r);routeRegion=r;message(regionName+" offline · choose a destination");roads.execute(()->loadRest(r));}catch(Throwable e){android.util.Log.e("Daanvia","Area switch failed",e);}});}
    /** Drops an area's router, done once this returns: the caller may then move or delete the area's files. */
    public java.util.concurrent.Future<?> forget(String id){return worker.submit(()->close(engines.remove(id)));}
    /** A dropped router holds its graph in native memory, which only closing frees. */
    private static void close(Valhalla e){if(e!=null)try{e.close();}catch(Exception ignored){}}
    private void load(){try{
        List<Region> found=discover();regions=Collections.unmodifiableList(found);
        if(found.isEmpty()){ready=false;noMap=true;shown=null;regionId="";regionVersion++;roadIndex=new RoadTiles.Index();cells=null;cellsVersion++;places=Places.EMPTY;parking=new JSONArray();message("No map installed");return;}
        noMap=false;
        Region first=null;if(preferred!=null)for(Region r:found)if(r.id.equals(preferred))first=r;if(first==null){android.content.SharedPreferences cam=context.getSharedPreferences("ui",0);if(cam.contains("cam_lat"))first=Region.at(found,cam.getFloat("cam_lat",0),cam.getFloat("cam_lon",0));}if(first==null)first=choose(found);display(first);routeRegion=first;engine(first);ready=true;message(regionName+" offline · choose a destination");Region load=first;roads.execute(()->loadRest(load));
    }catch(Throwable e){message("Offline region could not load: "+e.getClass().getSimpleName()+". Open Support.");android.util.Log.e("Daanvia","Offline load failed",e);}}
    public boolean inRegion(double a,double b){for(Region r:regions)if(r.contains(a,b))return true;return false;}
    volatile List<TripStop> tripStops=Collections.emptyList();
    private int passedStops;private int[] legEnds=new int[0];
    /** The place the ride ends at. {@link #destination} is the trip's own name when there are stops ("Trip to Bogo City"). */
    String placeName(){List<TripStop> trip=tripStops;return trip.isEmpty()?destination:trip.get(trip.size()-1).name;}
    public synchronized List<TripStop> remainingStops(){return new ArrayList<>(tripStops.subList(Math.min(passedStops,tripStops.size()),tripStops.size()));}
    public void plan(double a,double b,String name,boolean demo){
        plan(a,b,name,demo,Collections.emptyList());
    }
    void planTrip(List<TripStop> stops,String name){
        if(stops.isEmpty()||stops.size()>TripStop.MAX){message("Choose between 1 and "+TripStop.MAX+" stops");return;}
        TripStop end=stops.get(stops.size()-1);plan(end.lat,end.lon,name,false,new ArrayList<>(stops));
    }
    static final class Detour {final TripStop stop;final double meters,seconds;Detour(TripStop stop,double meters,double seconds){this.stop=stop;this.meters=meters;this.seconds=seconds;}}
    /** What each of these places near the rider would add to a trip as its first stop: only the way to the next stop changes, so only that is worked out. */
    void detours(TripStop next,List<TripStop> candidates,double fromLat,double fromLon,java.util.function.Consumer<List<Detour>> callback){
        final double factor=OFFLINE_TIME_ALLOWANCE;
        worker.execute(()->{List<Detour> found=new ArrayList<>();try{
            RoutePlan base=estimate(Collections.singletonList(next),fromLat,fromLon);
            for(TripStop candidate:candidates){if(active)break;try{RoutePlan route=estimate(Arrays.asList(candidate,next),fromLat,fromLon);found.add(new Detour(candidate,Math.max(0,route.meters-base.meters),Math.max(0,(route.seconds-base.seconds)*factor)));}catch(Exception unreachable){}}
            found.sort(java.util.Comparator.comparingDouble(d->d.seconds));
        }catch(Exception unavailable){}callback.accept(found);});
    }
    /** A trip worked out for the planner: its route, or else what keeps it from having one. */
    static final class TripPreview {
        final RoutePlan plan;final String problem;final boolean missingMap;
        private TripPreview(RoutePlan plan,String problem,boolean missingMap){this.plan=plan;this.problem=problem;this.missingMap=missingMap;}
    }
    /**
     * Works out a trip without touching the route on the map. Skipped when {@code wanted} says the planner has moved on:
     * stops are moved and added faster than a long trip is calculated. The answer comes on the router's own thread.
     */
    void preview(List<TripStop> stops,double fromLat,double fromLon,java.util.function.BooleanSupplier wanted,java.util.function.Consumer<TripPreview> done){
        worker.execute(()->{if(!wanted.getAsBoolean())return;TripPreview out;
            try{out=new TripPreview(estimate(stops,fromLat,fromLon),null,false);}
            catch(MissingMap e){out=new TripPreview(null,"Part of this trip is outside the maps on your phone.",true);}
            catch(Exception e){android.util.Log.w("Daanvia","No trip preview",e);out=new TripPreview(null,unreachable(stops,fromLat,fromLon,wanted),false);}
            done.accept(out);});
    }
    /** Which stop of a trip has no way to it, going one by one. */
    private String unreachable(List<TripStop> stops,double fromLat,double fromLon,java.util.function.BooleanSupplier wanted){
        double a=fromLat,b=fromLon;
        if(stops.size()>1)for(TripStop stop:stops){if(!wanted.getAsBoolean())break;
            try{estimate(Collections.singletonList(stop),a,b);}catch(Exception e){return "Daanvia can’t find a road to "+stop.name+". Remove it, or pick a spot on a road nearby.";}
            a=stop.lat;b=stop.lon;}
        return "Daanvia can’t find a road there. Try a spot on a road nearby.";
    }
    private static final class MissingMap extends IOException {MissingMap(){super("Missing offline coverage");}}
    private RoutePlan estimate(List<TripStop> stops,double fromLat,double fromLon)throws Exception{
        if(stops.isEmpty())throw new IllegalArgumentException("Choose a destination");TripStop end=stops.get(stops.size()-1);
        Region region=Region.pick(regions,fromLat,fromLon,end.lat,end.lon);
        if(region!=null)for(TripStop stop:stops)if(!region.contains(stop.lat,stop.lon)){region=null;break;}
        if(region==null)region=CombinedGraph.choose(new File(context.getFilesDir(),"combined-graphs"),regions,fromLat,fromLon,end.lat,end.lon);
        if(region==null)throw new MissingMap();
        for(TripStop stop:stops)if(!region.contains(stop.lat,stop.lon))throw new MissingMap();
        JSONObject response;
        try{response=visiting(region,fromLat,fromLon,stops,0,false);}
        catch(Throwable first){try{response=fallback(region,fromLat,fromLon,stops,first);}catch(Throwable none){throw new IOException("No offline route",none);}}
        return RoutePlan.options(response).get(0);
    }
    private void plan(double a,double b,String name,boolean demo,List<TripStop> stops){
        if(!ready){message("Wait for the offline region to finish loading");return;}
        if(routing){message("Route calculation in progress · wait before changing destination");return;}
        Region picked=Region.pick(regions,lat,lon,a,b);
        if(picked!=null)for(TripStop stop:stops)if(!picked.contains(stop.lat,stop.lon)){picked=null;break;}
        if(picked==null)picked=CombinedGraph.choose(new File(context.getFilesDir(),"combined-graphs"),regions,lat,lon,a,b);
        if(picked!=null)for(TripStop stop:stops)if(!picked.contains(stop.lat,stop.lon)){picked=null;break;}
        final Region r=picked;
        if(r==null){nextVia=null;followVia=null;shape=Collections.emptyList();routeChoices=Collections.emptyList();message(inRegion(a,b)&&inRegion(lat,lon)?"Start and destination need compatible offline maps. Update both areas to the same map build.":"Outside the installed offline regions. Download the start, destination and connecting areas.");return;}
        simulation=demo;destLat=a;destLon=b;destination=name;routeRegion=r;followVia=nextVia;  // a new destination drops an old resume point
        tripStops=Collections.unmodifiableList(stops);passedStops=0;
        final Region visible=r.parts.isEmpty()?r:Region.at(regions,a,b);
        if(visible!=null&&visible!=shown)worker.execute(()->{try{display(visible);}catch(Throwable e){android.util.Log.e("Daanvia","Region switch failed",e);}refreshParking();signal();roads.execute(()->loadRoads(visible));});else refreshParking();
        shape=Collections.emptyList();routeChoices=Collections.emptyList();route();
    }
    private synchronized void route(){route(true);}
    /** {@code headed}: a reroute may start in the rider's heading; false where turning back may be the way (a blocked road). */
    private synchronized void route(boolean headed){if(routing)return;final int token=++requestId;routing=true;message("Calculating on this phone…");final double a=lat,b=lon,c=destLat,d=destLon;
        // Moving (a reroute mid-ride, or a destination picked on the go): the route leaves the way the rider is heading, from
        // the carriageway they're on, instead of turning them back. Stopped (a pump), the router's closest road is right.
        headedFrom=headed&&!simulation&&headingLive&&speedMetersPerSecond>=3&&accuracy<35&&SystemClock.elapsedRealtime()-fixAt<5000?new double[]{a,b,bearing,accuracy,speedMetersPerSecond}:null;final Region region=routeRegion;final List<TripStop> stops=remainingStops();
        final double[] via=nextVia;nextVia=null;
        worker.execute(()->{boolean again=false;try{
            // A spot the router can't reach (a parking lot behind a private or customers-only road, the rider inside a gated
            // lot) would leave no route at all: try again from and to the nearest public road beside it, and only as the
            // very last resort with access rules off (the route card then says the place is inside a private subdivision).
            JSONObject response=null;boolean fellBack=false,usedPrivate=false;
            // A ride picked up after the phone closed the app goes through a point ahead on the route the rider chose.
            if(via!=null)try{response=request(region,a,b,via,stops,c,d,false);}catch(Throwable viaFailed){android.util.Log.w("Daanvia","Route through the chosen road failed",viaFailed);}
            if(response==null&&stops.size()>1){
                try{response=visiting(region,a,b,stops,0,false);}
                catch(Throwable first){fellBack=true;fallbackPrivate=false;response=fallback(region,a,b,stops,first);usedPrivate=fallbackPrivate;}
            }else if(response==null){
                try{response=routeBetween(region,a,b,c,d);}
                catch(Throwable first){fellBack=true;fallbackPrivate=false;response=fallback(region,a,b,c,d,first);usedPrivate=fallbackPrivate;}
            }
            List<RoutePlan> options=RoutePlan.options(response);
            for(RoutePlan option:options)Maneuvers.nameStops(option.maneuvers,stops);
            // Gates are counted here, on the worker, for every option: tapping a route choice then needs no work.
            float[] xy=gates(region);int[] counts=new int[options.size()];for(int i=0;i<counts.length;i++)counts[i]=gatesOn(options.get(i).shape,xy);
            for(RoutePlan option:options)structures(region,option);
            synchronized(this){if(token!=requestId)return;
                // A stop passed while this was calculating: the route still goes back to it, so calculate again.
                if(!stops.equals(remainingStops())){again=true;return;}
                tripStops=Collections.unmodifiableList(stops);passedStops=0;routeChoices=options;routeGates=counts;selectedRoute=0;lastFellBack=fellBack;lastPrivate=usedPrivate;applyRoute(options.get(0),counts[0]);}
            message((simulation?"Practice route ready · ":"Offline route ready · ")+destination);
        // A failed reroute keeps the old route, so guidance goes on and the next reroute is tried 12 s later.
        }catch(Throwable e){android.util.Log.w("Daanvia","No offline route",e);boolean riding;synchronized(this){if(token!=requestId)return;riding=active&&shape.size()>1;if(!riding){shape=Collections.emptyList();routeChoices=Collections.emptyList();}}message(riding?"Couldn't find a new route here · keeping the last one":"No offline route: "+e.getMessage());}finally{synchronized(this){if(token==requestId)routing=false;}if(again)route();signal();}});
    }
    /**
     * Marks the turns that go up onto an overpass or down into an underpass ("structure" in the maneuver), from the road
     * graph's bridge and tunnel flags. On the map an overpass and the road beside it are drawn on top of each other and
     * often share a name, so "keep left" alone was easy to miss; the turn card and the voice now name it.
     */
    private void structures(Region region,RoutePlan plan){
        if(plan.shape.size()<2||plan.shape.size()>30000)return;
        boolean anyFork=false;for(int i=0;i<plan.maneuvers.length()&&!anyFork;i++)anyFork=Maneuvers.fork(plan.maneuvers.optJSONObject(i)==null?0:plan.maneuvers.optJSONObject(i).optInt("type"));
        if(!anyFork)return;  // nothing to label: skip the lookup, which costs time on every reroute
        try{
            JSONArray points=new JSONArray();for(double[] p:plan.shape)points.put(new JSONObject().put("lat",p[0]).put("lon",p[1]));
            JSONObject req=new JSONObject().put("shape",points).put("costing","motor_scooter").put("shape_match","edge_walk")
                .put("filters",new JSONObject().put("action","include").put("attributes",new JSONArray().put("edge.bridge").put("edge.tunnel").put("edge.begin_shape_index").put("edge.end_shape_index")));
            JSONArray edges=new JSONObject(engine(region).traceAttributesRaw(req.toString())).optJSONArray("edges");
            if(edges==null)return;
            for(int i=0;i<plan.maneuvers.length();i++){JSONObject m=plan.maneuvers.getJSONObject(i);
                if(!Maneuvers.fork(m.optInt("type")))continue;int at=m.optInt("begin_shape_index",-1);if(at<1||at>=plan.cumulative.length)continue;
                // Up to the next turn, and at most 300 m on.
                int limit=i+1<plan.maneuvers.length()?plan.maneuvers.getJSONObject(i+1).optInt("begin_shape_index",at):plan.shape.size()-1;
                while(limit>at&&plan.cumulative[Math.min(limit,plan.cumulative.length-1)]-plan.cumulative[at]>300)limit--;
                String kind=structureAt(edges,at,limit);if(kind!=null)m.put("structure",kind);}
        }catch(Throwable e){android.util.Log.w("Daanvia","Overpass check skipped",e);}
    }
    /**
     * "overpass" or "underpass" when, from the turn at shape point {@code at} up to {@code limit}, the route goes onto a
     * bridge or into a tunnel it wasn't on before the turn; else null. A ramp up to a flyover usually starts at ground
     * level, so the stretch after the turn counts, not just its first road.
     */
    static String structureAt(JSONArray edges,int at,int limit){
        if(at<1)return null;JSONObject before=null;
        for(int i=0;i<edges.length();i++){JSONObject e=edges.optJSONObject(i);if(e!=null&&e.optInt("begin_shape_index",-1)<at&&at<=e.optInt("end_shape_index",-1))before=e;}
        boolean wasBridge=before!=null&&before.optBoolean("bridge"),wasTunnel=before!=null&&before.optBoolean("tunnel");
        for(int i=0;i<edges.length();i++){JSONObject e=edges.optJSONObject(i);if(e==null)continue;int b=e.optInt("begin_shape_index",-1);
            if(b<at||b>limit)continue;
            if(e.optBoolean("bridge")&&!wasBridge)return "overpass";
            if(e.optBoolean("tunnel")&&!wasTunnel)return "underpass";}
        return null;
    }
    /** A route from the rider through an optional pass-through point and the stops (or to the destination). */
    private JSONObject request(Region region,double a,double b,double[] via,List<TripStop> stops,double c,double d,boolean anyAccess)throws Exception{
        JSONArray locations=new JSONArray().put(new JSONObject().put("lat",a).put("lon",b).put("type","break"));
        if(via!=null)locations.put(new JSONObject().put("lat",via[0]).put("lon",via[1]).put("type","through"));
        if(stops.isEmpty())locations.put(new JSONObject().put("lat",c).put("lon",d).put("type","break"));else for(TripStop stop:stops)locations.put(stop.json());
        return avoiding(region,RouteRequest.through(locations,false,anyAccess),a,b);}
    /** A route from the rider through every stop, leaving from any road within {@code near} metres of them (0: the closest). */
    private JSONObject visiting(Region region,double a,double b,List<TripStop> stops,int near,boolean anyAccess)throws Exception{
        JSONArray locations=new JSONArray().put(new JSONObject().put("lat",a).put("lon",b).put("type","break"));for(TripStop stop:stops)locations.put(stop.json());
        JSONObject req=RouteRequest.through(locations,false,anyAccess);return avoiding(region,near>0?RouteRequest.startingWithin(req,near):req,a,b);}
    /**
     * The same way out for a trip with several stops as {@link #fallback(Region,double,double,double,double,Throwable)} has for
     * one: the rider may be on a scrap of road (a compound, a parking aisle), or a stop may be, or both; access rules are
     * only dropped when nothing else works.
     */
    private JSONObject fallback(Region region,double a,double b,List<TripStop> stops,Throwable first)throws Throwable{
        try{return visiting(region,a,b,stops,100,false);}catch(Throwable ignored){}
        List<TripStop> roads=toRoads(stops);
        for(int near:new int[]{0,100})try{return visiting(region,a,b,roads,near,false);}catch(Throwable ignored){}
        for(int near:new int[]{0,100})try{JSONObject r=visiting(region,a,b,stops,near,true);fallbackPrivate=true;return r;}catch(Throwable ignored){}
        throw first;}
    /** Each stop moved to the nearest public road within 300 m, keeping its name; a stop with none stays where it is. */
    private List<TripStop> toRoads(List<TripStop> stops){List<TripStop> out=new ArrayList<>();
        for(TripStop stop:stops){List<double[]> near=nearestRoads(stop.lat,stop.lon,1,300);out.add(near.isEmpty()?stop:new TripStop(stop.name,near.get(0)[0],near.get(0)[1]));}return out;}
    private volatile double[] nextVia;private boolean lastFellBack,lastPrivate,fallbackPrivate;private volatile int[] routeGates=new int[0];
    /** For picking a ride up again: route the next calculation through this point (see chosenVia). */
    void resumeVia(double[] via){nextVia=via;followVia=via;}
    /** The chosen-route point a resumed ride was routed through, kept until the rider passes it. */
    private volatile double[] followVia;
    /**
     * While riding a route the rider chose over the quickest one: a point ahead on it (halfway along what's left, at most
     * 5 km on), so a ride picked up after the phone closed the app follows the same roads. Null on the quickest route or
     * near the end.
     */
    public synchronized double[] chosenVia(){
        List<double[]> route=shape;double[] cum=cumulative;if(route.size()<2||cum.length!=route.size())return null;
        int from=Math.min(progress,route.size()-1);
        // After a resume the route is the only option, so keep the point it was routed through until the rider passes it.
        if(selectedRoute<=0){double[] v=followVia;if(v==null||routeChoices.size()>1)return null;
            int near=from;double best=Double.MAX_VALUE;for(int i=from;i<route.size();i++){double d=GeoMath.distance(v[0],v[1],route.get(i)[0],route.get(i)[1]);if(d<best){best=d;near=i;}}
            if(best>300||near<=from+1){followVia=null;return null;}return v;}
        // The point ahead on the chosen route farthest from the quickest one: where they really differ (they often share
        // the first stretch, and a point there would bring the quickest route back).
        List<double[]> quickest=routeChoices.isEmpty()?Collections.emptyList():routeChoices.get(0).shape;if(quickest.isEmpty())return null;
        int stepA=Math.max(1,(route.size()-from)/120),stepB=Math.max(1,quickest.size()/300);double far=0;double[] pick=null;
        for(int i=from;i<route.size();i+=stepA){double[] p=route.get(i);double near=Double.MAX_VALUE;
            for(int j=0;j<quickest.size();j+=stepB){double d=GeoMath.distance(p[0],p[1],quickest.get(j)[0],quickest.get(j)[1]);if(d<near)near=d;}
            if(near>far){far=near;pick=p;}}
        return far>150?pick:null;
    }
    private JSONObject routeBetween(Region region,double a,double b,double c,double d)throws Exception{
        return avoiding(region,RouteRequest.between(a,b,c,d,!active),a,b);}
    private JSONObject leavingNear(Region region,double a,double b,double c,double d)throws Exception{
        return avoiding(region,RouteRequest.startingWithin(RouteRequest.between(a,b,c,d,!active),100),a,b);}
    /**
     * Runs a route request keeping away from roads the rider marked blocked (RoadBlocks) or reported closed (Closures) and, mid-ride, leaving the way the
     * rider is heading. Whatever can't work is dropped in this order: the heading first, then the blocks (a block right at
     * the start or the destination), so a road marked blocked only comes back when there is no other way at all.
     */
    private JSONObject avoiding(Region region,JSONObject req,double a,double b)throws Exception{
        double[] h=headedFrom;JSONObject headed=null;
        if(h!=null&&h[0]==a&&h[1]==b){headed=new JSONObject(req.toString());RouteRequest.headed(headed.getJSONArray("locations").getJSONObject(0),h[2],(float)h[3],(float)h[4]);}
        JSONArray blocks=avoided(region,req,a,b);ArrayList<JSONObject> tries=new ArrayList<>();
        if(blocks.length()>0){if(headed!=null)tries.add(new JSONObject(headed.toString()).put("exclude_locations",blocks));tries.add(new JSONObject(req.toString()).put("exclude_locations",blocks));}
        if(headed!=null)tries.add(headed);
        for(JSONObject t:tries)try{return run(region,t);}catch(Throwable failed){android.util.Log.w("Daanvia","Route attempt failed; trying with fewer conditions",failed);}
        return run(region,req);}
    /** The roads a request keeps off. Only those on downloaded maps: the router drops the whole list over one it can't place. */
    private JSONArray avoided(Region region,JSONObject req,double a,double b)throws JSONException{
        JSONArray at=req.getJSONArray("locations");JSONObject end=at.getJSONObject(at.length()-1);double c=end.getDouble("lat"),d=end.getDouble("lon");
        JSONArray out=new JSONArray();JSONArray marked=RoadBlocks.onTrip(context,a,b,c,d);
        for(int i=marked.length()-1;i>=0&&out.length()<50-Closures.MAX_AVOIDED;i--){JSONObject m=marked.getJSONObject(i);if(region.contains(m.getDouble("lat"),m.getDouble("lon")))out.put(m);}
        int listed=0;for(Closures.Closure x:Closures.current(context))if(x.closed&&listed<Closures.MAX_AVOIDED&&region.contains(x.lat,x.lon)&&Closures.nearTrip(x.lat,x.lon,a,b,c,d)){out.put(new JSONObject().put("lat",x.lat).put("lon",x.lon));listed++;}
        return out;}
    /** Where the rider was, and their heading, when the reroute running now was asked for; null when not moving. */
    private volatile double[] headedFrom;
    private JSONObject run(Region region,JSONObject req)throws Exception{JSONObject response=new JSONObject(engine(region).routeRaw(req.toString()));response.getJSONObject("trip");return response;}
    /**
     * The rider says the road ahead is blocked: the route's next stretch (about 25 m on, past the junction they're at) is
     * remembered as blocked, and a new route is found from where they are, which may mean turning back.
     */
    public void blockAhead(){
        double la,lo;
        synchronized(this){
            if(!active||shape.size()<2){la=lat;lo=lon;}
            else{int i=Math.min(progress,shape.size()-1);double[] cum=cumulative;
                if(cum.length==shape.size()){double want=cum[i]+25;while(i<shape.size()-1&&cum[i]<want)i++;}
                la=shape.get(i)[0];lo=shape.get(i)[1];}
            lastReroute=SystemClock.elapsedRealtime();offRoute=0;
            // A reroute already running was asked without this block: drop it, so the new one goes around the block.
            requestId++;routing=false;
        }
        RoadBlocks.add(context,la,lo);
        message("Road marked as blocked · finding another way");
        route(false);
    }
    /** Preview changes update the exact geometry and maneuvers used by phone, voice and TFT. */
    public synchronized void selectRoute(int index){
        if(active||routing||index<0||index>=routeChoices.size()||index==selectedRoute)return;
        selectedRoute=index;int[] counts=routeGates;applyRoute(routeChoices.get(index),index<counts.length?counts[index]:0);signal();
    }
    private void applyRoute(RoutePlan plan,int gateCount){
        shape=plan.shape;maneuvers=plan.maneuvers;routeTurns=plan.maneuvers;joinTurns=null;joinKey="";joinGap=0;cumulative=plan.cumulative;
        legEnds=plan.legEnds;
        cumTime=sectionTimes(cumulative,maneuvers,plan.seconds);maneuver=0;progress=0;arrived=false;offRoute=0;matched=false;
        // A route from a pump or a parking space starts on the road beside it: waiting there is not leaving the route.
        startGap=RouteSnap.gapTo(shape,cumulative,lat,lon,300);if(!active)snap.reset();
        routeMeters=plan.meters;remaining=routeMeters;routeSeconds=plan.seconds;seconds=routeSeconds*OFFLINE_TIME_ALLOWANCE;
        instruction="Route ready";gates=gateCount;privateRoad=lastPrivate;
        double[] first=shape.get(0),end=shape.get(shape.size()-1);
        // Only a fallback route can stop short of the place or start away from the rider; a big building or campus whose
        // pin is far from any road is a normal route and gets no warning.
        endsShort=lastFellBack&&!lastPrivate?GeoMath.distance(end[0],end[1],destLat,destLon):0;
        startsShort=lastFellBack?GeoMath.distance(first[0],first[1],lat,lon):0;
        roadNotice=Closures.notice(Closures.on(shape,Closures.current(context)));
        coverageGap=null;for(double[] point:shape)if(!inRegion(point[0],point[1])){coverageGap=point;break;}
    }
    /**
     * The router couldn't reach the exact spot: it lay on a scrap of road it can't get to, typically a private lane or a
     * customers-only drive beside the place (the router then reports "search exhausted"). Try the nearest few streets
     * around it instead, named streets first (they are rarely private), then from the nearest street to the rider, then
     * the nearest road within 1.5 km that the router can reach (the route then stops short and the route card says how
     * far). Access checks stay enabled for every attempt. An inaccessible endpoint never disables route access rules.
     */
    private JSONObject fallback(Region region,double a,double b,double c,double d,Throwable first)throws Throwable{
        // The rider may be the one on a scrap of road (a parking aisle, a compound). The router finds the other roads around
        // them itself: nearestRoads knows only the area on screen, which on a trip across two areas is the destination's.
        try{return leavingNear(region,a,b,c,d);}catch(Throwable ignored){}
        for(double[] to:nearestRoads(c,d,4,300))try{return routeBetween(region,a,b,to[0],to[1]);}catch(Throwable ignored){}
        List<double[]> froms=nearestRoads(a,b,2,300),tos=nearestRoads(c,d,2,300);
        for(double[] to:tos)try{return leavingNear(region,a,b,to[0],to[1]);}catch(Throwable ignored){}
        for(double[] from:froms)for(double[] to:tos)try{return routeBetween(region,from[0],from[1],to[0],to[1]);}catch(Throwable ignored){}
        for(double[] to:nearestRoads(c,d,12,1500)){if(to[2]<260)continue;try{return routeBetween(region,a,b,to[0],to[1]);}catch(Throwable ignored){}}
        // Last resort: nothing public reaches the place (a home deep inside a gated village), so ignore access rules.
        try{JSONObject r=request(region,a,b,null,Collections.emptyList(),c,d,true);fallbackPrivate=true;return r;}catch(Throwable ignored){}
        throw first;}
    private volatile Region gatesFor;private volatile float[] gateXY=new float[0];
    /** The area's gate points (gates.json: gates, lift gates and guardhouse barriers that aren't open to all), as lat,lon pairs. Worker thread. */
    private float[] gates(Region r){if(r==gatesFor)return gateXY;float[] xy=new float[0];
        try{int n=0;for(Region part:r.parts.isEmpty()?Collections.singletonList(r):r.parts)try(InputStream in=stream(part,"gates.json")){MapJson j=new MapJson(in);j.begin('[');while(j.more()){float la=Float.NaN,lo=Float.NaN;j.begin('{');while(j.more())switch(j.key()){case "lat":la=(float)j.number();break;case "lon":lo=(float)j.number();break;default:j.skip();}if(n==xy.length)xy=Arrays.copyOf(xy,Math.max(256,n*2));xy[n++]=la;xy[n++]=lo;}}catch(FileNotFoundException ignored){}xy=Arrays.copyOf(xy,n);}
        catch(Exception ignored){}  // areas downloaded before gates were mapped have none
        gatesFor=r;gateXY=xy;return xy;}
    /** Conservative geometry matches, not a count of guardhouses. A nearby driveway gate is not a route crossing.
     * Require a gate at an interior router vertex (2 m allows stored coordinate rounding), with the path passing
     * through it rather than merely ending or turning back there. Duplicate points at one entrance count once. */
    static int gatesOn(List<double[]> route,float[] xy){
        if(route.size()<3||xy.length==0)return 0;
        double minLat=90,maxLat=-90,minLon=180,maxLon=-180;
        for(double[] p:route){minLat=Math.min(minLat,p[0]);maxLat=Math.max(maxLat,p[0]);minLon=Math.min(minLon,p[1]);maxLon=Math.max(maxLon,p[1]);}
        double pad=0.0003;ArrayList<double[]> found=new ArrayList<>();
        for(int i=0;i+1<xy.length;i+=2){
            double la=xy[i],lo=xy[i+1];if(!Double.isFinite(la)||!Double.isFinite(lo))continue;
            if(la<minLat-pad||la>maxLat+pad||lo<minLon-pad||lo>maxLon+pad)continue;
            boolean crossing=false;
            for(int j=1;j+1<route.size()&&!crossing;j++){
                double[] at=route.get(j);if(Math.abs(at[0]-la)>3e-5||Math.abs(at[1]-lo)>3e-5||GeoMath.distance(la,lo,at[0],at[1])>2)continue;  // a cheap box (about 3 m) before the trigonometry
                int before=j-1,after=j+1;
                while(before>=0&&GeoMath.distance(la,lo,route.get(before)[0],route.get(before)[1])<6)before--;
                while(after<route.size()&&GeoMath.distance(la,lo,route.get(after)[0],route.get(after)[1])<6)after++;
                if(before<0||after>=route.size())continue;
                double[] a=route.get(before),b=route.get(after);double k=Math.cos(Math.toRadians(la));
                // Through the gate, straight on or turning (up to about 150 degrees, as into a subdivision's mouth), but
                // not in and back out the same way.
                double ax=(a[1]-lo)*k,ay=a[0]-la,bx=(b[1]-lo)*k,by=b[0]-la,na=Math.hypot(ax,ay),nb=Math.hypot(bx,by);
                crossing=na>0&&nb>0&&(ax*bx+ay*by)/(na*nb)<0.87;
            }
            if(!crossing)continue;
            boolean seen=false;for(double[] f:found)if(GeoMath.distance(f[0],f[1],la,lo)<40){seen=true;break;}
            if(!seen)found.add(new double[]{la,lo});
        }
        return found.size();
    }
    /** Possible mapped gate crossings on the chosen route; map points cannot establish staffed guardhouses. */
    public volatile int gates;public volatile boolean privateRoad;
    /** Roadworks, or a closure with no way around, on the chosen route (Closures.notice); "" for none. */
    volatile String roadNotice="";
    /** How far from the destination the route stops, in metres, when the router couldn't reach the place itself. */
    public volatile double endsShort,startsShort;
    public volatile double[] coverageGap;
    private volatile boolean displayLoading;
    private void followArea(double lat,double lon){
        if(displayLoading)return;Region next=Region.at(regions,lat,lon);if(next==null||next==shown)return;
        displayLoading=true;worker.execute(()->{try{if(active){display(next);refreshParking();signal();roads.execute(()->{loadRest(next);signal();});}}catch(Exception e){android.util.Log.w("Daanvia","Could not show next area",e);}finally{displayLoading=false;}});
    }
    /** The closest point on each of the nearest public-looking streets within {@code radius} m, nearest first, a named street counting 40 m closer. */
    private List<double[]> nearestRoads(double lat,double lon,int max,double radius){
        // Right after launch the roads are still loading and an empty index finds nothing, so a route from a spot off the
        // router's roads failed outright. Mid-ride the last area's roads stay in the index, so a reroute doesn't wait.
        if(!active)await(this::roadsReady,ROADS_WAIT_MS,100);
        ArrayList<double[]> found=new ArrayList<>();
        for(Road r:roadIndex.near(lat,lon,radius)){
            if(Branches.MINOR.contains(r.kind))continue;double bestD=radius;double[] best=null;
            for(int i=0;i+1<r.size();i++){double[] p={r.lat(i),r.lon(i)},q={r.lat(i+1),r.lon(i+1)};double dist=GeoMath.segmentDistance(lat,lon,p,q);if(dist<bestD){bestD=dist;best=GeoMath.project(lat,lon,p,q);}}
            if(best!=null)found.add(new double[]{best[0],best[1],bestD-(r.name.isEmpty()?0:40)});}
        found.sort((x,y)->Double.compare(x[2],y[2]));
        return found.size()>max?new ArrayList<>(found.subList(0,max)):found;}
    /** No usable GPS fix right now (none yet, over 12 s old, or rougher than 50 m); never during a simulation. */
    public boolean gpsStale(){return !simulation&&(fixAt==0||SystemClock.elapsedRealtime()-fixAt>12000||accuracy>50);}
    public synchronized void stop(){nextVia=null;followVia=null;snap.reset();joinGap=0;active=false;simulation=false;arrived=false;fixAt=0;accuracy=999;requestId++;routing=false;shape=Collections.emptyList();routeChoices=Collections.emptyList();context.getSharedPreferences("ui",0).edit().remove("ride").apply();instruction="Choose a destination";message("Ride ended · tracking stopped");if(reloadAfterRide){reloadAfterRide=false;reload();}}
    public void update(double a,double b,float acc,float direction,boolean demo){update(a,b,acc,direction,demo,SystemClock.elapsedRealtime());}
    /** {@code takenAt} is when the fix was taken (elapsedRealtime). Outside a ride any fix places the rider, however rough; during a ride only sharp ones count. */
    public synchronized void update(double a,double b,float acc,float direction,boolean demo,long takenAt){
        accuracy=acc;if(acc>50&&!demo&&active){signal();return;}lat=a;lon=b;bearing=direction;fixAt=Math.max(1,takenAt);
        viewLat=a;viewLon=b;viewBearing=direction;snapped=false;
        // Remembered so the day/night look matches the rider's sky before the next fix (see Gabi.resolve).
        if(!demo&&SystemClock.elapsedRealtime()-savedFixAt>600000){savedFixAt=SystemClock.elapsedRealtime();context.getSharedPreferences("ui",0).edit().putFloat("fix_lat",(float)a).putFloat("fix_lon",(float)b).apply();}
        List<double[]> route=shape;
        // Also in a free ride, which has no route: the bike display's roads and the street name follow into the next area.
        if(active)followArea(a,b);
        if(!active||route.size()<2){nameStreet(a,b,direction,acc);signal();return;}
        // Match the rider to the route a few hundred metres ahead at most, and count a stretch running against the rider's
        // heading as farther away: on a divided road the lanes back from a U-turn slot lie metres away, and matching them
        // would jump past the U-turn.
        double best=Double.MAX_VALUE,score=Double.MAX_VALUE,bestBearing=direction;int nearest=progress;double[] cum=cumulative;boolean measured=cum.length==route.size();
        double reach=measured?cum[Math.min(progress,cum.length-1)]+400:Double.MAX_VALUE;
        for(int i=Math.max(0,progress-8);i<route.size()-1;i++){if(measured&&cum[i]>reach)break;double[] p=route.get(i),q=route.get(i+1);double distance=GeoMath.segmentDistance(a,b,p,q);
            double sc=distance+(GeoMath.angleBetween(GeoMath.bearing(p,q),direction)>100?25:0);if(sc<score){score=sc;best=distance;nearest=i;bestBearing=GeoMath.bearing(p,q);}}
        // The rider's course against the route there; unknown (NaN) when stopped, where the bearing is kept from before.
        float speed=demo?8:speedMetersPerSecond;double diff=demo||headingLive?GeoMath.angleBetween(bestBearing,direction):Double.NaN;
        // Off the route (RouteSnap.offRouteFixes): turned into a side street (2 fixes, about 25 m in), riding it the wrong
        // way (4), or far off (3). Waiting at a pump or in a lot doesn't count, nor the gap the route started with.
        int off=demo?0:RouteSnap.offRouteFixes(best,diff,acc,speed,matched,startGap);boolean turnedOff=off==2;
        if(best<Math.max(45,acc)&&!turnedOff){progress=Math.max(progress,nearest);matched=true;}
        if(off==0)offRoute=0;
        // A stop is passed once the rider reaches its point on the road (the end of its leg), however far the pin sits
        // from the road (inside a mall or a big lot).
        while(passedStops<tripStops.size()-1&&passedStops<legEnds.length&&progress>=legEnds[passedStops]-1){
            int end=Math.min(legEnds[passedStops],route.size()-1);double[] at=route.get(end);
            if(progress<legEnds[passedStops]&&GeoMath.distance(a,b,at[0],at[1])>45)break;passedStops++;
        }
        // Draw the rider on the road being followed, pointing along it, like car navigation does, only while the fix is on
        // it (RouteSnap: close, and heading its way when moving). At a pump or in a lot the arrow shows the real spot, with
        // a dotted line to where the rider joins the route.
        double[] p1=route.get(nearest),p2=route.get(Math.min(nearest+1,route.size()-1));double[] onRoute=GeoMath.project(a,b,p1,p2);
        if(!turnedOff&&snap.update(best,diff,acc,speed)){viewLat=onRoute[0];viewLon=onRoute[1];if(p1!=p2)viewBearing=GeoMath.bearing(p1,p2);snapped=true;joinGap=0;}
        else{if(turnedOff)snap.reset();joinIndex=nearest;joinLat=onRoute[0];joinLon=onRoute[1];joinGap=best;}
        if(off>0&&!arrived&&GeoMath.distance(a,b,destLat,destLon)>150){offRoute++;if(offRoute>=off&&!routing&&SystemClock.elapsedRealtime()-lastReroute>(turnedOff?5000:12000)){lastReroute=SystemClock.elapsedRealtime();offRoute=0;route();}}
        // Distance and time left: to the next route point, then the rest from the running totals. The time left adds up
        // the router's own times for the stretches still ahead, so a slow city stretch near the end counts as slow.
        int nxt=Math.min(progress+1,route.size()-1);double toNext=GeoMath.distance(a,b,route.get(nxt)[0],route.get(nxt)[1]);double[] ct=cumTime;double rem,remSecs;
        if(measured&&ct.length==route.size()){rem=toNext+cum[cum.length-1]-cum[nxt];int prev=Math.max(0,nxt-1);double segLen=cum[nxt]-cum[prev];
            remSecs=ct[ct.length-1]-ct[nxt]+(segLen>0?toNext*(ct[nxt]-ct[prev])/segLen:0);}
        else{rem=toNext;for(int i=nxt;i<route.size()-1;i++)rem+=GeoMath.distance(route.get(i)[0],route.get(i)[1],route.get(i+1)[0],route.get(i+1)[1]);remSecs=routeMeters>0?routeSeconds*rem/routeMeters:0;}
        remaining=rem;seconds=remSecs*OFFLINE_TIME_ALLOWANCE;
        try{
            JSONArray turns=routeTurns;
            int next=0;for(int i=0;i<turns.length();i++)if(turns.getJSONObject(i).optInt("begin_shape_index")>progress){next=i;break;}
            if(next==0)next=Math.max(0,turns.length()-1);JSONObject m=turns.optJSONObject(next);/* null for a route without maneuvers: arrival below still counts */int at=m==null?route.size()-1:Math.min(route.size()-1,m.optInt("begin_shape_index"));double[] prefix=cumulative;int ahead=Math.min(progress+1,route.size()-1);distanceToTurn=at>=ahead&&prefix.length==route.size()?GeoMath.distance(a,b,route.get(ahead)[0],route.get(ahead)[1])+prefix[at]-prefix[ahead]:0;instruction=m==null?"Continue":m.optString("instruction","Continue");
            // Near the picked point, or at the route's end where the road stops short of a pin inside a campus or mall.
            double[] end=route.get(route.size()-1);
            // Also when the route's last stretch is being ridden past its end at the matcher's own tolerance: on a divided
            // road the end can sit in the far carriageway, 40 m away, where "35 m left" never came and no reroute is asked for.
            boolean atEnd=progress>=route.size()-2&&best<Math.max(45,acc)&&(GeoMath.distance(a,b,end[0],end[1])<Math.max(50,acc)||GeoMath.distance(a,b,destLat,destLon)<60);
            if(arrived||atEnd||rem<35&&(GeoMath.distance(a,b,destLat,destLon)<45||GeoMath.distance(a,b,end[0],end[1])<30)){instruction="Destination nearby";
                if(!arrived){arrived=true;context.getSharedPreferences("ui",0).edit().remove("ride").apply();message((demo?"Practice ride · ":"")+"Destination nearby");}}
            // Off the road (a pump, a car park): the first thing to do is get onto the route, so that is the turn shown, said
            // and sent to the bike, worked out from where the rider is ("Turn left onto D.M. Cortes Avenue"), with the
            // route's next turn after it. The router's own start ("Drive southwest") never says which way to turn out.
            double[] here={a,b};double toJoin=demo||headingLive?GeoMath.angleBetween(direction,GeoMath.bearing(here,onRoute)):Double.NaN;
            if(!arrived&&RouteSnap.joining(snapped,best,diff,toJoin,acc,speed)){
                int type=joinType=RouteSnap.joinType(GeoMath.bearing(here,onRoute),RouteSnap.roadBearing(route,nearest,onRoute),joinType);
                String street=Maneuvers.road(turns.optJSONObject(RouteSnap.turnAt(turns,nearest)));
                String key=type+"|"+street+"|"+next+"|"+System.identityHashCode(turns);
                if(!key.equals(joinKey)||joinTurns==null){joinKey=key;joinTurns=RouteSnap.withJoin(turns,next,type,street,nearest);}
                maneuvers=joinTurns;maneuver=next;distanceToTurn=best;instruction=RouteSnap.joinText(type,street);
            }else{maneuvers=turns;maneuver=next;joinType=0;}
        }catch(JSONException ignored){}signal();
    }
    private long streetAt,streetFound;
    /** Names the road under the rider, at most every 2 s: the nearest named road line within 30 m running their way. */
    private void nameStreet(double lat,double lon,float direction,float acc){
        long now=SystemClock.elapsedRealtime();if(now-streetAt<2000||acc>40)return;streetAt=now;
        // Moving: the road running the rider's way (either way); a cross street at a junction is the closer line for a moment.
        String found=Branches.nearestNamed(lat,lon,roadIndex,30,speedMetersPerSecond>2?direction:Float.NaN,null);String best=found==null?"":found;
        // Nothing named for a moment (a junction, an unnamed lane): the last name holds for 10 s.
        if(!best.isEmpty()){street=best;streetFound=now;}else if(now-streetFound>10000)street="";
    }
    private void refreshParking(){ArrayList<JSONObject> list=new ArrayList<>();for(int i=0;i<parking.length();i++){JSONObject p=parking.optJSONObject(i);if(p!=null&&GeoMath.distance(p.optDouble("lat"),p.optDouble("lon"),destLat,destLon)<=350)list.add(p);}list.sort((a,b)->Double.compare(GeoMath.distance(a.optDouble("lat"),a.optDouble("lon"),destLat,destLon),GeoMath.distance(b.optDouble("lat"),b.optDouble("lon"),destLat,destLon)));nearbyParking=Collections.unmodifiableList(list.size()>8?new ArrayList<>(list.subList(0,8)):list);}
    private void mergeSavedParking(){try{JSONArray saved=new JSONArray(context.getSharedPreferences("parking-local",0).getString("records","[]"));for(int i=0;i<saved.length();i++)parking.put(saved.getJSONObject(i));}catch(JSONException ignored){}}
    public synchronized void saveParking(double a,double b,String name,String amount,String basis,boolean entrance)throws Exception{
        JSONObject lot=new JSONObject().put("id",UUID.randomUUID().toString()).put("lat",a).put("lon",b).put("name",name).put("source","Owner-entered").put("motorcycle",true).put("entrance_confirmed",entrance);
        if(!amount.trim().isEmpty()){java.math.BigDecimal price=new java.math.BigDecimal(amount.trim());if(price.signum()<0||price.compareTo(new java.math.BigDecimal("100000"))>0)throw new IllegalArgumentException("Invalid parking fee");lot.put("price_label","₱"+price.stripTrailingZeros().toPlainString()+" / "+basis).put("verified_at",System.currentTimeMillis());}
        JSONArray saved=new JSONArray(context.getSharedPreferences("parking-local",0).getString("records","[]"));saved.put(lot);context.getSharedPreferences("parking-local",0).edit().putString("records",saved.toString()).apply();parking.put(lot);refreshParking();signal();
    }
    private String fitStore(){String raw=context.getSharedPreferences("saved-bike",0).getString("qr","");try{QrProfile p=QrProfile.parse(raw);return "display-fit-"+Integer.toHexString((p.mac+"/"+p.ssid+"/"+p.model).hashCode());}catch(Exception e){return "display-fit-generic";}}
    /**
     * What the bike told us about its screen, kept per bike: the panel's own pixels (CLIENT_INFO screenWidth/Height), the
     * video size it asks for, the frame rate it actually pulls, and its screen type. 0 / "" until a bike has connected.
     */
    public volatile int panelW,panelH,videoW,videoH,bikeFps;public volatile String screenType="";
    /** The bike display shows only the turn and trip cards, no moving map (Settings › Display), to save battery. */
    public boolean directionsOnly(){refreshPrefs();return directionsOnlyPref;}
    /** The panel's width÷height when it differs from the video's and correcting it is on; 0 to draw the video as it is. */
    public float panelAspect(){refreshPrefs();return panelW>0&&panelH>0&&matchShapePref?(float)panelW/panelH:0;}
    // Both are asked for on every frame drawn for the bike display: read from the settings at most twice a second.
    /** The bike display shows the rider's own picture instead of the map (Settings › Display). */
    public boolean wallpaperMode(){refreshPrefs();return wallpaperPref;}
    private volatile long prefsAt=-1000;private volatile boolean directionsOnlyPref,wallpaperPref,matchShapePref=true;
    private void refreshPrefs(){long now=SystemClock.elapsedRealtime();if(now-prefsAt<500)return;prefsAt=now;android.content.SharedPreferences p=context.getSharedPreferences("ui",0);directionsOnlyPref=p.getBoolean("directionsonly",false);wallpaperPref=p.getBoolean("wallpaper",false);matchShapePref=p.getBoolean("matchshape",true);}
    /** Record what the bike reported (values ≤ 0 or null leave what is known). */
    public void screenReport(int pw,int ph,int vw,int vh,int fps,String type){
        if(pw>0&&ph>0){panelW=pw;panelH=ph;}if(vw>0&&vh>0){videoW=vw;videoH=vh;}if(fps>0)bikeFps=fps;if(type!=null&&!type.isEmpty())screenType=type;
        context.getSharedPreferences(fitStore(),0).edit().putString("screen",panelW+","+panelH+","+videoW+","+videoH+","+bikeFps+","+screenType.replace(",",";")).apply();signal();}
    private void loadScreen(android.content.SharedPreferences p){panelW=panelH=videoW=videoH=bikeFps=0;screenType="";
        String[] v=p.getString("screen","").split(",",-1);if(v.length<6)return;
        try{panelW=Integer.parseInt(v[0]);panelH=Integer.parseInt(v[1]);videoW=Integer.parseInt(v[2]);videoH=Integer.parseInt(v[3]);bikeFps=Integer.parseInt(v[4]);screenType=v[5];}catch(NumberFormatException ignored){}}
    public void loadFit(){android.content.SharedPreferences p=context.getSharedPreferences(fitStore(),0);insetLeft=p.getFloat("left",0);insetTop=p.getFloat("top",0);insetRight=p.getFloat("right",0);insetBottom=p.getFloat("bottom",0);textScale=p.getFloat("text",1);layout=p.getString("layout","Map focus");cards(p.getString("cards",""));hiddenItems=p.getInt("hidden",0);float[] w=Wallpaper.parse(p.getString("wall",null));wallX=w[0];wallY=w[1];wallScale=w[2];loadScreen(p);}
    public void saveFit(){context.getSharedPreferences(fitStore(),0).edit().putFloat("left",insetLeft).putFloat("top",insetTop).putFloat("right",insetRight).putFloat("bottom",insetBottom).putFloat("text",textScale).putString("layout",layout).putString("cards",cards(turnCard,tripCard,arrowX,arrowY,noteX,noteY,noteScale)).putInt("hidden",hiddenItems).putString("wall",wallX+","+wallY+","+wallScale).apply();signal();}
}
