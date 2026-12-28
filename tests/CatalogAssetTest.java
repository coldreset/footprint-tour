package com.footprinttour.app;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** 桌面 JVM 回归测试：直接加载 APK 打包用的真实 TSV，不依赖安卓设备。 */
public final class CatalogAssetTest {
    private static int checks = 0;

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError("FAILED: " + message);
    }

    public static void main(String[] args) throws IOException {
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE);
        String dir = args.length > 0 ? args[0] : "footprint-tour/assets";
        CityCatalog.loadFromStreams(new FileInputStream(dir + "/countries.tsv"),
                new FileInputStream(dir + "/cities.tsv"));
        City[] cities = CityCatalog.getCities();
        check(cities.length == 172619, "真实城市总数应为 172619，实际 " + cities.length);
        City[] zh = CityCatalog.getVisibleCities();
        check(zh.length == 33697, "中文可见地点应为 33697，实际 " + zh.length);
        check(CityCatalog.countInRegion(CityCatalog.REGION_ALL) == zh.length, "中文全部计数");

        long[] expectedZh = {33697, 4076, 4121, 16821, 835, 6427, 1113, 302, 2};
        long sum = 0;
        for (int r = 0; r < expectedZh.length; r++) {
            check(CityCatalog.countInRegion(r) == expectedZh[r],
                    "中文区域 " + AppLocale.regionLabel(r) + " 计数 " + CityCatalog.countInRegion(r));
            if (r != CityCatalog.REGION_ALL) sum += CityCatalog.countInRegion(r);
        }
        check(sum == zh.length, "中文各区域之和应等于中文全部");

        City first = zh[0];
        check(first.name().equals("上海"), "人口排序首项应上海");
        check(first.name().equals(first.nameZh), "中文界面只显示中文名，不拼接英文");
        check(first.latinName.equals("Shanghai"), "上海英文名");
        check(first.countryCode.equals("CN"), "上海国家代码");
        check(first.countryName().equals("中国"), "上海中文国名，实际 " + first.countryName());
        check(first.region == CityCatalog.REGION_CHINA, "上海归属中国区域");
        check(zh[1].name().equals("重庆"), "人口排序第二项重庆");

        check(CityCatalog.countryName("CN").equals("中国"), "CN 中文名");
        check(CityCatalog.countryName("US").equals("美国"), "US 中文名");
        check(CityCatalog.countryName("FR").equals("法国"), "FR 中文名");
        check(CityCatalog.countryName("JP").equals("日本"), "JP 中文名");
        check(CityCatalog.countryName("ZZ").equals("ZZ"), "未知代码回退");
        check(CityCatalog.getCountryCodes().size() == 238, "中文可见国家/地区总数");
        check(!CityCatalog.countryName("DE").equals("EU"), "国家名不得写成大洲代码");

        for (int i = 0; i < cities.length; i++) {
            City c = cities[i];
            check(c.name().equals(c.hasChineseName() ? c.nameZh : c.latinName), "中文显示不得混入英文 " + i + " " + c.name());
            check(c.countryName() != null && !c.countryName().isEmpty(), "中文国名 " + i);
        }
        for (int i = 0; i < cities.length; i++) {
            City c = cities[i];
            check(c.region >= CityCatalog.REGION_CHINA && c.region <= CityCatalog.REGION_OTHER,
                    "第 " + i + " 行区域合法");
            check(c.lat >= -90 && c.lat <= 90 && Double.isFinite(c.lat), "纬度 " + i);
            check(c.lng >= -180 && c.lng <= 180 && Double.isFinite(c.lng), "经度 " + i);
            check(c.latinName.length() > 0 && !c.latinName.contains("\t"), "英文名称 " + i);
            check(c.countryNameEn != null && !c.countryNameEn.isEmpty(), "英文国名 " + i);
            if (i > 0) check(cities[i - 1].population >= c.population, "人口降序 " + i);
            if (i > 1000 && i % 997 == 0) check(!CityCatalog.matches(c, "zzzzunlikely"),
                    "别名匹配不误报 " + i + " " + c.name() + " region=" + c.region
                            + " textLength=" + c.searchText.length() + " pos=" + c.searchText.indexOf("zzzzunlikely"));
        }

        int[] all = CityCatalog.filter(CityCatalog.REGION_ALL, null, "");
        check(Arrays.equals(all, range(zh.length)), "空条件返回中文完整顺序");
        for (int region = CityCatalog.REGION_CHINA; region <= CityCatalog.REGION_OTHER; region++) {
            int[] ids = CityCatalog.filter(region, null, "");
            check(ids.length == CityCatalog.countInRegion(region),
                    AppLocale.regionLabel(region) + " 筛选数量");
            for (int id : ids) check(zh[id].region == region, "区域筛选结果 " + id);
        }

        int[] france = CityCatalog.filter(CityCatalog.REGION_ALL, "FR", "");
        check(france.length > 1000, "法国城市数量");
        for (int id : france) check(zh[id].countryCode.equals("FR"), "国家筛选 FR " + id);
        check(france[0] == 0 || zh[france[0]].countryCode.equals("FR"), "国家筛选首项");

        Set<String> europeCodes = new HashSet<>(CityCatalog.countryCodesInRegion(CityCatalog.REGION_EUROPE));
        check(europeCodes.contains("FR") && europeCodes.contains("DE"), "欧洲实际国家列表");
        check(!europeCodes.contains("CN") && !europeCodes.contains("US"), "欧洲列表不混入其他区域");
        check(CityCatalog.countryCodesInRegion(CityCatalog.REGION_ALL).size() == 238, "中文全部国家列表");

        int[] tokyo = CityCatalog.filter(CityCatalog.REGION_CHINA, "US", "  TOKYO  ");
        check(tokyo.length > 0, "有搜索词时忽略区域/国家并查全球 Tokyo");
        check(zh[tokyo[0]].countryCode.equals("JP"), "Tokyo 首项应在日本，实际 " + zh[tokyo[0]]);
        check(CityCatalog.matches(zh[tokyo[0]], "tokyo"), "Tokyo 命中");
        for (int id : tokyo) check(CityCatalog.matches(zh[id], "tokyo"), "Tokyo 每条命中 " + id);

        int[] paris = CityCatalog.filter(CityCatalog.REGION_ALL, null, "巴黎");
        check(paris.length > 0 && zh[paris[0]].countryCode.equals("FR"), "中文搜索巴黎");
        check(zh[paris[0]].name().contains("巴黎"), "巴黎中文名，实际 " + zh[paris[0]].name());
        int[] nuovi = CityCatalog.filter(CityCatalog.REGION_ALL, null, "new york");
        check(nuovi.length > 0 && zh[nuovi[0]].countryCode.equals("US"), "多词搜索 new york");
        int[] missing = CityCatalog.filter(CityCatalog.REGION_ALL, null, "no-such-place-zzzzzz");
        check(missing.length == 0, "无结果搜索");
        int[] blank = CityCatalog.filter(CityCatalog.REGION_EUROPE, null, "  \t ");
        check(blank.length == CityCatalog.countInRegion(CityCatalog.REGION_EUROPE), "纯空白等同无搜索");

        // 切到英文系统：完整目录、英文显示、英文国家列表与排序；无需重新加载。
        Locale.setDefault(Locale.US);
        City[] en = CityCatalog.getVisibleCities();
        check(en == cities, "英文模式使用完整目录");
        check(CityCatalog.countInRegion(CityCatalog.REGION_ALL) == 172619, "英文全部计数");
        long[] expectedEn = {172619, 4971, 31402, 74795, 12101, 32596, 11783, 4969, 2};
        long sumEn = 0;
        for (int r = 0; r < expectedEn.length; r++) {
            check(CityCatalog.countInRegion(r) == expectedEn[r], "英文区域 " + AppLocale.regionLabel(r));
            if (r != CityCatalog.REGION_ALL) sumEn += CityCatalog.countInRegion(r);
        }
        check(sumEn == cities.length, "英文各区域之和");
        check(en[0].name().equals("Shanghai"), "英文首项 Shanghai");
        check(en[0].countryName().equals("China"), "英文中国国名，实际 " + en[0].countryName());
        check(CityCatalog.countryName("CN").equals("China"), "英文 CN");
        check(CityCatalog.countryName("CI").equals("Côte d’Ivoire") || CityCatalog.countryName("CI").length() > 0, "英文国名回退可用");
        check(CityCatalog.getCountryCodes().size() == 252, "英文完整国家列表");
        check(CityCatalog.countryCodesInRegion(CityCatalog.REGION_ALL).size() == 252, "英文全部国家列表");
        for (City c : cities) check(c.name().equals(c.latinName), "英文模式只显示拉丁名 " + c.latinName);
        int[] enFrance = CityCatalog.filter(CityCatalog.REGION_ALL, "FR", "");
        check(enFrance.length > 1000 && en[enFrance[0]].latinName.equals("Paris"), "英文法国筛选与巴黎");
        int[] enTokyo = CityCatalog.filter(CityCatalog.REGION_ALL, null, "Tokyo");
        check(enTokyo.length > 0 && en[enTokyo[0]].countryCode.equals("JP"), "英文 Tokyo 搜索");
        int[] enChineseSearch = CityCatalog.filter(CityCatalog.REGION_ALL, null, "北京");
        check(enChineseSearch.length > 0 && en[enChineseSearch[0]].latinName.equals("Beijing"), "英文模式仍可搜中文别名");

        System.out.println("ALL CATALOG ASSET TESTS PASSED (" + checks + " checks, " + cities.length + " real cities)");
    }

    private static int[] range(int n) {
        int[] result = new int[n];
        for (int i = 0; i < n; i++) result[i] = i;
        return result;
    }
}
