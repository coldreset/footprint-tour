package com.footprinttour.app;

import android.content.Context;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 离线 GeoNames 数据目录（地名、坐标、国家与大洲），所有查询只读本机资源。 */
public final class CityCatalog {
    public static final int REGION_ALL = 0;
    public static final int REGION_CHINA = 1;
    public static final int REGION_ASIA = 2;
    public static final int REGION_EUROPE = 3;
    public static final int REGION_AFRICA = 4;
    public static final int REGION_NORTH_AMERICA = 5;
    public static final int REGION_SOUTH_AMERICA = 6;
    public static final int REGION_OCEANIA = 7;
    public static final int REGION_OTHER = 8;
    public static final int REGION_COUNT = 9;

    private static volatile boolean loaded = false;
    private static City[] cities = new City[0];
    /** 有中文译名的子集，保持与完整目录相同的人口排序。 */
    private static City[] citiesZh = new City[0];
    private static Map<String, String> countryNamesZh = new HashMap<>();
    private static Map<String, String> countryNamesEn = new HashMap<>();
    private static Map<String, Integer> indexByKey = new HashMap<>();
    private static Map<String, Integer> indexByKeyZh = new HashMap<>();
    private static List<String> countryCodes = new ArrayList<>();
    private static List<String> countryCodesZh = new ArrayList<>();
    private static int[] regionCounts = new int[REGION_COUNT];
    private static int[] regionCountsZh = new int[REGION_COUNT];

    private CityCatalog() {}

    public static synchronized void ensureLoaded(Context context) throws IOException {
        if (loaded) return;
        loadFromStreams(context.getAssets().open("countries.tsv"), context.getAssets().open("cities.tsv"));
    }

