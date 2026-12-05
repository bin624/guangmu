package com.github.catvod.utils;

import android.net.Uri;
import com.github.catvod.Init;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.nio.charset.StandardCharsets;

public final class Path {
    private Path() {}
    private static File dir(String name) { File file = new File(Init.context().getCacheDir(), name); if (!file.exists()) file.mkdirs(); return file; }
    public static File root() { return android.os.Environment.getExternalStorageDirectory(); }
    public static File cache() { return Init.context().getCacheDir(); }
    public static File files() { return Init.context().getFilesDir(); }
    public static File externalFiles() { return Init.context().getExternalFilesDir(""); }
    public static File externalCache() { return Init.context().getExternalCacheDir(); }
    public static File so() { return dir("so"); }
    public static File js() { return dir("js"); }
    public static File py() { return dir("py"); }
    public static File jar() { return dir("jar"); }
    public static File doh() { return dir("doh"); }
    public static File exo() { return dir("exo"); }
    public static File jpa() { return dir("jpa"); }
    public static File thunder() { return dir("thunder"); }
    public static File root(String name) { return new File(root(), name); }
    public static File root(String child, String name) { File d = new File(root(), child); d.mkdirs(); return new File(d, name); }
    public static File cache(String name) { return new File(cache(), name); }
    public static File files(String name) { return new File(files(), name); }
    public static File so(String name) { return new File(so(), name); }
    public static File js(String name) { return new File(js(), name); }
    public static File jar(String name) { return new File(jar(), Util.md5(name) + ".jar"); }
    public static File local(String path) { return new File(path.replace("file:/", "")); }
    public static String asset(String name) {
        try (InputStream in = Init.context().getAssets().open(name)) { return read(in); }
        catch (Exception e) { return ""; }
    }
    public static String read(InputStream input) {
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }
    public static String read(File file) {
        try (FileInputStream in = new FileInputStream(file)) { return read(in); }
        catch (Exception e) { return ""; }
    }
    public static String read(String path) { return read(local(path)); }
    public static File write(File file, byte[] bytes) {
        try { File parent = file.getParentFile(); if (parent != null) parent.mkdirs(); try (FileOutputStream out = new FileOutputStream(file)) { out.write(bytes); } }
        catch (Exception ignored) {}
        return file;
    }
    public static boolean exists(String path) { return new File(path.replace("file://", "")).exists(); }
    public static void clear(File file) {
        if (file == null) return;
        if (file.isDirectory()) { File[] children = file.listFiles(); if (children != null) for (File child : children) clear(child); }
        file.delete();
    }
    public static File thunder(String name) { File file = new File(thunder(), name); file.mkdirs(); return file; }
    public static String rootPath() { return root().getAbsolutePath(); }
    public static File so(String name, boolean external) { return new File(so(), name); }
    public static List<File> list(File directory) {
        File[] files = directory == null ? null : directory.listFiles();
        List<File> result = new ArrayList<>();
        if (files != null) java.util.Collections.addAll(result, files);
        return result;
    }
    public static void copy(InputStream input, OutputStream output) throws java.io.IOException {
        byte[] buffer = new byte[8192]; int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
    }
    public static void copy(File source, File target) {
        try (InputStream in = new FileInputStream(source); OutputStream out = new FileOutputStream(target)) { copy(in, out); }
        catch (Exception ignored) {}
    }
    public static void move(File source, File target) { copy(source, target); clear(source); }
    public static void unzip(File archive, File destination) {
        try (ZipFile zip = new ZipFile(archive)) {
            if (!destination.exists()) destination.mkdirs();
            String root = destination.getCanonicalPath();
            java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                File output = new File(destination, entry.getName());
                String path = output.getCanonicalPath();
                if (!path.equals(root) && !path.startsWith(root + File.separator)) throw new SecurityException("Zip path traversal");
                if (entry.isDirectory()) output.mkdirs();
                else {
                    File parent = output.getParentFile(); if (parent != null) parent.mkdirs();
                    try (InputStream in = zip.getInputStream(entry); OutputStream out = new FileOutputStream(output)) { copy(in, out); }
                }
            }
        } catch (Exception ignored) {}
    }
    public static File chmod(File file) { return file; }
}
