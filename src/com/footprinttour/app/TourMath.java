package com.footprinttour.app;

import java.util.Locale;
import java.text.Normalizer;

/** 与界面无关的纯函数，便于在电脑 JVM 上自测。 */
public final class TourMath {
    private TourMath() {}

    /** 小写、去重音、标点归一为空格；中文、日文汉字等原样保留。 */
    public static String normalizeSearch(String raw) {
        if (raw == null) return "";
        String d = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD);
        StringBuilder out = new StringBuilder(d.length());
        boolean gap = false;
        for (int i = 0; i < d.length(); i++) {
            char c = d.charAt(i);
            int type = Character.getType(c);
            if (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK) continue;
            c = Character.toLowerCase(c);
            if (Character.isLetterOrDigit(c)) {
                out.append(c);
                gap = false;
            } else if (!gap && out.length() > 0) {
                out.append(' ');
                gap = true;
            }
        }
        int end = out.length();
        while (end > 0 && out.charAt(end - 1) == ' ') end--;
        out.setLength(end);
        return out.toString();
    }

    /** 归一化后的每个词都必须命中名称、英文名或别名；支持词序任意与去空格写法。 */
    public static boolean matchesText(String searchText, String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isEmpty()) return true;
        int start = 0;
        int n = normalizedQuery.length();
        for (int i = 0; i <= n; i++) {
            if (i == n || normalizedQuery.charAt(i) == ' ') {
                if (i > start && searchText.indexOf(normalizedQuery.substring(start, i)) < 0) return false;
                start = i + 1;
            }
        }
        return true;
    }

    /**
     * 搜索词非空时查全球；为空时按 region 与 countryCode 筛选。返回匹配的目录下标。
     * 结果保持输入顺序（目录已按人口从多到少排好）。
     */
    public static int[] filterIndices(City[] all, int region, String countryCode, String rawQuery) {
        String q = normalizeSearch(rawQuery);
        int[] buf = new int[Math.max(4, Math.min(all.length, 256))];
        int n = 0;
        boolean hasCountry = countryCode != null && !countryCode.isEmpty();
        for (int i = 0; i < all.length; i++) {
            City c = all[i];
            boolean ok;
            if (!q.isEmpty()) ok = matchesText(c.searchText, q);
            else ok = (region == 0 || c.region == region) && (!hasCountry || countryCode.equals(c.countryCode));
            if (!ok) continue;
            if (n == buf.length) {
                int[] bigger = new int[buf.length + (buf.length >> 1) + 8];
                System.arraycopy(buf, 0, bigger, 0, n);
                buf = bigger;
            }
            buf[n++] = i;
        }
        int[] result = new int[n];
        System.arraycopy(buf, 0, result, 0, n);
        return result;
    }

    public static int clampDwellSeconds(int seconds) {
        return Math.max(3, Math.min(3600, seconds));
    }

    public static String formatCount(long value) {
        return String.format(Locale.US, "%,d", Math.max(0L, value));
    }

    public static String compactCount(int value) {
        if (!AppLocale.isChinese()) return formatCount(value);
        if (value < 10000) return formatCount(value);
        double wan = value / 10000.0;
        String s = String.format(Locale.US, wan >= 100 ? "%.0f" : "%.1f", wan);
        if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
        return s + "万";
    }

    /** 估算整条路线停留时间；秒数向下取整到可读单位。 */
    public static String formatDurationSeconds(long seconds) {
        seconds = Math.max(0L, seconds);
        if (!AppLocale.isChinese()) {
            if (seconds < 60L) return seconds + " sec";
            if (seconds < 3600L) {
                long minutes = seconds / 60L;
                long rest = seconds % 60L;
                return minutes + " min" + (rest > 0 ? " " + rest + " sec" : "");
            }
            if (seconds < 86400L) {
                long hours = seconds / 3600L;
                long minutes = (seconds % 3600L) / 60L;
                return hours + " hr" + (minutes > 0 ? " " + minutes + " min" : "");
            }
            long days = seconds / 86400L;
            long hours = (seconds % 86400L) / 3600L;
            return days + (days == 1L ? " day" : " days") + (hours > 0 ? " " + hours + " hr" : "");
        }
        if (seconds < 60L) return seconds + " 秒";
        if (seconds < 3600L) {
            long minutes = seconds / 60L;
            long rest = seconds % 60L;
            return minutes + " 分" + (rest > 0 ? " " + rest + " 秒" : "");
        }
        if (seconds < 86400L) {
            long hours = seconds / 3600L;
            long minutes = (seconds % 3600L) / 60L;
            return hours + " 小时" + (minutes > 0 ? " " + minutes + " 分" : "");
        }
        long days = seconds / 86400L;
        long hours = (seconds % 86400L) / 3600L;
        return days + " 天" + (hours > 0 ? " " + hours + " 小时" : "");
    }
}
