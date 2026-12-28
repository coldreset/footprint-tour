package com.footprinttour.app;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Versioned, self-contained named-plan storage without platform-only JSON dependencies. */
public final class TourPlanCodec {
    private TourPlanCodec() {}

    public static final int MAX_PLANS = 30;
    public static final int MAX_STOPS_PER_PLAN = 500;
    private static final int MAX_PLAN_NAME = 80;
    private static final int MAX_STOP_TEXT = 256;

    public static final class Stop {
        public final String key;
        public final String name;
        public final double lat;
        public final double lng;
        public final long dwellMs;

        public Stop(String key, String name, double lat, double lng, long dwellMs) {
            this.key = key;
            this.name = name;
            this.lat = lat;
            this.lng = lng;
            this.dwellMs = dwellMs > 0L ? dwellMs : 20000L;
        }
    }

    public static final class Plan {
        public final String name;
        public final List<Stop> stops;

        public Plan(String name, List<Stop> stops) {
            this.name = name;
            this.stops = new ArrayList<>(stops);
        }
    }

    public static String stableKey(String latinName, double lat, double lng) {
        return (latinName == null ? "" : latinName.trim().toLowerCase(Locale.US))
                + "|" + String.format(Locale.US, "%.4f,%.4f", lat, lng);
    }

    public static String encode(List<Plan> plans) {
        StringBuilder out = new StringBuilder("FT_PLANS\t1\n");
        if (plans == null) return out.toString();
        for (Plan plan : plans) {
            if (plan == null) continue;
            out.append("PLAN\t").append(esc(plan.name)).append('\t').append(plan.stops.size()).append('\n');
            for (Stop stop : plan.stops) {
                out.append("STOP\t").append(esc(stop.key)).append('\t').append(esc(stop.name)).append('\t')
                        .append(Double.toString(stop.lat)).append('\t').append(Double.toString(stop.lng))
                        .append('\t').append(stop.dwellMs).append('\n');
            }
        }
        return out.toString();
    }

    /**
     * Reads only bounded, well-formed records. A damaged record is skipped; a partial valid
     * prefix of a route is kept when the next route header or the end of the file is reached.
     */
    public static List<Plan> decode(String raw) {
        List<Plan> plans = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return plans;
        String[] lines = raw.split("\n", -1);
        if (lines.length == 0 || !"FT_PLANS\t1".equals(lines[0])) return plans;
        PlanBuilder pending = null;
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            if (line.isEmpty()) continue;
            String[] p = line.split("\t", -1);
            try {
                if ("PLAN".equals(p[0]) && p.length == 3) {
                    flushPending(plans, pending);
                    pending = null;
                    if (plans.size() >= MAX_PLANS) continue;
                    String name = dec(p[1]);
                    int count = Integer.parseInt(p[2]);
                    if (!name.isEmpty() && name.length() <= MAX_PLAN_NAME
                            && count >= 1 && count <= MAX_STOPS_PER_PLAN) {
                        pending = new PlanBuilder(name, count);
                    }
                } else if ("STOP".equals(p[0]) && pending != null && p.length == 6) {
                    if (pending.seen >= pending.expected) {
                        flushPending(plans, pending);
                        pending = null;
                        continue;
                    }
                    pending.seen++;
                    String key = dec(p[1]);
                    String name = dec(p[2]);
                    double lat = Double.parseDouble(p[3]);
                    double lng = Double.parseDouble(p[4]);
                    long dwell = Long.parseLong(p[5]);
                    if (!key.isEmpty() && key.length() <= MAX_STOP_TEXT
                            && !name.isEmpty() && name.length() <= MAX_STOP_TEXT && pending.keys.add(key)
                            && lat >= -90.0 && lat <= 90.0 && lng >= -180.0 && lng <= 180.0
                            && dwell >= 3000L && dwell <= 86400000L) {
                        pending.stops.add(new Stop(key, name, lat, lng, dwell));
                    }
                    if (pending.seen >= pending.expected) {
                        flushPending(plans, pending);
                        pending = null;
                    }
                }
            } catch (RuntimeException ignored) {
                // A corrupt record must not discard earlier valid plans.
            }
        }
        flushPending(plans, pending);
        return plans;
    }

    private static final class PlanBuilder {
        final String name;
        final int expected;
        final List<Stop> stops = new ArrayList<>();
        final Set<String> keys = new HashSet<>();
        int seen = 0;

        PlanBuilder(String name, int expected) {
            this.name = name;
            this.expected = expected;
        }
    }

    private static void flushPending(List<Plan> plans, PlanBuilder pending) {
        if (pending != null && !pending.stops.isEmpty() && plans.size() < MAX_PLANS) {
            plans.add(new Plan(pending.name, pending.stops));
        }
    }

    private static String esc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (UnsupportedEncodingException impossible) {
            return "";
        }
    }

    private static String dec(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException impossible) {
            return "";
        }
    }
}
