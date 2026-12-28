package com.footprinttour.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pure-JVM contract tests for provider release order, error accounting, and readback. */
public final class MockProviderCleanupTest {
    private static int checks;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    private static final class Control implements MockProviderCleanup.Control {
        final List<String> events = new ArrayList<>();
        final Set<String> failDisable = new HashSet<>();
        final Set<String> failRemove = new HashSet<>();
        final Set<String> failProbe = new HashSet<>();
        final Set<String> visible = new HashSet<>();

        @Override public void disable(String provider) {
            events.add("disable:" + provider);
            if (failDisable.contains(provider)) throw new IllegalStateException("disable");
        }

        @Override public void remove(String provider) {
            events.add("remove:" + provider);
            if (failRemove.contains(provider)) throw new SecurityException("remove");
        }

        @Override public boolean mockFixVisible(String provider) {
            events.add("probe:" + provider);
            if (failProbe.contains(provider)) throw new SecurityException("probe");
            return visible.contains(provider);
        }
    }

    public static void main(String[] args) {
        List<String> owned = Arrays.asList("gps", "network", "fused");
        Control ok = new Control();
        MockProviderCleanup.Outcome success = MockProviderCleanup.release(owned, ok);
        check(success.owned == 3 && success.removed == 3, "all owned providers removed");
        check(success.removeErrors == 0 && success.mockFixesVisible == 0 && success.probeUnknown == 0, "clean result");
        check(!success.unresolved(), "clean outcome is resolved");
        check(success.detail.isEmpty(), "clean detail is empty");
        check(ok.events.equals(Arrays.asList("disable:gps", "remove:gps", "probe:gps",
                "disable:network", "remove:network", "probe:network",
                "disable:fused", "remove:fused", "probe:fused")), "per-provider order and real probe");

        Control warning = new Control();
        warning.failDisable.add("gps");
        MockProviderCleanup.Outcome warned = MockProviderCleanup.release(owned, warning);
        check(warned.removed == 3 && warned.removeErrors == 0, "disable warning does not hide successful removal");
        check(warned.detail.contains("gps:disable:IllegalStateException"), "disable warning is retained");
        check(!warned.unresolved(), "successful removal plus clean probe remains resolved");

        Control denied = new Control();
        denied.failRemove.add("gps");
        denied.visible.add("gps");
        MockProviderCleanup.Outcome failed = MockProviderCleanup.release(owned, denied);
        check(failed.owned == 3 && failed.removed == 2 && failed.removeErrors == 1, "failed removal is counted");
        check(failed.mockFixesVisible == 1 && failed.unresolved(), "visible mock fix is unresolved");
        check(failed.detail.contains("gps:remove:SecurityException"), "remove error class recorded");
        check(failed.detail.contains("gps:visibleMockFix"), "visible mock fix recorded");
        check(denied.events.contains("probe:network") && denied.events.contains("probe:fused"), "other providers still probed");

        Control stale = new Control();
        stale.visible.add("fused");
        MockProviderCleanup.Outcome stillVisible = MockProviderCleanup.release(owned, stale);
        check(stillVisible.removed == 3 && stillVisible.mockFixesVisible == 1 && stillVisible.unresolved(), "successful API call plus mock readback stays unresolved");

        Control probeError = new Control();
        probeError.failProbe.add("network");
        MockProviderCleanup.Outcome unknown = MockProviderCleanup.release(owned, probeError);
        check(unknown.removed == 3 && unknown.probeUnknown == 1 && unknown.unresolved(), "unverifiable result is not claimed clean");
        check(unknown.detail.equals("network:probe:SecurityException"), "probe error recorded");

        Control empty = new Control();
        MockProviderCleanup.Outcome none = MockProviderCleanup.release(Arrays.asList(), empty);
        check(none.owned == 0 && none.removed == 0 && none.detail.isEmpty() && empty.events.isEmpty(), "empty owned list makes no platform calls");
        check(!none.unresolved(), "empty list is not an error");

        System.out.println("ALL MOCK PROVIDER CLEANUP TESTS PASSED (" + checks + " checks)");
    }
}
