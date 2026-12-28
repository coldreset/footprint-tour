package com.footprinttour.app;

import java.util.Locale;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/** 纯 JVM 逻辑自测（不依赖 JUnit）。运行：见 tools/test-core.ps1。 */
public final class TourCoreTest {
    private static int checks = 0;

    private static void check(boolean ok, String label) {
        checks++;
        if (!ok) throw new AssertionError("FAILED: " + label);
    }

    private static void eq(Object got, Object want, String label) {
        checks++;
        if (got == null ? want != null : !got.equals(want)) {
            throw new AssertionError("FAILED: " + label + " expected=[" + want + "] got=[" + got + "]");
        }
    }

    private static City city(String name, String latin, String aliases, String cc, int region,
                             double lat, double lng, int pop) {
        return new City(name, latin, aliases, cc, "国家" + cc, "Country-" + cc, "XX", region, lat, lng, pop);
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE);
        // 时间与数字显示
        eq(TourMath.clampDwellSeconds(-1), 3, "clamp low");
        eq(TourMath.clampDwellSeconds(20), 20, "clamp middle");
        eq(TourMath.clampDwellSeconds(99999), 3600, "clamp high");
        eq(TourMath.formatCount(172619), "172,619", "count grouping");
        eq(TourMath.formatCount(-5), "0", "count negative");
        eq(TourMath.compactCount(4971), "4,971", "compact small");
        eq(TourMath.compactCount(10000), "1万", "compact exact wan");
        eq(TourMath.compactCount(36373), "3.6万", "compact decimal wan");
        eq(TourMath.compactCount(172619), "17.3万", "compact all");
        eq(TourMath.formatDurationSeconds(0), "0 秒", "duration zero");
        eq(TourMath.formatDurationSeconds(59), "59 秒", "duration seconds");
        eq(TourMath.formatDurationSeconds(60), "1 分", "duration minute");
        eq(TourMath.formatDurationSeconds(65), "1 分 5 秒", "duration minute rest");
        eq(TourMath.formatDurationSeconds(3600), "1 小时", "duration hour");
        eq(TourMath.formatDurationSeconds(3660), "1 小时 1 分", "duration hour minute");
        eq(TourMath.formatDurationSeconds(86400), "1 天", "duration day");
        eq(TourMath.formatDurationSeconds(172619L * 20L), "39 天 22 小时", "duration huge tour");

        // 中英文与重音归一化
        eq(TourMath.normalizeSearch("  São   Paulo!! "), "sao paulo", "diacritics and punctuation");
        eq(TourMath.normalizeSearch("New-York"), "new york", "hyphen to space");
        eq(TourMath.normalizeSearch("  "), "", "blank query");
        eq(TourMath.normalizeSearch(null), "", "null query");
        eq(TourMath.normalizeSearch("北京·朝阳"), "北京 朝阳", "Chinese punctuation");
        eq(TourMath.normalizeSearch("München"), "munchen", "umlaut");

        City beijing = city("北京", "Beijing", "北京|北京市|Peking|北平", "CN", 1, 39.9, 116.4, 18960744);
        City shanghai = city("上海", "Shanghai", "上海|上海市|沪", "CN", 1, 31.2, 121.5, 22315474);
        City tokyo = city("东京", "Tokyo", "东京|東京|Tokio", "JP", 2, 35.68, 139.69, 13960000);
        City paris = city("巴黎", "Paris", "巴黎|Paris", "FR", 3, 48.85, 2.35, 11000000);
        City lyon = city("里昂", "Lyon", "里昂|Lyon", "FR", 3, 45.76, 4.83, 500000);
        City sao = city("圣保罗", "São Paulo", "圣保罗|Sao Paulo", "BR", 6, -23.55, -46.63, 12000000);
        City newYork = city("纽约", "New York", "纽约|New York City|NYC", "US", 5, 40.71, -74.0, 8800000);
        City sydney = city("悉尼", "Sydney", "悉尼|Sydney", "AU", 7, -33.87, 151.21, 5000000);
        City cairo = city("开罗", "Cairo", "开罗|القاهرة", "EG", 4, 30.04, 31.23, 9000000);
        City[] all = {beijing, shanghai, tokyo, paris, lyon, sao, newYork, sydney, cairo};

