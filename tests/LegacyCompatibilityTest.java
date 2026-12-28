package com.footprinttour.app;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** 验证早期 64 城落点、顺路排序和全球目录回归（纯 JVM，无 Android 设备依赖）。 */
public final class LegacyCompatibilityTest {
    private static int checks = 0;

    private static void check(boolean ok, String name) {
        checks++;
        if (!ok) throw new AssertionError("FAILED: " + name);
    }

    private static City at(String name, double lat, double lng) {
        return new City(name, name, "", "XX", "国家", "Country", "XX", CityCatalog.REGION_OTHER,
                lat, lng, 1000);
    }

    private static int indexOf(City[] cities, String name) {
        for (int i = 0; i < cities.length; i++) if (name.equals(cities[i].nameZh)) return i;
        return -1;
    }

    private static double angularDistance(double lat1, double lng1, double lat2, double lng2) {
        double dy = lat1 - lat2;
        double dx = (lng1 - lng2) * Math.cos(Math.toRadians((lat1 + lat2) * 0.5));
        return Math.sqrt(dx * dx + dy * dy);
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.CHINA);
        // 纯函数：起点最近优先、访问后从上一站继续、输出是输入的一个排列且不改输入顺序。
        City[] grid = {
                at("E", 0.0, 3.0), at("B", 0.0, 1.0), at("D", 1.0, 2.0),
                at("A", 0.0, 0.0), at("C", 1.0, 1.0)
        };
        List<Integer> picked = new ArrayList<>(Arrays.asList(0, 1, 2, 3, 4));
        List<Integer> route = RouteOptimizer.orderByNearest(picked, grid, 0.0, 0.0);
        check(route.equals(Arrays.asList(3, 1, 4, 2, 0)), "从起点就近串成一条连续路线");
        check(picked.equals(Arrays.asList(0, 1, 2, 3, 4)), "规划不改变用户勾选顺序");
        check(RouteOptimizer.orderByNearest(new ArrayList<Integer>(), grid, 0.0, 0.0).isEmpty(), "空选返回空路线");
        check(RouteOptimizer.orderByNearest(Arrays.asList(2), grid, 9.0, 9.0).equals(Arrays.asList(2)), "单站不重排");
        City[] many = new City[RouteOptimizer.MAX_SMART_STOPS + 1];
        List<Integer> oversized = new ArrayList<>();
        for (int i = 0; i < many.length; i++) {
            many[i] = at("P" + i, i * 0.01, i * 0.01);
            oversized.add(i);
        }
        check(RouteOptimizer.orderByNearest(oversized, many, 40.0, 40.0).equals(oversized), "超过上限保持勾选顺序");