    /** 纯 Java 载入入口，便于在桌面 JVM 直接验证随 APK 打包的同一份数据。 */
    static synchronized void loadFromStreams(InputStream countryInput, InputStream cityInput) throws IOException {
        if (loaded) return;
        Map<String, String> ccToContinent = new HashMap<>();
        Map<String, String> namesZh = new HashMap<>();
        Map<String, String> namesEn = new HashMap<>();
        BufferedReader cr = new BufferedReader(new InputStreamReader(
                countryInput, StandardCharsets.UTF_8));
        try {
            String line;
            while ((line = cr.readLine()) != null) {
                String[] p = line.split("\t", -1);
                if (p.length < 3 || p[0].isEmpty()) continue;
                String zh = p[1];
                String en = p.length >= 4 && !p[3].isEmpty() ? p[3] : (zh.isEmpty() ? p[0] : zh);
                namesZh.put(p[0], zh);
                namesEn.put(p[0], en);
                ccToContinent.put(p[0], p[2]);
            }
        } finally {
            cr.close();
        }

        ArrayList<City> list = new ArrayList<>(180000);
        ArrayList<City> listZh = new ArrayList<>(34000);
        Map<String, Integer> keys = new HashMap<>();
        Map<String, Integer> keysZh = new HashMap<>();
        int[] counts = new int[REGION_COUNT];
        int[] countsZh = new int[REGION_COUNT];
        boolean[] legacyRestored = new boolean[LegacyCities.count()];
        BufferedReader br = new BufferedReader(new InputStreamReader(
                cityInput, StandardCharsets.UTF_8));
        try {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.isEmpty()) continue;
                String[] p = line.split("\t", -1);
                if (p.length < 8) continue;
                String cc = p[3];
                String continent = p[4];
                int region = "CN".equals(cc) ? REGION_CHINA : regionIndex(continent);
                String countryZh = namesZh.get(cc);
                if (countryZh == null) countryZh = "";
                String countryEn = namesEn.get(cc);
                if (countryEn == null || countryEn.isEmpty()) countryEn = cc;
                City city;
                try {
                    String nameZh = p.length >= 9 ? p[8] : "";
                    city = new City(nameZh, p[1], p[2], cc, countryZh, countryEn, continent, region,
                            Double.parseDouble(p[5]), Double.parseDouble(p[6]), Integer.parseInt(p[7]));
                } catch (NumberFormatException badRow) {
                    continue;
                }
                LegacyCities.restoreFirst(city, legacyRestored);
                if (p.length >= 10) city.appendSearchAliases(p[9]);
                String stable = TourPlanCodec.stableKey(city.latinName, city.lat, city.lng);
                if (!keys.containsKey(stable)) keys.put(stable, list.size());
                list.add(city);
                if (city.hasChineseName()) {
                    if (!keysZh.containsKey(stable)) keysZh.put(stable, listZh.size());
                    listZh.add(city);
                }
            }
        } finally {
            br.close();
        }

        City[] all = list.toArray(new City[0]);
        City[] localized = listZh.toArray(new City[0]);
        for (City c : all) {
            counts[REGION_ALL]++;
            counts[c.region]++;
            if (c.hasChineseName()) {
                countsZh[REGION_ALL]++;
                countsZh[c.region]++;
            }
        }
        final Map<String, String> sortEn = namesEn;
        final Map<String, String> sortZh = namesZh;
        ArrayList<String> codes = new ArrayList<>(namesEn.keySet());
        Collections.sort(codes, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                int r = sortEn.get(a).compareTo(sortEn.get(b));
                return r != 0 ? r : a.compareTo(b);
            }
        });
        Set<String> presentZh = new HashSet<>();
        for (City c : localized) presentZh.add(c.countryCode);
        ArrayList<String> codesZh = new ArrayList<>();
        for (String cc : presentZh) {
            String name = sortZh.get(cc);
            if (name != null && !name.isEmpty()) codesZh.add(cc);
        }
        Collections.sort(codesZh, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                int r = sortZh.get(a).compareTo(sortZh.get(b));
                return r != 0 ? r : a.compareTo(b);
            }
        });
        countryNamesZh = namesZh;
        countryNamesEn = namesEn;
        countryCodes = codes;
        countryCodesZh = codesZh;
        regionCounts = counts;
        regionCountsZh = countsZh;
        cities = all;
        citiesZh = localized;
        indexByKey = keys;
        indexByKeyZh = keysZh;
        loaded = true;
    }

    private static int regionIndex(String continent) {
        if ("AS".equals(continent)) return REGION_ASIA;
        if ("EU".equals(continent)) return REGION_EUROPE;
        if ("AF".equals(continent)) return REGION_AFRICA;
        if ("NA".equals(continent)) return REGION_NORTH_AMERICA;
        if ("SA".equals(continent)) return REGION_SOUTH_AMERICA;
        if ("OC".equals(continent)) return REGION_OCEANIA;
        return REGION_OTHER;
    }

    /** 完整目录（17 万余条），用于数据校验与英文模式。 */
    public static City[] getCities() { return cities; }

    /** 当前系统语言实际可展示的目录：中文为有译名的子集，其它语言为完整目录。 */
    public static City[] getVisibleCities() {
        return AppLocale.isChinese() ? citiesZh : cities;
    }

    /** Original catalog index for a saved plan stop, or -1 if it no longer exists. */
    public static int findIndex(String stableKey) {
        Integer value = (AppLocale.isChinese() ? indexByKeyZh : indexByKey).get(stableKey);
        return value == null ? -1 : value;
    }

    public static int countInRegion(int region) {
        int[] counts = AppLocale.isChinese() ? regionCountsZh : regionCounts;
        return region < 0 || region >= counts.length ? 0 : counts[region];
    }

    public static String countryName(String cc) {
        String n = AppLocale.isChinese() ? countryNamesZh.get(cc) : countryNamesEn.get(cc);
        return n == null || n.isEmpty() ? cc : n;
    }

    public static List<String> getCountryCodes() {
        return AppLocale.isChinese() ? countryCodesZh : countryCodes;
    }

    /** 指定范围内当前语言实际可展示的国家/地区代码，按当前语言名称排序。 */
    public static List<String> countryCodesInRegion(int region) {
        List<String> ordered = getCountryCodes();
        if (region == REGION_ALL) return ordered;
        Set<String> present = new HashSet<>();
        for (City c : getVisibleCities()) if (c.region == region) present.add(c.countryCode);
        ArrayList<String> out = new ArrayList<>();
        for (String cc : ordered) if (present.contains(cc)) out.add(cc);
        return out;
    }

    /** 小写、去重音、标点归一为空格；中文、日文汉字等原样保留。 */
    public static String normalizeSearch(String raw) {
        return TourMath.normalizeSearch(raw);
    }

    public static boolean matches(City c, String normalizedQuery) {
        return TourMath.matchesText(c.searchText, normalizedQuery);
    }

    /**
     * 搜索时查全球；搜索为空时按大洲/中国范围与可选国家/地区筛选。
     * 输入已排序（人口多的在前），返回匹配的目录下标。
     */
    public static int[] filter(int region, String countryCode, String rawQuery) {
        return TourMath.filterIndices(getVisibleCities(), region, countryCode, rawQuery);
    }
}
