package net.drave.atrdiagnostics;

import java.util.List;

/**
 * What a downloaded area is called. A small one is named after the town in its middle ("Tagbilaran City area"). That says
 * little about a big one, which may be centred on one island and hold another, so a big one is named after the main
 * cities it covers: "Cebu City and Bacolod area".
 */
final class AreaNames {
    private AreaNames() {}
    static final String SUFFIX = " area";
    /** Wider or taller than two and a half map squares, in degrees: no single town stands for it. */
    private static final double BIG = 1.25;
    /** The second city is at least this many metres from the first, so the name says how far the area reaches. */
    private static final double APART = 60_000;
    /** The cities riders know a region by, best known first. */
    private static final String[] CITIES = {"Manila", "Cebu City", "Davao City", "Zamboanga City", "Cagayan de Oro", "Bacolod", "Iloilo City", "General Santos",
        "Baguio", "Tacloban", "Puerto Princesa", "Butuan", "Naga", "Legazpi", "Iligan", "Angeles", "Batangas City", "Lucena", "Dagupan", "Tuguegarao", "Laoag",
        "Cabanatuan", "Olongapo", "Cotabato City", "Dumaguete", "Tagbilaran", "Ormoc", "Roxas City", "Calapan", "Surigao City", "Pagadian", "Dipolog", "Vigan",
        "Sorsogon City", "Masbate City", "Catbalogan", "Kalibo", "Calbayog", "Borongan", "Virac", "Coron", "Jolo", "Bongao", "Basco"};
    private static final double[][] AT = {{14.59, 120.98}, {10.29, 123.90}, {7.06, 125.61}, {6.90, 122.08}, {8.48, 124.64}, {10.67, 122.95}, {10.69, 122.57}, {6.11, 125.17},
        {16.41, 120.59}, {11.24, 125.01}, {9.74, 118.74}, {8.95, 125.54}, {13.62, 123.19}, {13.14, 123.73}, {8.23, 124.24}, {15.13, 120.59}, {13.76, 121.06}, {13.94, 121.61}, {16.04, 120.33}, {17.61, 121.73}, {18.20, 120.59},
        {15.49, 120.96}, {14.84, 120.28}, {7.22, 124.25}, {9.31, 123.31}, {9.64, 123.86}, {11.01, 124.61}, {11.58, 122.75}, {13.41, 121.18}, {9.79, 125.49}, {7.83, 123.44}, {8.59, 123.34}, {17.58, 120.39},
        {12.97, 124.00}, {12.37, 123.62}, {11.78, 124.88}, {11.71, 122.36}, {12.07, 124.59}, {11.61, 125.43}, {13.58, 124.23}, {12.00, 120.21}, {6.05, 121.00}, {5.03, 119.77}, {20.45, 121.97}};

    /** Map squares, as [minLon, minLat, maxLon, maxLat], that reach too far to be named after one town. */
    static boolean big(List<double[]> boxes) {
        double w = 180, s = 90, e = -180, n = -90;
        for (double[] b : boxes) { w = Math.min(w, b[0]); s = Math.min(s, b[1]); e = Math.max(e, b[2]); n = Math.max(n, b[3]); }
        return e - w > BIG || n - s > BIG;
    }
    /**
     * The name to show for an area saved as {@code name}. Worked out from its squares each time rather than stored, so areas
     * downloaded before this get a fitting name too. Names not made from a town (the whole country) stay as they are.
     */
    static String of(String name, List<double[]> boxes) {
        if (!name.endsWith(SUFFIX) || !big(boxes)) return name;
        int first = -1;
        for (int i = 0; i < CITIES.length; i++) {
            if (!covers(boxes, AT[i])) continue;
            if (first < 0) first = i;
            else if (GeoMath.distance(AT[first][0], AT[first][1], AT[i][0], AT[i][1]) > APART) return CITIES[first] + " and " + CITIES[i] + SUFFIX;
        }
        return first < 0 ? name : CITIES[first] + SUFFIX;
    }
    private static boolean covers(List<double[]> boxes, double[] at) {
        for (double[] b : boxes) if (at[1] >= b[0] && at[1] <= b[2] && at[0] >= b[1] && at[0] <= b[3]) return true;
        return false;
    }
}
