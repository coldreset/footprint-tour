package com.footprinttour.app;

/** Great-circle distance, interpolation and timing for the optional uniform-travel mode. */
public final class TravelPath {
    public static final double EARTH_RADIUS_KM = 6371.0088;
    /** Approximate transport speeds a traveller could plausibly use, not time-compression factors. */
    public static final int WALK_KMH = 5;
    public static final int CYCLE_KMH = 20;
    public static final int DRIVE_KMH = 100;
    public static final int FLIGHT_KMH = 900;
    public static final int DEFAULT_KMH = DRIVE_KMH;

    private TravelPath() {}

    public static boolean isSupportedSpeed(int speedKmh) {
        return speedKmh == WALK_KMH || speedKmh == CYCLE_KMH || speedKmh == DRIVE_KMH || speedKmh == FLIGHT_KMH;
    }

    /** Runtime input accepts only the four physical presets; anything else falls back to driving. */
    public static int normalizedSpeedKmh(int requested) {
        return isSupportedSpeed(requested) ? requested : DEFAULT_KMH;
    }

    /**
     * v2.3.0 briefly stored time-compression presets. Treat them as a request for the fastest
     * realistic preset when migrating preferences; those old speeds never enter the new engine.
     */
    public static int migratedSavedSpeed(int saved) {
        if (isSupportedSpeed(saved)) return saved;
        if (saved == 600 || saved == 6000 || saved == 60000) return FLIGHT_KMH;
        return DEFAULT_KMH;
    }

    public static double distanceKm(double lat1, double lng1, double lat2, double lng2) {
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dp = p2 - p1;
        double dl = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dp / 2.0) * Math.sin(dp / 2.0)
                + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2.0) * Math.sin(dl / 2.0);
        return 2.0 * EARTH_RADIUS_KM * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }

    /** Non-negative estimated milliseconds at the given approximate ground speed. */
    public static long durationMs(double distanceKm, int speedKmh) {
        if (distanceKm <= 0.0 || speedKmh <= 0) return 0L;
        return Math.round(distanceKm / (double) speedKmh * 3600000.0);
    }

    /** Point at fraction 0..1 along the great-circle arc, including longitude wrap. */
    public static double[] interpolate(double lat1, double lng1, double lat2, double lng2, double fraction) {
        double f = Math.max(0.0, Math.min(1.0, fraction));
        double p1 = Math.toRadians(lat1);
        double l1 = Math.toRadians(lng1);
        double p2 = Math.toRadians(lat2);
        double l2 = Math.toRadians(lng2);
        double dp = p2 - p1;
        double dl = l2 - l1;
        double a = Math.sin(dp / 2.0) * Math.sin(dp / 2.0)
                + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2.0) * Math.sin(dl / 2.0);
        double delta = 2.0 * Math.asin(Math.min(1.0, Math.sqrt(a)));
        if (delta < 1e-10) return new double[] {lat2, lng2};
        double s = Math.sin(delta);
        double wa = Math.sin((1.0 - f) * delta) / s;
        double wb = Math.sin(f * delta) / s;
        double x = wa * Math.cos(p1) * Math.cos(l1) + wb * Math.cos(p2) * Math.cos(l2);
        double y = wa * Math.cos(p1) * Math.sin(l1) + wb * Math.cos(p2) * Math.sin(l2);
        double z = wa * Math.sin(p1) + wb * Math.sin(p2);
        double lat = Math.toDegrees(Math.atan2(z, Math.sqrt(x * x + y * y)));
        double lng = Math.toDegrees(Math.atan2(y, x));
        return new double[] {lat, lng};
    }

    /** Initial great-circle bearing in degrees [0,360). */
    public static double bearing(double lat1, double lng1, double lat2, double lng2) {
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dl = Math.toRadians(lng2 - lng1);
        double y = Math.sin(dl) * Math.cos(p2);
        double x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return (Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0;
    }

    /** Estimated milliseconds for a whole ordered route, excluding the final stop's dwell. */
    public static long totalTravelMs(double[] lats, double[] lngs, int fromIndex, int toIndex, int speedKmh) {
        long total = 0L;
        for (int i = fromIndex; i < toIndex; i++) {
            total += durationMs(distanceKm(lats[i], lngs[i], lats[i + 1], lngs[i + 1]), speedKmh);
        }
        return total;
    }
}
