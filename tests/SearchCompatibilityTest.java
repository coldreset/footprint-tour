package com.footprinttour.app;

import java.io.FileInputStream;
import java.util.Locale;

/** Offline catalog search aliases, using the real packaged TSV files (pure JVM). */
public final class SearchCompatibilityTest {
    private static int checks = 0;

    private static void check(boolean ok, String name) {
        checks++;
        if (!ok) throw new AssertionError("FAILED: " + name);
    }

    private static int count(String query, String zhName) {
        int n = 0;
        for (int id : CityCatalog.filter(CityCatalog.REGION_ALL, "", query)) {
            City c = CityCatalog.getVisibleCities()[id];
            if (zhName.equals(c.nameZh)) n++;
        }
        return n;
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.CHINA);
        CityCatalog.loadFromStreams(new FileInputStream("footprint-tour/assets/countries.tsv"),
                new FileInputStream("footprint-tour/assets/cities.tsv"));
        City[] all = CityCatalog.getCities();
        City[] zh = CityCatalog.getVisibleCities();
        System.out.println("catalog all=" + all.length + " visible=" + zh.length + " locale=" + Locale.getDefault().getLanguage());
        check(all.length == 172619 && zh.length == 33697, "完整库与中文子集条数保持不变");

        int[] shanghai = CityCatalog.filter(CityCatalog.REGION_ALL, "", "shanghai");
        check(shanghai.length > 0 && "上海".equals(zh[shanghai[0]].nameZh), "全拼命名 shanghai 可找到上海");
        int[] beijing = CityCatalog.filter(CityCatalog.REGION_ALL, "", "BJ");
        check(beijing.length > 0 && "北京".equals(zh[beijing[0]].nameZh), "首字母大写 BJ 可找到北京");
        int[] shenzhen = CityCatalog.filter(CityCatalog.REGION_ALL, "", "sz");
        check(shenzhen.length > 0 && "深圳".equals(zh[shenzhen[0]].nameZh), "首字母 sz 可找到深圳");
        check(count("chongqing", "重庆") > 0, "全拼命名 chongqing 可找到重庆");
        check(count("pku", "北京大学") == 0, "不会凭空生成不存在的别名");
        check(count("Peking", "北京") > 0, "旧称 Peking 可找到北京");
        check(count("北平", "北京") > 0, "旧称北平可找到北京");
        check(count("汉城", "首尔") > 0, "旧称汉城可找到首尔");
        check(count("雪梨", "悉尼") > 0, "别名雪梨可找到悉尼");
        check(count("蓉城", "成都") > 0, "别称蓉城可找到成都");

        City beijingCity = zh[beijing[0]];
        check("北京".equals(beijingCity.name()) && "Beijing".equals(beijingCity.latinName),
                "搜索别名不改变实际显示名");
        boolean tokyo = false;
        boolean dublin = false;
        for (City c : all) {
            if ("Tokyo".equals(c.latinName) && "东京".equals(c.nameZh)) tokyo = true;
            if ("Dublin".equals(c.latinName) && c.population > 0) dublin = true;
        }
        check(tokyo && dublin, "没有拼音列的外国城市仍正确载入");
        System.out.println("ALL SEARCH COMPATIBILITY TESTS PASSED (" + checks + " checks)");
    }
}
