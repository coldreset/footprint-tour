package com.footprinttour.app;

/** 一份已校验字段格式的更新清单；是否可安装还要经过下载哈希与 APK 签名校验。 */
final class UpdateInfo {
    final int versionCode;
    final String versionName;
    final String apkUrl;
    final String sha256;
    final long size;
    final int minSdk;
    final String notes;

    UpdateInfo(int versionCode, String versionName, String apkUrl, String sha256,
               long size, int minSdk, String notes) {
        this.versionCode = versionCode;
        this.versionName = versionName;
        this.apkUrl = apkUrl;
        this.sha256 = sha256;
        this.size = size;
        this.minSdk = minSdk;
        this.notes = notes;
    }
}
