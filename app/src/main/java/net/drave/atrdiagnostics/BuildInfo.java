package net.drave.atrdiagnostics;

public final class BuildInfo {
    /** The app's version, from versionName in app/build.gradle. */
    public static final String VERSION = BuildConfig.VERSION_NAME;
    /** The Google Play build: Play updates it, so it has no self-updater (see the store flavors in app/build.gradle). */
    public static final boolean PLAY = BuildConfig.PLAY;
    /** Where the website build looks for updates: the private beta on the download Worker. Empty in the Play build. */
    public static final String BETA_FEED = BuildConfig.BETA_FEED;
    private BuildInfo() {}
}
