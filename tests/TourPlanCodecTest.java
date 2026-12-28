package com.footprinttour.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Pure-JVM round-trip, bounds and damaged-record regressions for named routes. */
public final class TourPlanCodecTest {
    private static int checks = 0;

    private static void check(boolean ok, String label) {
        checks++;
        if (!ok) throw new AssertionError("FAILED: " + label);
    }

    private static TourPlanCodec.Stop stop(String key, String name, double lat, double lng, long dwell) {
        return new TourPlanCodec.Stop(key, name, lat, lng, dwell);
    }

    private static TourPlanCodec.Plan plan(String name, TourPlanCodec.Stop... stops) {
        return new TourPlanCodec.Plan(name, Arrays.asList(stops));
    }

    private static String header(int count) {
        return "PLAN\tLarge\t" + count + "\n";
    }

    private static String rawStop(int i) {
        return "STOP\tkey" + i + "\tPlace " + i + "\t1.000000\t2.000000\t20000\n";
    }

    public static void main(String[] args) {
        List<TourPlanCodec.Plan> original = new ArrayList<>();
        original.add(plan("周末 & 海边 / 100%",
                stop("shanghai|31.2304,121.4737", "上海 & 外滩", 31.2304, 121.4737, 23000L),
                stop("haikou|20.0440,110.1999", "海口 100%", 20.0440, 110.1999, 86400000L)));
        original.add(plan("東京 • night", stop("tokyo|35.6762,139.6503", "東京", 35.6762, 139.6503, 3000L)));
        String encoded = TourPlanCodec.encode(original);
        check(encoded.startsWith("FT_PLANS\t1\n"), "versioned header");
        List<TourPlanCodec.Plan> back = TourPlanCodec.decode(encoded);
        check(back.size() == 2, "two plans round-trip");
        check(back.get(0).name.equals("周末 & 海边 / 100%"), "plan unicode and URL-reserved chars survive");
        check(back.get(0).stops.size() == 2, "two stops survive");
        for (int i = 0; i < 2; i++) {
            TourPlanCodec.Stop a = original.get(0).stops.get(i), b = back.get(0).stops.get(i);
            check(a.key.equals(b.key) && a.name.equals(b.name) && a.lat == b.lat && a.lng == b.lng && a.dwellMs == b.dwellMs, "stop fields survive #" + i);
        }
        check(back.get(1).name.equals("東京 • night") && back.get(1).stops.get(0).dwellMs == 3000L, "second plan and minimum dwell survive");
        check(TourPlanCodec.decode(null).isEmpty() && TourPlanCodec.decode("").isEmpty(), "null and empty input");
        check(TourPlanCodec.decode("wrong\n" + encoded).isEmpty(), "bad header rejected");
        check(TourPlanCodec.decode("FT_PLANS\t1\nPLAN\tbroken").isEmpty(), "truncated record is ignored");
        check(TourPlanCodec.encode(Collections.<TourPlanCodec.Plan>emptyList()).equals("FT_PLANS\t1\n"), "empty store has valid header");
        check(TourPlanCodec.decode("FT_PLANS\t1\n").isEmpty(), "empty store decodes empty");
        check(new TourPlanCodec.Stop("k", "n", 0.0, 0.0, 0L).dwellMs == 20000L, "codec stop defaults missing dwell");
        check(new TourPlanCodec.Stop("k", "n", 0.0, 0.0, -5L).dwellMs == 20000L, "nonpositive dwell normalized at construction");
        check(TourPlanCodec.encode(null) != null, "encode tolerates null list defensively");

        String stable = TourPlanCodec.stableKey("  Río  ", 31.23044, 121.47374);
        check(stable.equals("río|31.2304,121.4737"), "stable key trims, lowercases and rounds four places: " + stable);
        check(TourPlanCodec.stableKey("x", -0.12344, 0.12344).endsWith("-0.1234,0.1234"), "stable key signed coordinates");

        String good = TourPlanCodec.encode(Collections.singletonList(plan("keep",
                stop("a", "A", 1.0, 2.0, 3000L), stop("b", "B", 3.0, 4.0, 5000L), stop("c", "C", 5.0, 6.0, 7000L))));
        String brokenMiddle = good.replace("STOP\tb\tB\t3.0\t4.0\t5000", "STOP\tb\tB\tnot-a-number\t4.0\t5000");
        List<TourPlanCodec.Plan> salvaged = TourPlanCodec.decode(brokenMiddle);
        check(salvaged.size() == 1 && salvaged.get(0).stops.size() == 2, "one corrupt stop is skipped, sibling stops kept");
        check(salvaged.get(0).stops.get(0).name.equals("A") && salvaged.get(0).stops.get(1).name.equals("C"), "surviving stop order preserved");

        List<TourPlanCodec.Plan> tooFew = TourPlanCodec.decode(good.replace("PLAN\tkeep\t3", "PLAN\tkeep\t1"));
        check(tooFew.size() == 1 && tooFew.get(0).stops.size() == 1, "smaller declared count seals the plan at its limit");
        String tooMany = TourPlanCodec.encode(Collections.singletonList(plan("partial", stop("a", "A", 1.0, 2.0, 3000L), stop("b", "B", 3.0, 4.0, 5000L)))).replace("PLAN\tpartial\t2", "PLAN\tpartial\t5");
        List<TourPlanCodec.Plan> partial = TourPlanCodec.decode(tooMany);
        check(partial.size() == 1 && partial.get(0).stops.size() == 2, "inflated count salvages valid prefix at EOF");

        String interrupted = good.replace("PLAN\tkeep\t3", "PLAN\tkeep\t9") + "PLAN\tSecond\t1\n" + rawStop(8);
        List<TourPlanCodec.Plan> recovered = TourPlanCodec.decode(interrupted);
        check(recovered.size() == 2 && recovered.get(0).stops.size() == 3 && recovered.get(1).name.equals("Second"), "new PLAN flushes a truncated but valid previous prefix");
        String corruptHeader = good.replace("PLAN\tkeep\t3", "PLAN\tkeep\t9") + "PLAN\tBad\tbad\nSTOP\tignored\tIgnored\t1\t2\t3000\nPLAN\tNext\t1\n" + rawStop(9);
        List<TourPlanCodec.Plan> afterBadHeader = TourPlanCodec.decode(corruptHeader);
        check(afterBadHeader.size() == 2 && afterBadHeader.get(0).name.equals("keep") && afterBadHeader.get(1).name.equals("Next"), "malformed next header does not discard earlier plan");

        List<TourPlanCodec.Plan> duplicate = TourPlanCodec.decode("FT_PLANS\t1\nPLAN\tdup\t3\nSTOP\ta\tA\t1\t2\t3000\nSTOP\ta\tA again\t3\t4\t5000\nSTOP\tc\tC\t5\t6\t7000\n");
        check(duplicate.size() == 1 && duplicate.get(0).stops.size() == 2, "duplicate stable key ignored without losing next stop");
        check(duplicate.get(0).stops.get(1).key.equals("c"), "correct stop kept after duplicate");

        String invalidValues = "FT_PLANS\t1\nPLAN\tbounds\t7\n"
                + "STOP\t\tEmpty key\t1\t2\t3000\n"
                + "STOP\tk1\t\t1\t2\t3000\n"
                + "STOP\tk2\tLat high\t91\t2\t3000\n"
                + "STOP\tk3\tLng low\t1\t-181\t3000\n"
                + "STOP\tk4\tToo short\t1\t2\t2999\n"
                + "STOP\tk5\tToo long\t1\t2\t86400001\n"
                + "STOP\tk6\tFine\t1\t2\t3000\n";
        List<TourPlanCodec.Plan> bounds = TourPlanCodec.decode(invalidValues);
        check(bounds.size() == 1 && bounds.get(0).stops.size() == 1 && bounds.get(0).stops.get(0).key.equals("k6"), "out-of-range stop values rejected, valid trailing stop retained");
        String nan = "FT_PLANS\t1\nPLAN\tn\t2\nSTOP\ta\tA\tNaN\t2\t3000\nSTOP\tb\tB\t1\tInfinity\t3000\n";
        check(TourPlanCodec.decode(nan).isEmpty(), "non-finite coordinates never enter a saved route");
        check(TourPlanCodec.decode("FT_PLANS\t1\nPLAN\t\t1\n" + rawStop(0)).isEmpty(), "empty plan name ignored");
        check(TourPlanCodec.decode("FT_PLANS\t1\nPLAN\tzero\t0\n" + rawStop(0)).isEmpty(), "zero-count plan cannot capture following stops");
        StringBuilder longName = new StringBuilder("FT_PLANS\t1\nPLAN\t");
        for (int i = 0; i < 81; i++) longName.append('x');
        longName.append("\t1\n").append(rawStop(0));
        check(TourPlanCodec.decode(longName.toString()).isEmpty(), "overlong plan name rejected");
        StringBuilder longStop = new StringBuilder("FT_PLANS\t1\nPLAN\tlong\t1\nSTOP\tkey\t");
        for (int i = 0; i < 257; i++) longStop.append('y');
        longStop.append("\t1\t2\t3000\n");
        check(TourPlanCodec.decode(longStop.toString()).isEmpty(), "overlong stop text rejected");
        StringBuilder manyStops = new StringBuilder("FT_PLANS\t1\n").append(header(501));
        for (int i = 0; i < 501; i++) manyStops.append(rawStop(i));
        check(TourPlanCodec.decode(manyStops.toString()).isEmpty(), "declared route over 500 stops rejected");
        StringBuilder maxStops = new StringBuilder("FT_PLANS\t1\n").append(header(500));
        for (int i = 0; i < 500; i++) maxStops.append(rawStop(i));
        List<TourPlanCodec.Plan> full = TourPlanCodec.decode(maxStops.toString());
        check(full.size() == 1 && full.get(0).stops.size() == 500, "500 stops still decodable");
        StringBuilder tooManyPlans = new StringBuilder("FT_PLANS\t1\n");
        for (int i = 0; i < 34; i++) tooManyPlans.append("PLAN\tRoute ").append(i).append("\t2\n").append(rawStop(i * 2)).append(rawStop(i * 2 + 1));
        check(TourPlanCodec.encode(Collections.nCopies(34, original.get(1))).length() > 0, "encoder still serializes raw input");
        List<TourPlanCodec.Plan> capped = TourPlanCodec.decode(tooManyPlans.toString());
        check(capped.size() == TourPlanCodec.MAX_PLANS, "decoder caps stored plans at 30");
        check(capped.get(29).name.equals("Route 29"), "last accepted plan has expected name");
        check(TourPlanCodec.decode("FT_PLANS\t1\n").isEmpty() && TourPlanCodec.MAX_STOPS_PER_PLAN == 500, "store limits exposed to UI");

        System.out.println("ALL TOUR PLAN CODEC TESTS PASSED (" + checks + " checks)");
    }
}
