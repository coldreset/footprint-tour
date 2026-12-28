package com.footprinttour.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** 纯 Java 的最近邻路线规划：每一步从尚未访问的地点中选离当前位置最近的一站。 */
public final class RouteOptimizer {
    /** 超过这个规模不做二次方规划，避免用户全选上万地点时界面卡死。 */
    public static final int MAX_SMART_STOPS = 256;

    private RouteOptimizer() {}

    public static List<Integer> orderByNearest(Collection<Integer> chosen, City[] cities,
                                                double startLat, double startLng) {
        ArrayList<Integer> remaining = new ArrayList<>(chosen);
        if (remaining.size() <= 1 || remaining.size() > MAX_SMART_STOPS) return remaining;
        ArrayList<Integer> route = new ArrayList<>(remaining.size());
        double lat = startLat;
        double lng = startLng;
        while (!remaining.isEmpty()) {
            int best = 0;
            double bestDistance = Double.POSITIVE_INFINITY;
            for (int i = 0; i < remaining.size(); i++) {
                City c = cities[remaining.get(i)];
                double dy = c.lat - lat;
                double dx = (c.lng - lng) * Math.cos(Math.toRadians((c.lat + lat) * 0.5));
                double distance = dx * dx + dy * dy;
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = i;
                }
            }
            Integer nextId = remaining.remove(best);
            City next = cities[nextId];
            route.add(nextId);
            lat = next.lat;
            lng = next.lng;
        }
        return route;
    }
}
