package com.footprinttour.app;

/** Pure comparison used by the on-demand diagnostic report. */
final class LocationEcho {
    private LocationEcho() { }

    /**
     * Whether a location read back from Android describes the fix we just injected.
     * This says nothing about whether any other app consumes that fix.
     */
    static boolean matches(double injectedLat, double injectedLng, long injectedWallMs,
                           double readbackLat, double readbackLng, long readbackWallMs,
                           long fixWallMs) {
        if (!Double.isFinite(injectedLat) || !Double.isFinite(injectedLng)
                || !Double.isFinite(readbackLat) || !Double.isFinite(readbackLng)) return false;
        if (injectedWallMs <= 0L || readbackWallMs <= 0L || fixWallMs <= 0L) return false;
        if (Math.abs(injectedWallMs - readbackWallMs) > 2500L) return false;
        if (Math.abs(readbackWallMs - fixWallMs) > 2500L) return false;
        return TravelPath.distanceKm(injectedLat, injectedLng, readbackLat, readbackLng) <= 0.002;
    }
}
