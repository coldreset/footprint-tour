package com.footprinttour.app;

import java.util.List;

/**
 * Releases only test providers created by this process and records what Android
 * actually reported. All methods run on the service's main thread.
 *
 * <p>A call returning without an exception is stronger than setting a local
 * counter, but it is still not proof that a vendor's status chip has redrawn.
 * We therefore probe for a remaining fix carrying the mock flag as well.</p>
 */
final class MockProviderCleanup {
    interface Control {
        void disable(String provider) throws RuntimeException;
        void remove(String provider) throws RuntimeException;
        /** True only when Android still exposes a last fix flagged as mock. */
        boolean mockFixVisible(String provider);
    }

    static final class Outcome {
        final int owned;
        final int removed;
        final int removeErrors;
        final int mockFixesVisible;
        final int probeUnknown;
        final String detail;

        Outcome(int owned, int removed, int removeErrors, int mockFixesVisible,
                int probeUnknown, String detail) {
            this.owned = owned;
            this.removed = removed;
            this.removeErrors = removeErrors;
            this.mockFixesVisible = mockFixesVisible;
            this.probeUnknown = probeUnknown;
            this.detail = detail;
        }

        boolean unresolved() {
            return removeErrors > 0 || mockFixesVisible > 0 || probeUnknown > 0;
        }
    }

    private MockProviderCleanup() {
    }

    static Outcome release(List<String> owned, Control control) {
        int removed = 0;
        int removeErrors = 0;
        int visible = 0;
        int unknown = 0;
        StringBuilder detail = new StringBuilder();
        for (String provider : owned) {
            try {
                control.disable(provider);
            } catch (RuntimeException e) {
                note(detail, provider + ":disable:" + e.getClass().getSimpleName());
            }
            try {
                control.remove(provider);
                removed++;
            } catch (RuntimeException e) {
                removeErrors++;
                note(detail, provider + ":remove:" + e.getClass().getSimpleName());
            }
            try {
                if (control.mockFixVisible(provider)) {
                    visible++;
                    note(detail, provider + ":visibleMockFix");
                }
            } catch (RuntimeException e) {
                unknown++;
                note(detail, provider + ":probe:" + e.getClass().getSimpleName());
            }
        }
        return new Outcome(owned.size(), removed, removeErrors, visible, unknown, detail.toString());
    }

    private static void note(StringBuilder out, String item) {
        if (out.length() > 0) out.append(',');
        out.append(item);
    }
}
