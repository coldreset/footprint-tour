package com.footprinttour.app;

import java.util.Locale;

/** 跟随 Android 系统语言的界面与地名显示。仅依据当前 Locale，不保存独立语言开关。 */
public final class AppLocale {
    private AppLocale() {}

    /** 中文（含简体、繁体系统）显示中文界面与有中文译名的地点；其它系统语言用英文。 */
    public static boolean isChinese() {
        String language = Locale.getDefault().getLanguage();
        return "zh".equalsIgnoreCase(language);
    }

    public static String text(String zh, String en) {
        return isChinese() ? zh : en;
    }

    public static String regionLabel(int region) {
        switch (region) {
            case CityCatalog.REGION_ALL: return text("全部", "All");
            case CityCatalog.REGION_CHINA: return text("中国", "China");
            case CityCatalog.REGION_ASIA: return text("亚洲", "Asia");
            case CityCatalog.REGION_EUROPE: return text("欧洲", "Europe");
            case CityCatalog.REGION_AFRICA: return text("非洲", "Africa");
            case CityCatalog.REGION_NORTH_AMERICA: return text("北美洲", "North America");
            case CityCatalog.REGION_SOUTH_AMERICA: return text("南美洲", "South America");
            case CityCatalog.REGION_OCEANIA: return text("大洋洲", "Oceania");
            case CityCatalog.REGION_OTHER: return text("其他", "Other");
            default: return "";
        }
    }
}
