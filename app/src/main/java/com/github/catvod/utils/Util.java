package com.github.catvod.utils;

import android.net.Uri;
import android.provider.Settings;
import android.util.Base64;
import com.github.catvod.Init;
import java.io.File;
import java.io.FileInputStream;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.text.DecimalFormat;

public final class Util {
    private Util() {}
    public static String base64(String value) { return Base64.encodeToString(value.getBytes(java.nio.charset.StandardCharsets.UTF_8), Base64.DEFAULT | Base64.NO_WRAP); }
    public static String base64(byte[] value) { return Base64.encodeToString(value, Base64.DEFAULT | Base64.NO_WRAP); }
    public static String scheme(String url) { String value = Uri.parse(url).getScheme(); return value == null ? "" : value.toLowerCase().trim(); }
    public static String host(String url) { String value = Uri.parse(url).getHost(); return value == null ? "" : value.toLowerCase().trim(); }
    public static String path(Uri uri) { String value = uri.getPath(); return value == null ? "" : value.trim(); }
    public static String basic(Uri uri) { return "Basic " + base64(uri.getUserInfo() == null ? "" : uri.getUserInfo()); }
    public static String md5(String value) {
        try { return md5(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)); } catch (Exception e) { return ""; }
    }
    public static String md5(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] buffer = new byte[8192]; int count;
            while ((count = in.read(buffer)) != -1) digest.update(buffer, 0, count);
            return hex(digest.digest());
        } catch (Exception e) { return ""; }
    }
    private static String md5(byte[] bytes) throws Exception { return hex(MessageDigest.getInstance("MD5").digest(bytes)); }
    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte value : bytes) out.append(String.format(java.util.Locale.US, "%02x", value & 0xff));
        return out.toString();
    }
    public static String getDeviceId() {
        try { return Settings.Secure.getString(Init.context().getContentResolver(), Settings.Secure.ANDROID_ID); }
        catch (Exception e) { return ""; }
    }
    public static String getDeviceName() { return android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL; }
    public static String fixUrl(String url) { return url == null ? "" : url.trim().replace("\\", ""); }
    public static String fixHeader(String key) {
        if (key.equalsIgnoreCase("User-Agent")) return "User-Agent";
        if (key.equalsIgnoreCase("Referer")) return "Referer";
        if (key.equalsIgnoreCase("Cookie")) return "Cookie";
        return key;
    }
    public static String size(long size) {
        if (size <= 0) return "";
        int group = Math.min(4, (int)(Math.log10(size) / Math.log10(1024)));
        return "[" + new DecimalFormat("###0.#").format(size / Math.pow(1024, group)) + " " + new String[]{"bytes","KB","MB","GB","TB"}[group] + "] ";
    }
    public static String substring(String text) { return substring(text, 1); }
    public static String substring(String text, int count) { return text != null && text.length() > count ? text.substring(0, text.length() - count) : text; }
}