        CityCatalog.loadFromStreams(new FileInputStream("footprint-tour/assets/countries.tsv"),
                new FileInputStream("footprint-tour/assets/cities.tsv"));
        City[] all = CityCatalog.getCities();
        check(all.length == 172619, "全球目录条数不变");
        check(CityCatalog.getVisibleCities().length == 33697, "中文子集条数不变");
        for (int i = 0; i < LegacyCities.count(); i++) {
            String name = LegacyCities.name(i);
            int id = indexOf(all, name);
            check(id >= 0, "旧城仍在目录：" + name);
            // 直接核对公共入口的实际结果，而非只测静态数组。
            boolean exact = false;
            for (City c : all) {
                if (name.equals(c.nameZh)) { exact = Math.abs(c.lat - expectedLat(name)) < 1e-9
                        && Math.abs(c.lng - expectedLng(name)) < 1e-9; break; }
            }
            check(exact, "恢复旧精选坐标：" + name);
        }
        int beijing = indexOf(all, "北京");
        check(all[beijing].lat == 39.9042 && all[beijing].lng == 116.4074, "北京恢复 39.9042,116.4074");
        int shanghai = indexOf(all, "上海");
        check(all[shanghai].lat == 31.2304 && all[shanghai].lng == 121.4737, "上海恢复 31.2304,121.4737");
        int xishuangbanna = indexOf(all, "西双版纳");
        check(xishuangbanna >= 0 && all[xishuangbanna].lat == 22.0074 && all[xishuangbanna].lng == 100.7979,
                "西双版纳使用旧落点");
        check(CityCatalog.matches(all[xishuangbanna], CityCatalog.normalizeSearch("西双版纳")), "西双版纳可搜索");
        check(CityCatalog.matches(all[xishuangbanna], CityCatalog.normalizeSearch("允景洪")), "旧新别名都可搜索");
        int haikouCount = 0;
        for (City c : all) if ("海口".equals(c.nameZh)) {
            haikouCount++;
            if (haikouCount == 1) check(c.lat == 20.0440 && c.lng == 110.1999, "只还原海南海口主记录");
            else check(c.lat != 20.0440, "不误改同名其他城镇");
        }
        check(haikouCount >= 2, "同名主次记录均存在");
        int dublin = indexOf(all, "都柏林");
        if (dublin < 0) { for (int i = 0; i < all.length; i++) if ("Dublin".equals(all[i].latinName) && "IE".equals(all[i].countryCode)) dublin = i; }
        check(dublin >= 0 && all[dublin].lat != 39.9042, "世界其它地点坐标不变");
        int tokyo = -1;
        for (int i = 0; i < all.length; i++) if ("Tokyo".equals(all[i].latinName) && "JP".equals(all[i].countryCode)) { tokyo = i; break; }
        check(tokyo >= 0 && all[tokyo].countryName().equals("日本") && Math.abs(all[tokyo].lat - 35.6895) < 0.2, "东京仍为 GeoNames 坐标");

        // 用真实坐标验证：从广州出发先到同城广州；珠江口两岸中，珠海比深圳更靠近广州。
        List<Integer> realPick = new ArrayList<>();
        realPick.add(idx(all, "北京")); realPick.add(idx(all, "上海")); realPick.add(idx(all, "珠海"));
        realPick.add(idx(all, "广州")); realPick.add(idx(all, "深圳"));
        List<Integer> realRoute = RouteOptimizer.orderByNearest(realPick, all, 23.1291, 113.2644);
        check(realRoute.get(0) == idx(all, "广州") && realRoute.get(1) == idx(all, "珠海"), "从广州附近出发先访问广州、珠海");
        double length = 0.0, prevLat = 23.1291, prevLng = 113.2644;
        for (int id : realRoute) {
            length += angularDistance(prevLat, prevLng, all[id].lat, all[id].lng);
            prevLat = all[id].lat; prevLng = all[id].lng;
        }
        double pickedLength = 0.0; prevLat = 23.1291; prevLng = 113.2644;
        for (int id : realPick) {
            pickedLength += angularDistance(prevLat, prevLng, all[id].lat, all[id].lng);
            prevLat = all[id].lat; prevLng = all[id].lng;
        }
        check(length < pickedLength, "顺路路线短于按人口顺序的大跨跳");
        check(realRoute.size() == realPick.size() && realRoute.containsAll(realPick), "不漏站、不重复");
        System.out.println("ALL LEGACY COMPATIBILITY TESTS PASSED (" + checks + " checks)");
    }

    private static int idx(City[] all, String name) {
        int id = indexOf(all, name);
        if (id < 0) throw new AssertionError("missing " + name);
        return id;
    }

    private static double expectedLat(String name) {
        for (int i = 0; i < LegacyCities.count(); i++) if (LegacyCities.name(i).equals(name)) return point(i)[0];
        throw new AssertionError(name);
    }

    private static double expectedLng(String name) {
        for (int i = 0; i < LegacyCities.count(); i++) if (LegacyCities.name(i).equals(name)) return point(i)[1];
        throw new AssertionError(name);
    }

    private static double[] point(int i) {
        try {
            java.lang.reflect.Field f = LegacyCities.class.getDeclaredField("POINTS");
            f.setAccessible(true);
            return ((double[][]) f.get(null))[i];
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
}
