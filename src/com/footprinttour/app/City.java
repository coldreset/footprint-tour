package com.footprinttour.app;

/** 一条离线城市/城镇记录。同时保存中文译名与英文/拉丁名，显示时按系统语言选择。 */
public final class City {
    /** 中文名；该地点没有中文译名时为空字符串。 */
    public String nameZh;
    /** 英文或拉丁字母原名，任何语言环境下都可作为回退显示。 */
    public final String latinName;
    public final String countryCode;
    public final String countryNameZh;
    public final String countryNameEn;
    public final String continentCode;
    public final int region;
    public double lat;
    public double lng;
    public final int population;
    /** 已归一化的小写无重音索引；末尾 | 后是无空格版本。 */
    public String searchText;

    City(String nameZh, String latinName, String aliases, String countryCode,
         String countryNameZh, String countryNameEn, String continentCode, int region,
         double lat, double lng, int population) {
        this.nameZh = nameZh == null || nameZh.isEmpty() ? "" : nameZh;
        this.latinName = latinName;
        this.countryCode = countryCode;
        this.countryNameZh = countryNameZh == null ? "" : countryNameZh;
        this.countryNameEn = countryNameEn == null || countryNameEn.isEmpty() ? countryCode : countryNameEn;
        this.continentCode = continentCode;
        this.region = region;
        this.lat = lat;
        this.lng = lng;
        this.population = population;
        String spaced = TourMath.normalizeSearch(
                this.nameZh + " " + latinName + " " + aliases.replace('|', ' '));
        this.searchText = spaced + "|" + spaced.replace(" ", "");
    }

    public boolean hasChineseName() {
        return !nameZh.isEmpty();
    }

    /** Add search-only spellings such as pinyin, initials or former names. */
    public void appendSearchAliases(String extra) {
        if (extra == null || extra.trim().isEmpty()) return;
        int separator = searchText.indexOf('|');
        String spaced = separator >= 0 ? searchText.substring(0, separator) : searchText;
        String normalized = TourMath.normalizeSearch(extra.replace('|', ' '));
        if (normalized.isEmpty()) return;
        spaced = spaced + " " + normalized;
        searchText = spaced + "|" + spaced.replace(" ", "");
    }

    /** 载入时还原旧版落点；只改坐标和本地显示名，不改动离线资产。 */
    void applyLegacy(String replacementName, double legacyLat, double legacyLng, String extraAlias) {
        if (replacementName != null && !replacementName.isEmpty() && !replacementName.equals(nameZh)) {
            nameZh = replacementName;
            int separator = searchText.indexOf('|');
            String spaced = separator >= 0 ? searchText.substring(0, separator) : searchText;
            spaced = spaced + " " + TourMath.normalizeSearch(replacementName);
            String extra = TourMath.normalizeSearch(extraAlias == null ? "" : extraAlias.replace('|', ' '));
            if (!extra.isEmpty()) spaced = spaced + " " + extra;
            searchText = spaced + "|" + spaced.replace(" ", "");
        }
        lat = legacyLat;
        lng = legacyLng;
    }

    /** 中文系统用中文译名；其它语言用英文/拉丁名。 */
    public String name() {
        return AppLocale.isChinese() && hasChineseName() ? nameZh : latinName;
    }

    public String countryName() {
        if (AppLocale.isChinese() && !countryNameZh.isEmpty()) return countryNameZh;
        return countryNameEn.isEmpty() ? countryCode : countryNameEn;
    }

    public String place() {
        return name();
    }

    @Override
    public String toString() {
        return name();
    }
}
