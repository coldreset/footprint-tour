package com.footprinttour.app;

/** Pure-JVM geometry tests for the optional uniform-travel engine. */
public final class TravelPathTest {
    private static int checks = 0;

    private static void check(boolean ok, String label) {
        checks++;
        if (!ok) throw new AssertionError("FAILED: " + label);
    }

    private static void near(double actual, double expected, double tolerance, String label) {
        check(Math.abs(actual - expected) <= tolerance, label + " expected=" + expected + " actual=" + actual);
    }

    private static double angleGap(double a, double b) {
        double d = Math.abs(a - b) % 360.0;
        return Math.min(d, 360.0 - d);
    }

    public static void main(String[] args) {
        near(TravelPath.distanceKm(39.9042, 116.4074, 39.9042, 116.4074), 0.0, 1e-9, "same point is zero km");
        near(TravelPath.distanceKm(39.9042, 116.4074, 31.2304, 121.4737), 1067.0, 3.0, "Beijing-Shanghai great-circle km");
        near(TravelPath.distanceKm(51.5074, -0.1278, 48.8566, 2.3522), 343.5, 2.0, "London-Paris km");
        near(TravelPath.distanceKm(0.0, 179.9, 0.0, -179.9), 22.24, 0.1, "antimeridian takes the short path");
        near(TravelPath.distanceKm(0.0, 0.0, 0.0, 180.0), Math.PI * TravelPath.EARTH_RADIUS_KM, 0.01, "half circumference");
        near(TravelPath.distanceKm(0.0, 0.0, 90.0, 0.0), 10007.56, 0.1, "pole quarter circumference");
        check(TravelPath.distanceKm(39.9, 116.4, 31.23, 121.47) == TravelPath.distanceKm(31.23, 121.47, 39.9, 116.4), "symmetric distance");

        double d = TravelPath.distanceKm(39.9042, 116.4074, 31.2304, 121.4737);
        long atFlight = TravelPath.durationMs(d, TravelPath.FLIGHT_KMH);
        check(atFlight > 4200000L && atFlight < 4300000L, "Beijing-Shanghai at 900 km/h is about 71 minutes: " + atFlight);
        near((double) TravelPath.durationMs(d, TravelPath.WALK_KMH), (double) atFlight * 180.0, 120.0, "walking takes 180 times the flight estimate within rounding");
        check(TravelPath.durationMs(1067.0, TravelPath.FLIGHT_KMH) == 4268000L, "known flight duration uses rounded milliseconds");
        check(TravelPath.durationMs(1067.0, TravelPath.DRIVE_KMH) == 38412000L, "known driving duration at 100 km/h");
        check(TravelPath.durationMs(1067.0, TravelPath.CYCLE_KMH) == 192060000L, "known cycling duration at 20 km/h");
        check(TravelPath.durationMs(1067.0, TravelPath.WALK_KMH) == 768240000L, "known walking duration at 5 km/h");
        check(TravelPath.durationMs(0.0, TravelPath.FLIGHT_KMH) == 0L, "zero distance no travel time");
        check(TravelPath.durationMs(-1.0, TravelPath.FLIGHT_KMH) == 0L, "negative distance guarded");
        check(TravelPath.durationMs(10.0, 0) == 0L && TravelPath.durationMs(10.0, -TravelPath.DRIVE_KMH) == 0L, "nonpositive speed guarded");
        check(TravelPath.durationMs(Double.NaN, TravelPath.FLIGHT_KMH) == 0L, "NaN duration guarded");
        check(TravelPath.isSupportedSpeed(5) && TravelPath.isSupportedSpeed(20) && TravelPath.isSupportedSpeed(100) && TravelPath.isSupportedSpeed(900), "four human-scale transport presets");
        check(!TravelPath.isSupportedSpeed(600) && !TravelPath.isSupportedSpeed(6000) && !TravelPath.isSupportedSpeed(60000), "old unrealistic presets are rejected");
        check(TravelPath.normalizedSpeedKmh(900) == 900 && TravelPath.normalizedSpeedKmh(20) == 20, "valid runtime speeds preserved");
        check(TravelPath.normalizedSpeedKmh(60000) == 100 && TravelPath.normalizedSpeedKmh(0) == 100 && TravelPath.normalizedSpeedKmh(-5) == 100, "invalid runtime speeds fall back to driving");
        check(TravelPath.migratedSavedSpeed(20) == 20 && TravelPath.migratedSavedSpeed(600) == 900 && TravelPath.migratedSavedSpeed(6000) == 900 && TravelPath.migratedSavedSpeed(60000) == 900, "old saved compression presets migrate to flight");
        check(TravelPath.migratedSavedSpeed(0) == 100 && TravelPath.migratedSavedSpeed(17) == 100, "unknown saved speeds migrate to driving");

        near(TravelPath.bearing(0.0, 0.0, 10.0, 0.0), 0.0, 1e-6, "north bearing");
        near(TravelPath.bearing(0.0, 0.0, 0.0, 10.0), 90.0, 1e-6, "east bearing");
        near(TravelPath.bearing(0.0, 0.0, -10.0, 0.0), 180.0, 1e-6, "south bearing");
        near(TravelPath.bearing(0.0, 0.0, 0.0, -10.0), 270.0, 1e-6, "west bearing");
        for (int i = 0; i < 20; i++) {
            double b = TravelPath.bearing(i * 9.0, -170.0 + i * 13.0, -80.0 + i * 7.0, 170.0 - i * 11.0);
            check(b >= 0.0 && b < 360.0, "bearing lies in [0,360): " + b);
        }

        double[] start = TravelPath.interpolate(39.9042, 116.4074, 31.2304, 121.4737, 0.0);
        double[] finish = TravelPath.interpolate(39.9042, 116.4074, 31.2304, 121.4737, 1.0);
        double[] before = TravelPath.interpolate(39.9042, 116.4074, 31.2304, 121.4737, -3.0);
        double[] after = TravelPath.interpolate(39.9042, 116.4074, 31.2304, 121.4737, 8.0);
        near(start[0], 39.9042, 1e-8, "start latitude"); near(start[1], 116.4074, 1e-8, "start longitude");
        near(finish[0], 31.2304, 1e-8, "end latitude"); near(finish[1], 121.4737, 1e-8, "end longitude");
        near(before[0], start[0], 1e-8, "fraction below zero clamps"); near(after[1], finish[1], 1e-8, "fraction above one clamps");

        for (int i = 1; i < 20; i++) {
            double f = i / 20.0;
            double[] p = TravelPath.interpolate(39.9042, 116.4074, 31.2304, 121.4737, f);
            near(TravelPath.distanceKm(39.9042, 116.4074, p[0], p[1]) / d, f, 1e-6, "equal arc fraction at " + f);
        }
        double[] same = TravelPath.interpolate(12.34, 56.78, 12.34, 56.78, 0.42);
        check(same[0] == 12.34 && same[1] == 56.78, "identical endpoints remain exact");
        double[] anti = TravelPath.interpolate(0.0, 179.5, 0.0, -179.5, 0.5);
        near(anti[0], 0.0, 1e-7, "antimeridian midpoint latitude");
        near(Math.abs(anti[1]), 180.0, 1e-7, "antimeridian midpoint stays at the date line");
        double[] north = TravelPath.interpolate(80.0, -30.0, 80.0, 150.0, 0.5);
        check(north[0] > 85.0 && north[0] <= 90.0, "polar great-circle arcs toward the pole: " + north[0]);

        double[] lats = {0.0, 0.0, 0.0};
        double[] lngs = {0.0, 1.0, 2.0};
        long one = TravelPath.durationMs(TravelPath.distanceKm(0.0, 0.0, 0.0, 1.0), TravelPath.CYCLE_KMH);
        check(TravelPath.totalTravelMs(lats, lngs, 0, 2, TravelPath.CYCLE_KMH) == one * 2L, "total adds ordered legs");
        check(TravelPath.totalTravelMs(lats, lngs, 1, 1, TravelPath.CYCLE_KMH) == 0L, "empty range is zero");
        check(TravelPath.totalTravelMs(lats, lngs, 0, 0, TravelPath.CYCLE_KMH) == 0L, "single-point range is zero");
        System.out.println("ALL TRAVEL PATH TESTS PASSED (" + checks + " checks)");
    }
}