        eq(beijing.searchText.contains("peking"), true, "alias indexed");
        eq(TourMath.matchesText(beijing.searchText, TourMath.normalizeSearch("BEIJING")), true, "uppercase English");
        eq(TourMath.matchesText(beijing.searchText, TourMath.normalizeSearch("Bei Jing")), true, "split reading");
        eq(TourMath.matchesText(beijing.searchText, TourMath.normalizeSearch("peking")), true, "historical alias");
        eq(TourMath.matchesText(beijing.searchText, TourMath.normalizeSearch("北京")), true, "Chinese name");
        eq(TourMath.matchesText(beijing.searchText, TourMath.normalizeSearch("上海")), false, "wrong Chinese name");
        eq(TourMath.matchesText(sao.searchText, TourMath.normalizeSearch("sao paulo")), true, "accent-insensitive");
        eq(TourMath.matchesText(sao.searchText, TourMath.normalizeSearch("saopaulo")), true, "compact spelling");
        eq(TourMath.matchesText(sao.searchText, TourMath.normalizeSearch("paulo sao")), true, "any token order");
        eq(TourMath.matchesText(newYork.searchText, TourMath.normalizeSearch("newyork")), true, "compact two-word city");
        eq(TourMath.matchesText(newYork.searchText, TourMath.normalizeSearch("nyc")), true, "alias NYC");
        eq(TourMath.matchesText(newYork.searchText, TourMath.normalizeSearch("new london")), false, "all tokens required");

        // 范围、国家筛选以及搜索时无视范围查全球
        eq(TourMath.filterIndices(all, 0, "", "").length, 9, "all region");
        eq(TourMath.filterIndices(all, 1, "", "").length, 2, "China region");
        eq(TourMath.filterIndices(all, 3, "", "").length, 2, "Europe region");
        eq(TourMath.filterIndices(all, 0, "US", "").length, 1, "country within all");
        eq(TourMath.filterIndices(all, 3, "FR", "").length, 2, "country within Europe");
        eq(TourMath.filterIndices(all, 3, "DE", "").length, 0, "empty country");
        eq(TourMath.filterIndices(all, 1, "FR", "").length, 0, "country outside region");
        int[] fr = TourMath.filterIndices(all, 3, "FR", "");
        eq(all[fr[0]].name(), "巴黎", "population order first");
        eq(all[fr[1]].name(), "里昂", "population order second");
        int[] global = TourMath.filterIndices(all, 3, "DE", "paris");
        eq(global.length, 1, "search ignores region and country");
        eq(all[global[0]], paris, "global search hit Paris");
        eq(TourMath.filterIndices(all, 0, "", "SÃO").length, 1, "global accent alias search");
        eq(TourMath.filterIndices(all, 0, "", "京都").length, 0, "no false positive");
        eq(TourMath.filterIndices(all, 0, "", "zzzzzz").length, 0, "no match");
        eq(TourMath.filterIndices(all, 0, "", "   ").length, 9, "blank query means all");

