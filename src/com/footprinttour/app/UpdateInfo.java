package com.footprinttour.app;

/** 一份已校验字段格式的更新清单；是否可安装还要经过下载哈希与 APK 签名校验。 */
final class UpdateInfo {
    final int versionCode;
    final String versionName;
    final String apkUrl;
    /** Optional additional HTTPS locations serving the exact same bytes. */
    final String[] apkMirrors;
    final String sha256;
    final long size;
    final int minSdk;
    final String notes;

    UpdateInfo(int versionCode, String versionName, String apkUrl, String[] apkMirrors, String sha256,
               long size, int minSdk, String notes) {
        this.versionCode = versionCode;
        this.versionName = versionName;
        this.apkUrl = apkUrl;
        this.apkMirrors = apkMirrors == null ? new String[0] : apkMirrors.clone();
        this.sha256 = sha256;
        this.size = size;
        this.minSdk = minSdk;
        this.notes = notes;
    }

    String[] downloadSources() {
        String[] out = new String[1 + apkMirrors.length];
        out[0] = apkUrl;
        System.arraycopy(apkMirrors, 0, out, 1, apkMirrors.length);
        return out;
    }
}
