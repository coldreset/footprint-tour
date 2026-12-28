package com.footprinttour.app;

/** Pure-JVM checks for interpreting Android's last-known-location readback. */
public final class LocationEchoTest {
    private static int checks = 0;

    private static void check(boolean ok, String label) {
        checks++;
        if (!ok) throw new AssertionError("FAILED: " + label);
    }

    public static void main(String[] args) {
        double lat = 39.9042, lng = 116.4074;
        long now = 1900000000000L;
        check(LocationEcho.matches(lat, lng, now, lat, lng, now, now), "same coordinates and timestamps match");
        check(LocationEcho.matches(lat, lng, now, lat + 0.00001, lng, now, now), "one metre readback difference still matches");
        check(LocationEcho.matches(lat, lng, now + 2000, lat, lng, now + 1900, now), "small injection/readback timing skew allowed");
        check(!LocationEcho.matches(lat, lng, now, lat + 0.00005, lng, now, now), "five-metre difference is not the latest fix");
        check(!LocationEcho.matches(lat, lng, now, 31.2304, 121.4737, now, now), "different city does not match");
        check(!LocationEcho.matches(lat, lng, now, lat, lng, now, now - 2501), "stale system fix does not match");
        check(!LocationEcho.matches(lat, lng, now, lat, lng, now + 2501, now + 2501), "readback from another later write does not match");
        check(!LocationEcho.matches(Double.NaN, lng, now, lat, lng, now, now), "missing injected latitude is unknown, not success");
        check(!LocationEcho.matches(lat, lng, 0L, lat, lng, now, now), "zero injection timestamp is unknown");
        check(!LocationEcho.matches(lat, lng, now, lat, lng, now, 0L), "missing system fix timestamp is unknown");
        System.out.println("ALL LOCATION ECHO TESTS PASSED (" + checks + " checks)");
    }
}