        // 英文系统：英文/拉丁地名与英文单位，不再混入中文后缀。
        Locale.setDefault(Locale.US);
        eq(beijing.name(), "Beijing", "English display name");
        eq(beijing.nameZh, "北京", "Chinese name kept for search");
        eq(beijing.countryName(), "Country-CN", "English country name");
        eq(TourMath.compactCount(36373), "36,373", "English compact count");
        eq(TourMath.formatDurationSeconds(0), "0 sec", "English duration zero");
        eq(TourMath.formatDurationSeconds(59), "59 sec", "English duration seconds");
        eq(TourMath.formatDurationSeconds(60), "1 min", "English duration minute");
        eq(TourMath.formatDurationSeconds(65), "1 min 5 sec", "English duration minute rest");
        eq(TourMath.formatDurationSeconds(3600), "1 hr", "English duration hour");
        eq(TourMath.formatDurationSeconds(3660), "1 hr 1 min", "English duration hour minute");
        eq(TourMath.formatDurationSeconds(86400), "1 day", "English duration day");
        eq(TourMath.formatDurationSeconds(172619L * 20L), "39 days 22 hr", "English huge tour");
        eq(TourMath.matchesText(beijing.searchText, TourMath.normalizeSearch("北京")), true, "Chinese alias still searchable in English mode");
        eq(AppLocale.regionLabel(CityCatalog.REGION_EUROPE), "Europe", "English region");
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE);
        eq(AppLocale.regionLabel(CityCatalog.REGION_EUROPE), "欧洲", "Chinese region");

        // 应用内更新的纯 JVM 安全校验
        eq(UpdateLogic.hex(new byte[] {0, 15, 16, (byte) 255}), "000f10ff", "hex lower-case");
        eq(UpdateLogic.isValidSha256("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"), true, "valid sha256");
        eq(UpdateLogic.isValidSha256("BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD"), false, "manifest hash must be lower-case");
        eq(UpdateLogic.isValidSha256("ba7816bf"), false, "short sha256");
        eq(UpdateLogic.isValidSha256("zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz"), false, "non-hex hash");
        eq(UpdateLogic.sha256Hex(new ByteArrayInputStream(new byte[0])), "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", "sha256 empty");
        eq(UpdateLogic.sha256Hex(new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8))), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", "sha256 abc");
        eq(UpdateLogic.isHttpsUrl("https://github.com/coldreset/footprint-tour/releases/latest/download/update.json"), true, "HTTPS feed");
        eq(UpdateLogic.isHttpsUrl("http://github.com/coldreset/footprint-tour"), false, "plain HTTP rejected");
        eq(UpdateLogic.isHttpsUrl("https://user:pass@github.com/file"), false, "URL userinfo rejected");
        eq(UpdateLogic.isHttpsUrl("https:///no-host"), false, "missing host rejected");
        eq(UpdateLogic.isHttpsUrl("file:///etc/passwd"), false, "file URL rejected");
        eq(UpdateLogic.isHttpsUrl(null), false, "null URL rejected");
        eq(UpdateLogic.contentRangeStart("bytes 1024-4095/8192"), 1024L, "Content-Range start");
        eq(UpdateLogic.contentRangeStart("BYTES 0-99/*"), 0L, "Content-Range zero and unknown total");
        eq(UpdateLogic.contentRangeStart("bytes */8192"), -1L, "Content-Range unsatisfied form");
        eq(UpdateLogic.contentRangeStart("bytes -1-10/20"), -1L, "Content-Range negative start");
        eq(UpdateLogic.contentRangeStart("items 1-2/3"), -1L, "Content-Range wrong unit");
        eq(UpdateLogic.contentRangeStart(null), -1L, "Content-Range missing");
        eq(UpdateLogic.isRetryableHttpStatus(408), true, "retry request timeout");
        eq(UpdateLogic.isRetryableHttpStatus(429), true, "retry rate limit");
        eq(UpdateLogic.isRetryableHttpStatus(500), true, "retry server error");
        eq(UpdateLogic.isRetryableHttpStatus(502), true, "retry bad gateway");
        eq(UpdateLogic.isRetryableHttpStatus(503), true, "retry unavailable");
        eq(UpdateLogic.isRetryableHttpStatus(504), true, "retry gateway timeout");
        eq(UpdateLogic.isRetryableHttpStatus(404), false, "do not retry missing asset");
        eq(UpdateLogic.isRetryableHttpStatus(403), false, "do not hammer forbidden endpoint");
        eq(UpdateLogic.retryDelayMillis(1), 1000L, "first retry delay");
        eq(UpdateLogic.retryDelayMillis(2), 2000L, "second retry delay");
        eq(UpdateLogic.retryDelayMillis(3), 4000L, "third retry delay");
        eq(UpdateLogic.retryDelayMillis(4), 8000L, "capped retry delay");
        eq(UpdateLogic.retryDelayMillis(99), 8000L, "retry delay stays capped");

        System.out.println("ALL CORE TESTS PASSED (" + checks + " checks)");
    }
}
